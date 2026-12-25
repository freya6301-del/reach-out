package org.example.reachout;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

public final class HandSettings extends Activity {
    private TextView status;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("hand_display_v1",MODE_PRIVATE);}
    static boolean access(Context c){
        try{return c.getSystemService(AppOpsManager.class).unsafeCheckOpNoThrow(
          AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;}
        catch(RuntimeException e){return false;}
    }
    static String eligible(Context c,HandForeground cursor){
        SharedPreferences p=prefs(c);
        if(!p.getBoolean("consent",false)||!access(c)){cursor.reset();return null;}
        try{
            long now=System.currentTimeMillis();
            UsageEvents stream=c.getSystemService(UsageStatsManager.class).queryEvents(cursor.begin(now),now+1);
            if(stream==null){cursor.reset();return null;}
            UsageEvents.Event e=new UsageEvents.Event();
            while(stream.hasNextEvent()){
                if(!stream.getNextEvent(e)){cursor.reset();return null;}
                cursor.accept(e.getEventType(),e.getPackageName(),e.getClassName(),e.getTimeStamp());
            }
            cursor.finish(now);
            String pkg=cursor.eligible(now);
            return pkg!=null&&chosen(c,pkg)?pkg:null;
        }catch(RuntimeException e){cursor.reset();return null;}
    }
    static boolean chosen(Context c,String pkg){
        return !pkg.equals(c.getPackageName())&&prefs(c).getStringSet("allowed",java.util.Collections.<String>emptySet()).contains(pkg);
    }
    private EditText url,key;
    private LinearLayout page;
    private void label(String s){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(16);v.setPadding(0,18,0,12);page.addView(v);
    }
    private void button(String name,final Runnable action){
        Button b=new Button(this);b.setText(name);
        b.setOnClickListener(new android.view.View.OnClickListener(){public void onClick(android.view.View v){
            try{action.run();}catch(RuntimeException ex){status.setText("系统拒绝操作，请在设置中检查权限");}
        }});page.addView(b);
    }
    private EditText entry(String hint,int type){
        EditText v=new EditText(this);v.setHint(hint);v.setSingleLine(true);v.setInputType(type);
        v.setSaveEnabled(false);v.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        page.addView(v);return v;
    }
    private void stopLocal(){
        prefs(this).edit().putBoolean("consent",false).apply();
        if(SilverService.live!=null)SilverService.live.hide("已停止");
        stopService(new Intent(this,StreamService.class));
    }
    private void startLocal(){
        if(!Settings.canDrawOverlays(this)||!access(this)||!getSystemService(NotificationManager.class).areNotificationsEnabled()){
            status.setText("请先开启下方三项权限");return;
        }
        if(prefs(this).getStringSet("allowed",java.util.Collections.<String>emptySet()).isEmpty()){
            status.setText("请先选择允许的应用");return;
        }
        try{
            String t=key.getText().toString().trim();
            LocalConfig cfg;
            if(t.isEmpty()){
                cfg=LocalConfig.read(this);
                if(!cfg.base.equals(Endpoint.parse(url.getText().toString())))throw new IllegalArgumentException();
            }else cfg=new LocalConfig(url.getText().toString(),t);
            cfg.save(this);key.setText("");url.setText(cfg.base);
        }catch(Exception ex){status.setText("请核对 HTTPS 地址与 token；换地址必须重填 token");return;}
        prefs(this).edit().putBoolean("consent",true).apply();
        startForegroundService(new Intent(this,StreamService.class));
        status.setText("连接中，请看常驻通知");
    }
    private void pick(){
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        final java.util.Map<String,String> apps=new java.util.TreeMap<>();
        for(android.content.pm.ResolveInfo r:getPackageManager().queryIntentActivities(launcher,0)){
            String id=r.activityInfo.packageName;
            if(!id.equals(getPackageName()))apps.put(id,r.loadLabel(getPackageManager()).toString());
        }
        final String[] ids=apps.keySet().toArray(new String[0]), titles=new String[ids.length];
        final boolean[] selected=new boolean[ids.length];
        for(int i=0;i<ids.length;i++){titles[i]=apps.get(ids[i])+"\n"+ids[i];selected[i]=chosen(this,ids[i]);}
        new AlertDialog.Builder(this).setTitle("只选非敏感应用").setMultiChoiceItems(titles,selected,new DialogInterface.OnMultiChoiceClickListener(){
            public void onClick(DialogInterface d,int i,boolean on){selected[i]=on;}
        }).setNegativeButton("取消",null).setPositiveButton("保存",new DialogInterface.OnClickListener(){
            public void onClick(DialogInterface d,int which){
                java.util.Set<String> set=new java.util.HashSet<>();
                for(int i=0;i<ids.length;i++)if(selected[i])set.add(ids[i]);
                prefs(HandSettings.this).edit().putStringSet("allowed",set).apply();
                if(SilverService.live!=null)SilverService.live.hide("更新名单");
                status.setText("已选 "+set.size()+" 个应用");
            }
        }).show();
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView sc=new ScrollView(this);page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(20*getResources().getDisplayMetrics().density);page.setPadding(pad,pad,pad,pad);sc.addView(page);setContentView(sc);
        label("Reach Out · 跨应用水珠\n仅连接可信的个人服务端。启动后在所选应用上显示互动小窗，发送写字条和手势汇总。使用情况访问只用于本机判断前台，不读屏、不上传应用名。付款、密码、自绘键盘等可能识别不到，勿选敏感应用。");
        url=entry("HTTPS 地址，含 /hand",17);key=entry("token（保留原值请留空）",129);
        try{url.setText(LocalConfig.read(this).base);}catch(Exception ignored){}
        status=new TextView(this);page.addView(status);
        CheckBox park=new CheckBox(this);
        park.setText("键盘打开时允许已显示的水珠停靠（可拖动，不读输入；敏感页面可能识别不到）");
        park.setChecked(prefs(this).getBoolean("park",false));
        park.setOnCheckedChangeListener((v,on)->prefs(this).edit().putBoolean("park",on).apply());
        page.addView(park);
        button("选择允许的应用",this::pick);
        button("1 · 显示在其他应用上层",()->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,android.net.Uri.parse("package:"+getPackageName()))));
        button("2 · 使用情况访问",()->startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        button("3 · 通知",()->{
            if(checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
            else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
        });
        button("保存并启动本机接收",this::startLocal);
        button("停止本机接收",()->{stopLocal();status.setText("本机已停止");});
        button("停止并清除本机配置",()->{
            stopLocal();park.setChecked(false);prefs(this).edit().clear().apply();url.setText("");key.setText("");
            status.setText(LocalConfig.clear(this)?"本机配置已清除":"无法删除配置，请在系统设置清除数据");
        });
        label("先启动，再切到所选应用。双敲水珠打开菜单；通知可随时收回。服务端总开关独立，关闭后本机也不显示。");
    }
    @Override protected void onResume(){
        super.onResume();
        if(SilverService.live!=null)SilverService.live.hide("设置");
        status.setText("悬浮窗 "+(Settings.canDrawOverlays(this)?"✓":"×")+" · 使用情况 "+(access(this)?"✓":"×")+" · 通知 "+(getSystemService(NotificationManager.class).areNotificationsEnabled()?"✓":"×"));
    }
}
