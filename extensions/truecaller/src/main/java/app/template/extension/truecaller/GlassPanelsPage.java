package app.template.extension.truecaller;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** The "Glass panels" page of Patch settings: the look of the glass dial pad and search bar. */
@SuppressWarnings("unused")
public final class GlassPanelsPage {

    /** Positions in the colour array, the order HevalControlsActivity.pageColors writes. */
    private static final int SURFACE = 1, TEXT = 3, SECONDARY = 4, ACCENT = 5, OUTLINE = 7;

    private final Activity activity;

    private final Runnable close;

    private final Runnable restart;

    private final int[] colors;

    private GlassPanelsPage(Activity activity, Runnable close, Runnable restart, int[] colors) {
        this.activity = activity;
        this.close = close;
        this.restart = restart;
        this.colors = colors;
    }

    /** Called by the Patch settings screen (HevalControlsActivity.openPage) through reflection. */
    public static View create(Activity activity, Runnable close, Runnable restart, int[] hostColors) {
        return new GlassPanelsPage(activity, close, restart, hostColors).build();
    }

    private View build() {
        final LinearLayout page = column();
        final LinearLayout bar = new LinearLayout(this.activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(4), dp(4), dp(16), dp(4));
        final TextView back = text("\u2190", 22, this.colors[TEXT]);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back");
        back.setOnClickListener((view) -> this.close.run());
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        final TextView title = text("Glass panels", 20, this.colors[TEXT]);
        title.setAccessibilityHeading(true);
        title.setPadding(dp(8), 0, 0, 0);
        bar.addView(title);
        page.addView(bar);

        final LinearLayout content = column();
        content.setPadding(dp(16), dp(8), dp(16), dp(24));
        content.addView(text("For the glass dial pad and the glass search bar. Refraction, edge and grain follow "
                + "the Navigation bar page.", 14, this.colors[SECONDARY]));
        for (GlassPanelSetting setting : GlassPanelSetting.values()) {
            content.addView(slider(setting), spaced(20));
        }
        content.addView(button("Reset", () -> {
            for (GlassPanelSetting setting : GlassPanelSetting.values()) {
                setting.write(this.activity, setting.defaultValue);
                ((SeekBar) page.findViewWithTag(setting)).setProgress(setting.defaultValue);
            }
        }), spaced(28));
        content.addView(button("Restart Truecaller to apply", this.restart), spaced(12));
        final ScrollView scroll = new ScrollView(this.activity);
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    private View slider(GlassPanelSetting setting) {
        final LinearLayout row = column();
        final int start = setting.read(this.activity);
        final LinearLayout top = new LinearLayout(this.activity);
        top.addView(text(setting.title, 16, this.colors[TEXT]), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView value = text(setting.label(start), 14, this.colors[ACCENT]);
        top.addView(value);
        row.addView(top);
        row.addView(text(setting.description, 13, this.colors[SECONDARY]));
        final SeekBar bar = new SeekBar(this.activity);
        bar.setTag(setting);
        bar.setMax(setting.max);
        bar.setProgress(start);
        bar.setContentDescription(setting.title);
        bar.setMinimumHeight(dp(48));
        bar.setProgressTintList(ColorStateList.valueOf(this.colors[ACCENT]));
        bar.setThumbTintList(ColorStateList.valueOf(this.colors[ACCENT]));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                value.setText(setting.label(progress));
                if (fromUser) setting.write(GlassPanelsPage.this.activity, progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        row.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        return row;
    }

    private View button(String label, Runnable action) {
        final TextView button = text(label, 16, this.colors[TEXT]);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(52));
        final GradientDrawable shape = new GradientDrawable();
        shape.setColor(this.colors[SURFACE]);
        shape.setCornerRadius(dp(26));
        shape.setStroke(dp(2), this.colors[OUTLINE]);
        button.setBackground(shape);
        button.setOnClickListener((view) -> action.run());
        return button;
    }

    private LinearLayout column() {
        final LinearLayout column = new LinearLayout(this.activity);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private TextView text(String value, int sizeSp, int color) {
        final TextView text = new TextView(this.activity);
        text.setText(value);
        text.setTextSize(sizeSp);
        text.setTextColor(color);
        return text;
    }

    private LinearLayout.LayoutParams spaced(int topDp) {
        final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topDp);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * this.activity.getResources().getDisplayMetrics().density);
    }
}
