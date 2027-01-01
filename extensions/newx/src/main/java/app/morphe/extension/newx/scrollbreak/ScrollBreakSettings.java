package app.morphe.extension.newx.scrollbreak;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.StringSetting;

/** Both values are hidden NewX settings, in minutes, so the settings backup carries them. */
final class ScrollBreakSettings {
    private static final String LIMIT_SETTING = "newx.timeline.scroll_break.after_minutes";
    private static final String LENGTH_SETTING = "newx.timeline.scroll_break.length_minutes";

    static final int OFF = 0;
    /** How long X can be scrolled before a break. */
    private static final int[] LIMITS = {OFF, 5, 10, 15, 20, 30, 45, 60, 90, 120};

    static final int MIN_LENGTH_MINUTES = 5;
    static final int MAX_LENGTH_MINUTES = 120;
    static final int LENGTH_STEP_MINUTES = 5;

    private ScrollBreakSettings() {
    }

    static int[] limits() {
        return LIMITS.clone();
    }

    /** Minutes of scrolling before a break, or {@link #OFF}. */
    static int limitMinutes() {
        return parseLimit(SettingsRegistry.isLoaded() ? SettingsRegistry.getStringOrDefault(LIMIT_SETTING, "") : "");
    }

    static int lengthMinutes() {
        return parseLength(SettingsRegistry.isLoaded() ? SettingsRegistry.getStringOrDefault(LENGTH_SETTING, "") : "");
    }

    static void saveLimit(int minutes) {
        save(LIMIT_SETTING, minutes);
    }

    static void saveLength(int minutes) {
        save(LENGTH_SETTING, minutes);
    }

    static int parseLimit(String value) {
        int minutes = parse(value, OFF);
        for (int limit : LIMITS) {
            if (limit == minutes) return limit;
        }
        return OFF;
    }

    static int parseLength(String value) {
        int minutes = parse(value, MIN_LENGTH_MINUTES);
        return Math.max(MIN_LENGTH_MINUTES, Math.min(MAX_LENGTH_MINUTES, minutes));
    }

    private static int parse(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static void save(String id, int minutes) {
        Setting<?> setting = SettingsRegistry.settingOrNull(id);
        if (!(setting instanceof StringSetting text)) {
            throw new IllegalStateException("Missing NewX scroll break setting " + id);
        }
        String value = Integer.toString(minutes);
        if (!value.equals(text.get())) text.save(value);
    }
}
