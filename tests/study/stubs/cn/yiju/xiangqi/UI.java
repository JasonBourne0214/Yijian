package cn.yiju.xiangqi;
import android.widget.*;
import android.content.*;
import android.view.*;
public class UI {
    public static final int GREEN=1,SAND=2,INK=3,WHITE=4,PAPER=5,RED=6,MUTED=7;
    Context c;UI(Context c){this.c=c;}
    void pad(View v,int x,int y){}
    LinearLayout row(){return new LinearLayout(c);}
    LinearLayout col(){return row();}
    int d(int n){return n;}
    Object box(int color,int size){return null;}
    void gap(View v,int n){}
    void flex(View v,View w){}
    TextView txt(String s,int n,int col,boolean b){TextView t=new TextView(c);t.setText(s);return t;}
    TextView button(String s,int col,int fg,Runnable r){TextView t=txt(s,14,col,true);t.click=r;return t;}
    static String glyph(char c){return Character.toString(c);}
    static String who(boolean red){return red?"红方":"黑方";}
    static void arrow(android.graphics.Canvas c,float a,float b,float d,float e,float f){}
}
