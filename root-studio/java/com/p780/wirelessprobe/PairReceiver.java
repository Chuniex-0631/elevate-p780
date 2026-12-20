package com.p780.wirelessprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Runs while the system pairing dialog stays foreground; result is in logcat tag P780Wireless. */
public final class PairReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final String host = intent.getStringExtra("host");
        final int port = intent.getIntExtra("port", 0);
        final String code = intent.getStringExtra("code");
        new Thread(() -> {
            try { new PairRunner(context).run(host, port, code); }
            catch (Throwable t) { Log.e("P780Wireless", "FAIL " + t, t); }
            finally { pending.finish(); }
        }, "p780-wireless-receiver").start();
    }
}
