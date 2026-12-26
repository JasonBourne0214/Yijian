package cn.yiju.xiangqi;

import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import android.os.*;
import android.util.TypedValue;
import java.util.concurrent.*;

final class UI {
    static final int PAPER=0xfff7f5ee, INK=0xff1e302b, MUTED=0xff626e68, GREEN=0xff14594b,
        DARK=0xff113e36, RED=0xffb33d2d, PALE=0xffe4ede5, SAND=0xffeceae1, WHITE=0xffffffff,
        GOLD=0xfff8e3b9, RULE=0xffdedfd6;
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    static final ExecutorService JOB = Executors.newSingleThreadExecutor();
    static final int M=-1, W=-2;
    final Context c;
    int sizeDelta;
    UI(Context context) { c=context; }
    int d(float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    GradientDrawable box(int bg,float r){GradientDrawable s=new GradientDrawable();s.setColor(bg);s.setCornerRadius(d(r));return s;}
    LinearLayout col(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(c);l.setGravity(Gravity.CENTER_VERTICAL);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    void pad(View v,int x,int y){v.setPadding(d(x),d(y),d(x),d(y));}
    TextView txt(String s,float sp,int color,boolean bold){
        TextView t=new TextView(c);
        t.setTextColor(color);t.setText(s);t.setTextSize(TypedValue.COMPLEX_UNIT_SP,sp+sizeDelta);
        t.setIncludeFontPadding(false);t.setLineSpacing(d(2),1f);t.setGravity(Gravity.CENTER_VERTICAL);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    void hit(View v,int bg,int radius,Runnable click){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x29197864),box(bg,radius),box(WHITE,radius)));
        v.setOnClickListener(a->click.run());v.setFocusable(true);
    }
    TextView button(String s,int bg,int fg,Runnable action){
        TextView t=txt(s,15,fg,true); t.setGravity(Gravity.CENTER);
        t.setMinHeight(d(46+sizeDelta));pad(t,10,5);t.setSingleLine();
        t.setAutoSizeTextTypeUniformWithConfiguration(12,15+sizeDelta,1,TypedValue.COMPLEX_UNIT_SP);
        hit(t,bg,13,action);return t;
    }
    void gap(LinearLayout l,int n){
        l.addView(new Space(c),l.getOrientation()==LinearLayout.VERTICAL?1:d(n),l.getOrientation()==LinearLayout.VERTICAL?d(n):1);
    }
    void flex(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(l.getOrientation()==LinearLayout.VERTICAL?M:0,l.getOrientation()==LinearLayout.VERTICAL?0:W,1));}
    LinearLayout card(){
        LinearLayout a=col();pad(a,17,16);
        GradientDrawable g=box(WHITE,20);g.setStroke(1,RULE);a.setBackground(g);return a;
    }
    TextView small(String s){return txt(s,13,MUTED,false);}
    ScrollView scroll(View v){
        ScrollView sc=new ScrollView(c);sc.setFillViewport(false);sc.setVerticalScrollBarEnabled(false);
        sc.setBackgroundColor(PAPER);sc.addView(v,M,W);return sc;
    }
    static String glyph(char p){
        int i="rnbakcpRNBAKCP".indexOf(p);
        return i<0?"":String.valueOf("车马象士将炮卒车马相仕帅炮兵".charAt(i));
    }
    static String who(boolean red){return red?"红方":"黑方";}
    static void arrow(Canvas c,float x,float y,float ex,float ey,float unit){
        arrow(c,x,y,ex,ey,unit,0xff007567);
    }
    static void arrow(Canvas c,float x,float y,float ex,float ey,float unit,int color){
        double a=Math.atan2(ey-y,ex-x);
        float dx=(float)Math.cos(a),dy=(float)Math.sin(a),len=(float)Math.hypot(ey-y,ex-x);
        float size=Math.min(unit,len*.91f);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        for(int j=0;j<2;j++){
            p.setColor(j==0?0xf4fffcdd:color);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(unit*(j==0?.143f:.088f));
            c.drawCircle(x,y,unit*.412f,p);
            c.drawLine(x+dx*unit*.412f,y+dy*unit*.412f,ex-dx*size*.205f,ey-dy*size*.205f,p);
            Path h=new Path();h.moveTo(ex,ey);
            h.lineTo(ex-.35f*size*dx+.207f*size*dy,ey-.35f*size*dy-.207f*size*dx);
            h.lineTo(ex-.35f*size*dx-.207f*size*dy,ey-.35f*size*dy+.207f*size*dx);h.close();
            p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(unit*(j==0?.08f:.024f));c.drawPath(h,p);
        }
    }
    // Keep all faces clear while monitoring the human-computer practice board.
    static void endpoints(Canvas c,float x,float y,float ex,float ey,float u,float stepx,float stepy,int from,int to){
        endpoints(c,x,y,ex,ey,u,stepx,stepy,from,to,0xff007567,true);
    }
    static void endpoints(Canvas c,float x,float y,float ex,float ey,float u,float stepx,float stepy,int from,int to,int color,boolean line){
        float len=(float)Math.hypot(ex-x,ey-y);
        if(len<=0f||u<=0f)return;
        float dx=(ex-x)*u/len,dy=(ey-y)*u/len;
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        Path corners=new Path();
        for(int i=-1;i<=1;i+=2)for(int j=-1;j<=1;j+=2){
            corners.moveTo(ex+i*.21f*u,ey+j*.42f*u);
            corners.lineTo(ex+i*.42f*u,ey+j*.42f*u);
            corners.lineTo(ex+i*.42f*u,ey+j*.21f*u);
        }
        Path tip=new Path();
        tip.moveTo(ex-.413f*dx,ey-.413f*dy);
        tip.lineTo(ex-.566f*dx+.132f*dy,ey-.566f*dy-.132f*dx);
        tip.lineTo(ex-.566f*dx-.132f*dy,ey-.566f*dy+.132f*dx);
        tip.close();
        // Break the shaft at every intersection so the next frame can still be read.
        Path gaps=new Path();
        for(int i=0;i<90;i++)if(i!=from&&i!=to){
            float cx=x+(i%9-from%9)*stepx,cy=y+(i/9-from/9)*stepy;
            gaps.addCircle(cx,cy,.418f*u,Path.Direction.CW);
        }
        c.save();c.clipOutPath(gaps);
        p.setStyle(Paint.Style.STROKE);
        for(int pass=0;pass<2;pass++){
            p.setColor(pass==0?0xf4fffcdd:color);
            p.setStrokeWidth(u*(pass==0?.083f:.045f));
            if(line)c.drawLine(x+dx*.455f,y+dy*.455f,ex-dx*.515f,ey-dy*.515f,p);
        }
        c.restore();
        for(int pass=0;pass<2;pass++){
            p.setColor(pass==0?0xf4fffcdd:color);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(u*(pass==0?.085f:.052f));
            c.drawCircle(x,y,u*.455f,p);c.drawPath(corners,p);
            p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeWidth(u*(pass==0?.045f:.012f));
            if(line)c.drawPath(tip,p);
        }
    }
    // Small original illustration. The board and the pieces are drawn with primitives.
    static final class Emblem extends View {
        Emblem(Context c){super(c);}
        protected void onDraw(Canvas cv){
            float u=Math.min(getWidth()/3.5f,getHeight()/2.9f);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            cv.save();cv.translate(getWidth()*.55f,getHeight()*.48f);cv.rotate(-12);
            p.setColor(0x55e0d9ad);p.setStrokeWidth(u*.021f);
            for(int i=-2;i<3;i++){
                cv.drawLine(-2*u,i*u,2*u,i*u,p);cv.drawLine(i*u,-2*u,i*u,2*u,p);
            }
            cv.drawLine(-u,u,u,-u,p);cv.drawLine(-u,-u,u,u,p);
            p.setColor(0xffb18b60);cv.drawCircle(0,.08f*u,.94f*u,p);
            p.setColor(GOLD);cv.drawCircle(0,0,.94f*u,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.034f*u);p.setColor(RED);cv.drawCircle(0,0,.795f*u,p);
            p.setStyle(Paint.Style.FILL);p.setTextSize(1.15f*u);p.setTypeface(Typeface.SERIF);p.setTextAlign(Paint.Align.CENTER);
            cv.drawText("馬",0,-(p.ascent()+p.descent())*.5f,p);cv.restore();
        }
    }
}
