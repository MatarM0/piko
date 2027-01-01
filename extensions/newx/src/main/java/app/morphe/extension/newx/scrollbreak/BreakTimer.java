/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Ported to NewX and modified by piko. See the included NOTICE file.
 */
package app.morphe.extension.newx.scrollbreak;

import androidx.annotation.Nullable;

/**
 * The arithmetic of a scroll break, without anything of Android in it.
 *
 * <p>Times are milliseconds on the clock since the phone started. Only time on covered screens
 * counts. A break runs on in the background, and X sitting in the background for as long as a break
 * starts the count over, since that was one. {@link Saved} is on the wall clock, so that closing X
 * does not hand back a fresh count.
 */
final class BreakTimer {
    /** The most one tick counts, so a late tick is not counted as scrolling. */
    static final long MAX_STEP_MS = 5_000L;

    /** What the next start of X needs to know. Wall clock times, or 0 for none. */
    record Saved(long used, long breakEnds, long hiddenAt) {
    }

    /** Time on covered screens since the last break. */
    private long used;
    /** When the break ends, or 0 while there is none. */
    private long breakUntil;
    /** When the last tick was, or 0 while X is not in front. */
    private long lastTick;
    /** When X went to the background, or 0 while it is shown. */
    private long hiddenAt;
    private int startedActivities;

    void restore(@Nullable Saved saved, long now, long wall, long breakLength) {
        if (saved == null) return;
        if (saved.breakEnds != 0) {
            // A clock that was changed in between can move the end far out. Let such a break go.
            long left = saved.breakEnds - wall;
            if (left > 0 && left <= ScrollBreakSettings.MAX_LENGTH_MINUTES * 60_000L) breakUntil = now + left;
            return;
        }
        if (saved.hiddenAt == 0) return;
        long away = Math.max(0, wall - saved.hiddenAt);
        if (away < breakLength) used = Math.max(0, saved.used);
    }

    Saved save(long now, long wall) {
        return new Saved(
                used,
                breakUntil == 0 ? 0 : wall + Math.max(0, breakUntil - now),
                hiddenAt == 0 ? 0 : wall - Math.max(0, now - hiddenAt)
        );
    }

    void onActivityStarted(long now, long breakLength) {
        if (startedActivities++ > 0 || hiddenAt == 0) return;
        if (now - hiddenAt >= breakLength) used = 0;
        hiddenAt = 0;
    }

    /** Returns whether X is in the background now. */
    boolean onActivityStopped(long now) {
        if (startedActivities == 0 || --startedActivities > 0) return false;
        hiddenAt = now;
        return true;
    }

    /** Nothing counts until the next tick. */
    void pause() {
        lastTick = 0;
    }

    /** The break is turned off: forget everything. */
    void reset() {
        used = 0;
        breakUntil = 0;
        lastTick = 0;
    }

    /**
     * Counts the time since the last tick when {@code covered}, and starts or ends a break.
     *
     * @return whether this tick started a break.
     */
    boolean tick(long now, boolean covered, long limit, long breakLength) {
        long since = lastTick;
        lastTick = now;
        if (breakUntil != 0) {
            if (now < breakUntil) return false;
            // Only the time after the break counts toward the next one.
            since = since == 0 ? 0 : Math.max(since, breakUntil);
            breakUntil = 0;
            used = 0;
        }
        if (covered && since != 0) used += Math.max(0, Math.min(now - since, MAX_STEP_MS));
        if (used < limit) return false;
        breakUntil = now + breakLength;
        return true;
    }

    /** How long the break still runs, or 0 while there is none. */
    long left(long now) {
        return breakUntil == 0 ? 0 : Math.max(0, breakUntil - now);
    }
}
