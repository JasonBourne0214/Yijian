package cn.yiju.xiangqi;

import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.util.TypedValue;
import static cn.yiju.xiangqi.UI.*;

/** The service and the in-app preview share the same per-board preferences. */
final class Appearance {
    private static final int[] BACKS={DARK,0xff202e49,0xff553326};
    private static final int[] INKS={0xff007567,0xff1755dc,0xffd12827,0xff872eca};
    private static final String[] KEYS={"tone","size","format","guide","ink"};
    private static final int[] LIMITS={3,3,2,3,4}, DEFAULTS={0,1,0,0,0};
    private final int[] value=new int[KEYS.length];
    private final SharedPreferences prefs;
    private final String title;
    private int opacity;
    Appearance(Match.Setup setup){
        prefs=setup.prefs;title=setup.title;
        for(int i=0;i<value.length;i++)
            value[i]=Math.min(LIMITS[i]-1,Math.max(0,prefs.getInt("look."+KEYS[i],DEFAULTS[i])));
        opacity=Math.min(100,Math.max(60,prefs.getInt("look.alpha",96)));
    }
    private static final int[] PAPERS={PAPER,0xfff0f4fa,0xfffaf0e8};
    int tone(){return BACKS[value[0]];}
    int homeColor(){return BACKS[prefs.getInt("look.appTone",value[0])];}
    int paper(){return PAPERS[prefs.getInt("look.paper",0)];}
    int appDelta(){int n=prefs.getInt("look.appSize",1);return n==0?-1:n==1?0:2;}
    int width(){return prefs.getInt("look.width",358);}
    int labelSize(){return 14+2*value[1];}
    boolean depth(){return value[2]==0;}
    // Respect the selected size. On small screens let Android fit the text to
    // its actual button, without multiplying the minimum by system font scale.
    private void fit(UI ui,TextView t,int min,int target){
        int low=ui.d(min);
        int high=Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,target,
                ui.c.getResources().getDisplayMetrics()));
        high=Math.min(ui.d(target*1.22f),Math.max(low,high));
        t.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,high);
        if(high>low)t.setAutoSizeTextTypeUniformWithConfiguration(low,high,1,TypedValue.COMPLEX_UNIT_PX);
    }
    void button(UI ui,TextView t,boolean symbol){
        int height=ui.d(40+value[1]*2);
        t.setMinHeight(height);t.setMinimumHeight(height);
        ui.pad(t,1,3);
        t.setSingleLine(false);t.setMaxLines(1);
        fit(ui,t,symbol?18:14,symbol?23:labelSize());
    }
    int background(){return (BACKS[value[0]]&0xffffff)|(Math.round(opacity*2.55f)<<24);}
    int ink(){return INKS[value[4]];}
    boolean marked(){return value[3]!=2;}
    boolean line(){return value[3]==0;}
    void style(UI ui,View strip,TextView info){
        strip.setBackground(ui.box(background(),16));
        ui.pad(strip,5,5);
        info.setMinHeight(ui.d(40+value[1]*2));
        info.setBackground(ui.box(tone(),10));
        ui.pad(info,2,2);
        fit(ui,info,12,labelSize());
    }
    private static final class Panel {
        private final UI ui;
        private final Appearance a;
        private final Runnable update;
        private final TextView[][] choices=new TextView[KEYS.length][];
        private final TextView percent;
        private final SeekBar seek;
        private final LinearLayout body;
        private void paint(int k){
            for(int j=0;j<choices[k].length;j++){
                boolean on=a.value[k]==j;
                TextView t=choices[k][j];
                int accent=k==4?INKS[j]:k==0?BACKS[j]:GREEN;
                t.setBackground(ui.box(on?accent:SAND,10));
                t.setTextColor(on?WHITE:accent);
                t.setSelected(on);
            }
        }
        private void choice(int k,String name,String... labels){
            LinearLayout row=ui.row();row.addView(ui.txt(name,14,INK,true),ui.d(64),W);
            choices[k]=new TextView[labels.length];
            for(int i=0;i<labels.length;i++){
                final int at=i;
                if(i>0)ui.gap(row,4);
                TextView t=ui.button(labels[i],SAND,INK,()->{
                    a.value[k]=at;paint(k);
                    a.prefs.edit().putInt("look."+KEYS[k],at).apply();
                    update.run();
                });
                t.setMinimumHeight(ui.d(39));ui.pad(t,2,4);ui.flex(row,t);choices[k][i]=t;
            }
            paint(k);body.addView(row);ui.gap(body,8);
        }
        private void reset(){
            SharedPreferences.Editor e=a.prefs.edit();
            for(int i=0;i<KEYS.length;i++){
                a.value[i]=DEFAULTS[i];paint(i);e.remove("look."+KEYS[i]);
            }
            a.opacity=96;e.remove("look.alpha").remove("look.width").apply();
            seek.setProgress(36);percent.setText("96%");update.run();
        }
        Panel(UI ui,Appearance a,Runnable update){
            this.ui=ui;this.a=a;this.update=update;body=ui.col();
            choice(0,"底色","松绿","藏蓝","栗棕");
            LinearLayout slider=ui.row();
            slider.addView(ui.txt("不透明度",14,INK,true),ui.d(64),W);
            percent=ui.txt(a.opacity+"%",14,GREEN,true);percent.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
            seek=new SeekBar(ui.c);seek.setMax(40);seek.setProgress(a.opacity-60);seek.setMinimumHeight(ui.d(38));
            seek.setContentDescription("悬浮窗背景不透明度，60% 至 100%");
            seek.setProgressTintList(ColorStateList.valueOf(GREEN));seek.setThumbTintList(ColorStateList.valueOf(GREEN));
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar bar,int n,boolean fromUser){
                    if(!fromUser)return;
                    a.opacity=60+n;percent.setText(a.opacity+"%");update.run();
                    a.prefs.edit().putInt("look.alpha",a.opacity).apply();
                }
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
            });
            ui.flex(slider,seek);slider.addView(percent,ui.d(49),W);
            body.addView(slider);ui.gap(body,8);
            choice(1,"大小","小","标准","大");
            choice(2,"走法栏","显示层数","隐藏层数");
            choice(3,"棋盘","箭头","起落点","无标记");
            choice(4,"标记色","绿","蓝","红","紫");
        }
    }
    private View controls(UI ui,Runnable change,Runnable close,boolean floating){
        Panel panel=new Panel(ui,this,change);
        LinearLayout card=ui.col();card.setBackground(ui.box(WHITE,20));ui.pad(card,14,10);card.setClickable(true);
        LinearLayout head=ui.row();
        ui.flex(head,ui.txt(floating?"悬浮窗外观":"显示设置",17,INK,true));
        TextView reset=ui.button("恢复默认",0,MUTED,panel::reset);ui.pad(reset,5,4);head.addView(reset);
        ui.gap(head,7);TextView ok=ui.button("完成",GREEN,WHITE,close);ok.setMinimumHeight(ui.d(40));head.addView(ok,ui.d(63),W);
        card.addView(head);ui.gap(card,9);
        ScrollView scroll=ui.scroll(panel.body);scroll.setBackgroundColor(0);scroll.setVerticalScrollBarEnabled(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        if(floating)ui.flex(card,scroll);else card.addView(scroll,M,W);
        if(floating){
            Switch practice=new Switch(ui.c);
            practice.setText("先想后看   ·   点显示才看走法");
            practice.setTextSize(14);practice.setTextColor(INK);
            practice.setMinHeight(ui.d(44));practice.setChecked(prefs.getBoolean("thinkFirst",false));
            practice.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("thinkFirst",on).apply());
            card.addView(practice,M,W);
        }
        return card;
    }
    View editor(UI ui,Runnable change,Runnable close){
        return controls(ui,change,close,true);
    }
    View preview(UI ui,Runnable close){
        LinearLayout page=ui.col();ui.pad(page,15,15);
        LinearLayout head=ui.row();ui.flex(head,ui.txt("悬浮窗外观",22,INK,true));
        head.addView(ui.button("返回",SAND,GREEN,close));page.addView(head);ui.gap(page,6);
        page.addView(ui.small(title+"  ·  实时预览，可在「界面设计」中定制首页"));ui.gap(page,12);
        LinearLayout sample=ui.col();sample.setBackground(ui.box(0xffead1a4,19));ui.pad(sample,6,6);
        LinearLayout strip=ui.col(),toolbar=ui.row(),moves=ui.row();
        TextView info=ui.txt("",15,WHITE,true);info.setMaxLines(2);info.setGravity(Gravity.CENTER);
        TextView handle=ui.txt("﹀",16,DARK,true);handle.setGravity(Gravity.CENTER);
        strip.addView(handle,M,ui.d(22));ui.flex(toolbar,info);ui.gap(toolbar,4);
        String[] labels={"暂停","隐藏","⋯","炮二平五\n红优35分","马二进三\n红优21分","相三进五\n均势"};
        TextView[] keys=new TextView[labels.length];
        for(int i=0;i<labels.length;i++){
            TextView item=keys[i]=ui.txt(labels[i],16,i==0||i==3?WHITE:DARK,true);
            item.setGravity(Gravity.CENTER);
            item.setBackground(ui.box(i==0||i==3?tone():PALE,10));
            if(i<3){
                toolbar.addView(item,ui.d(i==2?32:48),W);if(i<2)ui.gap(toolbar,4);
            }else{if(i>3)ui.gap(moves,4);ui.flex(moves,item);}
        }
        strip.addView(toolbar);ui.gap(strip,4);strip.addView(moves);
        sample.addView(strip,M,W);
        View board=new View(ui.c){
            protected void onDraw(Canvas c){
                float u=Math.min(getWidth()/6.2f,getHeight()*.72f),y=getHeight()*.53f,x=getWidth()*.5f;
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xffbc935f);p.setStrokeWidth(u*.026f);
                c.drawLine(0,y,getWidth(),y,p);
                for(int i=-3;i<=2;i++)c.drawLine(x+(i+.5f)*u,0,x+(i+.5f)*u,getHeight(),p);
                float from=x+1.5f*u,to=x-1.5f*u;
                c.save();c.translate(-.5f*u,0);
                p.setColor(0xffffe5b5);c.drawCircle(x+2*u,y,.39f*u,p);
                p.setColor(RED);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(.48f*u);
                c.drawText("炮",x+2*u,y-(p.ascent()+p.descent())/2,p);c.restore();
                if(marked())UI.endpoints(c,from,y,to,y,u,u,u,61,58,ink(),line());
            }
        };
        ui.gap(sample,4);sample.addView(board,M,ui.d(77));page.addView(sample);ui.gap(page,12);
        Runnable refresh=()->{style(ui,strip,info);info.setText("红优 35 分\n执红"+(depth()?" · 15 层":""));
            strip.setBackground(ui.box((background()&0xff000000)|0x00fffefa,16));
            info.setBackground(ui.box(WHITE,10));info.setTextColor(RED);
            for(int i=0;i<keys.length;i++){
                button(ui,keys[i],i==2);
                if(i>=3)keys[i].setLines(2);
            }
            keys[0].setBackground(ui.box(tone(),10));keys[3].setBackground(ui.box(tone(),10));
            board.invalidate();};
        refresh.run();
        page.addView(controls(ui,refresh,close,false),M,W);ui.gap(page,10);
        page.addView(ui.small("修改自动保存。练习时可在「⋯」里调整外观。点按或上下拖动小箭头可切换三档。"));
        return ui.scroll(page);
    }
}
