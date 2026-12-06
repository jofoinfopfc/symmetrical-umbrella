package com.odrtsp.admin;
import android.app.*;import android.content.*;import android.os.*;
public class Boot extends BroadcastReceiver {
 static void start(Context c){if(Box.box.hash==null)return;Intent i=new Intent(c,Engine.class);try{if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);}catch(RuntimeException ex){Box.box.log("Service start denied by OS");}}
 static void alarm(Context c,long delay){AlarmManager a=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);int flags=PendingIntent.FLAG_UPDATE_CURRENT;if(Build.VERSION.SDK_INT>=23)flags|=PendingIntent.FLAG_IMMUTABLE;PendingIntent p=PendingIntent.getBroadcast(c,0,new Intent(c,Boot.class).setAction("com.odrtsp.admin.WATCH"),flags);long at=SystemClock.elapsedRealtime()+delay;if(Build.VERSION.SDK_INT>=23)a.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,p);else a.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP,at,p);}
 public void onReceive(Context c,Intent i){start(c);alarm(c,60000);}
}
