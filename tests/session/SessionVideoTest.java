package cn.yiju.xiangqi;

import android.content.Context;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.os.Handler;
import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.Base64;
import javax.imageio.ImageIO;

/** Optional 25 fps JJ replay. No video pixels, grid or skin are embedded in the test. */
public final class SessionVideoTest implements PracticeSession.Listener {
    private static final int W=324,H=720,OVERLAY=17,RESTORED=696,END=788;
    private static final String POSITION=("....kab../.R..a..../....b..../..r.p..N./........p/"+
            "........./...nP...P/...C....B/....A..../c..AK..c.").replace("/","");
    private int frame,requests,steady,misses,undecided,wrong;
    private int first=-1,returned=-1;
    private Match visible;
    public boolean away(){return false;}
    public boolean dragging(){return false;}
    public boolean hasArrow(){return false;}
    public void refresh(){requests++;}
    public void moving(){visible=null;}
    public void lost(String why){misses++;visible=null;}
    public void uncertain(boolean bottom){undecided++;visible=null;}
    public void pause(String why){throw new AssertionError(why);}
    public void steady(Match m){
        if(!POSITION.equals(new String(m.board))||!m.bottom||!m.red){
            if(wrong++==0)System.err.println("First mismatch at "+frame+": "+new String(m.board)+
                    ", red below="+m.bottom+", red to move="+m.red);
        }else{
            steady++;
            if(first<0)first=frame;
            if(frame>=RESTORED&&returned<0)returned=frame;
        }
        visible=m;
    }
    private void replay(File sample,int phase)throws Exception{
        BufferedImage opening=ImageIO.read(sample);
        int w=opening.getWidth(),h=opening.getHeight();
        AutoBoard board=AutoBoard.learn(opening.getRGB(0,0,w,h,null,0,w),w,h,true);
        assert board!=null:"unable to learn JJ opening";
        Context ctx=new Context();
        Match.Setup.select(ctx,true);
        Match.Setup setup=new Match.Setup(ctx);
        // Seed only the learned faces. The location in the video is unknown.
        setup.prefs.edit().putString("sample",Base64.getEncoder().encodeToString(board.model.save())).apply();
        VirtualDisplay display=new VirtualDisplay();
        PracticeSession session=new PracticeSession(display,W,H,setup,this);
        DataInputStream video=new DataInputStream(System.in);
        byte[] pixels=new byte[4*W*H];
        Image image=new Image(ByteBuffer.wrap(pixels),W*4);
        int overlayVisible=0;
        for(frame=0;frame<END;frame++){
            video.readFully(pixels);
            Handler.advanceTo(Math.max(0,frame-phase)*40L);
            if(display.reader!=null)display.reader.send(image);
            Handler.flush();
            if(frame>=OVERLAY&&frame<RESTORED&&visible!=null)overlayVisible++;
        }
        assert video.read()==-1:"unrecognized JJ clip length";
        session.close();Handler.flush();
        System.out.println("JJ 25fps start+"+phase+": "+END+" frames, "+requests+" requests, first stable="+first+
                ", visible during overlay="+overlayVisible+"/"+(RESTORED-OVERLAY)+
                ", first stable after overlay="+returned+", confirmed="+steady+", lost="+misses+
                ", undecided="+undecided+", wrong="+wrong);
        assert wrong==0:"unexpected board, orientation or turn";
        assert first>=0&&first<OVERLAY:"failed to read selected rook";
        assert returned>=RESTORED&&returned<=RESTORED+6&&visible!=null:"slow overlay recovery";
        assert overlayVisible<=5:"old result stayed visible over the warning";
    }
    public static void main(String[] args)throws Exception{
        new SessionVideoTest().replay(new File(args[0]),Integer.parseInt(args[1]));
    }
}
