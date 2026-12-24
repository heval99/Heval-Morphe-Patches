package app.template.extension.samsungkeyboard.controls;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Text editing buttons": a row of cursor and clipboard buttons over the keyboard's toolbar, opened by the "Text
 * editing" toolbar item ({@link TextEditingBee}). The row is a pop-up that never takes the focus, so the text field
 * stays active; it closes with its own button or with the keyboard. Names and colours are the ones Samsung's removed
 * text editing panel left in the app.
 */
@SuppressWarnings("unused")
public final class TextEditing {
    private static final String TAG = "Morphe-SamsungKeyboard";

    static final String FEATURE = "samsungkeyboard.text_editing";

    /** The toolbar's first row (a name the layout XML keeps), and the whole keyboard when the toolbar is not shown. */
    private static final String TOOLBAR = "BeeHivePrimaryContainer";
    private static final String KEYBOARD = "HoneyBoardLayout";

    private static final int MIN_HEIGHT_DP = 40;
    private static final int MIN_WIDTH_DP = 36;

    /** A held arrow starts to repeat after the first delay, then moves at the second. */
    private static final int REPEAT_DELAY_MS = 400;
    private static final int REPEAT_INTERVAL_MS = 50;

    private static PopupWindow shown;

    /** Whether the arrows select text (the Select button is on). */
    private static boolean selecting;

    /** Opens the buttons, or closes them when they are open. */
    static void toggle() {
        try {
            if (shown != null) {
                hide();
                return;
            }
            if (!HevalSettings.isEnabled(FEATURE)) return;
            InputMethodService service = KeyboardService.get();
            if (service == null || service.getWindow() == null || service.getWindow().getWindow() == null) {
                Log.w(TAG, "Text editing buttons: the keyboard is not running");
                return;
            }
            View window = service.getWindow().getWindow().getDecorView();
            View toolbar = find(window, TOOLBAR);
            View anchor = toolbar != null ? fullRow(toolbar) : find(window, KEYBOARD);
            if (anchor == null) {
                Log.w(TAG, "Text editing buttons: no toolbar to show them on");
                return;
            }
            open(service, anchor, toolbar != null);
        } catch (Throwable failure) {
            HevalSettings.reportFailure(FEATURE, failure);
            hide();
        }
    }

    /** Closes the buttons. Also patched in at the start of HoneyBoardService.onWindowHidden. */
    public static void hide() {
        PopupWindow popup = shown;
        shown = null;
        selecting = false;
        if (popup == null) return;
        try {
            popup.dismiss();
        } catch (Throwable failure) {
            HevalSettings.reportFailure(FEATURE, failure);
        }
    }

    @SuppressLint("RtlHardcoded")
    private static void open(InputMethodService service, View anchor, boolean overToolbar) {
        Context context = anchor.getContext();
        Integer behind = backgroundOf(anchor);
        boolean dark = behind != null ? Color.luminance(behind) < 0.5f : phoneIsDark(context);
        int background = behind != null ? behind
                : color(context, dark ? "text_edit_panel_background_color_dark" : "text_edit_panel_background_color_light",
                        dark ? 0xFF17171A : 0xFFF2F2F5);
        int ink = color(context, dark ? "text_edit_panel_text_dark" : "text_edit_panel_text_light", dark ? 0xFFFAFAFA : 0xFF252528);

        LinearLayout row = new LinearLayout(context);
        // The arrows move on screen, so left stays left whatever the direction of the phone's language.
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.addView(button(context, ink, EditGlyph.CLOSE, "accessibility_description_close", "Close", TextEditing::hide));
        row.addView(repeating(button(context, ink, EditGlyph.START, "accessibility_description_text_edit_panel_move_cursor_to_start",
                "Move cursor to start", () -> move(service, KeyEvent.KEYCODE_MOVE_HOME)), 0));
        row.addView(repeating(button(context, ink, EditGlyph.LEFT, "accessibility_description_text_edit_panel_cursor_left",
                "Cursor left", () -> move(service, KeyEvent.KEYCODE_DPAD_LEFT)), REPEAT_INTERVAL_MS));
        row.addView(repeating(button(context, ink, EditGlyph.RIGHT, "accessibility_description_text_edit_panel_cursor_right",
                "Cursor right", () -> move(service, KeyEvent.KEYCODE_DPAD_RIGHT)), REPEAT_INTERVAL_MS));
        row.addView(repeating(button(context, ink, EditGlyph.END, "accessibility_description_text_edit_panel_move_cursor_to_end",
                "Move cursor to end", () -> move(service, KeyEvent.KEYCODE_MOVE_END)), 0));

        View select = button(context, ink, EditGlyph.SELECT, "control_popup_select", "Select", null);
        select.setOnClickListener(view -> setSelecting(view, !selecting));
        row.addView(select);
        row.addView(button(context, ink, EditGlyph.SELECT_ALL, "text_edit_panel_popup_selectall", "Select all",
                () -> action(service, android.R.id.selectAll)));
        row.addView(button(context, ink, EditGlyph.COPY, "control_popup_copy", "Copy", () -> {
            action(service, android.R.id.copy);
            setSelecting(select, false);
        }));
        row.addView(button(context, ink, EditGlyph.PASTE, "control_popup_paste", "Paste", () -> {
            action(service, android.R.id.paste);
            setSelecting(select, false);
        }));

        // The buttons share the row's width; on a narrow (floating, one-handed) keyboard the row scrolls instead.
        HorizontalScrollView scroller = new HorizontalScrollView(context);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFillViewport(true);
        scroller.setBackgroundColor(background);
        scroller.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int height = Math.max(overToolbar ? anchor.getHeight() : 0, dp(context, MIN_HEIGHT_DP));
        PopupWindow popup = new PopupWindow(scroller, anchor.getWidth(), height, false);
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setOutsideTouchable(false);
        popup.setClippingEnabled(false);
        popup.setAnimationStyle(0);
        // Turning the phone or changing the theme rebuilds the toolbar without hiding the keyboard: close with it.
        View.OnAttachStateChangeListener rebuilt = new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                if (shown == popup) hide();
            }
        };
        popup.setOnDismissListener(() -> {
            anchor.removeOnAttachStateChangeListener(rebuilt);
            if (shown == popup) hide();
        });
        anchor.addOnAttachStateChangeListener(rebuilt);
        selecting = false;
        // Over the toolbar the bottom edges meet and a taller row grows upwards; without a toolbar the top edges meet.
        int offset = overToolbar ? -height : -anchor.getHeight();
        popup.showAsDropDown(anchor, 0, offset, Gravity.TOP | Gravity.LEFT);
        shown = popup;
    }

    private static void move(InputMethodService service, int key) {
        CursorKeys.send(service, key, selecting);
    }

    private static void action(InputMethodService service, int id) {
        InputConnection field = service.getCurrentInputConnection();
        if (field != null) field.performContextMenuAction(id);
    }

    private static void setSelecting(View button, boolean on) {
        selecting = on;
        button.setSelected(on);
    }

    /** One icon button. Every action is caught, so a button can never stop the keyboard. */
    private static ImageView button(Context context, int ink, String glyph, String name, String english, Runnable action) {
        ImageView button = new ImageView(context);
        button.setImageDrawable(new EditGlyph(glyph, ink, dp(context, 22)));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setBackground(buttonBackground(context, ink));
        button.setMinimumWidth(dp(context, MIN_WIDTH_DP));
        button.setMinimumHeight(dp(context, MIN_HEIGHT_DP));
        button.setContentDescription(text(context, name, english));
        // TalkBack reads the icon as a button.
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
        if (action != null) button.setOnClickListener(view -> run(action));
        button.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return button;
    }

    private static void run(Runnable action) {
        try {
            action.run();
        } catch (Throwable failure) {
            HevalSettings.reportFailure(FEATURE, failure);
        }
    }

    /**
     * Acts as soon as [button] is touched, like a key, and with an [interval] again and again while it is held. The
     * click listener stays for TalkBack, which sends no touches.
     */
    @SuppressLint("ClickableViewAccessibility")
    private static View repeating(View button, int interval) {
        Runnable repeat = new Runnable() {
            @Override
            public void run() {
                if (!button.isPressed() || !button.isAttachedToWindow()) return;
                button.callOnClick();
                button.postDelayed(this, interval);
            }
        };
        button.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.setPressed(true);
                    view.callOnClick();
                    if (interval > 0) view.postDelayed(repeat, REPEAT_DELAY_MS);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.setPressed(false);
                    view.removeCallbacks(repeat);
                    return true;
                default:
                    return true;
            }
        });
        return button;
    }

    /** A ripple, and a tinted rounded square while the button is on (Select). */
    private static Drawable buttonBackground(Context context, int ink) {
        GradientDrawable on = new GradientDrawable();
        on.setCornerRadius(dp(context, 10));
        on.setColor(withAlpha(ink, 0x33));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[] {android.R.attr.state_selected}, on);
        states.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
        GradientDrawable mask = new GradientDrawable();
        mask.setCornerRadius(dp(context, 10));
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(withAlpha(ink, 0x33)), states, mask);
    }

    /** The widest parent of the toolbar that is still just its row, so the buttons also cover the "..." button. */
    private static View fullRow(View toolbar) {
        View row = toolbar;
        while (row.getParent() instanceof View) {
            View parent = (View) row.getParent();
            if (parent.getHeight() > toolbar.getHeight() * 5 / 4) break;
            row = parent;
        }
        return row;
    }

    /** The first view on screen whose class has the simple name [name]. */
    private static View find(View view, String name) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (name.equals(view.getClass().getSimpleName())) return view.getWidth() > 0 && view.getHeight() > 0 ? view : null;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View hit = find(group.getChildAt(i), name);
            if (hit != null) return hit;
        }
        return null;
    }

    /** The plain colour of the keyboard's own theme behind [view], or null (a photo theme, frosted glass). */
    private static Integer backgroundOf(View view) {
        for (View at = view; at != null; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            Drawable background = at.getBackground();
            if (background instanceof ColorDrawable && Color.alpha(((ColorDrawable) background).getColor()) == 0xFF) {
                return ((ColorDrawable) background).getColor();
            }
        }
        return null;
    }

    private static boolean phoneIsDark(Context context) {
        int night = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    /** One of the app's own texts in the phone's language, or the [english] one when the app no longer has it. */
    private static String text(Context context, String name, String english) {
        int id = context.getResources().getIdentifier(name, "string", context.getPackageName());
        return id == 0 ? english : context.getString(id);
    }

    private static int color(Context context, String name, int fallback) {
        int id = context.getResources().getIdentifier(name, "color", context.getPackageName());
        return id == 0 ? fallback : withAlpha(context.getColor(id), 0xFF);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | alpha << 24;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private TextEditing() { }
}
