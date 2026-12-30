package app.template.extension.truecaller;

import android.content.Context;
import android.content.SharedPreferences;

/** The sliders of the Glass panels page, for the glass dial pad and the glass search bar. */
public enum GlassPanelSetting {

    OPACITY("opacity", "Opacity", "How solid the panels are. Lower values show more of the page", 50, 100, "%"),

    BLUR("blur", "Blur", "How strongly the page behind the dial pad blurs", 12, 25, "");

    private static final String PREFERENCES = "heval_glass_panels";

    private final String key;

    final String title;

    final String description;

    final int defaultValue;

    final int max;

    private final String unit;

    GlassPanelSetting(String key, String title, String description, int defaultValue, int max, String unit) {
        this.key = key;
        this.title = title;
        this.description = description;
        this.defaultValue = defaultValue;
        this.max = max;
        this.unit = unit;
    }

    public int read(Context context) {
        return clamp(preferences(context).getInt(this.key, this.defaultValue));
    }

    /** Committed, since a restart may follow at once. */
    void write(Context context, int value) {
        preferences(context).edit().putInt(this.key, clamp(value)).commit();
    }

    String label(int value) {
        return value == 0 && this == BLUR ? "Off" : value + this.unit;
    }

    int clamp(int value) {
        return Math.max(0, Math.min(this.max, value));
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
