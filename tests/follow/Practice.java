package local.board;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

public final class Practice extends Activity {
    int step;
    int lift=-1;
    String[] moves=Line.MOVES;
    boolean flip,mate,plain,cover,cool;
    int offset;
    Board board;
    static final int BG=0xff142e2c;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Window w=getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
        setContentView(board=new Board());
        setup(getIntent());
        if(state!=null){step=Math.min(moves.length,state.getInt("step",0));flip=state.getBoolean("flip",false);lift=state.getInt("lift",-1);}
    }
    @Override public void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);setup(i);}
    private void setup(Intent i) {
        mate=i.getBooleanExtra("mate",false);
        plain=i.getBooleanExtra("plain",false);
        cover=i.getBooleanExtra("cover",false);
        cool=i.getBooleanExtra("cool",false);
        offset=i.getIntExtra("offset",0);
        String custom=mate?"f8f9,e9f9,e6g7,f9f8,i4f4,a6f6,f4f6":i.getStringExtra("moves");
        moves=custom!=null&&custom.length()<=500&&custom.matches("[a-i][0-9][a-i][0-9](,[a-i][0-9][a-i][0-9])*")
                ?custom.split(","):Line.MOVES;
        int start=mate||moves==Line.MOVES?0:moves.length;
        step=Math.max(0,Math.min(i.getIntExtra("step",start),moves.length));
        String selected=i.getStringExtra("lift");
        lift=selected!=null && selected.matches("[a-i][0-9]")?Line.index(selected,0):-1;
        flip=i.getBooleanExtra("flip",false);
        board.invalidate();
    }
    @Override public void onSaveInstanceState(Bundle state){state.putInt("step",step);state.putBoolean("flip",flip);state.putInt("lift",lift);super.onSaveInstanceState(state);}

    final class Board extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final int[] xy=new int[2];
        Board(){
            super(Practice.this);
            setOnClickListener(v->{lift=-1;step=(step+1)%(moves.length+1);invalidate();});
        }
        void fill(int color){p.setShader(null);p.setColor(color);p.setStyle(Paint.Style.FILL);}
        void line(Canvas c,float x1,float y1,float x2,float y2,float size,int color){
            fill(color);p.setStrokeWidth(size);c.drawLine(x1,y1,x2,y2,p);
        }
        void text(Canvas c,String txt,float x,float y,float size,int col,boolean bold){
            fill(col);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(size);p.setFakeBoldText(bold);
            c.drawText(txt,x,y-(p.ascent()+p.descent())*.5f,p);
        }
        void drawMan(Canvas c,int x,int y,char piece){
            int index="rnbakcpRNBAKCP".indexOf(piece);
            if(index<0)return;
            int ink=cool?(index<7?0xff121937:0xffbf143b):(index<7?0xff20221f:0xffac251a);
            fill(0x425c391f);c.drawCircle(x+1,y+3,26.5f,p);
            fill(0xffb87334);c.drawCircle(x,y+1,26,p);
            fill(Color.WHITE);p.setShader(new LinearGradient(x,y-25,x,y+25,cool?0xfff8fbff:0xfffff1cb,cool?0xffbfdcea:0xffffd389,Shader.TileMode.CLAMP));c.drawCircle(x,y,25,p);
            fill(ink);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.5f);c.drawCircle(x,y,21.8f,p);
            text(c,"車馬象士将炮卒车马相仕帅炮兵".substring(index,index+1),x,y,31.5f,ink,true);
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            c.drawColor(BG);getLocationOnScreen(xy);
            c.save();c.translate(-xy[0],-xy[1]);
            float factor=getWidth()/540f;c.scale(factor,factor);c.translate(0,offset);
            text(c,"人机练习 · 测试棋盘",270,166,25,0xfffdf0d2,true);
            text(c,step==0?(mate?"四步杀":"标准开局"):("第 "+step+" 步"),270,208,19,0xffb7cebc,false);
            fill(0xff995727);c.drawRoundRect(3,237,537,836,11,11,p);
            fill(Color.WHITE);p.setShader(new LinearGradient(0,238,0,833,cool?0xffbcd7e2:0xfff4cf94,cool?0xffd9e9e9:0xffedbb76,Shader.TileMode.CLAMP));
            c.drawRoundRect(6,241,534,830,9,9,p);
            int ink=0xff855b34;
            for(int i=0;i<10;i++)line(c,38,274+58*i,502,274+58*i,1.7f,ink);
            for(int i=0;i<9;i++){
                int x=38+i*58;
                line(c,x,274,x,506,1.7f,ink);line(c,x,564,x,796,1.7f,ink);
                if(i==0||i==8)line(c,x,506,x,564,1.7f,ink);
            }
            for(int y:new int[]{274,680}){
               line(c,212,y,328,y+116,1.7f,ink);line(c,328,y,212,y+116,1.7f,ink);
            }
            text(c,"楚  河",154,535,26,ink,false);text(c,"汉  界",386,535,26,ink,false);
            char[] position=Line.board(mate?Line.PUZZLE:Line.START,moves,step);
            int from=-1,to=-1;
            if(step>0&&!plain){
                String last=moves[step-1];
                from=Line.index(last,0);to=Line.index(last,2);
            }
            for(int i=0;i<90;i++){
                int k=flip?89-i:i,x=38+i%9*58,y=274+i/9*58;
                if(from==k){fill(0xff218975);c.drawCircle(x,y,5,p);}
                if(to==k){fill(0xff218975);c.drawCircle(x,y,28.5f,p);}
                if(k!=lift)drawMan(c,x,y,position[k]);
            }
            if(lift>=0 && position[lift]!='.'){
                int i=flip?89-lift:lift;
                float raise=12f+3f*(float)Math.sin(android.os.SystemClock.uptimeMillis()*.005);
                c.save();c.translate(38+i%9*58+3,274+i/9*58-raise);
                c.scale(1.18f,1.18f);
                drawMan(c,0,0,position[lift]);c.restore();
                postInvalidateDelayed(80);
            }
            text(c,step%2==0?"红方走棋":"黑方走棋",270,893,27,0xffffdf9d,true);
            text(c,"轻触棋盘，演示下一步",270,942,20,0xffb7cebc,false);
            if(cover){
                fill(0xffe6f3f8);c.drawRoundRect(38,332,502,721,22,22,p);
                text(c,"测试弹窗",270,490,30,0xff123639,true);
            }
            c.restore();
        }
    }
}
