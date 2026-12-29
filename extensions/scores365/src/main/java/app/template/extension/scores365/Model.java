package app.template.extension.scores365;

import android.view.View;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The names of the app's model getters in this version. R8 renames them since 15.0.5, so the patches find each one by
 * the field it returns or by what it does and write its name into {@link #load}. The keys are the names up to 15.0.4.
 * The ids of the views the extension changes are in here too ("id/tv_game_end=2131366662").
 */
final class Model {
    private static final Map<String, String> NAMES = new ConcurrentHashMap<>();

    static {
        load();
    }

    private Model() {
    }

    /** Every patch that needs getters puts a call of {@link #add} with their names in front. */
    private static void load() {
        add("");
    }

    /** {@code names}: "GameObj.getID=X;GameObj.getSTime=P0". */
    static void add(String names) {
        for (String pair : names.split(";")) {
            int end = pair.indexOf('=');
            if (end > 0) NAMES.put(pair.substring(0, end), pair.substring(end + 1));
        }
    }

    /**
     * The public getter {@code member} ("GameObj.getID") on {@code type}. One no patch has named keeps its old name,
     * which the classes of the tests have; in the app that is a NoSuchMethodException for the caller to report.
     */
    static Method getter(Class<?> type, String member) throws NoSuchMethodException {
        String name = NAMES.get(member);
        return type.getMethod(name == null ? member.substring(member.indexOf('.') + 1) : name);
    }

    /** What {@code member} answers for {@code owner}. */
    static Object get(Object owner, String member) throws Exception {
        return getter(owner.getClass(), member).invoke(owner);
    }

    /** The view with the app's id {@code name} in {@code root}. */
    static View view(View root, String name) {
        String id = NAMES.get("id/" + name);
        View view = id == null ? null : root.findViewById(Integer.parseInt(id));
        if (view == null) throw new IllegalStateException("no view " + name);
        return view;
    }
}
