/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Ported to NewX and modified by piko. See the included NOTICE file.
 */
package app.morphe.extension.newx.scrollbreak;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;

import java.lang.ref.WeakReference;

import app.morphe.extension.newx.settings.NewXLogger;

/**
 * Runtime side of the NewX scroll break patch: after the chosen time on X, a calm screen covers
 * everything except chats and the navigation bar until the break is over.
 *
 * <p>Only X's main screen is covered, and only time there counts. Piko's settings are a screen of
 * their own, but the way to them leads through the covered one.
 */
public final class ScrollBreak {
    private static final String MAIN_ACTIVITY = "com.x.android.main.MainActivity";

    private static final long TICK_MS = 1_000L;
    /** How often the setting is looked at while it is off, so that turning it on needs no restart. */
    private static final long IDLE_TICK_MS = 5_000L;

    private static final String STORE = "piko_newx_scroll_break_state";
    private static final String USED = "used";
    private static final String BREAK_ENDS = "break_ends";
    private static final String HIDDEN_AT = "hidden_at";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable TICK = ScrollBreak::tick;

    // Everything below is only used on the main thread.
    private static final BreakTimer TIMER = new BreakTimer();
    private static Application application;
    private static boolean restored;
    private static WeakReference<Activity> front = new WeakReference<>(null);
    private static WeakReference<BreakCover> cover = new WeakReference<>(null);

    private ScrollBreak() {
    }

    /** Called as X starts, in each of its processes. */
    public static void install(Context context) {
        if (application != null || !(context instanceof Application app)) return;
        if (!app.getPackageName().equals(Application.getProcessName())) return;
        application = app;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle state) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
                restore();
                TIMER.onActivityStarted(now(), breakLength());
            }

            @Override
            public void onActivityResumed(Activity activity) {
                TIMER.pause();
                front = new WeakReference<>(MAIN_ACTIVITY.equals(activity.getClass().getName()) ? activity : null);
                tick();
            }

            @Override
            public void onActivityPaused(Activity activity) {
                if (front.get() != activity) return;
                // The cover stays, since the activity can still be visible.
                front = new WeakReference<>(null);
                MAIN.removeCallbacks(TICK);
                TIMER.pause();
            }

            @Override
            public void onActivityStopped(Activity activity) {
                if (TIMER.onActivityStopped(now())) save();
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle state) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }

    /** X opened or closed a screen, so the cover may have to go or come right now. */
    static void onScreenChanged() {
        MAIN.removeCallbacks(TICK);
        MAIN.post(TICK);
    }

    private static void tick() {
        MAIN.removeCallbacks(TICK);
        Activity activity = front.get();
        if (activity == null || activity.isFinishing()) return;

        long next = TICK_MS;
        try {
            int limit = ScrollBreakSettings.limitMinutes();
            if (limit == ScrollBreakSettings.OFF) {
                TIMER.reset();
                hide();
                next = IDLE_TICK_MS;
            } else {
                long now = now();
                boolean covered = OpenScreen.isCovered();
                if (TIMER.tick(now, covered, limit * 60_000L, breakLength())) save();

                long left = TIMER.left(now);
                if (left > 0 && covered) {
                    show(activity, left);
                } else {
                    hide();
                }
            }
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to run the scroll break", exception);
            hide();
        }
        MAIN.postDelayed(TICK, next);
    }

    private static void show(Activity activity, long left) {
        Window window = activity.getWindow();
        if (window == null || !(window.getDecorView() instanceof ViewGroup decor)) return;

        BreakCover shown = cover.get();
        boolean added = shown == null || shown.getParent() != decor;
        if (added) {
            hide();
            shown = new BreakCover(activity);
            cover = new WeakReference<>(shown);
            decor.addView(shown, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            hideKeyboard(activity, decor);
        } else if (decor.getChildAt(decor.getChildCount() - 1) != shown) {
            shown.bringToFront();
        }
        shown.findNavigationBar();
        shown.showLeft(left);
        if (added) shown.focusForScreenReader();
    }

    private static void hide() {
        BreakCover shown = cover.get();
        if (shown == null) return;
        cover = new WeakReference<>(null);
        if (shown.getParent() instanceof ViewGroup parent) parent.removeView(shown);
    }

    private static void hideKeyboard(Activity activity, View decor) {
        InputMethodManager keyboard = activity.getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(decor.getWindowToken(), 0);
    }

    private static void restore() {
        if (restored) return;
        restored = true;
        SharedPreferences store = store();
        TIMER.restore(
                new BreakTimer.Saved(
                        store.getLong(USED, 0),
                        store.getLong(BREAK_ENDS, 0),
                        store.getLong(HIDDEN_AT, 0)
                ),
                now(),
                System.currentTimeMillis(),
                breakLength()
        );
    }

    private static void save() {
        BreakTimer.Saved saved = TIMER.save(now(), System.currentTimeMillis());
        store().edit()
                .putLong(USED, saved.used())
                .putLong(BREAK_ENDS, saved.breakEnds())
                .putLong(HIDDEN_AT, saved.hiddenAt())
                .apply();
    }

    private static SharedPreferences store() {
        return application.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    private static long breakLength() {
        return ScrollBreakSettings.lengthMinutes() * 60_000L;
    }

    private static long now() {
        return SystemClock.elapsedRealtime();
    }
}
