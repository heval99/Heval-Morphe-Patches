package app.template.extension.truecaller;

import android.content.Context;
import android.content.res.Resources;
import android.util.Log;

import app.template.extension.hevalcontrols.AppContext;
import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Hide profile badges": the Truecaller user, Premium and Gold marks on photos and the "true" mark
 * next to names. Verified business and priority marks say who is calling, so they stay.
 */
@SuppressWarnings("unused")
public final class ProfileBadges {

    private static final String TAG = "Morphe-Truecaller";

    private static final String FEATURE = "truecaller.hide_profile_badges";

    /** The drawables of the marks this hides. */
    private static final String[] MARKS = { "ic_tcx_badge_user_24dp", "ic_tcx_badge_premium_24dp",
            "ic_tcx_badge_gold_no_bg_24dp", "ic_true_badge" };

    private static volatile int[] ids;

    private ProfileBadges() {
    }

    /** Patched into the two composables that draw a mark; {@code drawable} is the mark's resource id. */
    public static boolean isHidden(int drawable) {
        try {
            if (!HevalSettings.isEnabled(FEATURE)) return false;
            for (int id : ids()) {
                if (id == drawable && id != 0) return true;
            }
        } catch (Throwable failure) {
            Log.w(TAG, "Profile badge left as it is", failure);
        }
        return false;
    }

    /** Patched into the call log's name mark, an enum whose Verified business value stays. */
    public static boolean isHidden(Enum<?> badge) {
        return badge != null && "TRUE".equals(badge.name()) && HevalSettings.isEnabled(FEATURE);
    }

    /** The "true" mark takes a Boolean that shows it and a boxed resource id. */
    public static Boolean show(Boolean shown, Integer drawable) {
        return drawable != null && isHidden(drawable) ? Boolean.FALSE : shown;
    }

    private static int[] ids() {
        int[] found = ids;
        if (found == null) {
            final Context context = AppContext.currentApplication();
            if (context == null) return new int[0];
            final Resources resources = context.getResources();
            found = new int[MARKS.length];
            for (int index = 0; index < MARKS.length; index++) {
                found[index] = resources.getIdentifier(MARKS[index], "drawable", context.getPackageName());
            }
            ids = found;
        }
        return found;
    }
}
