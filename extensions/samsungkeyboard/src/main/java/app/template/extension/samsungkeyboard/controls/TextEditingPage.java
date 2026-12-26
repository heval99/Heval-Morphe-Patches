package app.template.extension.samsungkeyboard.controls;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The "Buttons and their order" page of Patch settings: every text editing button with a tick to show it and two
 * buttons to move it. Each change is saved at once in the page's own preferences ({@link EditOrder}) and shows the next
 * time the row opens. The Patch settings screen makes the page through {@link #create} (a page row, see
 * docs/heval-controls.md).
 */
@SuppressWarnings("unused")
public final class TextEditingPage {
    private static final String TITLE = "Buttons and their order";
    private static final String INTRO = "Tick the buttons you want and use the arrows to move them. The first one is on the left. "
            + "Close always stays, so you can get back to the toolbar.";

    /** Positions in the colours of the Patch settings screen (HevalControlsActivity.pageColors). */
    private static final int BACKGROUND = 0, SURFACE = 1, TEXT = 3, SECONDARY = 4, ACCENT = 5;

    private final Activity activity;
    private final Runnable close;
    private final int[] colors;
    private final LinearLayout list;
    private final Map<EditButton, Row> rows = new EnumMap<>(EditButton.class);
    private EditOrder order;

    /** One button's row and the two views that change when it moves. */
    private static final class Row {
        final LinearLayout view;
        final ImageView up, down;

        Row(LinearLayout view, ImageView up, ImageView down) {
            this.view = view;
            this.up = up;
            this.down = down;
        }
    }

    /** Called by the Patch settings screen, by reflection. */
    public static View create(Activity activity, Runnable close, Runnable restart, int[] colors) {
        return new TextEditingPage(activity, close, colors).build();
    }

    private TextEditingPage(Activity activity, Runnable close, int[] colors) {
        this.activity = activity;
        this.close = close;
        this.colors = colors;
        list = column();
    }

    private View build() {
        LinearLayout page = column();
        page.addView(titleBar());

        LinearLayout content = column();
        content.setPadding(dp(16), 0, dp(16), dp(24));
        TextView intro = text(INTRO, 14, colors[SECONDARY]);
        intro.setPadding(dp(4), dp(4), dp(4), dp(16));
        content.addView(intro);

        GradientDrawable card = new GradientDrawable();
        card.setCornerRadius(dp(22));
        card.setColor(colors[SURFACE]);
        list.setBackground(card);
        list.setClipToOutline(true);
        GradientDrawable gap = new GradientDrawable();
        gap.setColor(colors[BACKGROUND]);
        gap.setSize(0, dp(2));
        list.setDividerDrawable(gap);
        list.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        content.addView(list);
        content.addView(resetButton());
        show(EditOrder.read(activity));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    private View titleBar() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMinimumHeight(dp(56));
        bar.setPaddingRelative(dp(4), 0, dp(16), 0);
        bar.addView(iconButton(EditGlyph.LEFT, "Back", true, view -> close.run()));
        TextView title = text(TITLE, 20, colors[TEXT]);
        title.setAccessibilityHeading(true);
        title.setPaddingRelative(dp(8), 0, 0, 0);
        bar.addView(title);
        return bar;
    }

    /** Lists [shown] from scratch. */
    private void show(EditOrder shown) {
        order = shown;
        rows.clear();
        list.removeAllViews();
        for (EditButton button : order.all()) {
            Row row = row(button);
            rows.put(button, row);
            list.addView(row.view);
        }
        showEnds();
    }

    private Row row(EditButton button) {
        String name = button.label(activity);
        LinearLayout view = new LinearLayout(activity);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPaddingRelative(dp(16), dp(4), dp(4), dp(4));

        ImageView icon = new ImageView(activity);
        icon.setImageDrawable(glyph(button.glyph, button.mirrors()));
        view.addView(icon);

        CheckBox tick = new CheckBox(activity);
        tick.setText(name);
        tick.setTextSize(16);
        tick.setTextColor(colors[TEXT]);
        tick.setButtonTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {colors[ACCENT], colors[SECONDARY]}));
        tick.setMinHeight(dp(48));
        tick.setPaddingRelative(dp(8), 0, dp(8), 0);
        tick.setChecked(order.isShown(button));
        tick.setEnabled(button.canHide());
        if (!button.canHide()) tick.setAlpha(0.6f);
        tick.setOnCheckedChangeListener((changed, on) -> {
            order.show(button, on);
            order.save(activity);
        });
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wide.setMarginStart(dp(12));
        view.addView(tick, wide);

        ImageView up = iconButton(EditGlyph.UP, "Move " + name + " up", false, clicked -> move(button, -1));
        ImageView down = iconButton(EditGlyph.DOWN, "Move " + name + " down", false, clicked -> move(button, 1));
        view.addView(up);
        view.addView(down);
        return new Row(view, up, down);
    }

    private void move(EditButton button, int by) {
        int to = order.all().indexOf(button) + by;
        if (to < 0 || to >= rows.size()) return;
        // The other row jumps over this one, which stays in the window: TalkBack keeps its place on the tapped button.
        EditButton other = order.all().get(to);
        if (!order.move(button, by)) return;
        order.save(activity);
        View passed = rows.get(other).view;
        list.removeView(passed);
        list.addView(passed, order.all().indexOf(other));
        showEnds();
        rows.get(button).view.announceForAccessibility(button.label(activity) + ", " + (to + 1) + " of " + rows.size());
    }

    /** The first button cannot go up and the last one cannot go down. */
    private void showEnds() {
        List<EditButton> all = order.all();
        for (int i = 0; i < all.size(); i++) {
            Row row = rows.get(all.get(i));
            enable(row.up, i > 0);
            enable(row.down, i < all.size() - 1);
        }
    }

    private static void enable(View button, boolean on) {
        button.setEnabled(on);
        button.setAlpha(on ? 1f : 0.3f);
    }

    private View resetButton() {
        TextView reset = text("Reset the buttons", 16, colors[ACCENT]);
        reset.setGravity(Gravity.CENTER);
        reset.setMinHeight(dp(48));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(24));
        shape.setStroke(Math.max(1, dp(1)), colors[ACCENT]);
        reset.setBackground(ripple(shape, null));
        reset.setOnClickListener(view -> new AlertDialog.Builder(activity)
                .setTitle("Reset the buttons?")
                .setMessage("Every button is shown again, in the usual order.")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Reset", (dialog, which) -> {
                    show(EditOrder.parse(null));
                    order.save(activity);
                })
                .show());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(24);
        reset.setLayoutParams(params);
        return reset;
    }

    private ImageView iconButton(String glyph, String label, boolean mirrors, View.OnClickListener action) {
        ImageView button = new ImageView(activity);
        button.setImageDrawable(glyph(glyph, mirrors));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setContentDescription(label);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        button.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), mask));
        button.setOnClickListener(action);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        return button;
    }

    private RippleDrawable ripple(Drawable content, Drawable mask) {
        return new RippleDrawable(ColorStateList.valueOf((colors[TEXT] & 0x00FFFFFF) | 0x22000000), content, mask);
    }

    private EditGlyph glyph(String glyph, boolean mirrors) {
        boolean rightToLeft = activity.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        return new EditGlyph(glyph, colors[TEXT], dp(EditGlyph.SIZE_DP), rightToLeft && mirrors);
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private TextView text(String value, int size, int color) {
        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
