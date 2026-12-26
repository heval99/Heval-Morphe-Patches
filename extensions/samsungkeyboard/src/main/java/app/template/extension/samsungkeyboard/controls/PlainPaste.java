package app.template.extension.samsungkeyboard.controls;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Paste as plain text": a tap on a formatted text clip pastes only its text. The keyboard's card for such a clip already
 * has both ways; the patch lets it take the plain one (samsungkeyboard/features/ClipboardPatches.kt).
 */
@SuppressWarnings("unused")
public final class PlainPaste {
    static final String FEATURE = "samsungkeyboard.paste_plain";

    /** Where the card decides: [stock] is not 0 when it would paste with formatting, [text] is what the clip says. */
    public static int mode(int stock, String text) {
        try {
            return choose(stock, text, HevalSettings.isEnabled(FEATURE));
        } catch (Throwable failure) {
            HevalSettings.reportFailure(FEATURE, failure);
            return stock;
        }
    }

    /** A clip without text (only a picture) keeps the keyboard's own way, or nothing would be pasted. */
    static int choose(int stock, String text, boolean plain) {
        return plain && text != null && !text.isEmpty() ? 0 : stock;
    }

    private PlainPaste() { }
}
