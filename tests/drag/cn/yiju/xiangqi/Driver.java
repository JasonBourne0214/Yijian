package cn.yiju.xiangqi;
import android.view.*;
import android.content.*;
import java.util.*;
public class Driver {
 private static void gesture(FloatingBar b,int dx,int dy,boolean cancel){
  b.dispatchTouchEvent(new MotionEvent(0,80,15));
  b.dispatchTouchEvent(new MotionEvent(2,80+dx,15+dy));
  b.dispatchTouchEvent(new MotionEvent(cancel?3:1,80+dx,15+dy));
 }
 private static void levels(){
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams();
  lp.width=240;
  FloatingBar b=new FloatingBar(new Context(),new WindowManager(),lp,360,800,new SharedPreferences());
  ArrayList<Integer> changes=new ArrayList<>();
  b.onSlide(changes::add);
  gesture(b,0,1,false);assert b.click==1&&changes.isEmpty();
  gesture(b,0,-35,false);gesture(b,0,47,false);
  gesture(b,7,-90,false);gesture(b,-7,120,false);
  gesture(b,0,-100,true);
  assert changes.equals(List.of(1,-1,2,-2))&&b.click==1&&b.cancel==5;
  assert lp.x==60&&lp.y==12;
  gesture(b,40,10,false);
  assert lp.x==100&&lp.y==22&&changes.size()==4;
  int x=lp.x,y=lp.y;
  gesture(b,-55,17,true);
  assert lp.x==x&&lp.y==y;
  b.tools.visibility=View.GONE;
  b.resize(72);
  gesture(b,0,150,false);
  assert changes.size()==4&&lp.y==y+150;
  gesture(b,0,-55,false);
  assert changes.size()==4&&lp.y==y+95;
  gesture(b,0,0,false);
  assert b.click==2;
 }
 private static void placement(){
  for(int[] sample:new int[][]{{210,602},{197,589},{176,569},{209,590}}){
   int edge=-1;
   for(int height:new int[]{26,73,124}){
    WindowManager.LayoutParams lp=new WindowManager.LayoutParams();
    lp.width=344;
    FloatingBar b=new FloatingBar(new Context(),new WindowManager(),lp,360,800,new SharedPreferences());
    b.height=height;
    b.avoid(sample[0],sample[1]);
    int physical=lp.y+24;
    assert physical>=sample[1]+4&&physical+height<=735;
    if(edge>=0)assert edge==physical+height;
    edge=physical+height;
    b.dispatchTouchEvent(new MotionEvent(0,80,40));
    b.dispatchTouchEvent(new MotionEvent(1,80,40+400-physical));
    assert lp.y+24==400&&b.overlapsBoard();
    b.avoid(sample[0],sample[1]);
    assert lp.y+24==400;
    b.seekingBoard();
    b.avoid(sample[0],sample[1]);
    assert !b.overlapsBoard();
   }
  }
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams();
  lp.width=344;
  SharedPreferences saved=new SharedPreferences();
  saved.edit().putFloat("stripY",.5f).apply();
  FloatingBar b=new FloatingBar(new Context(),new WindowManager(),lp,360,800,saved);
  b.attached=false;b.onSlide(step->{});assert lp.y==12;
  b.attached=true;b.height=120;
  assert b.overlapsBoard();
  b.seekingBoard();assert lp.y>400;
  b.seekingBoard();assert lp.y<40;
  b.avoid(200,682);
  assert lp.y+24+120<=200;
  b.avoid(70,615);
  assert lp.y+24>=615&&lp.y+24+120<=752;
  b.avoid(48,698);
  assert lp.y+24+120==752;
 }
 private static void immersive(){
  UI.density=1.875f;
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams();
  lp.width=640;
  FloatingBar b=new FloatingBar(new Context(),new WindowManager(),lp,720,1560,new SharedPreferences());
  b.screenY=lp.y;b.height=232;b.avoid(414,1178);
  for(int height:new int[]{232,252,232,134,68,134,252}){
   b.screenY=lp.y;b.setHeight(height);
   assert lp.y+height==406 : lp.y;
  }
  b.screenY=lp.y;b.avoid(334,1090);
  assert lp.y>=1098&&lp.y+b.height==1422;
  UI.density=1;
 }
 public static void main(String[] args){
  levels();placement();immersive();
  System.out.println("Dock: taps, one/two levels, cancellation, reposition and 4 board geometries at 3 levels OK");
  Random r=new Random(7031);
  for(int k=0;k<3000;k++){
   int w=320+r.nextInt(701),h=w+300+r.nextInt(1401);
   WindowManager wm=new WindowManager();
   WindowManager.LayoutParams lp=new WindowManager.LayoutParams();
   lp.width=Math.min(358,w-8);
   SharedPreferences sp=new SharedPreferences();
   Context ctx=new Context();
   FloatingBar bar=new FloatingBar(ctx,wm,lp,w,h,sp);
   bar.resize(215);
   int dx=r.nextInt(3*w)-w-w/2,dy=r.nextInt(3*h)-h-h/2;
   int a=lp.x,b=lp.y;
   bar.dispatchTouchEvent(new MotionEvent(0,90,45));
   if(k%4!=0)bar.dispatchTouchEvent(new MotionEvent(2,90+dx,45+dy));
   bar.dispatchTouchEvent(new MotionEvent(1,90+dx,45+dy));
   if(dx*dx+dy*dy<=64){assert bar.click==1&&bar.cancel==0;continue;}
   assert bar.cancel==1&&bar.click==0&&!bar.isDragging();
   assert lp.x==Math.max(0,Math.min(w-215,a+dx));
   assert lp.y==Math.max(0,Math.min(h-122,b+dy));
   a=lp.x;b=lp.y;
   bar.resize(Math.min(358,w-8));bar.resize(215);
   assert lp.x==a&&lp.y==b;
   lp.x=lp.y=0;
   bar=new FloatingBar(ctx,wm,lp,w,h,sp);
   assert lp.x==a&&lp.y==b;
   bar.dispatchTouchEvent(new MotionEvent(0,18,30));
   bar.dispatchTouchEvent(new MotionEvent(1,21,32));
   assert bar.click==1&&bar.cancel==0;
  }
  System.out.println("3000 simulated drags: button cancellation, normal taps, clamping, resize and position persistence OK");
 }
}
