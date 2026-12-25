package org.example.reachout.silver;
import android.app.*;
import android.os.*;
import android.graphics.*;
import android.view.*;
import android.content.*;
import android.media.AudioManager;
import android.hardware.display.DisplayManager;
public final class SilverService extends Service {
    static SilverService live;
    final Handler main=new Handler(Looper.getMainLooper());
    final String channel="silver_safe";
    WindowManager wm;
    Context layer;
    NotificationManager nm;
    Drop active;
    Messenger peer;
    long draws;
    int serial,skin;
    Bundle options=new Bundle();
    private final Gestures.Pocket pocket=new Gestures.Pocket();
    private boolean enabled(){return getSharedPreferences("options",0).getBoolean("enabled",false);}
    private void loadOptions(Bundle input){
        options=new Bundle();
        for(String k:new String[]{"shape","eye","mouth"})options.putInt(k,input.getInt(k));
        options.putString("col",input.getString("col","#FFD1DC"));
        pocket.clear();
        String rows=input.getString("then","");
        if(rows.length()>1000)return;
        for(String row:rows.split("\n")){
            int split=row.indexOf(':');if(split<1)continue;
            String k=row.substring(0,split).trim();
            if(k.matches("poke|pinch|scrub|hold|pull|press|up|melt|busy"))
                pocket.add(k,row.substring(split+1).trim());
        }
    }
    final java.util.concurrent.atomic.AtomicLong gpu=new java.util.concurrent.atomic.AtomicLong();
    static final int SHOW=10,HIDE=11;
    private final Messenger incoming=new Messenger(new Handler(Looper.getMainLooper()){
        @Override public void handleMessage(Message m){
            if(getPackageManager().checkSignatures(m.sendingUid,android.os.Process.myUid())!=android.content.pm.PackageManager.SIGNATURE_MATCH)return;
            if(m.what==HIDE){hide("试验桌已收起");return;}
            if(m.what!=SHOW||m.arg1<0||m.arg1>3||m.replyTo==null)return;
            if(m.arg2<0||m.arg2>11)return;
            hide("换边");skin=m.arg2;peer=m.replyTo;
            if(!enabled()){report("请先在 A 打开总开关");return;}
            loadOptions(m.getData());
            show(m.arg1);
        }
    });
    public IBinder onBind(Intent i){return incoming.getBinder();}
    public boolean onUnbind(Intent i){hide("已离开");peer=null;return false;}
    public void onDestroy(){hide("结束");main.removeCallbacksAndMessages(null);live=null;super.onDestroy();}
    public void onCreate(){
        super.onCreate();live=this;
        nm=getSystemService(NotificationManager.class);
        NotificationChannel nc=new NotificationChannel(channel,"银滴撤回",NotificationManager.IMPORTANCE_LOW);
        nc.enableVibration(false);nc.setSound(null,null);nm.createNotificationChannel(nc);
        Display display=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        layer=createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
        wm=layer.getSystemService(WindowManager.class);
    }
    boolean allowed(){
        int mode=getSystemService(AudioManager.class).getMode();
        NotificationChannel nc=nm.getNotificationChannel(channel);
        return enabled()&&mode==AudioManager.MODE_NORMAL&&getSystemService(PowerManager.class).isInteractive()
            && !getSystemService(KeyguardManager.class).isKeyguardLocked()
            &&android.provider.Settings.canDrawOverlays(this)&&nm.areNotificationsEnabled()
            && nc!=null&&nc.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    void report(String text){
        if(peer==null)return;
        Message m=Message.obtain();Bundle b=new Bundle();b.putString("note",text);b.putBoolean("active",active!=null);m.setData(b);
        try{peer.send(m);}catch(RemoteException ignored){}
    }
    void hide(String why){pocket.clear();options.clear();if(active!=null)active.close(why);}
    int dp(int n){return Math.round(n*layer.getResources().getDisplayMetrics().density);}
    final Runnable expiry=new Runnable(){public void run(){hide("超时");}};
    void show(int side){
        if(!allowed()){hide("不可用");report("先检查 A 的本机权限、通话和锁屏状态");return;}
        WindowMetrics metrics=wm.getCurrentWindowMetrics();
        WindowInsets wi=metrics.getWindowInsets();
        if(wi.isVisible(WindowInsets.Type.ime())){hide("键盘");report("键盘展开，不显示");return;}
        Insets g=wi.getInsets(WindowInsets.Type.systemGestures()|WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        Rect screen=metrics.getBounds();
        int s=dp(58);
        int[] area=DropMath.bounds(screen.width(),screen.height(),s,dp(6),Math.max(dp(26),g.left),Math.max(dp(42),g.top),Math.max(dp(26),g.right),Math.max(dp(32),g.bottom));
        if(area==null){hide("屏幕");report("空间不足");return;}
        PendingIntent pi=PendingIntent.getBroadcast(this,32,new Intent(this,Stop.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        try{
            nm.notify(32,new Notification.Builder(this,channel).setSmallIcon(android.R.drawable.ic_menu_close_clear_cancel)
               .setContentTitle("收回银滴").setContentText("点此立即移除测试小窗").setContentIntent(pi)
               .setOnlyAlertOnce(true).setOngoing(true).setTimeoutAfter(16000).build());
            active=new Drop(s,area,DropMath.place(area,side,.55f));serial++;
            wm.addView(active,active.params);
            main.postDelayed(expiry,15000);
            report("小窗已出现 · 往任意边快甩 / 通知收回");
        }catch(RuntimeException e){hide("小窗不可用");nm.cancel(32);report("小窗不可用");}
    }
    final class Drop extends android.widget.FrameLayout {
        Surface surface;
        final Gestures gesture=new Gestures();
        int grabs;
        float heat;
        final Runnable summary=new Runnable(){
            public void run(){
                if(active==Drop.this&&!held){report("本轮手势 "+grabs+" 次");grabs=0;}
            }
        };
        String answer(String k){
            String line=pocket.take(k);
            if(line==null&&!k.equals("busy")&&!k.equals("melt"))line=pocket.take("up");
            return k+(line==null?"":" · "+line);
        }
        void finishGrab(){
            String k=gesture.kind(SystemClock.uptimeMillis());
            report(answer(k));grabs++;
            removeCallbacks(summary);postDelayed(summary,pocket.delay());
        }
        public boolean onInterceptTouchEvent(MotionEvent e){return true;}
        final int s; final int[] area,home;
        final WindowManager.LayoutParams params;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);

        final Runnable timeout=new Runnable(){public void run(){close("到时收起");}};
        final Runnable melt=new Runnable(){public void run(){
            if(active==Drop.this&&held){held=false;melting=true;report(answer("melt"));if(surface!=null)surface.setVisibility(GONE);start=SystemClock.uptimeMillis();invalidate();}
        }};
        long start=SystemClock.uptimeMillis(),lastTime;
        boolean held,melting,spring,entered;
        float vy;float downX,downY,lastX,lastY,stillX,stillY,velocity,squash;
        int baseX,baseY;
        Drop(int size,int[] bounds,int[] pos){
            super(layer);s=size;home=pos;area=bounds;
            params=new WindowManager.LayoutParams(s,s,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
            params.gravity=Gravity.TOP|Gravity.LEFT;
            params.setFitInsetsTypes(0);params.x=home[0];params.y=home[1];params.windowAnimations=0;
            setWillNotDraw(false);
            surface=new Surface(layer,skin,options,new Runnable(){public void run(){
                if(active==Drop.this&&surface!=null){surface.setVisibility(GONE);surface=null;invalidate();report("着色器不可用，退回银滴");}
            }},gpu);
            addView(surface,new android.widget.FrameLayout.LayoutParams(-1,-1));
            setHapticFeedbackEnabled(false);setSoundEffectsEnabled(false);
            p.setShader(new RadialGradient(-.26f,-.43f,1.53f,new int[]{0xffffffff,0xffd8e1ef,0xff8b9db6,0xfff5fbff,0xff64778c,0xffd5e5f6},new float[]{0,.23f,.48f,.53f,.79f,1},Shader.TileMode.CLAMP));
        }
        void move(int x,int y){
            x=DropMath.clamp(x,area[0],area[2]);y=DropMath.clamp(y,area[1],area[3]);
            if(x==params.x&&y==params.y)return;
            params.x=x;params.y=y;try{wm.updateViewLayout(this,params);}catch(RuntimeException e){close("已停止");}
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(active!=this||melting)return true;
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&!allowed()){close("状态变化");return true;}
            float x=e.getRawX(),y=e.getRawY(),d=getResources().getDisplayMetrics().density;
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    removeCallbacks(summary);gesture.start(x/d,y/d,e.getEventTime());heat=0;
                    entered=held=true;spring=false;velocity=vy=0;
                    downX=lastX=stillX=x;downY=lastY=stillY=y;lastTime=e.getEventTime();baseX=params.x;baseY=params.y;
                    removeCallbacks(timeout);postDelayed(melt,1500);squash=.1f;break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    removeCallbacks(melt);
                    gesture.span((float)Math.hypot(x-e.getRawX(1),y-e.getRawY(1))/d);break;
                case MotionEvent.ACTION_POINTER_UP:
                    removeCallbacks(melt);break;
                case MotionEvent.ACTION_MOVE:
                    if(!held)break;
                    gesture.move(x/d,y/d);heat=gesture.heat();
                    if(e.getPointerCount()>1){
                        gesture.span((float)Math.hypot(x-e.getRawX(1),y-e.getRawY(1))/d);
                        removeCallbacks(melt);break;
                    }
                    float dt=Math.max(1,e.getEventTime()-lastTime);
                    vy=.4f*vy+.6f*(y-lastY)*1000f/dt;velocity=.4f*velocity+.6f*(x-lastX)*1000f/(dt*d);
                    squash=Math.min(.21f,.08f+Math.abs(velocity)/5200f);
                    if(Math.hypot(x-stillX,y-stillY)>5*d){stillX=x;stillY=y;removeCallbacks(melt);postDelayed(melt,1500);}
                    lastX=x;lastY=y;lastTime=e.getEventTime();
                    move(baseX+Math.round(x-downX),baseY+Math.round(y-downY));break;
                case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(melt);held=false;
                    if(e.getActionMasked()==MotionEvent.ACTION_UP&&e.getEventTime()-lastTime<130&&DropMath.busy(x-downX,y-downY,velocity*d,vy,x,y,wm.getCurrentWindowMetrics().getBounds().width(),wm.getCurrentWindowMetrics().getBounds().height(),d)){
                        close(answer("busy"));return true;
                    }
                    if(e.getActionMasked()==MotionEvent.ACTION_UP)finishGrab();
                    else if(grabs>0)postDelayed(summary,pocket.delay());
                    baseX=params.x;baseY=params.y;spring=true;start=SystemClock.uptimeMillis();
                    postDelayed(timeout,10000);break;
            }
            invalidate();return true;
        }
        void sphere(Canvas c,float x,float y,float rx,float ry){
            c.save();c.translate(x,y);c.scale(rx,ry);c.drawCircle(0,0,1,p);c.restore();
        }
        @Override protected void onDraw(Canvas c){
            draws++;
            if(active!=this)return;
            // FrameLayout draws its children after onDraw on the same canvas.
            int checkpoint=c.save();
            try { drawDrop(c); }
            finally { c.restoreToCount(checkpoint); }
        }
        private void drawDrop(Canvas c){
            float t=(SystemClock.uptimeMillis()-start)/1000f;
            if(melting||surface==null){
                c.translate(s*.5f,s*.5f);
                c.scale(s*.44f,s*.44f);
            }
            if(melting){
                float f=Math.min(1,t/.42f);
                for(int k=0;k<6;k++){double a=k*Math.PI/3;
                    float r=(1-f)*.42f;
                    sphere(c,(float)Math.cos(a)*f,(float)Math.sin(a)*f,r+.001f,r+.001f);
                }
                if(f>=1){post(new Runnable(){public void run(){close("按化");}});return;}
                postInvalidateOnAnimation();return;
            }
            if(spring){
                float m=(float)(Math.exp(-9*t)*Math.cos(13*t));
                if(t>.52f){spring=false;m=0;}
                move(home[0]+Math.round((baseX-home[0])*m),home[1]+Math.round((baseY-home[1])*m));
                squash=.15f*m;
            }
            float progress=1;
            if(!entered){
                float k=Math.min(1,t/.24f);float a=.12f+.88f*(1-(1-k)*(1-k)*(1-k));
                progress=a;if(surface==null)c.scale(a,a);entered=k>=1;
            }
            if(surface!=null)surface.drawShape(progress,squash,held,heat);
            else {
            if(held){sphere(c,-.65f*velocity/(Math.abs(velocity)+350),.15f,.43f,.36f);}
            sphere(c,0,0,.91f+squash,.99f-squash);
            }
            if(!entered||spring)postInvalidateOnAnimation();
        }

        void close(final String why){
            if(active!=this)return;
            active=null;pocket.clear();options.clear();removeCallbacks(summary);removeCallbacks(timeout);removeCallbacks(melt);main.removeCallbacks(expiry);
            try{wm.removeView(this);}catch(RuntimeException ignored){}
            nm.cancel(32);
            final int id=serial;final long at=draws+gpu.get();
            report(why+" · 已撤窗");
            main.postDelayed(new Runnable(){public void run(){
                if(serial==id&&active==null)report(why+" · 1.5 秒新增绘制 "+(draws+gpu.get()-at));
            }},1500);
        }
    }
}
