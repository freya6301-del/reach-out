package org.example.reachout;

import android.graphics.*;
import android.hardware.input.InputManager;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.FrameLayout;
import org.json.JSONObject;
import java.util.ArrayDeque;

/** One immutable usable-area window. Only the hit disk follows the hand. */
final class HandWindow extends FrameLayout {
    final SilverService service;
    final WebView web;
    final String document;
    final WindowManager.LayoutParams lp;
    final int width,height,left,top;
    final float density;
    final ArrayDeque<String> pending=new ArrayDeque<>();
    volatile boolean closed;boolean ready,held;
    boolean snoozing;
    private void setSnoozing(boolean enabled){
        if(closed||service.active!=this||snoozing==enabled)return;
        snoozing=enabled;
        service.restart();
    }
    final Runnable holdLimit=new Runnable(){public void run(){
        if(!closed&&held)service.hide("触摸超时");
    }};
    int cx,cy,radius;
    final Region tools=new Region();
    boolean toolGesture;
    long toolUp, replyUntil;
    HandEditor editor;
    final HandImeTail imeTail=new HandImeTail();
    void closingInput(){
        WindowInsets i=getRootWindowInsets();
        imeTail.close(SystemClock.elapsedRealtime(),i!=null&&i.isVisible(WindowInsets.Type.ime()));
    }
    boolean writing(){return editor!=null&&editor.ownsInput();}
    void script(String method,Object value){
        if(!closed&&ready)web.evaluateJavascript("window.Hand&&Hand."+method+"(JSON.parse("+JSONObject.quote(String.valueOf(value))+"))",null);
    }
    boolean canShowReply(){
        return !closed&&dockTop==0&&service.active==this&&editor==null&&ready&&web.isShown()&&web.getWindowVisibility()==VISIBLE
            &&service.allowed()&&!obstructed();
    }
    // /say may reach the stream before /send returns. Keep only a bounded
    // in-memory queue and release it after the sender receives an OK.
    final ArrayDeque<String[]> early=new ArrayDeque<>();
    void completeEdit(boolean sent){
        script("editing",JSONObject.quote(sent?"sent":"cancel"));
        while(!early.isEmpty()){
            String[] m=early.removeFirst();
            if(sent)receive(m[0],m[1]);
        }
    }
    void receive(String id,String text){
        if(editor!=null&&editor.sending&&early.size()<8){early.addLast(new String[]{id,text});return;}
        if(!canShowReply()||SystemClock.elapsedRealtime()>=replyUntil)return;
        try{script("reply",new JSONObject().put("mid",id).put("text",text));service.restart();}catch(Exception ignored){}
    }
    void setTools(String json){
        if(closed)return;
        tools.setEmpty();if(dockTop>0)return;
        try{
            org.json.JSONArray list=new org.json.JSONArray(json);
            if(list.length()>3)throw new IllegalArgumentException();
            for(int k=0;k<list.length();k++){
                org.json.JSONArray b=list.getJSONArray(k);
                int x=b.getInt(0),y=b.getInt(1),w=b.getInt(2)-x,h=b.getInt(3)-y;
                boolean tray=b.getInt(4)==1;
                if(w<=0||h<=0||x<0||y<0||w>(tray?451:47)||h>(tray?67:47)||(tray&&list.length()!=1))throw new IllegalArgumentException();
                Path path=new Path();
                path.addRoundRect(x*density,y*density,(x+w)*density,(y+h)*density,h*density/2,h*density/2,Path.Direction.CW);
                Region part=new Region();part.setPath(path,new Region(0,0,width,height));tools.op(part,Region.Op.UNION);
            }
        }catch(Exception invalid){tools.setEmpty();}
        region(cx,cy,radius);
    }
    int dockTop;
    boolean dockGesture;
    void parkAt(int y){
        if(closed||dockTop==y)return;
        dockTop=y;tools.setEmpty();hit(0,0,0);
        android.content.SharedPreferences pref=HandSettings.prefs(service);
        try{
            JSONObject data=new JSONObject().put("top",y)
                .put("ratio",pref.getFloat("park-x:"+service.host,.22f))
                .put("offset",pref.getInt("park-y:"+service.host,0));
            script("dock",data);
        }catch(Exception ignored){}
        service.restart();
    }
    boolean obstructed(){
        WindowInsets i=getRootWindowInsets();
        if(i==null||HandPolicy.blockedByInsets(service.host,false,i.isVisible(WindowInsets.Type.statusBars())))return true;
        boolean ime=imeTail.blocked(SystemClock.elapsedRealtime(),i.isVisible(WindowInsets.Type.ime()),writing());
        if(!ime){if(dockTop!=0)parkAt(0);return false;}
        if(!ready||editor!=null||held||!HandSettings.prefs(service).getBoolean("park",false))return true;
        int inset=i.getInsets(WindowInsets.Type.ime()).bottom;
        int bar=i.getInsets(WindowInsets.Type.navigationBars()).bottom;
        if(inset<=bar+6*density||height-inset<100*density)return true;
        parkAt(Math.round((height-inset)/density));
        return false;
    }
    int ovalX,ovalY;
    void hit(int x,int y,int r){ovalX=ovalY=0;region(x,y,r);}
    void region(int x,int y,int r){
        if(closed)return;
        if(dockTop>0){
            if(ovalX!=Math.round(21*density)||ovalY!=Math.round(7*density)||
                y+ovalY>dockTop*density||Math.min(x,width-x)<ovalX)r=0;
        }
        cx=x;cy=y;radius=r;
        AttachedSurfaceControl ctl=getRootSurfaceControl();
        if(ctl==null){
            if(isAttachedToWindow())post(new Runnable(){public void run(){if(!closed)service.hide("未取得触摸区");}});
            return;
        }
        Region touch=new Region();
        if(r>0){
            Path circle=new Path();
            if(ovalX>0)circle.addOval(x-ovalX,y-ovalY,x+ovalX,y+ovalY,Path.Direction.CW);
            else circle.addCircle(x,y,r,Path.Direction.CW);
            touch.setPath(circle,new Region(0,0,width,height));
        }
        touch.op(tools,Region.Op.UNION);
        if(editor!=null)touch.setEmpty();
        try{ctl.setTouchableRegion(touch);}catch(RuntimeException ex){
            post(new Runnable(){public void run(){if(!closed)service.hide("触摸区不可用");}});
        }
    }
    HandWindow(SilverService owner,WindowMetrics m)throws Exception{
        super(owner.layer);service=owner;
        density=getResources().getDisplayMetrics().density;
        Insets bars=m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
        left=bars.left;top=bars.top;
        width=m.getBounds().width()-left-bars.right;height=m.getBounds().height()-top-bars.bottom;
        if(width<250*density||height<300*density)throw new IllegalStateException();
        lp=new WindowManager.LayoutParams(width,height,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.LEFT|Gravity.TOP;lp.x=left;lp.y=top;lp.setFitInsetsTypes(0);lp.windowAnimations=0;
        InputManager input=owner.getSystemService(InputManager.class);
        if(input==null)throw new IllegalStateException("InputManager unavailable");
        float maxOpacity=input.getMaximumObscuringOpacityForTouch();
        if(!(maxOpacity>0f&&maxOpacity<=1f))throw new IllegalStateException("Invalid opacity limit");
        lp.alpha=maxOpacity;
        String js;
        try(java.io.InputStream in=owner.getAssets().open("hand.js");java.io.ByteArrayOutputStream buf=new java.io.ByteArrayOutputStream()){
            int n;byte[] data=new byte[8192];while((n=in.read(data))>0)buf.write(data,0,n);js=buf.toString("UTF-8");
        }
        web=new WebView(owner.layer);web.setBackgroundColor(Color.TRANSPARENT);
        web.setSoundEffectsEnabled(false);web.setHapticFeedbackEnabled(false);
        WebSettings settings=web.getSettings();
        settings.setBlockNetworkLoads(true);settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                if(!closed)service.hide("画面退出");return true;
            }
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            public void onPageFinished(WebView v,String url){
                if(closed)return;
                ready=true;while(!pending.isEmpty())deliver(pending.removeFirst());
            }
        });
        web.addJavascriptInterface(new Bridge(),"NativeHand");
        addView(web,new FrameLayout.LayoutParams(width,height));
        String html="<meta name=viewport content='width=device-width,initial-scale=1,user-scalable=no'><meta http-equiv=Content-Security-Policy content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'\"><style>body{margin:0;overflow:hidden;background:transparent}</style><body><script>"+js+"</script></body>";
        document=html;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_OUTSIDE){
            if(!tools.isEmpty())script("outside","null");
            return false;
        }
        if(closed||editor!=null)return false;
        if(action==MotionEvent.ACTION_DOWN){
            if(!service.allowed()||obstructed())return false;
            toolGesture=tools.contains((int)e.getX(),(int)e.getY());
        }
        if(action==MotionEvent.ACTION_DOWN)dockGesture=dockTop>0;
        if(dockGesture){
            if(action==MotionEvent.ACTION_DOWN&&(radius<=0||Math.hypot(e.getX()-cx,e.getY()-cy)>radius+1))return false;
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)dockGesture=false;
            return dockTop>0&&super.dispatchTouchEvent(e);
        }
        if(toolGesture){
            if(action==MotionEvent.ACTION_UP){toolUp=SystemClock.elapsedRealtime();service.restart();}
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)toolGesture=false;
            return super.dispatchTouchEvent(e);
        }
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&
                (radius<=0||Math.hypot(e.getX()-cx,e.getY()-cy)>radius+1))return false;
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&!service.allowed()){service.hide("暂停");return false;}
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN||e.getActionMasked()==MotionEvent.ACTION_UP)service.restart();
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
            setSnoozing(false);
            removeCallbacks(holdLimit);postDelayed(holdLimit,60000);held=true;
            hit(Math.round(e.getX()),Math.round(e.getY()),Math.round(86*density));
        }
        if(held&&e.getActionMasked()==MotionEvent.ACTION_MOVE&&e.getPointerCount()==1){
            int x=Math.round(e.getX()),y=Math.round(e.getY());
            if(Math.hypot(x-cx,y-cy)>12*density)hit(x,y,Math.round(86*density));
        }
        if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL){
            held=false;removeCallbacks(holdLimit);
            hit(Math.round(e.getX()),Math.round(e.getY()),Math.round(32*density));
        }
        boolean handled=super.dispatchTouchEvent(e);
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
            if(!handled){held=false;removeCallbacks(holdLimit);hit(0,0,0);}
        }
        return handled;
    }
    void attach(){
        service.wm.addView(this,lp);
        // Empty while the WebView boots. Do not let the whole layer accept input.
        hit(0,0,0);
        post(new Runnable(){public void run(){
            if(!closed)web.loadData(android.util.Base64.encodeToString(document.getBytes(java.nio.charset.StandardCharsets.UTF_8),android.util.Base64.NO_WRAP),"text/html","base64");
        }});
    }
    @Override protected void onMeasure(int w,int h){
        setMeasuredDimension(MeasureSpec.getSize(w),MeasureSpec.getSize(h));
        web.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        web.layout(0,0,width,height);
        region(cx,cy,radius);
    }
    void command(JSONObject c){
        String raw=c.toString();if(raw.length()>32768||closed)return;
        if(ready)deliver(raw);else if(pending.size()<12)pending.addLast(raw);
    }
    void deliver(String json){
        web.evaluateJavascript("window.Hand&&Hand.move(JSON.parse("+JSONObject.quote(json)+"))",null);
    }
    void dispose(){
        closed=true;if(editor!=null)editor.dismiss();removeCallbacks(holdLimit);pending.clear();early.clear();
        try{service.wm.removeView(this);}catch(RuntimeException ignored){}
        removeView(web);web.removeJavascriptInterface("NativeHand");web.stopLoading();web.destroy();
    }
    final class Bridge {
        @JavascriptInterface public void parkHit(final int x,final int y){
            service.main.post(new Runnable(){public void run(){
                if(closed||dockTop<=0||editor!=null)return;
                ovalX=Math.round(21*density);ovalY=Math.round(7*density);
                region(Math.round(x*density),Math.round(y*density),ovalX);
            }});
        }
        @JavascriptInterface public void park(final double ratio,final int offset){
            service.main.post(new Runnable(){public void run(){
                if(closed||dockTop==0||service.host==null||!service.allowed())return;
                if(!Double.isFinite(ratio)||ratio<0||ratio>1)return;
                HandSettings.prefs(service).edit().putFloat("park-x:"+service.host,(float)ratio)
                    .putInt("park-y:"+service.host,Math.min(dockTop,Math.max(0,offset))).apply();
            }});
        }
        @JavascriptInterface public void tools(final String json){
            if(json!=null&&json.length()<256)post(new Runnable(){public void run(){setTools(json);}});
        }
        @JavascriptInterface public void compose(final String tint){
            service.main.post(new Runnable(){public void run(){
                if(closed)return;
                if(editor!=null||toolUp==0||SystemClock.elapsedRealtime()-toolUp>850||!service.allowed()||obstructed()||dockTop>0){
                    script("editing",JSONObject.quote("cancel"));return;
                }
                toolUp=0;
                try{
                    editor=new HandEditor(HandWindow.this,tint);
                    hit(0,0,0);editor.open();
                }catch(RuntimeException ex){service.hide("写字条不可用");}
            }});
        }
        @JavascriptInterface public void skins(){
            service.main.post(new Runnable(){public void run(){
                if(!closed&&service.allowed())HandEditor.request(HandWindow.this,null,null,null);
            }});
        }
        @JavascriptInterface public void snooze(final boolean enabled){
            service.main.post(new Runnable(){public void run(){setSnoozing(enabled);}});
        }
        @JavascriptInterface public void oval(final int x,final int y,final boolean horizontal){
            service.main.post(new Runnable(){public void run(){
                if(closed||held||dockTop>0||editor!=null)return;
                ovalX=Math.round((horizontal?41:15)*density);
                ovalY=Math.round((horizontal?15:41)*density);
                region(Math.round(x*density),Math.round(y*density),Math.max(ovalX,ovalY));
            }});
        }
        @JavascriptInterface public void hit(final int x,final int y,final int r){
            service.main.post(new Runnable(){public void run(){
                if(!closed&&!held&&dockTop==0)HandWindow.this.hit(Math.round(x*density),Math.round(y*density),Math.round(Math.min(44,Math.max(0,r))*density));
            }});
        }
        @JavascriptInterface public void end(){service.main.post(new Runnable(){public void run(){if(!closed)service.hide("已收回");}});}
        @JavascriptInterface public void touch(final String raw){
            if(raw==null||raw.length()>2048)return;
            service.main.post(new Runnable(){public void run(){
                if(closed||!service.allowed())return;
                try{
                    JSONObject data=new JSONObject(raw);
                    String end=data.optString("end");
                    if(!end.matches("busy|up|melt"))return;
                    StreamService.touch(data.toString());
                    if("busy".equals(end))service.retreat();
                }catch(Exception ignored){}
            }});
        }
    }
}
