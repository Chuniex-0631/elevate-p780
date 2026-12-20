package com.p780.wirelessprobe;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Credentials;
import android.net.LocalServerSocket;
import android.net.LocalSocket;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Root Studio-owned su gateway. Caller identity comes from kernel peer credentials. */
final class SuCompatServer extends Thread {
    private static final String SOCKET = "p780-su";
    private final Context app;
    private volatile boolean running = true;
    private LocalServerSocket server;

    SuCompatServer(Context c) { super("P780SuCompat"); app = c.getApplicationContext(); }

    @Override public void run() {
        try {
            server = new LocalServerSocket(SOCKET);
            while (running) {
                final LocalSocket s = server.accept();
                new Thread(() -> {
                    try { handle(s); } catch (Throwable ignored) { sendError(s, 125, "su gateway error"); }
                    finally { try { s.close(); } catch (Throwable ignored) {} }
                }, "P780SuSession").start();
            }
        } catch (Throwable ignored) {}
    }

    @Override public void interrupt() { running = false; try { if (server != null) server.close(); } catch (Throwable ignored) {} super.interrupt(); }

    private static String readLine(InputStream in, int max) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        while (b.size() <= max) {
            int ch = in.read();
            if (ch < 0) throw new Exception("unexpected EOF");
            if (ch == '\n') return b.toString("UTF-8");
            if (ch != '\r') b.write(ch);
        }
        throw new Exception("line too long");
    }

    private static void readFully(InputStream in, byte[] b) throws Exception {
        int off = 0;
        while (off < b.length) {
            int n = in.read(b, off, b.length - off);
            if (n < 0) throw new Exception("truncated request");
            off += n;
        }
    }

    private static void copy(InputStream in, OutputStream out) {
        byte[] b = new byte[8192];
        try {
            int n;
            while ((n = in.read(b)) > 0) { out.write(b, 0, n); out.flush(); }
        } catch (Throwable ignored) {}
    }

    private void handle(LocalSocket s) throws Exception {
        Credentials cred = s.getPeerCredentials();
        int uid = cred.getUid();
        InputStream in = s.getInputStream();
        OutputStream os = s.getOutputStream();
        String header = readLine(in, 64);
        boolean shell = header.equals("SU2");
        int length = 0;
        if (header.startsWith("SU1 ")) {
            length = Integer.parseInt(header.substring(4));
            if (length <= 0 || length > 16000) { sendError(s, 126, "invalid su command length"); return; }
        } else if (!shell) { sendError(s, 125, "unsupported su protocol"); return; }

        RootGrantStore.Record rec = RootGrantStore.describeCaller(app, uid);
        if (rec.state != RootBrokerProtocol.STATE_GRANTED) {
            if (rec.state != RootBrokerProtocol.STATE_DENIED) {
                rec.state = RootBrokerProtocol.STATE_PENDING;
                RootGrantStore.put(app, rec);
            }
            sendError(s, 126, "P780 Root Studio: " + (rec.state == RootBrokerProtocol.STATE_DENIED ? "su denied" : "su approval required") + " · uid " + uid + (rec.packageName.isEmpty() ? "" : " · " + rec.packageName) + " · open Root 授权管理");
            return;
        }
        SharedPreferences p = app.getSharedPreferences("p780_wireless", Context.MODE_PRIVATE);
        String token = p.getString("root_token", "");
        if (shell) {
            LocalSocket root = RootSession.openShell(token);
            try {
                os.write("RDY\n".getBytes(StandardCharsets.US_ASCII)); os.flush();
                final InputStream ci = in;
                final OutputStream ro = root.getOutputStream();
                Thread upstream = new Thread(() -> copy(ci, ro), "P780SuStdIn");
                upstream.start();
                copy(root.getInputStream(), os);
                try { root.shutdownOutput(); } catch (Throwable ignored) {}
                upstream.join(1500);
                try { upstream.interrupt(); } catch (Throwable ignored) {}
            } finally { try { root.close(); } catch (Throwable ignored) {} }
            return;
        }
        byte[] raw = new byte[length]; readFully(in, raw);
        String command = new String(raw, StandardCharsets.UTF_8);
        RootSession.ExecResult r = RootSession.exec(token, command, 30000);
        byte[] out = r.output == null ? new byte[0] : r.output.getBytes(StandardCharsets.UTF_8);
        os.write(("OK " + r.exitCode + " " + out.length + "\n").getBytes(StandardCharsets.US_ASCII));
        os.write(out); os.flush();
    }

    private void sendError(LocalSocket s, int code, String message) {
        try {
            OutputStream os = s.getOutputStream();
            os.write(("ERR " + code + " " + message + "\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
        } catch (Throwable ignored) {}
    }
}
