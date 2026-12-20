package top.dcmqht.p780ipsec;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public class InstallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!"top.dcmqht.p780ipsec.INSTALL_RESULT".equals(intent.getAction())) return;
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                openSafely(context, confirm);
            }
            return;
        }
        context.getSharedPreferences("installer", Context.MODE_PRIVATE).edit()
                .putInt("status", status).apply();
        Intent open = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openSafely(context, open);
    }

    private static void openSafely(Context context, Intent target) {
        try {
            context.startActivity(target);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            android.util.Log.w("Elevate", "Installer UI unavailable");
        }
    }
}
