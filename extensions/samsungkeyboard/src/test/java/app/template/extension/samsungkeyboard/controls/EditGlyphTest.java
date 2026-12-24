package app.template.extension.samsungkeyboard.controls;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The icon strokes are well formed and stay on their grid. */
public class EditGlyphTest {
    @Test
    public void everyStrokeIsALineOnTheGrid() {
        String[] glyphs = {EditGlyph.CLOSE, EditGlyph.LEFT, EditGlyph.RIGHT, EditGlyph.START, EditGlyph.END,
                EditGlyph.SELECT, EditGlyph.SELECT_ALL, EditGlyph.COPY, EditGlyph.PASTE};
        for (String glyph : glyphs) {
            for (String stroke : glyph.split(" ")) {
                float[][] points = EditGlyph.points(stroke);
                assertTrue(stroke, points.length >= 2);
                for (float[] point : points) {
                    assertTrue(stroke, point[0] >= 2 && point[0] <= EditGlyph.GRID - 2);
                    assertTrue(stroke, point[1] >= 2 && point[1] <= EditGlyph.GRID - 2);
                }
            }
        }
    }
}
