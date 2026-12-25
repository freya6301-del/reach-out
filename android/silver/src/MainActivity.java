package org.example.reachout.silver;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.*;

public final class MainActivity extends Activity {
    private TextView status;
    private Button action(String text) {
        Button b=new Button(this);
        b.setText(text);
        panel.addView(b);
        return b;
    }
    private LinearLayout panel;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);
        panel=new LinearLayout(this);
        int p=Math.round(getResources().getDisplayMetrics().density*20);
        panel.setPadding(p,p,p,p);
        panel.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(panel);
        setContentView(scroll);
        TextView help=new TextView(this);
        help.setText("Reach Out · 小窗 A\n\n仅配合试验桌 B 使用。悬浮窗用于显示可拖动的小窗，通知用于随时收回。两项可随时撤销，不需要联网。\n");
        panel.addView(help);
        status=new TextView(this);
        panel.addView(status);
        Switch master=new Switch(this);
        master.setText("允许试验桌呼出小窗");
        master.setChecked(getSharedPreferences("options",0).getBoolean("enabled",false));
        master.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){
            public void onCheckedChanged(CompoundButton b,boolean enabled){
                getSharedPreferences("options",0).edit().putBoolean("enabled",enabled).apply();
                if(!enabled && SilverService.live!=null)SilverService.live.hide("开关已关");
            }
        });
        panel.addView(master);
        action("管理悬浮窗权限").setOnClickListener(new View.OnClickListener(){
            public void onClick(View v){
                Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()));
                try{startActivity(i);}catch(android.content.ActivityNotFoundException ex){
                    Toast.makeText(MainActivity.this,"请在系统设置中管理悬浮窗",Toast.LENGTH_LONG).show();
                }
            }
        });
        action("允许撤回通知").setOnClickListener(new View.OnClickListener(){
            public void onClick(View v){
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
            }
        });
        action("管理通知渠道").setOnClickListener(new View.OnClickListener(){
            public void onClick(View v){
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
            }
        });
    }
    @Override protected void onResume(){
        super.onResume();
        status.setText("悬浮窗："+(Settings.canDrawOverlays(this)?"已允许":"未允许")+" · 通知："+(getSystemService(NotificationManager.class).areNotificationsEnabled()?"已允许":"未允许")+"\n");
    }
}
