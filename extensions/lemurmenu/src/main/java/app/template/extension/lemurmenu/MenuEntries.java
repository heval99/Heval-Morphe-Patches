package app.template.extension.lemurmenu;

import java.util.ArrayList;
import java.util.List;

/** The entry names the patch hands over, and the order they ask for. No Android classes, so it is unit tested. */
final class MenuEntries {
    private MenuEntries() { }

    /** "a,b" as a list; blank parts are dropped. */
    static List<String> parse(String names) {
        List<String> entries = new ArrayList<>();
        for (String name : names.split(",")) {
            String entry = name.trim();
            if (!entry.isEmpty()) entries.add(entry);
        }
        return entries;
    }

    /** {@code rows} with the ones named in {@code top} first, in that order; the others keep theirs. */
    static List<String> order(List<String> rows, List<String> top) {
        List<String> ordered = new ArrayList<>();
        for (String entry : top) {
            if (rows.contains(entry) && !ordered.contains(entry)) ordered.add(entry);
        }
        // A row without a name is null and may be there more than once.
        for (String row : rows) {
            if (row == null || !ordered.contains(row)) ordered.add(row);
        }
        return ordered;
    }
}
