package app.template.extension.samsungkeyboard.controls;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/**
 * The icons of the text editing buttons, drawn as lines on a 24 x 24 grid: strokes separated by spaces, each a list of
 * "x,y" points joined by "-".
 */
final class EditGlyph extends Drawable {
    static final String CLOSE = "6,6-18,18 18,6-6,18";
    static final String LEFT = "20,12-4,12 10,6-4,12-10,18";
    static final String RIGHT = "4,12-20,12 14,6-20,12-14,18";
    static final String START = "4,5-4,19 20,12-8,12 13,7-8,12-13,17";
    static final String END = "20,5-20,19 4,12-16,12 11,7-16,12-11,17";
    /** A text cursor next to a selected word. */
    static final String SELECT = "4,4-10,4 7,4-7,20 4,20-10,20 12,8-20,8-20,16-12,16-12,8";
    /** Lines of text inside a selection. */
    static final String SELECT_ALL = "4,4-20,4-20,20-4,20-4,4 8,9-16,9 8,12-16,12 8,15-13,15";
    static final String COPY = "9,9-20,9-20,20-9,20-9,9 15,5-15,4-4,4-4,15-5,15";
    static final String PASTE = "9,5-5,5-5,20-19,20-19,5-15,5 9,3-15,3-15,7-9,7-9,3 9,12-15,12 9,16-13,16";

    static final float GRID = 24f;

    private final Path path = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;

    EditGlyph(String strokes, int color, int size) {
        this.size = size;
        for (String stroke : strokes.split(" ")) {
            float[][] points = points(stroke);
            path.moveTo(points[0][0], points[0][1]);
            for (int i = 1; i < points.length; i++) path.lineTo(points[i][0], points[i][1]);
        }
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** The points of one stroke. */
    static float[][] points(String stroke) {
        String[] parts = stroke.split("-");
        float[][] points = new float[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            String[] xy = parts[i].split(",");
            points[i] = new float[] {Float.parseFloat(xy[0]), Float.parseFloat(xy[1])};
        }
        return points;
    }

    @Override
    public void draw(Canvas canvas) {
        int save = canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.scale(getBounds().width() / GRID, getBounds().height() / GRID);
        canvas.drawPath(path, paint);
        canvas.restoreToCount(save);
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
