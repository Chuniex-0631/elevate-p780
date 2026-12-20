package com.p780.wirelessprobe;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** Approval records keyed by Binder UID. No caller-controlled identity is trusted. */
public final class RootGrantStore {
    private static final String PREFS = "p780_root_grants";
    private static final String PREFIX = "uid:";

    public static final class Record {
        public int uid;
        public int state;
        public String packageName = "";
        public String signerSha256 = "";
        public long updatedAt;
    }

    private RootGrantStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(int uid) { return PREFIX + uid; }

    public static synchronized Record get(Context c, int uid) {
        Record r = new Record();
        r.uid = uid;
        String value = prefs(c).getString(key(uid), null);
        if (value == null) {
            r.state = RootBrokerProtocol.STATE_UNKNOWN;
            return r;
        }
        String[] p = value.split("\\t", -1);
        try {
            r.state = Integer.parseInt(p[0]);
            if (p.length > 1) r.packageName = p[1];
            if (p.length > 2) r.signerSha256 = p[2];
            if (p.length > 3) r.updatedAt = Long.parseLong(p[3]);
        } catch (RuntimeException e) {
            r.state = RootBrokerProtocol.STATE_UNKNOWN;
        }
        return r;
    }

    public static synchronized void put(Context c, Record r) {
        r.updatedAt = System.currentTimeMillis();
        String value = r.state + "\t" + r.packageName + "\t" + r.signerSha256 + "\t" + r.updatedAt;
        prefs(c).edit().putString(key(r.uid), value).commit();
    }

    /** Refresh package/signer metadata for a UID returned by Binder.getCallingUid(). */
    public static Record describeCaller(Context c, int uid) {
        Record r = get(c, uid);
        r.uid = uid;
        try {
            PackageManager pm = c.getPackageManager();
            String[] packages = pm.getPackagesForUid(uid);
            if (packages != null && packages.length > 0) {
                String pkg = packages[0];
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
                r.packageName = pi.packageName;
                if (pi.signingInfo != null) {
                    Signature[] signers = pi.signingInfo.getApkContentsSigners();
                    if (signers != null && signers.length > 0) r.signerSha256 = sha256(signers[0].toByteArray());
                }
            }
        } catch (Exception e) {
            if (r.packageName.isEmpty()) r.packageName = "uid:" + uid;
        }
        return r;
    }

    public static synchronized ArrayList<Record> all(Context c) {
        ArrayList<Record> out = new ArrayList<>();
        for (String k : prefs(c).getAll().keySet()) {
            if (!k.startsWith(PREFIX)) continue;
            try { out.add(get(c, Integer.parseInt(k.substring(PREFIX.length())))); }
            catch (NumberFormatException ignored) {}
        }
        out.sort((a, b) -> Long.compare(b.updatedAt, a.updatedAt));
        return out;
    }

    public static String stateLabel(int state) {
        switch (state) {
            case RootBrokerProtocol.STATE_GRANTED: return "已允许";
            case RootBrokerProtocol.STATE_PENDING: return "等待审批";
            case RootBrokerProtocol.STATE_DENIED: return "已拒绝";
            default: return "未申请";
        }
    }

    public static String formatTime(long epochMs) {
        if (epochMs <= 0) return "-";
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date(epochMs));
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder s = new StringBuilder(d.length * 2);
            for (byte b : d) s.append(String.format(Locale.US, "%02x", b & 0xff));
            return s.toString();
        } catch (NoSuchAlgorithmException e) {
            return "unavailable";
        }
    }
}
