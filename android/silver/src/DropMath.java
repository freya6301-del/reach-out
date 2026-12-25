package org.example.reachout.silver;
final class DropMath {
    static int clamp(int x,int a,int b){return Math.min(b,Math.max(a,x));}
    static int[] bounds(int w,int h,int size,int pad,int left,int top,int right,int bottom){
        int l=left+pad,t=top+pad,r=w-right-size-pad,b=h-bottom-size-pad;
        return l>r||t>b?null:new int[]{l,t,r,b};
    }
    static int[] place(int[] b,int side,float at){
        int x=Math.round(b[0]+(b[2]-b[0])*at), y=Math.round(b[1]+(b[3]-b[1])*at);
        return new int[]{side==0?b[0]:side==1?b[2]:x,side==2?b[1]:side==3?b[3]:y};
    }
    static boolean busy(float dx,float dy,float vx,float vy,float endX,float endY,int w,int h,float density){
        float speed=Math.max(Math.abs(vx),Math.abs(vy))/density;
        float margin=64*density;
        return speed>260 && (
          (dx>32*density&&vx>0&&endX>=w-margin) ||
          (dx< -32*density&&vx<0&&endX<=margin) ||
          (dy>32*density&&vy>0&&endY>=h-margin) ||
          (dy< -32*density&&vy<0&&endY<=margin));
    }
}
