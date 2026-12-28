/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.newx.misc.profileinfo

import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.newx.misc.extension.newXExtensionPatch
import app.crimera.patches.newx.models.fieldForOutlinedToStringField
import app.crimera.patches.newx.models.replaceBridge
import app.crimera.patches.newx.models.requireSingle
import app.crimera.patches.newx.models.requireSingleInstanceField
import app.crimera.patches.newx.models.toStringModelFingerprint
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXToggle
import app.crimera.patches.newx.settings.resolveNewXIconField
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.Constants.MORE_PROFILE_INFO_DESCRIPTOR
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.settingStrings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val OBJECT_DESCRIPTOR = "Ljava/lang/Object;"
private const val STRING_DESCRIPTOR = "Ljava/lang/String;"
private const val LIST_DESCRIPTOR = "Ljava/util/List;"

/** The profile as X loaded it. */
private val profileUserFingerprint =
    toStringModelFingerprint("ProfileUser", "id", "tweetCounts", "publishedArticleCount")

/** One icon and text pair in the row that holds the location, the link and the join date. */
private val infoItemFingerprint =
    toStringModelFingerprint(
        "ProfileUserAdditionalInfoItem",
        "leadingIcon",
        "text",
        "trailingIcon",
        "onClickEvent",
    )

/** The drawable behind each getter in the extension that returns an icon. */
private val ICON_GETTERS =
    mapOf(
        "postsIcon" to "ic_vector_post_stroke",
        "articlesIcon" to "ic_vector_article",
        "accountIdIcon" to "ic_vector_person_stroke",
    )

@Suppress("unused")
val newXMoreProfileInfoPatch =
    patch(
        name = "NewX: More information on profile",
        description = "Adds the number of posts, the number of articles and the account ID to profile pages.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(newXExtensionPatch)

        newXToggle(
            id = "newx.post_actions_media.more_profile_info",
            category = Categories.POST_ACTIONS_MEDIA,
            strings =
                settingStrings(
                    "piko_newx_more_profile_info_title",
                    summary = "piko_newx_more_profile_info_summary",
                ),
            order = 170,
            defaultValue = true,
        )

        execute {
            val userMatch = profileUserFingerprint.requireSingle("ProfileUser.toString")
            val userType = userMatch.originalClassDef.type
            val itemMatch = infoItemFingerprint.requireSingle("ProfileUserAdditionalInfoItem.toString")
            val itemType = itemMatch.originalClassDef.type

            val extension = mutableClassDefBy(MORE_PROFILE_INFO_DESCRIPTOR)
            extension.implementUserGetters(userMatch.originalMethod)
            extension.implementItemFactory(itemMatch.originalMethod)

            hookInfoItems(userType, itemType)
        }
    }

/** Appends the extra items to the list that the profile header is built from. */
private fun hookInfoItems(
    userType: String,
    itemType: String,
) {
    val candidates =
        Fingerprint(
            // Read for the work experience row, right after the info items are put together.
            strings = listOf("x_lite_profile_work_experience_enabled"),
        ).matchAllOrNull().orEmpty().flatMap { match ->
            match.originalMethod.implementation?.instructions?.toList().orEmpty()
                .withIndex()
                .filter { (_, instruction) ->
                    (instruction.opcode == Opcode.FILLED_NEW_ARRAY || instruction.opcode == Opcode.FILLED_NEW_ARRAY_RANGE) &&
                        instruction.getReference<TypeReference>()?.type == "[$itemType"
                }.map { match to it.index }
        }
    val (match, arrayIndex) =
        requireExactlyOne("NewX profile info item array", candidates) { (match, index) ->
            "${match.originalMethod} @ $index"
        }

    val method = match.method
    val instructions = method.instructions.toList()

    // filled-new-array, move-result-object, listOfNotNull, move-result-object
    val listCall = instructions.getOrNull(arrayIndex + 2)?.getReference<MethodReference>()
    val listResult = instructions.getOrNull(arrayIndex + 3)
    if (listCall?.name != "listOfNotNull" ||
        listCall.returnType != LIST_DESCRIPTOR ||
        listResult?.opcode != Opcode.MOVE_RESULT_OBJECT
    ) {
        throw PatchException("NewX profile info items are not collected with listOfNotNull in $method")
    }
    val listRegister = (listResult as OneRegisterInstruction).registerA

    // The items are made from the profile, and the header reads it again right after them. Both
    // reads have to use the same register, or the profile could have moved in between.
    fun userRegisterAt(indices: IntProgression): Int =
        indices.firstNotNullOfOrNull { index ->
            val instruction = instructions[index]
            instruction.getReference<FieldReference>()
                ?.takeIf { it.definingClass == userType && instruction is TwoRegisterInstruction }
                ?.let { (instruction as TwoRegisterInstruction).registerB }
        } ?: throw PatchException("NewX profile is not read around its info items in $method")

    val hookIndex = arrayIndex + 4
    val userRegister = userRegisterAt(hookIndex..instructions.lastIndex)
    if (userRegisterAt(arrayIndex downTo 0) != userRegister || userRegister == listRegister) {
        throw PatchException("NewX profile register changes around its info items in $method")
    }

    method.insertHook(
        index = hookIndex,
        excludedRegisters = listOf(listRegister, userRegister),
        relocateBranchTargets = true,
    ) {
        invokeStatic(
            methodReference(
                "$MORE_PROFILE_INFO_DESCRIPTOR->append($LIST_DESCRIPTOR$OBJECT_DESCRIPTOR)$LIST_DESCRIPTOR",
            ),
            listRegister,
            userRegister,
        )
        moveResult(listRegister, LIST_DESCRIPTOR)
    }
}

private fun MutableClass.implementUserGetters(userToString: Method) {
    mapOf(
        "postCount" to "tweetCounts",
        "articleCount" to "publishedArticleCount",
    ).forEach { (getter, label) ->
        val field = userToString.fieldForOutlinedToStringField(label)
        if (!field.type.startsWith("Ljava/lang/")) {
            throw PatchException("NewX ProfileUser.$label is not a boxed number: $field")
        }
        replaceBridge(name = getter, parameters = OBJECT_DESCRIPTOR, returnType = OBJECT_DESCRIPTOR) { bridge ->
            val register = bridge.p0Register
            checkCast(register, field.definingClass)
            iget(register, register, field)
            returnObject(register)
        }
    }

    val idField = userToString.fieldForOutlinedToStringField("id")
    val idValueField =
        (classDefByOrNull(idField.type) ?: throw PatchException("NewX user identifier is not in the APK: $idField"))
            .requireSingleInstanceField("J", "user identifier value")
    replaceBridge(name = "accountId", parameters = OBJECT_DESCRIPTOR, returnType = "J", minLocals = 2) { bridge ->
        val register = bridge.p0Register
        checkCast(register, idField.definingClass)
        iget(register, register, idField)
        iget(0, register, idValueField)
        returnWide(0)
    }
}

private fun MutableClass.implementItemFactory(itemToString: Method) {
    val leadingIcon = itemToString.fieldForOutlinedToStringField("leadingIcon")
    val constructorParameters =
        listOf("leadingIcon", "text", "trailingIcon", "onClickEvent")
            .map { itemToString.fieldForOutlinedToStringField(it).type }
    val itemType = leadingIcon.definingClass
    val constructor =
        requireExactlyOne(
            "NewX profile info item constructor",
            classDefByOrNull(itemType)!!.methods.filter { method ->
                method.name == "<init>" &&
                    AccessFlags.PUBLIC.isSet(method.accessFlags) &&
                    method.parameterTypes.map(CharSequence::toString) == constructorParameters
            },
        ) { it.toString() }

    replaceBridge(
        name = "createItem",
        parameters = "$OBJECT_DESCRIPTOR$STRING_DESCRIPTOR",
        returnType = OBJECT_DESCRIPTOR,
        minLocals = 2,
    ) { bridge ->
        val icon = bridge.p0Register
        checkCast(icon, leadingIcon.type)
        newInstance(0, itemType)
        // No trailing icon and nothing to do on a tap.
        constInt(1, 0)
        invokeDirect(constructor, 0, icon, icon + 1, 1, 1)
        returnObject(0)
    }

    ICON_GETTERS.forEach { (getter, drawable) ->
        val field = resolveNewXIconField(leadingIcon.type, drawable, "profile info $getter")
        replaceBridge(name = getter, parameters = "", returnType = OBJECT_DESCRIPTOR, minLocals = 1) {
            sget(0, field)
            returnObject(0)
        }
    }
}
