/*
 * Copyright 2026 HushGram contributors
 * https://github.com/SysAdminDoc/HushGram
 *
 * Ported to NewX and modified by piko. See the included NOTICE file.
 */
package app.morphe.extension.newx.scrollbreak;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.Locale;

import app.morphe.extension.newx.ui.Theme;
import app.morphe.extension.shared.StringRef;

/**
 * The break screen: what it is, and a countdown. It takes every touch except those on the navigation
 * bar, which shows through it.
 *
 * <p>A screen reader hears the minutes left, once for each minute, and not the seconds.
 */
final class BreakCover extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    private static final int BACKGROUND = 0xF2181C24;
    private static final int STRONG_TEXT = 0xFFECEFF4;
    private static final int SOFT_TEXT = 0xFFB8C0CC;
    /** Room that a floating navigation bar has around its buttons. */
    private static final float FLOATING_BAR_PADDING_DP = 4f;
    /** The corners of X's floating bar, which is round on both sides unless something is stacked on it. */
    private static final float FLOATING_BAR_MAX_RADIUS_DP = 32f;

    private final TextView title;
    private final TextView countdown;
    private final Path openPath = new Path();
    @Nullable private NavigationBarBounds.Region open;
    private long minutesSaid;

    BreakCover(Context context) {
        super(context);
        setBackgroundColor(BACKGROUND);
        setClickable(true);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        int side = Theme.dpToPx(context, 32f);
        column.setPadding(side, 0, side, 0);

        title = text(context, StringRef.str("piko_newx_scroll_break_cover_title"), 22, STRONG_TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        column.addView(title);

        TextView body = text(context, StringRef.str("piko_newx_scroll_break_cover_body"), 15, SOFT_TEXT);
        body.setPadding(0, Theme.dpToPx(context, 12f), 0, Theme.dpToPx(context, 20f));
        column.addView(body);

        countdown = text(context, "", 40, STRONG_TEXT);
        countdown.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        column.addView(countdown);

        addView(column, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        ));
        setAccessibilityPaneTitle(title.getText());
    }

    void focusForScreenReader() {
        title.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null);
    }

    @SuppressWarnings("deprecation")
    void showLeft(long left) {
        String time = clockText(left);
        if (!time.contentEquals(countdown.getText())) countdown.setText(time);

        long minutes = minutesLeft(left);
        if (minutes == minutesSaid) return;
        String said = minutes == 1
                ? StringRef.str("piko_newx_scroll_break_cover_one_minute_left")
                : StringRef.str("piko_newx_scroll_break_cover_minutes_left", minutes);
        setContentDescription(said);
        // The pane's title is said as it shows.
        if (minutesSaid != 0) announceForAccessibility(said);
        minutesSaid = minutes;
    }

    /** "4:59", rounded up so that it never reads 0:00. */
    static String clockText(long left) {
        long seconds = Math.max(0, (left + 999) / 1000);
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    static long minutesLeft(long left) {
        return Math.max(1, (left + 59_999) / 60_000);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    /** The bar moves and goes without notice, so look for it before every frame. */
    @Override
    public boolean onPreDraw() {
        findNavigationBar();
        return true;
    }

    void findNavigationBar() {
        NavigationBarBounds.Region found = getWidth() == 0 ? null : NavigationBarBounds.find(
                getWidth(),
                getHeight(),
                Theme.dpToPx(getContext(), FLOATING_BAR_PADDING_DP)
        );
        if (found == null ? open == null : found.equals(open)) return;
        open = found;
        openPath.reset();
        if (found != null) {
            float radius = found.floating()
                    ? Math.min((found.bottom() - found.top()) / 2, Theme.dpToPx(getContext(), FLOATING_BAR_MAX_RADIUS_DP))
                    : 0;
            openPath.addRoundRect(
                    found.left(), found.top(), found.right(), found.bottom(), radius, radius, Path.Direction.CW
            );
        }
        invalidate();
    }

    @Override
    public void draw(Canvas canvas) {
        int saved = canvas.save();
        if (open != null) canvas.clipOutPath(openPath);
        super.draw(canvas);
        canvas.restoreToCount(saved);
    }

    /** A touch that starts on the navigation bar goes past this view to it. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && isOpenAt(event.getX(), event.getY())) return false;
        super.dispatchTouchEvent(event);
        return true;
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return !isOpenAt(event.getX(), event.getY());
    }

    private boolean isOpenAt(float x, float y) {
        NavigationBarBounds.Region region = open;
        return region != null && x >= region.left() && x < region.right() && y >= region.top() && y < region.bottom();
    }

    private static TextView text(Context context, String words, int sizeSp, int color) {
        TextView view = new TextView(context);
        view.setText(words);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        return view;
    }
}
