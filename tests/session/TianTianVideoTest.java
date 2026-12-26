package cn.yiju.xiangqi;

import android.content.Context;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.os.Handler;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Optional TT session test. An accelerated replay can skip positions between samples. */
public final class TianTianVideoTest implements PracticeSession.Listener {
    private final boolean flipped;
    private final List<String> boards=new ArrayList<>();
    private final List<Integer> keys=new ArrayList<>();
    private final Set<Integer> seen=new TreeSet<>();
    private int requests,wrong,unknown,frame,last=-1,confirmations,clear=-1;

    TianTianVideoTest(boolean flipped)throws IOException{
        this.flipped=flipped;
        String path="tests/recognition/"+(flipped?"rookie58":"wood")+".txt";
        char[] b=Vision.START.toCharArray();
        try(BufferedReader lines=new BufferedReader(new FileReader(path))){
            for(String s;(s=lines.readLine())!=null;){
                if(s.startsWith("#")||s.trim().isEmpty())continue;
                int[] v=Arrays.stream(s.split("\\s+")).mapToInt(Integer::parseInt).toArray();
                if(v[0]!=0){
                    int from=v[3]*9+v[2],to=v[5]*9+v[4];
                    if(flipped){from=89-from;to=89-to;}
                    assert Engine.legal(b,v[0]%2==1,from,to);
                    b[to]=b[from];b[from]='.';
                }
                boards.add(new String(b));keys.add(v[1]);
            }
        }
    }
    public boolean away(){return false;}
    public boolean dragging(){return false;}
    public boolean hasArrow(){return false;}
    public void refresh(){requests++;}
    public void moving(){}
    public void lost(String why){}
    public void uncertain(boolean bottom){unknown++;}
    public void pause(String why){throw new AssertionError(why);}
    public void steady(Match m){
        int i=boards.indexOf(new String(m.board));
        if(i<0||i<last||m.bottom==flipped||m.red!=(i%2==0)
                ||i>0&&frame<keys.get(i-1)||i+1<keys.size()&&frame>=keys.get(i+1)){
            if(wrong++<3)System.out.println("Unexpected at frame "+frame+" ply="+i+
                    " previous="+last+" red="+m.red+" board="+new String(m.board));
            return;
        }
        if(flipped&&frame>=888&&clear<0&&i==58)clear=frame;
        last=i;seen.add(i);confirmations++;
    }
    private void play(int phase)throws Exception{
        int w=540,h=flipped?1172:960,total=flipped?904:727;
        VirtualDisplay display=new VirtualDisplay();
        PracticeSession session=new PracticeSession(display,w,h,new Match.Setup(new Context()),this);
        DataInputStream video=new DataInputStream(System.in);
        byte[] pixels=new byte[4*w*h];
        Image image=new Image(ByteBuffer.wrap(pixels),w*4);
        for(frame=0;frame<total;frame++){
            video.readFully(pixels);
            Handler.advanceTo(Math.max(0,frame-phase)*40L);
            if(display.reader!=null)display.reader.send(image);
            Handler.flush();
        }
        assert video.read()==-1:"unexpected video size";
        session.close();Handler.flush();
        List<Integer> missing=new ArrayList<>();
        for(int i=0;i<boards.size();i++)if(!seen.contains(i))missing.add(i);
        System.out.println((flipped?"rookie":"wood")+" 25fps start+"+phase+" requests="+requests+" confirmed="+confirmations+
                " distinct="+seen.size()+"/"+boards.size()+" after overlay="+clear+
                " unknown="+unknown+" wrong="+wrong+" missing="+missing+" plies="+seen);
        assert wrong==0&&seen.contains(0):"missing start, wrong board, seat or turn";
        assert seen.size()>=(flipped?54:7):"dropped too many positions";
        if(flipped){
            assert seen.containsAll(Arrays.asList(7,9,38,39,40,41,42,43,44,53,54)):"lost a rapid exchange";
            assert clear>=888&&clear<=895:"failed to recover from notice";
        }
    }
    public static void main(String[] args)throws Exception{
        new TianTianVideoTest("rookie".equals(args[0])).play(Integer.parseInt(args[1]));
    }
}
