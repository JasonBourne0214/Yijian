package cn.yiju.xiangqi;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import static cn.yiju.xiangqi.UI.*;

/** Local vector drawings, scaled from a 24 unit grid. */
final class HomeArt extends View {
    static final int BOARD=1, PHOTO=2, EYE=3, CLOCK=4, GEAR=5, NEXT=6, BACK=7, SCENE=8;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int kind,color;
    private final Path path=new Path();
    HomeArt(Context c,int kind,int color){
        super(c);this.kind=kind;this.color=color;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void stroke(int color,float width){
        p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
    }
    private void fill(int color){p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.FILL);}
    private void disk(Canvas c,float x,float y,float r,String text,boolean dark){
        c.save();c.translate(x,y);c.rotate(dark?9:-9);
        fill(0x28071812);c.drawOval(-r-3,-r+3,r+3,r+8,p);
        fill(dark?0xff142721:0xffc1965d);c.drawCircle(0,3,r,p);
        p.setShader(new LinearGradient(-r,-r,r,r,dark?0xff44625a:0xfffff8e2,
            dark?0xff152824:0xfff0d19e,Shader.TileMode.CLAMP));
        c.drawCircle(0,0,r,p);
        int ink=dark?0xffe9d19a:0xffac3e2c;
        stroke(dark?0x889dccab:0xfffdf3ca,1);c.drawCircle(0,0,r-.6f,p);
        stroke(ink,1.1f);c.drawCircle(0,0,r*.85f,p);
        stroke(ink,.4f);c.drawCircle(0,0,r*.76f,p);
        fill(ink);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(r*1.13f);
        p.setTypeface(Typeface.create("serif",Typeface.BOLD));
        c.drawText(text,0,-(p.ascent()+p.descent())*.5f,p);c.restore();
    }
    private void scene(Canvas c){
        float size=Math.min(getWidth()/130f,getHeight()/100f);
        c.translate((getWidth()-size*130)*.5f,(getHeight()-size*100)*.5f);c.scale(size,size);
        c.save();c.translate(65,50);c.rotate(-14);
        stroke(0x35e8dbad,.82f);
        for(int i=-4;i<=4;i++){
            c.drawLine(-84,i*23,84,i*23,p);c.drawLine(i*23,-72,i*23,72,p);
        }
        c.drawLine(-46,-46,0,0,p);c.drawLine(-46,0,0,-46,p);
        c.restore();
        disk(c,87,34,26,"車",true);disk(c,45,60,32,"馬",false);
    }
    @Override protected void onDraw(Canvas c){
        if(kind==SCENE){scene(c);return;}
        float u=Math.min(getWidth(),getHeight())/24f;
        c.translate((getWidth()-u*24)/2,(getHeight()-u*24)/2);c.scale(u,u);
        stroke(color,1.75f);
        switch(kind){
            case BOARD:
                c.drawRoundRect(3,3,21,21,3,3,p);
                c.drawLine(3,9,21,9,p);c.drawLine(3,15,21,15,p);
                c.drawLine(9,3,9,21,p);c.drawLine(15,3,15,21,p);
                fill(RED);c.drawCircle(15,9,3.7f,p);stroke(WHITE,1);c.drawCircle(15,9,3.7f,p);break;
            case PHOTO:
                c.drawRoundRect(3,4,21,20,3,3,p);
                path.reset();path.moveTo(3.4f,17);path.lineTo(9,11);path.lineTo(14,16);
                path.lineTo(17,13);path.lineTo(21,17);c.drawPath(path,p);
                fill(RED);c.drawCircle(15.5f,8.5f,1.7f,p);break;
            case CLOCK:
                c.drawCircle(12,12,9,p);c.drawLine(12,7,12,12,p);c.drawLine(12,12,15.5f,14,p);break;
            case EYE:
                path.reset();path.moveTo(1.6f,12);path.cubicTo(7,-.3f,17,-.3f,22.4f,12);
                path.cubicTo(17,24.3f,7,24.3f,1.6f,12);c.drawPath(path,p);c.drawCircle(12,12,3.2f,p);break;
            case GEAR:
                c.drawCircle(12,12,3.1f,p);path.reset();
                for(int i=0;i<8;i++)for(int j=0;j<4;j++){
                    double a=(i*45+j*11.25+5.625)*Math.PI/180;
                    double r=j==1||j==2?10.2:7.9;
                    float x=(float)(12+Math.cos(a)*r),y=(float)(12+Math.sin(a)*r);
                    if(i+j==0)path.moveTo(x,y);else path.lineTo(x,y);
                }
                path.close();c.drawPath(path,p);break;
            default:
                if(kind==BACK){c.translate(24,0);c.scale(-1,1);}
                c.drawLine(9,6,15,12,p);c.drawLine(15,12,9,18,p);
        }
    }
}
