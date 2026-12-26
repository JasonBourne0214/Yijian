package cn.yiju.xiangqi;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static cn.yiju.xiangqi.UI.*;

final class StudyPanel extends LinearLayout {
    interface Answer {void show(Match m, Pika.Report r);}
    private final UI ui;
    private final Match m;
    private final Board view;
    private final Answer send;
    private final TextView side,action,info,mode,orient,undo,think;
    private final Switch auto;
    private final Match.Setup settings;
    private boolean thinkFirst,revealed;
    private final SharedPreferences.OnSharedPreferenceChangeListener trainingChange=(prefs,key)->{
        if("thinkFirst".equals(key)&&isAttachedToWindow())setTraining(prefs.getBoolean(key,false));
    };
    private final LinearLayout palette,variations;
    private final TextView[] candidates=new TextView[3];
    private Pika.Report current;
    private int focus;
    private boolean pinned;
    private final ArrayList<TextView> tools=new ArrayList<>();
    private final ArrayDeque<Saved> history=new ArrayDeque<>();
    private Pika.Ticket search;
    private int generation;
    private String analysis;
    private int analysisColor=GREEN;
    private final Runnable deferred=this::automatic;
    private static final String CHOICES="RNBAKCP.rnbakcp-";
    private boolean edit,thinking;
    private int pick=7,selected=-1;
    private Engine.Result hint;
    private static final class Saved {
        final char[] cells; final boolean[] warning; final boolean turn,bottom;
        Saved(Match m){cells=m.board.clone();warning=m.unsure.clone();turn=m.red;bottom=m.bottom;}
    }
    StudyPanel(Context c,Match match,boolean startEdit,Runnable close,Answer callback){
        super(c);ui=new UI(c);m=match;edit=startEdit;send=callback;
        settings=new Match.Setup(c);thinkFirst=settings.prefs.getBoolean("thinkFirst",false);
        setBackgroundColor(PAPER);setOrientation(VERTICAL);ui.pad(this,14,10);
        LinearLayout head=ui.row();
        TextView title=ui.txt(send==null?"棋盘推演":"核对棋盘",21,INK,true);
        title.setSingleLine();title.setAutoSizeTextTypeUniformWithConfiguration(13,21,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        ui.flex(head,title);
        if(send==null){
            auto=new Switch(c);auto.setText("自动分析");auto.setTextColor(GREEN);auto.setTextSize(14);
            auto.setMinHeight(ui.d(46));auto.setSwitchPadding(ui.d(5));
            auto.setChecked(settings.prefs.getBoolean("studyAuto",true));
            auto.setOnCheckedChangeListener((button,enabled)->{
                settings.prefs.edit().putBoolean("studyAuto",enabled).apply();
                reset();
            });
            head.addView(auto);ui.gap(head,9);
        }else auto=null;
        head.addView(ui.button(send==null?"返回":"收起",SAND,INK,close));
        addView(head);
        ui.gap(this,5);
        info=ui.txt("",14,GREEN,true);info.setMinLines(2);info.setMaxLines(3);addView(info);
        ui.gap(this,5);
        variations=ui.row();
        for(int i=0;i<3;i++){
            final int index=i;
            TextView t=ui.button("",WHITE,INK,()->{
                if(concealed()||current==null||index>=current.choices.length)return;
                focus=index;pinned=true;selected=-1;showResult(current);
            });
            ui.pad(t,2,4);t.setMinHeight(ui.d(40));
            if(i>0)ui.gap(variations,5);
            ui.flex(variations,t);candidates[i]=t;
        }
        variations.setVisibility(GONE);addView(variations);ui.gap(this,4);
        view=new Board(c);ui.flex(this,view);ui.gap(this,7);
        palette=ui.col();
        for(int j=0;j<2;j++){
            LinearLayout row=ui.row();
            for(int i=0;i<8;i++){
                final int idx=i+8*j;
                char p=CHOICES.charAt(idx);
                TextView t=ui.button(p=='.'?"擦除":p=='-'?"清空":glyph(p),WHITE,j==0?RED:INK,()->choose(idx));
                ui.pad(t,0,1);t.setMinHeight(ui.d(38));
                tools.add(t);ui.flex(row,t);if(i<7)ui.gap(row,3);
            }
            palette.addView(row);ui.gap(palette,4);
        }
        addView(palette);
        LinearLayout bar=ui.row();
        mode=ui.button("",SAND,INK,this::mode);
        orient=ui.button("",SAND,INK,this::flip);
        undo=ui.button("撤销",SAND,INK,this::undo);
        think=ui.button("先想后看",SAND,INK,this::toggleTraining);
        for(TextView t:new TextView[]{mode,orient,undo,think}){
            if(t!=mode)ui.gap(bar,4);
            ui.pad(t,2,4);ui.flex(bar,t);
        }
        addView(bar);ui.gap(this,7);
        LinearLayout foot=ui.row();
        side=ui.button("",WHITE,RED,this::changeSide);
        action=ui.button("",GREEN,WHITE,this::best);
        ui.flex(foot,side);ui.gap(foot,7);ui.flex(foot,action);addView(foot);
        refresh();
    }
    void remember(){history.push(new Saved(m));if(history.size()>80)history.removeLast();}
    // Manual overlay verification still works on the exact board the user confirmed.
    // Local study can change the position while an old search winds down.
    private boolean locked(){return send!=null && thinking;}
    private boolean concealed(){return thinkFirst&&!revealed;}
    private boolean canReveal(){
        return send==null&&concealed()&&(current!=null||thinking||(!edit&&analysis==null));
    }
    private void toggleTraining(){
        if(locked())return;
        setTraining(!thinkFirst);
        settings.prefs.edit().putBoolean("thinkFirst",thinkFirst).apply();
    }
    private void setTraining(boolean enabled){
        if(thinkFirst==enabled)return;
        thinkFirst=enabled;revealed=false;selected=-1;
        // Changing the presentation of a verified position does not invalidate its search.
        if(current!=null)showResult(current);
        else{refresh();queueAuto();}
    }
    private void undo(){
        if(locked()||history.isEmpty())return;
        Saved s=history.pop();m.board=s.cells;m.red=s.turn;m.unsure=s.warning;m.bottom=s.bottom;reset();
    }
    private void changeSide(){if(!locked()){m.red=!m.red;reset();}}
    private void mode(){if(!locked()){edit=!edit;reset();}}
    private void flip(){
        if(locked())return;
        remember();
        if(send==null)m.bottom=!m.bottom;else m.reverseColorsView();
        reset();
    }
    private void choose(int i){
        if(locked())return;
        if(i==15){
            remember();Arrays.fill(m.board,'.');m.accept();pick=0;
        }else pick=i;
        reset();
    }
    private void cancelSearch(){
        removeCallbacks(deferred);generation++;
        if(search!=null)search.cancel();
        search=null;thinking=false;analysis=null;revealed=false;resetChoices();
    }
    private void reset(){
        cancelSearch();selected=-1;refresh();queueAuto();
    }
    private boolean canAuto(){
        return auto!=null&&(thinkFirst||auto.isChecked())&&!edit&&!thinking&&analysis==null
            &&isAttachedToWindow()&&getWindowVisibility()==VISIBLE&&m.doubts()==0&&m.check()==null;
    }
    private void queueAuto(){
        removeCallbacks(deferred);
        // Coalesce double taps and rapid undo steps before loading the network.
        if(canAuto())postDelayed(deferred,160);
    }
    private void automatic(){if(canAuto())begin(true);}
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        settings.prefs.registerOnSharedPreferenceChangeListener(trainingChange);
        thinkFirst=settings.prefs.getBoolean("thinkFirst",false);
        refresh();queueAuto();
    }
    @Override protected void onWindowVisibilityChanged(int visibility){
        super.onWindowVisibilityChanged(visibility);
        if(auto==null)return;
        if(visibility==VISIBLE)queueAuto();
        else if(thinking){cancelSearch();refresh();}
        else{
            removeCallbacks(deferred);
            if(thinkFirst&&revealed&&current!=null){revealed=false;showResult(current);}
        }
    }
    private void refresh(){
        side.setText(who(m.red)+"走  ⇄");side.setTextColor(m.red?RED:INK);
        mode.setText(edit?"完成摆棋":"编辑棋子");
        orient.setText(send==null?"翻转棋盘":(who(m.bottom)+"在下"));
        palette.setVisibility(edit?VISIBLE:GONE);
        if(auto!=null)auto.setVisibility(edit||thinkFirst?GONE:VISIBLE);
        think.setTextColor(thinkFirst?WHITE:INK);think.setBackground(ui.box(thinkFirst?GREEN:SAND,12));
        think.setContentDescription(thinkFirst?"先想后看已开启，点按关闭":"先想后看已关闭，点按开启");
        undo.setAlpha(history.isEmpty()?.48f:1f);
        for(int i=0;i<tools.size();i++){
            TextView t=tools.get(i);
            int fg=i%8==7?MUTED:i<8?RED:INK;
            t.setBackground(ui.box(i==pick?fg:WHITE,9));t.setTextColor(i==pick?WHITE:fg);
        }
        String err=m.check();
        int n=m.doubts();
        String prompt;
        if(n>0)prompt=n+" 处待核对。确认黄圈内的棋子后再分析。";
        else if(err!=null)prompt=err;
        else if(edit)prompt=pick==7?"点棋子可擦除。选好棋子后点交叉点摆放。":"已选"+who(pick<8)+glyph(CHOICES.charAt(pick))+"，点交叉点摆放。";
        else if(selected>=0)prompt="点目标位置落子，再点原处取消选择。";
        else if(analysis!=null)prompt=analysis;
        else if(thinkFirst)prompt=send==null?"自动分析局面，想好后点「支招」。":"核对后点「确认并分析」，回到悬浮窗查看评分。";
        else if(auto!=null&&auto.isChecked())prompt="落子后自动分析下一手。计算时也能走棋。";
        else prompt="点己方棋子再点落点，或直接查看推荐。";
        info.setText(prompt);info.setTextColor(err!=null||n>0?RED:GREEN);
        if(analysis!=null&&selected<0&&!edit)info.setTextColor(analysisColor);
        action.setText(actionLabel(n));
        view.invalidate();
    }
    private String actionLabel(int doubts){
        if(doubts>0)return "确认并分析";
        if(canReveal())return "支招";
        if(thinking)return search!=null&&search.stop?"正在收尾…":thinkFirst?"结束计算":"提前出招";
        if(send!=null)return thinkFirst?"确认并分析":"显示箭头";
        if(thinkFirst&&hint==null)return "分析局面";
        return hint==null?"推荐走法":"重新分析";
    }
    void tap(int i){
        if(locked())return;
        if(edit){
            remember();m.board[i]=CHOICES.charAt(pick);m.unsure[i]=false;reset();return;
        }
        if(selected==i){selected=-1;refresh();return;}
        if(m.board[i]!='.'&&Character.isUpperCase(m.board[i])==m.red){
            selected=i;refresh();return;
        }
        if(selected<0)return;
        if(!Engine.legal(m.board,m.red,selected,i)){
            info.setText(m.check()==null?"这一步不合规则，请换个落点。":m.check());return;
        }
        remember();m.board[i]=m.board[selected];m.board[selected]='.';m.unsure[i]=m.unsure[selected]=false;
        m.red=!m.red;reset();
    }
    @Override protected void onDetachedFromWindow(){
        settings.prefs.unregisterOnSharedPreferenceChangeListener(trainingChange);
        cancelSearch();
        super.onDetachedFromWindow();
    }
    private void best(){
        if(canReveal()&&m.doubts()==0&&m.check()==null){
            // Reveal is scoped to this position. If the first iteration has not arrived,
            // the next callback will reveal it without stopping or restarting the engine.
            revealed=true;selected=-1;
            if(current!=null)showResult(current);
            else if(thinking)refresh();
            else begin(false);
            return;
        }
        if(thinking){
            if(search!=null){search.stop=true;action.setText("正在收尾…");}
            return;
        }
        revealed=false;begin(false);
    }
    private void resetChoices(){
        current=null;hint=null;focus=0;pinned=false;variations.setVisibility(GONE);
        // Drop prior move text from accessibility as well as the visual tree.
        for(TextView t:candidates){t.setText("");t.setContentDescription(null);t.setVisibility(GONE);}
    }
    private void showResult(Pika.Report report){
        if(report.move==null){
            resetChoices();analysisColor=RED;analysis=who(m.red)+"已无合法走法。";
        }else if(concealed()){
            resetChoices();current=report;analysisColor=report.nativeSearch?GREEN:RED;
            analysis=report.evaluation()+"  ·  "+report.details()+(thinking?"  计算中":"")
                +"\n想好后点「支招」查看走法。";
        }else{
            int next=0;
            if(pinned&&hint!=null){
                for(int i=0;i<report.choices.length;i++){
                    Engine.Result move=report.choices[i].move;
                    if(move.from==hint.from&&move.to==hint.to)next=i;
                }
            }
            if(report!=current)focus=next;
            current=report;
            Pika.Choice picked=report.choices[focus];
            hint=picked.move;analysisColor=report.nativeSearch?GREEN:RED;
            analysis=picked.evaluation()+"  ·  "+report.details(picked)+(thinking?"  计算中":"")
                +"\n"+(focus==0?"首选 ":"备选 ")+hint.text+(picked.line.isEmpty()?"":"  →  "+picked.line);
            for(int i=0;i<candidates.length;i++){
                TextView t=candidates[i];t.setVisibility(i<report.choices.length?VISIBLE:GONE);
                if(i>=report.choices.length){t.setText("");t.setContentDescription(null);continue;}
                t.setText(report.choices[i].move.text);
                t.setTextColor(i==focus?WHITE:INK);t.setBackground(ui.box(i==focus?GREEN:WHITE,10));
                t.setContentDescription("候选 "+(i+1)+" "+report.choices[i].move.text+" "+report.choices[i].evaluation());
            }
            variations.setVisibility(VISIBLE);
        }
        refresh();
        if(edit){info.setText(analysis);info.setTextColor(analysisColor);}
    }
    private void begin(boolean automatic){
        String err=m.check();
        if(err!=null){info.setText(err);info.setTextColor(RED);return;}
        removeCallbacks(deferred);
        if(!automatic){selected=-1;m.accept();}
        resetChoices();thinking=true;
        analysisColor=GREEN;analysis="正在为"+who(m.red)+"计算…";
        if(selected<0){info.setTextColor(GREEN);info.setText(analysis);}
        action.setText(actionLabel(0));view.invalidate();
        final boolean r=m.red;
        final int id=++generation;
        int ms=settings.time();
        search=Brain.request(getContext(),m.board,r,ms,new Brain.Listener(){
            public void progress(String s){
                if(id!=generation||!isAttachedToWindow()||!thinking)return;
                if(current!=null)return;
                analysis=who(r)+"分析    "+s;
                if(selected<0)info.setText(analysis);
            }
            public void interim(Pika.Report report){
                if(id==generation&&isAttachedToWindow()&&thinking&&send==null&&report.move!=null)showResult(report);
            }
            public void done(Pika.Report report){
                if(id!=generation||!isAttachedToWindow()||!thinking)return;
                thinking=false;search=null;
                if(report.move!=null&&send!=null){send.show(m,report);return;}
                showResult(report);
            }
        });
    }
    final class Board extends View {
        float unit,ox,oy;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Board(Context c){super(c);setContentDescription("象棋棋盘");setClickable(true);}
        protected void onDraw(Canvas cv){
            unit=Math.min(getWidth()/9.4f,getHeight()/10.4f);if(unit<1)return;
            ox=getWidth()*.5f-4*unit;oy=getHeight()*.5f-4.5f*unit;
            cv.save();cv.translate(ox,oy);cv.scale(unit,unit);
            p.setStyle(Paint.Style.FILL);p.setColor(0xffefddbb);
            cv.drawRoundRect(-.68f,-.68f,8.68f,9.68f,.31f,.31f,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.026f);p.setColor(0xff917454);
            cv.drawRect(-.075f,-.075f,8.075f,9.075f,p);
            for(int i=0;i<10;i++)cv.drawLine(0,i,8,i,p);
            for(int i=0;i<=8;i++){
                cv.drawLine(i,0,i,i==0||i==8?9:4,p);cv.drawLine(i,5,i,9,p);
            }
            for(int y=0;y<=7;y+=7){cv.drawLine(3,y,5,y+2,p);cv.drawLine(5,y,3,y+2,p);}
            for(int r:new int[]{2,3,6,7})for(int x=0;x<9;x++){
                if((r==2||r==7)?(x!=1&&x!=7):x%2!=0)continue;
                for(int i=-1;i<2;i+=2)for(int j=-1;j<2;j+=2){
                    if(x+i<0||x+i>8)continue;
                    cv.drawLine(x+i*.09f,r+j*.09f,x+i*.22f,r+j*.09f,p);
                    cv.drawLine(x+i*.09f,r+j*.09f,x+i*.09f,r+j*.22f,p);
                }
            }
            for(int z=0;z<90;z++){
                int i=m.index(z),x=z%9,y=z/9;
                char t=m.board[i];
                if(t!='.'){
                    int ink=Character.isUpperCase(t)?RED:INK;
                    p.setStyle(Paint.Style.FILL);p.setColor(0xffb29a6b);
                    cv.drawCircle(x,y+.035f,.455f,p);p.setColor(0xfffff4d9);cv.drawCircle(x,y,.452f,p);
                    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.027f);p.setColor(ink);cv.drawCircle(x,y,.404f,p);

                }
                if(selected==i||m.unsure[i]){
                    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.082f);
                    p.setColor(selected==i?GREEN:0xffff9400);cv.drawCircle(x,y,.46f,p);
                }
            }
            cv.restore();
            // Older hardware renderers round sub-pixel font sizes to zero
            // before applying canvas transforms. Lay out text in device pixels.
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xff806043);p.setTextSize(unit*.45f);p.setTypeface(Typeface.SERIF);
            float river=oy+4.5f*unit-(p.ascent()+p.descent())/2;
            cv.drawText("楚 河",ox+2*unit,river,p);
            cv.drawText("汉 界",ox+6*unit,river,p);
            p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(unit*.565f);
            float center=oy-(p.ascent()+p.descent())/2;
            for(int z=0;z<90;z++){
                char t=m.board[m.index(z)];
                if(t=='.')continue;
                p.setColor(Character.isUpperCase(t)?RED:INK);
                cv.drawText(glyph(t),ox+(z%9)*unit,center+(z/9)*unit,p);
            }
            if(!concealed()&&hint!=null&&selected<0){
                int f=m.index(hint.from),t=m.index(hint.to);
                arrow(cv,ox+unit*(f%9),oy+unit*(f/9),ox+unit*(t%9),oy+unit*(t/9),unit);
            }
        }
        public boolean onTouchEvent(MotionEvent e){
            if(e.getActionMasked()==MotionEvent.ACTION_UP && unit>0){
                int x=Math.round((e.getX()-ox)/unit),y=Math.round((e.getY()-oy)/unit);
                if(x>=0&&x<9&&y>=0&&y<10)tap(m.index(9*y+x));
            }
            return true;
        }
    }
}
