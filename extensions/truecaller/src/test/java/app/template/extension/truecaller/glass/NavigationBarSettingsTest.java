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
 * extensions/shared/src/test/java/app/hxreborn/extension/shared/glass/SelectionSettingTest.java and
 * NavigationBarPageTest.java: the cases that do not need Robolectric (defaults, the Switch tabs
 * while dragging requirement, distinct keys, reset keeps other values), as plain JUnit with an
 * in-memory SharedPreferences; plus checks that the defaults are the GlassConfig constants.
 */
package app.template.extension.truecaller.glass;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import android.content.SharedPreferences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class NavigationBarSettingsTest {

    private MemoryPreferences preferences;

    @Before
    public void usePreferences() {
        this.preferences = new MemoryPreferences();
        FloatingBarSetting.testPreferences = this.preferences;
    }

    @After
    public void clearPreferences() {
        FloatingBarSetting.testPreferences = null;
    }

    @Test
    public void unsavedValuesAreTheShippedLook() {
        assertEquals(GlassConfig.HEIGHT_PERCENT, FloatingBarSetting.HEIGHT.value(null));
        assertEquals(GlassConfig.WIDTH_STEP, FloatingBarSetting.WIDTH.value(null));
        assertEquals(GlassConfig.BUTTON_SPACING_DP, FloatingBarSetting.BUTTON_SPACING.value(null));
        assertEquals(GlassConfig.BOTTOM_MARGIN_DP, FloatingBarSetting.BOTTOM_MARGIN.value(null));
        assertEquals(GlassConfig.EDGE_PERCENT, FloatingBarSetting.EDGE.value(null));
        assertEquals(GlassConfig.BLUR_STRENGTH_DP, GlassSetting.blurStrengthDp(null));
        assertEquals(GlassConfig.TINT_ALPHA, GlassSetting.tintAlpha(null));
        assertEquals(GlassConfig.SHOW_LABELS, LabelsSetting.isShown(null));
        assertEquals(GlassConfig.SWIPE_BETWEEN_TABS, SelectionSetting.SWIPE.isEnabled(null));
        assertEquals(GlassConfig.HAPTIC_FEEDBACK, SelectionSetting.HAPTICS.isEnabled(null));
        assertEquals(GlassConfig.SWITCH_WHILE_DRAGGING, SelectionSetting.SWITCH_WHILE_DRAGGING.isEnabled(null));
        assertEquals(GlassConfig.GLASS_LENS, SelectionSetting.LENS.isEnabled(null));
        assertTrue(this.preferences.values.isEmpty());
    }

    @Test
    public void unavailablePreferencesReadAsTheirDefaults() {
        FloatingBarSetting.testPreferences = null;
        // No context: the preferences cannot be opened, so every value is the default.
        assertEquals(GlassConfig.HEIGHT_PERCENT, FloatingBarSetting.HEIGHT.value(null));
        assertEquals(GlassConfig.TINT_ALPHA, GlassSetting.tintAlpha(null));
        assertTrue(LabelsSetting.isShown(null));
        assertTrue(SelectionSetting.SWIPE.isEnabled(null));
    }

    @Test
    public void heightIsSavedAsUpstreamAndShownAsPercent() {
        FloatingBarSetting.HEIGHT.write(null, FloatingBarSetting.HEIGHT.max());
        assertEquals(100, this.preferences.getInt(FloatingBarSetting.HEIGHT.key(), 0));
        assertEquals(160, FloatingBarSetting.HEIGHT.value(null));
        assertEquals("160%", FloatingBarSetting.HEIGHT.label(FloatingBarSetting.HEIGHT.max()));
    }

    @Test
    public void heightGoesDownToSixtyPercentAndKeepsTheDefault() {
        assertEquals(GlassConfig.HEIGHT_PERCENT,
                FloatingBarSetting.HEIGHT.defaultValue() + 60);
        assertEquals("100%", FloatingBarSetting.HEIGHT.label(FloatingBarSetting.HEIGHT.defaultValue()));
        FloatingBarSetting.HEIGHT.write(null, 0);
        assertEquals(0, this.preferences.getInt(FloatingBarSetting.HEIGHT.key(), -1));
        assertEquals(60, FloatingBarSetting.HEIGHT.value(null));
        assertEquals("60%", FloatingBarSetting.HEIGHT.label(0));
        // A value saved by the 100..160% slider still reads the same.
        this.preferences.edit().putInt(FloatingBarSetting.HEIGHT.key(), 40).apply();
        assertEquals(100, FloatingBarSetting.HEIGHT.value(null));
    }

    @Test
    public void savedValuesAreClampedToTheSliderRange() {
        this.preferences.edit().putInt(FloatingBarSetting.BOTTOM_MARGIN.key(), 500).apply();
        this.preferences.edit().putInt(GlassSetting.BLUR_RADIUS.key(), -3).apply();
        assertEquals(48, FloatingBarSetting.BOTTOM_MARGIN.value(null));
        assertEquals(0, GlassSetting.blurStrengthDp(null));
    }

    @Test
    public void autoSpacingAndBlurOffHaveTheirLabels() {
        assertEquals("Auto", FloatingBarSetting.BUTTON_SPACING.label(0));
        assertEquals("12 dp", FloatingBarSetting.BUTTON_SPACING.label(12));
        assertEquals("Off", GlassSetting.BLUR_RADIUS.label(0));
        assertEquals("50%", FloatingBarSetting.WIDTH.label(25));
    }

    @Test
    public void opacityMapsToTintAlpha() {
        assertEquals(0, GlassSetting.tintAlpha(0));
        assertEquals(255, GlassSetting.tintAlpha(100));
        assertEquals(GlassConfig.TINT_ALPHA, GlassSetting.tintAlpha(GlassConfig.TINT_OPACITY_PERCENT));
    }

    @Test
    public void labelsSwitchSavesUpstreamModes() {
        LabelsSetting.setShown(null, false);
        assertEquals(LabelsSetting.NONE, this.preferences.getString(LabelsSetting.key(), null));
        assertFalse(LabelsSetting.isShown(null));
        LabelsSetting.reset(null);
        assertTrue(LabelsSetting.isShown(null));
    }

    @Test
    public void switchingWhileDraggingIsOffByDefaultAndRequiresSwipe() {
        assertFalse(SelectionSetting.SWITCH_WHILE_DRAGGING.isEnabledByDefault());
        assertEquals(SelectionSetting.SWIPE, SelectionSetting.SWITCH_WHILE_DRAGGING.requiredSetting());
        assertEquals("Requires Swipe between tabs", SelectionSetting.SWITCH_WHILE_DRAGGING.requirement());
        SelectionSetting.SWITCH_WHILE_DRAGGING.setEnabled(null, true);
        assertTrue(SelectionSetting.SWITCH_WHILE_DRAGGING.isActive(null));
        SelectionSetting.SWIPE.setEnabled(null, false);
        assertFalse(SelectionSetting.SWITCH_WHILE_DRAGGING.isActive(null));
    }

    @Test
    public void onlySwitchingWhileDraggingHasARequiredSetting() {
        for (SelectionSetting setting : SelectionSetting.values()) {
            if (setting != SelectionSetting.SWITCH_WHILE_DRAGGING) {
                assertNull(setting.requiredSetting());
                assertNull(setting.requirement());
            }
        }
    }

    @Test
    public void lensIsUnsupportedWithoutShaders() {
        // The JVM reports API 0, below Android 13.
        assertFalse(SelectionSetting.LENS.isSupported());
        assertFalse(SelectionSetting.LENS.isActive(null));
        assertEquals("Requires Android 13 or later", SelectionSetting.LENS.description());
    }

    @Test
    public void keysAreDistinct() {
        Set<String> keys = new HashSet<>();
        for (FloatingBarSetting setting : FloatingBarSetting.values()) {
            assertTrue(keys.add(setting.key()));
        }
        for (GlassSetting setting : GlassSetting.values()) {
            assertTrue(keys.add(setting.key()));
        }
        for (SelectionSetting setting : SelectionSetting.values()) {
            assertTrue(keys.add(setting.key()));
        }
        assertTrue(keys.add(LabelsSetting.key()));
    }

    @Test
    public void resetRestoresBarValuesAndKeepsOtherSettings() {
        this.preferences.edit().putInt(GlassSetting.BLUR_RADIUS.key(), 20).putBoolean("unrelated", true).apply();
        FloatingBarSetting.WIDTH.write(null, 30);
        LabelsSetting.setShown(null, false);
        SelectionSetting.HAPTICS.setEnabled(null, false);

        NavigationBarPage.resetAll(null);

        assertEquals(GlassConfig.BLUR_STRENGTH_DP, GlassSetting.blurStrengthDp(null));
        assertEquals(GlassConfig.WIDTH_STEP, FloatingBarSetting.WIDTH.value(null));
        assertTrue(LabelsSetting.isShown(null));
        assertTrue(SelectionSetting.HAPTICS.isEnabled(null));
        assertTrue(this.preferences.getBoolean("unrelated", false));
    }

    /** A synchronous in-memory SharedPreferences. */
    private static final class MemoryPreferences implements SharedPreferences {
        final Map<String, Object> values = new HashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(this.values);
        }

        @Override
        public String getString(String key, String defValue) {
            Object value = this.values.get(key);
            return value != null ? (String) value : defValue;
        }

        @Override
        public Set<String> getStringSet(String key, Set<String> defValues) {
            return defValues;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object value = this.values.get(key);
            return value != null ? (Integer) value : defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            return defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            return defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object value = this.values.get(key);
            return value != null ? (Boolean) value : defValue;
        }

        @Override
        public boolean contains(String key) {
            return this.values.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new Editor() {
                @Override
                public Editor putString(String key, String value) {
                    MemoryPreferences.this.values.put(key, value);
                    return this;
                }

                @Override
                public Editor putStringSet(String key, Set<String> values) {
                    return this;
                }

                @Override
                public Editor putInt(String key, int value) {
                    MemoryPreferences.this.values.put(key, value);
                    return this;
                }

                @Override
                public Editor putLong(String key, long value) {
                    return this;
                }

                @Override
                public Editor putFloat(String key, float value) {
                    return this;
                }

                @Override
                public Editor putBoolean(String key, boolean value) {
                    MemoryPreferences.this.values.put(key, value);
                    return this;
                }

                @Override
                public Editor remove(String key) {
                    MemoryPreferences.this.values.remove(key);
                    return this;
                }

                @Override
                public Editor clear() {
                    MemoryPreferences.this.values.clear();
                    return this;
                }

                @Override
                public boolean commit() {
                    return true;
                }

                @Override
                public void apply() {
                }
            };
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }
    }
}
