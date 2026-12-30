package app.template.extension.truecaller.theme;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.content.res.loader.ResourcesLoader;
import android.content.res.loader.ResourcesProvider;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.util.TypedValue;

import java.io.File;
import java.io.FileOutputStream;
import java.util.TreeMap;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Theme colour": Truecaller's brand blue in a colour the user picks on {@link ThemeColourPage}.
 * Compose colours pass {@link #map(int)} and {@link #map(long)} (hooked into the app's two colour
 * factories); colour resources get new values from a ResourcesLoader (Android 11+). Read once per
 * process, so a change applies after a restart. With nothing picked every colour is stock.
 */
@SuppressWarnings("unused")
public final class ThemeColour {

    static final String PREFERENCES = "heval_theme_colour";

    static final String KEY = "colour";

    private static final String TAG = "Morphe-Truecaller";

    /** Consecutive missing ids after which the colour type has ended; resource shrinking leaves gaps of 65. */
    private static final int MAX_GAP = 1024;

    /** Other companies' colours, which are not Truecaller's blue. */
    private static final String[] FOREIGN = { "com_facebook", "freshchat", "design_", "m3_", "mtrl_", "material_",
            "social_", "common_google" };

    private static volatile boolean active;

    private static volatile int accent;

    private ThemeColour() {
    }

    /** The picked colour, or null for Truecaller's own. */
    static Integer picked(Context context) {
        final SharedPreferences preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        return preferences.contains(KEY) ? (Integer) (preferences.getInt(KEY, 0) | 0xFF000000) : null;
    }

    /** Saves the colour (null puts Truecaller's back); committed, since a restart follows. */
    static void pick(Context context, Integer colour) {
        final SharedPreferences.Editor editor = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit();
        (colour == null ? editor.remove(KEY) : editor.putInt(KEY, colour)).commit();
    }

    /** Patched in at the start of TruecallerApp.onCreate. */
    public static void install(Application application) {
        try {
            if (HevalSettings.isPaused() || HevalSettings.isSafeMode()) return;
            final Integer colour = picked(application);
            if (colour == null) return;
            accent = colour;
            active = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                recolourResources(application);
            }
        } catch (Throwable failure) {
            // Stock colours are always a safe fallback.
            Log.e(TAG, "Theme colour not applied", failure);
        }
    }

    /** Patched into the Compose colour factory that takes an ARGB int. */
    public static int map(int argb) {
        return active ? AccentMath.map(argb, accent) : argb;
    }

    /** Patched into the Compose colour factory that takes 0xAARRGGBB as a long. */
    public static long map(long argb) {
        return active ? AccentMath.map((int) argb, accent) & 0xFFFFFFFFL : argb;
    }

    private static void recolourResources(Application application) throws Exception {
        final Resources resources = application.getResources();
        final TreeMap<Integer, ColourTable.Entry> colours = blues(resources, application.getPackageName());
        if (colours.isEmpty()) {
            Log.w(TAG, "Theme colour: no colour resources found");
            return;
        }
        final File file = new File(application.getCacheDir(), "heval_theme_colour.arsc");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(ColourTable.write(application.getPackageName(), colours));
        }
        final ResourcesLoader loader = new ResourcesLoader();
        try (ParcelFileDescriptor table = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            loader.addProvider(ResourcesProvider.loadFromTable(table, null));
        }
        resources.addLoaders(loader);
        // Each activity has its own Resources; contexts derived from one inherit its loaders.
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityPreCreated(Activity activity, Bundle state) {
                try {
                    activity.getResources().addLoaders(loader);
                } catch (Throwable failure) {
                    Log.w(TAG, "Theme colour not applied to " + activity.getClass().getName(), failure);
                }
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle state) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityResumed(Activity activity) {
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle state) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
        Log.i(TAG, "Theme colour: " + colours.size() + " colour resources");
    }

    /** The app's literal blue colour resources with their new values; references follow by themselves. */
    private static TreeMap<Integer, ColourTable.Entry> blues(Resources resources, String packageName) {
        final TreeMap<Integer, ColourTable.Entry> found = new TreeMap<>();
        final int known = resources.getIdentifier("tcx_brandBackgroundBlue_light", "color", packageName);
        if (known == 0) return found;
        final TypedValue value = new TypedValue();
        int missing = 0;
        for (int id = known & 0xFFFF0000; missing < MAX_GAP && (id & 0xFFFF) < 0xFFFF; id++) {
            try {
                resources.getValue(id, value, false);
                missing = 0;
            } catch (Resources.NotFoundException gap) {
                missing++;
                continue;
            }
            if (value.type < TypedValue.TYPE_FIRST_COLOR_INT || value.type > TypedValue.TYPE_LAST_COLOR_INT
                    || !AccentMath.isBrandBlue(value.data)) {
                continue;
            }
            final String name = resources.getResourceEntryName(id);
            if (!isForeign(name)) {
                found.put(id, new ColourTable.Entry(name, AccentMath.map(value.data, accent)));
            }
        }
        return found;
    }

    private static boolean isForeign(String name) {
        for (String prefix : FOREIGN) {
            if (name.startsWith(prefix)) return true;
        }
        return false;
    }
}
