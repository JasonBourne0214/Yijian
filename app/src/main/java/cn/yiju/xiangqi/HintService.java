package cn.yiju.xiangqi;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import static cn.yiju.xiangqi.UI.*;

/**
 * One consent token and virtual display per service. Manual mode reads on demand.
 * Explicit practice mode takes periodic samples. No full frame is saved.
 */
public final class HintService extends Service {
    static volatile boolean running;
    private static final String STOP="cn.yiju.xiangqi.STOP", CHANNEL="board";
    private static final int FIRST=0, ALIGN=1, HINT=2, REJOIN=3;
    private static final int NORMAL=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private WindowManager windows;
    private WindowManager.LayoutParams position;
    private UI ui;
    private Match.Setup setup;
    private Match last;
    private Pika.Ticket search;
    private FloatingBar bar;
    private boolean rising,hideMoves;
    private int level;
    private LinearLayout tools,adjust;
    private TextView eye,rest;
    private char[] opponentBoard;
    private Pika.Report opponentBest;
    private Pika.Ticket review;
    private String verdict="";
    private DockHandle fold;
    private TextView more,relocate;
    private volatile DockHandle.Mark handleMark;
    private boolean contentHidden,canAlign,alignable;
    private int lossMoves;
    private long lossSince=-1,lastPark=-10000;
    static final String LOOKS="cn.yiju.xiangqi.LOOKS";
    private LinearLayout menu,single;
    private Appearance look;
    private FrameLayout editor;
    private long holdUntil;
    private final TextView[] moveKeys=new TextView[3];
    private TextView looks,close;
    private LinearLayout choices;
    private Match displayedPosition;
    private Pika.Report displayed;
    private int selectedMove,pinnedFrom=-1,pinnedTo=-1;
    private boolean fromCache,revealed,unknownTurn,looking,wrongSize;
    private boolean concealed(){return setup.thinkFirst()?!revealed:hideMoves;}
    private final Forecast forecast=new Forecast((board,side,ms,done)->
        Brain.predict(this,board,side,ms,new Brain.Listener(){
            public void progress(String status){}
            public void done(Pika.Report report){done.accept(report);}
        }));
    private final Runnable refreshAppearance=()->{
        if(!this.closed&&bar!=null&&editor==null){look=new Appearance(setup);applyLook();}
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener changes=(prefs,key)->{
        if(key!=null&&key.startsWith("look.")){
            handler.removeCallbacks(refreshAppearance);handler.post(refreshAppearance);
        }else if("thinkFirst".equals(key)){
            modeChanged();
        }else if("forecast".equals(key)&&!prefs.getBoolean("forecast",true)){
            forecast.clear();
        }else if("sample".equals(key)&&MainActivity.visible&&this.practice!=null&&!this.closed){
            // A user can clear the stored skins or teach a new one from an
            // imported photo while following. Drop the old in-memory copies too.
            stopPractice("更新棋盘");
            startPractice();
        }
    };
    private TextView follow;
    private PracticeSession practice;
    private Match positionNow;
    private Pika.Report readyHint;
    private boolean settled,shown;
    private View sheet,arrow;
    private TextView info,go,check,reframe;
    private int width,height,w,h,serial;
    private boolean red=true,busy,closed;
    private final MediaProjection.Callback callback=new MediaProjection.Callback(){
        @Override public void onStop(){stopSelf();}
        @Override public void onCapturedContentVisibilityChanged(boolean visible){
            boolean hidden=!visible;
            if(closed||contentHidden==hidden)return;
            contentHidden=hidden;
            if(practice!=null){
                if(contentHidden)unavailable("等棋盘返回",false);
                practice.screenChanged();
            }
        }
        @Override public void onCapturedContentResize(int cw,int ch){
            if(closed||cw<=0||ch<=0)return;
            // The capture is fitted into the existing reader. Discard samples
            // from before the fit changed and localize again on the next image.
            if(practice!=null)practice.screenChanged();
        }
    };
    private final BroadcastReceiver lock=new BroadcastReceiver(){
        public void onReceive(Context c,Intent intent){stopSelf();}
    };
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        Context visual=this;
        if(Build.VERSION.SDK_INT>=30){
            Display screen=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
            if(screen!=null){
                visual=createDisplayContext(screen).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,null);
                visual.setTheme(R.style.AppTheme);
            }
        }
        ui=new UI(visual);setup=new Match.Setup(this);windows=visual.getSystemService(WindowManager.class);
    }
    private void foreground(){
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"悬浮条",NotificationManager.IMPORTANCE_LOW));
        PendingIntent end=PendingIntent.getService(this,11,new Intent(this,HintService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.logo)
                .setContentTitle("弈见 · "+setup.title+"屏幕提示已开启").setContentText("点这里关闭悬浮条并停止屏幕共享")
                .setOngoing(true).setContentIntent(end).addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"停止共享",end).build()).build();
        if(Build.VERSION.SDK_INT>=29)startForeground(23,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(23,n);
    }
    @Override public int onStartCommand(Intent i,int flags,int startId){
        if(i==null||STOP.equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(LOOKS.equals(i.getAction())){
            if(projection==null)stopSelf();else openEditor();
            return START_NOT_STICKY;
        }
        if(projection!=null)return START_NOT_STICKY;
        try{
            foreground();
            if(!Settings.canDrawOverlays(this))throw new IllegalStateException();
            Point size=dimensions();width=size.x;height=size.y;
            if(width>height){end("请竖屏打开屏幕提示");return START_NOT_STICKY;}
            float scale=Math.min(1f,Math.min(1080f/width,2600f/height));
            w=Math.round(width*scale);h=Math.round(height*scale);
            Intent grant=i.getParcelableExtra("grant");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,grant);
            projection.registerCallback(callback,handler);
            display=projection.createVirtualDisplay("弈见",w,h,Math.round(scale*getResources().getDisplayMetrics().densityDpi),
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,null,null,handler);
            if(display==null)throw new IllegalStateException();
            IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
            if(Build.VERSION.SDK_INT>=33) registerReceiver(lock,filter,RECEIVER_NOT_EXPORTED);else registerReceiver(lock,filter);
            red=setup.bottom();buildBar();running=true;startPractice();
        }catch(RuntimeException ex){end("无法开启，请检查悬浮窗和屏幕共享权限后重试");}
        return START_NOT_STICKY;
    }
    private Point dimensions(){
        if(Build.VERSION.SDK_INT>=30){
            Rect r=windows.getMaximumWindowMetrics().getBounds();return new Point(r.width(),r.height());
        }
        Point p=new Point();windows.getDefaultDisplay().getRealSize(p);return p;
    }
    @Override public void onConfigurationChanged(Configuration changed){
        super.onConfigurationChanged(changed);
        if(display==null)return;
        Point p=dimensions();
        boolean previous=wrongSize;
        wrongSize=width!=p.x||height!=p.y;
        if(previous!=wrongSize&&practice!=null)practice.screenChanged();
    }
    private WindowManager.LayoutParams params(int w,int h,int flags){
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(w,h,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                flags,PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.LEFT;
        return lp;
    }
    private void end(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();stopSelf();}
    private void dismiss(View v){if(v!=null)try{windows.removeViewImmediate(v);}catch(RuntimeException ignored){}}
    private TextView key(String label,int bg,int fg,Runnable run){
        TextView t=ui.button(label,bg,fg,run);ui.pad(t,6,3);t.setMinimumHeight(ui.d(40));return t;
    }
    private void buildBar(){
        look=new Appearance(setup);
        position=params(Math.min(width-ui.d(8),ui.d(look.width())),W,NORMAL);
        bar=new FloatingBar(ui.c,windows,position,width,height,setup.prefs);
        bar.setElevation(ui.d(5));
        level=Math.max(1,Math.min(3,setup.prefs.getInt("dockLevel",setup.prefs.getBoolean("compact",false)?2:3)));
        rising=level!=3;
        fold=new DockHandle(ui);
        fold.setOnClickListener(v->setLevel(level+(rising?1:-1)));
        bar.addView(fold,M,ui.d(25));
        bar.onSlide(delta->setLevel(level+delta));
        tools=ui.row();
        info=ui.txt("",14,INK,true);info.setMaxLines(2);info.setGravity(Gravity.CENTER);
        info.setOnClickListener(v->{
            if(unknownTurn||looking){primary();return;}
            if(shown&&arrow!=null&&look.marked())
                arrow.setVisibility(arrow.getVisibility()==View.VISIBLE?View.INVISIBLE:View.VISIBLE);
        });
        ui.flex(tools,info);ui.gap(tools,5);
        follow=key("自动",DARK,WHITE,()->{
            if(practice!=null)stopPractice("已暂停");
            else if(!busy)startPractice();
        });
        tools.addView(follow,ui.d(60),W);ui.gap(tools,5);
        eye=key("隐藏",PALE,DARK,this::toggleHints);
        tools.addView(eye,ui.d(60),W);ui.gap(tools,3);
        more=key("⋯",PALE,DARK,()->{
            if(busy)return;
            boolean manual=practice==null;
            relocate.setVisibility(manual||looking?View.GONE:View.VISIBLE);
            reframe.setVisibility(manual&&setup.ready()?View.VISIBLE:View.GONE);
            check.setVisibility(manual&&last!=null?View.VISIBLE:View.GONE);
            single.setVisibility(manual&&setup.ready()?View.VISIBLE:View.GONE);
            adjust.setVisibility(manual?View.VISIBLE:View.GONE);
            boolean waiting=positionNow!=null&&practice!=null&&positionNow.red!=practice.player&&!looking&&!unknownTurn;
            go.setVisibility((manual&&search==null)||waiting||(!manual&&!settled&&!unknownTurn&&!looking)?View.GONE:View.VISIBLE);
            menu.setVisibility(menu.getVisibility()==View.GONE?View.VISIBLE:View.GONE);
        });
        more.setContentDescription("更多操作和结束共享");tools.addView(more,ui.d(36),W);
        bar.addView(tools);
        choices=ui.row();choices.setPadding(0,ui.d(4),0,0);
        for(int i=0;i<moveKeys.length;i++){
            int at=i;
            moveKeys[i]=key("",WHITE,DARK,()->selectMove(at));
            if(i>0)ui.gap(choices,4);
            ui.flex(choices,moveKeys[i]);
        }
        choices.setVisibility(View.GONE);bar.addView(choices);
        rest=ui.txt("",13,MUTED,true);rest.setGravity(Gravity.CENTER);
        rest.setOnClickListener(v->{
            if(!canAlign||practice==null||busy||awayFromBoard()||editor!=null||sheet!=null)return;
            stopPractice("对齐中局");
            capture(REJOIN);
        });
        bar.addView(rest,M,ui.d(50));
        menu=ui.col();ui.pad(menu,1,3);
        LinearLayout actions=ui.row();
        go=key("重算",GOLD,DARK,()->{menu.setVisibility(View.GONE);primary();});
        relocate=key("重找",PALE,DARK,this::rescan);
        looks=key("外观",PALE,DARK,this::openEditor);
        close=key("结束共享",0xffffe7df,RED,this::stopSelf);
        ui.flex(actions,go);ui.gap(actions,4);ui.flex(actions,relocate);ui.gap(actions,4);ui.flex(actions,looks);ui.gap(actions,4);ui.flex(actions,close);
        menu.addView(actions);
        single=ui.row();ui.flex(single,key("红方单次",0xffffdfd6,RED,()->once(true)));ui.gap(single,5);
        ui.flex(single,key("黑方单次",PALE,INK,()->once(false)));menu.addView(single);
        adjust=ui.row();
        check=key("核对棋盘",WHITE,DARK,()->{if(last!=null)edit(last);});
        ui.flex(adjust,check);ui.gap(adjust,4);
        reframe=key("调整位置",WHITE,DARK,()->capture(ALIGN));ui.flex(adjust,reframe);ui.gap(adjust,4);
        ui.flex(adjust,key("开局校准",WHITE,DARK,()->capture(FIRST)));
        menu.addView(adjust);menu.setVisibility(View.GONE);bar.addView(menu);
        applyLook();idle();windows.addView(bar,position);
        setup.prefs.registerOnSharedPreferenceChangeListener(changes);
    }
    private void toggleHints(){
        if(closed||sheet!=null||editor!=null)return;
        if(setup.thinkFirst())revealed=!revealed;
        else hideMoves=!hideMoves;
        selectedMove=0;pinnedFrom=-1;
        if(displayed!=null)displayMove(displayedPosition,displayed);
        else refreshDock();
    }
    private void refreshDock(){
        if(bar==null||eye==null||closed)return;
        boolean hide=concealed();
        eye.setText(hide?"显示":"隐藏");
        eye.setContentDescription(hide?"显示着法和箭头":"隐藏着法和箭头");
        boolean cards=level==3&&displayed!=null&&!hide;
        choices.setVisibility(cards?View.VISIBLE:View.GONE);
        rest.setVisibility(level==3&&!cards?View.VISIBLE:View.GONE);
        boolean delayed=looking&&lossSince>=0&&SystemClock.elapsedRealtime()-lossSince>4500;
        canAlign=delayed&&practice!=null&&alignable;
        rest.setClickable(canAlign);
        rest.setTextColor(canAlign?DARK:MUTED);
        rest.setText(practice==null&&displayed==null&&!busy?"已暂停支招":
                unknownTurn?"已读清棋盘，等下一步自动判定":canAlign?"点这里对齐当前中局":
                delayed&&!alignable?"画面未更新，可结束共享后重开":practice!=null&&(!settled||positionNow==null)?"等待清晰棋盘":
                hide?"先想后看 · 走法已隐藏":"正在分析局面");
    }
    private void modeChanged(){
        hideMoves=revealed=false;refreshDock();pinnedFrom=-1;selectedMove=0;
        if(closed||bar==null)return;
        if(displayed!=null){
            if(practice!=null&&!settled)clearArrow();
            else displayMove(displayedPosition,displayed);
        }else if(practice!=null&&settled&&positionNow!=null&&positionNow.red==practice.player)
            go.setText("出招");
    }
    private void primary(){
        if(closed||editor!=null||sheet!=null)return;
        if(practice!=null){
            if(unknownTurn){practice.myTurn();return;}
            if(looking){rescan();return;}
            if(!settled||positionNow==null||positionNow.red!=practice.player)return;
            if(search==null&&readyHint!=null&&readyHint.move==null){calculatePractice();return;}
        }
        if(search!=null){search.stop=true;go.setText("收尾");}
        else if(practice!=null)calculatePractice();
        else startPractice();
    }
    private void once(boolean side){
        if(practice!=null||busy||!setup.ready())return;
        red=side;revealed=false;capture(HINT);
    }
    private void setLevel(int next){
        if(editor!=null||closed)return;
        menu.setVisibility(View.GONE);
        next=Math.max(1,Math.min(3,next));
        rising=next==1||(next==2&&next>level);
        level=next;
        setup.prefs.edit().putInt("dockLevel",level).apply();
        applySize();
    }
    private void applySize(){
        boolean auto=practice!=null;
        fold.direction(rising,look.tone());
        fold.setContentDescription(level==1?"轻点展开，拖动移位":level==3?"收起候选":rising?"展开候选":"收至小箭头");
        bar.setPadding(ui.d(6),0,ui.d(6),level==1?0:ui.d(5));
        fold.getLayoutParams().height=ui.d(level==1?44:25);
        fold.requestLayout();
        tools.setVisibility(level==1?View.GONE:View.VISIBLE);
        follow.setText(auto?"暂停":"自动");
        follow.setBackground(ui.box(auto?look.tone():GREEN,11));
        int target=Math.min(width-ui.d(8),ui.d(level==1?76:look.width()));
        if(displayed!=null)renderChoices();
        refreshDock();
        try{bar.resize(target);}
        catch(RuntimeException ex){end("请重新开启悬浮条");}
    }
    private void applyLook(){
        look.style(ui,bar,info);
        bar.setPadding(ui.d(6),0,ui.d(6),ui.d(5));
        bar.setBackground(ui.box((look.background()&0xff000000)|0x00fffefa,16));
        info.setBackground(ui.box(WHITE,10));info.setTextColor(INK);
        for(TextView key:new TextView[]{go,follow,eye,relocate,looks,close})look.button(ui,key,false);
        for(TextView key:moveKeys){
            look.button(ui,key,false);key.setMaxLines(2);key.setLines(2);
            key.setHeight(ui.d(46));key.setMinimumHeight(ui.d(46));
            key.setGravity(Gravity.CENTER);
        }
        look.button(ui,more,true);
        applySize();
        if(arrow!=null){
            arrow.setVisibility(look.marked()?View.VISIBLE:View.INVISIBLE);
            arrow.invalidate();
        }
    }
    // A separate surface lets sliders receive their own gestures. While editing,
    // the practice observer discards all screen samples and keeps the live preview.
    private void openEditor(){
        if(closed||editor!=null||sheet!=null||bar==null)return;
        if(busy){Toast.makeText(this,"请等本次识别或计算完成",Toast.LENGTH_SHORT).show();return;}
        menu.setVisibility(View.GONE);
        editor=new FrameLayout(ui.c){
            @Override public boolean dispatchKeyEvent(KeyEvent e){
                if(e.getKeyCode()!=KeyEvent.KEYCODE_BACK)return super.dispatchKeyEvent(e);
                if(e.getAction()==KeyEvent.ACTION_UP)closeEditor();
                return true;
            }
        };
        editor.setOnClickListener(v->closeEditor());
        boolean below=position.y+bar.getHeight()/2<height/2;
        int space=below?height-position.y-bar.getHeight()-ui.d(106):position.y-ui.d(16);
        int panelHeight=Math.min(ui.d(394),Math.max(ui.d(210),space));
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(Math.min(width-ui.d(18),ui.d(364)),
            panelHeight,Gravity.CENTER_HORIZONTAL|(below?Gravity.BOTTOM:Gravity.TOP));
        p.topMargin=p.bottomMargin=ui.d(8);
        View controls=look.editor(ui,this::applyLook,this::closeEditor);controls.setElevation(ui.d(7));
        editor.addView(controls,p);
        handler.removeCallbacks(erase);
        try{windows.addView(editor,params(M,M,0));}
        catch(RuntimeException ex){closeEditor();Toast.makeText(this,"外观面板未打开，请重试",Toast.LENGTH_SHORT).show();}
    }
    private void closeEditor(){
        if(editor==null)return;
        holdUntil=SystemClock.elapsedRealtime()+300;
        dismiss(editor);editor=null;
        if(practice!=null){
            settled=shown=false;clearArrow();info.setText("正在核对…");
            if(search==null)go.setText("识别");
            practice.screenChanged();
        }else if(displayed!=null&&!concealed())handler.postDelayed(erase,8500);
    }
    private boolean awayFromBoard(){return wrongSize||contentHidden||MainActivity.visible;}
    private void rescan(){
        menu.setVisibility(View.GONE);
        if(practice==null||awayFromBoard())return;
        ++serial;if(search!=null){search.cancel();search=null;}
        clearReview();forecast.clear();readyHint=null;positionNow=last=null;
        settled=shown=unknownTurn=looking=revealed=false;clearArrow();
        // After a viewport change, our last board bounds may be stale.
        parkDock();
        lossMoves=0;lossSince=-1;
        practice.relocate();
    }
    private void placeDock(Vision.Grid grid){
        if(grid==null||closed||practice==null)return;
        lossSince=-1;lossMoves=0;
        float margin=(grid.y1-grid.y0)/18f,scale=height/(float)h;
        bar.avoid(Math.max(0,Math.round((grid.y0-margin)*scale)),
                  Math.min(height,Math.round((grid.y1+margin)*scale)));
    }
    private void parkDock(){
        handleMark=null;
        if(level>1&&!bar.fitsBesideBoard()&&menu.getVisibility()!=View.VISIBLE){
            // Temporary compact mode on short displays. Do not replace the
            // user's preferred expansion level or pause the analysis.
            level--;rising=true;applySize();
        }
        lastPark=SystemClock.elapsedRealtime();
        bar.seekingBoard();
        holdUntil=lastPark+90;
    }
    private void lostBoard(String why){
        if(awayFromBoard()){
            lossSince=-1;lossMoves=0;
            unavailable(wrongSize?"等竖屏恢复":contentHidden?"等棋盘返回":why,false);
            return;
        }
        long now=SystemClock.elapsedRealtime();
        if(lossSince<0)lossSince=now;
        // If no grid exists yet the handle cannot tell us which squares
        // it covers. Try each edge once, never oscillate on a loading screen.
        alignable=!"等画面".equals(why);
        if(alignable&&!"识别较慢".equals(why)&&lossMoves<2&&
                (bar.overlapsBoard()||now-lossSince>1800)&&
                now-lossSince>900+lossMoves*1800&&now-lastPark>1300){
            lossMoves++;parkDock();
        }
        unavailable(why,false);
    }
    private void unavailable(String why,boolean uncertain){
        if(practice==null)return;
        settled=shown=revealed=false;unknownTurn=uncertain;looking=!uncertain&&!awayFromBoard();
        if(search!=null){++serial;search.cancel();search=null;positionNow=null;readyHint=null;clearReview();}
        forecast.stop();clearArrow();pinnedFrom=-1;
        info.setTextColor(INK);info.setText(uncertain?"待判轮次 · 点此轮我":looking?why+" · 重找":why);
        go.setText(uncertain?"轮我":looking?"重找":"等待");
    }
    private void startPractice(){
        if(closed||busy||practice!=null||editor!=null)return;
        lossSince=-1;lossMoves=0;handleMark=null;
        menu.setVisibility(View.GONE);clearArrow();
        if(!Settings.canDrawOverlays(this)){end("请重新授权悬浮窗");return;}
        try{
            practice=new PracticeSession(display,w,h,setup,new PracticeSession.Listener(){
                public boolean dragging(){return editor!=null||bar.isDragging()||SystemClock.elapsedRealtime()<holdUntil;}
                public boolean away(){return awayFromBoard();}
                public boolean singleApp(){return Build.VERSION.SDK_INT>=34;}
                public void located(Vision.Grid grid){placeDock(grid);}
                public boolean obstructed(ByteBuffer rgba,int stride){
                    DockHandle.Mark mark=handleMark;
                    return mark!=null&&mark.present(rgba,stride);
                }
                public void uncover(){
                    if(practice==null)return;
                    parkDock();unavailable("避开棋盘",false);
                }
                public boolean hasArrow(){return arrow!=null&&arrow.getVisibility()==View.VISIBLE;}
                public void refresh(){if(practice!=null)fold.invalidate();}
                public void beforeSample(){
                    if(practice==null)return;
                    // An app-only share normally has no handle in the image.
                    // Do not move a manually positioned panel unless the image
                    // really contains it, or repeated reads cannot see a board.
                    handleMark=bar.hasGrid()&&bar.overlapsBoard()&&menu.getVisibility()!=View.VISIBLE
                            ?fold.mark(w,h,width,height):null;
                }
                public void moving(){
                    if(practice==null)return;
                    if(!settled&&!looking&&!unknownTurn&&displayed==null&&"核对中".contentEquals(info.getText()))return;
                    settled=shown=looking=unknownTurn=false;clearArrow();
                    info.setText("核对中");info.setTextColor(INK);go.setText("识别");
                }
                public void lost(String why){lostBoard(why);}
                public void uncertain(boolean bottom){unavailable((bottom?"我执红":"我执黑")+"\n待判轮次",true);}
                public void steady(Match position){practiceFrame(position);}
                public void pause(String why){stopPractice(why);}
            });
        }catch(RuntimeException|OutOfMemoryError e){message("请重新开启");return;}
        settled=shown=revealed=looking=unknownTurn=false;positionNow=null;readyHint=null;
        ++serial;last=null;fromCache=false;forecast.clear();pinnedFrom=-1;
        info.setTextColor(INK);info.setText("自动找盘");go.setText("识别");applySize();
    }
    private void stopPractice(String why){
        if(practice==null)return;
        ++serial;handleMark=null;menu.setVisibility(View.GONE);clearReview();
        forecast.clear();fromCache=false;revealed=unknownTurn=looking=false;
        PracticeSession old=practice;practice=null;old.close();
        if(search!=null){search.cancel();search=null;}
        clearArrow();positionNow=null;readyHint=null;settled=false;shown=false;
        if(!closed){
            message(why);
        }
    }
    private boolean predict(){return setup.prefs.getBoolean("forecast",true);}
    private void plan(){
        if(practice!=null&&predict()&&readyHint!=null&&readyHint.move!=null&&search==null&&
                positionNow!=null&&positionNow.red==practice.player)
            forecast.plan(positionNow.board,positionNow.red,readyHint,selectedMove);
    }
    private void clearReview(){
        if(review!=null){review.cancel();review=null;}
        opponentBoard=null;opponentBest=null;verdict="";
    }
    // Only compare a confirmed one-ply reply or a unique two-ply exchange.
    private void rememberOpponent(Match next){
        Match prev=positionNow;
        Pika.Report previous=opponentBest;
        clearReview();
        if(next.red!=practice.player||prev==null||prev.bottom!=next.bottom)return;
        if(prev.red!=next.red){
            if(PracticeTurns.paths(prev.board,prev.red,next.board,null)!=1)return;
            opponentBoard=prev.board.clone();
            opponentBest=previous;
        }else{
            opponentBoard=ReplyGrade.intermediate(prev.board,next.red,next.board);
        }
        if(opponentBoard!=null&&opponentBest==null)
            opponentBest=forecast.get(opponentBoard,!next.red);
    }
    private void reviewOpponent(){
        if(opponentBoard==null||practice==null||positionNow==null||positionNow.red!=practice.player)return;
        if(opponentBest!=null){
            verdict=ReplyGrade.describe(opponentBoard,!positionNow.red,opponentBest,positionNow.board,readyHint);
            return;
        }
        if(review!=null)return;
        // The live search has priority on the shared worker. No extra engine process.
        char[] root=opponentBoard;
        review=Brain.predict(this,root,!positionNow.red,320,new Brain.Listener(){
            public void progress(String s){}
            public void done(Pika.Report r){
                if(closed||practice==null||opponentBoard!=root)return;
                review=null;opponentBest=r;
                if(r!=null)reviewOpponent();
                if(settled&&displayed!=null&&editor==null)renderChoices();
            }
        });
    }
    private void waiting(Match position,Pika.Report result){
        if(result==null||result.move==null){
            info.setText(position.bottom?"我红 · 等黑走":"我黑 · 等红走");
            info.setTextColor(INK);go.setText("等待");return;
        }
        opponentBest=result;
        if(settled&&position==positionNow&&editor==null){
            shown=true;displayMove(position,result);
        }
    }
    // This is the only entry for changing positions. Never display a hypothetical
    // line before the observer confirms the exact board and side to move.
    private void practiceFrame(Match position){
        if(practice==null||closed||editor!=null)return;
        placeDock(position.grid);
        canAlign=false;
        // A verified skin or screen change can move the grid without changing
        // the game. Re-anchor a current hint instead of starting a new search.
        if(positionNow!=null&&position!=positionNow&&position.bottom==positionNow.bottom&&
                position.red==positionNow.red&&position.red==practice.player&&
                Arrays.equals(position.board,positionNow.board)){
            last=positionNow=position;
            settled=shown=false;clearArrow();
        }
        boolean changed=positionNow!=position;
        red=position.bottom;unknownTurn=looking=false;
        boolean restore=!settled;
        settled=true;
        if(restore)refreshDock();
        if(changed){
            rememberOpponent(position);
            if(search!=null){search.cancel();search=null;}
            forecast.stop();fromCache=false;pinnedFrom=-1;selectedMove=0;revealed=false;
            ++serial;clearArrow();readyHint=null;shown=false;
            last=positionNow=position;
        }
        if(position.red!=practice.player){
            if(!changed&&!restore)return;
            Pika.Report hit=opponentBest!=null?opponentBest:forecast.get(position.board,position.red);
            waiting(position,hit);
            if(predict())forecast.opponent(position.board,position.red,result->{
                if(!closed&&position==positionNow&&practice!=null&&result!=opponentBest)waiting(position,result);
            });
            else if(hit==null&&search==null){
                int token=++serial;
                search=Brain.predict(this,position.board,position.red,350,new Brain.Listener(){
                    public void progress(String s){}
                    public void done(Pika.Report r){
                        if(closed||serial!=token||practice==null)return;
                        search=null;
                        if(position==positionNow)waiting(position,r);
                    }
                });
            }
            return;
        }
        if(changed){
            readyHint=predict()?forecast.get(position.board,position.red):null;
            if(readyHint==null){calculatePractice();return;}
            fromCache=true;
        }
        if(!shown&&readyHint!=null){
            if(readyHint.move==null){shown=true;info.setText("无合法走法");go.setText("重算");return;}
            reviewOpponent();shown=true;displayMove(position,readyHint);
            if((changed&&fromCache)||restore)plan();
        }else if(restore&&search!=null){info.setText("正在计算…");go.setText("出招");}
    }
    private void calculatePractice(){
        if(practice==null||!settled||positionNow==null||positionNow.red!=practice.player||search!=null)return;
        if(review!=null){review.cancel();review=null;}
        forecast.stop();fromCache=false;pinnedFrom=-1;selectedMove=0;
        clearArrow();shown=false;readyHint=null;
        info.setText("准备分析…");info.setTextColor(INK);go.setText("出招");
        int id=++serial;
        search=Brain.request(this,positionNow.board,practice.player,setup.time(),new Brain.Listener(){
            public void progress(String status){
                if(!closed&&id==serial&&practice!=null&&settled&&readyHint==null)info.setText(status);
            }
            public void interim(Pika.Report result){
                if(closed||id!=serial||practice==null||result.move==null)return;
                readyHint=result;shown=false;
            }
            public void done(Pika.Report result){
                if(closed||id!=serial||practice==null)return;
                search=null;readyHint=result;shown=false;
                if(settled&&displayed==null)info.setText("确认棋盘…");
                if(settled){reviewOpponent();plan();}
            }
        });
    }
    private void idle(){revealed=false;message("已暂停");}
    private void message(String msg){
        if(closed||bar==null)return;
        busy=false;
        info.setTextColor(INK);info.setText(msg);
        applySize();
        if(sheet==null)bar.setVisibility(View.VISIBLE);
    }
    private void clearArrow(){
        displayed=null;displayedPosition=null;
        if(choices!=null){
            choices.setVisibility(View.GONE);
            for(TextView key:moveKeys){key.setText("");key.setContentDescription(null);key.setSelected(false);}
        }
        if(info!=null)info.setContentDescription(null);
        refreshDock();
        handler.removeCallbacks(erase);dismiss(arrow);arrow=null;
    }
    private final Runnable erase=()->{clearArrow();if(practice==null&&!busy&&!closed)idle();};
    private void openSheet(View v){
        clearArrow();menu.setVisibility(View.GONE);bar.setVisibility(View.INVISIBLE);
        dismiss(sheet);sheet=v;
        try{windows.addView(sheet,params(M,M,NORMAL));}catch(RuntimeException ex){end("无法显示，请检查悬浮窗权限");}
    }
    private void cancel(){
        dismiss(sheet);sheet=null;idle();
    }
    private void capture(int kind){
        if(busy||closed||practice!=null||editor!=null)return;
        if(!Settings.canDrawOverlays(this)){end("悬浮窗权限已关闭");return;}
        busy=true;clearArrow();menu.setVisibility(View.GONE);bar.setVisibility(View.INVISIBLE);
        int ticket=++serial;
        handler.postDelayed(()->attach(kind,ticket),180);
    }
    private void detach(){
        if(display!=null)try{display.setSurface(null);}catch(RuntimeException ignored){}
        if(reader!=null){reader.close();reader=null;}
    }
    private void captureFailed(int kind,String why){
        message(why);
        if(kind==REJOIN){
            Toast.makeText(this,why,Toast.LENGTH_SHORT).show();
            startPractice();
        }
    }
    private void attach(int kind,int ticket){
        if(closed||ticket!=serial)return;
        try{
            reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2);
            reader.setOnImageAvailableListener(r->{
                if(closed||ticket!=serial||reader!=r)return;
                Bitmap image=null;
                try(Image img=r.acquireLatestImage()){
                    if(img==null)return;
                    Image.Plane plane=img.getPlanes()[0];
                    if(plane.getPixelStride()!=4)throw new IllegalStateException();
                    ByteBuffer src=plane.getBuffer();
                    int row=plane.getRowStride();
                    if(row!=w*4){
                        ByteBuffer compact=ByteBuffer.allocateDirect(w*h*4);
                        int initial=src.position(),limit=src.limit();
                        for(int y=0;y<h;y++){
                            int start=initial+y*row;
                            src.limit(limit);src.position(start);src.limit(start+w*4);
                            compact.put(src);
                        }
                        compact.flip();src=compact;
                    }
                    image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                    image.copyPixelsFromBuffer(src);
                }catch(RuntimeException|OutOfMemoryError ex){
                    detach();captureFailed(kind,"未读到画面");return;
                }
                detach();
                info.setText("正在识别…");
                go.setText("…");
                bar.setVisibility(View.VISIBLE);
                final Bitmap bmp=image;
                JOB.execute(()->process(bmp,kind,ticket));
            },handler);
            display.setSurface(reader.getSurface());
            handler.postDelayed(()->{
                if(ticket==serial&&reader!=null&&!closed){detach();captureFailed(kind,"超时，请重试");}
            },3500);
        }catch(RuntimeException|OutOfMemoryError e){detach();captureFailed(kind,"截屏失败");}
    }
    private void post(int ticket,Runnable run){
        handler.post(()->{if(!closed&&ticket==serial)run.run();});
    }
    private void process(Bitmap bitmap,int kind,int ticket){
        try{
            Match.Shot shot=new Match.Shot(bitmap);
            if(kind==REJOIN){
                post(ticket,()->openSheet(new AlignPanel(ui.c,shot,false,true,true,
                    ()->{cancel();startPractice();},m->{
                        dismiss(sheet);sheet=null;idle();startPractice();
                    })));
                return;
            }
            if(kind!=HINT){post(ticket,()->align(shot,kind==FIRST));return;}
            Match m=setup.detect(shot);
            if(m==null){post(ticket,()->{last=null;align(shot,false);});return;}
            int kings=0;for(char c:m.board)if(c=='K'||c=='k')kings++;
            if(kings!=2||m.doubts()>10){
                post(ticket,()->{last=null;align(shot,false);});return;
            }
            post(ticket,()->{
                m.red=red;last=m;
                if(m.doubts()>0||m.check()!=null)edit(m);
                else compute(m,ticket);
            });
        }catch(RuntimeException|OutOfMemoryError e){
            if(kind==REJOIN){post(ticket,()->captureFailed(kind,"请显示完整竖屏棋盘"));return;}
            post(ticket,()->{last=null;if(level==1)setLevel(2);adjust.setVisibility(View.VISIBLE);message("请检查棋盘位置");menu.setVisibility(View.VISIBLE);
                single.setVisibility(setup.ready()?View.VISIBLE:View.GONE);
                reframe.setVisibility(setup.ready()?View.VISIBLE:View.GONE);check.setVisibility(View.GONE);});
        }
    }
    private void align(Match.Shot shot,boolean first){
        openSheet(new AlignPanel(ui.c,shot,first,true,this::cancel,m->{
            dismiss(sheet);sheet=null;last=m;
            if(first){red=m.bottom;idle();startPractice();}
            else edit(m);
        }));
    }
    private void edit(Match m){
        openSheet(new StudyPanel(ui.c,m,true,this::cancel,(fixed,r)->{
            dismiss(sheet);sheet=null;red=fixed.red;last=fixed;revealed=false;displayMove(fixed,r);
        }));
    }
    private void compute(Match m,int ticket){
        message("准备分析…");busy=true;go.setText("出招");
        search=Brain.request(this,m.board,m.red,setup.time(),new Brain.Listener(){
            public void progress(String s){
                if(!closed&&ticket==serial)info.setText(s);
            }
            public void done(Pika.Report result){
                search=null;
                if(!closed&&ticket==serial)displayMove(m,result);
            }
        });
    }
    private void renderChoices(){
        if(displayed==null)return;
        boolean opponent=practice!=null&&displayedPosition.red!=practice.player;
        String evaluation=displayed.evaluation().replace(" ","");
        String detail=practice==null?"单次分析":opponent?"对手应招":fromCache?"我方走 · 预算":"我方走";
        if(look.depth()&&displayed.nativeSearch)detail+=" · "+displayed.move.depth+"层";
        if(!displayed.nativeSearch)detail+=" · 基础";
        if(opponent&&concealed())detail="等对手走";
        if(opponent&&!concealed())detail="对手首选 "+displayed.move.text;
        if(!opponent&&practice!=null&&!verdict.isEmpty())detail="对手 "+verdict;
        info.setText(evaluation+"\n"+detail);
        info.setTextColor(evaluation.startsWith("红")?RED:INK);
        info.setContentDescription("当前局面 "+evaluation+" "+detail);
        if(concealed()){refreshDock();return;}
        for(int i=0;i<moveKeys.length;i++){
            TextView t=moveKeys[i];
            t.setVisibility(i<displayed.choices.length?View.VISIBLE:View.GONE);
            if(i<displayed.choices.length){
                Pika.Choice option=displayed.choices[i];
                String score=option.evaluation().replace(" ","");
                android.text.SpannableString label=new android.text.SpannableString(option.move.text+"\n"+score);
                int at=option.move.text.length()+1;
                label.setSpan(new android.text.style.RelativeSizeSpan(.81f),at,label.length(),0);
                label.setSpan(new android.text.style.ForegroundColorSpan(i==selectedMove?WHITE:
                        score.startsWith("红")?RED:MUTED),at,label.length(),0);
                t.setText(label);
                t.setContentDescription((opponent?"对手":"我方")+(i==0?"首选":"备选 "+(i+1))+" "+option.move.text+" "+score);
                t.setBackground(ui.box(i==selectedMove?look.tone():0xffefefe9,10));
                t.setTextColor(i==selectedMove?WHITE:INK);t.setSelected(i==selectedMove);
            }
        }
        refreshDock();
    }
    private void selectMove(int at){
        if(concealed()||displayed==null||at>=displayed.choices.length||editor!=null)return;
        if(practice!=null&&(!settled||positionNow!=displayedPosition))return;
        Engine.Result move=displayed.choices[at].move;
        pinnedFrom=move.from;pinnedTo=move.to;
        showMove(displayedPosition,displayed,at);plan();
    }
    private void displayMove(Match m,Pika.Report report){
        if(practice==null||concealed()){pinnedFrom=-1;if(practice==null)fromCache=false;}
        int at=0;
        for(int i=0;i<report.choices.length;i++){
            Engine.Result move=report.choices[i].move;
            if(move.from==pinnedFrom&&move.to==pinnedTo)at=i;
        }
        showMove(m,report,at);
    }
    private void showMove(Match m,Pika.Report report,int at){
        clearArrow();
        if(report.move==null){message("无合法走法");return;}
        final boolean auto=practice!=null;
        selectedMove=at;displayed=report;displayedPosition=m;
        Engine.Result r=report.choices[at].move;
        if(auto)go.setText(m.red!=practice.player?"等待":search==null?"重算":search.stop?"收尾":"出招");
        else message("");
        renderChoices();
        if(concealed())return;
        int f=m.index(r.from),t=m.index(r.to);
        Vision.Grid g=m.grid;
        arrow=new View(ui.c){
            final int[] origin=new int[2];
            @Override protected void onDraw(Canvas c){
                getLocationOnScreen(origin);c.save();c.translate(-origin[0],-origin[1]);
                float sx=width/(float)w,sy=height/(float)h;
                float x=sx*g.x0,y=sy*g.y0,dx=(g.x1-g.x0)*sx/8f,dy=(g.y1-g.y0)*sy/9f;
                if(auto||!look.line())UI.endpoints(c,x+dx*(f%9),y+dy*(f/9),x+dx*(t%9),y+dy*(t/9),Math.min(dx,dy),dx,dy,f,t,look.ink(),look.line());
                else UI.arrow(c,x+dx*(f%9),y+dy*(f/9),x+dx*(t%9),y+dy*(t/9),Math.min(dx,dy),look.ink());
                c.restore();
            }
        };
        WindowManager.LayoutParams lp=params(M,M,NORMAL|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        lp.alpha=.72f;
        if(Build.VERSION.SDK_INT>=31){
            android.hardware.input.InputManager im=getSystemService(android.hardware.input.InputManager.class);
            lp.alpha=Math.min(lp.alpha,im.getMaximumObscuringOpacityForTouch());
        }
        if(!look.marked())arrow.setVisibility(View.INVISIBLE);
        try{windows.addView(arrow,lp);}
        catch(RuntimeException ex){arrow=null;}
        if(!auto)handler.postDelayed(erase,8500);
    }
    @Override public void onDestroy(){
        closed=true;running=false;serial++;
        if(setup!=null)setup.prefs.unregisterOnSharedPreferenceChangeListener(changes);
        stopPractice("");
        if(search!=null)search.cancel();
        handler.removeCallbacksAndMessages(null);
        dismiss(editor);editor=null;dismiss(sheet);dismiss(bar);clearArrow();detach();
        if(display!=null)try{display.release();}catch(RuntimeException ignored){}
        if(projection!=null)try{projection.unregisterCallback(callback);projection.stop();}catch(RuntimeException ignored){}
        try{unregisterReceiver(lock);}catch(RuntimeException ignored){}
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
