package org.example.reachout.silver;
public final class Stop extends android.content.BroadcastReceiver {
 public void onReceive(android.content.Context c,android.content.Intent intent){
    if(SilverService.live!=null)SilverService.live.hide("通知已收回");
    c.getSystemService(android.app.NotificationManager.class).cancel(32);
 }
}
