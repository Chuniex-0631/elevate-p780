package com.p780.wirelessprobe;

public final class SettingsLayoutTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Unexpected settings layout or change state");
    }

    public static void main(String[] args) {
        for (int width : new int[]{320,360,411}) {
            for (float scale : new float[]{1f,1.3f,1.5f}) {
                boolean row = SettingsLayout.horizontalThemes(width,scale);
                if (row) check((width-72)/3f >= 56*scale+18);
                else check(width-64 >= 56*scale+18);
            }
        }
        check(SettingsLayout.horizontalThemes(320,1f));
        check(!SettingsLayout.horizontalThemes(320,1.3f));
        check(!SettingsLayout.horizontalThemes(360,1.5f));
        check(SettingsLayout.horizontalThemes(411,1.5f));
        DisplayPreferences initial = DisplayPreferences.defaults();
        check(!SettingsLayout.modified(initial, DisplayPreferences.read(initial.values())));
        for (DisplayPreferences.Theme mode : DisplayPreferences.Theme.values()) {
            for (int size=12; size<=24; size++) {
                for (boolean follow : new boolean[]{true,false}) {
                    DisplayPreferences draft = DisplayPreferences.of(mode, size, follow);
                    check(SettingsLayout.modified(initial, draft) == !initial.values().equals(draft.values()));
                    check(!SettingsLayout.modified(draft, DisplayPreferences.read(draft.values())));
                }
            }
        }
    }
}
