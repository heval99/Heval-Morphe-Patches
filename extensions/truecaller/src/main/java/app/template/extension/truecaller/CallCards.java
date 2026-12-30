package app.template.extension.truecaller;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Call log cards": each row of the call log as a flat rounded card. The app's Compose types are
 * renamed, so they pass through as Objects; the patch writes the bodies of {@link #inset} and
 * {@link #rounded}, which call the app's own padding modifier and rounded shape.
 */
@SuppressWarnings("unused")
public final class CallCards {

    private static final String FEATURE = "truecaller.call_log_cards";

    private static final float SIDE_DP = 10f;

    /** Above and below each card, so two cards are 4 dp apart. */
    private static final float GAP_DP = 2f;

    private static final float RADIUS_DP = 20f;

    private static final int DARK_CARD = 0xFF141416;

    private static final int LIGHT_CARD = 0xFFF3F3F5;

    private CallCards() {
    }

    /** The row's modifier just before its background: with the switch on, inset from the screen edge. */
    public static Object modifier(Object modifier) {
        return HevalSettings.isEnabled(FEATURE) ? inset(modifier, SIDE_DP, GAP_DP) : modifier;
    }

    /** The background's shape: a rectangle in the stock app. */
    public static Object shape(Object shape) {
        return HevalSettings.isEnabled(FEATURE) ? rounded(RADIUS_DP) : shape;
    }

    /** The background's colour, a Compose Color: sRGB ARGB in the upper half of the long. */
    public static long colour(long page) {
        if (!HevalSettings.isEnabled(FEATURE)) return page;
        final int argb = (int) (page >>> 32);
        final int brightness = (argb >> 16 & 0xFF) + (argb >> 8 & 0xFF) + (argb & 0xFF);
        return (long) (brightness < 384 ? DARK_CARD : LIGHT_CARD) << 32;
    }

    /** Written by the patch: Modifier.padding(horizontal, vertical). */
    private static Object inset(Object modifier, float horizontal, float vertical) {
        return modifier;
    }

    /** Written by the patch: RoundedCornerShape(radius). */
    private static Object rounded(float radius) {
        throw new IllegalStateException("Not patched");
    }
}
