package com.p780.wirelessprobe;

public final class StudioPaletteTest {
    private static double channel(int rgb, int shift) {
        double fraction = ((rgb >>> shift) & 255) / 255.0;
        return fraction <= 0.04045 ? fraction / 12.92 : Math.pow((fraction + 0.055) / 1.055, 2.4);
    }

    private static double luminance(int color) {
        return .2126 * channel(color, 16) + .7152 * channel(color, 8) + .0722 * channel(color, 0);
    }

    private static void contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        double ratio = (Math.max(x,y) + .05) / (Math.min(x,y) + .05);
        if (ratio < 4.5) throw new AssertionError(Integer.toHexString(a) + " vs "
                + Integer.toHexString(b) + " contrast " + ratio);
    }

    public static void main(String[] args) {
        for (DisplayPreferences.Theme mode : DisplayPreferences.Theme.values()) {
            for (boolean night : new boolean[]{true,false}) {
                StudioPalette p = new StudioPalette(mode, night);
                boolean expected = mode == DisplayPreferences.Theme.SYSTEM ? !night
                        : mode == DisplayPreferences.Theme.LIGHT;
                if (p.light != expected) throw new AssertionError(mode);
                for (int bg : new int[]{p.surface, p.background, p.inset, p.button}) {
                    for (int fg : new int[]{p.text,p.muted,p.accent,p.error,p.warning,p.success}) {
                        contrast(fg, bg);
                    }
                }
                for (int bg : new int[]{p.accent,p.success,p.warning,p.error}) contrast(p.onAccent,bg);
            }
        }
    }
}
