package com.p780.wirelessprobe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.net.LocalSocket;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** In-app interactive root terminal. Uses the authenticated rootd SHELL directly. */
public final class RootTerminalActivity extends Activity {
    private StudioPalette colors;
    private DisplayPreferences display;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private volatile DisplayTranscript transcript = new DisplayTranscript();
    private volatile boolean destroyed;
    private volatile long displayId;
    private TextView status, output;
    private EditText input;
    private ScrollView scroll;
    private LocalSocket shell;
    private OutputStream shellOut;
    private volatile boolean open=false;

    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private static final String NOTICE = "退出终端不会恢复系统权限。请勿分享敏感输出。";

    private Button icon(String glyph, String label) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(glyph);
        button.setTextSize(21);
        button.setTextColor(colors.text);
        button.setContentDescription(label);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setPadding(0, 0, 0, 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(48));
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), -2));
        return button;
    }

    private LinearLayout sessionBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBaselineAligned(false);
        bar.setBackgroundColor(colors.background);
        Button back = icon("←", "返回首页，不代表系统权限已恢复");
        back.setOnClickListener(v -> finish());
        bar.addView(back);

        status = new TextView(this);
        status.setTextColor(colors.warning);
        status.setTextSize(13);
        status.setTypeface(Typeface.MONOSPACE);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setMinHeight(dp(48));
        status.setSingleLine();
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("终端状态").setMessage(status.getText() + "\n\n" + NOTICE)
                .setPositiveButton("关闭", null).show());
        bar.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        Button more = icon("⋮", "终端菜单");
        more.setOnClickListener(this::showMenu);
        bar.addView(more);
        return bar;
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("复制全部输出").setOnMenuItemClickListener(item -> {
            confirmCopy();
            return true;
        });
        menu.getMenu().add("清屏").setOnMenuItemClickListener(item -> {
            new AlertDialog.Builder(this)
                .setTitle("清空屏幕上的输出？")
                .setMessage("已显示的内容无法撤销。清屏不会结束后台任务。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清屏", (dialog, which) -> resetDisplay()).show();
            return true;
        });
        menu.getMenu().add("重连").setOnMenuItemClickListener(item -> {
            closeShell();
            connect();
            return true;
        });
        menu.getMenu().add("请求退出").setOnMenuItemClickListener(item -> {
            new AlertDialog.Builder(this)
                .setTitle("请求退出当前终端？")
                .setMessage("该请求不会恢复系统权限，也不能确认后台任务是否已经停止。")
                .setNegativeButton("取消", null)
                .setPositiveButton("请求退出", (dialog, which) -> send("exit")).show();
            return true;
        });
        menu.show();
    }

    private void confirmCopy() {
        final String snapshot = output.getText().toString();
        new AlertDialog.Builder(this)
                .setTitle("复制全部输出到系统剪贴板？")
                .setMessage("内容可能包含设备标识或凭据。其他应用可能读取系统剪贴板。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认复制", (dialog, which) -> {
                    ClipboardManager cm = getSystemService(ClipboardManager.class);
                    cm.setPrimaryClip(ClipData.newPlainText("Terminal", snapshot));
                    android.widget.Toast.makeText(this, "已复制确认前的全部输出",
                            android.widget.Toast.LENGTH_SHORT).show();
                }).show();
    }

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        display = StudioDisplay.read(this);
        colors = StudioDisplay.apply(this, display);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.inset);
        root.addView(sessionBar(), new LinearLayout.LayoutParams(-1, -2));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addOnLayoutChangeListener((v, l, t, r, btm, oldL, oldT, oldR, oldB) -> {
            int oldHeight = oldB - oldT;
            if (oldHeight <= 0 || btm - t >= oldHeight) return;
            int oldBottom = scroll.getScrollY() + oldHeight - scroll.getPaddingBottom();
            if (display.shouldFollow(output.getBottom() <= oldBottom)) {
                scroll.removeCallbacks(followBottom);
                scroll.post(followBottom);
            }
        });
        scroll.setOnTouchListener((v, event) -> {
            scroll.removeCallbacks(followBottom);
            return false;
        });
        output = new TextView(this);
        output.setTextColor(colors.text);
        output.setTextSize(display.textSp);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextIsSelectable(false);
        output.setPadding(dp(12), dp(8), dp(12), dp(8));
        output.setLineSpacing(0, 1.08f);
        scroll.addView(output, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout entry = new LinearLayout(this);
        entry.setGravity(Gravity.CENTER_VERTICAL);
        entry.setBaselineAligned(false);
        entry.setBackgroundColor(colors.surface);
        entry.setPadding(dp(12), 0, 0, 0);
        TextView prompt = new TextView(this);
        prompt.setText("#");
        prompt.setTextColor(colors.accent);
        prompt.setTextSize(display.textSp);
        prompt.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        prompt.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        entry.addView(prompt);

        input = new EditText(this);
        input.setHint("输入命令");
        input.setHintTextColor(colors.muted);
        input.setTextColor(colors.text);
        input.setTextSize(display.textSp);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setTypeface(Typeface.MONOSPACE);
        input.setBackground(null);
        input.setMinHeight(dp(48));
        input.setPadding(dp(8), dp(4), 0, dp(4));
        input.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        entry.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));
        Button run = icon("↵", "运行");
        run.setTextColor(colors.accent);
        entry.addView(run);
        root.addView(entry, new LinearLayout.LayoutParams(-1, -2));
        run.setOnClickListener(v->submit(input.getText().toString(),true));input.setOnEditorActionListener((v,a,event)->{if(a==EditorInfo.IME_ACTION_SEND||a==EditorInfo.IME_ACTION_DONE){submit(input.getText().toString(),true);return true;}return false;});
        setContentView(root);
        connect();
    }

    private final Runnable followBottom = () -> {
        if (!destroyed) scroll.scrollTo(0, output.getBottom());
    };

    private void resetDisplay() {
        transcript.dispose();
        scroll.removeCallbacks(followBottom);
        DisplayTranscript fresh = new DisplayTranscript();
        output.setText(fresh.takeSnapshot());
        transcript = fresh;
    }

    private void append(DisplayTranscript page, String part) {
        if (!page.append(part)) return;
        main.postDelayed(() -> {
            if (destroyed || page != transcript) return;
            String snapshot = page.takeSnapshot();
            if (snapshot == null) return;
            boolean follow = display.shouldFollow(!scroll.canScrollVertically(1));
            output.setText(snapshot);
            scroll.removeCallbacks(followBottom);
            if (follow) scroll.post(followBottom);
        }, 50);
    }

    private void append(String part) { append(transcript, part); }

    private void setStatus(long id, String message, int color) {
        main.post(() -> {
            if (destroyed || id != displayId) return;
            status.setText(message);
            status.setTextColor(color);
        });
    }

    private void toast(String message) {
        main.post(() -> {
            if (!destroyed) {
                status.setText("● " + message);
                status.setTextColor(colors.error);
            }
        });
    }

    private void connect(){
        final long id = ++displayId;
        resetDisplay();
        final DisplayTranscript initial = transcript;
        append(initial, NOTICE + "\n");
        final String token=getSharedPreferences("p780_wireless",MODE_PRIVATE).getString("root_token","");
        setStatus(id, "● 正在连接 root shell…",colors.warning);
        io.execute(()->{
            try{
                RootSession.Status st=RootSession.status(token);if(!st.isFullRoot())throw new Exception("临时 Root 未激活或已随重启失效");
                LocalSocket s=RootSession.openShell(token);InputStream in=s.getInputStream();OutputStream out=s.getOutputStream();
                synchronized(this){shell=s;shellOut=out;open=true;}
                append(initial, "已连接 · PID " + st.pid + "\n\n");
                main.post(() -> { if (!destroyed && initial == transcript) input.requestFocus(); });
                setStatus(id, "● 已连接 · uid=0(root) · "+st.context+" · PID "+st.pid,colors.success);
                new Thread(()->{
                    try{
                        DisplayTranscript.readText(in, part -> {
                            DisplayTranscript page = transcript;
                            if (!destroyed && id == displayId) append(page, part);
                        });
                        DisplayTranscript page = transcript;
                        if (!destroyed && id == displayId && open) {
                            open = false;
                            setStatus(id, "● 终端已结束", colors.muted);
                            append(page, "\n[终端已结束]\n");
                        }
                    }catch(Throwable e){if (id != displayId || destroyed) return; open=false;setStatus(id, "● root shell 读取结束 · "+e.getMessage(),colors.muted);}
                },"P780TerminalReader").start();
            }catch(Throwable e){if (id != displayId || destroyed) return; open=false;setStatus(id, "● 无法连接 root 终端 · "+e.getMessage(),colors.error);}
        });
    }

    private void submit(String raw,boolean echo){
        if(!open||shellOut==null){toast("root shell 未连接，请先重连");return;}
        final String cmd=raw==null?"":raw.replace("\r","").replace("\n"," ").trim();if(cmd.isEmpty())return;
        if(echo)append("root@p780 # "+cmd+"\n");
        input.setText("");
        io.execute(()->{try{synchronized(this){if(shellOut==null)return;shellOut.write((cmd+"\n").getBytes(StandardCharsets.UTF_8));shellOut.flush();}}catch(Throwable e){open=false;toast("发送失败："+e.getMessage());}});
    }
    private void send(String cmd){submit(cmd,true);}
    private void closeShell(){open=false;synchronized(this){try{if(shell!=null)shell.close();}catch(Throwable ignored){}shell=null;shellOut=null;}}
    @Override protected void onDestroy() {
        destroyed = true;
        displayId++;
        transcript.dispose();
        main.removeCallbacksAndMessages(null);
        scroll.removeCallbacks(followBottom);
        closeShell();
        io.shutdownNow();
        super.onDestroy();
    }
}
