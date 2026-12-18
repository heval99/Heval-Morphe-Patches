package app.template.extension.truecaller.glass;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The Behaviour switches of the Navigation bar page, saved with the page's other values. Presets
 * do not set them (GlassPreset only lists look values); Reset navigation bar puts them back.
 */
enum BehaviourSetting {

    HIDE_ON_SCROLL("hide_on_scroll", "Hide on scroll", "Slides the bar away while you scroll down", false);

    private final String keySuffix;

    private final String title;

    private final String description;

    private final boolean defaultEnabled;

    BehaviourSetting(String keySuffix, String title, String description, boolean defaultEnabled) {
        this.keySuffix = keySuffix;
        this.title = title;
        this.description = description;
        this.defaultEnabled = defaultEnabled;
    }

    String key() {
        return FloatingBarSetting.KEY_PREFIX + this.keySuffix;
    }

    String title() {
        return this.title;
    }

    String description() {
        return this.description;
    }

    boolean isEnabledByDefault() {
        return this.defaultEnabled;
    }

    boolean isEnabled(Context context) {
        final SharedPreferences preferences = FloatingBarSetting.preferences(context);
        if (preferences == null) {
            return this.defaultEnabled;
        }
        try {
            return preferences.getBoolean(key(), this.defaultEnabled);
        } catch (ClassCastException wrongType) {
            return this.defaultEnabled;
        }
    }

    void setEnabled(Context context, boolean enabled) {
        final SharedPreferences preferences = FloatingBarSetting.preferences(context);
        if (preferences != null) {
            preferences.edit().putBoolean(key(), enabled).commit(); // committed: "Restart now" exits the process right away
        }
    }

}
