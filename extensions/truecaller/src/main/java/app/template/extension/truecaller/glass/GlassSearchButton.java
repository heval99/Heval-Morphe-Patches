package app.template.extension.truecaller.glass;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * The round button beside the floating bar (#279). FloatingNavigationView lays it out, draws its
 * glass (a second GlassSurface with the bar's look) and moves it with the bar, so it hides and
 * returns with Hide on scroll and with the stock bar. This view only draws its icon and takes the
 * touch: the magnifier opens the search screen named in GlassConfig, the keypad clicks Truecaller's
 * own dial pad button (FloatingNavigationBar hides that button and passes it in as the dialer source).
 */
final class GlassSearchButton extends View {

    static final String DESCRIPTION = "Search";

    static final String DIALER_DESCRIPTION = "Dial pad";

    private static final float ICON_DP = 24f;

    private static final float STROKE_DP = 2f;

    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final float icon;

    private final boolean dialer;

    GlassSearchButton(Context context, boolean dialer) {
        super(context);
        this.dialer = dialer;
        this.icon = GlassUnits.dpExact(context, ICON_DP);
        if (dialer) {
            this.ink.setStyle(Paint.Style.FILL);
        } else {
            this.ink.setStyle(Paint.Style.STROKE);
            this.ink.setStrokeCap(Paint.Cap.ROUND);
            this.ink.setStrokeWidth(GlassUnits.dpExact(context, STROKE_DP));
        }
        setContentDescription(dialer ? DIALER_DESCRIPTION : DESCRIPTION);
        setClickable(true);
        setFocusable(true);
        setVisibility(View.GONE);
    }

    void setInk(int color) {
        if (this.ink.getColor() != color) {
            this.ink.setColor(color);
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (this.dialer) {
            drawKeypad(canvas);
            return;
        }
        // A magnifier in a 24dp box: lens circle up and to the left, handle down to the right.
        final float unit = this.icon / 24f;
        final float left = (getWidth() - this.icon) / 2f;
        final float top = (getHeight() - this.icon) / 2f;
        canvas.drawCircle(left + 10f * unit, top + 10f * unit, 6.5f * unit, this.ink);
        canvas.drawLine(left + 14.8f * unit, top + 14.8f * unit, left + 20f * unit, top + 20f * unit, this.ink);
    }

    /** Truecaller's keypad icon in a 24dp box: a 3x3 grid of dots with the zero dot centred below. */
    private void drawKeypad(Canvas canvas) {
        final float unit = this.icon / 24f;
        final float left = (getWidth() - this.icon) / 2f;
        final float top = (getHeight() - this.icon) / 2f;
        final float radius = 2f * unit;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                canvas.drawCircle(left + (6f + 6f * col) * unit, top + (3f + 6f * row) * unit, radius,
                        this.ink);
            }
        }
        canvas.drawCircle(left + 12f * unit, top + 21f * unit, radius, this.ink);
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        // The pressed glow is drawn by the bar, outside this view's display list.
        if (getParent() instanceof View parent) {
            parent.invalidate();
        }
    }
}
