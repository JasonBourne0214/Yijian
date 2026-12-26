package cn.yiju.xiangqi;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Deterministic, generated test frames. No Android APIs, fonts or saved images required. */
public final class PracticeProbeTest {
    private static final int W=531, H=692, STEP=54, X=49, Y=93;
    private static final Vision.Grid GRID=new Vision.Grid(X,Y,X+8*STEP,Y+9*STEP);
    private static final String OPEN =
            "rnbakabnr........." + ".c.....c.p.p.p.p.p" +
            ".................." + "P.P.P.P.P.C.....C." + ".........RNBAKABNR";
    // Five rows of five bits each. The test uses Latin piece initials.
    private static final int[][] GLYPHS={
            {30,17,30,20,18}, {17,25,21,19,17}, {30,17,30,17,30},
            {14,17,31,17,17}, {17,18,28,18,17}, {15,16,16,16,15}, {30,17,30,16,16}
    };
    private static int checks;
    private static void check(boolean ok, String message) {
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static void invalid(Runnable action, String message) {
        try { action.run(); } catch(IllegalArgumentException expected) { checks++;return; }
        throw new AssertionError(message);
    }
    private static String flip(String board) {return new StringBuilder(board).reverse().toString();}
    private static String moved(String board,int from,int to) {
        char[] copy=board.toCharArray();
        copy[to]=copy[from];copy[from]='.';
        return String.valueOf(copy);
    }

    private static int[] render(String view,int marker) {
        int[] rgb=new int[W*H];
        Arrays.fill(rgb,0xffe8cca2);
        // Simulate a changing clock outside the projection's chessboard area.
        Arrays.fill(rgb,0,W*25,marker<0?0xff253337:0xffcf5e31);
        for(int cell=0;cell<90;cell++) {
            char piece=view.charAt(cell);
            int cx=X+cell%9*STEP,cy=Y+cell/9*STEP;
            for(int j=-26;j<=26;j++) for(int i=-26;i<=26;i++) {
                int r2=i*i+j*j;
                int v=(i==0||j==0)?0xffab916f:0xffe8cca2;
                if(piece!='.' && r2<=23*23) {
                    int ink=piece<'a'?0xffa41c2d:0xff202535;
                    v=r2>=21*21?ink:0xffffebbd;
                    if(i>=-12&&i<13 && j>=-12&&j<13) {
                        int glyph="RNBAKCP".indexOf(Character.toUpperCase(piece));
                        int row=GLYPHS[glyph][(j+12)/5];
                        if((row & (16>>((i+12)/5)))!=0)v=ink;
                    }
                }
                if(cell==marker && Math.max(Math.abs(i),Math.abs(j))>=24)v=0xff07eb46;
                rgb[(cy+j)*W+cx+i]=v;
            }
        }
        return rgb;
    }

    private static final class Frame {
        final ByteBuffer bytes;
        final int stride;
        Frame(String normalized,boolean redBelow,int marker,int padding,int alpha,boolean direct) {
            this(render(redBelow?normalized:flip(normalized),redBelow||marker<0?marker:89-marker),
                 padding,alpha,direct);
        }
        Frame(int[] argb,int padding,int alpha,boolean direct) {
            stride=W*4+padding;
            // Deliberately use a nonzero buffer offset, poison row padding and
            // omit the final row's alignment bytes (common with ImageReader).
            int base=7, end=base+(H-1)*stride+W*4;
            ByteBuffer b=direct?ByteBuffer.allocateDirect(end+15):ByteBuffer.allocate(end+15);
            for(int y=0;y<H;y++) {
                b.position(base+y*stride);
                for(int x=0;x<W;x++) {
                    int c=argb[y*W+x];
                    b.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c);
                    b.put((byte)(alpha<0 ? x+3*y : alpha));
                }
                if(y+1<H)for(int k=0;k<padding;k++)b.put((byte)(y+7*k));
            }
            b.limit(end); b.position(base);
            bytes=b.asReadOnlyBuffer().order(direct?ByteOrder.BIG_ENDIAN:ByteOrder.LITTLE_ENDIAN);
        }
    }

    // Lift the whole disc independently of the original square. The source
    // glyph stays upright for either board orientation, just as in JJ.
    private static Frame lift(String view,int cell,int height,float scale) {
        int[] piece=render(view,-1);
        int[] canvas=render(view.substring(0,cell)+"."+view.substring(cell+1),-1);
        int cx=X+cell%9*STEP,cy=Y+cell/9*STEP;
        for(int y=-30;y<=30;y++)for(int x=-30;x<=30;x++) {
            int i=Math.round(x/scale), j=Math.round(y/scale);
            if(i*i+j*j<=23*23)
                canvas[(cy-height+y)*W+cx+3+x]=piece[(cy+j)*W+cx+i];
        }
        // Simulate the guidance ring on alternate heights. The raised face
        // intersects it even though a resting face never does.
        if(height%2!=0)for(int y=-27;y<=27;y++)for(int x=-27;x<=27;x++){
            int radius=x*x+y*y;
            if(radius>22*22 && radius<27*27)
                canvas[(cy+y)*W+cx+x]=radius<26*26&&radius>23*23?0xff007567:0xfffffcdd;
        }
        return new Frame(canvas,16,255,false);
    }

    private static void selection(boolean redBelow,boolean redTurn,boolean jj) {
        int from=redTurn?70:19,to=redTurn?67:22;
        String displayed=redBelow?OPEN:flip(OPEN);
        Vision.Model model=Vision.train(render(displayed,-1),W,H,GRID,redBelow);
        PracticeProbe probe=new PracticeProbe(W,H,GRID,jj);
        Frame opening=new Frame(OPEN,redBelow,-1,24,255,true);
        observe(probe,opening,PracticeProbe.MOVING);
        probe.releaseFrame();
        observe(probe,opening,PracticeProbe.NEW);
        verify(probe,model,OPEN,redBelow);
        probe.releaseFrame();
        // Only the JJ fixture paints the guidance ring over the glyph.
        int[] heights=jj?new int[]{12,8,15,9,13,10,16,18,20}:new int[]{12,8,10,16,18,20};
        for(int height:heights){
            Frame raised=lift(displayed,redBelow?from:89-from,height,1.18f);
            observe(probe,raised,PracticeProbe.RECHECK);
            verify(probe,model,OPEN,redBelow);
            probe.releaseFrame();
        }
        observe(probe,opening,PracticeProbe.RECHECK);
        verify(probe,model,OPEN,redBelow);
        probe.releaseFrame();
        // Press again, let the piece settle in the raised state, then move.
        Frame small=lift(displayed,redBelow?from:89-from,jj?13:10,1f);
        observe(probe,small,PracticeProbe.RECHECK);
        probe.releaseFrame();
        observe(probe,small,PracticeProbe.NEW);
        verify(probe,model,OPEN,redBelow);
        probe.releaseFrame();
        String next=moved(OPEN,from,to);
        Frame landed=new Frame(next,redBelow,to,0,255,true);
        observe(probe,landed,PracticeProbe.MOVING);
        probe.releaseFrame();
        observe(probe,landed,PracticeProbe.NEW);
        verify(probe,model,next,redBelow);
        check(PracticeTurns.advance(OPEN.toCharArray(),redTurn,next.toCharArray())==1,
                "landed cannon should advance exactly one ply");
        probe.releaseFrame();
        probe.close();
    }

    private static void observe(PracticeProbe probe,Frame f,int expected) {
        int start=f.bytes.position(), limit=f.bytes.limit();
        ByteOrder order=f.bytes.order();
        int status=probe.observe(f.bytes,f.stride);
        check(status==expected,"expected status "+expected+", got "+status);
        check(f.bytes.position()==start && f.bytes.limit()==limit && f.bytes.order()==order,
                "probe changed the caller's buffer");
    }
    private static String verify(PracticeProbe probe,Vision.Model model,String expected,boolean redBelow) {
        Vision.Scan scan=probe.read(model);
        String screen=String.valueOf(scan.board);
        String normalized=redBelow?screen:flip(screen);
        check(expected.equals(normalized),"wrong RGBA read: "+screen+" expected "+expected);
        for(int i=0;i<90;i++)check(!scan.unsure[i],"uncertain synthetic piece "+i);
        return normalized;
    }
    private static void exercise(boolean redBelow) {
        String displayed=redBelow?OPEN:flip(OPEN);
        Vision.Model model=Vision.train(render(displayed,-1),W,H,GRID,redBelow);
        PracticeProbe probe=new PracticeProbe(W,H,GRID);
        Frame opening=new Frame(OPEN,redBelow,-1,28,255,true);
        Frame alphaOnly=new Frame(OPEN,redBelow,-1,0,-1,false);
        observe(probe,opening,PracticeProbe.MOVING);
        probe.releaseFrame();
        observe(probe,alphaOnly,PracticeProbe.NEW);
        String first=verify(probe,model,OPEN,redBelow);
        probe.releaseFrame();
        observe(probe,opening,PracticeProbe.SAME);
        probe.releaseFrame();
        Frame highlighted=new Frame(OPEN,redBelow,70,16,0,true);
        observe(probe,highlighted,PracticeProbe.SAME);
        probe.retry();
        probe.releaseFrame();
        observe(probe,highlighted,PracticeProbe.NEW);
        verify(probe,model,OPEN,redBelow);
        probe.releaseFrame();
        observe(probe,opening,PracticeProbe.SAME);
        probe.releaseFrame();

        // Closing settings must never turn a skipped result into SAME.
        probe.restart();
        observe(probe,opening,PracticeProbe.MOVING);
        probe.releaseFrame();
        observe(probe,opening,PracticeProbe.NEW);
        verify(probe,model,OPEN,redBelow);
        probe.releaseFrame();
        observe(probe,opening,PracticeProbe.SAME);
        probe.releaseFrame();

        // A quick reply arrives before the first move has settled. Only the
        // two-ply board should be emitted as NEW.
        String c=moved(OPEN,70,67), n=moved(c,7,24);
        Frame cannon=new Frame(c,redBelow,67,20,255,false);
        Frame horse=new Frame(n,redBelow,24,44,128,true);
        observe(probe,cannon,PracticeProbe.MOVING);
        probe.releaseFrame();
        observe(probe,horse,PracticeProbe.MOVING);
        probe.releaseFrame();
        observe(probe,horse,PracticeProbe.NEW);
        String second=verify(probe,model,n,redBelow);
        check(PracticeTurns.advance(first.toCharArray(),true,second.toCharArray())==2,"quick horse response");
        probe.releaseFrame();
        observe(probe,new Frame(n,redBelow,-1,0,255,false),PracticeProbe.SAME);
        probe.releaseFrame();

        // Check two distinct, separately settled moves that include an
        // immediate recapture on a square which was already occupied.
        String capture=moved(n,64,1), reply=moved(capture,0,1);
        String previous=n;
        for(String next:new String[]{capture,reply}) {
            boolean red=previous.equals(n);
            Frame f=new Frame(next,redBelow,1,12,255,true);
            observe(probe,f,PracticeProbe.MOVING);
            probe.releaseFrame();
            observe(probe,f,PracticeProbe.NEW);
            String detected=verify(probe,model,next,redBelow);
            check(PracticeTurns.advance(previous.toCharArray(),red,detected.toCharArray())==1,
                    "capture or recapture not recognized");
            probe.releaseFrame();
            observe(probe,f,PracticeProbe.SAME);
            probe.releaseFrame();
            previous=next;
        }
        probe.close();
    }

    public static void main(String[] args) {
        invalid(()->new PracticeProbe(W,H,new Vision.Grid(-10,5,100,100)),"bad geometry");
        invalid(()->new PracticeProbe(W,H,new Vision.Grid(X,Y,W,H)),"out-of-bounds grid");
        PracticeProbe probe=new PracticeProbe(W,H,GRID);
        Frame f=new Frame(OPEN,true,-1,16,255,false);
        invalid(()->probe.observe(f.bytes,4*W-4),"too-small stride");
        invalid(()->probe.observe(f.bytes,f.stride+1),"unaligned stride");
        ByteBuffer shortFrame=f.bytes.duplicate();
        shortFrame.limit(shortFrame.limit()-1);
        invalid(()->probe.observe(shortFrame,f.stride),"last pixel incomplete");
        observe(probe,f,PracticeProbe.MOVING);
        probe.releaseFrame();
        observe(probe,f,PracticeProbe.NEW);
        invalid(()->probe.read(null),"missing model");
        probe.retry();
        probe.releaseFrame();
        observe(probe,f,PracticeProbe.NEW);
        verify(probe,Vision.train(render(OPEN,-1),W,H,GRID,true),OPEN,true);
        probe.releaseFrame();
        probe.close();
        exercise(true);
        exercise(false);
        for(boolean below:new boolean[]{true,false})
            for(boolean red:new boolean[]{true,false})
                for(boolean jj:new boolean[]{true,false})selection(below,red,jj);
        System.out.println("PracticeProbeTest passed: "+checks+" checks for RGBA, padding, orientation, settling, TT/JJ lifts, captures and retry.");
    }
}
