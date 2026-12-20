package com.p780.wirelessprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.RemoteInput;
import android.os.Bundle;
import android.util.Log;

/** Handles notification direct reply (RemoteInput) and internal pairing requests. */
public final class PairReplyReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent){
        final String action=intent.getAction()==null?"":intent.getAction();
        if (!"com.p780.wirelessprobe.DO_PAIR".equals(action)
                && !"com.p780.wirelessprobe.REPLY_CODE".equals(action)) return;
        final PendingResult pending=goAsync();
        if("com.p780.wirelessprobe.DO_PAIR".equals(action)){
            final String host=intent.getStringExtra("host"),code=intent.getStringExtra("code");
            final int port=intent.getIntExtra("port",0);
            run(c,pending,host,port,code);return;
        }
        CharSequence cs=null;
        Bundle r=RemoteInput.getResultsFromIntent(intent);
        if(r!=null)cs=r.getCharSequence(WirelessFlow.REPLY_KEY);
        if(cs==null)cs=intent.getCharSequenceExtra(WirelessFlow.REPLY_KEY);
        final String code=cs==null?"":cs.toString().trim();
        final String host=WirelessFlow.get(c,"pair_host");
        final int port=parse(WirelessFlow.get(c,"pair_port"));
        run(c,pending,host,port,code);
    }
    private static int parse(String s){try{return Integer.parseInt(s);}catch(Exception e){return 0;}}
    private static void run(final Context c,final PendingResult pending,final String host,final int port,final String code){
        new Thread(()->{
            try{
                if(host==null||host.isEmpty()||port<=0||code==null||code.length()!=6)throw new Exception("invalid discovered endpoint or code");
                WirelessFlow.showStatus(c,WirelessFlow.NOTIFY_PAIR,"正在配对无线调试","请在本机确认配对状态");
                new PairRunner(c).run(host,port,code);
                WirelessFlow.onPaired(c);
            }catch(Throwable t){
                Log.e(WirelessFlow.TAG,"AUTO_PAIR_FAIL "+t.getClass().getSimpleName());WirelessFlow.onPairFailed(c,"请检查配对请求是否仍有效");
            }finally{pending.finish();}
        },"p780-auto-pair").start();
    }
}
