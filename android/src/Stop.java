package org.example.reachout;
public final class Stop extends android.content.BroadcastReceiver {
 public void onReceive(android.content.Context c,android.content.Intent intent){
    if("stop".equals(intent.getAction())){HandSettings.prefs(c).edit().putBoolean("consent",false).apply();c.stopService(new android.content.Intent(c,StreamService.class));}
    if(SilverService.live!=null)SilverService.live.retreat();
    c.getSystemService(android.app.NotificationManager.class).cancel(32320);
 }
}
