package app.template.extension.truecaller.theme;

/**
 * Moves Truecaller's brand blues to another hue. Each blue keeps its alpha and its WCAG luminance, so
 * text keeps the contrast it has in the stock app; only hue and (downwards) saturation change. Mapping
 * an already mapped colour changes nothing more, since some colours pass both hooks.
 */
final class AccentMath {

    private static final float MIN_HUE = 203f;

    private static final float MAX_HUE = 226f;

    private static final float MIN_SATURATION = 0.45f;

    /** The two ends of the brand's ring around photos, outside the hue range that avatar colours border on. */
    private static final int RING_START = 0x072FFF;

    private static final int RING_END = 0x25BEFF;

    private static final int STEPS = 24;

    private AccentMath() {
    }

    /** Whether {@code argb} belongs to the brand blue family (its tints and shades included). */
    static boolean isBrandBlue(int argb) {
        final int rgb = argb & 0xFFFFFF;
        if ((argb >>> 24) != 0 && (rgb == RING_START || rgb == RING_END)) {
            return true;
        }
        final float[] hsl = toHsl(argb);
        return (argb >>> 24) != 0 && hsl[0] >= MIN_HUE && hsl[0] <= MAX_HUE && hsl[1] >= MIN_SATURATION
                && hsl[2] > 0.03f && hsl[2] < 0.99f;
    }

    /** {@code argb} in the hue of {@code accent} when it is a brand blue, otherwise unchanged. */
    static int map(int argb, int accent) {
        if (!isBrandBlue(argb)) {
            return argb;
        }
        final float[] target = toHsl(accent);
        final float saturation = Math.min(toHsl(argb)[1], target[1]);
        final double wanted = luminance(argb);
        float low = 0f;
        float high = 1f;
        for (int step = 0; step < STEPS; step++) {
            final float middle = (low + high) / 2f;
            if (luminance(fromHsl(target[0], saturation, middle)) < wanted) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return (argb & 0xFF000000) | (fromHsl(target[0], saturation, high) & 0xFFFFFF);
    }

    /** {@code #RRGGBB} or {@code RRGGBB} as an opaque colour, or null when it is not one. */
    static Integer parse(String text) {
        final String hex = text == null ? "" : text.trim().replaceFirst("^#", "");
        return hex.matches("[0-9a-fA-F]{6}") ? (Integer) (0xFF000000 | Integer.parseInt(hex, 16)) : null;
    }

    static double luminance(int rgb) {
        return 0.2126 * linear(rgb >> 16) + 0.7152 * linear(rgb >> 8) + 0.0722 * linear(rgb);
    }

    private static double linear(int channel) {
        final double value = (channel & 0xFF) / 255.0;
        return value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    static float[] toHsl(int rgb) {
        final float red = (rgb >> 16 & 0xFF) / 255f;
        final float green = (rgb >> 8 & 0xFF) / 255f;
        final float blue = (rgb & 0xFF) / 255f;
        final float max = Math.max(red, Math.max(green, blue));
        final float min = Math.min(red, Math.min(green, blue));
        final float range = max - min;
        final float lightness = (max + min) / 2f;
        if (range == 0f) {
            return new float[] { 0f, 0f, lightness };
        }
        final float hue;
        if (max == red) {
            hue = ((green - blue) / range + 6f) % 6f;
        } else if (max == green) {
            hue = (blue - red) / range + 2f;
        } else {
            hue = (red - green) / range + 4f;
        }
        return new float[] { hue * 60f, range / (1f - Math.abs(2f * lightness - 1f)), lightness };
    }

    static int fromHsl(float hue, float saturation, float lightness) {
        final float chroma = (1f - Math.abs(2f * lightness - 1f)) * saturation;
        return 0xFF000000 | channel(0, hue, chroma, lightness) << 16 | channel(8, hue, chroma, lightness) << 8
                | channel(4, hue, chroma, lightness);
    }

    private static int channel(int offset, float hue, float chroma, float lightness) {
        final float k = (offset + hue / 30f) % 12f;
        final float value = lightness - chroma / 2f * Math.max(-1f, Math.min(1f, Math.min(k - 3f, 9f - k)));
        return Math.max(0, Math.min(255, Math.round(value * 255f)));
    }
}
