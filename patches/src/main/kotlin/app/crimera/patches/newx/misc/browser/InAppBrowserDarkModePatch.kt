/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.newx.misc.browser

import app.crimera.bytecode.insertHook
import app.crimera.bytecode.methodReference
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAll
import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXSettings
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.Constants.IN_APP_BROWSER_DARK_MODE_DESCRIPTOR
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.settingStrings
import app.crimera.patches.settings.toggle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction

private const val STRING_DESCRIPTOR = "Ljava/lang/String;"
private const val FUNCTION0_DESCRIPTOR = "Lkotlin/jvm/functions/Function0;"
private const val CONTEXT_DESCRIPTOR = "Landroid/content/Context;"
private const val WEB_VIEW_DESCRIPTOR = "Landroid/webkit/WebView;"

private const val WRAP_CONTEXT_DESCRIPTOR =
    "$IN_APP_BROWSER_DARK_MODE_DESCRIPTOR->wrapContext($CONTEXT_DESCRIPTOR)$CONTEXT_DESCRIPTOR"
private const val ON_WEB_VIEW_CREATED_DESCRIPTOR =
    "$IN_APP_BROWSER_DARK_MODE_DESCRIPTOR->onWebViewCreated($WEB_VIEW_DESCRIPTOR)V"

private object InAppBrowserWebViewConstructionFingerprint : Fingerprint(
    definingClass = "Lcom/x/linkpostdetail/",
    filters =
        listOf(
            methodCall(
                definingClass = WEB_VIEW_DESCRIPTOR,
                name = "<init>",
                parameters = listOf(CONTEXT_DESCRIPTOR),
                returnType = "V",
            ),
        ),
)

@Suppress("unused")
val inAppBrowserDarkModePatch =
    patch(
        name = "NewX: In-app browser dark mode",
        description =
            "Shows pages in the NewX in-app browser in dark colors. " +
                "Adds a switch to the browser menu and the settings.",
    ) {
        unsupportedOnMount()
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(inAppBrowserMenuPatch)

        newXSettings {
            category(Categories.LINKS) {
                toggle(
                    id = "newx.links.browser_dark_mode",
                    strings =
                        settingStrings(
                            "piko_newx_browser_dark_mode_title",
                            summary = "piko_newx_browser_dark_mode_summary",
                        ),
                    order = 540,
                    defaultValue = true,
                )
            }
        }

        execute {
            hookWebViewConstruction()
            registerInAppBrowserMenuRow(
                InAppBrowserMenuRow(
                    label = "dark mode",
                    iconResourceName = "ic_vector_moon",
                    titleDescriptor = "$IN_APP_BROWSER_DARK_MODE_DESCRIPTOR->getMenuTitle()$STRING_DESCRIPTOR",
                    clickHandlerDescriptor =
                        "$IN_APP_BROWSER_DARK_MODE_DESCRIPTOR->" +
                            "getMenuClickHandler($FUNCTION0_DESCRIPTOR)$FUNCTION0_DESCRIPTOR",
                    order = 200,
                ),
            )
        }
    }

private fun hookWebViewConstruction() {
    val match =
        requireExactlyOne(
            label = "NewX in-app browser WebView construction",
            candidates = InAppBrowserWebViewConstructionFingerprint.scopedMatchAll(),
        )
    val method = match.method
    val callIndex = match.instructionMatches.single().index
    val call =
        method.instructions[callIndex] as? FiveRegisterInstruction
            ?: throw PatchException("NewX in-app browser creates its WebView with an unsupported call")
    val webView = call.registerC
    val context = call.registerD

    method.insertHook(index = callIndex + 1) {
        invokeStatic(methodReference(ON_WEB_VIEW_CREATED_DESCRIPTOR), webView)
    }
    method.insertHook(index = callIndex) {
        invokeStatic(methodReference(WRAP_CONTEXT_DESCRIPTOR), context)
        moveResult(context, CONTEXT_DESCRIPTOR)
    }
}
