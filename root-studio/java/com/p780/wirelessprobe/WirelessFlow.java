package com.p780.wirelessprobe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Bundle;
import android.util.Log;

import java.net.InetAddress;

/** NSD discovery + notification direct-reply pairing, no manual IP/port entry. */
final class WirelessFlow {
    static final String TAG="P780Auto";
    static final String PREFS="p780_auto";
    static final String CHANNEL_PAIR="root_auto";
    static final String REPLY_KEY="code";
    static final int NOTIFY_PAIR=9001, NOTIFY_CONNECT=9002;
    static final String ACTION_STATE="com.p780.wirelessprobe.STATE_CHANGED";
    static final String S_IDLE="IDLE", S_SCANNING_PAIR="SCANNING_PAIR", S_AWAITING_CODE="AWAITING_CODE",
            S_PAIRING="PAIRING", S_PAIR_FAILED="PAIR_FAILED", S_SCANNING_CONNECT="SCANNING_CONNECT",
            S_READY="READY", S_ROOTING="ROOTING", S_ROOT_ACTIVE="ROOT_ACTIVE", S_ERROR="ERROR";
    private static NsdManager.DiscoveryListener listener;
    private static NsdManager.ResolveListener resolver;

    private WirelessFlow() {}
    private static void log(String s){Log.i(TAG,s);}
    private static void stop(NsdManager nsd){
        if(listener!=null){try{nsd.stopServiceDiscovery(listener);}catch(Exception ignored){} listener=null;}
        resolver=null;
    }
    private static NotificationManager nm(Context c){return c.getSystemService(NotificationManager.class);}
    private static void channel(Context c){
        nm(c).createNotificationChannel(new NotificationChannel(CHANNEL_PAIR,"无线调试会话",NotificationManager.IMPORTANCE_HIGH));
    }

    static void startPairDiscovery(Context c) {
        stop(nsd(c));
        nm(c).cancel(NOTIFY_PAIR); nm(c).cancel(NOTIFY_CONNECT);
        setState(c,S_SCANNING_PAIR,"正在自动查找无线调试配对服务…");
        final NsdManager nsd=nsd(c);
        listener=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String t){log("PAIR_DISCOVERY_STARTED "+t);}
            public void onServiceFound(NsdServiceInfo info){
                log("PAIR_SERVICE_FOUND");
                try{nsd.resolveService(info,resolver=new NsdManager.ResolveListener(){
                    public void onResolveFailed(NsdServiceInfo s,int e){log("PAIR_RESOLVE_FAIL "+e);}
                    public void onServiceResolved(NsdServiceInfo s){
                        InetAddress a=s.getHost();int port=s.getPort();
                        String host=a==null?"":a.getHostAddress();
                        log("PAIR_SERVICE_RESOLVED");
                        if(!host.isEmpty()&&port>0){
                            save(c,"pair_host",host);save(c,"pair_port",String.valueOf(port));
                            setState(c,S_AWAITING_CODE,"已发现 "+host+":"+port+"，请从通知栏输入系统显示的 6 位配对码");
                            notificationPrompt(c,host,port);
                        }
                    }
                });}catch(Exception e){log("PAIR_RESOLVE_EX "+e.getClass().getSimpleName());}
            }
            public void onServiceLost(NsdServiceInfo s){log("PAIR_SERVICE_LOST");}
            public void onDiscoveryStopped(String t){log("PAIR_DISCOVERY_STOPPED "+t);}
            public void onStartDiscoveryFailed(String t,int e){log("PAIR_START_FAIL "+e);}
            public void onStopDiscoveryFailed(String t,int e){log("PAIR_STOP_FAIL "+e);}
        };
        try{nsd.discoverServices("_adb-tls-pairing._tcp.",NsdManager.PROTOCOL_DNS_SD,listener);}
        catch(Exception e){log("PAIR_DISCOVERY_EX "+e.getClass().getSimpleName());}
    }
    private static NsdManager nsd(Context c){return (NsdManager)c.getSystemService(Context.NSD_SERVICE);}
    private static void save(Context c,String k,String v){c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString(k,v).commit();}
    static String get(Context c,String k){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getString(k,"");}
    static String state(Context c){return get(c,"state");}
    static String detail(Context c){return get(c,"state_detail");}
    static String bootId(){
        try(java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader("/proc/sys/kernel/random/boot_id"))){
            String s=r.readLine();return s==null?"":s.trim();
        }catch(Exception e){return "";}
    }
    static void setState(Context c,String state,String detail){
        c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString("state",state).putString("state_detail",detail==null?"":detail).putLong("state_at",System.currentTimeMillis()).putString("state_boot",bootId()).commit();
        log("STATE "+state);
        try{c.sendBroadcast(new Intent(ACTION_STATE).setPackage(c.getPackageName()));}catch(Exception ignored){}
    }
    static void resetIfStale(Context c){
        android.content.SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.contains("pair_code")) prefs.edit().remove("pair_code").apply();
        String s=state(c); if(s.isEmpty())return;
        String saved=get(c,"state_boot"), now=bootId();
        if(!now.isEmpty() && !saved.isEmpty() && !now.equals(saved)) {
            c.getSharedPreferences("p780_wireless", Context.MODE_PRIVATE)
                    .edit().remove("root_token").apply();
            prefs.edit().remove("pair_host").remove("pair_port")
                    .remove("conn_host").remove("conn_port").apply();
            setState(c,S_IDLE,"设备已重启，上次临时 Root 已失效。可以从第 1 步重新开始。");
        }
    }

    static void saveAndPair(Context c,String host,int port,String code){
        save(c,"pair_host",host);save(c,"pair_port",String.valueOf(port));
        startPairing(c,host,port,code);
    }
    static void startPairing(Context c,String host,int port,String code){
        channel(c);
        setState(c,S_PAIRING,"正在与无线调试服务完成加密配对…");
        Bundle b=new Bundle();b.putString("host",host);b.putInt("port",port);b.putString("code",code);
        Intent i=new Intent(c,PairReplyReceiver.class).setAction("com.p780.wirelessprobe.DO_PAIR").putExtras(b);
        c.sendBroadcast(i);
    }
    static void notificationPrompt(Context c,String host,int port){
        channel(c);
        Intent reply=new Intent(c,PairReplyReceiver.class).setAction("com.p780.wirelessprobe.REPLY_CODE");
        PendingIntent pi=PendingIntent.getBroadcast(c,101,reply,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE);
        RemoteInput ri=new RemoteInput.Builder(REPLY_KEY).setLabel("6 位配对码").build();
        Notification.Action action=new Notification.Action.Builder(android.R.drawable.ic_dialog_info,"输入配对码",pi).addRemoteInput(ri).build();
        Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content=PendingIntent.getActivity(c,102,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(c,CHANNEL_PAIR).setVisibility(Notification.VISIBILITY_SECRET).setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle("发现无线调试配对服务").setContentText(host+":"+port+" · 点按输入配对码")
                .setContentIntent(content).setAutoCancel(false).setOngoing(true).addAction(action).build();
        nm(c).notify(NOTIFY_PAIR,n);log("PAIR_NOTIFICATION_SHOWN");
    }
    static void showStatus(Context c,int id,String title,String text){
        channel(c);Notification.Builder b=new Notification.Builder(c,CHANNEL_PAIR).setVisibility(Notification.VISIBILITY_SECRET).setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(title).setContentText(text).setAutoCancel(false).setOngoing(true);
        Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        b.setContentIntent(PendingIntent.getActivity(c,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        nm(c).notify(id,b.build());
    }
    static void showFinal(Context c,int id,String title,String text){
        channel(c);Notification.Builder b=new Notification.Builder(c,CHANNEL_PAIR).setVisibility(Notification.VISIBILITY_SECRET).setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(title).setContentText(text).setAutoCancel(true).setOngoing(false);
        Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        b.setContentIntent(PendingIntent.getActivity(c,id,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
        nm(c).notify(id,b.build());
    }
    static void cancelFlowNotifications(Context c){nm(c).cancel(NOTIFY_PAIR);nm(c).cancel(NOTIFY_CONNECT);}
    /** Called when MainActivity resumes: notifications for an action already visible in-app are redundant. */
    static void onAppOpened(Context c){
        String s=state(c);
        if(S_READY.equals(s)||S_ROOT_ACTIVE.equals(s)) cancelFlowNotifications(c);
        if(S_AWAITING_CODE.equals(s)){
            // Launching an Activity dismisses the system pairing dialog. The code prompt is no longer valid.
            stop(nsd(c)); cancelFlowNotifications(c);
            setState(c,S_IDLE,"系统配对弹窗已关闭。请重新打开无线调试配对弹窗，再回到本页点“开始自动配对”。");
        }
    }
    static void onPaired(Context c){
        save(c,"paired","1");setState(c,S_SCANNING_CONNECT,"配对成功，正在自动查找无线调试连接端口…");
        showStatus(c,NOTIFY_PAIR,"无线调试配对成功","正在自动查找连接端口…");startConnectDiscovery(c);
    }
    static void onPairFailed(Context c,String msg){setState(c,S_PAIR_FAILED,msg);showFinal(c,NOTIFY_PAIR,"配对失败 · 点击返回重试",msg+"。请重新生成配对码后再试。");}
    static void startConnectDiscovery(Context c){
        final NsdManager nsd=nsd(c);
        if(listener!=null){try{nsd.stopServiceDiscovery(listener);}catch(Exception ignored){}}
        listener=new NsdManager.DiscoveryListener(){
            public void onDiscoveryStarted(String t){log("CONNECT_DISCOVERY_STARTED "+t);}
            public void onServiceFound(NsdServiceInfo info){
                log("CONNECT_SERVICE_FOUND");
                try{nsd.resolveService(info,resolver=new NsdManager.ResolveListener(){
                    public void onResolveFailed(NsdServiceInfo s,int e){log("CONNECT_RESOLVE_FAIL "+e);}
                    public void onServiceResolved(NsdServiceInfo s){
                        String host=s.getHost()==null?"":s.getHost().getHostAddress();int port=s.getPort();
                        log("CONNECT_SERVICE_RESOLVED");
                        if(host.isEmpty()||port<=0)return;
                        save(c,"conn_host",host);save(c,"conn_port",String.valueOf(port));
                        setState(c,S_READY,"无线调试已连接 "+host+":"+port+"，可以启动临时 Root 会话");
                        nm(c).cancel(NOTIFY_PAIR);
                        Intent i=new Intent(c,AdbReceiver.class).setAction("com.p780.wirelessprobe.START_ROOT")
                                .putExtra("host",host).putExtra("port",port).putExtra("command","@ROOT@");
                        PendingIntent start=PendingIntent.getBroadcast(c,103,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
                        channel(c);Notification.Builder b=new Notification.Builder(c,CHANNEL_PAIR).setVisibility(Notification.VISIBILITY_SECRET).setSmallIcon(android.R.drawable.ic_lock_lock)
                                .setContentTitle("无线调试连接就绪").setContentText(host+":"+port+" · 点击启动临时 Root").setAutoCancel(false).setOngoing(true).setContentIntent(start)
                                .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_play,"启动 Root 会话",start).build());
                        nm(c).notify(NOTIFY_CONNECT,b.build());log("CONNECT_NOTIFICATION_SHOWN");
                    }
                });}catch(Exception e){log("CONNECT_RESOLVE_EX "+e.getClass().getSimpleName());}
            }
            public void onServiceLost(NsdServiceInfo s){log("CONNECT_SERVICE_LOST");}
            public void onDiscoveryStopped(String t){log("CONNECT_DISCOVERY_STOPPED "+t);}
            public void onStartDiscoveryFailed(String t,int e){log("CONNECT_START_FAIL "+e);}
            public void onStopDiscoveryFailed(String t,int e){log("CONNECT_STOP_FAIL "+e);}
        };
        try{nsd.discoverServices("_adb-tls-connect._tcp.",NsdManager.PROTOCOL_DNS_SD,listener);}
        catch(Exception e){log("CONNECT_DISCOVERY_EX "+e.getClass().getSimpleName());}
    }
}
