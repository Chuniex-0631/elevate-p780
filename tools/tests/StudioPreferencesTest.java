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
        check(DisplayPreferences.supported(input));
        input.put("schema", 2);
        check(!DisplayPreferences.supported(input));
        check(DisplayPreferences.read(input).values().equals(defaults.values()));
        for (String bad : new String[]{"2","1","",null}) {
            input.put("schema", bad);
            check(!DisplayPreferences.supported(input));
            check(DisplayPreferences.read(input).values().equals(defaults.values()));
        }
        for (DisplayPreferences.Theme mode : DisplayPreferences.Theme.values()) {
            for (int size = 12; size <= 24; size++) {
                for (boolean follow : new boolean[]{true,false}) {
                    DisplayPreferences draft = DisplayPreferences.of(mode, size, follow);
                    DisplayPreferences reloaded = DisplayPreferences.read(draft.values());
                    check(reloaded.theme == mode && reloaded.textSp == size && reloaded.followOutput == follow);
                    check(!reloaded.shouldFollow(false) && reloaded.shouldFollow(true) == follow);
                }
            }
        }
        check(defaults.canReplace(new HashMap<>()));
        check(defaults.canReplace(defaults.values()));
        check(!defaults.canReplace(p.values()));
        check(!defaults.canReplace(input));
        check(DisplayPreferences.restore(null, 14, true, defaults) == defaults);
        check(DisplayPreferences.restore("FUTURE_THEME", 14, false, defaults) == defaults);
        DisplayPreferences restored = DisplayPreferences.restore("DARK", 24, false, defaults);
        check(restored.values().equals(p.values()));
        check(!restored.canReplace(defaults.values()));
        check(!DiagnosticSummary.preview(-1, 200, defaults).contains("200"));
    }
}
