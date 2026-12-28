/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.newx.misc;

import static app.morphe.extension.shared.StringRef.str;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.crimera.sheet.BottomSheetView;
import app.morphe.extension.crimera.sheet.IconView;
import app.morphe.extension.crimera.sheet.ListItem;
import app.morphe.extension.newx.settings.NewXLogger;
import app.morphe.extension.newx.ui.Theme;
import app.morphe.extension.newx.utils.NewXUtils;
import app.morphe.extension.shared.Utils;

/**
 * Bottom sheet with the lists that an account follows. NewX only has a screen for the lists that an
 * account created, so they are requested the way the old X app does.
 */
final class FollowedListsSheet {
    private static final String LISTS_PATH = "/1.1/lists/subscriptions.json?count=200&user_id=";
    private static final int MAX_PAGES = 5;

    record XList(String id, String name, String owner, long members) {
    }

    record Page(List<XList> lists, String nextCursor) {
    }

    private FollowedListsSheet() {
    }

    static void open(long accountId, String screenName) {
        Utils.showToastShort(str("piko_newx_more_profile_info_lists_loading"));
        Utils.runOnBackgroundThread(() -> {
            try {
                List<XList> lists = request(accountId);
                Utils.runOnMainThread(() -> show(lists, screenName));
            } catch (IOException | RuntimeException exception) {
                NewXLogger.printException(() -> "Failed to get the followed lists", exception);
                Utils.showToastShort(
                        str("piko_newx_more_profile_info_lists_failed", String.valueOf(exception.getMessage())));
            }
        });
    }

    private static List<XList> request(long accountId) throws IOException {
        List<XList> lists = new ArrayList<>();
        String cursor = "-1";
        for (int count = 0; count < MAX_PAGES && cursor != null; count++) {
            Page page = parse(XApi.get(LISTS_PATH + accountId + "&cursor=" + cursor));
            lists.addAll(page.lists);
            cursor = page.nextCursor;
        }
        return lists;
    }

    static Page parse(String response) throws IOException {
        try {
            JSONObject page = new JSONObject(response);
            JSONArray lists = page.getJSONArray("lists");
            List<XList> parsed = new ArrayList<>();
            for (int index = 0; index < lists.length(); index++) {
                JSONObject list = lists.getJSONObject(index);
                JSONObject owner = list.optJSONObject("user");
                parsed.add(new XList(
                        list.getString("id_str"),
                        list.getString("name"),
                        owner == null ? "" : owner.optString("screen_name"),
                        list.optLong("member_count")
                ));
            }
            String next = page.optString("next_cursor_str");
            return new Page(parsed, next.isEmpty() || next.equals("0") ? null : next);
        } catch (JSONException exception) {
            throw new IOException("unexpected answer", exception);
        }
    }

    private static void show(List<XList> lists, String screenName) {
        Activity activity = NewXUtils.findUsableActivity(null);
        if (activity == null) return;
        if (lists.isEmpty()) {
            Utils.showToastShort(str("piko_newx_more_profile_info_lists_empty", screenName));
            return;
        }

        BottomSheetView sheet = new BottomSheetView(activity);
        sheet.setTitle(str("piko_newx_more_profile_info_lists"));
        sheet.setSubtitle("@" + screenName);

        Theme.SettingsSnapshot theme = Theme.snapshot();
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (XList list : lists) {
            ListItem row = new ListItem(activity, theme);
            row.setTitle(list.name);
            row.setSubtitle(str(
                    "piko_newx_more_profile_info_lists_row",
                    list.owner,
                    MoreProfileInfo.formatNumber(list.members)
            ));
            row.setLeadingIcon(
                    IconView.IconType.LIST_VIEW,
                    theme.primaryAccent(activity),
                    theme.surfaceVariant(activity)
            );
            row.setOnClickListener(ignored -> sheet.dismiss(() -> openList(activity, list.id)));
            rows.addView(row);
        }
        sheet.setScrollableBodyView(rows);
        sheet.show();
    }

    private static void openList(Activity activity, String id) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://x.com/i/lists/" + id));
            intent.setPackage(activity.getPackageName());
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            activity.startActivity(intent);
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to open list " + id, exception);
        }
    }
}
