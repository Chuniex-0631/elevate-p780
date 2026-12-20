package com.p780.wirelessprobe;

import java.util.HashMap;
import java.util.Map;

public final class StudioPreferencesTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    public static void main(String[] args) {
        DisplayPreferences defaults = DisplayPreferences.defaults();
        check(defaults.textSp == 13 && defaults.followOutput);
        check(DisplayPreferences.read(null).values().equals(defaults.values()));
        Map<String, Object> input = new HashMap<>();
        input.put("theme", "DARK");
        input.put("textSp", 999);
        input.put("followOutput", false);
        input.put("extra", "SENSITIVE_TEST_MARKER");
        DisplayPreferences p = DisplayPreferences.read(input);
        check(p.theme == DisplayPreferences.Theme.DARK && p.textSp == 24 && !p.followOutput);
        check(p.values().size() == 4 && !p.values().containsKey("extra"));
        check(DisplayPreferences.read(p.values()).values().equals(p.values()));
        check(DiagnosticSummary.preview(11, 30, p).equals(
                "P780 Root Studio\n版本代码 11\nAndroid API 30\n主题 DARK\n显示字号 24 sp\n跟随输出 关"));
        input.put("textSp", -1);
        check(DisplayPreferences.read(input).textSp == 12);
        input.put("textSp", "SENSITIVE_TEST_MARKER");
        input.put("theme", "SENSITIVE_TEST_MARKER");
        input.put("followOutput", 7);
        check(DisplayPreferences.read(input).values().equals(defaults.values()));
        input.put("theme", "LIGHT");
        input.put("schema", 2);
        check(DisplayPreferences.read(input).values().equals(defaults.values()));
        check(!DiagnosticSummary.preview(-1, 200, defaults).contains("200"));
    }
}
