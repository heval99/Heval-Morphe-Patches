package app.template.extension.truecaller.theme;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.TreeMap;

import org.junit.Test;

public class ThemeColourTest {

    private static final int[] BLUES = { 0xFF0A6CFF, 0xFF146FF5, 0xFFE6F0FF, 0xFF064199, 0xFF072756, 0xFFA1C5FB,
            0x0D0087FF, 0xFF1B4F7D, 0xFF5599DC, 0xFF072FFF, 0xFF25BEFF };

    private static final int[] ACCENTS = { 0xFFE53935, 0xFFFFEB3B, 0xFF43A047, 0xFF8E24AA, 0xFF000000, 0xFFFFFFFF,
            0xFF2196F3 };

    @Test
    public void bluesTakeTheHueAndKeepAlphaAndContrast() {
        for (int blue : BLUES) {
            assertTrue(Integer.toHexString(blue), AccentMath.isBrandBlue(blue));
            for (int accent : ACCENTS) {
                final int mapped = AccentMath.map(blue, accent);
                final String label = Integer.toHexString(blue) + " to " + Integer.toHexString(accent);
                assertEquals(label, blue >>> 24, mapped >>> 24);
                assertEquals(label, AccentMath.luminance(blue), AccentMath.luminance(mapped), 0.012);
            }
        }
        final float hue = AccentMath.toHsl(AccentMath.map(0xFF0A6CFF, 0xFF43A047))[0];
        assertEquals(AccentMath.toHsl(0xFF43A047)[0], hue, 2f);
    }

    @Test
    public void mappingTwiceChangesNothingMore() {
        for (int blue : BLUES) {
            for (int accent : ACCENTS) {
                final int once = AccentMath.map(blue, accent);
                final int twice = AccentMath.map(once, accent);
                for (int shift = 0; shift <= 16; shift += 8) {
                    assertEquals(once >> shift & 0xFF, twice >> shift & 0xFF, 3);
                }
            }
        }
    }

    @Test
    public void otherColoursStay() {
        for (int colour : new int[] { 0xFF000000, 0xFFFFFFFF, 0xFF202124, 0xFFE53935, 0xFF1B7A44, 0x00000000, 0xFF8D939B,
                0xFFD2D9F9, 0xFF26327E, 0xFFCCEDF1 }) {
            assertFalse(AccentMath.isBrandBlue(colour));
            assertEquals(colour, AccentMath.map(colour, 0xFFE53935));
        }
    }

    @Test
    public void hexColours() {
        assertEquals(Integer.valueOf(0xFFE53935), AccentMath.parse(" #e53935 "));
        assertEquals(Integer.valueOf(0xFF000000), AccentMath.parse("000000"));
        assertNull(AccentMath.parse("#fff"));
        assertNull(AccentMath.parse("green"));
        assertNull(AccentMath.parse(null));
    }

    @Test
    public void tableChunksAddUp() {
        final TreeMap<Integer, ColourTable.Entry> colours = new TreeMap<>();
        colours.put(0x7F060003, new ColourTable.Entry("tc_first", 0xFF112233));
        colours.put(0x7F060009, new ColourTable.Entry("tc_second", 0x80445566));
        final byte[] bytes = ColourTable.write("com.truecaller", colours);
        final ByteBuffer table = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(bytes.length, table.getInt(4));
        int at = 12;
        at += table.getInt(at + 4); // the empty global pool
        assertEquals(0x0200, table.getShort(at));
        assertEquals(bytes.length, at + table.getInt(at + 4));
        assertEquals(0x7F, table.getInt(at + 8));
        int chunk = at + table.getShort(at + 2);
        final int[] expected = { 0x0001, 0x0001, 0x0202, 0x0201 };
        for (int type : expected) {
            assertEquals(type, table.getShort(chunk));
            if (type == 0x0201) {
                assertEquals(6, table.get(chunk + 8));
                assertEquals(10, table.getInt(chunk + 12));
                final int entries = chunk + table.getInt(chunk + 16);
                final int second = entries + table.getInt(chunk + table.getShort(chunk + 2) + 4 * 9);
                assertEquals(0x80445566, table.getInt(second + 12));
                assertEquals(-1, table.getInt(chunk + table.getShort(chunk + 2)));
            }
            chunk += table.getInt(chunk + 4);
        }
        assertEquals(bytes.length, chunk);
    }
}
