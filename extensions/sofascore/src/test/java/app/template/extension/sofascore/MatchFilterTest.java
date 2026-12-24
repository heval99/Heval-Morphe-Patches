package app.template.extension.sofascore;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** The rules of "Hide finished matches" and "Hide competition types", on stand-ins with Sofascore's getter names. */
public class MatchFilterTest {
    public enum Gender { Male, Female }

    public enum TournamentType { LEAGUE, CUP, FRIENDLY }

    public static final class Team {
        private final String name;
        private final Gender gender;

        Team(String name, Gender gender) {
            this.name = name;
            this.gender = gender;
        }

        public String getName() {
            return name;
        }

        public Gender getGender() {
            return gender;
        }
    }

    public static final class Competition {
        private final String name, slug;
        private final Gender gender;

        Competition(String name, String slug, Gender gender) {
            this.name = name;
            this.slug = slug;
            this.gender = gender;
        }

        public String getName() {
            return name;
        }

        public String getSlug() {
            return slug;
        }

        public Gender getGender() {
            return gender;
        }
    }

    public static final class Tournament {
        private final String name, slug;
        private final TournamentType type;
        private final Competition competition;

        Tournament(String name, String slug, TournamentType type, Competition competition) {
            this.name = name;
            this.slug = slug;
            this.type = type;
            this.competition = competition;
        }

        public String getName() {
            return name;
        }

        public String getSlug() {
            return slug;
        }

        public TournamentType getCompetitionType() {
            return type;
        }

        public Competition getUniqueTournament() {
            return competition;
        }
    }

    public static class Event {
        private final Tournament tournament;
        private final Team home, away;
        private final Map<String, List<String>> filters = new HashMap<>();
        private String status = "notstarted";

        Event(Tournament tournament, Team home, Team away) {
            this.tournament = tournament;
            this.home = home;
            this.away = away;
        }

        Event tag(String row, String... values) {
            filters.put(row, Arrays.asList(values));
            return this;
        }

        Event status(String status) {
            this.status = status;
            return this;
        }

        public Tournament getTournament() {
            return tournament;
        }

        public Team getHomeTeam() {
            return home;
        }

        public Team getAwayTeam() {
            return away;
        }

        public Map<String, List<String>> getEventFilters() {
            return filters.isEmpty() ? null : filters;
        }

        public String getStatusType() {
            return status;
        }
    }

    /** A match whose tags cannot be read. */
    public static final class Broken extends Event {
        Broken(Tournament tournament) {
            super(tournament, null, null);
        }

        @Override
        public Map<String, List<String>> getEventFilters() {
            throw new IllegalStateException();
        }
    }

    private static final MatchFilter.Types ALL = new MatchFilter.Types(true, true, true, false);

    private static Event match(String competition, String slug) {
        return new Event(new Tournament(competition, slug, TournamentType.LEAGUE, new Competition(competition, slug, null)), new Team("A", null), new Team("B", null));
    }

    private static Event match(Gender competition, Gender home, Gender away) {
        return new Event(new Tournament("Cup", "cup", TournamentType.CUP, new Competition("Cup", "cup", competition)), new Team("A", home), new Team("B", away));
    }

    @Test
    public void womenByTagFirst() throws Exception {
        assertTrue(MatchFilter.isWomen(match("Serie A", "serie-a").tag("gender", "F")));
        // The tag wins over a name that sounds like one, and over the fields below it.
        assertFalse(MatchFilter.isWomen(match("Women's Cup", "womens-cup").tag("gender", "M")));
        assertFalse(MatchFilter.isWomen(match(Gender.Female, Gender.Female, Gender.Female).tag("gender", "M")));
    }

    @Test
    public void mixedMatchesStay() throws Exception {
        assertFalse(MatchFilter.isWomen(match("Mixed doubles", "mixed-doubles").tag("gender", "X")));
        assertFalse(MatchFilter.isWomen(match("Mixed doubles", "mixed-doubles").tag("gender", "M", "F")));
        assertFalse(MatchFilter.isWomen(match(null, Gender.Female, Gender.Male)));
    }

    @Test
    public void womenWithoutTag() throws Exception {
        assertTrue(MatchFilter.isWomen(match(Gender.Female, null, null)));
        assertFalse(MatchFilter.isWomen(match(Gender.Male, Gender.Female, Gender.Female)));
        assertTrue(MatchFilter.isWomen(match(null, Gender.Female, null)));
        assertFalse(MatchFilter.isWomen(match(null, Gender.Male, Gender.Male)));
        assertTrue(MatchFilter.isWomen(match("Women's Super League", "womens-super-league")));
        assertFalse(MatchFilter.isWomen(match("Premier League", "premier-league")));
        // An empty tag list says nothing.
        assertTrue(MatchFilter.isWomen(match(Gender.Female, null, null).tag("gender")));
    }

    @Test
    public void youthByTagThenNames() throws Exception {
        assertTrue(MatchFilter.isYouth(match("Some Cup", "some-cup").tag("level", "youth", "national")));
        assertFalse(MatchFilter.isYouth(match("NCAA", "ncaa").tag("level", "college")));
        assertTrue(MatchFilter.isYouth(match("U21 League", "u21-league").tag("level", "pro")));
        assertFalse(MatchFilter.isYouth(match("Junior League", "junior-league").tag("level", "pro")));
        assertTrue(MatchFilter.isYouth(match("U21 League", "u21-league").tag("gender", "M")));
        assertTrue(MatchFilter.isYouth(match("UEFA Youth League", "uefa-youth-league")));
        assertFalse(MatchFilter.isYouth(match("Premier League", "premier-league")));
    }

    @Test
    public void youthByTeamsOnlyWithAnAge() throws Exception {
        Tournament cup = new Tournament("Cup", "cup", TournamentType.CUP, null);
        assertTrue(MatchFilter.isYouth(new Event(cup, new Team("Spain U19", null), new Team("Italy U19", null))));
        assertFalse(MatchFilter.isYouth(new Event(cup, new Team("Spain U19", null), new Team("Italy", null))));
        assertFalse(MatchFilter.isYouth(new Event(cup, new Team("Boca Juniors", null), new Team("Argentinos Juniors", null))));
    }

    @Test
    public void friendliesByTypeThenNames() throws Exception {
        Competition none = null;
        assertTrue(MatchFilter.isFriendly(new Event(new Tournament("Emirates Cup", "emirates-cup", TournamentType.FRIENDLY, none), null, null)));
        assertTrue(MatchFilter.isFriendly(match("Club Friendly Games", "club-friendly-games")));
        assertTrue(MatchFilter.isFriendly(match("Int. Friendly Games, Women", "int-friendly-games-women")));
        assertTrue(MatchFilter.isFriendly(match("Amistosos", "x")));
        // A named pre-season cup that is filed as a cup is not caught.
        assertFalse(MatchFilter.isFriendly(new Event(new Tournament("Emirates Cup", "emirates-cup", TournamentType.CUP, none), null, null)));
        assertFalse(MatchFilter.isFriendly(match("Premier League", "premier-league")));
        assertFalse(MatchFilter.isFriendly(match("Unfriendlyville League", "unfriendlyville-league")));
        assertFalse(MatchFilter.isFriendly(new Event(null, null, null)));
    }

    @Test
    public void aWomensFriendlyGoesWithEitherSwitch() {
        Event match = match("Int. Friendly Games, Women", "int-friendly-games-women").tag("gender", "F");
        assertTrue(MatchFilter.hiddenType(match, new MatchFilter.Types(true, false, false, false)));
        assertTrue(MatchFilter.hiddenType(match, new MatchFilter.Types(false, false, true, false)));
        assertFalse(MatchFilter.hiddenType(match, new MatchFilter.Types(false, true, false, false)));
        assertFalse(MatchFilter.hiddenType(match, new MatchFilter.Types(false, false, false, false)));
    }

    @Test
    public void aRuleThatFailsHidesNothingButTheOthersStillWork() {
        Tournament friendly = new Tournament("Club Friendly Games", "club-friendly-games", TournamentType.FRIENDLY, null);
        assertTrue(MatchFilter.hiddenType(new Broken(friendly), ALL));
        assertFalse(MatchFilter.hiddenType(new Broken(friendly), new MatchFilter.Types(true, true, false, false)));
        assertFalse(MatchFilter.hiddenType("no match", ALL));
        assertFalse(MatchFilter.hiddenType(null, ALL));
    }

    @Test
    public void onlyAMatchWithAResultIsFinished() throws Exception {
        assertTrue(MatchFilter.isFinished(match("A", "a").status("finished")));
        for (String status : new String[] {"notstarted", "inprogress", "canceled", "postponed", "interrupted", null}) {
            assertFalse(MatchFilter.isFinished(match("A", "a").status(status)));
        }
    }

    @Test
    public void todayIsThePhonesDate() {
        Calendar noon = Calendar.getInstance();
        noon.set(2026, Calendar.DECEMBER, 24, 12, 0, 0);
        long now = noon.getTimeInMillis(), day = 24 * 60 * 60;
        assertTrue(MatchFilter.isToday(now / 1000 - 11 * 60 * 60, now));
        assertTrue(MatchFilter.isToday(now / 1000 + 11 * 60 * 60, now));
        assertFalse(MatchFilter.isToday(now / 1000 - day, now));
        assertFalse(MatchFilter.isToday(now / 1000 + day, now));
        assertFalse(MatchFilter.isToday(now / 1000 - 365 * day, now));
    }

    @Test
    public void everythingStaysWhileTheSwitchesAreOff() {
        Event match = match("Club Friendly Games", "club-friendly-games").tag("gender", "F").tag("level", "youth").status("finished");
        assertTrue(MatchFilter.keeps(match, System.currentTimeMillis() / 1000));
        assertTrue(MatchFilter.keeps(null, 0));
        Object marker = new Object();
        assertSame(marker, MatchFilter.filterLive(marker));
        assertNull(MatchFilter.filterLive(null));
    }
}
