package app.template.extension.sofascore;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.template.extension.hevalcontrols.AppContext;
import app.template.extension.hevalcontrols.HevalSettings;

/**
 * Spoiler-free standings (Patch settings switch {@value #STANDINGS}, on by default, depending on the
 * master switch; added 2026-12-15): a standings table must not show how a marked match is going.
 *
 * <p><b>Storage.</b> The marks stay the event id list {@link SpoilerFree#MATCHES} (unchanged, so old
 * marks keep working). Next to it, in this app's private preferences {@value #PREFS}, each marked
 * match keeps "home team id, away team id, unique tournament id, kickoff (epoch seconds)" under
 * {@value #MATCH_PREFIX} + event id ({@link MatchInfo}). It is written when the match is marked and,
 * for a mark without it (made before 2026-12-15) or with changed data, whenever the app shows that
 * match's Event (match lists, search, widget, match page: {@link #seenIfMarked}). The last status
 * type seen per marked match is kept in memory only.
 *
 * <p><b>Rule</b> ({@link #hidesTable}). Every standings table the app reads goes through
 * {@link #standings} (StandingsResponse.getStandings, the only way to the tables), which drops each
 * table that would give a marked match away:
 * <ul>
 * <li>A marked competition: its tables hide while any row is playing live (the row's live column,
 * liveMatchWinnerCodeColumn, is set), and always while {@link SpoilerFree#KEEP_FINAL_HIDDEN} is on
 * (every finished match of the competition stays hidden, and the table carries their results).</li>
 * <li>A marked match: a table of its competition (or of an unknown competition) that lists its home or
 * away team hides while either team's row is live, or while the match was last seen live (an
 * observation older than {@value #LIVE_OBSERVATION_HOURS} hours no longer counts). After full time
 * (seen "finished") it shows again, unless final scores stay hidden. With final scores hidden it
 * hides from kick-off on (the table carries the result from then until the user un-marks the
 * match); only a match known not to have started (kickoff in the future and not seen live) leaves
 * it alone.</li>
 * </ul>
 * A table whose rows cannot be read hides while anything is marked (fails closed). A failure before
 * the tables are looked at (the settings) shows them (stock).
 */
@SuppressWarnings("unused")
public final class SpoilerStandings {
    static final String STANDINGS = "sofascore.spoiler_standings";
    static final String PREFS = "heval_sofascore_spoiler";
    static final String MATCH_PREFIX = "m.";
    /** A live status seen longer ago than this no longer hides a table on its own. */
    static final int LIVE_OBSERVATION_HOURS = 6;
    private static final long LIVE_OBSERVATION_MILLIS = LIVE_OBSERVATION_HOURS * 3600_000L;
    /** Above this many stored matches, entries of un-marked matches are dropped. */
    static final int MAX_STORED = HevalSettings.MAX_HIDDEN + 50;

    private SpoilerStandings() {
    }

    // ---------------------------------------------------------------------------------------
    // Storage
    // ---------------------------------------------------------------------------------------

    /** What is stored next to a marked event id: both team ids, the unique tournament id and the kickoff. 0 = unknown. */
    static final class MatchInfo {
        final int home;
        final int away;
        final int competition;
        final long start;

        MatchInfo(int home, int away, int competition, long start) {
            this.home = home;
            this.away = away;
            this.competition = competition;
            this.start = start;
        }

        /** "home,away,competition,start". */
        String encode() {
            return home + "," + away + "," + competition + "," + start;
        }

        /** The stored value, or null when it is missing or unreadable (the match is then treated as an old mark). */
        static MatchInfo decode(String value) {
            if (value == null) return null;
            String[] parts = value.split(",", -1);
            if (parts.length < 4) return null;
            try {
                MatchInfo info = new MatchInfo(Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()), Long.parseLong(parts[3].trim()));
                return info.home > 0 || info.away > 0 ? info : null;
            } catch (NumberFormatException unreadable) {
                return null;
            }
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof MatchInfo)) return false;
            MatchInfo that = (MatchInfo) other;
            return home == that.home && away == that.away && competition == that.competition && start == that.start;
        }

        @Override
        public int hashCode() {
            return ((home * 31 + away) * 31 + competition) * 31 + (int) (start ^ (start >>> 32));
        }
    }

    /** Where the match data lives; tests use a map. */
    interface Store {
        /** Every stored entry, event id to encoded value. */
        Map<String, String> load();

        /** Stores {@code value} for {@code eventId}, or removes it when null; false when it was not written. */
        boolean save(String eventId, String value);
    }

    private static final Store PREFERENCES = new Store() {
        private SharedPreferences preferences() {
            Context context = AppContext.currentApplication();
            return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }

        @Override
        public Map<String, String> load() {
            SharedPreferences preferences = preferences();
            if (preferences == null) return null;
            Map<String, String> entries = new HashMap<>();
            for (Map.Entry<String, ?> entry : preferences.getAll().entrySet()) {
                if (entry.getKey().startsWith(MATCH_PREFIX) && entry.getValue() instanceof String) {
                    entries.put(entry.getKey().substring(MATCH_PREFIX.length()), (String) entry.getValue());
                }
            }
            return entries;
        }

        @Override
        public boolean save(String eventId, String value) {
            SharedPreferences preferences = preferences();
            if (preferences == null) return false;
            SharedPreferences.Editor editor = preferences.edit();
            if (value == null) {
                editor.remove(MATCH_PREFIX + eventId);
            } else {
                editor.putString(MATCH_PREFIX + eventId, value);
            }
            editor.apply();
            return true;
        }
    };

    /** The stored matches, loaded on first use; null until a load succeeded. Guarded by LOCK. */
    private static Map<String, MatchInfo> infos;
    /** Entries kept in memory whose write failed; retried at the next sighting. Guarded by LOCK. */
    private static final Set<String> unsaved = new HashSet<>();
    private static Store store = PREFERENCES;
    private static final Object LOCK = new Object();

    /** A status type and when it was seen. */
    static final class Observation {
        final String status;
        final long atMillis;

        Observation(String status, long atMillis) {
            this.status = status;
            this.atMillis = atMillis;
        }
    }

    /** The last status seen per marked event id (memory only). Guarded by LOCK. */
    private static final Map<String, Observation> observations = new HashMap<>();

    /** The loaded entries (created empty when the store cannot be read yet). Call with LOCK held. */
    private static Map<String, MatchInfo> infosLocked() {
        if (infos != null) return infos;
        Map<String, String> raw = store.load();
        if (raw == null) return new HashMap<>(); // No Context yet: try again at the next call.
        Map<String, MatchInfo> loaded = new HashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            MatchInfo info = MatchInfo.decode(entry.getValue());
            if (info != null) loaded.put(entry.getKey(), info);
        }
        infos = loaded;
        return loaded;
    }

    /**
     * Records {@code info} and the status of the marked match {@code eventId}: the status in memory,
     * the match data in the store when it is new or changed (or its last write failed). Pure apart
     * from the store and the two maps.
     */
    static void remember(String eventId, MatchInfo info, String status, long nowMillis) {
        if (eventId == null) return;
        synchronized (LOCK) {
            observations.put(eventId, new Observation(status, nowMillis));
            if (info == null) return;
            Map<String, MatchInfo> current = infosLocked();
            if (info.equals(current.get(eventId)) && !unsaved.contains(eventId)) return;
            current.put(eventId, info);
            if (store.save(eventId, info.encode())) {
                unsaved.remove(eventId);
            } else {
                unsaved.add(eventId);
            }
            if (current.size() > MAX_STORED) prune(current);
        }
    }

    /** Drops the entries of matches no longer marked (only when the marks are known). Call with LOCK held. */
    private static void prune(Map<String, MatchInfo> current) {
        if (!HevalSettings.isReady()) return;
        Set<String> marked = HevalSettings.pickedHidden(SpoilerFree.MATCHES);
        for (String eventId : new ArrayList<>(current.keySet())) {
            if (!marked.contains(eventId)) forgetLocked(eventId);
        }
    }

    /** Drops what is kept for {@code eventId} (the user un-marked it on its page). */
    static void forget(String eventId) {
        if (eventId == null) return;
        synchronized (LOCK) {
            forgetLocked(eventId);
        }
    }

    private static void forgetLocked(String eventId) {
        observations.remove(eventId);
        unsaved.remove(eventId);
        Map<String, MatchInfo> current = infosLocked();
        if (current.remove(eventId) != null || infos == null) store.save(eventId, null);
    }

    /** The stored data of a marked match, or null (an old mark not seen since). */
    static MatchInfo infoOf(String eventId) {
        synchronized (LOCK) {
            return infosLocked().get(eventId);
        }
    }

    /** For tests: a store and empty memory. */
    static void resetForTests(Store testStore) {
        synchronized (LOCK) {
            store = testStore;
            infos = null;
            unsaved.clear();
            observations.clear();
        }
    }

    // ---------------------------------------------------------------------------------------
    // Sightings
    // ---------------------------------------------------------------------------------------

    private static int positive(Object id) {
        return id instanceof Integer && (Integer) id > 0 ? (Integer) id : 0;
    }

    private static int idOf(Object model) throws Exception {
        return model == null ? 0 : positive(CountryFilter.call(model, "getId"));
    }

    /** The match data of Sofascore's Event, or null when neither team id can be read. */
    static MatchInfo matchInfo(Object event) throws Exception {
        int home = idOf(CountryFilter.call(event, "getHomeTeam"));
        int away = idOf(CountryFilter.call(event, "getAwayTeam"));
        if (home == 0 && away == 0) return null;
        Object tournament = CountryFilter.call(event, "getTournament");
        Object competition = tournament == null ? null : CountryFilter.call(tournament, "getUniqueTournament");
        Object start = CountryFilter.call(event, "getStartTimestamp");
        return new MatchInfo(home, away, idOf(competition), start instanceof Long ? (Long) start : 0L);
    }

    /**
     * Called from the hooks that already see a marked match's Event ({@link SpoilerFree}): records
     * its status and fills in or refreshes its stored data. {@code eventId} is its marked key.
     */
    static void seen(String eventId, Object event) {
        if (eventId == null || event == null) return;
        try {
            remember(eventId, matchInfo(event), SpoilerFree.statusType(event), System.currentTimeMillis());
        } catch (Throwable failure) {
            SpoilerFailures.report("standings.seen", STANDINGS, failure);
        }
    }

    /** {@link #seen} for an Event that may or may not be marked (the Compose row mapper sees every Event). */
    static void seenIfMarked(Object event) {
        if (event == null) return;
        try {
            Object id = CountryFilter.call(event, "getId");
            if (positive(id) == 0) return;
            String key = Integer.toString((Integer) id);
            if (HevalSettings.isHidden(SpoilerFree.MATCHES, key)) seen(key, event);
        } catch (Throwable failure) {
            SpoilerFailures.report("standings.seenIfMarked", STANDINGS, failure);
        }
    }

    // ---------------------------------------------------------------------------------------
    // The rule
    // ---------------------------------------------------------------------------------------

    /** What the rule reads of one standings table: its unique tournament (null = unknown) and its teams. */
    static final class Table {
        final Integer competition;
        final Set<Integer> teams = new HashSet<>();
        final Set<Integer> liveTeams = new HashSet<>();

        Table(Integer competition) {
            this.competition = competition;
        }

        Table row(int team, boolean live) {
            teams.add(team);
            if (live) liveTeams.add(team);
            return this;
        }
    }

    /** Status types with no running or final score: before kick-off, or the match is not played. */
    private static final String[] NOT_PLAYING = {SpoilerFree.NOT_STARTED, "postponed", "canceled"};

    /** Whether {@code status} may be a running match: any known type other than finished and {@link #NOT_PLAYING}. */
    static boolean maybeLive(String status) {
        if (status == null || SpoilerFree.FINISHED.equals(status)) return false;
        for (String type : NOT_PLAYING) {
            if (type.equals(status)) return false;
        }
        return true;
    }

    /** The status that still counts: a live status seen more than {@value #LIVE_OBSERVATION_HOURS} hours ago does not. */
    static String freshStatus(Observation seen, long nowMillis) {
        if (seen == null || seen.status == null) return null;
        if (maybeLive(seen.status) && nowMillis - seen.atMillis > LIVE_OBSERVATION_MILLIS) return null;
        return seen.status;
    }

    /**
     * The rule, pure (see the class comment). {@code matches}: the stored data of each marked match
     * that has it; {@code statuses}: the counting status of each ({@link #freshStatus}, absent =
     * unknown); {@code competitions}: the marked unique tournament ids.
     */
    static boolean hidesTable(Table table, Map<String, MatchInfo> matches, Map<String, String> statuses,
                              Set<String> competitions, boolean keepFinalHidden, long nowSeconds) {
        if (!competitions.isEmpty()) {
            boolean marked = table.competition == null || competitions.contains(Integer.toString(table.competition));
            if (marked && (keepFinalHidden || !table.liveTeams.isEmpty())) return true;
        }
        for (Map.Entry<String, MatchInfo> entry : matches.entrySet()) {
            MatchInfo match = entry.getValue();
            if (table.competition != null && match.competition > 0 && match.competition != table.competition) continue;
            boolean home = match.home > 0 && table.teams.contains(match.home);
            boolean away = match.away > 0 && table.teams.contains(match.away);
            if (!home && !away) continue;
            String status = statuses.get(entry.getKey());
            if (SpoilerFree.FINISHED.equals(status)) {
                if (keepFinalHidden) return true;
                continue;
            }
            if ((home && table.liveTeams.contains(match.home)) || (away && table.liveTeams.contains(match.away))) return true;
            if (maybeLive(status)) return true;
            boolean notStarted = match.start > 0 && nowSeconds < match.start;
            if (keepFinalHidden && !notStarted) return true;
        }
        return false;
    }

    /** {@code tables} without the ones {@code hides} drops: the same list when none goes, else a new ArrayList. Pure. */
    static List<?> filter(List<?> tables, TableCheck hides) {
        ArrayList<Object> kept = null;
        for (int i = 0; i < tables.size(); i++) {
            Object table = tables.get(i);
            boolean hidden = hides.hides(table);
            if (hidden && kept == null) {
                kept = new ArrayList<>(tables.size());
                for (int j = 0; j < i; j++) kept.add(tables.get(j));
            } else if (!hidden && kept != null) {
                kept.add(table);
            }
        }
        return kept == null ? tables : kept;
    }

    /** One table's decision. */
    interface TableCheck {
        boolean hides(Object table);
    }

    /** What the rule reads of Sofascore's StandingsTable (its tournament's unique tournament, each row's team and live column). */
    static Table tableOf(Object standingsTable) throws Exception {
        Object tournament = CountryFilter.call(standingsTable, "getTournament");
        Object competition = tournament == null ? null : CountryFilter.call(tournament, "getUniqueTournament");
        int competitionId = idOf(competition);
        Table table = new Table(competitionId > 0 ? competitionId : null);
        Object rows = CountryFilter.call(standingsTable, "getRows");
        if (rows instanceof List) {
            for (Object row : (List<?>) rows) {
                if (row == null) continue;
                int team = idOf(CountryFilter.call(row, "getTeam"));
                Object live = CountryFilter.call(row, "getLiveMatchWinnerCodeColumn");
                table.row(team, live instanceof String && !((String) live).isEmpty());
            }
        }
        return table;
    }

    /**
     * Patched before StandingsResponse.getStandings returns (every reader of the standings tables:
     * competition page, team page, match page standings, their share cards), with the response's
     * table list: the list without the tables {@link #hidesTable} drops, behind {@value #STANDINGS}
     * (read here). The stock list is never changed. Decided at every read, so the tables come back at
     * the first read after full time (or after un-marking).
     */
    public static List<?> standings(List<?> tables, Object response) {
        if (tables == null || tables.isEmpty()) return tables;
        final Map<String, MatchInfo> matches = new HashMap<>();
        final Map<String, String> statuses = new HashMap<>();
        final Set<String> competitions;
        final boolean keepFinal;
        final long now = System.currentTimeMillis();
        try {
            if (!HevalSettings.isEnabled(STANDINGS)) return tables;
            Set<String> marked = HevalSettings.getHidden(SpoilerFree.MATCHES);
            competitions = HevalSettings.getHidden(SpoilerFree.COMPETITIONS);
            if (marked.isEmpty() && competitions.isEmpty()) return tables;
            keepFinal = HevalSettings.isEnabled(SpoilerFree.KEEP_FINAL_HIDDEN);
            synchronized (LOCK) {
                Map<String, MatchInfo> stored = infosLocked();
                for (String eventId : marked) {
                    MatchInfo info = stored.get(eventId);
                    if (info == null) continue;
                    matches.put(eventId, info);
                    String status = freshStatus(observations.get(eventId), now);
                    if (status != null) statuses.put(eventId, status);
                }
            }
            if (matches.isEmpty() && competitions.isEmpty()) return tables;
        } catch (Throwable failure) {
            // The marks could not be read: stock.
            HevalSettings.reportFailure(STANDINGS, failure);
            return tables;
        }
        return filter(tables, new TableCheck() {
            @Override
            public boolean hides(Object table) {
                try {
                    return table != null && hidesTable(tableOf(table), matches, statuses, competitions, keepFinal, now / 1000);
                } catch (Throwable failure) {
                    // Something is marked and this table cannot be read: hide it (the safe side).
                    SpoilerFailures.report("standings.table", STANDINGS, failure);
                    return true;
                }
            }
        });
    }

    /** For tests: the counting status of each observed match right now. */
    static Map<String, String> statusesForTests(long nowMillis) {
        synchronized (LOCK) {
            Map<String, String> statuses = new HashMap<>();
            for (Map.Entry<String, Observation> entry : observations.entrySet()) {
                String status = freshStatus(entry.getValue(), nowMillis);
                if (status != null) statuses.put(entry.getKey(), status);
            }
            return Collections.unmodifiableMap(statuses);
        }
    }
}
