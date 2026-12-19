package app.template.extension.hevalcontrols;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The home-screen categories of Patch settings (2026-12-19). A feature names its group
 * ({@link Feature#group}); without one the group is inferred from its category and name. The
 * feature's category is the section inside the group's page. Plain Java, so it runs in JVM tests.
 */
public final class Groups {
    /** One home-screen category. */
    public static final class Group {
        public final String key;
        public final String title;
        /** Icon key for {@code ui.Icons}. */
        public final String icon;

        Group(String key, String title, String icon) {
            this.key = key;
            this.title = title;
            this.icon = icon;
        }
    }

    public static final String SPOILERS = "spoilers", CONTENT = "content", CALLS = "calls", MESSAGES = "messages",
            TYPING = "typing", NAVIGATION = "navigation", APPEARANCE = "appearance",
            NOTIFICATIONS = "notifications", PROMOTIONS = "promotions", PRIVACY = "privacy",
            PERFORMANCE = "performance", GENERAL = "general";

    /** Home order: what users open the screen for first, then look and behaviour, then the rest. */
    public static final List<Group> ALL = Collections.unmodifiableList(Arrays.asList(
            new Group(SPOILERS, "Scores and spoilers", "eye_off"),
            new Group(CONTENT, "Screens and content", "list"),
            new Group(CALLS, "Calls and contacts", "phone"),
            new Group(MESSAGES, "Messages", "chat"),
            new Group(TYPING, "Typing", "keyboard"),
            new Group(NAVIGATION, "Navigation and behaviour", "compass"),
            new Group(APPEARANCE, "Appearance", "palette"),
            new Group(NOTIFICATIONS, "Notifications", "bell"),
            new Group(PROMOTIONS, "Pop-ups and promotions", "tag"),
            new Group(PRIVACY, "Privacy", "shield"),
            new Group(PERFORMANCE, "Performance", "gauge"),
            new Group(GENERAL, "Other", "sliders")));

    private Groups() { }

    /** Whether {@code key} names a group of {@link #ALL}. */
    public static boolean isValidKey(String key) {
        return byKey(key) != null;
    }

    /** The group with {@code key}, or null. */
    public static Group byKey(String key) {
        if (key == null || key.isEmpty()) return null;
        for (Group group : ALL) if (group.key.equals(key)) return group;
        return null;
    }

    /** Position in {@link #ALL}; unknown keys sort last. */
    public static int order(String key) {
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).key.equals(key)) return i;
        return ALL.size();
    }

    /** The feature's group: its own when it names a known one, else inferred from its category and name. */
    public static Group of(Feature feature) {
        Group own = byKey(feature.group);
        return own != null ? own : byKey(infer(feature.category, feature.name));
    }

    /**
     * Group key for a feature that names none (bundles from before 2026-12-19, or a patch that relies
     * on its category). The category decides when it says something; the name only breaks ties.
     */
    public static String infer(String category, String name) {
        String key = inferFrom(category);
        if (key.equals(GENERAL)) key = inferFrom(name);
        return key;
    }

    private static String inferFrom(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (t.contains("spoiler")) return SPOILERS;
        if (t.contains("notif") || t.contains("alert")) return NOTIFICATIONS;
        if (t.contains("privacy") || t.contains("track") || t.contains("telemetry") || t.contains("analytics")) return PRIVACY;
        if (t.contains("promo") || t.contains("pop-up") || t.contains("popup") || t.contains("banner") || t.contains("nag")
                || t.contains("rating") || t.contains("bett") || t.contains("gambl") || t.contains("odds")
                || t.contains("offer") || t.contains("marketing")) return PROMOTIONS;
        if (t.contains("perform") || t.contains("animation") || t.contains("battery") || t.contains("refresh")) return PERFORMANCE;
        if (t.contains("theme") || t.contains("look") || t.contains("display") || t.contains("appearance") || t.contains("font")
                || t.contains("colour") || t.contains("color") || t.contains("glass") || t.contains("amoled")) return APPEARANCE;
        if (t.contains("typing") || t.contains("keyboard") || t.contains("clipboard") || t.contains("toolbar")
                || t.contains("gesture")) return TYPING;
        if (t.contains("call") || t.contains("contact")) return CALLS;
        if (t.contains("message") || t.contains("inbox") || t.contains("sms")) return MESSAGES;
        if (t.contains("tab") || t.contains("bar") || t.contains("navigation") || t.contains("menu") || t.contains("start")
                || t.contains("behaviour") || t.contains("browser") || t.contains("link")) return NAVIGATION;
        if (t.contains("match") || t.contains("league") || t.contains("competit") || t.contains("countr") || t.contains("sport")
                || t.contains("news") || t.contains("page") || t.contains("list") || t.contains("content")) return CONTENT;
        return GENERAL;
    }
}
