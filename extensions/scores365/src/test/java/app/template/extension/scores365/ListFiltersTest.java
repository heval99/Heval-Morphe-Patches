package app.template.extension.scores365;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public class ListFiltersTest {
    public static final class Game {
        private final int competition;

        Game(int competition) {
            this.competition = competition;
        }

        public int getCompetitionID() {
            return competition;
        }
    }

    public static final class Competition {
        private final int country;

        Competition(int country) {
            this.country = country;
        }

        public int getCid() {
            return country;
        }
    }

    private static final Set<String> NONE = Collections.emptySet();

    private final Map<Object, Object> competitions = new LinkedHashMap<>();
    private final Map<Object, Object> games = new LinkedHashMap<>();
    private final Game hidden = new Game(7);

    public ListFiltersTest() {
        competitions.put(7, new Competition(1));
        competitions.put(8, new Competition(2));
        games.put(100, new Game(8));
        games.put(101, hidden);
        games.put(102, new Game(8));
    }

    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    @Test
    public void listsLeaveHiddenGamesOut() {
        for (Map<?, ?> view : Arrays.asList(ListFilters.gamesView(games, competitions, set("7"), NONE),
                ListFilters.gamesView(games, competitions, NONE, set("1")))) {
            assertEquals(Arrays.<Object>asList(100, 102), new ArrayList<Object>(view.keySet()));
            assertEquals(2, view.size());
            assertEquals(2, view.values().size());
            assertFalse(view.containsValue(hidden));
            // The app copies the map before it builds "My scores".
            assertEquals(2, new LinkedHashMap<Object, Object>(view).size());
        }
        assertTrue(ListFilters.gamesView(games, competitions, set("7", "8"), NONE).isEmpty());
    }

    /** The daily check unfollows every match whose id is not in the map; the match page asks by id. */
    @Test
    public void aHiddenGameIsStillFoundByItsId() {
        Map view = ListFilters.gamesView(games, competitions, set("7"), NONE);
        assertTrue(view.containsKey(101));
        assertTrue(view.keySet().contains(101));
        assertSame(hidden, view.get(101));
        assertFalse(view.containsKey(999));
        assertNull(view.get(999));
    }

    /** The app takes the match out of a one-match response without asking whether there is one. */
    @Test
    public void theOnlyMatchOfAResponseIsGivenToACallerThatExpectsIt() {
        Map view = ListFilters.gamesView(new LinkedHashMap<Object, Object>(Collections.singletonMap(101, hidden)), competitions, set("7"), NONE);
        assertSame(hidden, ((Map.Entry<?, ?>) view.entrySet().iterator().next()).getValue());
        assertSame(hidden, view.values().iterator().next());
        // A list or an update that asks first gets nothing.
        for (Object game : view.values()) throw new AssertionError("listed " + game);
        assertTrue(view.isEmpty());
        // With a match to show, that one comes first.
        assertSame(games.get(100), ListFilters.gamesView(games, competitions, set("7"), NONE).values().iterator().next());
        Iterator<?> none = view.entrySet().iterator();
        none.next();
        try {
            none.next();
            throw new AssertionError("a second match");
        } catch (java.util.NoSuchElementException expected) {
            // One entry at most.
        }
    }

    @Test
    public void updatesReachTheAppsOwnMap() {
        Map view = ListFilters.gamesView(games, competitions, set("7"), NONE);
        Game added = new Game(8);
        view.put(103, added);
        view.putAll(Collections.singletonMap(104, new Game(7)));
        view.remove(100);
        assertSame(added, games.get(103));
        assertTrue(games.containsKey(104));
        assertFalse(games.containsKey(100));
        assertEquals("the view is live", Arrays.<Object>asList(102, 103), new ArrayList<Object>(view.keySet()));
        Iterator<?> each = view.entrySet().iterator();
        each.next();
        each.remove();
        assertFalse(games.containsKey(102));
        assertTrue(games.containsKey(101));
    }

    @Test
    public void hiddenCompetitionsAreFoundButNotListed() {
        LinkedHashMap view = ListFilters.competitionsView(competitions, NONE, set("1"));
        ArrayList<Object> walked = new ArrayList<>();
        ((LinkedHashMap<Object, Object>) view).forEach((id, competition) -> walked.add(id));
        assertEquals(Collections.<Object>singletonList(8), walked);
        assertEquals(Collections.<Object>singletonList(8), new ArrayList<Object>(view.keySet()));
        assertEquals(1, view.size());
        assertFalse(view.isEmpty());
        assertSame(competitions.get(7), view.get(7));
        assertTrue(view.containsKey(7));
        LinkedHashMap<Object, Object> copy = new LinkedHashMap<>();
        copy.putAll(view);
        assertEquals(1, copy.size());
        view.put(9, new Competition(3));
        view.putAll(Collections.singletonMap(10, new Competition(1)));
        assertTrue(competitions.containsKey(9) && competitions.containsKey(10));
        assertEquals(2, view.values().size());
    }

    private static class Response {
        private final Map<Object, Object> countries = new LinkedHashMap<>();
    }

    private static final class PagedResponse extends Response { }

    @Test
    public void theResponsesFieldsAreFoundFromASubclass() throws Exception {
        PagedResponse response = new PagedResponse();
        assertSame(((Response) response).countries, ListFilters.fieldOf(response, "countries").get(response));
        try {
            ListFilters.fieldOf(response, "missing");
            throw new AssertionError("found a field that is not there");
        } catch (NoSuchFieldException expected) {
            // Reported by the caller.
        }
    }

    @Test
    public void anUnreadableGameStaysListed() {
        games.put(105, null);
        assertEquals(3, ListFilters.gamesView(games, competitions, set("7"), NONE).size());
    }
}
