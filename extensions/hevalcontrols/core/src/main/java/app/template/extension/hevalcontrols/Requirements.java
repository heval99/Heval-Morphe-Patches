package app.template.extension.hevalcontrols;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a setting needs before it does anything ({@link Feature#dependencies}, followed all the way), read
 * from the saved choices. The pause and safe mode do not count: they stop every setting alike.
 */
public final class Requirements {
    private Requirements() { }

    /** Whether everything {@code feature} needs is in this app and on. */
    public static boolean met(Feature feature) {
        Map<String, Boolean> plan = toTurnOn(feature);
        if (plan == null) return false;
        plan.remove(feature.id);
        return plan.isEmpty();
    }

    /**
     * The switches to turn on so that the switch {@code feature} works: the ones it needs that are off, then
     * itself. Null when that takes more than switches: something it needs is not in this app, was fixed off
     * when the app was patched, or is a list without picks.
     */
    public static Map<String, Boolean> toTurnOn(Feature feature) {
        Map<String, Boolean> plan = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        seen.add(feature.id);
        for (String id : feature.dependencies) if (!add(id, plan, seen)) return null;
        plan.put(feature.id, Boolean.TRUE);
        return plan;
    }

    private static boolean add(String id, Map<String, Boolean> plan, Set<String> seen) {
        // A cycle (bad data) stops here; the engine keeps such a setting off anyway.
        if (!seen.add(id)) return true;
        Feature needed = Registry.get().feature(id);
        if (needed == null) return false;
        for (String next : needed.dependencies) if (!add(next, plan, seen)) return false;
        if (HevalSettings.isChosen(id)) return true;
        if (!needed.isSwitch() || needed.buildTimeOnly) return false;
        plan.put(id, Boolean.TRUE);
        return true;
    }

    /** Names of what {@code plan} turns on besides {@code feature}, in order; empty when nothing else. */
    public static List<String> others(Map<String, Boolean> plan, Feature feature) {
        List<String> names = new ArrayList<>();
        for (String id : plan.keySet()) if (!id.equals(feature.id)) names.add(Registry.get().feature(id).name);
        return names;
    }
}
