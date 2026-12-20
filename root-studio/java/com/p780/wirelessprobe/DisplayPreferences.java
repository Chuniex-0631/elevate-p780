package com.p780.wirelessprobe;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** UI-only settings. Never copy unknown keys into storage or a diagnostic. */
final class DisplayPreferences {
    enum Theme { SYSTEM, LIGHT, DARK }
    final Theme theme;
    final int textSp;
    final boolean followOutput;

    private DisplayPreferences(Theme theme, int textSp, boolean followOutput) {
        this.theme = theme;
        this.textSp = textSp;
        this.followOutput = followOutput;
    }

    static DisplayPreferences defaults() {
        return new DisplayPreferences(Theme.SYSTEM, 13, true);
    }

    static DisplayPreferences read(Map<String, ?> values) {
        DisplayPreferences fallback = defaults();
        if (values == null) return fallback;
        Object schema = values.get("schema");
        if (schema != null && !Integer.valueOf(1).equals(schema)) return fallback;
        Theme theme = fallback.theme;
        for (Theme option : Theme.values()) {
            if (option.name().equals(values.get("theme"))) theme = option;
        }
        Object size = values.get("textSp");
        int sp = size instanceof Integer ? (Integer) size : fallback.textSp;
        Object follow = values.get("followOutput");
        return new DisplayPreferences(theme, Math.max(12, Math.min(24, sp)),
                follow instanceof Boolean ? (Boolean) follow : fallback.followOutput);
    }

    Map<String, Object> values() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("schema", 1);
        data.put("theme", theme.name());
        data.put("textSp", textSp);
        data.put("followOutput", followOutput);
        return Collections.unmodifiableMap(data);
    }
}
