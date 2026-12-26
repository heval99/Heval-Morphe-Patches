package app.template.extension.samsungkeyboard.controls;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** When a clip with formatting is pasted as text only. */
public class PlainPasteTest {
    @Test
    public void onlyTextLosesItsFormattingAndOnlyWhenAsked() {
        assertEquals(0, PlainPaste.choose(1, "copied", true));
        assertEquals(1, PlainPaste.choose(1, "copied", false));
        assertEquals(7, PlainPaste.choose(7, "copied", false));
        // Already plain.
        assertEquals(0, PlainPaste.choose(0, "copied", false));
    }

    /** Plain text would paste nothing for a clip that is only a picture. */
    @Test
    public void aPictureStaysAPicture() {
        assertEquals(1, PlainPaste.choose(1, "", true));
        assertEquals(1, PlainPaste.choose(1, null, true));
    }
}
