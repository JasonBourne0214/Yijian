package android.view;
public class View {
    public static final int VISIBLE=0,GONE=8;
    public android.content.Context c;
    public int vis=0,win=0;
    boolean attached=false;
    public java.util.LinkedList<Runnable> q=new java.util.LinkedList<>();
    public View(android.content.Context c){this.c=c;}
    public android.content.Context getContext(){return c;}
    protected void onAttachedToWindow(){attached=true;}
    protected void onDetachedFromWindow(){attached=false;}
    protected void onWindowVisibilityChanged(int v){win=v;}
    public int getWindowVisibility(){return win;}
    public void invalidate(){} public void setClickable(boolean b){}
    public String description;
    public void setVisibility(int v){vis=v;} public void setContentDescription(String s){description=s;}
    public void setBackgroundColor(int c){} public void setBackground(Object d){}
    public int getWidth(){return 0;}public int getHeight(){return 0;}
    public void setAlpha(float f){}
    public boolean isAttachedToWindow(){return attached;}
    public void removeCallbacks(Runnable r){q.removeIf(t->t==r);}
    public void postDelayed(Runnable r,long ms){q.add(r);}
    public void flush(){while(!q.isEmpty())q.remove().run();}
}
