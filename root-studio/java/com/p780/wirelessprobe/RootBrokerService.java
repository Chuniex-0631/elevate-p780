package com.p780.wirelessprobe;

import android.app.Service;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/** Internal notification service only. No Binder API or client grants. */
public final class RootBrokerService extends Service {
    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("root_session", "Root 会话",
                NotificationManager.IMPORTANCE_LOW));
        startForeground(7801, sessionNotification(this, "P780 Root Studio", "打开应用查看会话状态", false));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
    }

    private static Notification sessionNotification(Context c, String title, String text, boolean dismissible) {
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, 7801, open,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, "root_session")
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setContentTitle(title).setContentText(text).setContentIntent(pi)
                .setOngoing(!dismissible).setAutoCancel(dismissible).build();
    }

    /** Update the single foreground session notification (same id as startForeground). */
    static void updateSessionNotification(Context c, String title, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.notify(7801, sessionNotification(c, title, text, true));
    }

    @Override public IBinder onBind(Intent intent) {
        // Third-party RootBroker SDK removed from the product. Only the app's
        // internal foreground-session notification remains in this service.
        return null;
    }
}
