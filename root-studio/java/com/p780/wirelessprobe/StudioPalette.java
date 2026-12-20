package com.p780.wirelessprobe;

/** Opaque sRGB colors shared by the preview and product screens. */
final class StudioPalette {
    final boolean light;
    final int background, surface, inset, button, text, muted, accent, success,
            warning, error, onAccent;

    StudioPalette(DisplayPreferences.Theme theme, boolean systemDark) {
        light = theme == DisplayPreferences.Theme.LIGHT
                || (theme == DisplayPreferences.Theme.SYSTEM && !systemDark);
        background = light ? 0xffeff4f7 : 0xff090e14;
        surface    = light ? 0xffffffff : 0xff141d27;
        inset      = light ? 0xfff3f7fa : 0xff0e161f;
        button     = light ? 0xffdce9ef : 0xff203040;
        text       = light ? 0xff142638 : 0xffeaf1f7;
        muted      = light ? 0xff45596c : 0xffa4b8cb;
        accent     = light ? 0xff005c79 : 0xff60d2ff;
        success    = light ? 0xff00633f : 0xff53e39a;
        warning    = light ? 0xff804800 : 0xffffce66;
        error      = light ? 0xff9b2036 : 0xffff9aab;
        onAccent   = light ? 0xffffffff : 0xff081623;
    }
}
