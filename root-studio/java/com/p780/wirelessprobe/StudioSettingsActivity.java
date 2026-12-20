package com.p780.wirelessprobe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

public final class StudioSettingsActivity extends Activity {
    private StudioPalette colors;
    private DisplayPreferences saved, baseline;
    private ScrollView scroll;
    private TextView sizeLabel, sample;
    private RadioGroup themes;
    private SeekBar size;
    private Switch follow;
    private boolean editable;
    private Button save;
    private TextView changes;
    private boolean binding;

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable panel(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(16));
        return shape;
    }

    private void add(LinearLayout parent, View view, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(gap);
        parent.addView(view, lp);
    }

    private TextView label(LinearLayout parent, String message, int sp, boolean heading) {
        TextView view = new TextView(this);
        view.setText(message);
        view.setTextColor(heading ? colors.text : colors.muted);
        view.setTextSize(sp);
        view.setLineSpacing(dp(2), 1.08f);
        if (heading) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
            view.setAccessibilityHeading(true);
        }
        add(parent, view, 8);
        return view;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(16), dp(8), dp(16), dp(16));
        group.setBackground(panel(colors.surface));
        add(parent, group, 16);
        return group;
    }

    private Button action(LinearLayout parent, String title, boolean primary, View.OnClickListener tap) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setMinHeight(dp(50));
        button.setElevation(0);
        button.setStateListAnimator(null);
        button.setTextColor(primary ? colors.onAccent : colors.text);
        button.setBackgroundTintList(ColorStateList.valueOf(primary ? colors.accent : colors.button));
        button.setOnClickListener(tap);
        add(parent, button, 10);
        return button;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        saved = StudioDisplay.read(this);
        editable = StudioDisplay.editable(this);
        colors = StudioDisplay.apply(this, saved);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(colors.background);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(6), dp(10), dp(6));
        bar.setBackgroundColor(colors.surface);
        page.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        Button back = barButton("返回");
        back.setOnClickListener(v -> onBackPressed());
        bar.addView(back, new LinearLayout.LayoutParams(-2,-2));
        TextView heading = new TextView(this);
        heading.setText("设置");
        heading.setTextSize(19);
        heading.setTextColor(colors.text);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setAccessibilityHeading(true);
        heading.setGravity(Gravity.CENTER);
        bar.addView(heading, new LinearLayout.LayoutParams(0,-2,1));
        save = barButton("保存");
        save.setOnClickListener(v -> saveAndClose());
        save.setVisibility(editable ? View.VISIBLE : View.INVISIBLE);
        bar.addView(save, new LinearLayout.LayoutParams(-2,-2));

        scroll = new ScrollView(this);
        page.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(6), dp(16), dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(-1,-2));
        changes = label(root, "", 13, false);
        changes.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        LinearLayout display = card(root);
        label(display, "外观", 17, true);
        boolean horizontal = SettingsLayout.horizontalThemes(
                getResources().getConfiguration().screenWidthDp,
                getResources().getConfiguration().fontScale);
        themes = new RadioGroup(this);
        themes.setOrientation(horizontal ? RadioGroup.HORIZONTAL : RadioGroup.VERTICAL);
        for (String name : new String[]{"跟随系统", "浅色", "深色"}) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId());
            radio.setSaveEnabled(false);
            radio.setText(name);
            radio.setTextSize(14);
            radio.setButtonDrawable((android.graphics.drawable.Drawable) null);
            radio.setPadding(dp(6),dp(8),dp(6),dp(8));
            radio.setGravity(Gravity.CENTER);
            radio.setMinWidth(0);
            radio.setMinimumWidth(0);
            radio.setMinHeight(dp(48));
            radio.setEnabled(editable);
            RadioGroup.LayoutParams lp = horizontal ? new RadioGroup.LayoutParams(0,-2,1)
                    : new RadioGroup.LayoutParams(-1,-2);
            if (themes.getChildCount() != 0) {
                if (horizontal) lp.setMarginStart(dp(4)); else lp.topMargin = dp(4);
            }
            themes.addView(radio,lp);
        }
        add(display, themes, 12);
        sizeLabel = label(display, "", 16, true);
        size = new SeekBar(this);
        size.setMax(12);
        size.setMinimumHeight(dp(48));
        size.setContentDescription("输出字号");
        size.setEnabled(editable);
        add(display, size, 4);
        sample = label(display, "显示预览  Aa  0123\n中文与符号  ·  ✓", 13, false);
        sample.setTypeface(Typeface.MONOSPACE);
        sample.setPadding(dp(14),dp(15),dp(14),dp(15));
        follow = new Switch(this);
        follow.setText("自动跟随输出");
        follow.setSwitchPadding(dp(12));
        follow.setTextColor(colors.text);
        follow.setMinHeight(dp(48));
        follow.setEnabled(editable);
        LinearLayout reading = card(root);
        add(reading, follow, 0);
        label(reading, "开启后，仅在底部跟随新内容。上滑时暂停。", 13, false);
        baseline = saved;
        DisplayPreferences draft = saved;
        if (editable && state != null && state.containsKey("draftMode")) {
            baseline = restore(state, "baseline", saved);
            draft = restore(state, "draft", saved);
        }
        showDraft(draft);
        follow.setOnCheckedChangeListener((button, checked) -> preview());
        themes.setOnCheckedChangeListener((group, id) -> preview());
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { preview(); }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        LinearLayout diagnostics = card(root);
        label(diagnostics, "隐私与诊断", 17, true);
        label(diagnostics, "只在本机显示版本和已保存的偏好。不含日志、设备标识或凭据。", 14, false);
        action(diagnostics, "查看本地摘要", false, v -> showDiagnostics());
        if (editable) {
            action(root, "恢复显示默认值", false, v -> new AlertDialog.Builder(this)
                    .setTitle("恢复显示默认值？")
                    .setMessage("跟随系统、13 sp、自动跟随输出。点顶部保存后才会生效。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复预览", (dialog, which) -> showDraft(DisplayPreferences.defaults()))
                    .show());
        }
        setContentView(page);
        if (state != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("scrollY")));
    }

    private Button barButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setMinWidth(dp(64));
        button.setMinimumWidth(dp(64));
        button.setMinHeight(dp(48));
        button.setPadding(dp(10), dp(8), dp(10), dp(8));
        button.setTextSize(15);
        button.setTextColor(colors.accent);
        button.setBackgroundTintList(ColorStateList.valueOf(colors.surface));
        button.setStateListAnimator(null);
        return button;
    }

    private void saveAndClose() {
        if (!editable || !SettingsLayout.modified(baseline, draft())) return;
        if (StudioDisplay.save(this, baseline, draft())) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("设置已更新")
                .setMessage("其他页面或新版本已经修改设置。未覆盖现有值，请返回后重新打开设置。")
                .setPositiveButton("返回", (dialog, which) -> finish()).show();
    }

    @Override public void onBackPressed() {
        if (!editable || !SettingsLayout.modified(baseline, draft())) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("放弃未保存的修改？")
                .setMessage("返回后保留原来的设置。")
                .setNegativeButton("继续编辑", null)
                .setPositiveButton("放弃修改", (dialog, which) -> finish()).show();
    }

    private DisplayPreferences draft() {
        int index = themes.indexOfChild(themes.findViewById(themes.getCheckedRadioButtonId()));
        return DisplayPreferences.of(DisplayPreferences.Theme.values()[Math.max(0, index)],
                size.getProgress() + 12, follow.isChecked());
    }

    private void showDraft(DisplayPreferences value) {
        binding = true;
        themes.check(themes.getChildAt(value.theme.ordinal()).getId());
        size.setProgress(value.textSp - 12);
        follow.setChecked(value.followOutput);
        binding = false;
        preview();
    }

    private void preview() {
        if (binding) return;
        DisplayPreferences value = draft();
        StudioPalette palette = StudioDisplay.palette(this, value);
        boolean changed = editable && SettingsLayout.modified(baseline, value);
        save.setEnabled(changed);
        save.setTextColor(changed ? colors.onAccent : colors.muted);
        save.setBackgroundTintList(ColorStateList.valueOf(changed ? colors.accent : colors.button));
        String message = !editable ? "只读模式 · 当前版本无法修改新版偏好"
                : changed ? "正在预览 · 修改尚未保存" : "显示与隐私 · 当前设置";
        if (!message.contentEquals(changes.getText())) changes.setText(message);
        for (int i=0; i<themes.getChildCount(); i++) {
            RadioButton radio = (RadioButton) themes.getChildAt(i);
            boolean selected = i == value.theme.ordinal();
            radio.setTextColor(selected ? colors.onAccent : colors.text);
            radio.setBackground(panel(selected ? colors.accent : colors.button));
            radio.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        sizeLabel.setText("输出字号  " + value.textSp + " sp");
        size.setStateDescription(value.textSp + " sp");
        sample.setTextSize(value.textSp);
        sample.setTextColor(palette.text);
        sample.setBackground(panel(palette.button));
    }

    private void showDiagnostics() {
        int code = 0;
        try {
            code = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (PackageManager.NameNotFoundException ignored) {
            // The preview reports an unknown version without exposing exception text.
        }
        new AlertDialog.Builder(this).setTitle("本地诊断摘要")
                .setMessage(DiagnosticSummary.preview(code, Build.VERSION.SDK_INT, StudioDisplay.read(this)))
                .setPositiveButton("关闭", null).show();
    }

    private static DisplayPreferences restore(Bundle state, String key, DisplayPreferences fallback) {
        return DisplayPreferences.restore(state.getString(key + "Mode"),
                state.getInt(key + "Size", fallback.textSp),
                state.getBoolean(key + "Follow", fallback.followOutput), fallback);
    }

    private static void remember(Bundle state, String key, DisplayPreferences value) {
        state.putString(key + "Mode", value.theme.name());
        state.putInt(key + "Size", value.textSp);
        state.putBoolean(key + "Follow", value.followOutput);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        remember(state, "baseline", baseline);
        remember(state, "draft", draft());
        state.putInt("scrollY", scroll.getScrollY());
        super.onSaveInstanceState(state);
    }
}
