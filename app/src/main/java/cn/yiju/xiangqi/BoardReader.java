package cn.yiju.xiangqi;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;

/** Vision thread only. Use the small probe on the hot path, and a bounded full-frame
 * location pass after losing the board. A discovered template stays provisional until
 * the session validates a second frame and decides that it can be persisted. */
final class BoardReader {
    static final int MISSING=4;
    static final class Reading {
        final int state;
        final Vision.Scan scan;
        final LastMove mark;
        final Vision.Grid grid;
        final Vision.Model model;
        Reading(int state,Vision.Scan scan,LastMove mark,Vision.Grid grid,Vision.Model model){
            this.state=state;this.scan=scan;this.mark=mark;this.grid=grid;this.model=model;
        }
        Reading(int state){this(state,null,null,null,null);}
    }
    private final int w,h;
    private final boolean jj;
    private final ArrayList<Vision.Model> skins=new ArrayList<>();
    private Vision.Grid grid,anchor;
    private Vision.Model anchorSkin;
    private Vision.Model model;
    private PracticeProbe probe;
    private int failures,attempts,movingFrames;
    private boolean triedReturn,freshFirst;
    private long lastFind=-1000,motionSince=-1,lastDecode=-1;
    private int[] scratch;
    private LastMove mark;
    BoardReader(int w,int h,boolean jj,Vision.Grid saved,Vision.Model[] known){
        this.w=w;this.h=h;this.jj=jj;
        skins.addAll(Arrays.asList(known));
        if(saved!=null&&!skins.isEmpty()){
            try{use(saved,skins.get(0));anchor=saved;anchorSkin=skins.get(0);}catch(IllegalArgumentException ignored){}
        }
    }
    private void use(Vision.Grid g,Vision.Model sample){
        PracticeProbe next=new PracticeProbe(w,h,g,jj);
        if(probe!=null)probe.close();
        probe=next;grid=g;model=sample;failures=movingFrames=0;motionSince=-1;
    }
    void verified(Vision.Model sample){verified(grid,sample);}
    void verified(Vision.Grid fixed,Vision.Model sample){
        failures=attempts=0;triedReturn=freshFirst=false;
        if(sample!=null){
            anchor=fixed;anchorSkin=sample;
            if(skins.isEmpty()||skins.get(0)!=sample)Vision.Model.remember(skins,sample);
        }
    }
    void retry(boolean lost){
        if(probe!=null)probe.retry();
        failures=lost?failures+1:0;
    }
    void restart(){motionSince=-1;movingFrames=0;if(probe!=null)probe.restart();}
    void recover(){
        // Long motion or a doubtful square: try a fresh full search before
        // decoding again, without throwing away a previously useful probe.
        if(probe!=null)probe.retry();
        failures=2;lastFind=-1000;motionSince=-1;triedReturn=false;
        freshFirst=(attempts&1)==0;
    }
    void relocate(){
        // A manual rescan must not keep reading from a bad calibrated rectangle.
        // Keep anchor/anchorSkin separate from a failed provisional probe.
        // Even a manually calibrated midgame can be read without finding lines.
        if(probe!=null)probe.close();
        probe=null;grid=null;model=null;mark=null;
        attempts=failures=movingFrames=0;triedReturn=false;freshFirst=true;
        motionSince=lastDecode=-1;lastFind=-1000;
    }
    private boolean learn(AutoBoard.Finder finder,boolean middleFirst){
        AutoBoard learned=middleFirst?finder.midgame():finder.learn();
        if(learned==null)learned=middleFirst?finder.learn():finder.midgame();
        if(learned==null)return false;
        use(learned.grid,learned.model);
        return true;
    }
    private boolean find(ByteBuffer input,int stride,long now,boolean returning){
        if(!returning&&now-lastFind<550)return false;
        lastFind=now;
        if(scratch==null)scratch=new int[w*h];
        try{
            IntBuffer pixels=input.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            for(int j=0;j<h;j++){
                pixels.position(j*(stride/4));pixels.get(scratch,j*w,w);
            }
            for(int i=0;i<scratch.length;i++){
                int bgr=scratch[i];
                scratch[i]=(bgr&255)<<16|(bgr&0xff00)|(bgr>>>16&255);
            }
            AutoBoard.Finder finder=new AutoBoard.Finder(scratch,w,h,jj);
            // Count complete searches, not calls to read(). A tentative match
            // can repeatedly fail the second decode; only verified() resets us.
            int pass=attempts++;
            boolean fresh=(!returning||freshFirst)&&(pass&1)==(freshFirst?0:1);
            // Try the exact last validated geometry first. Alternate strategies
            // on subsequent failures so a bad tentative match cannot starve them.
            if(pass==0&&anchor!=null&&anchorSkin!=null){
                Vision.Grid g=finder.recover(anchor,anchorSkin,0);
                if(g!=null){use(g,anchorSkin);return true;}
            }
            if(fresh&&pass!=0&&learn(finder,true))return true;
            for(int i=0;i<skins.size();i++){
                Vision.Model known=skins.get((i+(returning?0:pass/2))%skins.size());
                Vision.Grid located=null;
                if(anchor!=null&&(pass!=0||known!=anchorSkin)){
                    located=finder.recover(anchor,known,i==0?pass:0);
                }
                if(located==null)located=finder.relocate(known);
                if(located!=null){use(located,known);return true;}
            }
            if(anchor!=null&&(pass==0||pass%3==2)){
                AutoBoard local=finder.anchored(anchor);
                if(local!=null){use(local.grid,local.model);return true;}
            }
            return (!fresh||pass==0)&&learn(finder,anchor!=null||pass!=0);
        }finally{Arrays.fill(scratch,0);}
    }
    Reading read(ByteBuffer input,int stride,long now,boolean allowMarks){
        return read(input,stride,now,allowMarks,false);
    }
    Reading read(ByteBuffer input,int stride,long now,boolean allowMarks,boolean rapid){
        if(stride%4!=0||stride<4*w||input.remaining()<(h-1)*stride+4*w)
            throw new IllegalArgumentException("画面尺寸不符");
        if(probe==null){
            if(!find(input,stride,now,false))return new Reading(MISSING);
        }else if((failures>=2||movingFrames>=2&&motionSince>=0&&now-motionSince>=1200)&&now-lastFind>=550){
            // Even when a full search misses, keep trying the last known grid.
            motionSince=-1;
            find(input,stride,now,false);
        }
        try{
            // A low-contrast change can affect too few central pixels to trip
            // the fast probe. Periodically check the grid even on a quiet board.
            if(lastDecode>=0&&now-lastDecode>=2200)probe.retry();
            // Last-move rings can pulse on two or more cells indefinitely.
            // Once motion persists, decode small changes in full just like
            // rapid play. RECHECK still requires a second matching board.
            boolean animated=motionSince>=0&&now-motionSince>=240;
            int state=probe.observe(input,stride,rapid||animated);
            // A search just before switching back may have seen the home
            // screen. Allow one early search per loss, only on a scene cut.
            // A failed search leaves the previous probe intact.
            if(failures>=2&&!triedReturn&&probe.sceneChanged()&&now>lastFind){
                triedReturn=true;
                if(find(input,stride,now,true))state=probe.observe(input,stride,rapid);
            }
            if(state==PracticeProbe.MOVING){
                // The first sample of every new probe is always MOVING. On a
                // slow phone the lookup itself can exceed the motion deadline;
                // never replace that probe before it has seen a second frame.
                movingFrames++;
                if(motionSince<0)motionSince=now;
            }else if(state==PracticeProbe.RECHECK){
                movingFrames=0;
            }else{movingFrames=0;motionSince=-1;}
            if(state!=PracticeProbe.NEW&&state!=PracticeProbe.RECHECK)return new Reading(state);
            mark=null;
            Vision.Scan scan=probe.read(model,(p,cw,ch,g,s)->{
                ColdBoard.resolve(p,cw,ch,g,jj,s);
                if(allowMarks)mark=LastMove.read(p,cw,ch,g,s.board,jj);
            });
            lastDecode=now;
            return new Reading(state,scan,mark,grid,model);
        }finally{probe.releaseFrame();}
    }
    void close(){
        if(probe!=null)probe.close();
        probe=null;scratch=null;mark=null;skins.clear();
    }
}
