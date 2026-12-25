package org.example.reachout.desk;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.graphics.*;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Activity {
    Spinner skin;
    final Options options=new Options();
    LinearLayout root;
    TextView state,stats;
    WindowManager wm;
    boolean active,bound;
    android.os.Messenger service;
    final android.os.Messenger reply=new android.os.Messenger(new android.os.Handler(android.os.Looper.getMainLooper()){
        public void handleMessage(android.os.Message m){
            active=m.getData().getBoolean("active");state.setText(m.getData().getString("note"));
        }
    });
    final android.content.ServiceConnection connection=new android.content.ServiceConnection(){
        public void onServiceConnected(android.content.ComponentName c,android.os.IBinder binder){
            service=new android.os.Messenger(binder);state.setText("已连接银滴 A，点一条边试试");
        }
        public void onServiceDisconnected(android.content.ComponentName c){service=null;active=false;state.setText("已断开");}
    };
    WindowInsets prior;
    int taps,backs;
    int dp(float d){return Math.round(d*getResources().getDisplayMetrics().density);}
    TextView text(String s,int size){
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(0xff203149);
        t.setPadding(dp(12),dp(5),dp(12),dp(5));root.addView(t);return t;
    }
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        wm=getWindowManager();
        getWindow().setDecorFitsSystemWindows(false);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xffeef2f6);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener(){
            public WindowInsets onApplyWindowInsets(View v, WindowInsets i){
                Insets bars=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                root.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                if(active&&!i.equals(prior))signal(11,0);
                prior=i;
                return i;
            }});
        setContentView(root);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            new android.window.OnBackInvokedCallback(){public void onBackInvoked(){onBackPressed();}});
        text("Reach Out   /   银滴实验室",22);
        text("选边 → 点旁边的格子 → 试系统返回。揉动后松手回弹，静按化开，往边缘快甩收起。仅覆盖试验桌。",14);
        skin=new Spinner(this);
        skin.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"银","珠","墨","猫爪","泡","蜜","白狗爪","雪","云","幽灵","星","自捏"}));
        LinearLayout tools=new LinearLayout(this);
        root.addView(tools);
        tools.addView(skin,new LinearLayout.LayoutParams(0,-2,1));
        Button edit=new Button(this);edit.setText("捏一个 / 揣话");
        edit.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
            skin.setSelection(11);options.show(MainActivity.this);
        }});
        tools.addView(edit);
        LinearLayout buttons=new LinearLayout(this);root.addView(buttons);
        String[] labels={"左","右","上","下","收起"};
        for(int n=0;n<5;n++){
            final int which=n;
            Button btn=new Button(this);btn.setText(labels[n]);btn.setSoundEffectsEnabled(false);btn.setHapticFeedbackEnabled(false);
            btn.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
                if(which==4)signal(11,0);
                if(which<4)show(which);
            }});
            buttons.addView(btn,new LinearLayout.LayoutParams(0,dp(50),1));
        }
        state=text("未创建银滴窗口",14);stats=text("",14);counts();
        for(int r=0;r<6;r++){
            LinearLayout row=new LinearLayout(this);root.addView(row,new LinearLayout.LayoutParams(-1,0,1));
            for(int c=0;c<5;c++){
                final TextView tile=new TextView(this); tile.setGravity(Gravity.CENTER);
                tile.setText("·");tile.setTextColor(0xff41556c);tile.setTextSize(17);
                tile.setBackgroundColor((r+c)%2==0?0xffdbe4ee:0xffe7edf4);
                tile.setSoundEffectsEnabled(false);tile.setHapticFeedbackEnabled(false);
                tile.setOnClickListener(new View.OnClickListener(){int hits;
                    public void onClick(View v){tile.setText(""+(++hits));taps++;counts();}
                });
                row.addView(tile,new LinearLayout.LayoutParams(0,-1,1));
            }
        }
    }
    void counts(){stats.setText("底层点击 "+taps+"    系统返回 "+backs+"    试验桌 B ");}

    void signal(int type,int side){
        if(service==null){state.setText("请检查是否已安装 A");return;}
        android.os.Message m=android.os.Message.obtain();m.what=type;m.arg1=side;m.arg2=skin.getSelectedItemPosition();m.replyTo=reply;
        if(type==10)m.setData(new Bundle(options.data));
        try{service.send(m);}catch(android.os.RemoteException e){state.setText("试验服务断开");}
    }
    void show(int side){
        String reason=null;
        if(!hasWindowFocus())reason="试验桌未获得焦点，请回到本页再试";
        else if(isInMultiWindowMode())reason="分屏中，请恢复单窗口";
        else if(isInPictureInPictureMode())reason="画中画中，请先退出画中画";
        else if(prior==null)reason="还没读到屏幕边界，请稍后再点";
        else if(prior.isVisible(WindowInsets.Type.ime()))reason="键盘展开，请先收起";
        else if(!prior.isVisible(WindowInsets.Type.statusBars()))reason="全屏中，请先显示状态栏";
        if(reason!=null){state.setText(reason);return;}
        state.setText("正在请求小窗…");
        signal(10,side);
    }
    @Override protected void onStart(){
        super.onStart();
        android.content.Intent intent=new android.content.Intent().setClassName("org.example.reachout.silver","org.example.reachout.silver.SilverService");
        try{bound=bindService(intent,connection,BIND_AUTO_CREATE);}catch(SecurityException e){bound=false;}
        if(!bound)state.setText("请先安装配套的银滴 A");
    }
    @Override public void onBackPressed(){if(active){backs++;counts();signal(11,0);}else finish();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus&&service!=null)signal(11,0);}
    @Override protected void onPause(){if(service!=null)signal(11,0);super.onPause();}
    @Override protected void onStop(){if(bound){unbindService(connection);bound=false;}service=null;active=false;super.onStop();}
}
