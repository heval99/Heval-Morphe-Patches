/*
 * Copyright (C) 2026 hxreborn
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * Additional term under GPLv3 Section 7(b): When conveying this material
 * or modified versions, preserve this notice and credit hxreborn for this
 * material in any Appropriate Legal Notices displayed by works containing it.
 */
/*
 * Modified for Heval's Morphe Patches on 2026-12-17 from hxreborn/morphe-patches (commit 51cd782),
 * extensions/shared/src/main/java/app/hxreborn/extension/shared/glass/LabelsSetting.java:
 * package renamed, saved in the Navigation bar page's preferences file, default from
 * GlassConfig.SHOW_LABELS, icons removed.
 */
package app.template.extension.truecaller.glass;

import android.content.Context;
import android.content.SharedPreferences;

/** The Show labels switch of the Navigation bar page (labels under the icons, or icons only). */
final class LabelsSetting {

    private static final String KEY_SUFFIX = "labels_mode";

    static final String ALWAYS = "always";

    static final String NONE = "none";

    private LabelsSetting() {
    }

    static String key() {
        return FloatingBarSetting.KEY_PREFIX + KEY_SUFFIX;
    }

    static boolean isShown(Context context) {
        final SharedPreferences preferences = FloatingBarSetting.preferences(context);
        if (preferences == null) {
            return GlassConfig.SHOW_LABELS;
        }
        try {
            final String mode = preferences.getString(key(), null);
            if (NONE.equals(mode)) {
                return false;
            }
            if (mode == null && hidLabelsBefore(context)) {
                return false;
            }
            return ALWAYS.equals(mode) || GlassConfig.SHOW_LABELS;
        } catch (ClassCastException wrongType) {
            return GlassConfig.SHOW_LABELS;
        }
    }

    // The "Hide floating bar labels" switch of v3.5.0-dev.5/6, read until this page saves a choice.
    private static final String OLD_HIDE_LABELS = "f.truecaller.floating_navigation_bar_hide_labels";

    private static boolean hidLabelsBefore(Context context) {
        try {
            return context.getSharedPreferences("heval_controls", Context.MODE_PRIVATE)
                    .getBoolean(OLD_HIDE_LABELS, false);
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    static void setShown(Context context, boolean shown) {
        final SharedPreferences preferences = FloatingBarSetting.preferences(context);
        if (preferences != null) {
            preferences.edit().putString(key(), shown ? ALWAYS : NONE).commit(); // committed: "Restart now" exits the process right away
        }
    }

    static void reset(Context context) {
        setShown(context, GlassConfig.SHOW_LABELS);
    }

}
