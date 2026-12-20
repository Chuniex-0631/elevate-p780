package com.p780.wirelessprobe;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** In-memory display text only. No Android, network or command dependencies. */
final class DisplayTranscript {
    private static final int LIMIT = 180000;
    private static final int KEEP = 150000;
    private final StringBuilder text = new StringBuilder();
    private boolean pending;
    private boolean disposed;

    /** Only the first change in a batch needs a UI callback. */
    synchronized boolean append(String part) {
        if (disposed || part == null || part.isEmpty()) return false;
        text.append(part);
        if (text.length() > LIMIT) {
            int start = text.length() - KEEP;
            if (Character.isLowSurrogate(text.charAt(start))) start++;
            text.delete(0, start);
        }
        if (pending) return false;
        pending = true;
        return true;
    }

    synchronized String takeSnapshot() {
        pending = false;
        return disposed ? null : text.toString();
    }

    synchronized void dispose() {
        disposed = true;
        text.setLength(0);
    }

    // Ownership of the stream stays with its caller.
    static void readText(InputStream source, Consumer<String> receive) throws IOException {
        InputStreamReader reader = new InputStreamReader(source, StandardCharsets.UTF_8);
        char[] chars = new char[4096];
        int n;
        while ((n = reader.read(chars)) != -1) {
            if (n == 0) continue;
            String part = new String(chars, 0, n);
            if (Character.isHighSurrogate(chars[n - 1])) {
                int next = reader.read();
                if (next != -1) part += (char) next;
            }
            receive.accept(part);
        }
    }
}
