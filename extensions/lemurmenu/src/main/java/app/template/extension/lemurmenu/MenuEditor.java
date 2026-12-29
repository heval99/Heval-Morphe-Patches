package app.template.extension.lemurmenu;

import android.app.Dialog;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * "Customize menu": hides and moves entries of Lemur's phone menu, a dialog that is built again each time it opens.
 * Clicks belong to the row views, so a row can move. Hidden rows stay in the layout, because the app looks them up.
 */
public final class MenuEditor {
    private static final String TAG = "HevalLemurMenu";
    private static final String ROWS = "ll_menu_actions_card";
    private static final String SCROLL = "menu_scroll";
    /** Any id outside the framework's range works as a tag key; no resource has this one. */
    private static final int TYPE_KEY = 0x7f7e4d52;

    private MenuEditor() { }

    /** Called for each row the app adds in code. Those have no view id, only the toolbar button's number. */
    public static void tag(View row, int type) {
        try {
            row.setTag(TYPE_KEY, "type_" + type);
        } catch (Throwable failure) {
            Log.w(TAG, "row not named", failure);
        }
    }

    /** Called right before the menu shows. Both lists hold entry names with commas between them. */
    public static void customize(Dialog menu, String hidden, String top) {
        try {
            View root = menu.getWindow().getDecorView();
            for (String entry : MenuEntries.parse(hidden)) hide(find(root, entry), root);
            moveUp(find(root, ROWS), MenuEntries.parse(top));
            fitHeight(find(root, SCROLL));
        } catch (Throwable failure) {
            Log.w(TAG, "menu not or only partly changed", failure);
        }
    }

    /** Hides the entry, and each box around it that has nothing left to show. */
    private static void hide(View entry, View root) {
        if (entry == null) return; // this page's menu does not have it
        entry.setVisibility(View.GONE);
        View view = entry;
        while (view != root && view.getParent() instanceof ViewGroup) {
            ViewGroup box = (ViewGroup) view.getParent();
            if (SCROLL.equals(name(box))) return;
            for (int i = 0; i < box.getChildCount(); i++) {
                if (box.getChildAt(i).getVisibility() != View.GONE) return;
            }
            box.setVisibility(View.GONE);
            view = box;
        }
    }

    private static void moveUp(View card, List<String> top) {
        if (!(card instanceof ViewGroup) || top.isEmpty()) return;
        ViewGroup rows = (ViewGroup) card;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < rows.getChildCount(); i++) names.add(name(rows.getChildAt(i)));
        List<String> ordered = MenuEntries.order(names, top);
        // The rows that move are the first ones of the new order; the rest slides down.
        for (int target = 0; target < ordered.size() && top.contains(ordered.get(target)); target++) {
            int current = names.indexOf(ordered.get(target));
            if (current == target) continue;
            View row = rows.getChildAt(current);
            rows.removeViewAt(current);
            rows.addView(row, target);
            names.add(target, names.remove(current));
        }
    }

    /** The app fixes the height of a long menu before this runs, which would leave a gap where rows are gone. */
    private static void fitHeight(View scroll) {
        if (scroll == null) return;
        ViewGroup.LayoutParams params = scroll.getLayoutParams();
        if (params.height <= 0) return;
        int width = scroll.getResources().getDisplayMetrics().widthPixels;
        scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if (scroll.getMeasuredHeight() >= params.height) return;
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        scroll.setLayoutParams(params);
    }

    private static View find(View view, String entry) {
        if (entry.equals(name(view))) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View found = find(group.getChildAt(i), entry);
            if (found != null) return found;
        }
        return null;
    }

    private static String name(View view) {
        Object type = view.getTag(TYPE_KEY);
        if (type != null) return type.toString();
        // Ids made at run time have no name; the resource package is the top byte.
        if (view.getId() >>> 24 == 0 || view.getId() == View.NO_ID) return null;
        try {
            return view.getResources().getResourceEntryName(view.getId());
        } catch (android.content.res.Resources.NotFoundException unnamed) {
            return null;
        }
    }
}
