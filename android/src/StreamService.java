package org.example.reachout;

import android.app.*;
import android.content.Intent;
import android.os.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.*;
import org.json.JSONObject;

/** One explicit, user-started connection to one /hand backend. No boot receiver. */
public final class StreamService extends Service {
    static volatile boolean enabled;
    static StreamService current;
    private static final String CHANNEL="reach_connection";
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newFixedThreadPool(2);
    private volatile Session session;
    private SilverService overlay;

    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL,"连接状态",NotificationManager.IMPORTANCE_LOW));
        current=this;
    }
    private Notification notice(String text){
        PendingIntent settings=PendingIntent.getActivity(this,1,new Intent(this,HandSettings.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getBroadcast(this,2,new Intent(this,Stop.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.drop)
            .setContentTitle("Reach Out").setContentText(text).setContentIntent(settings)
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"停止接收",stop).build())
            .setOngoing(true).setOnlyAlertOnce(true).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        startForeground(11,notice("正在连接"));
        closeSession();
        try{
            if(!HandSettings.prefs(this).getBoolean("consent",false))throw new IOException();
            if(overlay==null)overlay=new SilverService(this);
            session=new Session(LocalConfig.read(this));
            session.start();
        }catch(Exception e){stopSelf();}
        return START_NOT_STICKY;
    }
    private void closeSession(){
        Session old=session;session=null;enabled=false;
        if(old!=null){old.interrupt();io.execute(old::disconnect);}
        if(overlay!=null)overlay.hide("连接已关闭");
    }
    @Override public void onDestroy(){
        current=null;closeSession();io.shutdown();
        if(overlay!=null)overlay.destroy();
        super.onDestroy();
    }
    private final class Session extends Thread {
        final LocalConfig config;
        volatile HttpURLConnection stream;
        long last;
        Session(LocalConfig config){super("reach-stream");this.config=config;}
        void disconnect(){HttpURLConnection c=stream;if(c!=null)c.disconnect();}
        HttpURLConnection connect(String path)throws Exception{
            HttpURLConnection c=(HttpURLConnection)new URL(config.base+path).openConnection();
            c.setConnectTimeout(7500);c.setReadTimeout(9000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setRequestProperty("Authorization","Bearer "+config.token);
            return c;
        }
        void state(boolean on,String message){
            if(session!=this)return;
            enabled=on;
            if(!on)overlay.hide("暂停");
            getSystemService(NotificationManager.class).notify(11,notice(message));
        }
        void event(String type,JSONObject o){
            if(session!=this)return;
            if(type.equals("enabled")){
                boolean on=Boolean.TRUE.equals(o.opt("on"));
                state(on,on?"已连接 · 等待互动":"服务端已关闭");return;
            }
            if(!enabled)return;
            if(type.equals("hand")){
                long n=o.optLong("n");
                if(n<=last||Math.abs(System.currentTimeMillis()-n)>10000)return;
                last=n;overlay.accept(o);
            }else if(type.equals("reply")&&overlay.active!=null&&o.has("mid")){
                String text=o.optString("text","");
                if(text.length()<=1000)overlay.active.receive(o.optString("mid"),text);
            }
        }
        public void run(){
            int delay=1;
            while(session==this){
                boolean denied=false;
                try{
                    HttpURLConnection c=connect("/stream");stream=c;
                    c.setRequestProperty("Accept","text/event-stream");c.setReadTimeout(45000);
                    if(session!=this)return;
                    int code=c.getResponseCode();
                    denied=code==401||code==403;
                    if(code!=200)throw new IOException();
                    try(BufferedReader in=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"))){
                        String line,type="",data="";
                        while(session==this&&(line=in.readLine())!=null){
                            if(line.length()>32768)throw new IOException();
                            if(line.startsWith("event:"))type=line.substring(6).trim();
                            else if(line.startsWith("data:"))data=line.substring(5).trim();
                            else if(line.isEmpty()){
                                if(!data.isEmpty()){
                                    final String name=type;
                                    JSONObject item=new JSONObject(data);
                                    main.post(()->event(name,item));delay=1;
                                }
                                type="";data="";
                            }
                        }
                    }
                }catch(Exception ignored){}finally{disconnect();}
                if(session!=this)return;
                if(denied){main.post(()->state(false,"鉴权失败，请重新配置"));return;}
                main.post(()->state(false,"已断开 · 正在重连"));
                try{Thread.sleep(delay*1000L);}catch(InterruptedException e){return;}
                delay=Math.min(30,delay*2);
            }
        }
        JSONObject http(String path,String body)throws Exception{
            if(session!=this||!enabled)throw new IOException();
            HttpURLConnection c=connect(path);
            try{
                if(body!=null){
                    c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                    try(OutputStream out=c.getOutputStream()){out.write(body.getBytes("UTF-8"));}
                }
                if(c.getResponseCode()!=200)throw new IOException();
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buf=new byte[2048];int n;
                    while((n=in.read(buf))>0){if(out.size()+n>65536)throw new IOException();out.write(buf,0,n);}
                    return new JSONObject(out.toString("UTF-8"));
                }
            }finally{c.disconnect();}
        }
    }
    static void touch(String summary){
        StreamService s=current;if(s==null||!enabled)return;
        Session active=s.session;
        s.io.execute(()->{try{active.http("/touch",summary);}catch(Exception ignored){}});
    }
    static void request(HandWindow h,HandEditor editor,String line,String nonce){
        StreamService s=current;if(s==null||!enabled)return;
        Session active=s.session;
        s.io.execute(()->{
            JSONObject result=null;
            try{
                if(!h.closed)result=editor==null?active.http("/diy",null):
                    active.http("/send",new JSONObject().put("text",line).put("nonce",nonce).toString());
            }catch(Exception ignored){}
            final JSONObject answer=result;
            s.main.post(()->{
                if(s.session!=active||h.closed||h.service.active!=h||!enabled)return;
                if(!h.service.allowed()){h.service.hide("暂停");return;}
                if(editor==null){
                    if(answer!=null&&answer.optJSONArray("list")!=null)h.script("choices",answer.optJSONArray("list"));
                }else if(h.editor==editor&&editor.isShowing())editor.result(answer!=null&&answer.optBoolean("ok"));
            });
        });
    }
}
