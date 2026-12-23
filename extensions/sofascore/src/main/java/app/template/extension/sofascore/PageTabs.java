package app.template.extension.sofascore;

import android.app.Activity;
import android.os.Bundle;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * Runtime hooks of "Default competition tab", "Default team tab", "Default player tab" and "Default
 * Favorites tab", the page versions of {@link MatchTab}. Each page's onCreate notes whether it starts fresh (no saved state);
 * where the page reads its own initial tab extra and finds none, it asks for the chosen tab. A page
 * opened with a tab (deep link, notification), a restored page and a page whose chosen tab does not
 * exist all stay stock: the competition page checks the tab list itself, the team and player pages
 * skip a tab they do not have. Favorites is a fragment, not an activity: it asks when its view is
 * built, and a tab the app requests itself (Ticket Tracker) is selected after it, so that one wins.
 */
@SuppressWarnings("unused")
public final class PageTabs {

    static final String COMPETITION_PREFIX = "sofascore.competition_tab_";
    static final String TEAM_PREFIX = "sofascore.team_tab_";
    static final String PLAYER_PREFIX = "sofascore.player_tab_";
    static final String FAVORITES_PREFIX = "sofascore.favorites_tab_";

    /** The competition tabs offered, as the page's tab enum names; the patch lists the same ones. */
    static final String[] COMPETITION_TABS = {"DETAILS", "MATCHES", "STANDINGS", "KNOCKOUT", "STATS"};

    /** The team tabs offered (Details is the stock first tab, so it is not offered). */
    static final String[] TEAM_TABS = {"MATCHES", "STANDINGS", "SQUAD", "TOP_PLAYERS", "STATISTICS", "MEDIA"};

    /** The player tabs offered (Details is the stock first tab, so it is not offered). */
    static final String[] PLAYER_TABS = {"STATISTICS", "MATCHES", "CAREER_STATISTICS", "MEDIA", "FANTASY"};

    /** The Favorites tabs offered (Events is the stock first tab; Ticket Tracker is a pro page). */
    static final String[] FAVORITES_TABS = {"TEAMS", "COMPETITIONS", "ATHLETES"};

    /** Pages created without saved state whose tab question is still open (identity keys). */
    private static final Map<Object, Boolean> FRESH = new WeakHashMap<>();

    private PageTabs() { }

    /** Patched into the start of the page's onCreate: notes whether it starts without saved state. */
    public static void onCreate(Activity activity, Bundle savedInstanceState) {
        noteFresh(activity, savedInstanceState);
    }

    /** Patched into the start of the Favorites fragment's view setup: notes whether it has no saved state. */
    public static void onFavoritesView(Object fragment, Bundle savedInstanceState) {
        noteFresh(fragment, savedInstanceState);
    }

    private static void noteFresh(Object page, Bundle savedInstanceState) {
        if (page == null) return;
        synchronized (FRESH) {
            if (savedInstanceState == null) FRESH.put(page, Boolean.TRUE);
            else FRESH.remove(page);
        }
    }

    /** The chosen competition tab as a constant of [type], or null for the stock tab. */
    public static Enum<?> competitionTab(Activity activity, Class<?> type) {
        return pick(activity, type, COMPETITION_PREFIX, COMPETITION_TABS);
    }

    /** The chosen team tab as a constant of [type], or null for the stock tab. */
    public static Enum<?> teamTab(Activity activity, Class<?> type) {
        return pick(activity, type, TEAM_PREFIX, TEAM_TABS);
    }

    /** The chosen player tab as a constant of [type], or null for the stock tab. */
    public static Enum<?> playerTab(Activity activity, Class<?> type) {
        return pick(activity, type, PLAYER_PREFIX, PLAYER_TABS);
    }

    /** The chosen Favorites tab as a constant of [type], or null for the stock tab. */
    public static Enum<?> favoritesTab(Object fragment, Class<?> type) {
        return pick(fragment, type, FAVORITES_PREFIX, FAVORITES_TABS);
    }

    /** Takes the page's fresh mark: true once for a page created without saved state. */
    static boolean takeFresh(Object page) {
        if (page == null) return false;
        synchronized (FRESH) {
            return FRESH.remove(page) != null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Enum<?> pick(Object page, Class<?> type, String prefix, String[] tabs) {
        if (type == null || !type.isEnum() || !takeFresh(page)) return null;
        try {
            String name = chosen(tabs, tab -> HevalSettings.isEnabled(prefix + tab.toLowerCase(Locale.ROOT)));
            if (name == null) return null;
            return Enum.valueOf((Class) type, name);
        } catch (Throwable failure) {
            HevalSettings.reportFailure(prefix + "pick", failure);
            return null;
        }
    }

    /** The first chosen tab name of [tabs], or null when none is chosen. */
    static String chosen(String[] tabs, MatchTab.Check chosen) {
        for (String tab : tabs) {
            if (chosen.test(tab)) return tab;
        }
        return null;
    }
}
