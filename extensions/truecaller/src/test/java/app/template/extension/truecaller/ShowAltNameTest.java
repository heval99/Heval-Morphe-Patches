package app.template.extension.truecaller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ShowAltNameTest {
    @Test
    public void featureOffReturnsNull() {
        assertNull(ShowAltName.altName(false, "Truecaller Name", "Saved Name"));
    }

    @Test
    public void nullAltNameReturnsNull() {
        assertNull(ShowAltName.altName(true, null, "Saved Name"));
    }

    @Test
    public void blankAltNameReturnsNull() {
        assertNull(ShowAltName.altName(true, "", "Saved Name"));
        assertNull(ShowAltName.altName(true, "  ", "Saved Name"));
    }

    @Test
    public void sameNameReturnsNull() {
        assertNull(ShowAltName.altName(true, "Saved Name", " saved name "));
    }

    @Test
    public void differentNameIsTrimmed() {
        assertEquals("Truecaller Name", ShowAltName.altName(true, "  Truecaller Name ", "Saved Name"));
    }

    @Test
    public void missingSavedNameKeepsTheName() {
        assertEquals("Truecaller Name", ShowAltName.altName(true, "Truecaller Name", null));
    }
}
