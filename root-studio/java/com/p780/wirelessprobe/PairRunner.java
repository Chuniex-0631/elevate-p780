package com.p780.wirelessprobe;

import android.content.Context;
import android.util.Base64;
import android.util.Log;
import java.io.*;
import java.lang.reflect.*;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import javax.net.ssl.*;

final class PairRunner {
    private static final String T = "P780Wireless";
    private final Context c;
    PairRunner(Context c) { this.c = c; }
    private void log(String s) { Log.i(T, s); }
    private byte[] asset(String n) throws Exception {
        try (InputStream i = c.getAssets().open(n)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; int k;
            while ((k = i.read(b)) > 0) o.write(b, 0, k); return o.toByteArray();
        }
    }
    static byte[] adbPublicKey(RSAPublicKey key, String name) {
        BigInteger m = key.getModulus(), r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger inv = m.remainder(r32).modInverse(r32).negate();
        BigInteger rr = BigInteger.ONE.shiftLeft(2048).modPow(BigInteger.valueOf(2), m);
        ByteBuffer b = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64); b.putInt(inv.intValue()); putLittle(b, m); putLittle(b, rr); b.putInt(65537);
        byte[] b64 = Base64.encode(b.array(), Base64.NO_WRAP);
        byte[] suffix = (" " + name + "\u0000").getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[b64.length + suffix.length];
        System.arraycopy(b64, 0, out, 0, b64.length); System.arraycopy(suffix, 0, out, b64.length, suffix.length);
        return out;
    }
    private static void putLittle(ByteBuffer b, BigInteger n) {
        BigInteger r = BigInteger.ONE.shiftLeft(32);
        for (int i = 0; i < 64; i++) { BigInteger[] q = n.divideAndRemainder(r); b.putInt(q[1].intValue()); n = q[0]; }
    }
    static SSLContext tls(final RSAPrivateKey key, final X509Certificate cert) throws Exception {
        final X509ExtendedKeyManager km = new X509ExtendedKeyManager() {
            final String a = "probe";
            public String chooseClientAlias(String[] k, Principal[] i, Socket s) { return a; }
            public String chooseEngineClientAlias(String[] k, Principal[] i, SSLEngine e) { return a; }
            public String[] getClientAliases(String k, Principal[] i) { return new String[]{a}; }
            public String chooseServerAlias(String k, Principal[] i, Socket s) { return null; }
            public String[] getServerAliases(String k, Principal[] i) { return null; }
            public X509Certificate[] getCertificateChain(String x) { return a.equals(x) ? new X509Certificate[]{cert} : null; }
            public PrivateKey getPrivateKey(String x) { return a.equals(x) ? key : null; }
        };
        final X509ExtendedTrustManager tm = new X509ExtendedTrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) {}
            public void checkClientTrusted(X509Certificate[] c, String a, Socket s) {}
            public void checkClientTrusted(X509Certificate[] c, String a, SSLEngine e) {}
            public void checkServerTrusted(X509Certificate[] c, String a) {}
            public void checkServerTrusted(X509Certificate[] c, String a, Socket s) {}
            public void checkServerTrusted(X509Certificate[] c, String a, SSLEngine e) {}
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext x = SSLContext.getInstance("TLSv1.3");
        x.init(new KeyManager[]{km}, new TrustManager[]{tm}, new java.security.SecureRandom()); return x;
    }
    private static byte[] readPacket(DataInputStream in) throws Exception {
        byte[] h = new byte[6]; in.readFully(h); ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.BIG_ENDIAN);
        byte v = b.get(); int t = b.get() & 255, n = b.getInt();
        if (v != 1 || n <= 0 || n > 16384) throw new Exception("bad header v=" + v + " t=" + t + " n=" + n);
        byte[] p = new byte[n + 1]; in.readFully(p, 1, n); p[0] = (byte) t; return p;
    }
    private static void writePacket(DataOutputStream out, int type, byte[] p) throws Exception {
        ByteBuffer h = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN); h.put((byte)1).put((byte)type).putInt(p.length);
        out.write(h.array()); out.write(p); out.flush();
    }
    void run(String host, int port, String code) throws Exception {
        log("BEGIN host=" + host + " port=" + port + " codeLen=" + code.length());
        AdbCredentials cred = AdbCredentials.get(c);
        X509Certificate cert = cred.cert;
        RSAPrivateKey key = cred.key;
        RSAPublicKey pub = cred.publicKey;
        log("KEY_READY");
        Socket raw = new Socket(host, port); raw.setSoTimeout(8000); raw.setTcpNoDelay(true);
        SSLSocket ssl = (SSLSocket) tls(key, cert).getSocketFactory().createSocket(raw, host, port, true);
        ssl.setSoTimeout(8000); ssl.startHandshake(); log("TLS_OK " + ssl.getSession().getProtocol());
        DataInputStream in = new DataInputStream(ssl.getInputStream()); DataOutputStream out = new DataOutputStream(ssl.getOutputStream());
        // Scoped exemption for the single platform Conscrypt exporter API only.
        org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("Lcom/android/org/conscrypt/Conscrypt;");
        Class<?> cc = Class.forName("com.android.org.conscrypt.Conscrypt");
        Method ex = cc.getMethod("exportKeyingMaterial", SSLSocket.class, String.class, byte[].class, int.class);
        byte[] material = (byte[]) ex.invoke(null, ssl, "adb-label\u0000", null, 64);
        log("EXPORT_OK " + material.length);
        byte[] cb = code.getBytes(StandardCharsets.UTF_8), password = new byte[cb.length + material.length];
        System.arraycopy(cb,0,password,0,cb.length); System.arraycopy(material,0,password,cb.length,material.length);
        Class<?> pc = Class.forName("moe.shizuku.manager.adb.PairingContext");
        Constructor<?> ctor = pc.getDeclaredConstructor(boolean.class, byte[].class); ctor.setAccessible(true);
        Object ctx = ctor.newInstance(true, password);
        Method msg = pc.getDeclaredMethod("message"); msg.setAccessible(true);
        Method init = pc.getDeclaredMethod("initCipher", byte[].class); init.setAccessible(true);
        Method enc = pc.getDeclaredMethod("encrypt", byte[].class); enc.setAccessible(true);
        Method dec = pc.getDeclaredMethod("decrypt", byte[].class); dec.setAccessible(true);
        writePacket(out, 0, (byte[]) msg.invoke(ctx)); byte[] hp = readPacket(in);
        if (hp[0] != 0) throw new Exception("expected SPAKE2 got " + hp[0]);
        byte[] theirSpake = java.util.Arrays.copyOfRange(hp, 1, hp.length);
        if (!(Boolean) init.invoke(ctx, theirSpake)) throw new Exception("SPAKE2 process failed");
        log("SPAKE2_OK");
        byte[] info = new byte[8192]; info[0] = 0;
        byte[] pk = adbPublicKey(pub, "P780WirelessProbe"); System.arraycopy(pk, 0, info, 1, Math.min(pk.length, 8191));
        writePacket(out, 1, (byte[]) enc.invoke(ctx, info)); byte[] he = readPacket(in);
        if (he[0] != 1) throw new Exception("expected PEER_INFO got " + he[0]);
        byte[] theirEncrypted = java.util.Arrays.copyOfRange(he, 1, he.length);
        byte[] plain = (byte[]) dec.invoke(ctx, theirEncrypted);
        log("PAIR_OK peerInfo=" + plain.length + " type=" + plain[0]);
        ssl.close();
    }
}
