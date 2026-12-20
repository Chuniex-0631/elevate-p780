package com.p780.wirelessprobe;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;

/**
 * App-owned root authorization broker. No third-party process receives the
 * rootd token or root credentials: the authenticated daemon runs commands on
 * behalf of a caller only after this app has approved its Binder UID/signer.
 *
 * Identity is read inside the synchronous AIDL transaction, never from client
 * supplied fields. Updates that change the signer invalidate an old approval.
 */
public final class RootBrokerService extends Service {
    private static final String ROOT_PREFS = "p780_wireless";
    private static volatile RootBrokerService sInstance;

    private final IRootBroker.Stub binder = new IRootBroker.Stub() {
        @Override public Bundle query() {
            int uid = Binder.getCallingUid();
            RootGrantStore.Record current = RootGrantStore.describeCaller(RootBrokerService.this, uid);
            RootGrantStore.Record stored = RootGrantStore.get(RootBrokerService.this, uid);
            Bundle b = base(stored.state == RootBrokerProtocol.STATE_UNKNOWN ? current : stored);
            if (stored.state == RootBrokerProtocol.STATE_GRANTED
                    && !stored.signerSha256.isEmpty()
                    && !stored.signerSha256.equals(current.signerSha256)) {
                stored.state = RootBrokerProtocol.STATE_DENIED;
                stored.signerSha256 = current.signerSha256;
                RootGrantStore.put(RootBrokerService.this, stored);
                b.putInt(RootBrokerProtocol.K_STATE, stored.state);
                b.putString(RootBrokerProtocol.K_MESSAGE, "签名已变化，旧授权已撤销");
            }
            return b;
        }

        @Override public Bundle request() {
            int uid = Binder.getCallingUid();
            RootGrantStore.Record current = RootGrantStore.describeCaller(RootBrokerService.this, uid);
            RootGrantStore.Record stored = RootGrantStore.get(RootBrokerService.this, uid);
            if (stored.state == RootBrokerProtocol.STATE_GRANTED && stored.signerSha256.equals(current.signerSha256)) {
                return base(stored);
            }
            current.state = RootBrokerProtocol.STATE_PENDING;
            RootGrantStore.put(RootBrokerService.this, current);
            Bundle b = base(current);
            b.putString(RootBrokerProtocol.K_MESSAGE, "已提交给 P780 Root App，请在授权管理中审批");
            return b;
        }

        @Override public Bundle execute(String command, int timeoutMs) {
            int uid = Binder.getCallingUid();
            RootGrantStore.Record current = RootGrantStore.describeCaller(RootBrokerService.this, uid);
            RootGrantStore.Record stored = RootGrantStore.get(RootBrokerService.this, uid);
            if (stored.state != RootBrokerProtocol.STATE_GRANTED
                    || (!stored.signerSha256.isEmpty() && !stored.signerSha256.equals(current.signerSha256))) {
                Bundle b = base(stored);
                b.putBoolean(RootBrokerProtocol.K_OK, false);
                b.putInt(RootBrokerProtocol.K_EXIT, -13);
                b.putString(RootBrokerProtocol.K_OUTPUT, "PERMISSION_DENIED: 调用 UID 尚未获得 P780 Root 授权");
                return b;
            }
            if (command == null || command.trim().isEmpty() || command.length() > 3000) {
                Bundle b = base(stored);
                b.putBoolean(RootBrokerProtocol.K_OK, false);
                b.putInt(RootBrokerProtocol.K_EXIT, -22);
                b.putString(RootBrokerProtocol.K_OUTPUT, "INVALID_COMMAND: 命令为空或过长");
                return b;
            }
            SharedPreferences p = getSharedPreferences(ROOT_PREFS, MODE_PRIVATE);
            String token = p.getString("root_token", "");
            if (token == null || token.length() < 32) {
                Bundle b = base(stored);
                b.putBoolean(RootBrokerProtocol.K_OK, false);
                b.putInt(RootBrokerProtocol.K_EXIT, -19);
                b.putString(RootBrokerProtocol.K_OUTPUT, "ROOT_INACTIVE: 临时 Root 尚未激活");
                return b;
            }
            Bundle b = base(stored);
            try {
                int bounded = Math.max(1000, Math.min(timeoutMs, 30000));
                RootSession.ExecResult r = RootSession.exec(token, command, bounded);
                b.putBoolean(RootBrokerProtocol.K_OK, true);
                b.putInt(RootBrokerProtocol.K_EXIT, r.exitCode);
                b.putString(RootBrokerProtocol.K_OUTPUT, r.output);
            } catch (Exception e) {
                b.putBoolean(RootBrokerProtocol.K_OK, false);
                b.putInt(RootBrokerProtocol.K_EXIT, -11);
                b.putString(RootBrokerProtocol.K_OUTPUT, "ROOT_UNAVAILABLE: " + e.getMessage());
            }
            return b;
        }
    };

    private static Bundle base(RootGrantStore.Record r) {
        Bundle b = new Bundle();
        b.putInt(RootBrokerProtocol.K_STATE, r.state);
        b.putInt(RootBrokerProtocol.K_UID, r.uid);
        b.putString("packageName", r.packageName);
        b.putString("signerSha256", r.signerSha256);
        return b;
    }

    @Override public void onCreate() {
        super.onCreate();
        sInstance = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("root_session", "Root 会话",
                NotificationManager.IMPORTANCE_LOW));
        startForeground(7801, sessionNotification(this, "P780 Root Studio", "尚未激活临时 Root · 点击返回控制台", false));
        // A previously active rootd can survive an app update. Apply the
        // dismissible active-session notification after startForeground so
        // the initial generic foreground notification cannot overwrite it.
        if (WirelessFlow.S_ROOT_ACTIVE.equals(WirelessFlow.state(this))) {
            updateSessionNotification(this, "临时 Root 已激活 · 点击管理授权", WirelessFlow.detail(this));
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(7801, sessionNotification(this, "P780 Root Studio", "尚未激活临时 Root · 点击返回控制台", false));
        if (intent != null && intent.hasExtra("title")) {
            String title = intent.getStringExtra("title"), text = intent.getStringExtra("text");
            getSystemService(NotificationManager.class).notify(7801, sessionNotification(this, title == null ? "P780 Root Studio" : title, text == null ? "" : text, true));
        }
        if (WirelessFlow.S_ROOT_ACTIVE.equals(WirelessFlow.state(this))) {
            updateSessionNotification(this, "临时 Root 已激活 · 点击管理授权", WirelessFlow.detail(this));
        }
        return START_STICKY;
    }

    private static Notification sessionNotification(Context c, String title, String text, boolean dismissible) {
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, 7801, open,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, "root_session")
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(title).setContentText(text).setContentIntent(pi)
                .setOngoing(!dismissible).setAutoCancel(dismissible).build();
    }

    /** Update the single foreground session notification (same id as startForeground). */
    static void updateSessionNotification(Context c, String title, String text) {
        RootBrokerService s = sInstance;
        // A foreground-service notification cannot be swiped away on Android 11.
        // Once root is active, detach foreground status, remove the old record,
        // then post an ordinary dismissible notification. The started service
        // remains available for Binder clients.
        if (s != null) s.stopForeground(STOP_FOREGROUND_DETACH);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancel(7801);
        nm.notify(7801, sessionNotification(c, title, text, true));
    }

    @Override public IBinder onBind(Intent intent) {
        return binder;
    }
}
