package app.template.extension.truecaller;

import app.template.extension.hevalcontrols.HevalSettings;

/**
 * "Show Truecaller name for saved contacts" (issue #208): the call UI's caller-info model keeps the
 * Truecaller profile name as its altName, but the phonebook-contact model is built with a null
 * altName, so the call screen shows only the saved contact name. The patch calls
 * {@link #altName(String, String)} before that model is built; while the feature is off, or when
 * the Truecaller name is blank or the same as the saved name, it answers null and the call screen
 * stays stock. The caller-info block shows the number, then the altName, then the name. The name is
 * never fetched here; it is the one the caller info already carries.
 */
@SuppressWarnings("unused")
public final class ShowAltName {
    static final String FEATURE = "truecaller.show_alt_name_saved_contacts";

    private ShowAltName() {
    }

    /** Called by the patch with the caller info's altName and the saved contact name (both may be null). */
    public static String altName(String altName, String savedName) {
        try {
            if (!HevalSettings.isEnabled(FEATURE)) return null;
            return altName(true, altName, savedName);
        } catch (Throwable failure) {
            return null;
        }
    }

    static String altName(boolean featureOn, String altName, String savedName) {
        if (!featureOn || altName == null) return null;
        String trimmed = altName.trim();
        if (trimmed.isEmpty()) return null;
        if (savedName != null && trimmed.equalsIgnoreCase(savedName.trim())) return null;
        return trimmed;
    }
}
