/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.newx.misc.scrollbreak

import app.crimera.bytecode.Target
import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.declaredParameterRegister
import app.crimera.patches.common.destinationRegisterOrNull
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAll
import app.crimera.patches.newx.misc.extension.newXExtensionPatch
import app.crimera.patches.newx.misc.extension.newXInitHook
import app.crimera.patches.newx.models.replaceBridge
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXSettings
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.Constants.SCROLL_BREAK_PACKAGE
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.customScreen
import app.crimera.patches.settings.input
import app.crimera.patches.settings.settingStrings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.newInstance
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val SCROLL_BREAK_DESCRIPTOR = "$SCROLL_BREAK_PACKAGE/ScrollBreak;"
private const val OPEN_SCREEN_DESCRIPTOR = "$SCROLL_BREAK_PACKAGE/OpenScreen;"
private const val NAVIGATION_BAR_BOUNDS_DESCRIPTOR = "$SCROLL_BREAK_PACKAGE/NavigationBarBounds;"

private const val NAVIGATION_SCOPE = "Lcom/x/navigation/"
private const val FLOATING_BAR_SCOPE = "Lcom/x/ui/common/glass/"
private const val DECOMPOSE_SCOPE = "Lcom/arkivanov/decompose/"
private const val COMPOSE_LAYOUT_SCOPE = "Landroidx/compose/ui/layout/"
private const val COMPOSE_GEOMETRY_SCOPE = "Landroidx/compose/ui/geometry/"
private const val MODIFIER_DESCRIPTOR = "Landroidx/compose/ui/Modifier;"
private const val FUNCTION1_DESCRIPTOR = "Lkotlin/jvm/functions/Function1;"
private const val OBJECT_DESCRIPTOR = "Ljava/lang/Object;"
private const val LIST_DESCRIPTOR = "Ljava/util/List;"
private const val COLLECTIONS_DESCRIPTOR = "Lkotlin/collections/CollectionsKt;"

/**
 * Runs when another tab is picked or the screens in it change. It joins those screens into one list,
 * and then reads the selected tab to see whether the back button leads to Home.
 */
private object TabScreensFingerprint : Fingerprint(
    definingClass = "Lcom/x/main/tabs/",
    returnType = "V",
    parameters = emptyList(),
    filters =
        listOf(
            methodCall(definingClass = COLLECTIONS_DESCRIPTOR, name = "plus"),
            methodCall(definingClass = COLLECTIONS_DESCRIPTOR, name = "plus"),
            opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
            methodCall(
                parameters = emptyList(),
                returnType = NAVIGATION_SCOPE,
                location = MatchAfterWithin(2),
            ),
            opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
            fieldAccess(
                definingClass = NAVIGATION_SCOPE,
                name = "HOME",
                opcode = Opcode.SGET_OBJECT,
                location = MatchAfterWithin(2),
            ),
        ),
)

/** Runs when the app's stack of screens changes, and notes its size for crash reports. */
private object RootStackFingerprint : Fingerprint(
    definingClass = "Lcom/x/android/main/",
    name = "invoke",
    filters =
        listOf(
            fieldAccess(definingClass = DECOMPOSE_SCOPE, opcode = Opcode.IGET_OBJECT),
            methodCall(
                definingClass = LIST_DESCRIPTOR,
                name = "size",
                location = MatchAfterImmediately(),
            ),
            string("nav_root_depth", location = MatchAfterWithin(4)),
        ),
)

/** Makes the modifier of a button of the plain navigation bar or the side rail. */
private object NavigationBarButtonFingerprint : Fingerprint(
    returnType = MODIFIER_DESCRIPTOR,
    parameters = listOf(MODIFIER_DESCRIPTOR, "Ljava/util/Map;", FUNCTION1_DESCRIPTOR, NAVIGATION_SCOPE),
    custom = { method, _ -> method.isStatic() },
)

/** Places the floating navigation bar, which another function with the same tabs draws. */
private object FloatingBarFingerprint : Fingerprint(
    definingClass = FLOATING_BAR_SCOPE,
    returnType = "V",
    custom = { method, _ ->
        method.isStatic() && method.parameterTypes.areOfFloatingBar() &&
            method.implementation?.instructions?.any { it.drawsFloatingBar() } == true
    },
)

/** Compose's `LayoutCoordinates.boundsInWindow(clipBounds)`. */
private object BoundsInWindowFingerprint : Fingerprint(
    definingClass = COMPOSE_LAYOUT_SCOPE,
    returnType = COMPOSE_GEOMETRY_SCOPE,
    parameters = listOf(COMPOSE_LAYOUT_SCOPE, "Z"),
    custom = { method, _ -> method.isStatic() },
)

/** The Compose node that passes its coordinates to a callback whenever it is placed. */
private class PlacedNodeFingerprint(coordinatesType: String) : Fingerprint(
    definingClass = COMPOSE_LAYOUT_SCOPE,
    returnType = "V",
    parameters = listOf(coordinatesType),
    filters = listOf(methodCall(definingClass = FUNCTION1_DESCRIPTOR, name = "invoke")),
)

private class CreatesFingerprint(type: String) : Fingerprint(
    definingClass = COMPOSE_LAYOUT_SCOPE,
    parameters = emptyList(),
    filters = listOf(newInstance(type)),
)

/** Compose's `Modifier.onPlaced(callback)`. */
private class OnPlacedFingerprint(elementType: String) : Fingerprint(
    definingClass = COMPOSE_LAYOUT_SCOPE,
    returnType = MODIFIER_DESCRIPTOR,
    parameters = listOf(MODIFIER_DESCRIPTOR, FUNCTION1_DESCRIPTOR),
    filters = listOf(newInstance(elementType)),
    custom = { method, _ -> method.isStatic() },
)

@Suppress("unused")
val newXScrollBreakPatch =
    patch(
        name = "NewX: Scroll break",
        description = "Adds a break after the chosen time on X. The break screen covers everything except chats " +
            "and the navigation bar.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(newXExtensionPatch)

        newXSettings {
            category(Categories.TIMELINE) {
                customScreen(
                    id = "newx.timeline.scroll_break",
                    strings = settingStrings("piko_newx_scroll_break_title", summary = "piko_newx_scroll_break_summary"),
                    order = 450,
                    fragmentClassDescriptor = "$SCROLL_BREAK_PACKAGE/ScrollBreakFragment;",
                )
                // Only the screen above edits these. As settings they are part of the settings backup.
                input(
                    id = "newx.timeline.scroll_break.after_minutes",
                    strings = settingStrings("piko_newx_scroll_break_after_title", summary = "piko_newx_scroll_break_after_summary"),
                    order = 460,
                    defaultValue = "0",
                    visible = false,
                )
                input(
                    id = "newx.timeline.scroll_break.length_minutes",
                    strings = settingStrings("piko_newx_scroll_break_length_title", summary = "piko_newx_scroll_break_length_summary"),
                    order = 470,
                    defaultValue = "5",
                    visible = false,
                )
            }
        }

        execute {
            val applicationOnCreate = newXInitHook.fingerprint.method
            applicationOnCreate.insertHook(0, relocateBranchTargets = false) {
                invokeStatic(
                    methodReference("$SCROLL_BREAK_DESCRIPTOR->install(Landroid/content/Context;)V"),
                    applicationOnCreate.p0Register,
                )
            }

            hookTabScreens()
            hookRootStack()
            hookNavigationBarButtons()
            hookFloatingBar()
        }
    }

private fun hookTabScreens() {
    val match = matchOne("NewX tab screens", TabScreensFingerprint)
    val (_, _, screensResult, _, tabResult, home) = match.instructionMatches
    val screens = match.method.instructions[screensResult.index].destinationRegisterOrNull()!!
    val tab = match.method.instructions[tabResult.index].destinationRegisterOrNull()!!
    if (screens == tab) throw PatchException("NewX tab screens are overwritten in ${match.originalMethod}")

    match.method.insertHook(home.index, relocateBranchTargets = true) {
        invokeStatic(
            methodReference("$OPEN_SCREEN_DESCRIPTOR->onTabStack($OBJECT_DESCRIPTOR$LIST_DESCRIPTOR)V"),
            tab,
            screens,
        )
    }
}

private fun hookRootStack() {
    val match = matchOne("NewX root stack", RootStackFingerprint)
    val instructions = match.method.instructions.toList()

    // The same method reads what the open screen was created from.
    val (configurationField, screenType) =
        requireExactlyOne(
            "NewX root screen arguments",
            instructions.zipWithNext().mapNotNull { (read, cast) ->
                val field = read.getReference<FieldReference>()
                val type = cast.getReference<TypeReference>()?.type
                if (read.opcode == Opcode.IGET_OBJECT && cast.opcode == Opcode.CHECK_CAST &&
                    field?.definingClass?.startsWith(DECOMPOSE_SCOPE) == true &&
                    field.type == OBJECT_DESCRIPTOR && type?.startsWith(NAVIGATION_SCOPE) == true
                ) {
                    field to type
                } else {
                    null
                }
            }.distinctBy { (field, type) -> "$field $type" },
        )
    val isSheet =
        requireExactlyOne(
            "NewX sheet check",
            classDefBy(screenType).methods.filter { method ->
                !AccessFlags.ABSTRACT.isSet(method.accessFlags) && !method.isStatic() &&
                    method.parameterTypes.isEmpty() && method.returnType == "Z" &&
                    method.implementation?.instructions?.any {
                        val called = it.getReference<MethodReference>()
                        called?.definingClass == screenType && called.returnType.startsWith(NAVIGATION_SCOPE)
                    } == true
            },
        )

    val size = match.instructionMatches[1]
    val children = instructions[size.index].registersUsed.single()
    match.method.insertHook(size.index, relocateBranchTargets = true) {
        invokeStatic(methodReference("$OPEN_SCREEN_DESCRIPTOR->onRootStack($LIST_DESCRIPTOR)V"), children)
    }

    mutableClassDefBy(OPEN_SCREEN_DESCRIPTOR).apply {
        replaceBridge("configuration", OBJECT_DESCRIPTOR, OBJECT_DESCRIPTOR) { bridge ->
            val child = bridge.p0Register
            checkCast(child, configurationField.definingClass)
            iget(child, child, configurationField)
            returnObject(child)
        }
        replaceBridge("isSheet", OBJECT_DESCRIPTOR, "Z", minLocals = 1) { bridge ->
            val screen = bridge.p0Register
            instanceOf(0, screen, screenType)
            ifEqz(0, Target.Local("other"))
            checkCast(screen, screenType)
            invokeInterface(isSheet, screen)
            moveResult(0, "Z")
            label("other")
            returnValue(0)
        }
    }
}

private fun hookNavigationBarButtons() {
    val boundsInWindow = matchOne("NewX Compose bounds in window", BoundsInWindowFingerprint).originalMethod
    val coordinatesType = boundsInWindow.parameterTypes[0].toString()
    val node = matchOne("NewX Compose placed node", PlacedNodeFingerprint(coordinatesType)).originalClassDef.type
    val element = matchOne("NewX Compose placed element", CreatesFingerprint(node)).originalClassDef.type
    val onPlaced = matchOne("NewX Compose placed modifier", OnPlacedFingerprint(element)).originalMethod
    val rectType = boundsInWindow.returnType
    val rectFields = rectFieldsInOrder(rectType)

    val button = matchOne("NewX navigation bar button", NavigationBarButtonFingerprint).method
    button.insertHook(0, relocateBranchTargets = false) {
        val modifier = declaredParameterRegister(button, 0)
        invokeStatic(
            methodReference(
                "$NAVIGATION_BAR_BOUNDS_DESCRIPTOR->trackButton($OBJECT_DESCRIPTOR$OBJECT_DESCRIPTOR)$OBJECT_DESCRIPTOR",
            ),
            modifier,
            declaredParameterRegister(button, 3),
        )
        moveResult(modifier, OBJECT_DESCRIPTOR)
        checkCast(modifier, MODIFIER_DESCRIPTOR)
    }

    mutableClassDefBy(NAVIGATION_BAR_BOUNDS_DESCRIPTOR).apply {
        replaceBridge("onPlaced", OBJECT_DESCRIPTOR + FUNCTION1_DESCRIPTOR, OBJECT_DESCRIPTOR) { bridge ->
            val modifier = bridge.p0Register
            checkCast(modifier, MODIFIER_DESCRIPTOR)
            invokeStatic(onPlaced, modifier, modifier + 1)
            moveResult(modifier, MODIFIER_DESCRIPTOR)
            returnObject(modifier)
        }
        replaceBridge("boundsInWindow", OBJECT_DESCRIPTOR, OBJECT_DESCRIPTOR, minLocals = 1) { bridge ->
            val coordinates = bridge.p0Register
            checkCast(coordinates, coordinatesType)
            constInt(0, 1)
            invokeStatic(boundsInWindow, coordinates, 0)
            moveResult(0, rectType)
            returnObject(0)
        }
        listOf("left", "top", "right", "bottom").zip(rectFields).forEach { (name, field) ->
            replaceBridge(name, OBJECT_DESCRIPTOR, "F") { bridge ->
                val rect = bridge.p0Register
                checkCast(rect, rectType)
                iget(rect, rect, field)
                returnValue(rect)
            }
        }
    }
}

/** The bar's own modifier spans it at full size as well as shrunken to one button. */
private fun hookFloatingBar() {
    val method = matchOne("NewX floating navigation bar", FloatingBarFingerprint).method
    val (index, call) =
        requireExactlyOne(
            "NewX floating navigation bar call",
            method.instructions.withIndex().filter { (_, instruction) -> instruction.drawsFloatingBar() },
        )
    val parameters = call.getReference<MethodReference>()!!.parameterTypes.map(CharSequence::toString)
    if (parameters.any { it == "J" || it == "D" }) {
        throw PatchException("NewX floating navigation bar takes a wide argument: $parameters")
    }
    val modifierIndex =
        requireExactlyOne(
            "NewX floating navigation bar modifier",
            parameters.indices.filter { parameters[it] == MODIFIER_DESCRIPTOR },
        )
    val modifier = call.registersUsed[modifierIndex]

    method.insertHook(index, relocateBranchTargets = true) {
        invokeStatic(
            methodReference("$NAVIGATION_BAR_BOUNDS_DESCRIPTOR->trackFloatingBar($OBJECT_DESCRIPTOR)$OBJECT_DESCRIPTOR"),
            modifier,
        )
        moveResult(modifier, OBJECT_DESCRIPTOR)
        checkCast(modifier, MODIFIER_DESCRIPTOR)
    }
}

private fun List<CharSequence>.areOfFloatingBar() =
    any { it.toString() == LIST_DESCRIPTOR } && any { it.toString() == MODIFIER_DESCRIPTOR } &&
        any { it.startsWith(NAVIGATION_SCOPE) }

private fun Instruction.drawsFloatingBar(): Boolean {
    val called = getReference<MethodReference>() ?: return false
    return (opcode == Opcode.INVOKE_STATIC || opcode == Opcode.INVOKE_STATIC_RANGE) &&
        called.definingClass.startsWith(FLOATING_BAR_SCOPE) && called.parameterTypes.areOfFloatingBar()
}

/** The constructor of Compose's `Rect` stores left, top, right and bottom in the order it takes them. */
private fun rectFieldsInOrder(rectType: String): List<FieldReference> {
    val constructor =
        requireExactlyOne(
            "NewX Compose rectangle constructor",
            classDefBy(rectType).methods.filter {
                it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == List(4) { "F" }
            },
        )
    val writes =
        constructor.implementation!!.instructions.filter { it.opcode == Opcode.IPUT }.map {
            it.registersUsed.first() to it.getReference<FieldReference>()!!
        }
    val firstParameter = constructor.implementation!!.registerCount - 4
    if (writes.map { it.first } != List(4) { firstParameter + it }) {
        throw PatchException("NewX Compose rectangle has an unexpected constructor: $constructor")
    }
    return writes.map { it.second }
}

private fun matchOne(
    label: String,
    fingerprint: Fingerprint,
) = requireExactlyOne(label, fingerprint.scopedMatchAll()) { it.originalMethod.toString() }

private operator fun <T> List<T>.component6(): T = this[5]

private fun Method.isStatic() = AccessFlags.STATIC.isSet(accessFlags)
