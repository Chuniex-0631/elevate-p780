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
    private static final String PREFS = "p780_root_grants_v2";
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
            if (p.length != 4) return r;
            r.state = Integer.parseInt(p[0]);
            r.packageName = p[1];
            r.signerSha256 = p[2];
            r.updatedAt = Long.parseLong(p[3]);
        } catch (RuntimeException e) {
            r.state = RootBrokerProtocol.STATE_UNKNOWN;
        }
        return r;
    }

    private static synchronized boolean put(Context c, Record r) {
        r.updatedAt = System.currentTimeMillis();
        String value = r.state + "\t" + r.packageName + "\t" + r.signerSha256 + "\t" + r.updatedAt;
        if (prefs(c).edit().putString(key(r.uid), value).commit()) return true;
        // A failed commit may already have changed the in-memory map.
        prefs(c).edit().remove(key(r.uid)).commit();
        return false;
    }

    /** Refresh package/signer metadata for a UID returned by Binder.getCallingUid(). */
    public static Record describeCaller(Context c, int uid) {
        Record r = new Record();
        r.uid = uid;
        try {
            PackageManager pm = c.getPackageManager();
            String[] packages = pm.getPackagesForUid(uid);
            if (packages == null || packages.length != 1) return r;
            PackageInfo pi = pm.getPackageInfo(packages[0], PackageManager.GET_SIGNING_CERTIFICATES);
            if (pi.applicationInfo == null || pi.applicationInfo.uid != uid || pi.signingInfo == null
                    || !packages[0].equals(pi.packageName)) return r;
            Signature[] signers = pi.signingInfo.getApkContentsSigners();
            if (signers == null || signers.length != 1) return r;
            r.signerSha256 = sha256(signers[0].toByteArray());
            r.packageName = pi.packageName;
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            r.signerSha256 = "";
        }
        return r;
    }

    static boolean matches(Record a, Record b) {
        return GrantIdentity.matches(a.uid, a.packageName, a.signerSha256,
                b.uid, b.packageName, b.signerSha256);
    }

    static synchronized Record check(Context c, int uid, boolean request) {
        Record current = describeCaller(c, uid);
        Record old = get(c, uid);
        if (matches(current, old)) return old;
        if (old.state != RootBrokerProtocol.STATE_UNKNOWN) {
            prefs(c).edit().remove(key(uid)).commit();
        }
        if (!matches(current, current)) {
            current.state = RootBrokerProtocol.STATE_DENIED;
        } else if (request) {
            current.state = RootBrokerProtocol.STATE_PENDING;
            if (!put(c, current)) current.state = RootBrokerProtocol.STATE_DENIED;
        }
        return current;
    }

    static synchronized boolean decide(Context c, Record shown, boolean allow) {
        Record latest = get(c, shown.uid);
        if (shown.updatedAt != latest.updatedAt || shown.state != latest.state
                || !matches(shown, latest)) return false;
        if (allow && !matches(latest, describeCaller(c, shown.uid))) return false;
        latest.state = allow ? RootBrokerProtocol.STATE_GRANTED : RootBrokerProtocol.STATE_DENIED;
        return put(c, latest);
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
            return "";
        }
    }
}
