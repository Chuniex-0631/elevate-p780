package com.p780.wirelessprobe;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Client for the authenticated abstract-socket daemon launched by the rooted child. */
public final class RootSession {
    public static final String SOCKET_PREFIX = "p780-temproot-";

    private RootSession() {}

    public static final class Status {
        public int uid, euid, gid, egid, seccomp, enforce, ksu, pid;
        public String caps = "";
        public String context = "";

        public boolean isFullRoot() {
            return uid == 0 && euid == 0 && gid == 0 && egid == 0
                    && seccomp == 0 && "0000003fffffffff".equals(caps);
        }
    }

    public static final class ExecResult {
        public int exitCode;
        public String output = "";
    }

    private static LocalSocket connect(String token, int timeoutMs) throws IOException {
        if (token == null || token.length() < 32) throw new IOException("临时 root 令牌缺失");
        LocalSocket socket = new LocalSocket();
        try {
            String name = SOCKET_PREFIX + token.substring(0, 16);
            socket.connect(new LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT));
            // setSoTimeout needs an implementation fd, which LocalSocket creates lazily on connect().
            socket.setSoTimeout(timeoutMs);
            return socket;
        } catch (IOException e) {
            try { socket.close(); } catch (IOException ignored) {}
            throw e;
        }
    }

    private static void send(OutputStream out, String token, String request) throws IOException {
        String wire = "AUTH " + token + "\n" + request + "\n";
        out.write(wire.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String readLine(InputStream in, int max) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        while (buf.size() <= max) {
            int ch = in.read();
            if (ch < 0) throw new EOFException("rootd 连接被关闭");
            if (ch == '\n') return buf.toString("UTF-8");
            if (ch != '\r') buf.write(ch);
        }
        throw new IOException("rootd 响应行过长");
    }

    private static byte[] readExactly(InputStream in, int length) throws IOException {
        byte[] data = new byte[length];
        int off = 0;
        while (off < length) {
            int n = in.read(data, off, length - off);
            if (n < 0) throw new EOFException("rootd 输出不完整");
            off += n;
        }
        return data;
    }

    public static Status status(String token) throws IOException {
        LocalSocket socket = connect(token, 4000);
        try {
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            send(out, token, "PING");
            String line = readLine(in, 2048);
            if (!line.startsWith("STATUS ")) throw new IOException(line);
            Status s = new Status();
            for (String field : line.substring(7).trim().split("\\s+")) {
                int eq = field.indexOf('=');
                if (eq <= 0) continue;
                String key = field.substring(0, eq);
                String value = field.substring(eq + 1);
                try {
                    switch (key) {
                        case "uid": s.uid = Integer.parseInt(value); break;
                        case "euid": s.euid = Integer.parseInt(value); break;
                        case "gid": s.gid = Integer.parseInt(value); break;
                        case "egid": s.egid = Integer.parseInt(value); break;
                        case "seccomp": s.seccomp = Integer.parseInt(value); break;
                        case "enforce": s.enforce = Integer.parseInt(value); break;
                        case "ksu": s.ksu = Integer.parseInt(value); break;
                        case "pid": s.pid = Integer.parseInt(value); break;
                        case "caps": s.caps = value; break;
                        case "ctx": s.context = value; break;
                        default: break;
                    }
                } catch (NumberFormatException ignored) {}
            }
            return s;
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    public static ExecResult exec(String token, String command, int timeoutMs) throws IOException {
        if (command == null || command.isEmpty()) throw new IOException("命令为空");
        int maxTimeout = Math.max(1000, Math.min(timeoutMs, 120000));
        LocalSocket socket = connect(token, maxTimeout);
        try {
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            String encoded = Base64.encodeToString(command.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            send(out, token, "EXEC " + encoded);
            String line = readLine(in, 1024);
            if (!line.startsWith("OUTPUT ")) throw new IOException(line);
            String[] parts = line.split(" ");
            if (parts.length != 3) throw new IOException("rootd 输出头无效");
            ExecResult result = new ExecResult();
            result.exitCode = Integer.parseInt(parts[1]);
            int length = Integer.parseInt(parts[2]);
            if (length < 0 || length > 65536) throw new IOException("rootd 输出长度无效");
            result.output = new String(readExactly(in, length), StandardCharsets.UTF_8);
            return result;
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    public static String loadKsu(String token) throws IOException {
        LocalSocket socket = connect(token, 30000);
        try {
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            send(out, token, "LOADKSU");
            return readLine(in, 2048);
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    /** Authorized full-duplex root shell. Caller must close the returned socket. */
    public static LocalSocket openShell(String token) throws IOException {
        LocalSocket socket = connect(token, 0);
        try {
            send(socket.getOutputStream(), token, "SHELL");
            return socket;
        } catch (IOException e) {
            try { socket.close(); } catch (IOException ignored) {}
            throw e;
        }
    }
}
