package app.template.extension.truecaller;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import app.template.extension.hevalcontrols.HevalSettings;
import app.template.extension.truecaller.glass.FloatingNavigationBar;

/**
 * "Glass search bar": the search card above the main tabs as a glass capsule. The page never scrolls
 * behind it, so it has the glass tint, edge and shadow, and nothing to blur.
 */
public final class GlassSearchBar {

    /** Must match GLASS_SEARCH_BAR in FloatingNavigationBarPatch.kt. */
    private static final String FEATURE = "truecaller.glass_search_bar";

    private static final String TAG = "Morphe-Truecaller";

    private GlassSearchBar() {
    }

    /** Patched into the Calls screen, which draws a 12 dp cornered shadow behind its search bar. */
    public static float elevation(float stock) {
        return HevalSettings.isEnabled(FEATURE) ? 0f : stock;
    }

    /** Patched into SearchBarView.onAttachedToWindow; the main screen creates one bar for Calls and one for the rest. */
    public static void install(View card) {
        if (!HevalSettings.isEnabled(FEATURE)) {
            return;
        }
        try {
            final Context context = card.getContext();
            final Resources resources = context.getResources();
            final String pkg = context.getPackageName();
            final boolean dark = (resources.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            FloatingNavigationBar.glassPanel(card, null,
                    DialerInsetFill.themeColor(context, "tcx_backgroundTertiary", dark ? 0xFF202124 : 0xFFFFFFFF),
                    DialerInsetFill.themeColor(context, "tcx_backgroundPrimary", dark ? 0xFF000000 : 0xFFFFFFFF));
            card.setClipToOutline(false); // the glass draws its shadow outside the card
            if (card.getParent() instanceof ViewGroup parent) {
                parent.setClipChildren(false);
                if (parent.getParent() instanceof ViewGroup appBar) {
                    appBar.setClipChildren(false);
                }
            }
            // The toolbar inside paints its own square background over the card.
            final View toolbar = card.findViewById(resources.getIdentifier("main_header_view", "id", pkg));
            if (toolbar != null) {
                toolbar.setBackgroundColor(Color.TRANSPARENT);
            }
        } catch (Throwable failure) {
            // The search bar works the same with its stock look.
            Log.e(TAG, "Glass search bar not applied", failure);
            HevalSettings.reportFailure(FEATURE, failure);
        }
    }
}
