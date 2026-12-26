package cn.yiju.xiangqi;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import static cn.yiju.xiangqi.UI.*;

public final class MainActivity extends Activity {
    static final int OVER=11, CAPTURE=12, ALIGN=13, PHOTO=14;
    static volatile boolean visible;
    private Switch mode;
    private UI ui;
    private Match.Setup settings;
    private FrameLayout page;
    private boolean home,requesting,calibrated;
    private SharedPreferences updates;
    private String installed;
    private TextView updateButton;
    private boolean checking,manualCheck;
    private UpdateCheck pendingUpdate;
    private final Runnable refreshState=new Runnable(){
        public void run(){
            if(home){
                if(calibrated!=settings.ready())showHome();else sync();
            }
            MAIN.postDelayed(this,1200);
        }
    };
    private int loadNumber;
    private TextView launch;
    private LinearLayout hero;
    private int homeTone;
    private void selectGame(boolean jj){
        if(jj==settings.jj)return;
        if(requesting||HintService.running){toast("请先关闭悬浮条，再切换棋盘");return;}
        Match.Setup.select(this,jj);settings=new Match.Setup(this);showHome();
    }
    private Intent targetIntent(){
        String[] choices=settings.jj?new String[]{"cn.jj.chess","cn.jj.chess.mi","cn.jj.chess.huawei","com.jj.chess.vivo"}
                                    :new String[]{"com.tencent.qqgame.xq"};
        for(String name:choices){
            Intent i=getPackageManager().getLaunchIntentForPackage(name);
            if(i!=null)return i;
        }
        return null;
    }

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        ui=new UI(this);settings=new Match.Setup(this);
        updates=getSharedPreferences("updates",MODE_PRIVATE);
        try{installed=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        page=new FrameLayout(this);page.setBackgroundColor(PAPER);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            page.setOnApplyWindowInsetsListener((v,i)->{
                android.graphics.Insets x=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(x.left,x.top,x.right,x.bottom);return i;
            });
        }
        setContentView(page);
        showHome();
    }
    private void show(View view,boolean atHome){
        home=atHome;page.removeAllViews();page.addView(view,M,M);
    }
    private void showHome(){
        ++loadNumber;calibrated=settings.ready();
        Appearance profile=new Appearance(settings);
        ui.sizeDelta=profile.appDelta();homeTone=profile.homeColor();
        page.setBackgroundColor(profile.paper());
        LinearLayout root=ui.col();ui.pad(root,19,16);
        LinearLayout head=ui.row();
        ImageView iv=new ImageView(this);iv.setImageResource(R.drawable.logo);head.addView(iv,ui.d(37),ui.d(37));
        ui.gap(head,9);ui.flex(head,ui.txt("弈见",25,INK,true));
        boolean simple=settings.prefs.getBoolean("homeSimple",false);
        TextView layout=ui.button(simple?"展开首页":"精简首页",0,GREEN,()->{
            settings.prefs.edit().putBoolean("homeSimple",!simple).apply();showHome();
        });
        layout.setMinimumHeight(ui.d(42));head.addView(layout);ui.gap(head,4);
        TextView help=ui.button("使用指南",SAND,GREEN,this::guide);
        help.setMinimumHeight(ui.d(42));head.addView(help);
        root.addView(head);ui.gap(root,16);
        LinearLayout targets=ui.row();
        TextView[] games={ui.button("天天象棋",SAND,INK,()->selectGame(false)),
                ui.button("JJ象棋",SAND,INK,()->selectGame(true))};
        recolor(games,settings.jj?1:0);
        for(int i=0;i<games.length;i++){
            if(i==1)ui.gap(targets,8);
            games[i].setMinimumHeight(ui.d(42));
            games[i].setSelected(i==(settings.jj?1:0));
            ui.flex(targets,games[i]);
        }
        root.addView(targets);ui.gap(root,10);
        hero=ui.col();hero.setBackground(ui.box(homeTone,24));ui.pad(hero,19,18);
        LinearLayout lead=ui.row(),copy=ui.col();
        copy.addView(ui.txt(settings.title+"  /  人机练习",12,0xffb9d9c9,false));
        ui.gap(copy,7);copy.addView(ui.txt("智能跟练",26,WHITE,true));
        ui.gap(copy,6);copy.addView(ui.txt("自动认边、找棋盘和判断轮次",14,0xffe9f1e8,false));
        ui.flex(lead,copy);lead.addView(new Emblem(this),ui.d(88),ui.d(88));hero.addView(lead);
        ui.gap(hero,17);
        launch=ui.button("开启悬浮条",GOLD,DARK,this::startOrStop);hero.addView(launch,M,ui.d(50));
        root.addView(hero);ui.gap(root,11);
        LinearLayout training=ui.row();ui.pad(training,5,1);
        LinearLayout how=ui.col();how.addView(ui.txt("先想后看",17,INK,true));
        ui.gap(how,3);how.addView(ui.small("先看评分，点「显示」再看走法"));
        ui.flex(training,how);
        mode=new Switch(this);mode.setContentDescription("先想后看");
        mode.setMinHeight(ui.d(48));mode.setChecked(settings.thinkFirst());
        mode.setOnCheckedChangeListener((v,b)->{
            if(b!=settings.thinkFirst())settings.prefs.edit().putBoolean("thinkFirst",b).apply();
        });
        training.addView(mode);training.setOnClickListener(v->mode.toggle());
        root.addView(training);ui.gap(root,9);
        LinearLayout hint=ui.row();ui.pad(hint,3,0);
        ui.flex(hint,ui.small(settings.ready()?"默认下方为我方。换皮肤后也会尝试识别中局，识别不清可用开局校准。":"默认下方为我方。中局也会自动找盘，识别不清可用开局校准。"));
        ui.gap(hint,8);TextView look=ui.button("悬浮窗外观",PALE,GREEN,this::appearance);
        look.setMinimumHeight(ui.d(44));hint.addView(look);
        root.addView(hint);
        ui.gap(root,9);
        LinearLayout design=ui.row();
        ui.flex(design,ui.small("用网页调整首页和悬浮窗，也可导入配置码。"));
        ui.gap(design,8);
        design.addView(ui.button("界面设计",homeTone,WHITE,this::design));
        root.addView(design);
        addUpdates(root);
        if(!simple)addTools(root);
        ui.gap(root,15);TextView foot=ui.small("本机计算  ·  不上传截图"+(installed==null?"":"  ·  v"+installed));
        foot.setGravity(Gravity.CENTER);root.addView(foot);ui.gap(root,8);
        ScrollView scroll=ui.scroll(root);scroll.setBackgroundColor(profile.paper());show(scroll,true);sync();
    }
    private void addUpdates(LinearLayout root){
        ui.gap(root,12);
        LinearLayout row=ui.row();
        Switch automatic=new Switch(this);
        automatic.setText("每天自动检查更新");automatic.setTextSize(14);automatic.setTextColor(INK);
        automatic.setMinHeight(ui.d(48));automatic.setChecked(updates.getBoolean("automatic",false));
        automatic.setOnCheckedChangeListener((v,enabled)->{
            updates.edit().putBoolean("automatic",enabled).apply();
            if(enabled)checkUpdates(false);
            else if(!manualCheck)pendingUpdate=null;
        });
        ui.flex(row,automatic);ui.gap(row,12);
        updateButton=ui.button(checking&&manualCheck?"检查中…":"检查更新",PALE,GREEN,()->checkUpdates(true));
        row.addView(updateButton);root.addView(row);
        root.addView(ui.small("仅在弈见打开时向 GitHub 查询版本，下载前会先询问。"));
    }
    private void checkUpdates(boolean manual){
        if(!home||!visible||isFinishing()||isDestroyed())return;
        if(installed==null){if(manual)toast("无法读取当前版本，请稍后再试");return;}
        if(checking){
            if(manual){manualCheck=true;updateButton.setText("检查中…");}
            return;
        }
        long now=System.currentTimeMillis();
        if(!manual&&!UpdateCheck.due(updates.getBoolean("automatic",false),updates.getLong("last",0),now))return;
        checking=true;manualCheck=manual;
        if(manual)updateButton.setText("检查中…");
        updates.edit().putLong("last",now).apply();
        // Keep a slow or offline connection off the local image/analysis queue.
        new Thread(()->{
            try{
                UpdateCheck latest=UpdateCheck.latest(installed);
                MAIN.post(()->finishCheck(latest,"当前版本 v"+installed+"，暂无更新"));
            }catch(UpdateCheck.InvalidRelease e){
                MAIN.post(()->finishCheck(null,"无法核对新版安装包，请稍后再试"));
            }catch(java.io.IOException|RuntimeException e){
                MAIN.post(()->finishCheck(null,"暂时无法从 GitHub 检查更新，可继续本机练习"));
            }
        },"Yijian-update").start();
    }
    private void finishCheck(UpdateCheck latest,String message){
        if(isFinishing()||isDestroyed())return;
        checking=false;updateButton.setText("检查更新");
        if(!manualCheck&&!updates.getBoolean("automatic",false))return;
        pendingUpdate=latest;
        if(latest!=null)offerUpdate();
        else if(manualCheck&&visible&&home)toast(message);
    }
    private void offerUpdate(){
        if(pendingUpdate==null||!visible||!home||requesting||!hasWindowFocus()||isFinishing()||isDestroyed())return;
        UpdateCheck next=pendingUpdate;pendingUpdate=null;
        new AlertDialog.Builder(this).setTitle("发现新版本 v"+next.version)
            .setMessage("当前版本 v"+installed+"。将通过浏览器从 GitHub 下载 "+next.filename+"。下载完成后，请打开安装包并在系统中确认安装。\n\n来源  "+UpdateCheck.REPO)
            .setNegativeButton("稍后",null).setPositiveButton("下载新版",(dialog,which)->{
                try{
                    Intent browser=new Intent(Intent.ACTION_VIEW,Uri.parse(next.download)).addCategory(Intent.CATEGORY_BROWSABLE);
                    // Resolve an ordinary HTTPS browser, not a GitHub app-link handler.
                    browser.setSelector(new Intent(Intent.ACTION_VIEW,Uri.parse("https:")).addCategory(Intent.CATEGORY_BROWSABLE));
                    startActivity(browser);
                }catch(ActivityNotFoundException|SecurityException e){toast("无法打开下载链接，请检查系统浏览器");}
            }).show();
    }
    private void addTools(LinearLayout root){
        ui.gap(root,20);
        root.addView(ui.txt("离线分析",18,INK,true));ui.gap(root,10);
        LinearLayout links=ui.row();ui.flex(links,tile("导入截图","识别已有局面",()->pick(PHOTO)));
        ui.gap(links,10);ui.flex(links,tile("摆棋推演","试走、改棋、悔棋",()->study(new Match(),false)));
        root.addView(links);
        ui.gap(root,18);
        LinearLayout engine=ui.row();
        ui.flex(engine,ui.txt("皮卡鱼  NNUE",18,INK,true));
        engine.addView(ui.button("引擎说明",SAND,GREEN,this::engineInfo));root.addView(engine);ui.gap(root,8);
        LinearLayout box=ui.card();
        box.addView(ui.small("每步思考时间"));ui.gap(box,7);
        box.addView(options("pikaTime",5000,new int[]{1000,5000,15000,60000},new String[]{"1 秒","5 秒","15 秒","60 秒"},null));
        ui.gap(box,14);
        TextView stats=ui.small("");
        Runnable refresh=()->{
            Brain.Tuning t=new Brain.Tuning(this);
            stats.setText("搜索线程    当前 "+t.threads+" 线程 · "+t.hash+" MB 缓存");
        };
        refresh.run();box.addView(stats);ui.gap(box,7);
        box.addView(options("threads",0,new int[]{0,2,4,8},new String[]{"自动","2","4","8"},refresh));
        ui.gap(box,12);
        Switch predict=new Switch(this);predict.setText("提前分析对方的 3 种应手");
        predict.setMinHeight(ui.d(44));predict.setTextSize(14);predict.setTextColor(INK);
        predict.setChecked(settings.prefs.getBoolean("forecast",true));
        predict.setOnCheckedChangeListener((v,b)->settings.prefs.edit().putBoolean("forecast",b).apply());
        box.addView(predict);
        box.addView(ui.small("利用等候时间预先计算。命中后可立即查看，先想后看模式仍需点「显示」。关闭可降低耗电。"));
        ui.gap(box,14);
        LinearLayout row=ui.row();ui.flex(row,ui.txt("棋盘校准",15,INK,true));
        row.addView(ui.button(settings.ready()?"重新校准":"用开局截图校准",PALE,GREEN,()->pick(ALIGN)));
        if(settings.ready()){ui.gap(row,6);row.addView(ui.button("清除",SAND,MUTED,this::forget));}
        box.addView(row);
        ui.gap(box,6);
        Switch sw=new Switch(this);sw.setText("开启后切到"+settings.title);sw.setTextSize(14);sw.setTextColor(INK);sw.setChecked(settings.launch());
        sw.setMinHeight(ui.d(40));sw.setOnCheckedChangeListener((v,b)->settings.prefs.edit().putBoolean("launch",b).apply());
        box.addView(sw);root.addView(box);
    }
    private View options(String key,int def,int[] values,String[] labels,Runnable refresh){
        LinearLayout row=ui.row();
        TextView[] choices=new TextView[values.length];
        int selected=0;
        for(int i=0;i<values.length;i++){
            if(values[i]==settings.prefs.getInt(key,def))selected=i;
            if(i>0)ui.gap(row,5);
            final int idx=i;
            choices[i]=ui.button(labels[i],SAND,GREEN,()->{
                settings.prefs.edit().putInt(key,values[idx]).apply();
                recolor(choices,idx);if(refresh!=null)refresh.run();
            });
            ui.pad(choices[i],3,5);choices[i].setMinHeight(ui.d(41));ui.flex(row,choices[i]);
        }
        recolor(choices,selected);return row;
    }
    private void engineInfo(){
        new AlertDialog.Builder(this).setTitle("皮卡鱼 · 本机分析")
          .setMessage("红优、黑优按棋色显示，分数越高优势越大。步杀只在引擎找到杀棋时显示。点不同候选可对比评分和路径。\n\n建议平时用 5 秒，复杂局面可选 15 秒或 60 秒。点「出招」或「提前出招」可提早结束思考。首次加载模型需要额外时间。\n\n自动模式会根据设备选择线程和缓存。手动线程数受处理器和可用内存限制。手机发热时可减少线程。\n\n结果标注「皮卡鱼」才表示神经网络已启用。若显示「基础引擎」，请检查可用空间并重启应用。\n\nPikafish dev-20261224-74587598\nPikafish 与 Stockfish 贡献者 · GPLv3\nNNUE 权重单独授权，仅限合法使用，未经许可不得商用。请用于练习和复盘。源码与许可见配套源码包。")
          .setPositiveButton("知道了",null).show();
    }
    private void recolor(TextView[] t,int index){
        for(int j=0;j<t.length;j++){t[j].setTextColor(j==index?WHITE:INK);t[j].setBackground(ui.box(j==index?homeTone:SAND,10));}
    }
    private View tile(String title,String desc,Runnable run){
        LinearLayout l=ui.col();ui.pad(l,14,14);ui.hit(l,WHITE,17,run);
        LinearLayout r=ui.row();ui.flex(r,ui.txt(title,16,INK,true));r.addView(ui.txt("↗",17,GREEN,true));
        l.addView(r);ui.gap(l,5);l.addView(ui.small(desc));return l;
    }
    private void design(){
        try{show(new DesignPage(this,settings,this::showHome),false);}
        catch(java.io.IOException|RuntimeException e){toast("无法打开网页编辑器，请检查系统 WebView");}
    }
    private void appearance(){
        if(HintService.running){
            try{startService(new Intent(this,HintService.class).setAction(HintService.LOOKS));}
            catch(RuntimeException e){toast("请在悬浮条上点「外观」");}
        }else show(new Appearance(settings).preview(ui,this::showHome),false);
    }
    private void guide(){
        new AlertDialog.Builder(this).setTitle("在"+settings.title+"里看提示")
          .setMessage("1   选择平台，开启悬浮条，按提示授权。进入允许提示的人机练习，保持棋盘完整可见。下方自动视为我方，换皮肤或中途进入也会尝试识别。\n\n2   开局红先。中途进入时，应用会比对上一步痕迹和合法走法。若提示「待判轮次」，可等下一步，或在确定轮到自己时点「轮我」。\n\n3   开启「先想后看」，只显示评估。点「显示」看本回合候选和箭头。走子后自动隐藏。也可在悬浮窗的「外观」中切换。\n\n4   小箭头可点按或上下拖动，切换三级显示，不影响分析。点「隐藏」可只看评分。切屏或动画结束后会自动找盘。仍识别不清时，可显示同一皮肤的标准开局，或在展开的首页用完整开局截图校准。\n\n5   点「暂停」停止采样，点「自动」恢复。点「⋯」可结束共享。请在进入真人对局前结束共享。")
          .setPositiveButton("知道了",null).show();
    }
    private void forget(){
        new AlertDialog.Builder(this).setTitle("清除"+settings.title+"的校准数据？")
            .setMessage("将清除该平台记住的所有皮肤。下次会重新自动识别，识别不清可用标准开局校准。")
            .setNegativeButton("取消",null).setPositiveButton("清除",(d,i)->{settings.forget();showHome();}).show();
    }
    private void sync(){
        if(home&&mode!=null&&mode.isChecked()!=settings.thinkFirst())mode.setChecked(settings.thinkFirst());
        if(home&&hero!=null){
            int tone=new Appearance(settings).homeColor();
            if(tone!=homeTone){showHome();return;}
        }
        String label=HintService.running?"关闭悬浮条并停止共享":"开启悬浮条";
        if(home && launch!=null && !label.contentEquals(launch.getText()))launch.setText(label);
        offerUpdate();
    }
    protected void onResume(){super.onResume();visible=true;refreshState.run();checkUpdates(false);}
    protected void onPause(){visible=false;MAIN.removeCallbacks(refreshState);super.onPause();}
    private void startOrStop(){
        if(HintService.running){stopService(new Intent(this,HintService.class));MAIN.postDelayed(this::sync,300);return;}
        if(requesting)return;
        new AlertDialog.Builder(this).setTitle("开启悬浮条")
            .setMessage("悬浮条需要显示在其他应用上方。为让提示对准棋盘，请在系统窗口中选择共享整个屏幕。\n\n同意后自动开始找盘，下方为我方。切屏时会继续在本机采样，返回棋盘自动恢复。不会保存整张截图。点「暂停」停止采样，点「⋯」再点「结束共享」。\n\n只在允许提示的人机练习或复盘中使用。离开前请结束共享。")
            .setNegativeButton("取消",null).setPositiveButton("继续",(d,i)->permission()).show();
    }
    private void permission(){
        if(!Settings.canDrawOverlays(this)){
            try{startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())),OVER);}
            catch(Exception e){toast("请在系统设置里允许弈见显示在其他应用上层");}
            return;
        }
        try{
            requesting=true;MediaProjectionManager pm=getSystemService(MediaProjectionManager.class);
            Intent i=Build.VERSION.SDK_INT>=34?pm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):pm.createScreenCaptureIntent();
            startActivityForResult(i,CAPTURE);
        }catch(Exception e){requesting=false;toast("系统未提供屏幕共享，可改用导入截图");}
    }
    private void pick(int kind){
        if(kind==ALIGN){
            new AlertDialog.Builder(this).setTitle("选择标准开局截图")
              .setMessage("请选同一棋子皮肤、32 枚棋子都未移动的开局截图。保存后可导入中局和残局。")
              .setNegativeButton("取消",null).setPositiveButton("选择图片",(d,i)->openFile(ALIGN)).show();
        }else openFile(kind);
    }
    private void openFile(int kind){
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),kind);}
        catch(Exception e){toast("没有可用的图片选择器");}
    }
    private void study(Match m,boolean edit){show(new StudyPanel(this,m,edit,this::showHome,null),false);}
    protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);
        if(req==OVER){
            if(Settings.canDrawOverlays(this))permission();else toast("尚未获得悬浮窗权限，可改用导入截图");return;
        }
        if(req==CAPTURE){
            requesting=false;
            if(result!=RESULT_OK||data==null){toast("屏幕共享已取消");return;}
            try{
                startForegroundService(new Intent(this,HintService.class).putExtra("grant",data));
                if(settings.launch()){
                    Intent run=targetIntent();
                    if(run!=null)startActivity(run);else toast("请手动打开"+settings.title+"的人机练习页");
                }
            }catch(Exception e){toast("请返回弈见重试，或手动进入"+settings.title);}
            return;
        }
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        final Uri uri=data.getData();int ticket=++loadNumber;
        TextView wait=ui.txt("正在读取图片…",17,GREEN,true);wait.setGravity(Gravity.CENTER);show(wait,false);
        JOB.execute(()->{
            try{
                Match.Shot shot=Match.Shot.load(this,uri);
                PhotoAnalysis photo=req==PHOTO?PhotoAnalysis.find(shot,settings):null;
                MAIN.post(()->{
                    if(ticket!=loadNumber||isDestroyed())return;
                    if(photo!=null){
                        if(photo.learned!=null)settings.save(shot,photo.match.grid,photo.match.bottom,photo.learned);
                        if(!photo.known)toast("未识别到可靠的上一步，请核对行棋方。");
                        study(photo.match,!photo.known);
                        return;
                    }
                    boolean train=req==ALIGN||!settings.ready();
                    if(req==PHOTO&&train)toast("未能读清棋盘，可用同一皮肤的标准开局截图校准。");
                    show(new AlignPanel(this,shot,train,false,this::showHome,m->{
                        if(train){showHome();toast("已校准，可以导入局面截图或开启悬浮条");}
                        else study(m,true);
                    }),false);
                });
            }catch(Exception|OutOfMemoryError e){MAIN.post(()->{if(ticket==loadNumber&&!isDestroyed()){toast("图片读取失败，请选择完整的棋盘截图");showHome();}});}
        });
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    @Override public void onBackPressed(){if(!home)showHome();else super.onBackPressed();}
    protected void onDestroy(){loadNumber++;super.onDestroy();}
}
