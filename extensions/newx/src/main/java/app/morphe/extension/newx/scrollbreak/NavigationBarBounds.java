package app.morphe.extension.newx.scrollbreak;

import android.graphics.RectF;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.morphe.extension.newx.settings.NewXLogger;
import kotlin.jvm.functions.Function1;

/**
 * Knows where X's navigation bar is, from where Compose places it. X has a plain bar and, on wide
 * windows, a rail at the side, which are followed by their buttons. Its floating bar is followed as a
 * whole, since it shrinks to the button of the open tab while the user scrolls.
 */
public final class NavigationBarBounds {
    /** A bar whose buttons take up this much of the window's width reaches its edges. */
    private static final float FULL_WIDTH = 0.95f;

    private static final Map<Object, Placed> BUTTONS = new ConcurrentHashMap<>();
    private static final Placed FLOATING_BAR = new Placed();

    /** The part of the window that a break leaves open. */
    record Region(float left, float top, float right, float bottom, boolean floating) {
    }

    private NavigationBarBounds() {
    }

    /** Called with the Compose modifier of a navigation bar button. */
    public static Object trackButton(Object modifier, Object tab) {
        try {
            // The same callback every time, or Compose takes it for a new modifier.
            return onPlaced(modifier, BUTTONS.computeIfAbsent(tab, ignored -> new Placed()));
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to follow a navigation bar button", exception);
            return modifier;
        }
    }

    /** Called with the Compose modifier of the floating navigation bar. */
    public static Object trackFloatingBar(Object modifier) {
        try {
            return onPlaced(modifier, FLOATING_BAR);
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to follow the floating navigation bar", exception);
            return modifier;
        }
    }

    /** Where the bar is in the window now, or null while X shows none. */
    @Nullable
    static Region find(int windowWidth, int windowHeight, float padding) {
        RectF floating = FLOATING_BAR.bounds();
        if (floating != null) {
            return new Region(floating.left, floating.top, floating.right, floating.bottom, true);
        }

        float left = Float.MAX_VALUE;
        float top = Float.MAX_VALUE;
        float right = -Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        for (Placed button : BUTTONS.values()) {
            RectF bounds = button.bounds();
            if (bounds == null) continue;
            left = Math.min(left, bounds.left);
            top = Math.min(top, bounds.top);
            right = Math.max(right, bounds.right);
            bottom = Math.max(bottom, bounds.bottom);
        }
        return region(left, top, right, bottom, windowWidth, windowHeight, padding);
    }

    @Nullable
    static Region region(
            float left,
            float top,
            float right,
            float bottom,
            int windowWidth,
            int windowHeight,
            float padding
    ) {
        left = Math.max(left, 0);
        top = Math.max(top, 0);
        right = Math.min(right, windowWidth);
        bottom = Math.min(bottom, windowHeight);
        if (left >= right || top >= bottom) return null;

        if (bottom - top > right - left) {
            // A rail, along the whole side it is at.
            return left < windowWidth - right
                    ? new Region(0, 0, right + padding, windowHeight, false)
                    : new Region(left - padding, 0, windowWidth, windowHeight, false);
        }
        if (right - left >= windowWidth * FULL_WIDTH) {
            return new Region(0, top, windowWidth, windowHeight, false);
        }
        return new Region(
                Math.max(left - padding, 0),
                Math.max(top - padding, 0),
                Math.min(right + padding, windowWidth),
                Math.min(bottom + padding, windowHeight),
                true
        );
    }

    /** Compose calls this whenever it places the button or bar. */
    private static final class Placed implements Function1<Object, Object> {
        private volatile WeakReference<Object> coordinates = new WeakReference<>(null);

        @Override
        public Object invoke(Object placed) {
            if (coordinates.get() != placed) coordinates = new WeakReference<>(placed);
            return null;
        }

        @Nullable
        RectF bounds() {
            Object placed = coordinates.get();
            if (placed == null) return null;
            try {
                Object bounds = boundsInWindow(placed);
                RectF rect = new RectF(left(bounds), top(bounds), right(bounds), bottom(bounds));
                return rect.isEmpty() ? null : rect;
            } catch (RuntimeException removed) {
                // Compose throws for something that is no longer on screen.
                return null;
            }
        }
    }

    // The patch replaces the bodies below with calls to X's copy of Compose.

    private static Object onPlaced(Object modifier, Function1<Object, Object> callback) {
        return modifier;
    }

    /** A Compose rectangle with the visible part of a button or bar. */
    private static Object boundsInWindow(Object coordinates) {
        throw new IllegalStateException();
    }

    private static float left(Object rect) {
        return 0;
    }

    private static float top(Object rect) {
        return 0;
    }

    private static float right(Object rect) {
        return 0;
    }

    private static float bottom(Object rect) {
        return 0;
    }
}
