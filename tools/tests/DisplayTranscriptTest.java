package com.p780.wirelessprobe;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

public final class DisplayTranscriptTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static String fill(int n) {
        char[] chars = new char[n];
        Arrays.fill(chars, 'x');
        return new String(chars);
    }

    public static void main(String[] args) throws Exception {
        check(DisplayPolicy.remainingMillis(100, 100) == 30000, "initial deadline");
        check(DisplayPolicy.remainingMillis(100, 30099) == 1, "deadline boundary");
        check(DisplayPolicy.remainingMillis(100, 30100) == 0, "expired");
        check(DisplayPolicy.remainingMillis(0, 100) == 0, "missing timestamp");
        check(DisplayPolicy.remainingMillis(100, 99) == 0, "clock moved backwards");
        check(DisplayPolicy.compactHeight(439) && !DisplayPolicy.compactHeight(440), "height");
        check(!DisplayPolicy.showPrompt(320, 1) && DisplayPolicy.showPrompt(360, 1.2f)
                && !DisplayPolicy.showPrompt(400, 1.5f), "accessibility sizing");
        check(DisplayPolicy.panelLimit(0, 48, 88) == 0, "input only");
        check(DisplayPolicy.panelLimit(72, 48, 88) == 36, "split tiny viewport");
        check(DisplayPolicy.panelLimit(112, 48, 88) == 48, "keep header");
        check(DisplayPolicy.panelLimit(252, 48, 88) == 164, "reserve output");
        for (int density = 1; density <= 4; density++) {
            for (int height = 68; height <= 900; height++) {
                int space = (height - 68) * density;
                int output = (DisplayPolicy.compactHeight(height - 4) ? 88 : 160) * density;
                int limit = DisplayPolicy.panelLimit(space, 48 * density, output);
                check(limit >= 0 && limit <= space, "panel bounds");
                if (space >= 96 * density) {
                    check(limit >= 48 * density && space - limit >= 48 * density, "usable panes");
                }
                if (space >= 48 * density + output) check(space - limit >= output, "output");
            }
        }
        String source = fill(4095) + "🐋中文\n苒" + fill(4093) + "🚀";
        for (int step : new int[]{1, 2, 3, 4096, 8192}) {
            ByteArrayInputStream input = new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)) {
                public synchronized int read(byte[] b, int off, int len) {
                    return super.read(b, off, Math.min(step, len));
                }
            };
            StringBuilder result = new StringBuilder();
            DisplayTranscript.readText(input, part -> {
                check(!Character.isHighSurrogate(part.charAt(part.length()-1)), "split emoji");
                result.append(part);
            });
            check(source.contentEquals(result), "UTF-8 chunk " + step);
        }

        DisplayTranscript old = new DisplayTranscript();
        check(old.append("before"), "first notification");
        check(!old.append(" clear"), "coalesce notification");
        old.dispose();
        check(!old.append("late") && old.takeSnapshot() == null, "late update after clear");
        DisplayTranscript current = new DisplayTranscript();
        current.append(fill(31000) + "🐋" + fill(149999));
        String cut = current.takeSnapshot();
        check(cut.equals(fill(149999)), "truncate without low surrogate");
        check(current.append("next"), "resume notification");
        check(current.takeSnapshot().endsWith("next"), "snapshot");

        DisplayTranscript batch = new DisplayTranscript();
        AtomicInteger notifications = new AtomicInteger();
        Runnable task = () -> {
            for (int i=0; i<5000; i++) if (batch.append("文")) notifications.incrementAndGet();
        };
        Thread thread = new Thread(task);
        thread.start();
        task.run();
        thread.join();
        check(notifications.get() == 1 && batch.takeSnapshot().length() == 10000, "concurrent batch");
    }
}
