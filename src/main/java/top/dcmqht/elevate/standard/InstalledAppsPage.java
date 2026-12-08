package top.dcmqht.elevate.standard;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.app.usage.StorageStatsManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static top.dcmqht.elevate.standard.ElevateUi.*;

/** Installed applications, backed by Android services for the current user. */
final class InstalledAppsPage extends LinearLayout {
    private final Activity host;
    private final ElevateUi ui;
    private final PackageManager packages;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService catalogWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService rowWorker = Executors.newFixedThreadPool(2);
    private final LruCache<String, Metadata> metadata = new LruCache<>(96);
    private final Rows rows = new Rows();
    private final EditText search;
    private final ListView list;
    private final Button refresh;
    private final TextView count, empty;
    private final RadioButton[] choices = new RadioButton[3];
    private List<AppCatalog.Entry> all = Collections.emptyList(), visible = Collections.emptyList();
    private AlertDialog detailsDialog;
    private int filter, generation, restorePosition, restoreOffset;
    private boolean started, loading, readFailed, usageAccess, refreshOnReturn, closed;

    InstalledAppsPage(Activity host, ElevateUi ui, Bundle state) {
        super(host);
        this.host = host;
        this.ui = ui;
        packages = host.getPackageManager();
        setOrientation(VERTICAL);
        setPadding(ui.dp(20), ui.dp(16), ui.dp(20), 0);
        setFocusableInTouchMode(true);

        LinearLayout header = new LinearLayout(host);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(ui.heading("应用"), new LayoutParams(0, WRAP, 1));
        refresh = ui.button("刷新");
        refresh.setContentDescription("刷新应用列表");
        refresh.setOnClickListener(v -> reload());
        header.addView(refresh, new LayoutParams(WRAP, WRAP));
        addView(header);

        search = new EditText(host);
        search.setSingleLine(true);
        search.setHint("搜索应用名称或包名");
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextSize(16);
        search.setTextColor(C_TEXT);
        search.setHintTextColor(C_DIM);
        search.setMinHeight(ui.dp(48));
        search.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        search.setBackground(ui.control(C_CARD));
        addView(search, spaced(8));

        RadioGroup filters = new RadioGroup(host);
        filters.setOrientation(HORIZONTAL);
        String[] names = {"全部", "用户应用", "系统应用"};
        filter = state == null ? AppCatalog.ALL : state.getInt("apps.filter");
        if (filter < 0 || filter >= names.length) filter = AppCatalog.ALL;
        for (int i = 0; i < names.length; i++) {
            RadioButton button = new RadioButton(host);
            button.setId(View.generateViewId());
            button.setText(names[i]);
            button.setButtonDrawable((Drawable) null);
            button.setTextSize(14);
            button.setGravity(Gravity.CENTER);
            button.setMinHeight(ui.dp(48));
            button.setPadding(ui.dp(2), ui.dp(4), ui.dp(2), ui.dp(4));
            RadioGroup.LayoutParams lp = new RadioGroup.LayoutParams(0, WRAP, 1);
            if (i > 0) lp.setMarginStart(ui.dp(4));
            filters.addView(button, lp);
            choices[i] = button;
        }
        filters.check(choices[filter].getId());
        styleChoices();
        addView(filters, spaced(8));

        count = ui.text("", C_DIM, 13, false);
        count.setPadding(0, ui.dp(4), 0, ui.dp(4));
        addView(count);
        FrameLayout results = new FrameLayout(host);
        list = new ListView(host);
        list.setDivider(null);
        list.setAdapter(rows);
        empty = ui.text("", C_DIM, 15, false);
        empty.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        empty.setGravity(Gravity.CENTER);
        results.addView(list, new FrameLayout.LayoutParams(MATCH, MATCH));
        results.addView(empty, new FrameLayout.LayoutParams(MATCH, MATCH));
        list.setEmptyView(empty);
        addView(results, new LayoutParams(MATCH, 0, 1));

        if (state != null) {
            search.setText(state.getString("apps.query", ""));
            search.setSelection(search.length());
            restorePosition = state.getInt("apps.position");
            restoreOffset = state.getInt("apps.offset");
        }
        filters.setOnCheckedChangeListener((group, id) -> {
            for (int i = 0; i < choices.length; i++) {
                if (choices[i].getId() == id) filter = i;
            }
            styleChoices();
            refilter(true);
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                refilter(true);
            }
            public void afterTextChanged(Editable s) {}
        });
        list.setOnItemClickListener((parent, view, position, id) ->
                showDetails(rows.getItem(position)));
    }

    private LayoutParams spaced(int topDp) {
        LayoutParams lp = new LayoutParams(MATCH, WRAP);
        lp.topMargin = ui.dp(topDp);
        return lp;
    }

    private void styleChoices() {
        for (int i = 0; i < choices.length; i++) {
            boolean on = i == filter;
            choices[i].setTextColor(on ? C_ACCENT : C_DIM);
            choices[i].setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
            choices[i].setBackground(ui.control(on ? C_CARD2 : C_CARD));
        }
    }

    void save(Bundle out) {
        out.putString("apps.query", search.getText().toString());
        out.putInt("apps.filter", filter);
        View first = list.getChildAt(0);
        out.putInt("apps.position", first == null ? restorePosition : list.getFirstVisiblePosition());
        out.putInt("apps.offset", first == null ? restoreOffset : first.getTop());
    }

    void shown() {
        if (!started || refreshOnReturn || usageAccess != hasUsageAccess()) reload();
    }

    void close() {
        closed = true;
        if (detailsDialog != null) detailsDialog.dismiss();
        generation++;
        catalogWorker.shutdownNow();
        rowWorker.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    @SuppressWarnings("deprecation")
    private boolean hasUsageAccess() {
        AppOpsManager ops = host.getSystemService(AppOpsManager.class);
        if (ops == null) return false;
        int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), host.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED || (mode == AppOpsManager.MODE_DEFAULT
                && host.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS)
                        == PackageManager.PERMISSION_GRANTED);
    }

    private void reload() {
        if (closed) return;
        int request = ++generation;
        started = loading = true;
        readFailed = refreshOnReturn = false;
        usageAccess = hasUsageAccess();
        metadata.evictAll();
        refresh.setEnabled(false);
        refilter(false);
        catalogWorker.execute(() -> {
            List<AppCatalog.Entry> result;
            try {
                result = readPackages();
            } catch (RuntimeException e) {
                main.post(() -> finishLoad(request, null));
                return;
            }
            main.post(() -> finishLoad(request, result));
        });
    }

    private List<AppCatalog.Entry> readPackages() {
        List<AppCatalog.Entry> entries = new ArrayList<>();
        for (ApplicationInfo info : packages.getInstalledApplications(0)) {
            String name = info.packageName;
            try {
                CharSequence label = info.loadLabel(packages);
                if (label != null && label.length() > 0) name = label.toString();
            } catch (RuntimeException ignored) {
                // Its resources may disappear while an app is being updated.
            }
            boolean system = (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            entries.add(new AppCatalog.Entry(info.packageName, name, system,
                    info.storageUuid == null ? StorageManager.UUID_DEFAULT : info.storageUuid));
        }
        AppCatalog.sort(entries);
        return entries;
    }

    private void finishLoad(int request, List<AppCatalog.Entry> result) {
        if (closed || generation != request) return;
        loading = false;
        readFailed = result == null;
        if (!readFailed) all = result;
        refresh.setEnabled(true);
        refilter(false);
        if (!visible.isEmpty() && (restorePosition != 0 || restoreOffset != 0)) {
            list.setSelectionFromTop(Math.min(restorePosition, visible.size() - 1), restoreOffset);
            restorePosition = restoreOffset = 0;
        }
    }

    private void refilter(boolean resetScroll) {
        visible = AppCatalog.filter(all, filter, search.getText().toString());
        String hint = loading ? "正在读取应用列表…" : "显示 " + visible.size() + " / " + all.size() + " 个应用";
        if (readFailed) hint = all.isEmpty() ? "读取应用列表失败" : "刷新失败，显示上次结果";
        count.setText(hint);
        empty.setText(loading ? "" : readFailed ? "请点「刷新」重试" : all.isEmpty()
                ? "系统未返回可见应用" : "没有匹配的应用，试试其他名称、包名或筛选条件。");
        rows.notifyDataSetChanged();
        if (resetScroll) {
            restorePosition = restoreOffset = 0;
            list.setSelection(0);
        }
    }

    private static final class Metadata {
        final Drawable.ConstantState icon;
        final Long dataBytes;
        Metadata(Drawable.ConstantState icon, Long dataBytes) {
            this.icon = icon;
            this.dataBytes = dataBytes;
        }
    }

    private Metadata readMetadata(AppCatalog.Entry entry, boolean canReadSize) {
        Drawable.ConstantState icon = null;
        try {
            Drawable drawable = packages.getApplicationIcon(entry.pkg);
            if (drawable != null) icon = drawable.getConstantState();
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            // The row still identifies an uninstalled or updating package by name.
        }
        Long bytes = null;
        if (canReadSize && !Thread.currentThread().isInterrupted()) {
            try {
                StorageStatsManager storage = host.getSystemService(StorageStatsManager.class);
                if (storage != null) {
                    bytes = storage.queryStatsForPackage(entry.storageVolume, entry.pkg,
                            Process.myUserHandle()).getDataBytes();
                }
            } catch (IOException | PackageManager.NameNotFoundException | RuntimeException ignored) {
                // Storage may be offline or usage access may have been revoked.
            }
        }
        return new Metadata(icon, bytes);
    }

    private final class Row extends LinearLayout {
        final ImageView icon;
        final TextView name, pkg, details;
        AppCatalog.Entry entry;
        Future<?> pending;
        int revision = -1;

        Row() {
            super(host);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(0, ui.dp(6), 0, ui.dp(6));
            setMinimumHeight(ui.dp(68));
            icon = new ImageView(host);
            decorative(icon);
            addView(icon, new LayoutParams(ui.dp(40), ui.dp(40)));
            LinearLayout labels = new LinearLayout(host);
            labels.setOrientation(VERTICAL);
            labels.setPadding(ui.dp(12), 0, 0, 0);
            name = ui.text("", C_TEXT, 16, true);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            pkg = ui.text("", C_DIM, 13, false);
            pkg.setSingleLine(true);
            pkg.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            details = ui.text("", C_DIM, 13, false);
            labels.addView(name);
            labels.addView(pkg);
            labels.addView(details);
            addView(labels, new LayoutParams(0, WRAP, 1));
        }

        void bind(AppCatalog.Entry item) {
            if (entry == item && revision == generation) return;
            if (pending != null) pending.cancel(false);
            entry = item;
            revision = generation;
            name.setText(item.label);
            pkg.setText(item.pkg);
            Metadata cached = metadata.get(item.pkg);
            render(cached);
            if (cached != null || closed) return;
            final int request = generation;
            final boolean canRead = usageAccess || item.pkg.equals(host.getPackageName());
            pending = rowWorker.submit(() -> {
                Metadata data = readMetadata(item, canRead);
                main.post(() -> {
                    if (closed || request != generation) return;
                    metadata.put(item.pkg, data);
                    if (entry == item && revision == request) render(data);
                });
            });
        }

        void render(Metadata data) {
            icon.setImageDrawable(data != null && data.icon != null
                    ? data.icon.newDrawable(getResources()) : packages.getDefaultActivityIcon());
            String kind = entry.system ? "系统应用" : "用户应用";
            details.setText(data == null || data.dataBytes == null ? kind
                    : kind + " · 数据 " + Formatter.formatFileSize(host, data.dataBytes));
        }
    }

    private final class Rows extends BaseAdapter {
        public int getCount() { return visible.size(); }
        public AppCatalog.Entry getItem(int position) { return visible.get(position); }
        public long getItemId(int position) { return position; }
        public View getView(int position, View recycled, ViewGroup parent) {
            Row row = recycled == null ? new Row() : (Row) recycled;
            row.bind(getItem(position));
            return row;
        }
    }

    private void showDetails(AppCatalog.Entry entry) {
        PackageInfo pkg;
        try {
            pkg = packages.getPackageInfo(entry.pkg, 0);
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            Toast.makeText(host, "该应用已移除或不可见", Toast.LENGTH_SHORT).show();
            reload();
            return;
        }
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(VERTICAL);
        box.setBackgroundColor(C_CARD);
        box.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(16));
        TextView info = ui.text(entry.pkg + "\n" + (entry.system ? "系统应用" : "用户应用")
                + " · 目标 SDK " + pkg.applicationInfo.targetSdkVersion
                + "\n版本 " + (pkg.versionName == null ? "未知" : pkg.versionName)
                + " (" + pkg.getLongVersionCode() + ")"
                + "\n安装路径 " + pkg.applicationInfo.sourceDir, C_TEXT, 15, false);
        info.setTextIsSelectable(true);
        info.setLineSpacing(ui.dp(2), 1f);
        box.addView(info);
        boolean canRead = hasUsageAccess() || entry.pkg.equals(host.getPackageName());
        TextView size = ui.text(canRead ? "正在读取数据用量…" : "数据用量可在系统应用信息中查看", C_DIM, 14, false);
        box.addView(size, spaced(8));
        Uri uri = Uri.fromParts("package", entry.pkg, null);
        Intent launch = packages.getLaunchIntentForPackage(entry.pkg);
        if (launch != null) addAction(box, "打开应用", () -> openSystem(launch));
        addAction(box, "系统应用信息与存储", () -> openSystem(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)));
        box.addView(ui.text("清除缓存或数据时，请在系统页面选择「存储」。", C_DIM, 13, false), spaced(4));
        if (!canRead) addAction(box, "管理用量访问权限", this::openUsageSettings);
        if (!entry.system || (pkg.applicationInfo.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) {
            addAction(box, "卸载（系统确认）", () -> openSystem(new Intent(Intent.ACTION_DELETE, uri)));
        }
        ScrollView scroll = new ScrollView(host);
        scroll.addView(box);
        AlertDialog dialog = ui.show(new AlertDialog.Builder(host).setTitle(entry.label).setView(scroll)
                .setNegativeButton("关闭", null));
        detailsDialog = dialog;
        dialog.setOnDismissListener(d -> detailsDialog = null);
        if (canRead) {
            Metadata cached = metadata.get(entry.pkg);
            if (cached != null && cached.dataBytes != null) {
                showSize(size, cached);
            } else {
                Future<?> task = rowWorker.submit(() -> {
                    Metadata data = readMetadata(entry, true);
                    main.post(() -> {
                        if (!closed && dialog.isShowing()) showSize(size, data);
                    });
                });
                dialog.setOnDismissListener(d -> {
                    detailsDialog = null;
                    task.cancel(false);
                });
            }
        }
    }

    private void showSize(TextView view, Metadata data) {
        view.setText(data.dataBytes == null ? "数据用量暂不可用"
                : "数据用量 " + Formatter.formatFileSize(host, data.dataBytes));
    }

    private void addAction(LinearLayout box, String label, Runnable onClick) {
        Button button = ui.button(label);
        button.setOnClickListener(v -> onClick.run());
        box.addView(button, spaced(8));
    }

    private void openUsageSettings() {
        Intent settings = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
        if (Build.VERSION.SDK_INT >= 29) {
            settings.setData(Uri.fromParts("package", host.getPackageName(), null));
            if (settings.resolveActivity(packages) == null) settings.setData(null);
        }
        openSystem(settings);
    }

    private void openSystem(Intent intent) {
        try {
            host.startActivity(intent);
            refreshOnReturn = true;
            if (detailsDialog != null) detailsDialog.dismiss();
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(host, "系统未提供此操作", Toast.LENGTH_SHORT).show();
        }
    }
}
