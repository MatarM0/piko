package app.morphe.extension.newx.scrollbreak;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class OpenScreenTest {
    private static final List<OpenScreen.Entry> TABS = stack("TabsArgs(landing=MainLandingArgs(tab=HOME))");

    private static List<OpenScreen.Entry> stack(String... descriptions) {
        List<OpenScreen.Entry> entries = new ArrayList<>();
        for (String description : descriptions) {
            entries.add(new OpenScreen.Entry(OpenScreen.labelOf(description), description.contains("Sheet")));
        }
        return entries;
    }

    @Test
    public void everyTabButChatsIsCovered() {
        for (String tab : new String[]{"HOME", "EXPLORE", "GROK", "NOTIFICATIONS", "COMMUNITIES", "SPACES"}) {
            assertTrue(tab, OpenScreen.isCovered(TABS, tab, stack()));
        }
        assertFalse(OpenScreen.isCovered(TABS, "DM", stack()));
    }

    @Test
    public void chatsAreOpenWhereverTheyAre() {
        assertFalse(OpenScreen.isCovered(TABS, "DM", stack("DmTabArgs(userId=1)")));
        assertFalse(OpenScreen.isCovered(TABS, "HOME", stack("XChatTabArgs(x=1)")));
        assertFalse(OpenScreen.isCovered(stack("TabsArgs(landing=1)", "DmRootNavigationArgs(args=2)"), "HOME", stack()));
        assertFalse(OpenScreen.isCovered(stack("TabsArgs(landing=1)", "DmInboxSearchNavigationArgs"), "HOME", stack()));
    }

    @Test
    public void whatAChatOpensIsCovered() {
        assertTrue(OpenScreen.isCovered(TABS, "DM", stack("ProfileArgs(user=1)")));
        assertTrue(OpenScreen.isCovered(
                stack("TabsArgs(landing=1)", "DmRootNavigationArgs(args=2)", "MediaGalleryArgs(post=3)"), "DM", stack()));
    }

    @Test
    public void screenBelowASheetOrToolDecides() {
        assertTrue(OpenScreen.isCovered(
                stack("TabsArgs(landing=1)", "DmShareSheetNavigationArgs(post=1)"), "HOME", stack()));
        assertFalse(OpenScreen.isCovered(
                stack("TabsArgs(landing=1)", "DmRootNavigationArgs(args=2)", "PhotoEditorArgs(uri=3)"), "HOME", stack()));
        assertFalse(OpenScreen.isCovered(
                stack("TabsArgs(landing=1)", "DmRootNavigationArgs(args=2)", "DmReporting(convId=3)"), "HOME", stack()));
    }

    @Test
    public void callsAreOpenButTheirGeneralNamesAreNotEnough() {
        assertFalse(OpenScreen.isCovered(stack("TabsArgs(landing=1)", "Join(callId=1)"), "HOME", stack()));
        assertTrue(OpenScreen.isCovered(stack("TabsArgs(landing=1)", "Join(communityId=1)"), "HOME", stack()));
    }

    @Test
    public void nothingIsCoveredBeforeXOpensAScreen() {
        assertFalse(OpenScreen.isCovered(stack(), null, stack()));
        assertFalse(OpenScreen.isCovered(TABS, null, stack()));
    }

    @Test
    public void fullWidthBarIsOpenToTheEdges() {
        assertEquals(
                new NavigationBarBounds.Region(0, 2100, 1080, 2400, false),
                NavigationBarBounds.region(0, 2100, 1080, 2260, 1080, 2400, 12));
    }

    @Test
    public void floatingBarIsOpenByItself() {
        assertEquals(
                new NavigationBarBounds.Region(88, 2088, 992, 2272, true),
                NavigationBarBounds.region(100, 2100, 980, 2260, 1080, 2400, 12));
    }

    @Test
    public void railIsOpenAlongItsSide() {
        assertEquals(
                new NavigationBarBounds.Region(0, 0, 212, 1400, false),
                NavigationBarBounds.region(20, 200, 200, 1100, 2400, 1400, 12));
    }

    @Test
    public void barThatIsGoneLeavesNothingOpen() {
        assertNull(NavigationBarBounds.region(
                Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, 1080, 2400, 12));
        assertNull(NavigationBarBounds.region(0, 2400, 1080, 2560, 1080, 2400, 12));
    }
}
