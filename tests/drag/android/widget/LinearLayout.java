package android.widget;
import android.view.*;
public class LinearLayout{
 public int cancel,click;
 public static final int VERTICAL=1;
 public LinearLayout(Object c){}
 public interface Listener {void change(Object view,int l,int t,int r,int b,int ol,int ot,int or,int ob);}
 private Listener layout;
 public void addOnLayoutChangeListener(Listener l){layout=l;}
 public void setHeight(int h){int old=height;height=h;layout.change(this,0,0,100,h,0,0,100,old);}
 public int screenY=-1;
 public void getLocationOnScreen(int[] p){p[1]=screenY;}
 public void setOrientation(int v){}
 public void post(Runnable r){r.run();}
 public WindowInsets getRootWindowInsets(){return new WindowInsets();}
 public int height=50;
 public int getHeight(){return height;}
 public View tools=new View();
 public View getChildAt(int i){return i==0?new View():i==1?tools:null;}
 public void requestUnbufferedDispatch(MotionEvent e){}
 public boolean attached=true;
 public boolean isAttachedToWindow(){return attached;}
 public boolean dispatchTouchEvent(MotionEvent ev){if(ev.a==3)cancel++;if(ev.a==1)click++;return true;}
}
