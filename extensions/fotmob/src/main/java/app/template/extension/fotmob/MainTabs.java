package app.template.extension.fotmob;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Resources;
import android.os.Bundle;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import java.lang.reflect.Method;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Hide main tabs" (switches fotmob.hide_main_tab_news / _leagues / _following) and "Start on
 * Following" (fotmob.start_on_following) for MainActivity's bottom bar. Matches and More can never be
 * hidden, so a tab is always visible.
 *
 * <ul>
 *   <li>{@link #onResumed} (from ActivityHooks): sets the hidden tabs' menu items invisible and shows
 *       the others again, and moves a selected hidden tab (restored state) to Matches.</li>
 *   <li>{@link #prepareIntent} (patched in at the start of MainActivity's tab-from-intent method, which
 *       runs from onCreate and onNewIntent): a requested hidden tab becomes Matches, and a plain launcher
 *       start goes to Following when that switch is on. An intent that already names a tab (a
 *       notification, a deep link) is never redirected, except away from a hidden tab.</li>
 * </ul>
 * Any error leaves the app as it is.
 */
@SuppressWarnings("unused")
public final class MainTabs {
    static final String ACTIVITY = "com.fotmob.android.ui.MainActivity";
    static final String HIDE_NEWS = "fotmob.hide_main_tab_news";
    static final String HIDE_LEAGUES = "fotmob.hide_main_tab_leagues";
    static final String HIDE_FOLLOWING = "fotmob.hide_main_tab_following";
    static final String START_ON_FOLLOWING = "fotmob.start_on_following";
    static final String TAB_EXTRA = "tab_number";

    static final int MATCHES = 0;
    static final int NEWS = 1;
    static final int LEAGUES = 2;
    static final int FOLLOWING = 3;
    static final int MORE = 4;

    /** Menu item id names of the tabs, by tab number. */
    static final String[] ITEM_NAMES = {
        "navigation_matches", "navigation_news", "navigation_leagues", "navigation_favorites", "navigation_more",
    };

    private static final String TAG = "Morphe-FotMob";

    private MainTabs() {
    }

    static boolean isMainActivity(String className) {
        return ACTIVITY.equals(className);
    }

    /** Only News, Leagues and Following can be hidden. */
    static boolean hideable(int tab) {
        return tab == NEWS || tab == LEAGUES || tab == FOLLOWING;
    }

    static boolean hidden(int tab, boolean hideNews, boolean hideLeagues, boolean hideFollowing) {
        return (tab == NEWS && hideNews) || (tab == LEAGUES && hideLeagues) || (tab == FOLLOWING && hideFollowing);
    }

    /**
     * The tab to open. [requested] is the intent's tab (only meaningful when [hasExtra]); a hidden
     * tab falls back to Matches, a launcher start without a tab goes to Following when asked to (and
     * Following is not hidden), everything else stays as requested.
     */
    static int resolveTab(boolean hasExtra, int requested, boolean launcherStart,
                          boolean hideNews, boolean hideLeagues, boolean hideFollowing, boolean startOnFollowing) {
        if (!hasExtra) {
            return launcherStart && startOnFollowing && !hideFollowing ? FOLLOWING : MATCHES;
        }
        return hidden(requested, hideNews, hideLeagues, hideFollowing) ? MATCHES : requested;
    }

    /** Patched into the start of MainActivity's tab-from-intent method (p0 = the activity). */
    public static void prepareIntent(Activity activity) {
        try {
            if (activity == null) return;
            Intent intent = activity.getIntent();
            if (intent == null) return;
            Bundle extras = intent.getExtras();
            Object value = extras == null ? null : extras.get(TAB_EXTRA);
            boolean hasExtra = extras != null && extras.containsKey(TAB_EXTRA);
            if (hasExtra && !(value instanceof Number)) return;
            int requested = hasExtra ? ((Number) value).intValue() : MATCHES;
            boolean launcherStart = Intent.ACTION_MAIN.equals(intent.getAction());
            int tab = resolveTab(hasExtra, requested, launcherStart,
                HevalSettings.isEnabled(HIDE_NEWS), HevalSettings.isEnabled(HIDE_LEAGUES),
                HevalSettings.isEnabled(HIDE_FOLLOWING), HevalSettings.isEnabled(START_ON_FOLLOWING));
            if (hasExtra ? tab != requested : tab != MATCHES) {
                intent.putExtra(TAB_EXTRA, tab);
            }
        } catch (Throwable failure) {
            Log.w(TAG, "Tab not chosen: " + failure.getClass().getName());
        }
    }

    /** Called from ActivityHooks.onActivityResumed. */
    static void onResumed(Activity activity) {
        try {
            if (activity == null || !isMainActivity(activity.getClass().getName())) return;
            Resources resources = activity.getResources();
            String pkg = activity.getPackageName();
            int barId = resources.getIdentifier("bottomNavigationView", "id", pkg);
            View bar = barId == 0 ? null : activity.findViewById(barId);
            Menu menu = bar == null ? null : menuOf(bar);
            if (menu == null) return;

            boolean[] hide = new boolean[ITEM_NAMES.length];
            hide[NEWS] = HevalSettings.isEnabled(HIDE_NEWS);
            hide[LEAGUES] = HevalSettings.isEnabled(HIDE_LEAGUES);
            hide[FOLLOWING] = HevalSettings.isEnabled(HIDE_FOLLOWING);

            int[] ids = new int[ITEM_NAMES.length];
            for (int tab = 0; tab < ITEM_NAMES.length; tab++) {
                ids[tab] = resources.getIdentifier(ITEM_NAMES[tab], "id", pkg);
                if (!hideable(tab) || ids[tab] == 0) continue;
                MenuItem item = menu.findItem(ids[tab]);
                if (item != null && item.isVisible() == hide[tab]) item.setVisible(!hide[tab]);
            }

            // A hidden tab that is still selected (restored state, a new intent) goes to Matches.
            for (int tab = 0; tab < ITEM_NAMES.length; tab++) {
                if (!hide[tab] || ids[tab] == 0) continue;
                MenuItem item = menu.findItem(ids[tab]);
                if (item != null && item.isChecked() && ids[MATCHES] != 0) {
                    select(bar, ids[MATCHES]);
                    break;
                }
            }
        } catch (Throwable failure) {
            Log.w(TAG, "Main tabs not changed: " + failure.getClass().getName());
        }
    }

    /** The bar's Menu: the public no-argument method returning a Menu, whatever R8 called it. */
    private static Menu menuOf(View bar) throws Exception {
        for (Method method : bar.getClass().getMethods()) {
            if (method.getParameterTypes().length == 0 && Menu.class.isAssignableFrom(method.getReturnType())) {
                Object menu = method.invoke(bar);
                if (menu instanceof Menu) return (Menu) menu;
            }
        }
        return null;
    }

    private static void select(View bar, int itemId) throws Exception {
        Method method = bar.getClass().getMethod("setSelectedItemId", int.class);
        method.invoke(bar, itemId);
    }
}
