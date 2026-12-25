package org.example.reachout;

/** A transient foreground cursor. Confined to the usage worker; no history is persisted. */
final class HandForeground {
    static final long RANGE=6*60*60*1000L, OVERLAP=3000L;
    // UsageEvents.Event numeric values: ACTIVITY_RESUMED, ACTIVITY_PAUSED,
    // SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, ACTIVITY_STOPPED, DEVICE_SHUTDOWN.
    static final int RESUMED=1, PAUSED=2, SCREEN_OFF=16, LOCKED=17, STOPPED=23, SHUTDOWN=26;
    private String pkg,screen;
    private long at,lastQuery;
    void reset(){pkg=screen=null;at=lastQuery=0;}
    long begin(long now){
        if(lastQuery==0||now<lastQuery||now-lastQuery>=RANGE){
            reset();return Math.max(0,now-RANGE);
        }
        return Math.max(0,lastQuery-OVERLAP);
    }
    void finish(long now){lastQuery=now;}
    void accept(int type,String app,String page,long ts){
        if(ts<at)return;
        if(type==RESUMED){
            at=ts;pkg=app;screen=page;
        }else if(type==LOCKED||type==SCREEN_OFF||type==SHUTDOWN||
                 (type==PAUSED&&pkg!=null&&pkg.equals(app)&&(page==null||page.equals(screen)))){
            at=ts;pkg=screen=null;
        }
        // STOPPED can belong to an older instance of the same activity.
    }
    String eligible(long now){
        return HandPolicy.candidate(pkg,screen,now-at)?pkg:null;
    }
}
