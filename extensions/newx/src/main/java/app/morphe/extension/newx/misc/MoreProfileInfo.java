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
import app.morphe.extension.shared.Utils;

/**
 * Adds the number of likes, the number of articles and the account ID to the row of a profile that
 * holds the location, the link and the join date.
 */
public final class MoreProfileInfo {
    private static final String ENABLED_SETTING = "newx.post_actions_media.more_profile_info";
    private static final String LIKES_SETTING = "newx.post_actions_media.more_profile_info_likes";

    private static final ProfileLikes LIKES = new ProfileLikes(
            ProfileLikes::request,
            Utils::runOnBackgroundThread,
            Utils::runOnMainThread
    );

    /** X's coroutine lambda that is building a header on this thread. */
    private static final ThreadLocal<Object> CURRENT_BUILDER = new ThreadLocal<>();

    private MoreProfileInfo() {
    }

    /** Hook entry point: X starts to build a header. */
    public static void onHeaderBuild(Object builder) {
        CURRENT_BUILDER.set(builder);
    }

    /** Hook entry point: applied to the items X made for {@code user}. */
    public static List<?> append(List<?> items, Object user) {
        Object builder = CURRENT_BUILDER.get();
        CURRENT_BUILDER.remove();
        try {
            if (!SettingsRegistry.getBooleanOrDefault(ENABLED_SETTING)) return items;

            List<Object> extended = new ArrayList<>(items);
            long accountId = accountId(user);
            if (SettingsRegistry.getBooleanOrDefault(LIKES_SETTING)) {
                // The first build of a header has no likes yet, and is repeated when they arrive.
                Long count = LIKES.get(accountId, screenName(user), () -> rebuild(builder));
                String likes = formatCount(count);
                if (likes != null) {
                    extended.add(createItem(likesIcon(), str("piko_newx_more_profile_info_likes", likes)));
                }
            }
            String articles = formatCount(articleCount(user));
            if (articles != null) {
                extended.add(createItem(articlesIcon(), str("piko_newx_more_profile_info_articles", articles)));
            }
            extended.add(createItem(
                    accountIdIcon(),
                    str("piko_newx_more_profile_info_account_id", String.valueOf(accountId))
            ));
            return extended;
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to add profile information", exception);
            return items;
        }
    }

    private static void rebuild(Object builder) {
        if (builder == null) return;
        try {
            rebuildHeader(builder);
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to show the number of likes", exception);
        }
    }

    /** Returns null for a count that is unknown or zero, which is not worth a place. */
    static String formatCount(Object count) {
        if (!(count instanceof Number number) || number.longValue() <= 0) return null;
        return NumberFormat.getIntegerInstance().format(number.longValue());
    }

    // The bodies below are written by the patch, because the names of X's classes change with
    // every release.

    private static Object articleCount(Object user) {
        return null;
    }

    private static String screenName(Object user) {
        return null;
    }

    private static long accountId(Object user) {
        return 0;
    }

    private static Object createItem(Object icon, String text) {
        return null;
    }

    private static Object likesIcon() {
        return null;
    }

    private static Object articlesIcon() {
        return null;
    }

    private static Object accountIdIcon() {
        return null;
    }

    private static void rebuildHeader(Object builder) {
    }
}
