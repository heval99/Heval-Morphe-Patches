package app.template.extension.truecaller;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

/**
 * Fills the bottom system bar strip of the dial pad screen (DialerActivity).
 *
 * <p>DialerActivity is translucent: its root view is padded by the system bar insets, and the
 * system navigation bar strip below that padding is transparent. Stock Truecaller shows its bottom
 * bar in that strip, but the floating bar leaves the page running to the bottom of the screen, so
 * the bottom of the list shows through under the dial pad as a gap.
 *
 * <p>Registered only when the floating bar is installed. On DialerActivity it gives the root a
 * background that paints the dialer's own background colour in the insets and the dial pad sheet
 * colour (tcx_backgroundTertiary, the app's navigation bar colour too) in the bottom strip, so the
 * dial pad looks like it reaches the bottom edge.
 */
public final class DialerInsetFill {

    private static final String TAG = "Morphe-Truecaller";

    private static final String DIALER_ACTIVITY = "com.truecaller.dialer.ui.DialerActivity";

    private static boolean registered;

    private DialerInsetFill() {
    }

    /** Registers the activity callbacks once, when the floating bar is installed. */
    public static void install(Context context) {
        synchronized (DialerInsetFill.class) {
            if (registered) {
                return;
            }
            final Context applicationContext = context.getApplicationContext();
            if (!(applicationContext instanceof Application application)) {
                return;
            }
            application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override
                public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                    apply(activity);
                }

                @Override
                public void onActivityStarted(Activity activity) {
                }

                @Override
                public void onActivityResumed(Activity activity) {
                    apply(activity);
                }

                @Override
                public void onActivityPaused(Activity activity) {
                }

                @Override
                public void onActivityStopped(Activity activity) {
                }

                @Override
                public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
                }

                @Override
                public void onActivityDestroyed(Activity activity) {
                }
            });
            registered = true;
        }
    }

    private static void apply(Activity activity) {
        if (!DIALER_ACTIVITY.equals(activity.getClass().getName())) {
            return;
        }
        try {
            final View content = activity.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup group) || group.getChildCount() == 0) {
                return;
            }
            final View root = group.getChildAt(0);
            if (root.getBackground() instanceof InsetFillDrawable existing) {
                existing.setStripHeight(root.getPaddingBottom());
                return;
            }
            // The app inflates its dialer with its chosen theme (dark or light), not the activity's
            // manifest theme, so read the colours from the root's themed context.
            final Context themed = root.getContext();
            final boolean dark = (themed.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            final int base = themeColor(themed, "tcx_backgroundPrimary", dark ? 0xFF000000 : 0xFFFFFFFF);
            final int strip = themeColor(themed, "tcx_backgroundTertiary", dark ? 0xFF202124 : 0xFFFFFFFF);
            final boolean glass = GlassDialPad.isEnabled();
            // A floating glass sheet ends above the gesture bar, so the strip under it is page, not sheet.
            final InsetFillDrawable background = new InsetFillDrawable(base, glass ? base : strip,
                    root.getPaddingBottom());
            root.setBackground(background);
            root.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                final int padding = view.getPaddingBottom();
                if (padding != background.stripHeight()) {
                    background.setStripHeight(padding);
                    view.invalidate();
                }
            });
            if (glass) {
                GlassDialPad.install(activity, root);
            }
        } catch (Throwable failure) {
            // A missing background only leaves the stock look; it must never break the dialer.
            Log.w(TAG, "Dial pad inset fill not applied", failure);
        }
    }

    static int themeColor(Context context, String attrName, int fallback) {
        final Resources resources = context.getResources();
        final int attr = resources.getIdentifier(attrName, "attr", context.getPackageName());
        if (attr == 0) {
            return fallback;
        }
        final TypedValue value = new TypedValue();
        if (!context.getTheme().resolveAttribute(attr, value, true)) {
            return fallback;
        }
        if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return value.data;
        }
        if (value.resourceId != 0) {
            try {
                return context.getColor(value.resourceId);
            } catch (Throwable ignored) {
                // Use the fallback below.
            }
        }
        return fallback;
    }

    /** The dialer background with the bottom inset strip painted in the dial pad sheet's colour. */
    private static final class InsetFillDrawable extends android.graphics.drawable.Drawable {

        private final Paint basePaint = new Paint();

        private final Paint stripPaint = new Paint();

        private int stripHeight;

        InsetFillDrawable(int baseColor, int stripColor, int stripHeight) {
            this.basePaint.setColor(baseColor);
            this.stripPaint.setColor(stripColor);
            this.stripHeight = Math.max(0, stripHeight);
        }

        int stripHeight() {
            return this.stripHeight;
        }

        void setStripHeight(int stripHeight) {
            final int height = Math.max(0, stripHeight);
            if (height != this.stripHeight) {
                this.stripHeight = height;
                invalidateSelf();
            }
        }

        @Override
        public void draw(Canvas canvas) {
            final Rect bounds = getBounds();
            canvas.drawRect(bounds, this.basePaint);
            if (this.stripHeight > 0) {
                canvas.drawRect(bounds.left, bounds.bottom - this.stripHeight, bounds.right, bounds.bottom,
                        this.stripPaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
