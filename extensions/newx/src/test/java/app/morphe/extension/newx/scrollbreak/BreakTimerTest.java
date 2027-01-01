package app.morphe.extension.newx.scrollbreak;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BreakTimerTest {
    private static final long MINUTE = 60_000L;
    private static final long LIMIT = 5 * MINUTE;
    private static final long LENGTH = 10 * MINUTE;
    private static final long WALL = 1_800_000_000_000L;

    private final BreakTimer timer = new BreakTimer();
    private long now = 1_000_000L;

    private boolean use(long time, boolean covered) {
        boolean started = false;
        for (long end = now + time; now < end; ) {
            now += 1000;
            started |= timer.tick(now, covered, LIMIT, LENGTH);
        }
        return started;
    }

    private void open() {
        timer.onActivityStarted(now, LENGTH);
        timer.tick(now, true, LIMIT, LENGTH);
    }

    @Test
    public void breakStartsAfterTheLimitAndEnds() {
        open();
        assertFalse(use(LIMIT - 1000, true));
        assertEquals(0, timer.left(now));
        assertTrue(use(1000, true));
        assertEquals(LENGTH, timer.left(now));

        assertFalse(use(LENGTH, true));
        assertEquals(0, timer.left(now));
        assertFalse(use(LIMIT - 1000, true));
        assertTrue(use(1000, true));
    }

    @Test
    public void chatsDoNotCount() {
        open();
        assertFalse(use(LIMIT * 3, false));
        assertFalse(use(LIMIT - 1000, true));
    }

    @Test
    public void breakRunsOnInChats() {
        open();
        use(LIMIT, true);
        use(LENGTH - MINUTE, false);
        assertEquals(MINUTE, timer.left(now));
        use(MINUTE, false);
        assertEquals(0, timer.left(now));
    }

    @Test
    public void lateTickCountsLittle() {
        open();
        now += LIMIT * 2;
        assertFalse(timer.tick(now, true, LIMIT, LENGTH));
        assertFalse(use(LIMIT - BreakTimer.MAX_STEP_MS - 1000, true));
        assertTrue(use(1000, true));
    }

    @Test
    public void leavingForAWholeBreakStartsOver() {
        open();
        use(LIMIT - MINUTE, true);
        leaveFor(LENGTH);
        assertFalse(use(LIMIT - 1000, true));

        leaveFor(LENGTH - 1000);
        assertTrue(use(1000, true));
    }

    private void leaveFor(long time) {
        timer.pause();
        assertTrue(timer.onActivityStopped(now));
        now += time;
        open();
    }

    @Test
    public void openingAnotherActivityIsNotLeaving() {
        open();
        timer.onActivityStarted(now, LENGTH);
        assertFalse(timer.onActivityStopped(now));
        assertTrue(timer.onActivityStopped(now));
        assertFalse(timer.onActivityStopped(now));
    }

    @Test
    public void closingXKeepsTheBreak() {
        open();
        use(LIMIT, true);
        timer.onActivityStopped(now);
        BreakTimer.Saved saved = timer.save(now, WALL);

        BreakTimer next = new BreakTimer();
        next.restore(saved, 50, WALL + 4 * MINUTE, LENGTH);
        assertEquals(LENGTH - 4 * MINUTE, next.left(50));

        BreakTimer later = new BreakTimer();
        later.restore(saved, 50, WALL + LENGTH, LENGTH);
        assertEquals(0, later.left(50));

        // The clock was set back a day.
        BreakTimer changed = new BreakTimer();
        changed.restore(saved, 50, WALL - 24 * 60 * MINUTE, LENGTH);
        assertEquals(0, changed.left(50));
    }

    @Test
    public void closingXKeepsTheCount() {
        open();
        use(LIMIT - 1000, true);
        timer.onActivityStopped(now);
        BreakTimer.Saved saved = timer.save(now, WALL);

        assertTrue(reachesLimitInASecond(saved, WALL + LENGTH - 1000));
        assertFalse(reachesLimitInASecond(saved, WALL + LENGTH));
    }

    private static boolean reachesLimitInASecond(BreakTimer.Saved saved, long wall) {
        BreakTimer next = new BreakTimer();
        next.restore(saved, 50, wall, LENGTH);
        next.onActivityStarted(50, LENGTH);
        next.tick(50, true, LIMIT, LENGTH);
        return next.tick(1050, true, LIMIT, LENGTH);
    }

    @Test
    public void turningItOffEndsTheBreak() {
        open();
        use(LIMIT, true);
        timer.reset();
        assertEquals(0, timer.left(now));
    }

    @Test
    public void countdownNeverReadsZero() {
        assertEquals("10:00", BreakCover.clockText(LENGTH));
        assertEquals("0:01", BreakCover.clockText(1));
        assertEquals(2, BreakCover.minutesLeft(MINUTE + 1));
        assertEquals(1, BreakCover.minutesLeft(1));
    }

    @Test
    public void settingsFallBackToWhatTheScreenOffers() {
        assertEquals(45, ScrollBreakSettings.parseLimit("45"));
        assertEquals(ScrollBreakSettings.OFF, ScrollBreakSettings.parseLimit("7"));
        assertEquals(ScrollBreakSettings.OFF, ScrollBreakSettings.parseLimit(""));
        assertEquals(5, ScrollBreakSettings.parseLength("x"));
        assertEquals(5, ScrollBreakSettings.parseLength("-3"));
        assertEquals(120, ScrollBreakSettings.parseLength("999"));
    }
}
