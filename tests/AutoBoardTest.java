package cn.yiju.xiangqi;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** Independent learning and recovery tests. Optional argument is the JJ sample folder. */
public final class AutoBoardTest {
    private static int checks;
    private static void check(boolean value,String why){
        checks++;
        if(!value)throw new AssertionError(why);
    }
    private static final String START=Vision.START;
    private static final class Frame {
        final int[] pixels;
        final int w,h;
        Frame(BufferedImage img){
            w=img.getWidth();h=img.getHeight();
            pixels=img.getRGB(0,0,w,h,null,0,w);
        }
        Frame(String name)throws Exception{this(ImageIO.read(new File(name)));}
        AutoBoard learn(boolean jj){return AutoBoard.learn(pixels,w,h,jj);}
        Vision.Grid recover(Vision.Model m){return AutoBoard.relocate(pixels,w,h,m,true);}
    }
    private static String oriented(String canonical,boolean bottom){
        return bottom?canonical:new StringBuilder(canonical).reverse().toString();
    }
    private static Vision.Model expect(Frame f,boolean jj,boolean bottom,String position,String name){
        AutoBoard a=f.learn(jj);
        check(a!=null,name+": no automatic calibration");
        check(a.bottom==bottom,name+": wrong side at bottom");
        check(a.red==position.equals(START),name+": wrong turn");
        check(oriented(position,bottom).equals(new String(a.scan.board)),name+": wrong pieces");
        for(boolean u:a.scan.unsure)check(!u,name+": uncertain training piece");
        return Vision.Model.load(a.model.save());
    }
    private static String move(int src,int dst){
        char[] b=START.toCharArray();b[dst]=b[src];b[src]='.';return new String(b);
    }
    // A second, unrelated skin with narrow symbols and optional light or dark background.
    private static Frame draw(String canonical,boolean bottom,int step,int y0,int theme,int popup){
        int w=step*10,h=step*18;
        BufferedImage image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x12534e));g.fillRect(0,0,w,h);
        g.translate(step,y0);
        g.setColor(new Color(theme==0?0xf9d7a9:0x334450));
        g.fillRect(-step/2,-step/2,step*9,step*10);
        g.setColor(new Color(theme==0?0x966741:0x8fc4c9));
        g.setStroke(new BasicStroke(step*.022f));
        for(int j=0;j<10;j++)g.drawLine(0,j*step,8*step,j*step);
        for(int i=0;i<9;i++){
            g.drawLine(i*step,0,i*step,4*step);
            g.drawLine(i*step,5*step,i*step,9*step);
        }
        for(int rank:new int[]{0,7}){
            g.drawLine(3*step,rank*step,5*step,(rank+2)*step);
            g.drawLine(5*step,rank*step,3*step,(rank+2)*step);
        }
        g.setFont(new Font(Font.SERIF,Font.BOLD,Math.round(step*.59f)));
        String board=oriented(canonical,bottom);
        for(int i=0;i<90;i++){
            char piece=board.charAt(i);
            if(piece=='.')continue;
            int x=i%9*step,y=i/9*step,r=Math.round(step*.44f);
            g.setColor(new Color(theme==0?0xffe9ba:0xe9f2f6));g.fillOval(x-r,y-r,r*2,r*2);
            boolean red=Character.isUpperCase(piece);
            g.setColor(new Color(theme==2?0x303030:(red?0xa62b2b:theme==0?0x212830:0x1a4668)));
            g.drawOval(x-r,y-r,r*2,r*2);
            String text=String.valueOf(Character.toUpperCase(piece));
            g.drawString(text,x-g.getFontMetrics().stringWidth(text)/2,y+step/5);
        }
        g.setColor(Color.WHITE);
        if(popup==1)g.fillRect(step,2*step,6*step,5*step);
        if(popup==2)g.fillRect(step,3*step+step/2,6*step,2*step);
        if(popup==3){
            String before=oriented(START,bottom);
            for(int k=0;k<90;k++)if(before.charAt(k)!=board.charAt(k)){
                int x=k%9*step,y=k/9*step;
                if(board.charAt(k)=='.'){
                    int r=Math.round(step*.08f);
                    g.fillOval(x-r,y-r,r*2,r*2);
                    r=Math.round(step*.2f);
                    g.drawOval(x-r,y-r,r*2,r*2);
                }else{
                    int r=Math.round(step*.46f);
                    g.setStroke(new BasicStroke(step*.04f));
                    g.drawOval(x-r,y-r,r*2,r*2);
                }
            }
        }
        g.dispose();
        return new Frame(image);
    }

    private static void fixtures()throws Exception{
        String redCannon=move(70,67);
        Vision.Model old=expect(new Frame("tests/follow/expand.png"),false,true,START,"red");
        expect(new Frame("tests/follow/blackwait.png"),true,false,START,"black");
        expect(new Frame("tests/follow/reopen.png"),true,false,redCannon,"black first turn");
        expect(new Frame("tests/v05/waitFinal.png"),false,true,redCannon,"white screen padding");
        for(String path:new String[]{"v05/webFinal","v05/webHome","v05/homeFinal","live/edit","live/preview",
                                        "follow/grid","v05/latestMate","v05/missed","v05/opening2"}){
            Frame f=new Frame("tests/"+path+".png");
            check(f.learn(true)==null,path+": unexpected sample");
        }
        for(String path:new String[]{"v05/homeFinal","live/edit","v05/webFinal","v05/studyDone","v05/alternateStudy"})
            check(new Frame("tests/"+path+".png").recover(old)==null,path+": false recovery");
        for(String path:new String[]{"v05/latestMate","follow/blackresult","v05/opening3","v05/liftFinal"})
            check(new Frame("tests/"+path+".png").recover(old)!=null,path+": expected recovery");
        check(AutoBoard.learn(null,220,360,true)==null,"null frame");
        check(AutoBoard.learn(new int[120],220,360,false)==null,"truncated frame");
        Frame blank=draw(START,true,48,120,0,0);
        Arrays.fill(blank.pixels,0xff010101);
        check(blank.learn(true)==null&&blank.recover(old)==null,"black screen");
        Vision.Model base=expect(draw(START,true,48,120,0,0),false,true,START,"popup baseline");
        Frame changed=draw(START,false,48,120,0,0);
        AutoBoard.Finder finder=new AutoBoard.Finder(changed.pixels,changed.w,changed.h,true);
        check(finder.relocate(old)==null,"different skin must not reuse old template");
        check(finder.relocate(base)!=null,"matching backup template");
        AutoBoard fresh=finder.learn();
        check(fresh!=null&&!fresh.bottom&&fresh.red,"learn after old skin mismatch");
        for(int i=1;i<=2;i++){
            Frame covered=draw(START,true,48,120,0,i);
            check(covered.learn(false)==null,"popup "+i);
            check(covered.recover(base)==null,"popup with known skin "+i);
        }
        Frame mono=draw(START,true,48,120,2,0);
        check(mono.learn(false)==null&&mono.recover(base)==null,"no colour evidence");
        for(boolean bottom:new boolean[]{false,true})for(int theme=0;theme<=1;theme++){
            String marked=move(56,47);
            expect(draw(marked,bottom,72,180,theme,3),false,bottom,marked,"white dot and halo "+bottom+" "+theme);
        }
    }
    private static void skins(){
        for(int theme=0;theme<2;theme++){
            Frame open=draw(START,true,60,150,theme,0);
            Frame shifted=draw(START,false,42,210,theme,0);
            Vision.Model model=expect(open,false,true,START,"skin "+theme);
            Vision.Model other=expect(shifted,true,false,START,"flipped "+theme);
            check(shifted.recover(model)!=null,"shifted "+theme);
            check(open.recover(other)!=null,"rescaled "+theme);
        }
        char[] b=START.toCharArray();
        int n=0;
        for(int i=0;i<90;i++)for(int j=0;j<90;j++){
            if(!Engine.legal(b,true,i,j))continue;
            int theme=n%2;
            boolean bottom=(n%4)<2;
            String board=move(i,j);
            String name="red first move "+i+"-"+j;
            Vision.Model model=expect(draw(board,bottom,46,130,theme,0),true,bottom,board,name);
            check(draw(START,bottom,46,130,theme,0).recover(model)!=null,name+": failed to restore opening");
            n++;
        }
        check(n==44,"first move count");
    }
    public static void main(String[] args)throws Exception{
        fixtures();
        skins();
        if(args.length>0){
            String dir=args[0]+"/";
            Vision.Model model=expect(new Frame(dir+"opening.jpg"),true,true,START,"JJ");
            check(new Frame("tests/follow/expand.png").recover(model)==null,"JJ model on a different skin");
            for(int i=1;i<=3;i++){
                Frame f=new Frame(dir+"middle"+i+".gif");
                check(f.learn(true)==null,"JJ midgame should not train");
                Vision.Grid g=f.recover(model);
                check(g!=null&&Math.abs(g.x0-30)<4&&Math.abs(g.x1-445)<4&&
                        Math.abs(g.y0-95)<4&&Math.abs(g.y1-549)<4,"JJ grid "+i);
            }
        }
        System.out.println("AutoBoardTest: "+checks+" checks, both sides, 44 first moves, skins, relocalization and rejected frames"+
                (args.length>0?", JJ opening and three midgames":""));
    }
}
