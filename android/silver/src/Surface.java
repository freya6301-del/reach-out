package org.example.reachout.silver;
import android.opengl.GLSurfaceView;
import static android.opengl.GLES20.*;
import javax.microedition.khronos.opengles.GL10;
import javax.microedition.khronos.egl.EGLConfig;
import java.nio.*;
import android.content.Context;
import android.graphics.PixelFormat;
final class Surface extends GLSurfaceView implements GLSurfaceView.Renderer {
    static final float[][][] PARTS={
        {{-.95f,.3f,.62f},{.95f,.3f,.62f},{-.42f,-.52f,.66f},{.48f,-.44f,.58f}},
        {{-.6f,1,.4f},{0,1.12f,.4f},{.6f,1,.4f},{0,.45f,.98f}},
        {{0,0,.1f},{0,0,.1f},{0,0,.1f},{0,0,.1f}},
        {{-.72f,-.86f,.44f},{-1.12f,-.32f,.44f},{-1.12f,.32f,.44f},{-.72f,.86f,.44f}}
    };
    private final FloatBuffer points=ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final float[] balls=new float[40];
    private final int skin,shape,eye,mouth,color;
    private volatile float heat;
    private static final float[][] EARS={{-.68f,-.7f,.4f},{.68f,-.7f,.4f}};
    private static final float[][] LONG={{-.4f,-1f,.31f},{.4f,-1f,.31f},{-.47f,-1.5f,.27f},{.47f,-1.5f,.27f}};
    private float[][] parts(){
        if(skin==3||skin==6)return PARTS[3];
        if(skin!=11)return PARTS[skin-8];
        if(shape==1)return EARS;
        if(shape==2)return LONG;
        return PARTS[shape>=4?shape-4:2];
    }
    private int program,attribute;
    private volatile float radius,stretch;
    private volatile boolean face;
    private final Runnable fail;
    private final java.util.concurrent.atomic.AtomicLong frames;
    Surface(Context c,int k,android.os.Bundle opts,Runnable fallback,java.util.concurrent.atomic.AtomicLong counter){
        super(c);skin=k;
        shape=DropMath.clamp(opts.getInt("shape"),0,6);
        eye=DropMath.clamp(opts.getInt("eye"),0,2);mouth=DropMath.clamp(opts.getInt("mouth"),0,2);
        String hex=opts.getString("col","#FFD1DC");
        color=android.graphics.Color.parseColor(hex.matches("#[a-fA-F0-9]{6}")?hex:"#FFD1DC");
        fail=fallback;frames=counter;
        setZOrderOnTop(true);setEGLContextClientVersion(2);setEGLConfigChooser(8,8,8,8,0,0);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        points.put(new float[]{-1,-1,3,-1,-1,3}).position(0);
        setRenderer(this);setRenderMode(RENDERMODE_WHEN_DIRTY);
    }
    void drawShape(float progress,float squeeze,boolean pressed,float temperature){
        heat=temperature;
        radius=(skin>=8?15:skin==3||skin==6?16:23)*progress;
        stretch=1+Math.min(.19f,squeeze);face=pressed;requestRender();
    }
    private int shader(int type,String src){
        int s=glCreateShader(type);glShaderSource(s,src);glCompileShader(s);
        int[] ok=new int[1];glGetShaderiv(s,GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0)throw new IllegalArgumentException();
        return s;
    }
    public void onSurfaceCreated(GL10 unused,EGLConfig config){
        try(java.io.InputStream in=getResources().openRawResource(R.raw.silver);
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))>0)out.write(buf,0,n);
            program=glCreateProgram();
            glAttachShader(program,shader(GL_VERTEX_SHADER,"attribute vec2 a;void main(){gl_Position=vec4(a,0.,1.);}"));
            glAttachShader(program,shader(GL_FRAGMENT_SHADER,out.toString("UTF-8")));
            glLinkProgram(program);int[] ok=new int[1];glGetProgramiv(program,GL_LINK_STATUS,ok,0);
            if(ok[0]==0)throw new IllegalStateException();
            glUseProgram(program);attribute=glGetAttribLocation(program,"a");
            glEnableVertexAttribArray(attribute);glVertexAttribPointer(attribute,2,GL_FLOAT,false,0,points);
            glUniform2f(loc("s"),58,58);set("skin",skin);set("side",1);set("edge",120);
        }catch(Exception bad){program=0;post(fail);}
    }
    private int loc(String n){return glGetUniformLocation(program,n);}
    private void set(String n,float v){glUniform1f(loc(n),v);}
    public void onSurfaceChanged(GL10 gl,int w,int h){glViewport(0,0,w,h);if(program!=0)set("A",h);}
    public void onDrawFrame(GL10 gl){
        frames.incrementAndGet();glClearColor(0,0,0,0);glClear(GL_COLOR_BUFFER_BIT);
        if(program==0||radius<=0)return;
        float r=radius;
        boolean paw=skin==3||skin==6;
        balls[0]=paw?34:29;balls[1]=skin==9?25:29;balls[2]=r;balls[3]=stretch;
        int count=1;
        if(paw||skin>=8){
            for(float[] p:parts()){
                int i=4*count++;balls[i]=balls[0]+r*p[0];balls[i+1]=balls[1]+r*p[1];
                balls[i+2]=r*p[2];balls[i+3]=1;
            }
        }
        set("t",(android.os.SystemClock.uptimeMillis()%600000)/1000f);
        glUniform4f(loc("dy"),shape,eye,mouth,0);
        glUniform3f(loc("col"),((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f);
        set("heat",heat);
        set("face",face?1:0);set("n",count);glUniform4fv(loc("B[0]"),count,balls,0);
        glDrawArrays(GL_TRIANGLES,0,3);
    }
}
