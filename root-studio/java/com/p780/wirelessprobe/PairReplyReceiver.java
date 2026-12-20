package com.p780.wirelessprobe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.RemoteInput;
import android.os.Bundle;
import android.util.Log;

/** Handles notification direct reply (RemoteInput) and explicit test broadcasts. */
public final class PairReplyReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent){
        final PendingResult pending=goAsync();
        final String action=intent.getAction()==null?"":intent.getAction();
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
        Log.i(WirelessFlow.TAG,"NOTIFICATION_REPLY codeLen="+code.length()+" endpoint="+host+":"+port);
        run(c,pending,host,port,code);
    }
    private static int parse(String s){try{return Integer.parseInt(s);}catch(Exception e){return 0;}}
    private static void run(final Context c,final PendingResult pending,final String host,final int port,final String code){
        new Thread(()->{
            try{
                if(host==null||host.isEmpty()||port<=0||code==null||code.length()!=6)throw new Exception("invalid discovered endpoint or code");
                WirelessFlow.showStatus(c,WirelessFlow.NOTIFY_PAIR,"正在配对无线调试",host+":"+port);
                new PairRunner(c).run(host,port,code);
                WirelessFlow.onPaired(c);
            }catch(Throwable t){
                Log.e(WirelessFlow.TAG,"AUTO_PAIR_FAIL "+t,t);WirelessFlow.onPairFailed(c,String.valueOf(t.getMessage()));
            }finally{pending.finish();}
        },"p780-auto-pair").start();
    }
}
