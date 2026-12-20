package com.p780.wirelessprobe;

import android.content.Context;
import android.util.Log;
import java.io.*;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.CRC32;
import javax.crypto.Cipher;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;

/** Independent ADB client: CNXN, RSA AUTH, TLS STLS and shell stream. No Shizuku. */
final class AdbRunner {
    private static final String T = "P780Adb";
    private static final int A_CNXN=0x4e584e43, A_AUTH=0x48545541, A_OPEN=0x4e45504f,
            A_OKAY=0x59414b4f, A_CLSE=0x45534c43, A_WRTE=0x45545257, A_STLS=0x534c5453;
    private static final int A_VERSION=0x01000000, A_MAXDATA=4096, A_STLS_VERSION=0x01000000;
    private final Context c;
    private Socket raw; private SSLSocket ssl; private InputStream in; private OutputStream out;
    AdbRunner(Context c) { this.c = c; }
    private static void log(String s) { Log.i(T, s); }
    private byte[] asset(String n) throws Exception {
        try (InputStream i = c.getAssets().open(n)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; int k;
            while ((k = i.read(b)) > 0) o.write(b, 0, k); return o.toByteArray();
        }
    }
    private static int crc(byte[] d) { if (d == null || d.length == 0) return 0; CRC32 c = new CRC32(); c.update(d); return (int)c.getValue(); }
    private void write(int cmd, int a0, int a1, byte[] data) throws Exception {
        int len = data == null ? 0 : data.length;
        ByteBuffer b = ByteBuffer.allocate(24 + len).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(len).putInt(crc(data)).putInt(~cmd);
        if (data != null) b.put(data);
        out.write(b.array()); out.flush();
    }
    private void writeStr(int cmd, int a0, int a1, String s) throws Exception {
        write(cmd, a0, a1, (s + "\u0000").getBytes(StandardCharsets.UTF_8));
    }
    private static final class Msg {
        int cmd, a0, a1, len; byte[] data;
    }
    private Msg read() throws Exception {
        byte[] h = new byte[24]; int got = 0;
        while (got < 24) { int n = in.read(h, got, 24 - got); if (n < 0) throw new EOFException("ADB EOF at header " + got); got += n; }
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN); Msg m = new Msg();
        m.cmd=b.getInt(); m.a0=b.getInt(); m.a1=b.getInt(); m.len=b.getInt(); int sum=b.getInt(), magic=b.getInt();
        if (magic != ~m.cmd) throw new IOException("bad ADB magic");
        if (m.len < 0 || m.len > 1024 * 1024) throw new IOException("bad ADB length " + m.len);
        m.data = new byte[m.len]; int off=0;
        while (off < m.len) { int n=in.read(m.data,off,m.len-off); if (n<0) throw new EOFException("ADB EOF payload"); off+=n; }
        // Newer adbd does not use the legacy payload CRC (observed sum=21000 on
        // CNXN). Header magic + length are checked; checksum is informational.
        m.cmd = m.cmd;
        return m;
    }
    private static String name(int cmd) {
        switch(cmd){case A_CNXN:return "CNXN";case A_AUTH:return "AUTH";case A_OPEN:return "OPEN";case A_OKAY:return "OKAY";case A_CLSE:return "CLSE";case A_WRTE:return "WRTE";case A_STLS:return "STLS";default:return "0x"+Integer.toHexString(cmd);}
    }
    private static byte[] sign(RSAPrivateKey key, byte[] token) throws Exception {
        byte[] prefix = hex("3021300906052b0e03021a05000414");
        int ps = 256 - 3 - prefix.length - token.length;
        byte[] block = new byte[256]; block[0]=0; block[1]=1;
        for(int i=0;i<ps;i++) block[2+i]=(byte)0xff;
        block[2+ps]=0; System.arraycopy(prefix,0,block,3+ps,prefix.length); System.arraycopy(token,0,block,3+ps+prefix.length,token.length);
        Cipher cc = Cipher.getInstance("RSA/ECB/NoPadding"); cc.init(Cipher.ENCRYPT_MODE,key);
        return cc.doFinal(block);
    }
    private static byte[] hex(String s) {
        byte[] b=new byte[s.length()/2]; for(int i=0;i<b.length;i++) b[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16); return b;
    }
    private String shell(String command) throws Exception {
        int local=7; writeStr(A_OPEN,local,0,"shell:"+command);
        StringBuilder sb=new StringBuilder(); boolean opened=false; int remote=0;
        while(true){
            Msg m=read(); log("RX "+name(m.cmd)+" a0="+m.a0+" a1="+m.a1+" len="+m.len);
            if(m.cmd==A_OKAY && !opened){remote=m.a0;opened=true;}
            else if(m.cmd==A_WRTE){remote=m.a0;if(m.data!=null)sb.append(new String(m.data,StandardCharsets.UTF_8));write(A_OKAY,local,remote,null);}
            else if(m.cmd==A_CLSE){remote=m.a0;write(A_CLSE,local,remote,null);break;}
            else throw new IOException("unexpected "+name(m.cmd));
        }
        return sb.toString();
    }
    void run(String host,int port,String command) throws Exception {
        if ("@ROOT@".equals(command)) {
            String old = c.getSharedPreferences("p780_wireless", Context.MODE_PRIVATE).getString("root_token", "");
            try {
                RootSession.Status already = RootSession.status(old);
                if (already != null && already.isFullRoot()) {
                    String d = "rootd PID " + already.pid + " · Seccomp " + already.seccomp + " · SELinux permissive · 仅本次开机有效";
                    log("ROOT_ALREADY_ACTIVE pid=" + already.pid);
                    WirelessFlow.setState(c, WirelessFlow.S_ROOT_ACTIVE, d);
                    WirelessFlow.cancelFlowNotifications(c);
                    RootBrokerService.updateSessionNotification(c, "临时 Root 已激活 · 点击管理授权", d);
                    return;
                }
            } catch (Exception ignored) { /* no active rootd for this boot */ }
        }
        AdbCredentials cred=AdbCredentials.get(c);
        X509Certificate cert=cred.cert;
        RSAPrivateKey key=cred.key;
        RSAPublicKey pub=cred.publicKey;
        raw=new Socket(host,port);raw.setSoTimeout(8000);raw.setTcpNoDelay(true);in=raw.getInputStream();out=raw.getOutputStream();
        log("CONNECT "+host+":"+port+" CNXN host::");
        writeStr(A_CNXN,A_VERSION,A_MAXDATA,"host::");
        Msg m=read();log("RX "+name(m.cmd)+" a0="+m.a0+" a1="+m.a1+" len="+m.len);
        if(m.cmd==A_STLS){
            write(A_STLS,A_STLS_VERSION,0,null);
            SSLContext tls=PairRunner.tls(key,cert);
            ssl=(SSLSocket)tls.getSocketFactory().createSocket(raw,host,port,true);ssl.setSoTimeout(8000);ssl.startHandshake();
            log("STLS_OK "+ssl.getSession().getProtocol());in=ssl.getInputStream();out=ssl.getOutputStream();
            m=read();log("RX "+name(m.cmd)+" a0="+m.a0+" a1="+m.a1+" len="+m.len);
        }
        if(m.cmd==A_AUTH){
            byte[] sig=sign(key,m.data);log("AUTH_SIGNATURE bytes="+sig.length);
            write(A_AUTH,2,0,sig);m=read();log("RX "+name(m.cmd)+" a0="+m.a0+" a1="+m.a1+" len="+m.len);
            if(m.cmd==A_AUTH){
                byte[] pubkey=PairRunner.adbPublicKey(pub,"P780WirelessProbe");log("AUTH_RSAPUBLICKEY bytes="+pubkey.length);
                write(A_AUTH,3,0,pubkey);m=read();log("RX "+name(m.cmd)+" a0="+m.a0+" a1="+m.a1+" len="+m.len);
            }
        }
        if(m.cmd!=A_CNXN) throw new IOException("AUTH failed final="+name(m.cmd)+" a0="+m.a0);
        log("CNXN_OK banner="+new String(m.data,StandardCharsets.UTF_8).replace("\0",""));
        String shellCommand = command;
        if ("@ROOT@".equals(command)) {
            java.io.File ext = c.getExternalFilesDir("payload");
            if (ext == null) throw new IOException("external files unavailable");
            ext.mkdirs();
            for (String name : new String[]{"ghostlock54-p780", "p780_rootd", "p780_su", "p780_su_mount"}) {
                byte[] data = asset(name);
                java.io.File dst = new java.io.File(ext, name);
                try (FileOutputStream fo = new FileOutputStream(dst)) { fo.write(data); }
                dst.setExecutable(true, false);
            }
            java.security.SecureRandom sr = new java.security.SecureRandom();
            byte[] tb = new byte[16]; sr.nextBytes(tb);
            StringBuilder tok = new StringBuilder();
            for (byte x : tb) tok.append(String.format(Locale.US, "%02x", x & 255));
            c.getSharedPreferences("p780_wireless", Context.MODE_PRIVATE).edit().putString("root_token", tok.toString()).commit();
            String dir = ext.getAbsolutePath();
            String tmp = "/data/local/tmp/p780-temproot";
            shellCommand = "mkdir -p " + tmp
                    + "; cp '" + dir + "/ghostlock54-p780' " + tmp + "/ghostlock54-p780"
                    + "; cp '" + dir + "/p780_rootd' " + tmp + "/p780_rootd"
                    + "; cp '" + dir + "/p780_su' " + tmp + "/p780_su"
                    + "; cp '" + dir + "/p780_su_mount' " + tmp + "/p780_su_mount"
                    + "; chmod 755 " + tmp + "/ghostlock54-p780 " + tmp + "/p780_rootd " + tmp + "/p780_su " + tmp + "/p780_su_mount"
                    + "; P780_ROOT_TOKEN=" + tok + " " + tmp + "/ghostlock54-p780 -s " + tmp + "/p780_rootd";
            log("ROOT_BOOTSTRAP token=" + tok + " stagedDir=" + dir);
        }
        String result=shell(shellCommand);
        log("SHELL_RESULT "+result.replace("\n","\\n").replace("\r",""));
        if ("@ROOT@".equals(command)) log("ROOT_TRIGGER_SENT");
        try{ssl.close();}catch(Exception ignored){} try{raw.close();}catch(Exception ignored){}
    }
}
