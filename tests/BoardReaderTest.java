package cn.yiju.xiangqi;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.imageio.ImageIO;

/** Replay emulator captures through the same RGBA entry point as MediaProjection. */
public final class BoardReaderTest {
    private static final int W=720,H=1560;
    private static final String OPEN=Vision.START;
    // Screen order, with black at the bottom and the red rook just moved from 0 to 1.
    private static final String FIFTH=".RBAKABNR........."+"..N.C..C.P.P.P.P.P"+
            ".................."+"p.p.p.p.p.cn....c."+"..........rbakabnr";
    private static final String UNMARKED="r.bakabr.........."+"c.n...nc.p...p.pRp"+
            "...........p......"+"P...P.P.P.CN.C.N.."+"..........RBAKAB..";
    private static int checks;
    private static void check(boolean ok,String message) {
        if(!ok)throw new AssertionError(message);
        checks++;
    }

    private static final class Frame {
        final String name;
        final int stride;
        final ByteBuffer data;
        Frame(String name,int pad,boolean direct) throws Exception {
            this.name=name;
            BufferedImage image=ImageIO.read(new File("tests/"+name+".png"));
            check(image.getWidth()==W&&image.getHeight()==H,name+" unexpected frame size");
            stride=W*4+pad;
            // Offset view, nonzero padding and no alignment bytes after the last pixel.
            int offset=11,end=offset+(H-1)*stride+4*W;
            ByteBuffer dst=direct?ByteBuffer.allocateDirect(end+5):ByteBuffer.allocate(end+5);
            dst.position(offset);
            for(int y=0;y<H;y++){
                for(int x=0;x<W;x++){
                    int c=image.getRGB(x,y);
                    dst.put((byte)(c>>16)).put((byte)(c>>8)).put((byte)c).put((byte)(x+y));
                }
                if(y+1<H)for(int k=0;k<pad;k++)dst.put((byte)(k-y));
            }
            dst.limit(end);
            dst.position(offset);
            data=dst.asReadOnlyBuffer().order(direct?ByteOrder.BIG_ENDIAN:ByteOrder.LITTLE_ENDIAN);
        }
    }

    // The caller owns validation and the retry policy, just as PracticeSession does.
    private final BoardReader reader;
    private long now;
    private BoardReaderTest(boolean jj,Vision.Grid grid,Vision.Model... models){
        reader=new BoardReader(W,H,jj,grid,models);
    }
    private BoardReader.Reading read(Frame frame,boolean marks,int state){
        ByteBuffer data=frame.data;
        int start=data.position(),end=data.limit();
        ByteOrder order=data.order();
        BoardReader.Reading r=reader.read(data,frame.stride,now,marks);
        check(data.position()==start&&data.limit()==end&&data.order()==order,"caller buffer changed");
        check(r.state==state,frame.name+" at "+now+" expected "+state+" got "+r.state);
        if(state!=PracticeProbe.NEW)check(r.scan==null&&r.mark==null&&r.grid==null&&r.model==null,
                frame.name+" leaked stale reading");
        now+=190;
        return r;
    }
    private BoardReader.Reading expect(Frame f,String board,int top,boolean marks){
        BoardReader.Reading r=read(f,marks,PracticeProbe.NEW);
        check(r.model!=null&&r.scan!=null&&r.grid!=null,f.name+" incomplete reading");
        check(Math.abs(r.grid.y0-top)<3&&Math.abs(r.grid.y1-top-697)<3
                &&Math.abs(r.grid.x0-50)<3&&Math.abs(r.grid.x1-669)<3,f.name+" misplaced grid");
        check(board.equals(new String(r.scan.board)),f.name+" wrong position");
        for(int i=0;i<90;i++)check(!r.scan.unsure[i],f.name+" uncertain at "+i);
        boolean bottom=!board.equals(FIFTH);
        char[] normal=(bottom?board:new StringBuilder(board).reverse().toString()).toCharArray();
        if(!bottom&&marks){
            check(r.mark!=null&&r.mark.from==0&&r.mark.to==1&&!r.mark.red&&r.mark.valid(normal,false),
                    f.name+" incorrect last move on flipped board");
        }else check(r.mark==null,f.name+" stale or spurious marker");
        int hint=r.mark==null?BoardTurn.UNKNOWN:BoardTurn.color(r.mark.red);
        int turn=BoardTurn.infer(normal,BoardTurn.UNKNOWN,hint);
        check(turn==(board.equals(OPEN)?BoardTurn.RED:hint),f.name+" guessed turn without evidence");
        return r;
    }
    private BoardReader.Reading confirm(Frame f,String board,int top){
        BoardReader.Reading first=expect(f,board,top,true);
        reader.retry(false);
        BoardReader.Reading second=expect(f,board,top,true);
        check(first.model==second.model,f.name+" provisional model changed during confirmation");
        reader.verified(second.model);
        read(f,true,PracticeProbe.SAME);
        return second;
    }
    private void lost(Frame f){
        read(f,true,PracticeProbe.MOVING);
        for(int j=0;j<2;j++){
            BoardReader.Reading r=read(f,true,PracticeProbe.NEW);
            int doubts=0;
            for(boolean u:r.scan.unsure)if(u)doubts++;
            String board=new String(r.scan.board);
            check(doubts>1||!board.contains("k")||!board.contains("K"),f.name+" accepted through stale grid");
            reader.retry(true);
        }
    }
    private void badFrame(ByteBuffer data,int stride){
        try{reader.read(data,stride,now,true);}
        catch(IllegalArgumentException expected){checks++;return;}
        throw new AssertionError("invalid RGBA layout accepted");
    }

    public static void main(String[] args)throws Exception{
        Frame start=new Frame("v06/start2",32,true),arrow=new Frame("v05/liveFinal",0,false);
        Frame covered=new Frame("v06/covered",28,false),home=new Frame("v05/homeFinal",16,true);
        Frame cool=new Frame("v06/cool1",48,true),flipped=new Frame("v06/cool2",16,false);
        Frame yellow=new Frame("v06/mid2",0,true),unknown=new Frame("v06/unknown",4,false);
        Frame edge=new Frame("v06/edge",12,true);
        for(boolean jj:new boolean[]{false,true}){
            BoardReaderTest s=new BoardReaderTest(jj,null);
            ByteBuffer cut=start.data.duplicate();
            cut.limit(cut.limit()-1);
            s.badFrame(cut,start.stride);
            s.badFrame(start.data,start.stride-1);
            s.badFrame(start.data,4*W-4);
            for(Frame missing:new Frame[]{home,covered,unknown,flipped}){
                s.read(missing,true,BoardReader.MISSING);
                s.read(start,true,BoardReader.MISSING); // avoid full searches on every frame
                s.now+=200;
            }
            s.read(start,true,PracticeProbe.MOVING);
            BoardReader.Reading warm=s.confirm(start,OPEN,364);
            s.read(arrow,false,PracticeProbe.SAME);
            s.reader.restart();
            s.read(arrow,false,PracticeProbe.MOVING);
            s.expect(arrow,OPEN,364,false);

            // A failed full search must not discard the last working probe.
            for(Frame missing:new Frame[]{covered,home}){
                s.lost(missing);
                BoardReader.Reading retry=s.read(missing,true,PracticeProbe.NEW);
                check(retry.model==warm.model,"off-board frame replaced the skin");
                s.reader.retry(true);
                s.read(start,true,PracticeProbe.MOVING);
                check(s.confirm(start,OPEN,364).model==warm.model,"unnecessary retraining");
            }

            // The board changes skin, shifts down, flips, then returns at its old height.
            s.lost(cool);
            s.read(cool,true,PracticeProbe.MOVING);
            BoardReader.Reading blue=s.confirm(cool,OPEN,428);
            s.read(flipped,true,PracticeProbe.MOVING);
            check(s.confirm(flipped,FIFTH,428).model==blue.model,"flipping retrained a skin");
            s.reader.retry(false);
            s.expect(flipped,FIFTH,428,false); // the app's own arrow disables marker reading
            s.lost(yellow);
            s.read(yellow,true,PracticeProbe.MOVING);
            s.confirm(yellow,FIFTH,364);
            s.read(unknown,true,PracticeProbe.MOVING);
            s.confirm(unknown,UNMARKED,364);
            s.reader.close();

            // Reopen with the previous skin first. A new skin cannot be trained on ply five.
            Vision.Model a=Vision.Model.load(warm.model.save()),b=Vision.Model.load(blue.model.save());
            s=new BoardReaderTest(jj,new Vision.Grid(52.000004f,368,667,1060),a);
            s.read(edge,true,PracticeProbe.MOVING);
            BoardReader.Reading corner=s.read(edge,true,PracticeProbe.NEW);
            check(new StringBuilder(UNMARKED).reverse().toString().equals(new String(corner.scan.board)),
                    "zoomed grid position");
            check(corner.mark!=null&&corner.mark.from==8&&corner.mark.to==7&&
                  corner.mark.valid(UNMARKED.toCharArray(),false)&&!corner.mark.red,
                    "zoomed grid lost the previous move");
            s.reader.close();
            s=new BoardReaderTest(jj,warm.grid,a,b);
            s.lost(flipped);
            s.read(flipped,true,PracticeProbe.MOVING);
            check(s.confirm(flipped,FIFTH,428).model==b,"failed to recover stored second skin");
            // An explicit request should search immediately, without requiring two misses.
            s.reader.relocate();
            s.read(yellow,true,PracticeProbe.MOVING);
            s.confirm(yellow,FIFTH,364);
            // A long animation may never yield a stable scan to report as lost.
            for(int i=0;i<7;i++)s.read(i%2==0?covered:home,true,PracticeProbe.MOVING);
            s.read(flipped,true,PracticeProbe.MOVING);
            s.confirm(flipped,FIFTH,428);
            s.reader.close();
        }
        System.out.println("BoardReaderTest: "+checks+" checks for padded RGBA, cold start, recovery, skins and last moves");
    }
}
