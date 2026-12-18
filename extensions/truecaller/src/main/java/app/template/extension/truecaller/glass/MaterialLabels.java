package app.template.extension.truecaller.glass;

import android.util.Log;
import android.view.View;

import java.lang.reflect.Method;

/**
 * Lays Material's bottom bar out without labels while the floating bar's labels are off, through
 * NavigationBarView's public setLabelVisibilityMode (its name survives R8 in the app; looked up at
 * run time, so a missing method only leaves the older behaviour in place).
 *
 * <p>Material re-applies each tab's icon position on every selection change, inside a delayed
 * AutoTransition on its menu view. With Material still in a labelled mode it moved the icon back to
 * the labelled position and the bar re-centred it a frame later, so the transition animated the
 * icon up and back (the icon jump). In Material's own unlabelled mode both sides agree.
 */
final class MaterialLabels {
    private static final String TAG = "Morphe-Glass";

    /** The stock mode, saved when the bar switched Material to unlabelled. */
    private int stockMode;

    /** Material is in unlabelled mode because of the bar. */
    private boolean unlabelled;

    /** Nothing to manage: no such Material method, or the app already shows no labels. */
    private boolean inactive;

    /**
     * Matches Material's mode to the labels setting; true when it changed the mode (Material lays
     * the tabs out again, so the current frame is skipped).
     */
    boolean follow(View navigation, boolean showLabels) {
        if (this.inactive || navigation == null || showLabels != this.unlabelled) {
            return false;
        }
        try {
            final Method setMode = navigation.getClass().getMethod("setLabelVisibilityMode", int.class);
            if (showLabels) {
                setMode.invoke(navigation, this.stockMode);
                this.unlabelled = false;
                return true;
            }
            final Object stock = navigation.getClass().getMethod("getLabelVisibilityMode").invoke(navigation);
            if (!(stock instanceof Integer mode) || mode == GlassConfig.LABEL_VISIBILITY_UNLABELED) {
                this.inactive = true;
                return false;
            }
            setMode.invoke(navigation, GlassConfig.LABEL_VISIBILITY_UNLABELED);
            this.stockMode = mode;
            this.unlabelled = true;
            return true;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            // Not a Material NavigationBarView (or renamed): labels are still hidden by NavigationTabs.
            this.inactive = true;
            this.unlabelled = false;
            Log.w(TAG, "Material label mode not available: " + unavailable);
            return false;
        }
    }
}
