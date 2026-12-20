package com.p780.wirelessprobe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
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
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(colors.background);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(28));
        scroll.addView(root, new ScrollView.LayoutParams(-1,-2));
        label(root, "显示与隐私", 26, true);
        label(root, editable ? "下方示例即时预览。保存后应用，返回或取消会放弃修改。"
                : "设置来自更高版本。当前仅预览默认值，原设置不会被覆盖。", 14, false);

        LinearLayout display = card(root);
        label(display, "外观", 17, true);
        themes = new RadioGroup(this);
        themes.setOrientation(RadioGroup.VERTICAL);
        for (String name : new String[]{"跟随系统", "浅色", "深色"}) {
            RadioButton radio = new RadioButton(this);
            radio.setId(View.generateViewId());
            radio.setSaveEnabled(false);
            radio.setText(name);
            radio.setTextColor(colors.text);
            radio.setMinHeight(dp(48));
            radio.setEnabled(editable);
            themes.addView(radio, new RadioGroup.LayoutParams(-1, -2));
        }
        add(display, themes, 2);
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
        add(display, follow, 10);
        label(display, "上滑阅读时暂停跟随，回到底部后恢复。关闭后不自动滚动。", 13, false);
        baseline = saved;
        DisplayPreferences draft = saved;
        if (editable && state != null && state.containsKey("draftMode")) {
            baseline = restore(state, "baseline", saved);
            draft = restore(state, "draft", saved);
        }
        showDraft(draft);
        themes.setOnCheckedChangeListener((group, id) -> preview());
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) { preview(); }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        if (editable) {
            action(root, "保存并返回", true, v -> {
                if (StudioDisplay.save(this, baseline, draft())) {
                    finish();
                    return;
                }
                new AlertDialog.Builder(this)
                        .setTitle("设置已更新")
                        .setMessage("其他页面或新版本已经修改设置。未覆盖现有值，请返回后重新打开设置。")
                        .setPositiveButton("返回", (dialog, which) -> finish()).show();
            });
            action(root, "恢复默认值", false, v -> new AlertDialog.Builder(this)
                    .setTitle("恢复显示默认值？")
                    .setMessage("跟随系统、13 sp、自动跟随输出。保存后才会生效。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复预览", (dialog, which) -> showDraft(DisplayPreferences.defaults()))
                    .show());
        }
        action(root, editable ? "取消修改" : "返回", false, v -> finish());
        LinearLayout diagnostics = card(root);
        label(diagnostics, "本地诊断", 17, true);
        label(diagnostics, "仅显示版本代码、Android API 和当前生效的显示设置。不会读取终端内容、写入文件或发送数据。", 14, false);
        action(diagnostics, "预览诊断摘要", false, v -> showDiagnostics());
        setContentView(scroll);
        if (state != null) scroll.post(() -> scroll.scrollTo(0, state.getInt("scrollY")));
    }

    private DisplayPreferences draft() {
        int index = themes.indexOfChild(themes.findViewById(themes.getCheckedRadioButtonId()));
        return DisplayPreferences.of(DisplayPreferences.Theme.values()[Math.max(0, index)],
                size.getProgress() + 12, follow.isChecked());
    }

    private void showDraft(DisplayPreferences value) {
        themes.check(themes.getChildAt(value.theme.ordinal()).getId());
        size.setProgress(value.textSp - 12);
        follow.setChecked(value.followOutput);
        preview();
    }

    private void preview() {
        DisplayPreferences value = draft();
        StudioPalette palette = StudioDisplay.palette(this, value);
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
