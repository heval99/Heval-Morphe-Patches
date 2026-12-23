package app.template.extension.hevalcontrols.ui;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.template.extension.hevalcontrols.Feature;
import app.template.extension.hevalcontrols.HevalSettings;

/**
 * The picker of a list feature ("pick items to hide"), shown by {@link HevalControlsActivity} in
 * place of its main screen, below the app bar with the feature's name: a search field, an "N hidden"
 * summary, "Clear all" (which turns into "Undo clear" until the next change) and a checklist of the
 * options from {@link HevalSettings#options(String)}: the current picks first, then the others, both
 * alphabetical. Every tap is saved at once, like a switch.
 *
 * <p>Each checklist row is one focus stop, announced as a checkbox with its label and state.
 */
final class ListPicker {
    final Feature feature;
    final LinearLayout panel;

    private final HevalControlsActivity activity;
    private final Views views;
    private final Palette palette;
    private final TextView summary, inactiveNote, empty;
    private final EditText search;
    private final Button clear;
    private final ListView list;
    private final OptionAdapter adapter = new OptionAdapter();
    /** The picks before "Clear all", while "Undo clear" is offered; null otherwise. */
    private Set<String> undo;

    ListPicker(HevalControlsActivity activity, Views views, Palette palette, Feature feature) {
        this.activity = activity;
        this.views = views;
        this.palette = palette;
        this.feature = feature;

        panel = views.column();
        int side = activity.sideMarginDp();
        panel.setPaddingRelative(views.dp(side), views.dp(4), views.dp(side), views.dp(12));

        if (!feature.description.isEmpty()) {
            TextView about = views.description(feature.description, 0);
            about.setPaddingRelative(views.dp(16), 0, views.dp(16), 0);
            panel.addView(about);
        }
        SearchBox box = new SearchBox(activity, views, palette, "Search", new SearchBox.Listener() {
            @Override
            public void changed(String text) {
                adapter.filter(text);
                updateEmpty();
            }
        });
        search = box.field;
        views.add(panel, box.view, 12);

        LinearLayout tools = views.row();
        tools.setPaddingRelative(views.dp(16), 0, 0, 0);
        summary = views.text("", 14, palette.text, true);
        // Spoken after every change without moving focus.
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        tools.addView(summary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        clear = views.button("Clear all");
        clear.setBackground(views.interactive(0, 0, 12, palette.accent));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                clearOrUndo(view);
            }
        });
        tools.addView(clear, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        views.add(panel, tools, 8);
        inactiveNote = views.text("", 13, palette.warning, false);
        inactiveNote.setPaddingRelative(views.dp(16), 0, views.dp(16), 0);
        views.add(panel, inactiveNote, 4);

        list = new ListView(activity);
        list.setAdapter(adapter);
        list.setDivider(new ColorDrawable(0));
        list.setDividerHeight(views.dp(2));
        list.setDrawSelectorOnTop(true);
        list.setBackground(views.shape(0, 0, 22));
        list.setClipToOutline(true);
        list.setSelector(new ColorDrawable(palette.ripple));
        list.setCacheColorHint(0);
        list.setItemsCanFocus(false);
        list.setFastScrollEnabled(true);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                toggle(adapter.getItem(position), view);
            }
        });
        empty = views.text("", 14, palette.muted, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPaddingRelative(views.dp(16), views.dp(24), views.dp(16), views.dp(24));
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        listParams.topMargin = views.dp(8);
        panel.addView(list, listParams);
        views.add(panel, empty, 12);
    }

    /** Loads the options and applies a restored search. */
    void start(String query) {
        OptionImageLoader.retryFailed();
        adapter.load(HevalSettings.options(feature.id));
        if (query != null && !query.isEmpty()) {
            search.setText(query);
            search.setSelection(query.length());
        } else {
            adapter.filter("");
        }
        update();
        updateEmpty();
        panel.announceForAccessibility(feature.name + ". " + summary.getText());
    }

    String query() {
        return search.getText().toString();
    }

    void dismissKeyboard() {
        try {
            InputMethodManager input = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (input != null) input.hideSoftInputFromWindow(search.getWindowToken(), 0);
        } catch (Throwable ignored) {
            // The keyboard closes with the panel anyway.
        }
    }

    private void toggle(Option option, View view) {
        if (option == null) return;
        boolean hide = !HevalSettings.pickedHidden(feature.id).contains(option.key);
        boolean saved = HevalSettings.setHidden(feature.id, option.key, hide);
        if (!saved) {
            activity.toast(hide && HevalSettings.pickedHidden(feature.id).size() >= HevalSettings.MAX_HIDDEN
                    ? "You can pick up to " + HevalSettings.MAX_HIDDEN + " items" : "Could not save the change");
        }
        undo = null;
        if (saved) activity.pickerChanged();
        adapter.notifyDataSetChanged();
        update();
        if (saved) view.announceForAccessibility(option.label + ", " + stateWord(hide));
    }

    /** What a checked or unchecked item is called: "Hidden", or "Marked" for a list of marked matches. */
    private String stateWord(boolean picked) {
        boolean marks = HevalControlsActivity.pickedWord(feature).equals("marked");
        return picked ? (marks ? "Marked" : "Hidden") : (marks ? "Not marked" : "Shown");
    }

    private void clearOrUndo(View view) {
        if (undo != null) {
            Set<String> previous = undo;
            undo = null;
            if (!HevalSettings.setHidden(feature.id, previous)) activity.toast("Could not save the change");
            view.announceForAccessibility("Restored " + HevalControlsActivity.hiddenSummary(feature, HevalSettings.pickedHidden(feature.id).size()));
        } else {
            Set<String> current = new HashSet<>(HevalSettings.pickedHidden(feature.id));
            if (current.isEmpty()) return;
            if (HevalSettings.clearHidden(feature.id)) {
                undo = current;
                view.announceForAccessibility("All cleared. Undo clear is available.");
            } else {
                activity.toast("Could not save the change");
            }
        }
        activity.pickerChanged();
        adapter.notifyDataSetChanged();
        update();
    }

    /** Summary, inactive note and the Clear all / Undo clear button. */
    private void update() {
        int count = HevalSettings.pickedHidden(feature.id).size();
        summary.setText(HevalControlsActivity.hiddenSummary(feature, count));
        String note = null;
        if (count > 0 && !HevalSettings.effectiveEnabled(feature.id)) {
            note = HevalSettings.isEngineFailed() ? "Settings are unavailable, so nothing is hidden right now."
                    : HevalSettings.isSafeMode() ? "Safe mode is on, so nothing is hidden right now. Your picks are kept."
                    : HevalSettings.isPaused() ? "Patches are paused, so nothing is hidden right now. Your picks are kept."
                    : "Another feature this list needs is off, so nothing is hidden right now.";
        }
        inactiveNote.setText(note == null ? "" : note);
        inactiveNote.setVisibility(note == null ? View.GONE : View.VISIBLE);
        clear.setText(undo != null ? "Undo clear" : "Clear all");
        clear.setEnabled(undo != null || count > 0);
    }

    private void updateEmpty() {
        boolean none = adapter.getCount() == 0;
        if (none) {
            empty.setText(adapter.total() == 0
                    ? "Nothing to pick yet. Items appear here after the app has shown them."
                    : "No matches.");
        }
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
        list.setVisibility(none ? View.GONE : View.VISIBLE);
    }

    // -------------------------------------------------------------------------------------------
    // Options
    // -------------------------------------------------------------------------------------------

    static final class Option {
        final String key, label, folded;
        /** Drawn before the label (an emoji flag), or null. Not searched, sorted on or spoken. */
        final String icon;
        /** Shown in place of {@link #icon} once loaded (OptionImageLoader), or null. Never spoken. */
        final String imageUrl;

        Option(String key, String label, String icon, String imageUrl) {
            this.key = key;
            this.label = label;
            this.icon = icon;
            this.imageUrl = imageUrl;
            this.folded = fold(label) + "\n" + (key == null ? "" : fold(key));
        }

        /** A line between the items: it has no key and can't be tapped. */
        static Option heading(String title) {
            return new Option(null, title, null, null);
        }
    }

    /** Lower case without accents, so "cote" finds "Côte d'Ivoire". */
    static String fold(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            char c = decomposed.charAt(i);
            int type = Character.getType(c);
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK) continue;
            out.append(c);
        }
        return out.toString().toLowerCase(Locale.ROOT);
    }

    private final class OptionAdapter extends BaseAdapter {
        private final List<Option> all = new ArrayList<>();
        private final List<Option> visible = new ArrayList<>();
        /**
         * The items picked when the list was opened, shown first. Not updated by a tap: a row that jumps away
         * under the finger is worse than one that stays where it was until the list is opened again.
         */
        private Set<String> first = new HashSet<>();
        /** Whether any option has an icon: then every row keeps an icon column, so labels line up. */
        private boolean icons;

        void load(Map<String, String> options) {
            all.clear();
            first = new HashSet<>(HevalSettings.pickedHidden(feature.id));
            icons = false;
            for (Map.Entry<String, String> entry : options.entrySet()) {
                String icon = HevalSettings.optionIcon(feature.id, entry.getKey());
                String imageUrl = HevalSettings.optionImageUrl(feature.id, entry.getKey());
                if (icon != null || imageUrl != null) icons = true;
                all.add(new Option(entry.getKey(), entry.getValue(), icon, imageUrl));
            }
            final Collator collator = Collator.getInstance();
            collator.setStrength(Collator.SECONDARY);
            Collections.sort(all, new Comparator<Option>() {
                @Override
                public int compare(Option a, Option b) {
                    int byLabel = collator.compare(a.label, b.label);
                    return byLabel != 0 ? byLabel : a.key.compareTo(b.key);
                }
            });
        }

        void filter(String query) {
            String needle = fold(query.trim());
            visible.clear();
            List<Option> rest = new ArrayList<>();
            for (Option option : all) {
                if (!needle.isEmpty()) {
                    if (option.folded.contains(needle)) visible.add(option);
                } else if (first.contains(option.key)) {
                    visible.add(option);
                } else {
                    rest.add(option);
                }
            }
            if (needle.isEmpty()) {
                if (!visible.isEmpty()) {
                    visible.add(0, Option.heading("Your picks"));
                    if (!rest.isEmpty()) visible.add(Option.heading("Everything else"));
                }
                visible.addAll(rest);
            }
            notifyDataSetChanged();
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int position) {
            return getItem(position) != null;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return visible.get(position).key == null ? 1 : 0;
        }

        int total() {
            return all.size();
        }

        @Override
        public int getCount() {
            return visible.size();
        }

        @Override
        public Option getItem(int position) {
            Option option = position >= 0 && position < visible.size() ? visible.get(position) : null;
            // A heading is not an item.
            return option == null || option.key == null ? null : option;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Option option = visible.get(position);
            if (option.key == null) {
                TextView heading = convertView instanceof TextView ? (TextView) convertView : views.text("", 14, palette.accent, true);
                heading.setPaddingRelative(views.dp(16), views.dp(16), views.dp(16), views.dp(8));
                Views.markHeading(heading);
                heading.setText(option.label);
                return heading;
            }
            Holder holder = convertView == null ? null : (Holder) convertView.getTag();
            if (holder == null) holder = new Holder();
            boolean hidden = HevalSettings.pickedHidden(feature.id).contains(option.key);
            holder.option = option;
            holder.hidden = hidden;
            holder.label.setText(option.label);
            holder.icon.setText(option.icon == null ? "" : option.icon);
            // No icon column at all when the list has none (the original look). The text icon shows
            // at once; the image, if any, replaces it once loaded and the text stays on a failure.
            holder.iconColumn.setVisibility(icons ? View.VISIBLE : View.GONE);
            OptionImageLoader.bind(holder.image, holder.icon, icons ? option.imageUrl : null, holder.imageSize);
            holder.check.setChecked(hidden);
            if (Build.VERSION.SDK_INT >= 30) {
                holder.row.setContentDescription(option.label);
                Api30.stateDescription(holder.row, stateWord(hidden));
            } else {
                holder.row.setContentDescription(option.label + ". " + stateWord(hidden));
            }
            return holder.row;
        }
    }

    /**
     * One checklist row: an optional icon (text, or an image over it once loaded), the label and a
     * checkbox that only shows the state (the row is the target). The row is spoken by its content
     * description, so neither the icon nor the image is read.
     */
    private final class Holder {
        final LinearLayout row = views.row();
        final FrameLayout iconColumn = new FrameLayout(activity);
        final TextView icon = views.text("", 20, palette.text, false);
        final ImageView image = new ImageView(activity);
        final int imageSize = views.dp(32);
        final TextView label = views.text("", 16, palette.text, false);
        final CheckBox check = new CheckBox(activity);
        Option option;
        boolean hidden;

        Holder() {
            row.setMinimumHeight(views.dp(56));
            row.setBackground(views.shape(palette.surface, 0, 5));
            row.setPaddingRelative(views.dp(16), views.dp(4), views.dp(8), views.dp(4));
            // A fixed-width column, so the labels line up whatever the icon's width.
            icon.setGravity(Gravity.CENTER);
            icon.setSingleLine(true);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            iconColumn.addView(icon, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            image.setVisibility(View.GONE);
            iconColumn.addView(image, new FrameLayout.LayoutParams(imageSize, imageSize, Gravity.CENTER));
            iconColumn.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            iconColumn.setVisibility(View.GONE);
            LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                    views.dp(32), ViewGroup.LayoutParams.WRAP_CONTENT);
            iconParams.setMarginEnd(views.dp(12));
            row.addView(iconColumn, iconParams);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            check.setFocusable(false);
            check.setClickable(false);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            check.setButtonTintList(android.content.res.ColorStateList.valueOf(palette.accent));
            check.setMinWidth(views.dp(48));
            check.setMinHeight(views.dp(48));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMarginStart(views.dp(8));
            row.addView(check, params);
            row.setTag(this);
            row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    // Spoken as a checkbox: "Spain, checked" means Spain is hidden.
                    info.setClassName(CheckBox.class.getName());
                    info.setCheckable(true);
                    info.setChecked(hidden);
                }
            });
        }
    }

    @TargetApi(30)
    private static final class Api30 {
        static void stateDescription(View view, String state) {
            view.setStateDescription(state);
        }
    }
}
