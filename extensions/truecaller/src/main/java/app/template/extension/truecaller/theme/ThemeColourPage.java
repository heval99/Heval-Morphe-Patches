package app.template.extension.truecaller.theme;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The "Theme colour" page of Patch settings: presets, a hex colour, a preview and a way back to stock. */
@SuppressWarnings("unused")
public final class ThemeColourPage {

    private static final int STOCK_BLUE = 0xFF0A6CFF;

    private static final int COLUMNS = 4;

    private static final String[] NAMES = { "Truecaller blue", "Red", "Orange", "Green", "Teal", "Purple", "Pink",
            "Graphite" };

    /** The presets in the order of NAMES; null is Truecaller's own blue. */
    private static final Integer[] COLOURS = { null, 0xFFE53935, 0xFFF57C00, 0xFF2E9E4F, 0xFF00897B, 0xFF7E57C2,
            0xFFD81B78, 0xFF5F6368 };

    /** Positions in the colour array, the order HevalControlsActivity.pageColors writes. */
    private static final int SURFACE = 1, TEXT = 3, SECONDARY = 4, OUTLINE = 7;

    private final Activity activity;

    private final Runnable close;

    private final Runnable restart;

    private final int[] colors;

    private final View[] swatches = new View[COLOURS.length];

    private final TextView[] samples = new TextView[3];

    private EditText hex;

    private TextView error;

    private boolean filling;

    private ThemeColourPage(Activity activity, Runnable close, Runnable restart, int[] colors) {
        this.activity = activity;
        this.close = close;
        this.restart = restart;
        this.colors = colors;
    }

    /** Called by the Patch settings screen (HevalControlsActivity.openPage) through reflection. */
    public static View create(Activity activity, Runnable close, Runnable restart, int[] hostColors) {
        return new ThemeColourPage(activity, close, restart, hostColors).build();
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
        final TextView title = text("Theme colour", 20, this.colors[TEXT]);
        title.setAccessibilityHeading(true);
        title.setPadding(dp(8), 0, 0, 0);
        bar.addView(title);
        page.addView(bar);

        final LinearLayout content = column();
        content.setPadding(dp(16), dp(8), dp(16), dp(24));
        content.addView(text("Replaces Truecaller's blue. Very light or dark colours are adjusted so text stays "
                + "readable, and some pictures stay blue.", 14, this.colors[SECONDARY]));
        content.addView(preview(), spaced(16));
        for (int start = 0; start < COLOURS.length; start += COLUMNS) {
            final LinearLayout row = new LinearLayout(this.activity);
            for (int index = start; index < start + COLUMNS; index++) {
                row.addView(swatch(index), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            content.addView(row, spaced(12));
        }
        content.addView(text("Your own colour", 16, this.colors[TEXT]), spaced(24));
        content.addView(hexField(), spaced(8));
        this.error = text("Use six digits, for example #2E9E4F.", 13, this.colors[SECONDARY]);
        content.addView(this.error, spaced(6));
        final TextView apply = text("Restart Truecaller to apply", 16, this.colors[TEXT]);
        apply.setGravity(Gravity.CENTER);
        apply.setMinHeight(dp(52));
        apply.setBackground(shape(this.colors[SURFACE], 26, this.colors[OUTLINE]));
        apply.setOnClickListener((view) -> this.restart.run());
        content.addView(apply, spaced(24));

        final ScrollView scroll = new ScrollView(this.activity);
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        show(ThemeColour.picked(this.activity), true);
        return page;
    }

    /** The colours the app will really use: a button, a tinted chip and dark mode's button. */
    private View preview() {
        final LinearLayout row = new LinearLayout(this.activity);
        final String[] labels = { "Light", "Tint", "Dark" };
        for (int index = 0; index < this.samples.length; index++) {
            final TextView sample = text(labels[index], 15, Color.WHITE);
            sample.setGravity(Gravity.CENTER);
            sample.setMinHeight(dp(48));
            this.samples[index] = sample;
            final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            params.setMarginEnd(index < this.samples.length - 1 ? dp(8) : 0);
            row.addView(sample, params);
        }
        return row;
    }

    private View swatch(int index) {
        final LinearLayout cell = column();
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(4), 0, dp(4));
        final View dot = new View(this.activity);
        cell.addView(dot, new LinearLayout.LayoutParams(dp(48), dp(48)));
        final TextView name = text(NAMES[index], 13, this.colors[SECONDARY]);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(6), 0, 0);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(name);
        cell.setContentDescription(NAMES[index]);
        cell.setOnClickListener((view) -> choose(COLOURS[index], true));
        this.swatches[index] = dot;
        return cell;
    }

    private View hexField() {
        this.hex = new EditText(this.activity);
        this.hex.setId(View.generateViewId());
        this.hex.setSingleLine(true);
        this.hex.setHint("#RRGGBB");
        this.hex.setContentDescription("Your own colour, six hex digits");
        this.hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        this.hex.setFilters(new InputFilter[] { new InputFilter.LengthFilter(7) });
        this.hex.setTextColor(this.colors[TEXT]);
        this.hex.setHintTextColor(this.colors[SECONDARY]);
        this.hex.setTextSize(16);
        this.hex.setMinHeight(dp(52));
        this.hex.setPadding(dp(16), 0, dp(16), 0);
        this.hex.setBackground(shape(this.colors[SURFACE], 16, this.colors[OUTLINE]));
        this.hex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                if (ThemeColourPage.this.filling) return;
                final Integer colour = AccentMath.parse(text.toString());
                ThemeColourPage.this.error.setVisibility(colour == null && text.length() > 0 ? View.VISIBLE : View.INVISIBLE);
                if (colour != null) choose(colour, false);
            }
        });
        return this.hex;
    }

    private void choose(Integer colour, boolean fillField) {
        ThemeColour.pick(this.activity, colour);
        show(colour, fillField);
    }

    private void show(Integer colour, boolean fillField) {
        final int accent = colour == null ? STOCK_BLUE : colour;
        final int[] stock = { STOCK_BLUE, 0xFFE6F0FF, 0xFF146FF5 };
        for (int index = 0; index < this.samples.length; index++) {
            final int shown = colour == null ? stock[index] : AccentMath.map(stock[index], accent);
            this.samples[index].setBackground(shape(shown, 24, 0));
        }
        this.samples[1].setTextColor(colour == null ? 0xFF064199 : AccentMath.map(0xFF064199, accent));
        for (int index = 0; index < COLOURS.length; index++) {
            final boolean selected = colour == null ? COLOURS[index] == null : colour.equals(COLOURS[index]);
            final int fill = COLOURS[index] == null ? STOCK_BLUE : COLOURS[index];
            this.swatches[index].setBackground(shape(fill, 24, selected ? this.colors[TEXT] : 0));
            ((View) this.swatches[index].getParent()).setSelected(selected);
        }
        if (fillField) {
            this.filling = true;
            this.hex.setText(colour == null ? "" : String.format(java.util.Locale.ROOT, "#%06X", colour & 0xFFFFFF));
            this.filling = false;
            this.error.setVisibility(View.INVISIBLE);
        }
    }

    private GradientDrawable shape(int fill, int radiusDp, int outline) {
        final GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radiusDp));
        if (outline != 0) shape.setStroke(dp(2), outline);
        return shape;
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
