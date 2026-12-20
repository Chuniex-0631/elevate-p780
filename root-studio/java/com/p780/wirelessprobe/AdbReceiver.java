package com.p780.wirelessprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AdbReceiver extends BroadcastReceiver {
    private static final AtomicBoolean ROOT_BUSY = new AtomicBoolean(false);
    @Override public void onReceive(Context context, Intent intent) {
        final PendingResult pending = goAsync();
        final String host = intent.getStringExtra("host");
        final int port = intent.getIntExtra("port", 0);
        final String command = intent.getStringExtra("command");
        final boolean root = "@ROOT@".equals(command);
        if (root && !ROOT_BUSY.compareAndSet(false, true)) {
            Log.i("P780Adb", "ROOT_BOOTSTRAP_IGNORED already_running");
            pending.finish(); return;
        }
        if (root) {
            WirelessFlow.setState(context, WirelessFlow.S_ROOTING, "正在通过无线 ADB 部署并启动临时 Root…");
            WirelessFlow.showStatus(context, WirelessFlow.NOTIFY_CONNECT, "正在启动临时 Root", "请稍候，通常需要 1–3 秒…");
        }
        new Thread(() -> {
            try {
                new AdbRunner(context).run(host, port, command == null ? "id" : command);
                if (root) {
                    String token = context.getSharedPreferences("p780_wireless", Context.MODE_PRIVATE).getString("root_token", "");
                    RootSession.Status st = null;
                    for (int i = 0; i < 16; i++) {
                        try { st = RootSession.status(token); if (st != null && st.isFullRoot()) break; }
                        catch (Exception ignored) {}
                        Thread.sleep(400);
                    }
                    if (st != null && st.isFullRoot()) {
                        try {
                            RootSession.ExecResult sr = RootSession.exec(token,
                                    "/data/local/tmp/p780-temproot/p780_su_mount /data/local/tmp/p780-temproot/p780_su", 15000);
                            Log.i("P780SuCompat", "SU_MOUNT exit=" + sr.exitCode + " out=" + sr.output);
                        } catch (Throwable suError) {
                            Log.e("P780SuCompat", "SU_MOUNT_FAILED " + suError, suError);
                        }
                        String d = "rootd PID " + st.pid + " · Seccomp " + st.seccomp + " · SELinux permissive · 仅本次开机有效";
                        WirelessFlow.setState(context, WirelessFlow.S_ROOT_ACTIVE, d);
                        WirelessFlow.cancelFlowNotifications(context);
                        RootBrokerService.updateSessionNotification(context, "临时 Root 已激活 · 点击管理授权", d);
                    } else {
                        WirelessFlow.setState(context, WirelessFlow.S_ERROR, "rootd 未在超时时间内就绪，请重启后重试");
                        WirelessFlow.showFinal(context, WirelessFlow.NOTIFY_CONNECT, "Root 启动失败 · 点击查看", "rootd 未在超时时间内响应，请重启后重试");
                    }
                }
            } catch (Throwable t) {
                Log.e("P780Adb", "FAIL " + t, t);
                if (root) {
                    WirelessFlow.setState(context, WirelessFlow.S_ERROR, "ADB 连接失败：" + t.getMessage());
                    WirelessFlow.showFinal(context, WirelessFlow.NOTIFY_CONNECT, "Root 启动失败 · 点击重试", String.valueOf(t.getMessage()));
                }
            } finally {
                if (root) ROOT_BUSY.set(false);
                pending.finish();
            }
        }, "p780-adb-receiver").start();
    }
}
