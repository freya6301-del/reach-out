package org.example.reachout;
import android.app.*;
import org.json.*;
import android.os.*;
import android.graphics.*;
import android.view.*;
import android.content.*;
import android.media.AudioManager;
import android.hardware.display.DisplayManager;
public final class SilverService extends ContextWrapper {
    static SilverService live;
    final Handler main=new Handler(Looper.getMainLooper());
    final String channel="silver_safe";
    WindowManager wm;
    Context layer;
    NotificationManager nm;
    HandWindow active;
    String host;
    long quietUntil;
    final Runnable timeout=new Runnable(){public void run(){
        if(active!=null&&(active.held||active.writing()||SystemClock.elapsedRealtime()+120000<active.replyUntil)){restart();return;}
        hide("闲置");
    }};
    void restart(){main.removeCallbacks(timeout);main.postDelayed(timeout,active!=null&&active.snoozing?300000:15000);}
    final BroadcastReceiver screenOff=new BroadcastReceiver(){public void onReceive(Context c,Intent i){hide("锁屏");}};
    boolean enabled(){
        return StreamService.enabled&&HandSettings.prefs(this).getBoolean("consent",false)&&SystemClock.elapsedRealtime()>=quietUntil;
    }
    final HandForeground cursor=new HandForeground();
    final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    int generation;
    boolean checking;
    final java.util.ArrayDeque<JSONObject> waiting=new java.util.ArrayDeque<>();
    final Runnable guard=new Runnable(){public void run(){
        if(active!=null)checkHost();
    }};
    final Runnable stale=new Runnable(){public void run(){hide("前台核验超时");}};
    void checkHost(){
        if(!allowed()||(active!=null&&active.obstructed())){hide("前台变化");return;}
        if(checking||worker.isShutdown())return;
        checking=true;
        main.removeCallbacks(guard);
        main.postDelayed(stale,active==null?3000:1000);
        final int request=generation;
        worker.execute(new Runnable(){public void run(){
            final String pkg=HandSettings.eligible(SilverService.this,cursor);
            main.post(new Runnable(){public void run(){
                if(request!=generation||live!=SilverService.this)return;
                checking=false;
                main.removeCallbacks(stale);
                if(pkg==null||!allowed()||!HandSettings.prefs(SilverService.this).getBoolean("consent",false)||
                   !HandSettings.chosen(SilverService.this,pkg)||
                   (active!=null&&(!pkg.equals(host)||active.obstructed()))){
                    hide("前台变化");return;
                }
                if(active==null&&!waiting.isEmpty()){
                    host=pkg;show();
                }
                if(active==null){waiting.clear();return;}
                while(!waiting.isEmpty()){
                    restart();active.command(waiting.removeFirst());
                }
                main.removeCallbacks(guard);
                main.postDelayed(guard,350);
            }});
        }});
    }
    void accept(JSONObject c){
        String action=c.optString("do");
        if(!action.matches("来|拱|蹭|走|缩|甩|说|去|爬|趴|睡|躲|蹭手"))return;
        if(active==null&&waiting.isEmpty()&&!action.matches("来|去|爬|趴|睡|躲|蹭手"))return;
        if(waiting.size()>=12){hide("队列已满");return;}
        waiting.addLast(c);
        checkHost();
    }
    void retreat(){
        quietUntil=SystemClock.elapsedRealtime()+60000;
        hide("已收回");
    }
    void destroy(){
        unregisterReceiver(screenOff);hide("结束");worker.shutdownNow();main.removeCallbacksAndMessages(null);live=null;
    }
    SilverService(Context c){
        super(c);
        nm=getSystemService(NotificationManager.class);
        NotificationChannel nc=new NotificationChannel(channel,"银滴撤回",NotificationManager.IMPORTANCE_LOW);
        nc.enableVibration(false);nc.setSound(null,null);nm.createNotificationChannel(nc);
        Display display=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        layer=createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
        wm=layer.getSystemService(WindowManager.class);
        registerReceiver(screenOff,new IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED);
        live=this;
    }
    boolean allowed(){
        int mode=getSystemService(AudioManager.class).getMode();
        NotificationChannel nc=nm.getNotificationChannel(channel);
        return enabled()&&mode==AudioManager.MODE_NORMAL&&getSystemService(PowerManager.class).isInteractive()
            && !getSystemService(KeyguardManager.class).isKeyguardLocked()
            &&android.provider.Settings.canDrawOverlays(this)&&nm.areNotificationsEnabled()
            && nc!=null&&nc.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    void hide(String why){
        generation++;checking=false;waiting.clear();main.removeCallbacks(stale);
        host=null;main.removeCallbacks(guard);main.removeCallbacks(timeout);
        if(active==null)return;
        HandWindow w=active;active=null;
        w.dispose();nm.cancel(32320);
    }
    void show(){
        if(!allowed())return;
        WindowMetrics metrics=wm.getCurrentWindowMetrics();
        WindowInsets wi=metrics.getWindowInsets();
        if(HandPolicy.blockedByInsets(host,wi.isVisible(WindowInsets.Type.ime()),wi.isVisible(WindowInsets.Type.statusBars())))return;
        PendingIntent pi=PendingIntent.getBroadcast(this,32,new Intent(this,Stop.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        try{
            nm.notify(32320,new Notification.Builder(this,channel).setSmallIcon(android.R.drawable.ic_menu_close_clear_cancel)
               .setContentTitle("收回银滴").setContentText("点此收回，或双敲后选「回去吧」").setContentIntent(pi)
               .setOnlyAlertOnce(true).setOngoing(true).build());
            active=new HandWindow(this,metrics);
            active.attach();
        }catch(Exception failure){hide("小窗不可用");nm.cancel(32320);}
    }
}
