package org.example.reachout.silver;
class TestEdges{
 public static void main(String[] args){
  for(int d=1;d<=4;d++){
   int w=360*d,h=800*d;
   for(int side=0;side<4;side++){
    int x=side==0?-1:side==1?1:0,y=side==2?-1:side==3?1:0;
    float ex=w/2+x*(w/2-28*d),ey=h/2+y*(h/2-28*d);
    assert DropMath.busy(x*80*d,y*80*d,x*680*d,y*680*d,ex,ey,w,h,d);
    assert !DropMath.busy(x*80*d,y*80*d,x*680*d,y*680*d,w/2,h/2,w,h,d);
    assert !DropMath.busy(x*80*d,y*80*d,x*50*d,y*50*d,ex,ey,w,h,d);
   }
  }
  System.out.println("PASS 48 edge/centre/slow tests");
 }
}
