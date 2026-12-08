package top.dcmqht.elevate.standard;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import static top.dcmqht.elevate.standard.ElevateUi.*;

/** Ordinary Android framework entry point for the standalone Standard edition. */
public final class MainActivity extends Activity {
    private final String[] titles = {"设备", "存储", "应用"};
    private final View[] pages = new View[titles.length];
    private final Button[] tabs = new Button[titles.length];
    private ElevateUi ui;
    private InstalledAppsPage apps;
    private LinearLayout storage;
    private int selected;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new ElevateUi(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setFocusableInTouchMode(true);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }

        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1));
        LinearLayout device = column();
        pages[0] = scroll(device);
        buildDevice(device);
        storage = column();
        pages[1] = scroll(storage);
        pages[2] = apps = new InstalledAppsPage(this, ui, state);
        for (View page : pages) content.addView(page);

        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(C_CARD);
        nav.setPadding(ui.dp(6), ui.dp(4), ui.dp(6), ui.dp(4));
        for (int i = 0; i < titles.length; i++) {
            final int index = i;
            Button tab = ui.button(titles[i]);
            tab.setOnClickListener(v -> select(index));
            tabs[i] = tab;
            nav.addView(tab, new LinearLayout.LayoutParams(0, WRAP, 1));
        }
        root.addView(nav);
        setContentView(root);
        int initial = state == null ? 0 : state.getInt("standard.tab");
        select(initial >= 0 && initial < titles.length ? initial : 0);
    }

    @Override protected void onResume() {
        super.onResume();
        updateCurrentPage();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("standard.tab", selected);
        apps.save(state);
    }

    @Override protected void onDestroy() {
        apps.close();
        super.onDestroy();
    }

    private void select(int index) {
        if (selected != index && getCurrentFocus() != null) {
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        }
        selected = index;
        for (int i = 0; i < titles.length; i++) {
            pages[i].setVisibility(i == selected ? View.VISIBLE : View.GONE);
            ui.markTab(tabs[i], i == selected);
        }
        updateCurrentPage();
    }

    private void updateCurrentPage() {
        if (selected == 1) refreshStorage();
        if (selected == 2) apps.shown();
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(20));
        return box;
    }

    private ScrollView scroll(LinearLayout column) {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(column);
        return scroll;
    }

    private LinearLayout.LayoutParams below(int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = ui.dp(margin);
        return lp;
    }

    private void buildDevice(LinearLayout device) {
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        decorative(icon);
        LinearLayout.LayoutParams square = new LinearLayout.LayoutParams(ui.dp(46), ui.dp(46));
        square.setMarginEnd(ui.dp(12));
        head.addView(icon, square);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(ui.heading(getString(R.string.app_name)));
        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            version = "";
        }
        titles.addView(ui.text("Standard · " + value(version), C_DIM, 14, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, WRAP, 1));
        device.addView(head);
        LinearLayout system = card(device, "本机信息");
        fact(system, "制造商", Build.MANUFACTURER);
        fact(system, "型号", Build.MODEL);
        fact(system, "Android", value(Build.VERSION.RELEASE) + "（API " + Build.VERSION.SDK_INT + "）");
        fact(system, "安全补丁", Build.VERSION.SECURITY_PATCH);
        fact(system, "系统版本", Build.DISPLAY);
        fact(system, "内核版本", System.getProperty("os.version"));
        fact(system, "处理器架构", android.text.TextUtils.join(" / ", Build.SUPPORTED_ABIS));
        Button settings = ui.button("系统设备信息");
        settings.setOnClickListener(v -> openSettings(Settings.ACTION_DEVICE_INFO_SETTINGS));
        device.addView(settings, below(12));
    }

    private LinearLayout card(LinearLayout parent, String name) {
        LinearLayout card = ui.card();
        TextView heading = ui.text(name, C_TEXT, 17, true);
        heading.setAccessibilityHeading(true);
        card.addView(heading);
        parent.addView(card, below(16));
        return card;
    }

    private void fact(LinearLayout card, String label, String data) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.TOP);
        TextView key = ui.text(label, C_DIM, 14, false);
        TextView reading = ui.text(value(data), C_TEXT, 15, false);
        reading.setTextIsSelectable(true);
        if (getResources().getConfiguration().fontScale > 1.3f
                && getResources().getConfiguration().screenWidthDp < 400) {
            row.setOrientation(LinearLayout.VERTICAL);
            row.addView(key);
            row.addView(reading);
        } else {
            row.addView(key, new LinearLayout.LayoutParams(ui.dp(92), WRAP));
            row.addView(reading, new LinearLayout.LayoutParams(0, WRAP, 1));
        }
        card.addView(row, below(8));
    }

    private String value(String data) {
        return data == null || data.trim().isEmpty() ? "系统未提供" : data;
    }

    private void refreshStorage() {
        storage.removeAllViews();
        storage.addView(ui.heading("存储"));
        LinearLayout disk = card(storage, "内部数据分区");
        try {
            StatFs stats = new StatFs(getFilesDir().getPath());
            long total = stats.getTotalBytes();
            long free = stats.getFreeBytes();
            long available = stats.getAvailableBytes();
            if (total <= 0 || free > total || available > free) throw new IllegalArgumentException();
            long used = total - free;
            int percent = (int) Math.round(100.0 * used / total);
            ProgressBar meter = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            meter.setMax(100);
            meter.setProgress(percent);
            meter.setContentDescription("已使用 " + percent + "%");
            disk.addView(meter, below(10));
            fact(disk, "总容量", formatSize(total));
            fact(disk, "已使用", formatSize(used) + "（" + percent + "%）");
            fact(disk, "应用可用", formatSize(available));
            fact(disk, "系统保留", formatSize(free - available));
        } catch (IllegalArgumentException e) {
            disk.addView(ui.text("系统暂未提供存储容量", C_DIM, 15, false), below(8));
        }
        Button details = ui.button("系统存储设置");
        details.setOnClickListener(v -> openSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
        storage.addView(details, below(12));
    }

    private String formatSize(long bytes) {
        return Formatter.formatFileSize(this, bytes);
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "系统未提供此设置入口", Toast.LENGTH_SHORT).show();
        }
    }
}
