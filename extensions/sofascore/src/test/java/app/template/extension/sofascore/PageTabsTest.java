package app.template.extension.sofascore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PageTabsTest {

    /** Stand in for the pages' tab enums (R8-renamed in the app; only the constant names matter). */
    enum CompetitionTab { DETAILS, MATCHES, STANDINGS, KNOCKOUT, STATS, PLAYER_STATS, POWER_RANKINGS, TRANSACTIONS, DRAFT, AWARDS, ODDS }

    enum TeamTab { DETAILS, MATCHES, STANDINGS, SQUAD, TOP_PLAYERS, PLAYER_STATS, STATISTICS, MEDIA }

    enum PlayerTab { DETAILS, STATISTICS, MATCHES, CAREER_STATISTICS, MEDIA, FANTASY }

    enum FavoritesTab { EVENTS, TICKET_TRACKER, TEAMS, COMPETITIONS, ATHLETES }

    @Test
    public void chosenReturnsTheSelectedTabOrNull() {
        assertEquals("KNOCKOUT", PageTabs.chosen(PageTabs.COMPETITION_TABS, t -> t.equals("KNOCKOUT")));
        assertEquals("SQUAD", PageTabs.chosen(PageTabs.TEAM_TABS, t -> t.equals("SQUAD")));
        assertNull(PageTabs.chosen(PageTabs.TEAM_TABS, t -> t.equals("DETAILS")));
        assertNull(PageTabs.chosen(PageTabs.COMPETITION_TABS, t -> false));
        assertEquals("CAREER_STATISTICS", PageTabs.chosen(PageTabs.PLAYER_TABS, t -> t.equals("CAREER_STATISTICS")));
        assertNull(PageTabs.chosen(PageTabs.PLAYER_TABS, t -> t.equals("DETAILS")));
        assertEquals("ATHLETES", PageTabs.chosen(PageTabs.FAVORITES_TABS, t -> t.equals("ATHLETES")));
        assertNull(PageTabs.chosen(PageTabs.FAVORITES_TABS, t -> t.equals("EVENTS") || t.equals("TICKET_TRACKER")));
    }

    @Test
    public void everyOfferedTabIsAConstantOfThePageEnum() {
        for (String tab : PageTabs.COMPETITION_TABS) assertEquals(tab, Enum.valueOf(CompetitionTab.class, tab).name());
        for (String tab : PageTabs.TEAM_TABS) assertEquals(tab, Enum.valueOf(TeamTab.class, tab).name());
        for (String tab : PageTabs.PLAYER_TABS) assertEquals(tab, Enum.valueOf(PlayerTab.class, tab).name());
        for (String tab : PageTabs.FAVORITES_TABS) assertEquals(tab, Enum.valueOf(FavoritesTab.class, tab).name());
    }

    @Test
    public void stockWithoutAFreshPageOrAnEnumType() {
        // No onCreate note (a restored page, or a hook that did not run): stock.
        assertNull(PageTabs.competitionTab(null, CompetitionTab.class));
        assertNull(PageTabs.teamTab(null, TeamTab.class));
        assertNull(PageTabs.teamTab(null, null));
        assertNull(PageTabs.competitionTab(null, String.class));
        assertNull(PageTabs.playerTab(null, PlayerTab.class));
        assertNull(PageTabs.favoritesTab(new Object(), FavoritesTab.class));
    }

    @Test
    public void theFreshMarkIsTakenOnce() {
        Object page = new Object();
        PageTabs.onFavoritesView(page, null);
        assertTrue(PageTabs.takeFresh(page));
        assertFalse(PageTabs.takeFresh(page));
        PageTabs.onFavoritesView(null, null);
        assertFalse(PageTabs.takeFresh(null));
    }
}
