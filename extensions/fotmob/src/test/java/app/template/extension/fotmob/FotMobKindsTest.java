package app.template.extension.fotmob;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

/** The kinds of FotMob's leagues and hiding a whole kind. */
public class FotMobKindsTest {
    private static String kind(String code, boolean resolved, boolean female, String... names) {
        return FotMobKinds.kind(code, resolved, female, names).kind;
    }

    @Test
    public void countryCodeAndNamesDecide() {
        assertEquals("leagues", kind("ENG", true, false, "Premier League", null));
        assertEquals("cups", kind("ENG", true, false, "FA Cup", ""));
        assertEquals("women", kind("ENG", true, true, "Super League"));
        assertEquals("youth", kind("ENG", true, false, "Premier League U18"));
        assertEquals("continental", kind("INT-2", true, false, "Champions League"));
        assertEquals("national", kind("INT", true, false, "Baltic games"));
        assertEquals("friendlies", kind("INT", true, false, "Friendlies"));
        // A match list writes "INT" for both; the name has to say it.
        assertEquals("continental", kind("INT", false, false, "Champions League"));
        assertEquals("national", kind("INT", false, false, "World Cup"));
    }

    /** A match list writes "INT" for clubs and national teams: until the league is known, the label is neither. */
    @Test
    public void anUnknownInternationalLeagueIsJustInternational() {
        assertEquals("International", CountryFilter.countryLabel(null, "INT", 990020, 990021));
        assertEquals("England", CountryFilter.countryLabel(null, "ENG", 990020, 0));
        org.junit.Assert.assertNull(CountryFilter.countryLabel(null, "AAA", 990020, 0));
    }

    @Test
    public void aStageGoesByItsCompetition() {
        assertEquals("leagues", kind("DEN", true, false, CountryFilter.competitionName("Super League", "Super League Relegation Cup")));
        assertEquals("cups", kind("DEN", true, false, CountryFilter.competitionName("", "Relegation Cup")));
    }

    @Test
    public void aWholeKindHidesItsLeaguesAndTheirStages() {
        Set<String> women = new HashSet<>(Collections.singletonList("@women"));
        CompetitionFilter.learnKind(null, 990001, 0, "ENG", true, "Super League");
        CompetitionFilter.learnKind(null, 990002, 0, "ENG", false, "Premier League");
        assertTrue(CompetitionFilter.isHidden(women, 990001, 0));
        assertFalse(CompetitionFilter.isHidden(women, 990002, 0));
        assertTrue("a stage", CompetitionFilter.isHidden(women, 990010, 990001));
        CompetitionFilter.learnParent(990010, 990001);
        assertTrue("a stage named by its id only", CompetitionFilter.isHidden(women, 990010, 0));
        assertFalse("unknown stays", CompetitionFilter.isHidden(women, 990003, 0));
        assertFalse(CompetitionFilter.isHidden(Collections.singleton("990002"), 990001, 0));
    }
}
