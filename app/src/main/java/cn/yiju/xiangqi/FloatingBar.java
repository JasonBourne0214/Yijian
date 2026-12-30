package cn.yiju.xiangqi;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.*;
import android.widget.LinearLayout;
import java.util.function.IntConsumer;

/**
 * The whole strip is a drag target. Send CANCEL to the child button as soon as
 * the finger crosses touch slop. A drag that began on × must not stop sharing.
 */
final class FloatingBar extends LinearLayout {
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private final SharedPreferences prefs;
    private final int screenW,screenH,slop;
    private final UI ui;
    private float fractionX,fractionY,anchorX,anchorY,x0,y0;
    private int left,top;
    private boolean dragging,touching,onHandle,sliding,seeking;
    private boolean seekBottom,parked;
    private IntConsumer slide;
    private int boardTop,boardBottom;
    private int originY=-1,expandedHeight;
    private final int[] location=new int[2];
    FloatingBar(Context ctx,WindowManager manager,WindowManager.LayoutParams params,
                int width,int height,SharedPreferences prefs){
        super(ctx);setOrientation(VERTICAL);
        ui=new UI(ctx);wm=manager;lp=params;screenW=width;screenH=height;this.prefs=prefs;
        slop=ViewConfiguration.get(ctx).getScaledTouchSlop();
        fractionX=prefs.getFloat("stripX",.5f);
        fractionY=prefs.getFloat("stripY",-1);
        anchorX=prefs.getFloat("stripCenterX",-1);
        anchorY=prefs.getFloat("stripCenterY",-1);
        lp.x=preferredX();
        lp.y=preferredY();
        addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(!dragging&&(r-l!=or-ol||b-t!=ob-ot))post(()->{measureOrigin();restore();});
        });
    }
    boolean hasGrid(){return boardBottom!=0;}
    boolean fitsBesideBoard(){
        return !hasGrid()||Math.max(boardTop-origin(),screenH-inset(false)-boardBottom)>=barHeight()+ui.d(4);
    }
    boolean overlapsBoard(){
        int y=lp.y+origin();
        return boardBottom==0||(y<boardBottom&&y+barHeight()>boardTop);
    }
    // If the user's last placement actually hid the board, keep auto-docking
    // until they drag again. Never overwrite their preference for future runs.
    void seekingBoard(){
        if(touching)return;
        seekBottom=boardBottom==0?!seekBottom:
                screenH-inset(false)-boardBottom>=boardTop-origin();
        boardTop=boardBottom=0;
        seeking=parked=true;
        restore();
    }
    void onSlide(IntConsumer listener){
        slide=listener;
        // An old position from another skin may cover the board before the
        // first detection. Keep the anchor, applying it only after localization.
        if(boardBottom==0&&!isAttachedToWindow()){
            seeking=true;lp.y=ui.d(12);
        }
    }
    // Keep physical coordinates. Insets and panel height can change at each level.
    void avoid(int top,int bottom){
        top=Math.max(top,0);bottom=Math.min(bottom,screenH);
        if(bottom<=top)return;
        int old=originY;
        measureOrigin();
        if(!seeking&&old==originY&&boardBottom>0&&Math.abs(top-boardTop)<=ui.d(2)&&Math.abs(bottom-boardBottom)<=ui.d(2))return;
        seeking=false;boardTop=top;boardBottom=bottom;
        restore();
    }
    boolean isDragging(){return dragging;}
    private int maxX(){return Math.max(0,screenW-lp.width);}
    private int inset(boolean top){
        WindowInsets i=getRootWindowInsets();
        if(i!=null&&i.getStableInsetTop()+i.getStableInsetBottom()>0)
            return top?i.getStableInsetTop():i.getStableInsetBottom();
        return ui.d(top?24:48);
    }
    private int barHeight(){return getHeight()>0?getHeight():ui.d(50);}
    // Stable insets still include the status bar in immersive mode. Measure
    // the overlay's real origin after layout, ignoring transient WM offsets.
    private void measureOrigin(){
        if(touching||!isAttachedToWindow()||getHeight()<=0)return;
        getLocationOnScreen(location);
        int offset=location[1]-lp.y;
        if(offset>=0&&offset<=inset(true))originY=offset;
    }
    private int origin(){return originY>=0?originY:inset(true);}
    private int maxY(){
        return Math.max(0,screenH-origin()-inset(false)-barHeight());
    }
    // Keep a user's chosen centre through changes of level and width. The
    // temporary clamp while expanded must not move the minimized anchor.
    private int preferredX(){
        if(anchorX<0)return Math.round(fractionX*maxX());
        return Math.max(0,Math.min(maxX(),Math.round(anchorX*screenW-lp.width*.5f)));
    }
    private int preferredY(){
        if(anchorY>=0)return Math.max(0,Math.min(maxY(),Math.round(anchorY*screenH-barHeight()*.5f)));
        return fractionY<0?ui.d(12):Math.round(fractionY*maxY());
    }
    private int dockY(int requested){
        if(seeking)return seekBottom?Math.max(0,maxY()-ui.d(4)):ui.d(4);
        if((anchorY>=0&&!parked)||boardBottom==0)return requested;
        int h=barHeight(),max=maxY(),gap=ui.d(4),status=origin();
        // Select the side for all three levels together. Don't learn the
        // exceptional height of a temporary settings menu as the normal size.
        if(h<=ui.d(156))expandedHeight=Math.max(expandedHeight,h);
        int full=Math.max(expandedHeight,Math.min(ui.d(136),Math.round(screenW*.346f)));
        int extra=Math.max(0,full-h);
        // Allow space for the game's bottom action row including the system inset.
        int reserve=Math.max(inset(false),Math.round(screenW*.18f));
        int lowEnd=screenH-status-reserve-gap-h;
        int lowStart=boardBottom-status+gap;
        int highEnd=boardTop-status-gap-h;
        boolean manual=fractionY>=0&&!parked;
        if(lowEnd-lowStart>=extra||(highEnd<extra&&lowEnd>=lowStart)){
            if(!manual)return lowEnd;
            int low=Math.max(lowStart,Math.min(requested,lowEnd));
            int high=Math.min(highEnd,requested);
            return highEnd>=extra&&requested-high<Math.abs(requested-low)?high:low;
        }
        if(highEnd>=0)return manual?Math.min(requested,highEnd):highEnd;
        // Short screen. Sacrifice clearance before covering playable squares.
        if(lowStart<=max)return lowStart;
        return highEnd>=max-lowStart?0:max;
    }
    private void restore(){
        if(!touching&&isAttachedToWindow()){
            int x=preferredX(),y=dockY(preferredY());
            if(x!=lp.x||y!=lp.y)move(x,y);
        }
    }
    void resize(int target){
        if(lp.width==target)return;
        // Android 9 compositor may stall on a simultaneous width and X
        // change of an overlay window. Reattach the same view at its new
        // width. Normal drags still use updateViewLayout.
        boolean attached=isAttachedToWindow();
        if(attached)wm.removeViewImmediate(this);
        lp.width=target;
        lp.x=preferredX();
        if(attached)wm.addView(this,lp);
    }
    private void move(int x,int y){
        x=Math.max(0,Math.min(maxX(),x));y=Math.max(0,Math.min(maxY(),y));
        if(x==lp.x&&y==lp.y)return;
        lp.x=x;lp.y=y;
        if(isAttachedToWindow())try{wm.updateViewLayout(this,lp);}catch(IllegalArgumentException ignored){}
    }
    private void save(){
        seeking=parked=seekBottom=false;
        anchorX=(lp.x+lp.width*.5f)/screenW;
        anchorY=(lp.y+barHeight()*.5f)/screenH;
        prefs.edit().putFloat("stripCenterX",anchorX).putFloat("stripCenterY",anchorY).apply();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent ev){
        int action=ev.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            touching=true;dragging=sliding=false;x0=ev.getRawX();y0=ev.getRawY();left=lp.x;top=lp.y;
            requestUnbufferedDispatch(ev);
            View handle=slide==null?null:getChildAt(0);
            View tools=getChildAt(1);
            // With only the arrow visible, reserve taps for opening and all
            // drag directions for repositioning, including straight up/down.
            onHandle=handle!=null&&(tools==null||tools.getVisibility()!=View.GONE)
                    &&ev.getX()>=handle.getLeft()&&ev.getX()<handle.getRight()
                    &&ev.getY()>=handle.getTop()&&ev.getY()<handle.getBottom();
        }else if(action==MotionEvent.ACTION_POINTER_UP&&ev.getActionIndex()==0){
            // Raw coordinates refer to the first pointer on Android 8/9.
            // Rebase when another finger takes its place to prevent a jump.
            x0+=ev.getX(1)-ev.getX();y0+=ev.getY(1)-ev.getY();
        }else if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
            float dx=ev.getRawX()-x0,dy=ev.getRawY()-y0;
            if(!dragging&&dx*dx+dy*dy>slop*slop){
                dragging=true;
                sliding=onHandle&&Math.abs(dx)<=Math.abs(dy);
                MotionEvent cancel=MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);cancel.recycle();
            }
            if(dragging){
                if(!sliding)move(left+Math.round(dx),top+Math.round(dy));
                if(action==MotionEvent.ACTION_UP){
                    touching=dragging=false;
                    if(!sliding)save();
                    else if(Math.abs(dy)>ui.d(14))
                        slide.accept((dy<0?1:-1)*(Math.abs(dy)>=ui.d(84)?2:1));
                    if(sliding)restore();
                }
                return true;
            }
        }else if(action==MotionEvent.ACTION_CANCEL&&dragging){
            touching=dragging=false;move(left,top);return true;
        }
        super.dispatchTouchEvent(ev);
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            touching=false;
            restore();
        }
        return true;
    }
}
