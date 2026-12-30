package cn.yiju.xiangqi;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import static cn.yiju.xiangqi.UI.*;

/** Shared full-screen calibration for imported images and the floating control. */
final class AlignPanel extends LinearLayout {
    interface Done { void done(Match result); }
    private final UI ui;
    private final Match.Setup settings;
    private final Match.Shot shot;
    private final Frame frame;
    private final boolean train, persist, resume;
    private final Done done;
    private boolean bottom,busy;
    private final TextView status,ok,switcher;
    AlignPanel(Context c,Match.Shot image,boolean opening,boolean saveLocation,Runnable back,Done success){
        this(c,image,opening,saveLocation,false,back,success);
    }
    AlignPanel(Context c,Match.Shot image,boolean opening,boolean saveLocation,boolean resume,Runnable back,Done success){
        super(c);ui=new UI(c);settings=new Match.Setup(c);this.resume=resume;
        shot=image;train=opening;persist=saveLocation;done=success;
        setOrientation(VERTICAL);setBackgroundColor(INK);ui.pad(this,14,12);
        bottom=settings.bottom();
        LinearLayout top=ui.row();
        ui.flex(top,ui.txt(train?"校准标准开局":resume?"对齐当前中局":"对齐棋盘",20,WHITE,true));
        top.addView(ui.button("取消",0x18ffffff,WHITE,back));addView(top);
        ui.gap(this,8);
        status=ui.txt(train?"请用尚未走子的标准开局。正在定位棋盘…":"拖动两角圆环，对齐左上和右下的交叉点。",14,GOLD,false);
        status.setMinLines(2);addView(status);ui.gap(this,6);
        frame=new Frame(c,image,settings.grid(image));
        ui.flex(this,frame);ui.gap(this,10);
        LinearLayout row=ui.row();
        switcher=ui.button(who(bottom)+"在下",0x20ffffff,WHITE,()->swap());
        ok=ui.button(train?"保存校准":resume?"识别并继续":"识别局面",GOLD,INK,this::confirm);
        if(resume)switcher.setVisibility(GONE);
        ui.flex(row,switcher);ui.gap(row,8);ui.flex(row,ok);addView(row);
        {
            busy=true;ok.setEnabled(false);
            JOB.execute(()->{
                Vision.Grid g=null;AutoBoard openingBoard=null;
                try{
                    if(train)openingBoard=AutoBoard.learn(shot.pixels,shot.w,shot.h,settings.jj);
                    g=openingBoard!=null?openingBoard.grid:train?shot.locate():shot.locateLines();
                }catch(RuntimeException ignored){}
                final Vision.Grid guess=g;
                final AutoBoard recognized=openingBoard;
                MAIN.post(()->{
                    if(recognized!=null){
                        bottom=recognized.bottom;switcher.setText(who(bottom)+"在下");
                    }
                    if(guess!=null&&!frame.changed)frame.set(guess);
                    if(recognized!=null)status.setText("已认出"+who(bottom)+"在下。确认棋盘位置后可直接保存。");
                    else if(train)status.setText(guess==null?"拖动两角圆环，对准左上、右下两枚车的中心。":"检查两角圆环是否对准车的中心，再确认哪方在下。可拖动微调。");
                    else status.setText(guess==null?"拖动两个圆环，对齐左上、右下的交叉点。":"请确认网格对齐棋盘。可拖动圆环微调，拖动中间整体移动。");
                    busy=false;ok.setEnabled(true);
                });
            });
        }
    }
    private void swap(){if(!busy){bottom=!bottom;switcher.setText(who(bottom)+"在下");}}
    private void confirm(){
        if(busy)return;
        Vision.Grid g=frame.grid();
        boolean below=bottom;
        busy=true;status.setText("正在比对棋子…");
        JOB.execute(()->{
            try{
                if(resume){
                    // Don't overwrite a good template with an uncertain board.
                    AutoBoard found=aligned(g);
                    if(found==null)throw new IllegalArgumentException("还有棋子没读清。请微调网格，或取消后等棋子落稳再试。");
                    Match m=new Match(found.scan,found.bottom,g);
                    MAIN.post(()->{
                        if(!isAttachedToWindow())return;
                        settings.save(shot,g,m.bottom,found.model);
                        done.done(m);
                    });
                    return;
                }
                AutoBoard located=train?AutoBoard.check(shot.pixels,shot.w,shot.h,g,settings.jj):null;
                if(located!=null&&located.bottom!=below)located=null;
                Vision.Model model=located!=null?located.model:train?Vision.train(shot.pixels,shot.w,shot.h,g,below):null;
                Match result;
                if(train){
                    result=located!=null?new Match(located.scan,below,g):new Match();
                    result.grid=g;result.bottom=below;result.red=located==null||located.red;
                }else{
                    result=settings.read(shot,g,below);
                    if(result.doubts()==0)PhotoAnalysis.readTurn(shot,result,settings.jj);
                }
                MAIN.post(()->{
                    if(!isAttachedToWindow())return;
                    if(train||persist)settings.save(shot,g,result.bottom,model);
                    done.done(result);
                });
            }catch(RuntimeException e){
                String reason=e instanceof IllegalArgumentException?e.getMessage():null;
                MAIN.post(()->{busy=false;status.setText(reason!=null?reason:"无法识别，请核对棋盘位置和朝向。");});
            }
        });
    }
    private AutoBoard aligned(Vision.Grid g){
        if(!Vision.valid(g,shot.w,shot.h))return null;
        for(Vision.Model sample:settings.models()){
            Vision.Scan scan=Vision.read(shot.pixels,shot.w,shot.h,g,sample,settings.jj);
            if(!ColdBoard.resolve(shot.pixels,shot.w,shot.h,g,settings.jj,scan))continue;
            Match m=new Match(scan,bottom,g);
            if(m.plausible())return new AutoBoard(g,sample,scan,m.bottom,m.red);
        }
        return new AutoBoard.Finder(shot.pixels,shot.w,shot.h,settings.jj).anchored(g);
    }
    static final class Frame extends View {
        final Match.Shot shot;
        float x0,x1,y0,y1,offX,offY,k,lastX,lastY;
        int drag;
        boolean changed;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final float density;
        Frame(Context c,Match.Shot s,Vision.Grid g){
            super(c);density=getResources().getDisplayMetrics().density;shot=s;set(g);
            setContentDescription("拖动左上和右下圆环，可整体移动网格");
        }
        void set(Vision.Grid g){x0=g.x0;y0=g.y0;x1=g.x1;y1=g.y1;invalidate();}
        Vision.Grid grid(){return new Vision.Grid(x0,y0,x1,y1);}
        protected void onDraw(Canvas c){
            k=Math.min((getWidth()-12*density)/shot.w,(getHeight()-12*density)/shot.h);
            if(k<=0)return;
            offX=(getWidth()-shot.w*k)/2;offY=(getHeight()-shot.h*k)/2;
            c.save();c.translate(offX,offY);c.scale(k,k);
            p.setStyle(Paint.Style.FILL);p.setColor(WHITE);
            c.drawBitmap(shot.bitmap,null,new Rect(0,0,shot.w,shot.h),p);
            p.setColor(0x70000000);c.drawRect(0,0,shot.w,y0,p);c.drawRect(0,y1,shot.w,shot.h,p);
            c.drawRect(0,y0,x0,y1,p);c.drawRect(x1,y0,shot.w,y1,p);
            float w=density/k;
            p.setStrokeWidth(w*1.15f);p.setColor(0xeb00776a);
            for(int i=0;i<9;i++){float x=x0+(x1-x0)*i/8;c.drawLine(x,y0,x,y1,p);}
            for(int i=0;i<10;i++){float y=y0+(y1-y0)*i/9;c.drawLine(x0,y,x1,y,p);}
            for(int j=0;j<2;j++){
                float x=j==0?x0:x1,y=j==0?y0:y1;
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4*w);p.setColor(WHITE);c.drawCircle(x,y,12*w,p);
                p.setStrokeWidth(2.5f*w);p.setColor(GREEN);c.drawCircle(x,y,12*w,p);
                p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,2*w,p);
            }
            c.restore();
            if(drag==1||drag==2){
                float r=42*density,x=drag==1?x0:x1,y=drag==1?y0:y1;
                float cx=getWidth()/2f,cy=offY+k*y>getHeight()/2f?r+2*density:getHeight()-r-2*density;
                Path cut=new Path();cut.addCircle(cx,cy,r,Path.Direction.CW);c.save();c.clipPath(cut);
                c.translate(cx,cy);c.scale(k*3,k*3);c.translate(-x,-y);p.setColor(WHITE);
                c.drawBitmap(shot.bitmap,null,new Rect(0,0,shot.w,shot.h),p);c.restore();
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2*density);c.drawCircle(cx,cy,r,p);p.setColor(0xff009c86);
                c.drawLine(cx-r,cy,cx+r,cy,p);c.drawLine(cx,cy-r,cx,cy+r,p);
            }
        }
        public boolean onTouchEvent(MotionEvent e){
            if(k<=0)return false;
            float x=(e.getX()-offX)/k, y=(e.getY()-offY)/k;
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    float r=38*density/k;
                    drag=Math.hypot(x-x0,y-y0)<r?1:Math.hypot(x-x1,y-y1)<r?2:3;
                    break;
                case MotionEvent.ACTION_MOVE:
                    changed=true;float dx=x-lastX,dy=y-lastY;
                    if(drag==1){x0=Math.max(0,Math.min(x1-128,x0+dx));y0=Math.max(0,Math.min(y1-144,y0+dy));}
                    if(drag==2){x1=Math.min(shot.w-1,Math.max(x0+128,x1+dx));y1=Math.min(shot.h-1,Math.max(y0+144,y1+dy));}
                    if(drag==3){
                        dx=Math.max(-x0,Math.min(shot.w-1-x1,dx));dy=Math.max(-y0,Math.min(shot.h-1-y1,dy));
                        x0+=dx;x1+=dx;y0+=dy;y1+=dy;
                    }
                    break;
                default:drag=0;
            }
            lastX=x;lastY=y;invalidate();return true;
        }
    }
}
