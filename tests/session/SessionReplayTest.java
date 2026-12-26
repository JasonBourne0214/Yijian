package cn.yiju.xiangqi;

import android.content.Context;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.os.Handler;
import static android.os.SystemClock.now;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;

/** Runs the production session with emulator captures and an explicit, simulated image clock. */
public final class SessionReplayTest implements PracticeSession.Listener {
    static final int W=720,H=1560,STRIDE=4*W+28;
    static Image image(String file,boolean lift)throws Exception{
        BufferedImage im=ImageIO.read(new File("tests/v06/"+file+".png"));
        assert im.getWidth()==W&&im.getHeight()==H;
        ByteBuffer b=ByteBuffer.allocate(STRIDE*H);
        for(int y=0;y<H;y++){
            b.position(y*STRIDE);
            for(int x=0;x<W;x++){
                // Synthetic complete lift of the right cannon. Replace with a nearby empty cell.
                int src=lift&&x>=554&&x<631&&y>=868&&y<945?x-77:x;
                int p=im.getRGB(src,y);
                b.put((byte)(p>>16)).put((byte)(p>>8)).put((byte)p).put((byte)255);
            }
        }
        b.rewind();return new Image(b,STRIDE);
    }
    private final VirtualDisplay display=new VirtualDisplay();
    private final PracticeSession session;
    private int requests,sent,lost,unknown;
    private Match visible;
    private boolean away,editing;
    public boolean away(){return away;}
    public boolean dragging(){return editing;}
    public boolean hasArrow(){return visible!=null;}
    public void refresh(){requests++;}
    public void moving(){visible=null;}
    public void lost(String why){lost++;visible=null;}
    public void uncertain(boolean bottom){unknown++;visible=null;}
    public void steady(Match m){visible=m;}
    public void pause(String why){throw new AssertionError(why);}
    SessionReplayTest(boolean jj){
        Context ctx=new Context();
        Match.Setup.select(ctx,jj);
        session=new PracticeSession(display,W,H,new Match.Setup(ctx),this);
    }
    private void waitRequest(){
        for(int i=0;i<10&&requests==sent;i++)Handler.step();
        assert requests==sent+1:"overlapping or missing requests";
        sent++;
    }
    private void send(Image image){
        waitRequest();display.reader.send(image);Handler.flush();
    }
    private int recover(Image image,int maxFrames){
        int n=0;
        while(visible==null&&n<maxFrames){send(image);n++;}
        assert visible!=null:"still missing after "+n+" frames";
        return n;
    }
    private void run(boolean jj)throws Exception{
        Image start=image("start2",false),lift=image("start2",true),cover=image("covered",false);
        Image cool=image("cool1",false),flipped=image("cool2",false);
        assert recover(start,3)==3;
        assert Vision.START.equals(new String(visible.board))&&visible.bottom&&visible.red;
        Match first=visible;
        send(start);
        assert visible==first;
        for(int i=0;i<6;i++)send(lift);
        assert lost==0&&unknown==0:"single lifted piece must not discard the grid";
        send(start);recover(start,2);send(start);
        assert visible==first;
        now+=300_001;send(start);long idle=now;
        send(cover);assert visible==null&&now-idle==400;
        for(int i=0;i<3;i++)send(cover);
        assert visible==null&&lost>0;
        int same=recover(start,3);
        assert visible==first:"return to same exact grid should reuse the analysis";
        long resumed=now;send(start);assert now-resumed==200:"still throttled after return";
        // Lose the surface between acquisition and main-thread delivery.
        waitRequest();display.reader.send(start);
        away=true;session.screenChanged();Handler.flush();
        assert visible==null;
        int paused=requests;
        for(int i=0;i<5;i++)Handler.step();
        assert requests==paused&&visible==null;
        away=false;session.screenChanged();
        assert recover(start,2)==2&&visible==first;
        // Miss a frame deadline. Late arrivals must not replace the old board.
        waitRequest();long requested=now;
        Handler.step();assert now-requested==CaptureTiming.FRAME_MS&&visible==null;
        display.reader.send(start);Handler.flush();assert visible==null;
        assert recover(start,2)==2&&visible==first;
        // Reposition while the current frame is still queued for UI delivery.
        waitRequest();display.reader.send(start);
        session.relocate();Handler.flush();
        assert visible==null;
        recover(cool,4);
        assert visible.red&&visible.bottom&&Math.abs(visible.grid.y0-428)<3;
        for(int i=0;i<3;i++)send(cover);
        int flippedCount=recover(flipped,5);
        assert !visible.bottom&&!visible.red:"return after a jump to a marked fifth ply";
        int before=requests;
        editing=true;Handler.step();Handler.step();assert requests==before;
        editing=false;session.screenChanged();
        assert recover(flipped,3)>=2;
        // A return to a different, unmarked midgame must not inherit the old
        // turn, even if the board and orientation are confidently recognized.
        Image unmarked=image("unknown",false);
        for(int i=0;i<3;i++)send(cover);
        int undecided=unknown;
        for(int i=0;i<12&&unknown==undecided;i++){
            send(unmarked);assert visible==null:"guessed the turn on a discontinuous board";
        }
        assert unknown>undecided:"failed to recognize a saved skin on return";
        session.myTurn();
        assert visible!=null&&visible.bottom&&visible.red;
        session.close();Handler.flush();
        assert display.reader==null&&Handler.empty();
        System.out.println((jj?"JJ":"TT")+" session, simulated frames: same board "+same+
                ", changed seat and board "+flippedCount+", idle/timeout/interrupt/lift/unmarked OK");
    }
    private static void deadlines(){
        CaptureTiming clock=new CaptureTiming();
        CaptureTiming.Request old=clock.begin(0,true);
        assert clock.timeout(810)==40;
        assert clock.timeout(850)==0;
        CaptureTiming.Request next=clock.begin(950,false);
        assert next.restart&&!next.marks&&!clock.claim(old)&&clock.peek()==next;
        assert clock.claim(next)&&!clock.claim(next);
        assert clock.timeout(1800)==2650:"a full scan may exceed frame wait";
        assert clock.timeout(4450)==0;
        clock.interrupt(true);
        CaptureTiming.Request moved=clock.begin(4500,true);
        assert moved.relocate&&moved.restart&&!clock.complete(next);
        assert clock.claim(moved)&&clock.complete(moved)&&!clock.complete(moved);
        assert clock.timeout(7000)==-1;
        CaptureTiming.Request active=clock.begin(7500,false);
        assert !active.relocate&&!active.restart;
        assert clock.claim(active);clock.interrupt(false);
        assert !clock.complete(active);
        clock.active(8000);
        assert clock.unsettled(8000,false)==70;
        assert clock.unsettled(9300,false)==135;
        assert clock.unsettled(12000,false)==260;
        assert clock.unsettled(12100,true)==70;
        assert clock.unsettled(12300,true)==260:"unbounded resampling during animation";
        assert clock.unsettled(13300,true)==70;
        clock.active(14000);clock.moved(14000);
        assert clock.review(14100)==70&&clock.steady(14100,true)==200;
        clock.moved(14600);
        assert clock.review(14700)==32&&clock.steady(14700,true)==145;
        CaptureTiming.Request burst=clock.begin(14800,false);
        assert burst.rapid&&clock.claim(burst)&&clock.complete(burst);
        // Repeated observations of the same board must not prolong a burst.
        clock.active(15500);
        assert clock.steady(15600,true)==200&&clock.review(17600)==70;
        clock.moved(18000);clock.moved(18500);clock.interrupt(false);
        assert clock.review(18501)==70:"old cadence carried through a screen change";
    }
    private static void rapidProbe(){
        int w=180,h=200,stride=4*w;
        PracticeProbe probe=new PracticeProbe(w,h,new Vision.Grid(10,10,170,190));
        ByteBuffer blank=ByteBuffer.allocate(stride*h),two=ByteBuffer.allocate(stride*h);
        for(int y=4;y<=16;y++)for(int x=4;x<=36;x++)two.putInt(y*stride+x*4,-1);
        assert probe.observe(blank,stride,true)==PracticeProbe.MOVING;
        assert probe.observe(blank,stride,true)==PracticeProbe.NEW;
        assert probe.observe(two,stride,true)==PracticeProbe.MOVING:"first motion is not confirmation";
        assert probe.observe(blank,stride,true)==PracticeProbe.RECHECK:"two settling squares need a read";
        assert probe.observe(two,stride,false)==PracticeProbe.MOVING:"ordinary play must keep the cheap probe";
        java.util.Arrays.fill(blank.array(),(byte)255);
        assert probe.observe(blank,stride,true)==PracticeProbe.MOVING:"scene cut mistaken for a move";
        probe.close();
    }
    public static void main(String[] args)throws Exception{
        deadlines();
        rapidProbe();
        new SessionReplayTest(false).run(false);
        new SessionReplayTest(true).run(true);
    }
}
