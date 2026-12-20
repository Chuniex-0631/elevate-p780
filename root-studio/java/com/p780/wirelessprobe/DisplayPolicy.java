package com.p780.wirelessprobe;

/** UI policy only. The deadline must not change the stored session state. */
final class DisplayPolicy {
    private DisplayPolicy() {}

    static long remainingMillis(long started, long now) {
        if (started <= 0 || started > now) return 0;
        return Math.max(0L, 30000L - (now - started));
    }

    static boolean compactHeight(float heightDp) {
        return heightDp < 440;
    }

    // Pixels after padding, gaps and the input row. Keep a usable header
    // and a readable output pane, sharing the space in very short windows.
    static int panelLimit(int space, int header, int output) {
        if (space <= 0) return 0;
        return Math.max(Math.min(header, space / 2), space - output);
    }

    static boolean showPrompt(float widthDp, float fontScale) {
        return widthDp >= 360 && fontScale <= 1.2f;
    }
}
