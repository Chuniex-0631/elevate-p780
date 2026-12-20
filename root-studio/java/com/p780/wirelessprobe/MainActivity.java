package com.p780.wirelessprobe;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Single-page Root Studio flow: prepare -> pair -> launch root -> root terminal. */
public final class MainActivity extends Activity {
    private StudioPalette colors;
    private DisplayPreferences display;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean running=false, verified=false;
    private TextView headline,detail,logView,pairStep,rootStep,terminalStep,statusBadge;
    private Button primary,openSettings,openTerminal,testRoot;
    private final StringBuilder logs=new StringBuilder();
    private String lastKey="", lastLoggedState="";

    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable round(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    private TextView text(String s,float size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setLineSpacing(0,1.15f);return t;}
    private Button button(String s,int color,int textColor){Button b=new Button(this);b.setText(s);b.setTextSize(15);b.setTextColor(textColor);b.setAllCaps(false);b.setBackgroundTintList(ColorStateList.valueOf(color));b.setPadding(dp(14),dp(10),dp(14),dp(10));b.setMinHeight(dp(52));return b;}
    private LinearLayout card(){LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(18),dp(16),dp(18),dp(16));c.setBackground(round(colors.surface,20));return c;}
    private void addLog(String s){
        if (isDestroyed() || isFinishing()) return;
        String line="["+new SimpleDateFormat("HH:mm:ss",Locale.US).format(new Date())+"] "+s;
        logs.append(line).append('\n');if(logs.length()>5000)logs.delete(0,logs.length()-4000);
        if(logView!=null)logView.setText(logs.toString());
    }

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        buildHome(StudioDisplay.read(this));
        try{startForegroundService(new Intent(this,RootBrokerService.class));}catch(RuntimeException e){Log.e("P780Wireless","notification start "+e.getClass().getSimpleName());}
    }

    private void buildHome(DisplayPreferences next) {
        display = next;
        colors = StudioDisplay.apply(this, display);
        lastKey = "";
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(colors.background);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(22),dp(18),dp(26));
        scroll.addView(root,new ScrollView.LayoutParams(-1,-2));

        TextView eye=text("P780  /  TEMPORARY ROOT",11,colors.accent,true);eye.setLetterSpacing(.12f);root.addView(eye,new LinearLayout.LayoutParams(-1,-2));
        TextView title=text("P780 Root Studio",29,colors.text,true);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(6);root.addView(title,tp);
        TextView sub=text("独立无线调试会话 · 临时 Root · 内置 Root 终端",13,colors.muted,false);LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);sp.topMargin=dp(5);root.addView(sub,sp);

        Button preferences = button("显示与隐私  ·  本地诊断", colors.button, colors.text);
        preferences.setOnClickListener(v -> startActivity(new Intent(this, StudioSettingsActivity.class)));
        LinearLayout.LayoutParams settingsLayout = new LinearLayout.LayoutParams(-1, -2);
        settingsLayout.topMargin = dp(14);
        root.addView(preferences, settingsLayout);

        LinearLayout status=card();LinearLayout.LayoutParams stp=new LinearLayout.LayoutParams(-1,-2);stp.topMargin=dp(16);root.addView(status,stp);
        statusBadge=text("准备就绪",12,colors.accent,true);status.addView(statusBadge,new LinearLayout.LayoutParams(-1,-2));
        headline=text("",23,colors.text,true);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2);hp.topMargin=dp(8);status.addView(headline,hp);
        detail=text("",13,colors.muted,false);LinearLayout.LayoutParams dp1=new LinearLayout.LayoutParams(-1,-2);dp1.topMargin=dp(8);status.addView(detail,dp1);

        primary=button("开始自动配对",colors.accent,colors.onAccent);LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(-1,-2);p1.topMargin=dp(14);root.addView(primary,p1);
        primary.setOnClickListener(v->onPrimary());

        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(9);root.addView(row,rp);
        openSettings=button("无线调试设置",colors.button,colors.text);openTerminal=button("Root 终端",colors.button,colors.text);
        LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,-2,1f);a.rightMargin=dp(8);row.addView(openSettings,a);row.addView(openTerminal,new LinearLayout.LayoutParams(0,-2,1f));
        openSettings.setOnClickListener(v->{try{startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));}catch(Exception e){toast("无法打开开发者选项："+e.getMessage());}});
        openTerminal.setOnClickListener(v->openRootTerminal());

        testRoot=button("验证 Root 身份（执行 id）",colors.button,colors.success);LinearLayout.LayoutParams tp2=new LinearLayout.LayoutParams(-1,-2);tp2.topMargin=dp(9);root.addView(testRoot,tp2);testRoot.setOnClickListener(v->testRoot());

        LinearLayout steps=card();LinearLayout.LayoutParams slp=new LinearLayout.LayoutParams(-1,-2);slp.topMargin=dp(14);root.addView(steps,slp);
        TextView sh=text("使用步骤",12,colors.muted,true);steps.addView(sh,new LinearLayout.LayoutParams(-1,-2));
        pairStep=text("",14,colors.muted,true);LinearLayout.LayoutParams q1=new LinearLayout.LayoutParams(-1,-2);q1.topMargin=dp(12);steps.addView(pairStep,q1);
        rootStep=text("",14,colors.muted,true);LinearLayout.LayoutParams q2=new LinearLayout.LayoutParams(-1,-2);q2.topMargin=dp(11);steps.addView(rootStep,q2);
        terminalStep=text("",14,colors.muted,true);LinearLayout.LayoutParams q3=new LinearLayout.LayoutParams(-1,-2);q3.topMargin=dp(11);steps.addView(terminalStep,q3);

        LinearLayout guide=card();LinearLayout.LayoutParams glp=new LinearLayout.LayoutParams(-1,-2);glp.topMargin=dp(10);root.addView(guide,glp);
        TextView gh=text("如何开始",12,colors.muted,true);guide.addView(gh,new LinearLayout.LayoutParams(-1,-2));
        TextView gt=text("1. 点“无线调试设置”，打开“无线调试”并允许当前网络。\n2. 返回本页点“开始自动配对”，再在系统设置点击“使用配对码配对设备”。\n3. 下拉通知栏，点“输入配对码”，输入系统显示的 6 位数字。\n4. 配对完成后返回本页，点“启动临时 Root 会话”。\n\n无线调试由 Android 系统要求，每次重启后需要重新开启。",13,colors.muted,false);gt.setPadding(0,dp(9),0,0);guide.addView(gt,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout logCard=card();LinearLayout.LayoutParams llp=new LinearLayout.LayoutParams(-1,-2);llp.topMargin=dp(10);root.addView(logCard,llp);
        TextView lh=text("运行记录",12,colors.muted,true);logCard.addView(lh,new LinearLayout.LayoutParams(-1,-2));
        logView=text(logs.length() == 0 ? "等待操作…" : logs.toString(),display.textSp,colors.muted,false);logView.setTypeface(Typeface.MONOSPACE);logView.setPadding(dp(10),dp(10),dp(10),dp(10));logView.setBackground(round(colors.inset,12));LinearLayout.LayoutParams lvp=new LinearLayout.LayoutParams(-1,-2);lvp.topMargin=dp(9);logCard.addView(logView,lvp);
        TextView footer=text("Root Studio  ·  仅限自有兼容设备  ·  临时 Root 重启失效",11,colors.muted,false);footer.setGravity(android.view.Gravity.CENTER);LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);fp.topMargin=dp(16);root.addView(footer,fp);

        setContentView(scroll);

    }

    private final Runnable refresh = () -> {
        if (running) render();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener stateListener = (prefs, key) -> {
        if (!running || (key != null && !key.equals("state") && !key.equals("state_at")
                && !key.equals("state_detail"))) return;
        main.removeCallbacks(refresh);
        main.post(refresh);
    };

    @Override protected void onResume() {
        super.onResume();
        DisplayPreferences next = StudioDisplay.read(this);
        if (next.theme != display.theme || colors.light != StudioDisplay.palette(this, next).light) {
            buildHome(next);
        } else {
            display = next;
            logView.setTextSize(display.textSp);
        }
        running = true;
        getSharedPreferences(WirelessFlow.PREFS, MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(stateListener);
        WirelessFlow.resetIfStale(this);
        WirelessFlow.onAppOpened(this);
        if (!verified) { verified = true; verifyPersisted(); }
        main.removeCallbacks(refresh);
        render();
    }

    @Override protected void onPause() {
        running = false;
        getSharedPreferences(WirelessFlow.PREFS, MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(stateListener);
        main.removeCallbacks(refresh);
        super.onPause();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void verifyPersisted(){
        worker.execute(()->{
            String s=WirelessFlow.state(this);
            if(WirelessFlow.S_ROOT_ACTIVE.equals(s)){
                SharedPreferences p=getSharedPreferences("p780_wireless",MODE_PRIVATE);String tok=p.getString("root_token","");
                try{RootSession.Status st=RootSession.status(tok);if(!st.isFullRoot())throw new Exception("not root");
                    RootBrokerService.updateSessionNotification(this,"临时 Root 已激活 · 点击打开 Root 终端","rootd PID "+st.pid+" · Seccomp "+st.seccomp+" · SELinux permissive · 仅本次开机有效");}
                catch(Exception e){WirelessFlow.setState(this,WirelessFlow.S_IDLE,"无法确认会话状态，请检查连接。");}
            }
        });
    }
    private void render(){
        String s=WirelessFlow.state(this);if(s.isEmpty())s=WirelessFlow.S_IDLE;
        String d=WirelessFlow.detail(this);
        boolean expired = false;
        if(WirelessFlow.S_ROOTING.equals(s)){
            long at=getSharedPreferences(WirelessFlow.PREFS,MODE_PRIVATE).getLong("state_at",0);
            long remaining = DisplayPolicy.remainingMillis(at, System.currentTimeMillis());
            if (remaining == 0) {
                expired = true;
                // A UI deadline is not evidence that the underlying task ended.
                s = WirelessFlow.S_ERROR;
                d = "等待超时，后台任务是否结束尚未确认。";
            } else {
                main.postDelayed(refresh, remaining);
            }
        }
        String h,label="继续";int col=colors.accent;boolean enabled=true;
        switch(s){
            case WirelessFlow.S_SCANNING_PAIR:h="等待系统配对服务…";label="正在自动发现…";enabled=false;col=colors.warning;break;
            case WirelessFlow.S_AWAITING_CODE:h="请在通知栏输入配对码";label="已发送配对通知 · 重新发现";col=colors.warning;break;
            case WirelessFlow.S_PAIRING:h="正在完成加密配对…";label="正在配对…";enabled=false;col=colors.warning;break;
            case WirelessFlow.S_PAIR_FAILED:h="配对失败";label="重新开始自动配对";col=colors.error;break;
            case WirelessFlow.S_SCANNING_CONNECT:h="正在发现无线调试连接…";label="正在发现连接端口…";enabled=false;col=colors.warning;break;
            case WirelessFlow.S_READY:h="无线调试已连接";label="启动临时 Root 会话";col=colors.success;break;
            case WirelessFlow.S_ROOTING:h="正在启动临时 Root…";label="正在部署并提权…";enabled=false;col=colors.warning;break;
            case WirelessFlow.S_ROOT_ACTIVE:h="临时 Root 已激活";label="打开 Root 终端";col=colors.success;break;
            case WirelessFlow.S_ERROR:h="会话遇到问题";label="重新开始自动配对";col=colors.error;break;
            default:h="开始无线调试会话";label="开始自动配对";d=d.isEmpty()?"先打开无线调试，再回到这里开始。":d;break;
        }
        if (expired) {
            h = "等待超时";
            label = "任务状态未知";
            enabled = false;
        }
        String newKey=s+"|"+d+"|"+label+"|"+enabled+"|"+col;
        if(newKey.equals(lastKey)) return;
        lastKey=newKey;
        statusBadge.setText(s.equals(WirelessFlow.S_ROOT_ACTIVE)?"● 已激活":s.equals(WirelessFlow.S_READY)?"● 已连接":s.equals(WirelessFlow.S_ROOTING)?"● 处理中":s.equals(WirelessFlow.S_ERROR)||s.equals(WirelessFlow.S_PAIR_FAILED)?"● 需要处理":"● 独立会话");
        statusBadge.setTextColor(col);headline.setText(h);headline.setTextColor(col);detail.setText(d);
        primary.setText(label);primary.setEnabled(enabled);primary.setTextColor(enabled?colors.onAccent:colors.muted);primary.setBackgroundTintList(ColorStateList.valueOf(enabled?col:colors.button));
        boolean active=s.equals(WirelessFlow.S_ROOT_ACTIVE);testRoot.setVisibility(active?View.VISIBLE:View.GONE);testRoot.setEnabled(active);
        boolean pairDone=active||s.equals(WirelessFlow.S_READY)||s.equals(WirelessFlow.S_ROOTING);
        boolean pairBusy=s.equals(WirelessFlow.S_SCANNING_PAIR)||s.equals(WirelessFlow.S_AWAITING_CODE)||s.equals(WirelessFlow.S_PAIRING)||s.equals(WirelessFlow.S_SCANNING_CONNECT);
        pairStep.setText((pairDone?"✓ ":"① ")+"配对无线调试  "+(pairDone?"已完成":pairBusy?"进行中":"未开始"));pairStep.setTextColor(pairDone?colors.success:pairBusy?colors.warning:colors.text);
        rootStep.setText((active?"✓ ":s.equals(WirelessFlow.S_ROOTING)?"… ":"② ")+"启动临时 Root  "+(active?"已激活":s.equals(WirelessFlow.S_ROOTING)?"进行中":"待开始"));rootStep.setTextColor(active?colors.success:s.equals(WirelessFlow.S_ROOTING)?colors.warning:colors.muted);
        terminalStep.setText("③ 使用 App 内 Root 终端  "+(active?"已就绪":"Root 激活后可用"));terminalStep.setTextColor(active?colors.accent:colors.muted);
        // Detail can contain transient endpoints. Keep only a fixed UI heading in history.
        if (!h.equals(lastLoggedState)) {
            addLog(h);
            lastLoggedState = h;
        }
        if(active) RootBrokerService.updateSessionNotification(this,"临时 Root 已激活 · 点击打开 Root 终端",d);
    }
    private void onPrimary(){
        String s=WirelessFlow.state(this);
        if(WirelessFlow.S_ROOT_ACTIVE.equals(s)){openRootTerminal();return;}
        if(WirelessFlow.S_READY.equals(s)){startRoot();return;}
        // IDLE, errors, pair-failed and explicit retries start a fresh discovery.
        WirelessFlow.startPairDiscovery(this);addLog("已开始自动发现无线调试配对服务");
    }
    private void startRoot(){
        String host=WirelessFlow.get(this,"conn_host"),port=WirelessFlow.get(this,"conn_port");
        if(host.isEmpty()||port.isEmpty()){WirelessFlow.setState(this,WirelessFlow.S_ERROR,"没有可用的无线调试连接端口，请重新自动配对。");return;}
        WirelessFlow.setState(this,WirelessFlow.S_ROOTING,"正在通过自己的无线 ADB 部署并启动临时 Root…");
        Intent i=new Intent(this,AdbReceiver.class).setAction("com.p780.wirelessprobe.START_ROOT").putExtra("host",host).putExtra("port",Integer.parseInt(port)).putExtra("command","@ROOT@");sendBroadcast(i);
        addLog("已发送启动请求");
    }
    private void testRoot(){
        final String token=getSharedPreferences("p780_wireless",MODE_PRIVATE).getString("root_token","");
        worker.execute(()->{try{RootSession.ExecResult r=RootSession.exec(token,"id; cat /proc/sys/kernel/random/boot_id",10000);main.post(()->addLog("Root 终端 exit="+r.exitCode));}catch(Exception e){main.post(()->addLog("验证失败，请检查会话状态"));}});
    }
    private void openRootTerminal(){
        if(!WirelessFlow.S_ROOT_ACTIVE.equals(WirelessFlow.state(this))){toast("请先启动临时 Root 会话");return;}
        startActivity(new Intent(this,RootTerminalActivity.class));
    }
    private void toast(String s){android.widget.Toast.makeText(this,s,android.widget.Toast.LENGTH_SHORT).show();}
}
