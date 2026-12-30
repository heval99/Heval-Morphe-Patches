package app.template.extension.truecaller;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import app.template.extension.hevalcontrols.HevalSettings;
import app.template.extension.truecaller.glass.FloatingNavigationBar;

/**
 * "Glass dial pad": DialerActivity's bottom sheet (R.id.input_window) as a floating glass panel over
 * the call list, with the look set on the Navigation bar page. Only the drawables, colours and side
 * margins of the stock views change; keys, gestures and call buttons stay the app's own.
 *
 * <p>The sheet is a ViewStub the app inflates when the dial pad first opens, so it is looked up on
 * layout until it is there.
 */
final class GlassDialPad {

    /** Must match GLASS_DIAL_PAD in FloatingNavigationBarPatch.kt. */
    static final String FEATURE = "truecaller.glass_dial_pad";

    private static final String TAG = "Morphe-Truecaller";

    private static final int SIDE_MARGIN_DP = 10;

    private static final int KEY_RADIUS_DP = 32;

    private static final int DARK_KEY = 0x1CFFFFFF;

    private static final int LIGHT_KEY = 0x12000000;

    /** Flat call green; white on it has a contrast above 4.5:1. */
    private static final int CALL_GREEN = 0xFF1B7A44;

    private static final int CALL_INK = 0xFFFFFFFF;

    private GlassDialPad() {
    }

    static boolean isEnabled() {
        return HevalSettings.isEnabled(FEATURE);
    }

    /** Watches the dialer's content until its sheet is inflated, then styles it once. */
    static void install(Activity activity, View root) {
        final Resources resources = activity.getResources();
        final String pkg = activity.getPackageName();
        final int sheetId = resources.getIdentifier("input_window", "id", pkg);
        if (sheetId == 0) {
            Log.w(TAG, "Glass dial pad not applied: input_window not found");
            return;
        }
        final ViewTreeObserver.OnGlobalLayoutListener listener = new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                final View sheet = root.findViewById(sheetId);
                if (sheet == null) {
                    return;
                }
                root.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                try {
                    style(sheet, resources, pkg);
                } catch (Throwable failure) {
                    // The dialer must keep working with whatever was styled so far.
                    Log.e(TAG, "Glass dial pad not applied", failure);
                    HevalSettings.reportFailure(FEATURE, failure);
                }
            }
        };
        root.getViewTreeObserver().addOnGlobalLayoutListener(listener);
    }

    private static void style(View sheet, Resources resources, String pkg) {
        final Context context = sheet.getContext();
        final boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        if (!(sheet.getParent() instanceof ViewGroup parent)) {
            return;
        }
        // The page behind the sheet: its sibling that holds the call list. Never an ancestor, which
        // would draw the sheet into its own backdrop.
        final View source = directChild(parent, resources.getIdentifier("root", "id", pkg));
        if (source == null || source == sheet) {
            Log.w(TAG, "Glass dial pad not applied: the page behind it was not found");
            return;
        }
        final int fill = DialerInsetFill.themeColor(context, "tcx_backgroundTertiary",
                dark ? 0xFF202124 : 0xFFFFFFFF);
        // DialerActivity's window is transparent, so the page colour comes from the theme.
        final int page = DialerInsetFill.themeColor(context, "tcx_backgroundPrimary",
                dark ? 0xFF000000 : 0xFFFFFFFF);
        FloatingNavigationBar.glassPanel(sheet, source, fill, page);
        parent.setClipChildren(false); // the glass draws its shadow outside the sheet
        if (sheet.getLayoutParams() instanceof ViewGroup.MarginLayoutParams margins) {
            final int side = dp(context, SIDE_MARGIN_DP);
            margins.leftMargin = side;
            margins.rightMargin = side;
            sheet.setLayoutParams(margins);
        }
        hideDivider(sheet.findViewById(resources.getIdentifier("container_input", "id", pkg)));
        styleKeys(sheet.findViewById(resources.getIdentifier("dialpad", "id", pkg)), dark);
        for (String name : new String[] { "sim1_call", "sim2_call" }) {
            styleSimButton(sheet.findViewById(resources.getIdentifier(name, "id", pkg)), resources, pkg);
        }
        final View single = sheet.findViewById(resources.getIdentifier("tcx_call_button", "id", pkg));
        if (single instanceof ImageView button) {
            button.setBackgroundTintList(ColorStateList.valueOf(CALL_GREEN));
            button.setImageTintList(ColorStateList.valueOf(CALL_INK));
        }
    }

    private static View directChild(ViewGroup parent, int id) {
        for (int index = 0; id != 0 && index < parent.getChildCount(); index++) {
            if (parent.getChildAt(index).getId() == id) {
                return parent.getChildAt(index);
            }
        }
        return null;
    }

    /** The hairline between the number and the keys: the only plain View in the column. */
    private static void hideDivider(View column) {
        if (column instanceof ViewGroup group) {
            for (int index = 0; index < group.getChildCount(); index++) {
                if (group.getChildAt(index).getClass() == View.class) {
                    group.getChildAt(index).setVisibility(View.INVISIBLE);
                }
            }
        }
    }

    /** Each key's background is a ripple over one rounded rectangle; the ripple and its clip stay. */
    private static void styleKeys(View dialpad, boolean dark) {
        if (!(dialpad instanceof ViewGroup keys)) {
            return;
        }
        for (int index = 0; index < keys.getChildCount(); index++) {
            final Drawable background = keys.getChildAt(index).getBackground();
            if (background instanceof LayerDrawable layers && layers.getNumberOfLayers() > 0
                    && layers.getDrawable(0) instanceof GradientDrawable shape) {
                shape.mutate();
                shape.setColor(dark ? DARK_KEY : LIGHT_KEY);
                shape.setCornerRadius(dp(keys.getContext(), KEY_RADIUS_DP));
            }
        }
    }

    private static void styleSimButton(View button, Resources resources, String pkg) {
        if (button == null) {
            return;
        }
        final View label = button.findViewById(resources.getIdentifier("text", "id", pkg));
        final View icon = button.findViewById(resources.getIdentifier("simImage", "id", pkg));
        if (label instanceof TextView text) {
            text.setTextColor(CALL_INK);
        }
        if (icon instanceof ImageView image) {
            image.setImageTintList(ColorStateList.valueOf(CALL_INK));
        }
        if (button instanceof ViewGroup group && group.getChildCount() > 0) {
            // The CardView: its rounded background takes a tint, so no renamed app method is needed.
            group.getChildAt(0).setBackgroundTintList(ColorStateList.valueOf(CALL_GREEN));
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
