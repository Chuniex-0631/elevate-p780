package com.p780.wirelessprobe;

/** Decisions independent of the Android view lifecycle. */
final class SettingsLayout {
    private SettingsLayout() {}

    static boolean horizontalThemes(int widthDp, float fontScale) {
        // Outer gutters 32 dp, panel padding 32 dp, two 4 dp gaps.
        // Leave each option at least four scaled 14 sp characters plus padding.
        return widthDp - 72 >= 3 * (56 * Math.max(1f, fontScale) + 18);
    }

    static boolean modified(DisplayPreferences baseline, DisplayPreferences current) {
        return baseline.theme != current.theme || baseline.textSp != current.textSp
                || baseline.followOutput != current.followOutput;
    }
}
