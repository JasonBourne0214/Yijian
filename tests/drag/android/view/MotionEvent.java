package android.view;
public class MotionEvent {
 public static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_UP=6;
 public int a,x,y;
 public MotionEvent(int a,int x,int y){this.a=a;this.x=x;this.y=y;}
 public int getActionMasked(){return a;}
 public float getRawX(){return x;}
 public float getRawY(){return y;}
 public float getX(){return x;}
 public float getY(){return y;}
 public int getActionIndex(){return 0;}
 public float getX(int i){return x;}
 public float getY(int i){return y;}
 public static MotionEvent obtain(MotionEvent e){return new MotionEvent(e.a,e.x,e.y);}
 public void setAction(int ac){a=ac;}
 public void recycle(){}
}
