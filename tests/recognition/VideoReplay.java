package cn.yiju.xiangqi;

import javax.imageio.ImageIO;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Desktop-only replay of externally supplied recordings. Zero-based source frames, screen order. */
public final class VideoReplay {
    private final Path dir;
    private final Vision.Model jj;
    private Vision.Model wood,ivory;
    private static final String LOW=".rbakabn./........./.cn....c./p...p.p.p/..pr...../..P...P../P...P...P/N...C.N../..C....../.RBAKABR.".replace("/","");
    private static final String JJ="....kab../.R..a..../....b..../..r.p..N./........p/........./...nP...P/...C....B/....A..../c..AK..c.".replace("/","");
    private static final String GREEN="rnbakab.r/........./.c....nc./p.p.p...p/......p../........./P.P.P.P.P/....C.NC./........./RNBAKAB.R".replace("/","");
    private static final String BROWN="...akc.NC/....a..../........./........./.....P.../........./........./........./........./....K....".replace("/","");

    private VideoReplay(Path dir)throws Exception{
        this.dir=dir;
        var ref=ImageIO.read(dir.resolve("opening.jpg").toFile());
        int w=ref.getWidth(),h=ref.getHeight();
        jj=AutoBoard.learn(ref.getRGB(0,0,w,h,null,0,w),w,h,true).model;
    }

    private static String move(String b,int from,int to){
        char[] a=b.toCharArray();
        if(a.length!=90||a[from]=='.')throw new AssertionError("Invalid position");
        a[to]=a[from];a[from]='.';
        return new String(a);
    }
    private static String flip(String b){return new StringBuilder(b).reverse().toString();}
    private static Map<Integer,String> annotations(String name,boolean flipped)throws IOException{
        Map<Integer,String> keys=new LinkedHashMap<>();
        String b=flipped?flip(Vision.START):Vision.START;
        for(String line:Files.readAllLines(Path.of("tests/recognition",name+".txt"))){
            if(line.isBlank()||line.startsWith("#"))continue;
            int[] v=Arrays.stream(line.split("\\s+")).mapToInt(Integer::parseInt).toArray();
            if(v[0]!=keys.size())throw new AssertionError(line);
            if(v[0]>0){
                int from=v[3]*9+v[2],to=v[5]*9+v[4];
                if(!Engine.legal((flipped?flip(b):b).toCharArray(),v[0]%2==1,
                        flipped?89-from:from,flipped?89-to:to))throw new AssertionError(line);
                b=move(b,from,to);
            }
            keys.put(v[1],b);
        }
        return keys;
    }

    interface Callback { void accept(int n,int[] rgb); }
    private void frames(String name,int w,int h,int total,Callback callback)throws Exception{
        Process process=new ProcessBuilder("ffmpeg","-nostdin","-loglevel","error","-i",
            dir.resolve(name).toString(),"-vf",w==540?"scale=540:-2":"null","-fps_mode","passthrough",
            "-pix_fmt","rgba","-f","rawvideo","pipe:1").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        int[] rgb=new int[w*h];
        byte[] rgba=new byte[4*w*h];
        try(InputStream input=process.getInputStream()){
            for(int frame=0;frame<total;frame++){
                if(input.readNBytes(rgba,0,rgba.length)!=rgba.length)throw new EOFException(name+" "+frame);
                for(int i=0,j=0;i<rgb.length;i++,j+=4)
                    rgb[i]=(rgba[j]&255)<<16|(rgba[j+1]&255)<<8|(rgba[j+2]&255);
                callback.accept(frame,rgb);
            }
            if(input.read()!=-1||process.waitFor()!=0)throw new IOException("Unexpected video length "+name);
        }finally{process.destroy();}
    }
    private static String certain(Vision.Scan s){
        for(boolean unsure:s.unsure)if(unsure)return null;
        return new String(s.board);
    }
    private static String diff(Vision.Scan s,String expected){
        StringBuilder info=new StringBuilder();
        for(int i=0;i<90;i++)if(s.unsure[i]||s.board[i]!=expected.charAt(i))
            info.append(" ").append(i).append(s.unsure[i]?"?":"!").append(s.board[i]);
        return info.toString();
    }

    // Scan every frame at the automatically acquired initial grid. No tracking
    // or move inference here. Compare independent labels at their exact PTS.
    private void movie(String name,int w,int h,int total,Map<Integer,String> keys)throws Exception{
        boolean isJJ=keys==null;
        List<String> positions=isJJ?List.of(JJ):new ArrayList<>(keys.values());
        class Replay implements Callback{
            Vision.Grid grid;
            Vision.Model model;
            int hit,wrong,uncertain,after=-1,lifted,raisedCorrect,foreign,selected;
            Set<Integer> seen=new TreeSet<>();
            public void accept(int n,int[] p){
                if(n==0){
                    if(isJJ){
                        model=jj;
                        grid=AutoBoard.relocate(p,w,h,model,true);
                    }else{
                        AutoBoard b=AutoBoard.learn(p,w,h,false);
                    if(b!=null){
                        model=b.model;grid=b.grid;
                        if(h==960)wood=model;else ivory=model;
                    }
                    }
                }
                if(grid==null)return;
                Vision.Scan scan=Vision.read(p,w,h,grid,model,isJJ);
                String actual=certain(scan);
                int index=actual==null?-1:positions.indexOf(actual);
                if(index>=0)seen.add(index);
                if(actual!=null&&index<0){
                    if(foreign++<3)System.out.println(name+" off-sequence "+n+" "+actual);
                }
                String expected=isJJ?JJ:keys.get(n);
                if(expected!=null){
                    if(expected.equals(actual))hit++;
                    else{
                        if(actual==null)uncertain++;else wrong++;
                        if(!isJJ||wrong+uncertain<=2)System.out.println(name+" frame "+n+diff(scan,expected));
                    }
                }
                if(isJJ&&(n<=66||n>=132&&n<=524||n>=559)){
                    lifted++;
                    if(scan.board[10]=='R'&&!scan.unsure[10])raisedCorrect++;
                }
                if(after<0&&(isJJ?n>=696:w==540&&h==1172&&n>=888)&&index==positions.size()-1)after=n;
                if(h==960&&(n==27||n==708)){
                    String before=positions.get(n==27?0:6);
                    if(before.equals(actual))selected++;
                    System.out.println(name+" lifted "+n+" exact="+before.equals(actual)+diff(scan,before));
                }
            }
        }
        Replay r=new Replay();
        frames(name+".mp4",w,h,total,r);
        System.out.printf("%s frames=%d grid=%s exact=%d/%d uncertain=%d wrong=%d seen=%d/%d off-sequence=%d after=%d raisedRook=%d/%d%n",
            name,total,r.grid!=null,r.hit,isJJ?total:keys.size(),r.uncertain,r.wrong,r.seen.size(),positions.size(),r.foreign,r.after,r.raisedCorrect,r.lifted);
        assert r.grid!=null&&r.wrong==0:name;
        if(isJJ)assert r.raisedCorrect==689&&r.foreign==0&&r.after==696;
        else if(h==960)assert r.selected==2&&r.hit==8;
        else assert r.hit>=53&&r.after==888;
    }
    // Independent cold relocation for every labeled image, including high lifts.
    private void animation(String name,int w,int total,int[] labels,String initial,int[][] moves,
                           Vision.Model sample,int minimum)throws Exception{
        int[] counts=new int[3];
        boolean isJJ=sample==jj;
        frames(name+".gif",w,400,total,(n,p)->{
            if(Arrays.binarySearch(labels,n)<0)return;
            String b=initial;
            for(int[] m:moves)if(n>=m[0])b=move(b,m[1],m[2]);
            Vision.Grid grid=AutoBoard.relocate(p,w,400,sample,isJJ);
            if(grid==null){counts[1]++;System.out.println(name+" deferred "+n);return;}
            Vision.Scan scan=Vision.read(p,w,400,grid,sample,isJJ);
            if(b.equals(certain(scan)))counts[0]++;
            else{counts[2]++;System.out.println(name+" frame "+n+diff(scan,b));}
        });
        System.out.printf("%s exact=%d/%d missed=%d wrong=%d%n",name,counts[0],labels.length,counts[1],counts[2]);
        assert counts[0]>=minimum&&counts[2]==0:name;
    }
    public static void main(String[] args)throws Exception{
        VideoReplay test=new VideoReplay(Path.of(args[0]));
        test.animation("xm1718610304943_3",249,37,new int[]{0,1,2,3,5,8,12,14,18,20,22,23,24,27,28},GREEN,
                new int[][]{{8,56,47},{18,19,22},{27,82,65}},test.jj,15);
        test.animation("xm1752731536059_3",245,36,new int[]{2,3,4,5,6,7,8,17,18,19,21,22,23,24,25,34,35},BROWN,
                new int[][]{{17,7,14},{34,5,41}},test.jj,15);
        test.animation("j0-1",186,33,new int[]{0},move(Vision.START,60,51),new int[0][],test.jj,1);
        test.animation("j0-2",186,41,new int[]{0},
                "r.bakab.r/........./.c....nc./p...p.p.p/..P....../......P../P...n...P/..C.C..../........./RNBAKABNR".replace("/",""),
                new int[0][],test.jj,1);
        test.movie("jj-play",324,720,788,null);
        test.movie("wood",540,960,727,annotations("wood",false));
        test.movie("rookie",540,1172,904,annotations("rookie58",true));
        test.animation("t5-1",200,41,new int[]{0},
                ".Rbakabn./........./.......cr/p...p.p.p/..p....../......P../P.P.P...P/C.N...NC./........./..BAKAB.R".replace("/",""),
                new int[0][],test.wood,1);
        test.animation("t5-3",200,41,new int[]{0},move(move(move(Vision.START,60,51),29,38),82,65),
                new int[0][],test.ivory,1);
        test.animation("t6-5",181,30,new int[]{0,1,5,9,10,17,18,23,24},LOW,
                new int[][]{{5,39,41},{17,82,28},{23,41,68}},test.wood,7);
    }
}
