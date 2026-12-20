package com.p780.wirelessprobe;

/** Local preview only. No raw text, system properties, identifiers, files or network. */
final class DiagnosticSummary {
    private DiagnosticSummary() {}

    static String preview(int versionCode, int apiLevel, DisplayPreferences prefs) {
        return "P780 Root Studio\n"
                + "版本代码 " + (versionCode > 0 ? Integer.toString(versionCode) : "未知")
                + "\nAndroid API " + (apiLevel > 0 && apiLevel < 100 ? Integer.toString(apiLevel) : "未知")
                + "\n主题 " + prefs.theme.name()
                + "\n显示字号 " + prefs.textSp + " sp"
                + "\n跟随输出 " + (prefs.followOutput ? "开" : "关");
    }
}
