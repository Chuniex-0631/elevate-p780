package com.p780.wirelessprobe;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** App-owned approval UI for the root broker; no KernelSU Manager required. */
public final class RootGrantsActivity extends Activity {
    private static final int BG = Color.rgb(11, 17, 23);
    private static final int CARD = Color.rgb(23, 32, 42);
    private static final int CARD_2 = Color.rgb(16, 24, 33);
    private static final int TEXT = Color.rgb(232, 240, 247);
    private static final int MUTED = Color.rgb(144, 164, 178);
    private static final int ACCENT = Color.rgb(76, 201, 240);
    private static final int GREEN = Color.rgb(74, 222, 128);
    private static final int AMBER = Color.rgb(251, 191, 36);
    private static final int RED = Color.rgb(248, 113, 113);

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView rootStatus;
    private LinearLayout records;

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView text(String value, float size, int color, boolean bold, boolean mono) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.15f);
        t.setTypeface(mono ? Typeface.MONOSPACE : Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setTextIsSelectable(true);
        return t;
    }

    private Button button(String label, int color, int textColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(13);
        b.setTextColor(textColor);
        b.setAllCaps(false);
        b.setBackgroundTintList(ColorStateList.valueOf(color));
        b.setMinHeight(dp(44));
        return b;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(24));
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));

        TextView title = text("ROOT 授权管理", 28, TEXT, true, false);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView sub = text("P780 自带授权层 · 不依赖 KernelSU Manager", 13, MUTED, false, false);
        sub.setPadding(0, dp(2), 0, dp(12));
        root.addView(sub, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(rounded(CARD, 18));
        rootStatus = text("正在检查临时 Root…", 15, ACCENT, true, false);
        card.addView(rootStatus, new LinearLayout.LayoutParams(-1, -2));
        TextView note = text(
                "第三方 App 可通过 RootBroker 提交命令，或通过临时 su 启动 root shell。授权按 UID 与签名统一记录，调用方不会拿到 rootd 令牌或 root 凭据。"
                + "授权按调用 UID 与签名记录，默认拒绝；策略可保留，但临时 Root 本身重启失效。",
                12, MUTED, false, false);
        note.setPadding(0, dp(8), 0, 0);
        card.addView(note, new LinearLayout.LayoutParams(-1, -2));
        root.addView(card, new LinearLayout.LayoutParams(-1, -2));

        Button refresh = button("刷新申请与 Root 状态", Color.rgb(42, 56, 70), TEXT);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(10);
        root.addView(refresh, rlp);
        refresh.setOnClickListener(v -> refresh());

        records = new LinearLayout(this);
        records.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.topMargin = dp(6);
        root.addView(records, llp);
        refresh();
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        if (records != null) refresh();
    }

    private void refresh() {
        SharedPreferences p = getSharedPreferences("p780_wireless", Context.MODE_PRIVATE);
        final String token = p.getString("root_token", "");
        new Thread(() -> {
            String msg;
            try {
                RootSession.Status s = RootSession.status(token);
                msg = s.isFullRoot()
                        ? "临时 Root 已激活 · rootd PID " + s.pid + " · Seccomp " + s.seccomp
                        : "rootd 未激活 · 请返回主界面获取临时 Root";
            } catch (Exception e) {
                msg = "临时 Root 未激活 · 授权仍可编辑，但命令会返回 ROOT_INACTIVE";
            }
            final String status = msg;
            main.post(() -> { rootStatus.setText(status); renderRecords(); });
        }, "p780-grants-refresh").start();
    }

    private void renderRecords() {
        records.removeAllViews();
        java.util.ArrayList<RootGrantStore.Record> list = RootGrantStore.all(this);
        if (list.isEmpty()) {
        TextView empty = text("还没有 App 申请 root 权限。\n调用 RootBroker 或临时 su 的 App 会出现在这里。",
                    13, MUTED, false, false);
            empty.setPadding(dp(4), dp(14), dp(4), dp(8));
            records.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        for (RootGrantStore.Record r : list) records.addView(buildRecord(r));
    }

    private LinearLayout buildRecord(RootGrantStore.Record r) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(15), dp(12), dp(15), dp(14));
        box.setBackground(rounded(CARD, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        box.setLayoutParams(lp);

        TextView who = text(r.packageName + " · uid " + r.uid, 16, TEXT, true, false);
        box.addView(who, new LinearLayout.LayoutParams(-1, -2));
        int color = r.state == RootBrokerProtocol.STATE_GRANTED ? GREEN
                : r.state == RootBrokerProtocol.STATE_PENDING ? AMBER : RED;
        TextView state = text(RootGrantStore.stateLabel(r.state) + " · " + RootGrantStore.formatTime(r.updatedAt),
                13, color, true, false);
        state.setPadding(0, dp(4), 0, 0);
        box.addView(state, new LinearLayout.LayoutParams(-1, -2));
        String sig = r.signerSha256;
        if (sig.length() > 24) sig = sig.substring(0, 24) + "…";
        TextView detail = text("签名 SHA-256: " + (sig.isEmpty() ? "-" : sig), 11, MUTED, false, true);
        detail.setPadding(0, dp(4), 0, dp(4));
        box.addView(detail, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button allow = button("允许 root 权限", GREEN, Color.rgb(4, 30, 18));
        Button deny = button(r.state == RootBrokerProtocol.STATE_GRANTED ? "撤销授权" : "拒绝", Color.rgb(68, 35, 39), RED);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f);
        a.rightMargin = dp(8);
        row.addView(allow, a);
        row.addView(deny, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(8);
        box.addView(row, rowLp);
        allow.setOnClickListener(v -> {
            RootGrantStore.Record latest = RootGrantStore.get(this, r.uid);
            latest.state = RootBrokerProtocol.STATE_GRANTED;
            RootGrantStore.put(this, latest);
            renderRecords();
        });
        deny.setOnClickListener(v -> {
            RootGrantStore.Record latest = RootGrantStore.get(this, r.uid);
            latest.state = RootBrokerProtocol.STATE_DENIED;
            RootGrantStore.put(this, latest);
            renderRecords();
        });
        return box;
    }
}
