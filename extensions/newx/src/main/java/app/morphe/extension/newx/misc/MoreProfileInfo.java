/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.newx.misc;

import static app.morphe.extension.shared.StringRef.str;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.newx.settings.NewXLogger;

/**
 * Adds the post count, the article count and the account ID to the row of a profile that holds the
 * location, the link and the join date.
 */
public final class MoreProfileInfo {
    private static final String ENABLED_SETTING = "newx.post_actions_media.more_profile_info";

    private MoreProfileInfo() {
    }

    /** Hook entry point: applied to the items X made for {@code user}. */
    public static List<?> append(List<?> items, Object user) {
        try {
            if (!SettingsRegistry.getBooleanOrDefault(ENABLED_SETTING)) return items;

            List<Object> extended = new ArrayList<>(items);
            String posts = formatCount(postCount(user));
            if (posts != null) {
                extended.add(createItem(postsIcon(), str("piko_newx_more_profile_info_posts", posts)));
            }
            String articles = formatCount(articleCount(user));
            if (articles != null) {
                extended.add(createItem(articlesIcon(), str("piko_newx_more_profile_info_articles", articles)));
            }
            extended.add(createItem(
                    accountIdIcon(),
                    str("piko_newx_more_profile_info_account_id", String.valueOf(accountId(user)))
            ));
            return extended;
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to add profile information", exception);
            return items;
        }
    }

    /** Returns null for a count that X did not send or that is zero, which is not worth a place. */
    static String formatCount(Object count) {
        if (!(count instanceof Number number) || number.longValue() <= 0) return null;
        return NumberFormat.getIntegerInstance().format(number.longValue());
    }

    // The bodies below are written by the patch, because the names of X's classes change with
    // every release.

    private static Object postCount(Object user) {
        return null;
    }

    private static Object articleCount(Object user) {
        return null;
    }

    private static long accountId(Object user) {
        return 0;
    }

    private static Object createItem(Object icon, String text) {
        return null;
    }

    private static Object postsIcon() {
        return null;
    }

    private static Object articlesIcon() {
        return null;
    }

    private static Object accountIdIcon() {
        return null;
    }
}
