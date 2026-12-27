/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.newx.browser;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.os.Build;
import android.webkit.WebView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import kotlin.jvm.functions.Function0;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.newx.settings.NewXLogger;
import app.morphe.extension.shared.StringRef;
import app.morphe.extension.shared.settings.BooleanSetting;

/**
 * Dark mode for the pages of X's in-app browser.
 *
 * <p>A web view asks the theme of the context it was created with whether the app is dark. If so,
 * pages see {@code prefers-color-scheme: dark}, and pages without a dark design of their own are
 * darkened when algorithmic darkening is allowed. The browser therefore gets a context whose theme
 * follows the setting instead of X's theme.
 */
public final class InAppBrowserDarkMode {
    /** Keep in sync with the patch. */
    private static final String SETTING_ID = "newx.links.browser_dark_mode";

    /** Only used on the main thread. X keeps web views in a pool, so there can be several. */
    private static final Set<WebView> WEB_VIEWS = Collections.newSetFromMap(new WeakHashMap<>());

    private InAppBrowserDarkMode() {
    }

    /** Injection point: replaces the context that the browser's web view is created with. */
    public static Context wrapContext(Context context) {
        return new BrowserContext(context);
    }

    /** Injection point: called with each new web view of the browser. */
    public static void onWebViewCreated(WebView webView) {
        try {
            WEB_VIEWS.add(webView);
            apply(webView);
        } catch (Exception exception) {
            NewXLogger.printException(() -> "Failed to set the in-app browser's dark mode", exception);
        }
    }

    /** Injection point: title of the added row in the browser's menu. */
    public static String getMenuTitle() {
        return StringRef.str(isEnabled()
                ? "piko_newx_browser_dark_mode_menu_on"
                : "piko_newx_browser_dark_mode_menu_off");
    }

    /** Injection point: click handler of the added row. */
    public static Function0<?> getMenuClickHandler(Function0<?> originalClick) {
        return InAppBrowserMenu.clickHandler(originalClick, InAppBrowserDarkMode::toggle);
    }

    private static boolean isEnabled() {
        return SettingsRegistry.getBooleanOrDefault(SETTING_ID, true);
    }

    private static void toggle() {
        try {
            if (!(SettingsRegistry.settingOrNull(SETTING_ID) instanceof BooleanSetting setting)) return;
            setting.save(!setting.get());
            for (WebView webView : new ArrayList<>(WEB_VIEWS)) apply(webView);
        } catch (Exception exception) {
            NewXLogger.printException(() -> "Failed to switch the in-app browser's dark mode", exception);
        }
    }

    private static void apply(WebView webView) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            webView.getSettings().setAlgorithmicDarkeningAllowed(isEnabled());
        }
        // Makes the web view read the theme again, so an open page changes without a reload.
        webView.dispatchConfigurationChanged(webView.getResources().getConfiguration());
    }

    private static final class BrowserContext extends ContextWrapper {
        private Resources.Theme darkTheme;
        private Resources.Theme lightTheme;

        BrowserContext(Context base) {
            super(base);
        }

        @Override
        public Resources.Theme getTheme() {
            if (isEnabled()) {
                if (darkTheme == null) darkTheme = createTheme(android.R.style.Theme_Material);
                return darkTheme;
            }
            if (lightTheme == null) lightTheme = createTheme(android.R.style.Theme_Material_Light);
            return lightTheme;
        }

        private Resources.Theme createTheme(int style) {
            Resources.Theme theme = getResources().newTheme();
            theme.applyStyle(style, true);
            return theme;
        }
    }
}
