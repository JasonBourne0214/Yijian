package cn.yiju.xiangqi;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import java.nio.ByteBuffer;

/** The handle is also a reference for detecting our own window in a screen share.
 * Only the visible chevron is sampled. No view access takes place on the vision thread. */
final class DockHandle extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape=new Path();
    private final int[] screen=new int[2];
    private final float unit;
    private boolean up;
    private int ink;
    DockHandle(UI ui){
        super(ui.c);unit=ui.c.getResources().getDisplayMetrics().density;
        setFocusable(true);
        paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
    }
    void direction(boolean rising,int tone){
        up=rising;ink=tone;invalidate();
    }
    @Override protected void onDraw(Canvas c){
        c.translate(getWidth()*.5f,getHeight()*.5f);
        c.scale(unit,up?-unit:unit);
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xfffffefa);
        c.drawRoundRect(-18,-8,18,8,8,8,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.4f);paint.setColor(ink);
        shape.reset();shape.moveTo(-8,-2);shape.lineTo(0,2);shape.lineTo(8,-2);
        c.drawPath(shape,paint);
    }
    Mark mark(int w,int h,int width,int height){
        if(!isShown()||getWidth()==0||getHeight()==0)return null;
        getLocationOnScreen(screen);
        float sx=w/(float)width,sy=h/(float)height;
        return new Mark((screen[0]+getWidth()*.5f)*sx,(screen[1]+getHeight()*.5f)*sy,
                unit*sx,unit*sy*(up?-1:1),ink,w,h);
    }
    static final class Mark {
        private final float x,y,dx,dy;
        private final int ink,w,h;
        Mark(float x,float y,float dx,float dy,int ink,int w,int h){
            this.x=x;this.y=y;this.dx=dx;this.dy=dy;this.ink=ink;this.w=w;this.h=h;
        }
        private boolean pixel(ByteBuffer rgba,int stride,float u,float v,boolean white){
            int a=(int)(x+u*dx),b=(int)(y+v*dy);
            if(a<0||a>=w||b<0||b>=h)return false;
            int i=rgba.position()+b*stride+a*4;
            if(i<0||i+2>=rgba.limit())return false;
            int r=rgba.get(i)&255,g=rgba.get(i+1)&255,blue=rgba.get(i+2)&255;
            if(white)return r>221&&g>221&&blue>215;
            return Math.abs(r-(ink>>16&255))+Math.abs(g-(ink>>8&255))+Math.abs(blue-(ink&255))<125;
        }
        boolean present(ByteBuffer rgba,int stride){
            if(!pixel(rgba,stride,-13,0,true)||!pixel(rgba,stride,13,0,true))return false;
            int hits=0;
            for(int i=-8;i<=8;i+=2){
                float v=2-Math.abs(i)*.5f;
                if(pixel(rgba,stride,i,v,false)&&pixel(rgba,stride,i,-5,true)&&pixel(rgba,stride,i,5,true))hits++;
            }
            return hits>=7;
        }
    }
}
