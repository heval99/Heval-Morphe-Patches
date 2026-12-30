package app.template.extension.truecaller;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Solid filter chips": the selected chip takes the text colour with page coloured text, instead of
 * a blue tint. The colours are Compose's packed longs, only passed through.
 */
@SuppressWarnings("unused")
public final class FilterChips {

    private static final String FEATURE = "truecaller.solid_filter_chips";

    private FilterChips() {
    }

    /** The selected chip's fill; the arguments are the chip's colours in the order the app holds them. */
    public static long selectedFill(long fill, long selectedFill, long border, long selectedIcon, long text,
            long selectedText) {
        return HevalSettings.isEnabled(FEATURE) ? text : selectedFill;
    }

    /** The selected chip's text and icon colour. */
    public static long selectedInk(long fill, long selectedFill, long border, long selectedIcon, long text,
            long selectedText) {
        return HevalSettings.isEnabled(FEATURE) ? fill : selectedText;
    }
}
