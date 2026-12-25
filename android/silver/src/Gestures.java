package org.example.reachout.silver;

import java.util.ArrayDeque;
import java.util.HashMap;

/** All distances in dp; retain only running aggregates, never a pointer trace. */
final class Gestures {
    private float x,y,dx,dy,startX,startY,initialSpan,length;
    private int reversals;
    private long began;
    private boolean pinched;
    private double turn;

    void start(float x,float y,long now){
        this.x=startX=x;this.y=startY=y;began=now;
        dx=dy=length=initialSpan=0;reversals=0;turn=0;pinched=false;
    }
    void span(float distance){
        if(initialSpan<2)initialSpan=distance;
        else if(Math.abs(distance/initialSpan-1)>.13f)pinched=true;
    }
    void move(float nextX,float nextY){
        float a=nextX-x,b=nextY-y;
        double part=Math.hypot(a,b);
        if(part<3)return;
        if(dx!=0||dy!=0){
            double angle=Math.atan2(dx*b-dy*a,dx*a+dy*b);
            if(Math.abs(angle)>2.5)reversals++;
            else turn+=angle;
        }
        length+=part;x=nextX;y=nextY;dx=a;dy=b;
    }
    String kind(long now){
        if(pinched)return "pinch";
        if(length<10)return now-began<320?"poke":"press";
        if(reversals>=2)return "scrub";
        if(Math.abs(turn)>3.9)return "hold";
        if(length>=36&&Math.hypot(x-startX,y-startY)>.78*length)return "pull";
        return "hold";
    }
    float heat(){return reversals<2?0:Math.min(1f,length/430f);}

    static final class Pocket {
        private final HashMap<String,ArrayDeque<String>> lines=new HashMap<>();
        void add(String key,String value){
            if(value==null||value.trim().isEmpty())return;
            ArrayDeque<String> q=lines.get(key);
            if(q==null){q=new ArrayDeque<>();lines.put(key,q);}
            if(q.size()<8)q.add(value.substring(0,value.offsetByCodePoints(0,Math.min(40,value.codePointCount(0,value.length())))));
        }
        String take(String key){
            ArrayDeque<String> q=lines.get(key);
            if(q==null)return null;
            String text=q.remove();
            if(q.isEmpty())lines.remove(key);
            return text;
        }
        int delay(){
            for(String k:lines.keySet())if(!k.equals("busy")&&!k.equals("melt"))return 7000;
            return 2500;
        }
        void clear(){lines.clear();}
    }
}
