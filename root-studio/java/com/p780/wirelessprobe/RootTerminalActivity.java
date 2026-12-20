package com.p780.wirelessprobe;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import android.widget.HorizontalScrollView;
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
    private GradientDrawable bg(int c,int r){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(r));return g;}

    private Button btn(String label,int color,int textColor){
        Button b=new Button(this);b.setText(label);b.setTextColor(textColor);b.setTextSize(13);b.setAllCaps(false);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));b.setMinHeight(dp(48));b.setPadding(dp(10),0,dp(10),0);return b;
    }

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        display = StudioDisplay.read(this);
        colors = StudioDisplay.apply(this, display);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(colors.background);
        root.setPadding(dp(10), 0, dp(10), dp(4));
        final int entryHeight = dp(56);
        final int gap = dp(4);
        HorizontalScrollView rail = new HorizontalScrollView(this);
        rail.setScrollbarFadingEnabled(false);
        LinearLayout rows = new LinearLayout(this);
        rail.addView(rows);
        LinearLayout tools = new LinearLayout(this);
        LinearLayout.LayoutParams toolSize = new LinearLayout.LayoutParams(-2, -2);

        // adjustResize already accounts for the IME. Bound only the upper
        // panel, leaving the input outside both vertical scroll containers.
        ScrollView panel = new ScrollView(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
                    int available = MeasureSpec.getSize(heightSpec);
                    float density = getResources().getDisplayMetrics().density;
                    boolean compact = DisplayPolicy.compactHeight(available / density);
                    int direction = compact ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL;
                    if (rows.getOrientation() != direction) {
                        rows.setOrientation(direction);
                        toolSize.width = compact ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT;
                        tools.setLayoutParams(toolSize);
                        rail.scrollTo(0, 0);
                        scrollTo(0, 0);
                    }
                    int limit = DisplayPolicy.panelLimit(available - entryHeight - 2 * gap,
                            dp(48), dp(compact ? 88 : 160));
                    heightSpec = MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        panel.setScrollbarFadingEnabled(false);
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        panel.addView(controls, new ScrollView.LayoutParams(-1, -2));
        root.addView(panel, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("终端");
        title.setTextColor(colors.accent);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title);
        status = new TextView(this);
        status.setText("● 正在连接 root shell…");
        status.setTextColor(colors.warning);
        status.setTextSize(13);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setPadding(dp(10), 0, dp(6), 0);
        status.setMinHeight(dp(48));
        status.setSingleLine();
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                .setTitle("终端状态").setMessage(status.getText())
                .setPositiveButton("关闭", null).show());
        head.addView(status, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = btn("返回", colors.button, colors.text);
        head.addView(close);
        controls.addView(head);
        panel.addOnLayoutChangeListener((v, l, t, r, bottom, ol, ot, or, ob) -> {
            boolean overflow = controls.getHeight() > bottom - t;
            String label = overflow ? "终端 ↕" : "终端";
            if (!label.contentEquals(title.getText())) {
                title.setText(label);
                title.setContentDescription(overflow ? "终端，上下滑动查看工具与提示" : "终端");
            }
        });
        controls.addView(rail, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout chipRow = new LinearLayout(this);
        rows.addView(chipRow, new LinearLayout.LayoutParams(-2, -2));
        String[][] quick={{"身份","id"},{"权限","getenforce"},{"内核","uname -a"},{"启动 ID","cat /proc/sys/kernel/random/boot_id"},{"进程","ps -A | head -n 12"},{"存储","df -h /data"},{"临时目录","ls -la /data/local/tmp"}};
        for(String[] q:quick){
            Button qb=btn(q[0],colors.button,colors.accent);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=dp(7);chipRow.addView(qb,lp);
            qb.setOnClickListener(v->submit(q[1],true));
        }
        rows.addView(tools, toolSize);
        Button clear=btn("清屏",colors.button,colors.text),copy=btn("复制输出",colors.button,colors.text),reconnect=btn("重连",colors.button,colors.text),close2=btn("请求退出",colors.button,colors.error);
        for(Button x:new Button[]{clear,copy,reconnect,close2}){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2,1f);lp.rightMargin=dp(5);tools.addView(x,lp);}
        clear.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                .setTitle("清空屏幕上的输出？")
                .setMessage("已显示的内容无法撤销。清屏不会结束后台任务。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清屏", (dialog, which) -> resetDisplay()).show());
        copy.setOnClickListener(v -> {
            final CharSequence snapshot = output.getText().toString();
            new android.app.AlertDialog.Builder(this)
                    .setTitle("复制全部输出到系统剪贴板？")
                    .setMessage("内容可能包含设备标识或凭据。其他应用可能读取系统剪贴板。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认复制", (dialog, which) -> {
                        ClipboardManager cm = getSystemService(ClipboardManager.class);
                        cm.setPrimaryClip(ClipData.newPlainText("Terminal", snapshot));
                        toast("已复制确认前的全部输出");
                    }).show();
        });
        reconnect.setOnClickListener(v->{closeShell();connect();});
        close2.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
                .setTitle("请求退出当前终端？")
                .setMessage("该请求不会恢复系统权限，也不能确认后台任务是否已经停止。")
                .setNegativeButton("取消", null)
                .setPositiveButton("请求退出", (dialog, which) -> send("exit")).show());
        close.setContentDescription("返回首页，不代表系统权限已恢复");
        close.setOnClickListener(v->finish());

        scroll=new ScrollView(this);scroll.setFillViewport(true);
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
        scroll.setBackground(bg(colors.surface,14));scroll.setPadding(dp(2),dp(2),dp(2),dp(2));
        output=new TextView(this);output.setText(header());output.setTextColor(colors.text);output.setTextSize(display.textSp);output.setTypeface(Typeface.MONOSPACE);output.setTextIsSelectable(false);
        output.setPadding(dp(12),dp(12),dp(12),dp(12));output.setLineSpacing(0,1.12f);scroll.addView(output,new ScrollView.LayoutParams(-1,-2));
        LinearLayout.LayoutParams olp=new LinearLayout.LayoutParams(-1,0,1f);olp.topMargin=gap;root.addView(scroll,olp);

        LinearLayout entry=new LinearLayout(this);entry.setOrientation(LinearLayout.HORIZONTAL);entry.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams elp=new LinearLayout.LayoutParams(-1,entryHeight);elp.topMargin=gap;root.addView(entry,elp);
        TextView prompt=new TextView(this);prompt.setText("root@p780 #");prompt.setTextColor(colors.success);prompt.setTextSize(12);prompt.setTypeface(Typeface.MONOSPACE);prompt.setPadding(dp(4),0,dp(6),0);entry.addView(prompt);
        input=new EditText(this);input.setHint("输入 root 命令…");input.setHintTextColor(colors.muted);input.setTextColor(colors.text);input.setTextSize(14);input.setSingleLine(true);input.setTypeface(Typeface.MONOSPACE);
        input.setBackground(bg(colors.inset,10));input.setPadding(dp(12),0,dp(12),0);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);input.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        entry.addView(input,new LinearLayout.LayoutParams(0,-1,1f));
        Button run=btn("运行",colors.success,colors.onAccent);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(dp(72),-1);rp.leftMargin=dp(7);entry.addView(run,rp);
        run.setOnClickListener(v->submit(input.getText().toString(),true));input.setOnEditorActionListener((v,a,event)->{if(a==EditorInfo.IME_ACTION_SEND||a==EditorInfo.IME_ACTION_DONE){submit(input.getText().toString(),true);return true;}return false;});
        TextView privacy = new TextView(this);
        privacy.setText("退出终端不会恢复系统权限。请勿分享敏感输出。");
        privacy.setTextColor(colors.muted);
        privacy.setTextSize(13);
        privacy.setPadding(dp(2), dp(4), dp(2), dp(4));
        controls.addView(privacy, new LinearLayout.LayoutParams(-1,-2));
        root.addOnLayoutChangeListener((v,left,top,right,bottom,ol,ot,oldRight,ob) -> {
            float density = getResources().getDisplayMetrics().density;
            prompt.setVisibility(DisplayPolicy.showPrompt((right - left) / density,
                    getResources().getConfiguration().fontScale) ? View.VISIBLE : View.GONE);
        });
        setContentView(root);connect();
    }

    private String header(){return "P780 Root Studio · ROOT TERMINAL\n────────────────────────────\n临时 Root · 仅本次开机有效\n输入命令后按回车或“运行”。\n\n";}
    private final Runnable followBottom = () -> {
        if (!destroyed) scroll.scrollTo(0, output.getBottom());
    };

    private void resetDisplay() {
        transcript.dispose();
        scroll.removeCallbacks(followBottom);
        DisplayTranscript fresh = new DisplayTranscript();
        fresh.append(header());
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
        main.post(() -> { if (!destroyed) status.setText("● " + message); });
    }

    private void connect(){
        final long id = ++displayId;
        resetDisplay();
        final DisplayTranscript initial = transcript;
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
