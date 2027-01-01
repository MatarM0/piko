package app.morphe.extension.newx.scrollbreak;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.newx.settings.NewXLogger;

/**
 * Knows which of X's screens is open, and whether a break covers it.
 *
 * <p>X keeps two stacks of screens: one for the whole app, with the tabs as one of its entries, and
 * one inside each tab. Their class names are obfuscated, but their descriptions are not.
 */
public final class OpenScreen {
    /** The entry of the app's stack that holds the tabs. */
    private static final Set<String> TABS = setOf("TabsArgs", "MainLandingArgs");

    /** The button of the chat list, as X's enum of navigation bar tabs names it. */
    private static final String CHATS_TAB = "DM";

    /**
     * Chats, the chat list, and what belongs to them. Some names are too general to go by alone, so
     * those also have the name of their first value.
     */
    private static final Set<String> CHATS = setOf(
            "DmRootNavigationArgs",
            "NewDmRootNavigationArgs",
            "DmByScreenNameNavigationArgs",
            "DmInboxSearchNavigationArgs",
            "DmCallSearchNavigationArgs",
            "DmPinEntryNavigationArgs",
            "DmErrorNavigationArgs",
            "DmTabArgs",
            "XChatTabArgs",
            "AcceptGroupInviteArgs",
            "XChatRedeemInviteArgs",
            "XChatSubscriberChatHandoffArgs",
            "GrokBotsNavigationArgs",
            "OpenGrokBotArgs",
            // Calls, which have to stay answerable.
            "JoinCallLinkArgs",
            "ScheduledCallsArgs",
            "AnswerXCall",
            "RejoinCall",
            "RejoinXCall",
            "ShowRingingUI",
            "ShowXCallRingingUI",
            "StartIncomingCall",
            "StartOutgoingCall",
            "StartXCall",
            "JoinGroupCall",
            "RejoinGroupCall",
            "Answer(rawRoomId",
            "Join(callId",
            "Rejoin(rawRoomId",
            "Start(kind"
    );

    /** Tools that chats and posts both open. The screen below them decides. */
    private static final Set<String> TOOLS = setOf(
            "GifPickerRootArgs",
            "ComposerCameraArgs",
            "PhotoEditorArgs",
            "CropImageArgs",
            "GrokImageEditArgs",
            "DmReporting"
    );

    private static final Map<Class<?>, String> LABELS = new ConcurrentHashMap<>();

    /** One entry of a stack. A sheet leaves the screen below it visible. */
    record Entry(String label, boolean sheet) {
    }

    private static volatile List<Entry> rootStack = Collections.emptyList();
    private static volatile List<Entry> tabStack = Collections.emptyList();
    @Nullable private static volatile String tab;

    private OpenScreen() {
    }

    /** Called when the app's stack changes, with the open screen last. */
    public static void onRootStack(List<?> children) {
        try {
            List<Object> screens = new ArrayList<>(children.size());
            for (Object child : children) screens.add(configuration(child));
            rootStack = entries(screens);
            ScrollBreak.onScreenChanged();
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to read the open screens", exception);
        }
    }

    /** Called when another tab is picked or the screens on top of it change, with the open one last. */
    public static void onTabStack(Object selectedTab, List<?> screens) {
        try {
            tab = selectedTab instanceof Enum<?> name ? name.name() : null;
            tabStack = entries(screens);
            ScrollBreak.onScreenChanged();
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to read the open tab", exception);
        }
    }

    static boolean isCovered() {
        return isCovered(rootStack, tab, tabStack);
    }

    static boolean isCovered(List<Entry> root, @Nullable String selectedTab, List<Entry> inTab) {
        Entry open = openEntry(root);
        // Before X has told where it is.
        if (open == null) return false;
        if (!contains(TABS, open.label)) return !contains(CHATS, open.label);

        Entry openInTab = openEntry(inTab);
        if (openInTab != null) return !contains(CHATS, openInTab.label);
        return selectedTab != null && !CHATS_TAB.equals(selectedTab);
    }

    @Nullable
    private static Entry openEntry(List<Entry> stack) {
        for (int i = stack.size() - 1; i >= 0; i--) {
            Entry entry = stack.get(i);
            if (!entry.sheet && !contains(TOOLS, entry.label)) return entry;
        }
        return null;
    }

    private static boolean contains(Set<String> names, String label) {
        if (names.contains(label)) return true;
        int values = label.indexOf('(');
        return values > 0 && names.contains(label.substring(0, values));
    }

    private static List<Entry> entries(List<?> screens) {
        List<Entry> entries = new ArrayList<>(screens.size());
        for (Object screen : screens) {
            if (screen != null) entries.add(new Entry(label(screen), isSheet(screen)));
        }
        return entries;
    }

    /** A screen's description up to its first value. The same for every screen of a class. */
    private static String label(Object screen) {
        return LABELS.computeIfAbsent(screen.getClass(), ignored -> labelOf(screen.toString()));
    }

    static String labelOf(String description) {
        int value = description.indexOf('=');
        String label = value < 0 ? description : description.substring(0, value);
        return label.endsWith("()") ? label.substring(0, label.length() - 2) : label;
    }

    private static Set<String> setOf(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    /** The arguments of a screen in the app's stack. The patch replaces the body. */
    private static Object configuration(Object child) {
        return child;
    }

    /** Whether a screen opens as a sheet over the one below it. The patch replaces the body. */
    private static boolean isSheet(Object screen) {
        return false;
    }
}
