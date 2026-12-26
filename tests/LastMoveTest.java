package cn.yiju.xiangqi;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Arrays;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;

/** Marker recognition and predecessor checks. Optional arguments are a directory
 * of JJ middle1..3.gif, TT 4_lupumoshi.jpg, TT 6375505690429466649016529.jpg
 * and the path to rookie.mp4 (requires ffmpeg).
 * These public examples test the markers on known grids with known occupants.
 */
public final class LastMoveTest {
    private static int checks;
    private static void check(boolean pass,String message){
        if(!pass)throw new AssertionError(message);
        checks++;
    }
    private static char[] moved(char[] before,int from,int to){
        char[] after=before.clone();
        after[to]=after[from];after[from]='.';return after;
    }
    private static char[] reverse(char[] pos){
        return new StringBuilder(new String(pos)).reverse().toString().toCharArray();
    }
    private static int[] pixels(BufferedImage image){
        return image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth());
    }
    private static void expect(BufferedImage im,Vision.Grid g,char[] screen,boolean bottom,boolean jj,
                               int from,int to,String label){
        LastMove m=LastMove.read(pixels(im),im.getWidth(),im.getHeight(),g,screen,jj);
        check(m!=null&&m.from==from&&m.to==to&&m.red==Character.isLowerCase(screen[to]),
                label+" expected "+from+"->"+to+" got "+(m==null?"unknown":m.from+"->"+m.to));
        check(m.valid(bottom?screen:reverse(screen),bottom),label+" failed legal check");
    }
    private static void jj(File dir)throws IOException{
        BufferedImage opening=ImageIO.read(new File(dir,"opening.jpg"));
        AutoBoard calibration=AutoBoard.learn(pixels(opening),opening.getWidth(),opening.getHeight(),true);
        check(calibration!=null&&calibration.bottom,"learn JJ from unannotated opening");
        Vision.Model model=Vision.Model.load(calibration.model.save());
        String[] states={
            "..BAK...R"+"....A...."+"..N.C.NCB"+"P.P...P.P"+".R..P...."+
                    ".c...np.."+"p.p.p...p"+"..n.c...."+"........."+".rbakabr.",
            "..BAK...R"+"....A...."+"..N.C.NC."+"P.P.....P"+".R..P.B.."+
                    ".c...n..."+"p.p.p...p"+"..n.c...."+"........."+".rbakabr.",
            "..BAKR..."+"....A...."+"..N.C.NC."+"P.P....rP"+".R..P.B.."+
                    ".c...n..."+"p.p.p...p"+"..n.c...."+"........."+".rbakab.."};
        Vision.Grid grid=new Vision.Grid(30,95,445,549);
        for(int j=0;j<3;j++){
            ImageReader reader=ImageIO.getImageReadersByFormatName("GIF").next();
            File file=new File(dir,"middle"+(j+1)+".gif");
            try(ImageInputStream in=ImageIO.createImageInputStream(file)){
                reader.setInput(in);
                int n=reader.getNumImages(true),frames=0;
                Vision.Grid located=null;
                for(int k=0;k<n;k++){
                    BufferedImage frame=reader.read(k);
                    char[] screen=states[j].toCharArray();
                    // At 22 the old marker disappears. From 23 to 25 the rook
                    // is in flight. At 26..28 the destination halo is still off.
                    if(j==1&&k>=22&&k<=28){
                        if(k>=26)screen=moved(screen,88,34);
                        check(LastMove.read(pixels(frame),474,639,grid,screen,true)==null,
                                "no marker pair during transition "+k);
                        continue;
                    }
                    int from=new int[]{69,26,8}[j],to=new int[]{50,42,5}[j];
                    if(j==1&&k>=26){from=88;to=34;screen=moved(screen,from,to);}
                    expect(frame,grid,screen,false,true,from,to,"JJ "+j+" frame "+k);
                    // Integrate the open-position learner, midgame locator, classifier and
                    // last-move reader. Ground truth is only used in the assertions below.
                    int[] rgb=pixels(frame);
                    if(located==null)located=AutoBoard.relocate(rgb,474,639,model,true);
                    check(located!=null,"auto-locate JJ "+j);
                    Vision.Scan scan=Vision.read(rgb,474,639,located,model,true);
                    String label="auto JJ "+j+" frame "+k;
                    check(Arrays.equals(screen,scan.board),label+" pieces");
                    for(int cell=0;cell<90;cell++)check(!scan.unsure[cell],label+" uncertain at "+cell);
                    boolean bottom=new String(scan.board).indexOf('k')<27;
                    check(!bottom,label+" orientation");
                    char[] normal=bottom?scan.board:reverse(scan.board);
                    LastMove actual=LastMove.detect(rgb,474,639,located,normal,bottom,true);
                    check(actual!=null&&actual.from==from&&actual.to==to,label+" paired markers");
                    int turn=BoardTurn.infer(normal,BoardTurn.UNKNOWN,BoardTurn.color(actual.red));
                    check(turn==BoardTurn.color(Character.isLowerCase(screen[to])),label+" next side");
                    if(k==0)for(int dx=-2;dx<=2;dx+=2)for(int dy=-2;dy<=2;dy+=2){
                        if(dx==0&&dy==0)continue;
                        Vision.Grid shifted=new Vision.Grid(grid.x0+dx,grid.y0+dy,grid.x1+dx,grid.y1+dy);
                        expect(frame,shifted,screen,false,true,from,to,"JJ "+j+" shifted "+dx+","+dy);
                    }
                    frames++;
                }
                System.out.println(file.getName()+" auto grid, 90 squares, orientation, marker pair and side matched "+frames+" settled frames");
            }finally{reader.dispose();}
        }
    }
    private static void tt(File tt2)throws IOException{
        char[] screen=("r.bakabnr"+"........."+".cn....c."+"p.p.p.p.p"+"........."+
                "..P......"+"P...P.P.P"+"....C..C."+"........."+"RNBAKABNR").toCharArray();
        expect(ImageIO.read(tt2),new Vision.Grid(81,77,997,1108),screen,true,false,56,47,"TT");
    }
    private static void ttAnalysis(File tt1)throws IOException{
        char[] screen=("..bk.P..."+"..P......"+"...N.a..b"+"..n......"+"........."+
                "........."+"........."+"...AB...B"+"..p.A.p.."+"....K....").toCharArray();
        expect(ImageIO.read(tt1),new Vision.Grid(42,85,462,555),screen,true,false,14,5,"TT replay");
    }
    static final class Fixture {
        final int u;
        final BufferedImage image;
        final Graphics2D g;
        final Vision.Grid grid;
        final char[] screen;
        Fixture(int spacing,char[] state){
            screen=state;u=spacing;
            image=new BufferedImage(10*u,11*u,BufferedImage.TYPE_INT_RGB);
            grid=new Vision.Grid(u,u,u*9,u*10);
            g=image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0xf2cd94));g.fillRect(0,0,10*u,11*u);
            g.setColor(new Color(0x735433));
            for(int i=0;i<10;i++)g.drawLine(u,(i+1)*u,9*u,(i+1)*u);
            for(int i=0;i<9;i++)g.drawLine((i+1)*u,u,(i+1)*u,10*u);
            for(int i=0;i<90;i++)if(screen[i]!='.'){
                circle(i,.405,0xffebbc,true);
                circle(i,.38,Character.isUpperCase(screen[i])?0xb8312f:0x26323a,false);
            }
        }
        int x(int i){return (i%9+1)*u;}
        int y(int i){return (i/9+1)*u;}
        void circle(int cell,double radius,int rgb,boolean fill){
            int r=(int)Math.round(radius*u);
            g.setColor(new Color(rgb));
            g.setStroke(new BasicStroke(u*.047f));
            if(fill)g.fillOval(x(cell)-r,y(cell)-r,2*r,2*r);
            else g.drawOval(x(cell)-r,y(cell)-r,2*r,2*r);
        }
        void dot(int source,int color){
            circle(source,.09,color,true);
            circle(source,.20,color,false);
        }
        void frame(int cell,int rgb,boolean fill){
            int radius=Math.round(.45f*u);
            g.setColor(new Color(rgb));
            if(fill){
                g.fillRect(x(cell)-radius,y(cell)-radius,2*radius,2*radius);
                if(screen[cell]!='.')circle(cell,.405,0xffebbc,true);
            }else{
                g.setStroke(new BasicStroke(u*.056f));
                for(int sx=-1;sx<=1;sx+=2)for(int sy=-1;sy<=1;sy+=2){
                    int cx=x(cell)+radius*sx,cy=y(cell)+radius*sy;
                    g.drawLine(cx,cy,cx-sx*u/5,cy);g.drawLine(cx,cy,cx,cy-sy*u/5);
                }
            }
        }
        void pair(int from,int to,int mode){
            if(mode<2){
                int color=mode==0?0xffffff:0x228a70;
                dot(from,color);circle(to,.47,color,false);
            }else{frame(from,0xea3334,mode==3);frame(to,0x228aef,mode==3);}
        }
        LastMove read(boolean bottom){
            return LastMove.detect(pixels(image),image.getWidth(),image.getHeight(),grid,
                                   bottom?screen:reverse(screen),bottom,false);
        }
    }
    static void generated(){
        for(int u:new int[]{36,53,92})for(boolean bottom:new boolean[]{true,false}){
            for(int[] moves:new int[][]{{70,67},{7,24},{64,1}}){
                int f=moves[0],t=moves[1];
                char[] pos=moved(Vision.START.toCharArray(),f,t);
                int from=bottom?f:89-f,to=bottom?t:89-t;
                for(int mode=0;mode<4;mode++){
                    Fixture test=new Fixture(u,bottom?pos:reverse(pos));
                    check(test.read(bottom)==null,"plain board");
                    test.pair(from,to,mode);
                    LastMove m=test.read(bottom);
                    check(m!=null&&m.from==from&&m.to==to&&m.red==Character.isLowerCase(pos[t]),
                            "marker mode "+mode+" "+u+"px bottom="+bottom+" "+from+"->"+to);
                }
            }
        }
        char[] a=moved(Vision.START.toCharArray(),70,67);
        Fixture test=new Fixture(60,a);
        test.dot(70,0xffffff);check(test.read(true)==null,"lone origin");
        test.circle(67,.47,0xffffff,false);test.dot(66,0xffffff);
        check(test.read(true)==null,"two origins");
        test=new Fixture(60,a);
        test.dot(70,0xffffff);test.circle(67,.47,0xffffff,false);test.circle(64,.47,0xffffff,false);
        check(test.read(true)==null,"two destinations");
        test=new Fixture(60,a);
        test.pair(42,67,0);
        check(test.read(true)==null,"impossible diagonal cannon");
        test=new Fixture(60,a);
        test.circle(67,.47,0x007567,false);test.frame(70,0x007567,false);
        check(test.read(true)==null,"own recommendation endpoints");
        test=new Fixture(60,a);
        test.circle(67,.47,0x228a70,false);test.dot(70,0x228a70);test.dot(66,0x228a70);
        check(test.read(true)==null,"multiple legal target dots");
        test=new Fixture(60,a);
        test.pair(70,67,0);
        LastMove m=test.read(true);
        check(m!=null&&!m.valid(a,false),"wrong orientation");
        char[] copy=a.clone();
        check(m.valid(a,true)&&Arrays.equals(a,copy),"never mutate the board");
    }

    // In the two-tone skin every red face is white all the way to its edge.
    // A source alone, a patch of glare, or competing rims must not decide a turn.
    private static void twoTone(){
        for(int u:new int[]{42,57,76})for(boolean bottom:new boolean[]{true,false}){
            char[] board=moved(Vision.START.toCharArray(),7,24);
            Fixture f=new Fixture(u,bottom?board:reverse(board));
            for(int i=0;i<90;i++)if(f.screen[i]!='.')
                f.circle(i,.445,Character.isUpperCase(f.screen[i])?0xf0eee9:0x323439,true);
            int from=bottom?7:82,to=bottom?24:65;
            f.dot(from,0xffffff);
            check(f.read(bottom)==null,"two-tone lone origin");
            int r=Math.round(.48f*u);
            f.g.setColor(Color.WHITE);
            f.g.drawArc(f.x(to)-r,f.y(to)-r,2*r,2*r,102,52);
            check(f.read(bottom)==null,"glare on one side");
            f.circle(to,.48,0xffffff,false);
            LastMove m=f.read(bottom);
            check(m!=null&&m.from==from&&m.to==to&&m.red,"dark horse with white rim");
            f.circle(bottom?1:88,.48,0xffffff,false);
            check(f.read(bottom)==null,"ambiguous dark rims");
            f.g.dispose();
        }
    }

    private static void replay(String file)throws Exception{
        Process video=new ProcessBuilder("ffmpeg","-nostdin","-loglevel","error","-i",file,
                "-vf","select=eq(n\\,0)+eq(n\\,464)+between(n\\,755\\,758),scale=540:-2",
                "-fps_mode","passthrough","-pix_fmt","rgba","-f","rawvideo","pipe:1")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        int w=540,h=1172;
        byte[] rgba=new byte[4*w*h];
        int[] rgb=new int[w*h];
        Vision.Grid g=null;
        try(DataInputStream in=new DataInputStream(video.getInputStream())){
            for(int n:new int[]{0,464,755,756,757,758}){
                in.readFully(rgba);
                for(int i=0,j=0;i<rgb.length;i++,j+=4)
                    rgb[i]=(rgba[j]&255)<<16|(rgba[j+1]&255)<<8|(rgba[j+2]&255);
                if(n==0){
                    g=AutoBoard.learn(rgb,w,h,false).grid;
                }else if(n==464){
                    char[] b=("RNBAK...c/....A..../.....C.../P.P.P...P/...N..P../"+
                            "..p....../p....r.np/....b..Rn/....a..../...ak.b.r").replace("/","").toCharArray();
                    Vision.Grid offset=new Vision.Grid(g.x0+2,g.y0+2,g.x1+2,g.y1+2);
                    LastMove m=LastMove.detect(rgb,w,h,offset,reverse(b),false,false);
                    check(m==null||m.from==68&&m.to==61&&m.red,"white piece confused with the horse");
                }else{
                    char[] b=(".R.A....c/....K..../..N.Brn../P...P...P/........./"+
                            "..P..P.../p.......p/....b..../....a..../...ak.b..").replace("/","").toCharArray();
                    LastMove m=LastMove.detect(rgb,w,h,g,reverse(b),false,false);
                    check(m!=null&&m.from==5&&m.to==23&&m.red,"black rook after check at "+n);
                }
            }
            check(in.read()==-1&&video.waitFor()==0,"unexpected footage");
        }finally{video.destroy();}
    }

    public static void main(String[] args)throws Exception{
        generated();
        twoTone();
        // Android task-return zoom left a good piece match but shifted the
        // corner dot away from the sampled intersection by a few pixels.
        BufferedImage edge=ImageIO.read(new File("tests/v06/edge.png"));
        char[] flipped=reverse(("r.bakabr.........."+"c.n...nc.p...p.pRp"+
                "...........p......"+"P...P.P.P.CN.C.N.."+"..........RBAKAB..").toCharArray());
        expect(edge,new Vision.Grid(52.000004f,368,667,1060),flipped,false,false,8,7,"return animation");
        for(int offX=-4;offX<=4;offX+=2)for(int offY=-4;offY<=4;offY+=2)
            expect(edge,new Vision.Grid(50.7f+offX,365.3f+offY,669.3f+offX,1061.3f+offY),
                    flipped,false,false,8,7,"corner dot "+offX+","+offY);
        char[] board=moved(Vision.START.toCharArray(),70,67);
        expect(ImageIO.read(new File("tests/v05/waitFinal.png")),
                new Vision.Grid(50.7f,365.3f,669.3f,1061.3f),board,true,true,70,67,"simulator");
        if(args.length>0)jj(new File(args[0]));
        if(args.length>1)tt(new File(args[1]));
        if(args.length>2)ttAnalysis(new File(args[2]));
        if(args.length>3)replay(args[3]);
        System.out.println("LastMoveTest "+checks+" checks");
    }
}
