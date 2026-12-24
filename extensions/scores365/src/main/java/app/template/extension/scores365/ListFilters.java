package app.template.extension.scores365;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import app.template.extension.hevalcontrols.HevalSettings;
import app.template.extension.hevalcontrols.NameRules;

/**
 * "Hidden competitions" and "Hidden countries" for 365Scores. The parsed games response
 * ({@code com.scores365.entitys.GamesObj}) has its {@code games} and {@code competitions} getters
 * patched to hand their map to {@link #filterGames(Object, Map)} and
 * {@link #filterCompetitions(Object, LinkedHashMap)}: a game of a hidden competition, or of a
 * competition whose country is hidden, is left out when the returned map is listed, and so is the
 * competition. Looking a game up by its id, and the updates the app writes into the map, go to the
 * response itself ({@link Listing}), so a match page opens and a followed match stays followed. An
 * empty pick is the stock behaviour.
 *
 * <p>"Hide competition types" and "Hide competitions by name" (2026-12-24) are further {@link Rules} of the
 * same two lists: women's by the app's own {@code CompetitionObj.isFemale()}, youth, reserves and the user's
 * words by the competition's name.
 *
 * <p>Keys: a competition by its id (as in {@code GameObj.getCompetitionID()} and the
 * {@code competitions} map), a country by its id ({@code CompetitionObj.getCid()}). The picker
 * learns its options from the responses the app loads: {@link #filterCompetitions} reports every
 * competition ("country · name") and country it sees. Because this is a getter of the shared
 * response type, a hidden competition is also gone from any team or competition page's match list;
 * standings, news, search and notifications are not filtered.
 *
 * <p>Every entry point fails open (returns its input) on any error.
 */
@SuppressWarnings("unused")
public final class ListFilters {
    private static final String TAG = "Morphe-365Filters";

    public static final String COMPETITIONS = "scores365.hidden_competitions";
    public static final String COUNTRIES = "scores365.hidden_countries";
    public static final String WOMEN = "scores365.hide_women";
    public static final String YOUTH = "scores365.hide_youth";
    public static final String RESERVES = "scores365.hide_reserves";
    public static final String FRIENDLIES = "scores365.hide_friendlies";
    public static final String NAMES = "scores365.hide_names";

    private static final String SEPARATOR = " · ";

    private ListFilters() { }

    private static final Map<Object, Boolean> REPORTED = Collections.synchronizedMap(new WeakHashMap<Object, Boolean>());

    private static volatile boolean failed;
    private static volatile Method competitionIdOfGame;
    private static volatile Method countryIdOfCompetition;
    private static volatile Method womenOfCompetition;
    private static volatile Method nameMethod;
    private static volatile Field competitionsField;
    private static volatile Field countriesField;

    /** What the user hides, read once per list so one list never mixes two answers. */
    static final class Rules {
        final Set<String> competitions, countries;
        final boolean women, youth, reserves, friendlies, names;

        Rules(Set<String> competitions, Set<String> countries, boolean women, boolean youth, boolean reserves,
              boolean friendlies, boolean names) {
            this.competitions = competitions;
            this.countries = countries;
            this.women = women;
            this.youth = youth;
            this.reserves = reserves;
            this.friendlies = friendlies;
            this.names = names;
        }

        static Rules read() {
            return new Rules(HevalSettings.getHidden(COMPETITIONS), HevalSettings.getHidden(COUNTRIES),
                    HevalSettings.isEnabled(WOMEN), HevalSettings.isEnabled(YOUTH), HevalSettings.isEnabled(RESERVES),
                    HevalSettings.isEnabled(FRIENDLIES),
                    !HevalSettings.getHidden(NAMES).isEmpty());
        }

        /** Nothing is hidden: the stock map is returned as it is. */
        boolean none() {
            return competitions.isEmpty() && countries.isEmpty() && !women && !youth && !reserves && !friendlies && !names;
        }
    }

    /** Patched into GamesObj.getGames()'s return: {@code games} without the hidden competitions' games. */
    public static Map filterGames(Object response, Map games) {
        try {
            if (response == null || games == null || games.isEmpty()) return games;
            Rules rules = Rules.read();
            if (rules.none()) return games;
            return gamesView(games, competitionsOf(response), rules);
        } catch (Throwable failure) {
            Log.w(TAG, "games filter failed open: " + failure);
            return games;
        }
    }

    /**
     * Patched into GamesObj.getCompetitions()'s return: reports the competitions and countries the
     * app shows (for the pickers), then returns {@code competitions} without the hidden ones.
     */
    public static LinkedHashMap filterCompetitions(Object response, LinkedHashMap competitions) {
        try {
            if (response == null || competitions == null) return competitions;
            report(response, competitions);
            Rules rules = Rules.read();
            if (rules.none() || competitions.isEmpty()) return competitions;
            return competitionsView(competitions, rules);
        } catch (Throwable failure) {
            Log.w(TAG, "competitions filter failed open: " + failure);
            return competitions;
        }
    }

    static Map gamesView(Map games, final Map<?, ?> competitions, final Rules rules) {
        // The app lists the games several times and a competition has many, so each competition is asked once.
        final Map<Integer, Boolean> answers = new ConcurrentHashMap<>();
        return new Listing(games, new Listing.Hidden() {
            @Override
            public boolean test(Object id, Object game) {
                try {
                    if (game == null) return false;
                    Method method = competitionIdOfGame;
                    if (method == null) {
                        method = game.getClass().getMethod("getCompetitionID");
                        competitionIdOfGame = method;
                    }
                    int competitionId = (Integer) method.invoke(game);
                    Boolean known = answers.get(competitionId);
                    if (known != null) return known;
                    Object competition = competitions == null ? null : competitions.get(competitionId);
                    boolean hidden = hiddenCompetition(competitionId, competition, rules);
                    // A competition the response has not got yet is asked again.
                    if (competition != null) answers.put(competitionId, hidden);
                    return hidden;
                } catch (Throwable failure) {
                    return shown(failure);
                }
            }
        });
    }

    static LinkedHashMap competitionsView(Map competitions, final Rules rules) {
        return new Listing.Linked(competitions, new Listing.Hidden() {
            @Override
            public boolean test(Object id, Object competition) {
                try {
                    return hiddenCompetition(id, competition, rules);
                } catch (Throwable failure) {
                    return shown(failure);
                }
            }
        });
    }

    /** An entry that can't be read is listed as in the stock app. */
    private static boolean shown(Throwable failure) {
        if (!failed) {
            failed = true;
            Log.w(TAG, "an entry could not be read: " + failure.getClass().getName());
        }
        return false;
    }

    private static boolean hiddenCompetition(Object id, Object competition, Rules rules) throws Exception {
        if (rules.competitions.contains(String.valueOf(id))) return true;
        if (competition == null) return false;
        if (!rules.countries.isEmpty() && rules.countries.contains(String.valueOf(countryIdOf(competition)))) return true;
        if (rules.women && isWomen(competition)) return true;
        if (!rules.youth && !rules.reserves && !rules.friendlies && !rules.names) return false;
        String name = nameOf(competition);
        return rules.youth && NameRules.isYouth(name) || rules.reserves && NameRules.isReserve(name)
                || rules.friendlies && NameRules.isFriendly(name)
                || rules.names && NameRules.matches(NAMES, name);
    }

    /** The app's own mark; a failure shows the competition, is noted for the user and leaves the other rules working. */
    private static boolean isWomen(Object competition) {
        try {
            Method method = womenOfCompetition;
            if (method == null) {
                method = competition.getClass().getMethod("isFemale");
                womenOfCompetition = method;
            }
            return (Boolean) method.invoke(competition);
        } catch (Throwable failure) {
            HevalSettings.reportFailure(WOMEN, failure);
            return false;
        }
    }

    private static int countryIdOf(Object competition) throws Exception {
        Method method = countryIdOfCompetition;
        if (method == null) {
            method = competition.getClass().getMethod("getCid");
            countryIdOfCompetition = method;
        }
        return (Integer) method.invoke(competition);
    }

    /** The response's raw {@code competitions} map (the getter is patched, so the field is read). */
    private static Map<?, ?> competitionsOf(Object response) throws Exception {
        Field field = competitionsField;
        if (field == null) {
            field = fieldOf(response, "competitions");
            competitionsField = field;
        }
        return (Map<?, ?>) field.get(response);
    }

    private static Map<?, ?> countriesOf(Object response) throws Exception {
        Field field = countriesField;
        if (field == null) {
            field = fieldOf(response, "countries");
            countriesField = field;
        }
        return (Map<?, ?>) field.get(response);
    }

    /** A private field of the response type; the app also hands out subclasses of it. */
    static Field fieldOf(Object response, String name) throws NoSuchFieldException {
        for (Class<?> type = response.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException inherited) {
                // Look in the class above.
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static String nameOf(Object entity) throws Exception {
        Method method = nameMethod;
        if (method == null) {
            method = entity.getClass().getMethod("getName");
            nameMethod = method;
        }
        Object name = method.invoke(entity);
        return name == null ? "" : name.toString();
    }

    /** Tells the pickers which competitions and countries this response shows (once per response). */
    private static void report(Object response, Map<?, ?> competitions) throws Exception {
        if (REPORTED.put(competitions, Boolean.TRUE) != null) return;
        Map<?, ?> countries = countriesOf(response);
        for (Object entry : competitions.entrySet()) {
            Map.Entry<?, ?> pair = (Map.Entry<?, ?>) entry;
            Object competition = pair.getValue();
            if (competition == null) continue;
            String name = nameOf(competition);
            if (name.isEmpty()) continue;
            String country = "";
            Object countryObj = countries == null ? null : countries.get(countryIdOf(competition));
            if (countryObj != null) country = nameOf(countryObj);
            HevalSettings.reportOptionsSeen(COMPETITIONS, String.valueOf(pair.getKey()), country.isEmpty() ? name : country + SEPARATOR + name);
        }
        if (countries != null) {
            for (Object entry : countries.entrySet()) {
                Map.Entry<?, ?> pair = (Map.Entry<?, ?>) entry;
                if (pair.getValue() == null) continue;
                String name = nameOf(pair.getValue());
                if (!name.isEmpty()) HevalSettings.reportOptionsSeen(COUNTRIES, String.valueOf(pair.getKey()), name);
            }
        }
    }
}
