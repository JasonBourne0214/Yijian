package cn.yiju.xiangqi;

import android.graphics.PixelFormat;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import java.util.Arrays;

/** One active surface and one decoder per explicit, visible practice session. */
final class PracticeSession {
    interface Listener {
        boolean dragging();
        boolean away();
        default boolean singleApp(){return false;}
        default void beforeSample(){}
        default boolean obstructed(java.nio.ByteBuffer pixels,int stride){return false;}
        default void uncover(){}
        default void located(Vision.Grid grid){}
        boolean hasArrow();
        void refresh();
        void moving();
        void lost(String why);
        void uncertain(boolean bottom);
        void steady(Match board);
        void pause(String why);
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final VirtualDisplay display;
    private volatile ImageReader reader;
    private final HandlerThread thread=new HandlerThread("PracticeVision");
    private final Handler vision;
    private final Listener listener;
    private final Match.Setup setup;
    private final int width,height;
    private final BoardReader scanner;
    private final CaptureTiming timing=new CaptureTiming();
    private Vision.Grid savedGrid;
    private Vision.Model savedModel;
    private boolean savedBottom,connected,holding,offBoard;
    private volatile boolean stopped,decoding;
    private int readerReplacements;
    private int timeouts,misses,confirmedSource=-1;
    private long lastWake=-1000,unconfirmedSince=-1;
    private Match trusted,unknown,confirm;
    // Separate the last complete observation from what may be shown now.
    // Losing the surface must invalidate a hint, not the evidence for the
    // next move. This reference never supplies the contents of any square.
    private Match reference;
    private int referenceTurn=BoardTurn.UNKNOWN;
    private long observedAt;
    private boolean manualRecovery,reviewGranted;
    private int confirmTurn,confirmSource;
    private Vision.Model confirmModel;
    boolean player;

    PracticeSession(VirtualDisplay display,int w,int h,Match.Setup setup,Listener listener){
        this.display=display;this.listener=listener;this.setup=setup;
        width=w;height=h;
        Vision.Model[] known=setup.models();
        savedGrid=known.length>0?setup.savedGrid(w,h):null;
        savedModel=known.length>0?known[0]:null;
        savedBottom=setup.bottom();
        scanner=new BoardReader(w,h,setup.jj,savedGrid,known);
        reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,3);
        thread.start();vision=new Handler(thread.getLooper());
        reader.setOnImageAvailableListener(this::receive,vision);
        schedule(120);
    }
    private final Runnable sampleTask=this::sample;
    private void schedule(int delay){
        main.removeCallbacks(sampleTask);
        if(!stopped)main.postDelayed(sampleTask,delay);
    }
    private int fastRetry(){
        int delay=timing.unsettled(SystemClock.elapsedRealtime(),false);
        return offBoard?Math.max(70,delay):delay;
    }
    private void invalidate(boolean locate){
        timing.interrupt(locate);main.removeCallbacks(timeout);main.removeCallbacks(wake);
        unconfirmedSince=-1;reviewGranted=false;
        confirm=unknown=null;
    }
    void screenChanged(){
        if(stopped)return;
        invalidate(false);
        if(!hold())schedule(0);
    }
    // Ignore in-flight images during drags, appearance edits or a return to our own app.
    private boolean hold(){
        boolean away=listener.away();
        if(away||listener.dragging()){
            if(away&&!offBoard){listener.lost("等棋盘");offBoard=true;}
            if(!holding)invalidate(false);
            holding=true;
            schedule(100);return true;
        }
        if(!holding)return false;
        holding=false;timing.active(SystemClock.elapsedRealtime());listener.moving();return false;
    }
    private final Runnable timeout=this::timedOut;
    private final Runnable wake=this::wakeSurface;
    // Invalidating our overlay cannot produce a new buffer when Android shares
    // just the other app. Request a fresh composition on the same display.
    // Never decode an old frame twice, or recreate the consent-bound display.
    private void wakeSurface(){
        if(stopped||decoding||!connected||timing.peek()==null||listener.away()||listener.dragging())return;
        long now=SystemClock.elapsedRealtime();
        if(now-lastWake<120)return;
        lastWake=now;
        try{
            display.setSurface(null);
            connected=false;
            display.setSurface(reader.getSurface());
            connected=true;
        }catch(RuntimeException ex){
            // The normal retry will reattach if the surface was disconnected.
        }
    }
    private void timedOut(){
        if(stopped)return;
        int left=timing.timeout(SystemClock.elapsedRealtime());
        if(left<0)return;
        if(left>0){main.postDelayed(timeout,left);return;}
        main.removeCallbacks(wake);
        if(hold())return;
        offBoard=true;confirm=unknown=null;
        if(timing.decodeExpired()||decoding){
            // A busy worker cannot deliver the next frame. Replacing its
            // reader here would neither unblock it nor preserve the grid.
            timeouts=readerReplacements=0;
            listener.lost("识别较慢");schedule(180);return;
        }
        listener.lost("等画面");
        schedule(++timeouts>2?280:80);
    }
    // Release on the same handler that owns acquired images. A queued callback
    // from a retired reader must never take a request intended for its successor.
    private void retire(ImageReader old){
        old.setOnImageAvailableListener(null,null);
        vision.post(old::close);
    }
    private void beginCapture(boolean marks){
        ImageReader old=reader;
        if(!decoding&&readerReplacements<2&&timeouts>=(readerReplacements==0?3:8)){
            readerReplacements++;
            ImageReader next=null;
            try{
                next=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);
                next.setOnImageAvailableListener(this::receive,vision);
                reader=next;
            }catch(RuntimeException|OutOfMemoryError e){
                if(next!=null)retire(next);
            }
        }
        // Arm before attaching: a static app may only send one initial image.
        timing.begin(SystemClock.elapsedRealtime(),marks);
        if(reader!=old){
            try{
                display.setSurface(reader.getSurface());connected=true;
            }catch(RuntimeException|OutOfMemoryError e){
                ImageReader failed=reader;reader=old;
                retire(failed);connected=false;
            }
            if(reader!=old)retire(old);
        }
        if(!connected){display.setSurface(reader.getSurface());connected=true;}
    }
    private void sample(){
        if(stopped||hold())return;
        try{
            listener.beforeSample();
            beginCapture(!listener.hasArrow());
            listener.refresh();
            if(listener.singleApp()||timeouts>0||lastWake>=0)
                main.postDelayed(wake,confirm!=null&&unknown==null?160:380);
            main.postDelayed(timeout,CaptureTiming.FRAME_MS);
        }catch(RuntimeException|OutOfMemoryError ex){listener.pause("屏幕读取中断");}
    }
    private void receive(ImageReader source){
        if(stopped)return;
        CaptureTiming.Request request=timing.peek();
        if(source!=reader)return;
        boolean claimed=false;
        try(Image frame=source.acquireLatestImage()){
            if(frame==null||source!=reader||!timing.claim(request,SystemClock.elapsedRealtime()))return;
            claimed=decoding=true;
            if(request.relocate)scanner.relocate();
            else if(request.restart)scanner.restart();
            Image.Plane plane=frame.getPlanes()[0];
            if(plane.getPixelStride()!=4)throw new IllegalArgumentException();
            java.nio.ByteBuffer rgba=plane.getBuffer();
            if(listener.obstructed(rgba,plane.getRowStride())){
                main.post(()->{
                    if(stopped||!timing.complete(request))return;
                    main.removeCallbacks(timeout);main.removeCallbacks(wake);
                    timeouts=readerReplacements=0;
                    if(hold())return;
                    confirm=unknown=null;offBoard=true;unconfirmedSince=-1;reviewGranted=false;
                    listener.uncover();
                    vision.post(scanner::restart);schedule(110);
                });
                return;
            }
            BoardReader.Reading reading=scanner.read(rgba,plane.getRowStride(),
                    SystemClock.elapsedRealtime(),request.marks,request.rapid);
            deliver(request,reading);
        }catch(RuntimeException ex){
            if(claimed)deliver(request,new BoardReader.Reading(BoardReader.MISSING));
        }catch(OutOfMemoryError ex){
            main.post(()->{if(!stopped)listener.pause("内存不足");});
        }finally{
            if(claimed)decoding=false;
        }
    }
    private void deliver(CaptureTiming.Request request,BoardReader.Reading reading){
        main.post(()->{
            if(stopped||!timing.complete(request))return;
            main.removeCallbacks(timeout);main.removeCallbacks(wake);timeouts=readerReplacements=0;
            if(!hold())accept(reading);
        });
    }
    private void retry(boolean lost,int delay){
        vision.post(()->scanner.retry(lost));schedule(delay);
    }
    private void missing(){missing(null);}
    private void missing(String detail){
        confirm=unknown=null;offBoard=true;unconfirmedSince=-1;reviewGranted=false;
        listener.lost(++misses<3?"正在找盘":detail!=null?detail:setup.ready()?"等棋盘恢复":"等棋盘清晰");
        retry(true,fastRetry());
    }
    void relocate(){
        if(stopped||listener.away())return;
        invalidate(true);offBoard=manualRecovery=true;
        trusted=null;confirmedSource=-1;misses=0;
        timing.active(SystemClock.elapsedRealtime());
        // Wait for the dock to leave its old location. A short touch hold
        // only delays the request; it must not silently cancel a rescan.
        listener.moving();schedule(110);
    }
    private boolean sameGrid(Vision.Grid a,Vision.Grid b){
        return a==b||a!=null&&b!=null&&Math.abs(a.x0-b.x0)<1.6f&&Math.abs(a.y0-b.y0)<1.6f
            &&Math.abs(a.x1-b.x1)<1.6f&&Math.abs(a.y1-b.y1)<1.6f;
    }
    private void verified(BoardReader.Reading frame,Match m){
        if(savedModel!=frame.model||!sameGrid(savedGrid,m.grid)||savedBottom!=m.bottom){
            setup.save(width,height,m.grid,m.bottom,savedModel==frame.model?null:frame.model);
            savedModel=frame.model;savedGrid=m.grid;savedBottom=m.bottom;
        }
        listener.located(m.grid);
        vision.post(()->scanner.verified(frame.grid,frame.model));
        if(offBoard||misses>0)timing.active(SystemClock.elapsedRealtime());
        misses=0;manualRecovery=offBoard=false;unconfirmedSince=-1;reviewGranted=false;
    }
    private void publish(Match m,int source){
        long now=SystemClock.elapsedRealtime();
        boolean changed=trusted!=null&&!Arrays.equals(m.board,trusted.board);
        if(trusted==null||m.red!=trusted.red||m.bottom!=trusted.bottom||
                changed||!sameGrid(m.grid,trusted.grid)){
            if(changed&&m.bottom==trusted.bottom&&sameGrid(m.grid,trusted.grid))timing.moved(now);
            trusted=m;confirmedSource=source;timing.active(now);
        }
        reference=trusted;referenceTurn=BoardTurn.color(trusted.red);observedAt=now;
        player=trusted.bottom;confirm=unknown=null;
        listener.steady(trusted);
    }
    // A single optional "轮我" corrects an unmarked midgame. Never ask for a colour.
    void myTurn(){
        if(stopped||unknown==null||confirm!=unknown||holding||offBoard||listener.away()||listener.dragging())return;
        Match m=unknown;m.red=m.bottom;
        if(m.check()==null)publish(m,-1);
    }
    // Motion, a single doubtful piece and disagreeing confirmations can all
    // continue indefinitely without producing MISSING. Escalate these paths
    // together, while retaining the last legal board as a lift guard.
    private void unsettled(boolean decodeAgain,int delay){
        long now=SystemClock.elapsedRealtime();
        if(unconfirmedSince<0)unconfirmedSince=now;
        if(now-unconfirmedSince>=1600){
            confirm=null;offBoard=true;misses++;unconfirmedSince=now;reviewGranted=false;
            listener.lost("等棋盘清晰");
            vision.post(scanner::recover);
            schedule(fastRetry());
            return;
        }
        if(!offBoard||misses==0)listener.moving();
        if(decodeAgain)retry(false,delay);else schedule(delay);
    }
    private void accept(BoardReader.Reading frame){
        int state=frame.state;
        if(state==BoardReader.MISSING){missing();return;}
        if(state==PracticeProbe.MOVING){
            // Keep the last stable board even when its turn was undecided.
            // Its next legal change is evidence, but a tap must wait for a fresh reading.
            confirm=null;
            unsettled(false,timing.moving(SystemClock.elapsedRealtime(),offBoard));return;
        }
        if(state==PracticeProbe.SAME){
            if(trusted==null||referenceTurn==BoardTurn.UNKNOWN||unknown!=null||offBoard){
                retry(false,fastRetry());return;
            }
            unconfirmedSince=-1;reviewGranted=false;
            listener.steady(trusted);schedule(timing.steady(SystemClock.elapsedRealtime(),player==trusted.red));return;
        }
        Match m=new Match(frame.scan,savedBottom,frame.grid);
        boolean same=trusted!=null&&m.bottom==trusted.bottom&&Arrays.equals(m.board,trusted.board);
        Match prior=reference!=null&&reference.bottom==m.bottom?reference:null;
        int known=prior==null?BoardTurn.UNKNOWN:referenceTurn;
        long gap=SystemClock.elapsedRealtime()-observedAt;
        if(prior!=null&&(PracticeTurns.possibleLift(prior.board,prior.red,m.board,m.unsure)||
                known==BoardTurn.UNKNOWN&&PracticeTurns.possibleLift(prior.board,!prior.red,m.board,m.unsure))){
            confirm=null;unsettled(true,fastRetry());return;
        }
        if(state==PracticeProbe.RECHECK&&m.doubts()!=0){
            confirm=null;unsettled(true,fastRetry());return;
        }
        if(!m.plausible()){missing(m.doubts()>0?"棋子未读清":"局面待核对");return;}
        int source=-1;
        if(m.doubts()>0){
            if(m.doubts()!=1||trusted==null||known==BoardTurn.UNKNOWN||m.bottom!=trusted.bottom){
                missing("棋子未读清");return;
            }
            if(same&&confirmedSource>=0&&m.unsure[confirmedSource])source=confirmedSource;
            else source=PracticeTurns.source(trusted.board,trusted.red,m.board,m.unsure);
            if(source<0){missing();return;}
            m.accept();
        }
        int mark=frame.mark!=null&&frame.mark.valid(m.board,m.bottom)?BoardTurn.color(frame.mark.red):BoardTurn.UNKNOWN;
        int path=BoardTurn.after(prior==null?null:prior.board,known,m.board);
        // An interruption may span a different line of play. Only a matching
        // board or a unique legal transition has any historical vote. New,
        // validated landing evidence takes precedence after a longer gap.
        if(gap>2500&&mark!=BoardTurn.UNKNOWN&&(offBoard||manualRecovery||!same))path=BoardTurn.UNKNOWN;
        int turn=BoardTurn.infer(m.board,path,mark);
        if(turn==BoardTurn.INVALID){missing();return;}
        // A discontinuous position, newly learned skin or marker-based answer must
        // repeat on a second independent decode. Never publish a transitional frame.
        // A piece can still bounce after it lands. Two independent reads must
        // agree on the whole board and turn before such a change is accepted.
        boolean verify=manualRecovery||((offBoard||!same)&&state==PracticeProbe.RECHECK)||
                source>=0&&!same||path==BoardTurn.UNKNOWN||frame.model!=savedModel||
                !sameGrid(savedGrid,frame.grid)||trusted!=null&&m.bottom!=trusted.bottom;
        if(verify&&(confirm==null||confirmTurn!=turn||confirmSource!=source||confirmModel!=frame.model||!sameGrid(confirm.grid,frame.grid)||
                confirm.bottom!=m.bottom||!Arrays.equals(confirm.board,m.board))){
            // Give a newly located candidate its second decode even if location
            // itself took longer than the motion recovery timeout.
            if(!reviewGranted){
                reviewGranted=true;unconfirmedSince=-1;
            }
            confirm=m;confirmTurn=turn;confirmModel=frame.model;confirmSource=source;
            unsettled(true,timing.review(SystemClock.elapsedRealtime()));return;
        }
        if(turn==BoardTurn.UNKNOWN){
            verified(frame,m);
            reference=m;referenceTurn=BoardTurn.UNKNOWN;observedAt=SystemClock.elapsedRealtime();
            confirm=unknown=m;listener.uncertain(m.bottom);retry(false,200);return;
        }
        m.red=turn==BoardTurn.RED;
        if(m.check()!=null){missing();return;}
        verified(frame,m);
        publish(m,source);
        schedule(timing.steady(SystemClock.elapsedRealtime(),player==trusted.red));
    }
    void close(){
        if(stopped)return;
        stopped=true;main.removeCallbacksAndMessages(null);timing.interrupt(false);
        if(connected)try{display.setSurface(null);}catch(RuntimeException ignored){}
        reader.setOnImageAvailableListener(null,null);
        vision.post(()->{scanner.close();reader.close();});
        thread.quitSafely();
    }
}
