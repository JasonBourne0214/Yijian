package cn.yiju.xiangqi;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/** Offline JVM regression fixture. All graphics below are generated for the test. */
public final class VisionTest {
    private static final String OPEN =
        "rnbakabnr" + "........." + ".c.....c." + "p.p.p.p.p" + "........." +
        "........." + "P.P.P.P.P" + ".C.....C." + "........." + "RNBAKABNR";
    private static void check(boolean condition,String why) {
        if(!condition) throw new AssertionError(why);
    }
    private static final class Screen {
        final int w,h;
        final int[] pixels;
        final Vision.Grid grid;
        Screen(String position,int step,int startY,int lastMove) {
            w=step*9+22; h=step*18; int startX=step/2+11;
            grid=new Vision.Grid(startX,startY,startX+8*step,startY+9*step);
            BufferedImage b=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=b.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0x173835)); g.fillRect(0,0,w,h);
            g.setColor(new Color(0xfffbe2));
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,step/2));
            g.drawString("RED 12:54",w/2,step);
            g.drawString("BLACK 09:27",step,h-step);
            g.setColor(new Color(0xedcca6)); g.fillRect(2,startY-step/2-3,w-4,10*step+6);
            g.translate(startX,startY);
            g.setColor(new Color(0x916c42)); g.setStroke(new BasicStroke(step*.024f));
            for(int i=0;i<10;i++) g.drawLine(0,step*i,step*8,step*i);
            for(int i=0;i<9;i++) {
                g.drawLine(i*step,0,i*step,step*4);
                g.drawLine(i*step,step*5,i*step,step*9);
            }
            for(int pos:new int[]{0,7}) {
                g.drawLine(3*step,pos*step,5*step,(pos+2)*step);
                g.drawLine(5*step,pos*step,3*step,(pos+2)*step);
            }
            Font face=new Font(Font.SERIF, Font.BOLD,(int)(step*.62f));
            g.setFont(face);
            for(int i=0;i<90;i++) {
                char piece=position.charAt(i);
                if(piece=='.') continue;
                int x=i%9*step, y=i/9*step;
                int r=(int)(step*.45f);
                g.setColor(new Color(0xffebbf)); g.fillOval(x-r,y-r,2*r,2*r);
                g.setColor(Character.isUpperCase(piece)?new Color(0xab2030):new Color(0x272523));
                g.drawOval(x-r,y-r,2*r,2*r);
                String t=String.valueOf(Character.toUpperCase(piece));
                g.drawString(t,x-g.getFontMetrics().stringWidth(t)/2,y+(int)(step*.2f));
                if(i==lastMove) {
                    g.setColor(Color.GREEN); g.drawRect(x-r,y-r,2*r,2*r);
                }
            }
            g.dispose();
            pixels=b.getRGB(0,0,w,h,null,0,w);
        }
        Vision.Grid locate() {return Vision.locate(pixels,w,h);}
        Vision.Model train(Vision.Grid g,boolean redBelow) {return Vision.train(pixels,w,h,g,redBelow);}
        void verify(Vision.Grid g,Vision.Model model,String expected) {
            Vision.Scan scan=Vision.read(pixels,w,h,g,model);
            check(scan.board.length==90 && scan.unsure.length==90,"board size");
            check(expected.equals(new String(scan.board)), "expected "+expected+", got "+new String(scan.board));
        }
    }
    private static void invalid(Runnable work) {
        try { work.run(); } catch(IllegalArgumentException ex) { return; }
        throw new AssertionError("invalid input accepted");
    }
    private static String reverse(String text) { return new StringBuilder(text).reverse().toString(); }
    // Emulator screenshots from tests/follow/Practice.java. A small teal
    // last-move marker at (1,2) must not look like a 33rd piece.
    private static int[] fixture(String file)throws java.io.IOException {
        return javax.imageio.ImageIO.read(new java.io.File("tests/follow/"+file+".png"))
            .getRGB(0,0,540,1110,null,0,540);
    }
    private static void lastMoveDot()throws java.io.IOException {
        int[] current=fixture("reopen");
        char[] after=OPEN.toCharArray();after[67]=after[70];after[70]='.';
        String expected=reverse(new String(after));
        for(boolean redBelow:new boolean[]{true,false}){
            int[] start=fixture(redBelow?"expand":"blackwait");
            Vision.Grid grid=Vision.locate(start,540,1110);
            Vision.Model model=Vision.train(start,540,1110,grid,redBelow);
            Vision.Scan scan=Vision.read(current,540,1110,grid,model);
            check(expected.equals(new String(scan.board)),"black perspective board");
            for(int i=0;i<90;i++)check(!scan.unsure[i],"unexpected uncertain cell "+i);
        }
    }
    public static void main(String[] args) throws java.io.IOException {
        lastMoveDot();
        Screen s=new Screen(OPEN,72,185,-1);
        Vision.Grid g=s.locate();
        check(g!=null,"missing opening");
        check(Math.abs(g.x0-s.grid.x0)<6 && Math.abs(g.x1-s.grid.x1)<6 &&
              Math.abs(g.y0-s.grid.y0)<6 && Math.abs(g.y1-s.grid.y1)<6,"opening alignment");
        Vision.Model model=s.train(g,true);
        byte[] bytes=model.save();
        Vision.Model restored=Vision.Model.load(bytes);
        check(Arrays.equals(bytes,restored.save()),"model changed on round trip");
        s.verify(g,restored,OPEN);
        char[] b=OPEN.toCharArray();
        b[67]=b[64]; b[64]='.';
        b[24]=b[7]; b[7]='.';
        b[60]='.'; b[62]='.';
        String changed=new String(b);
        Screen moved=new Screen(changed,60,300,67);
        moved.verify(moved.grid,restored,changed);
        moved.verify(Locator.find(moved.pixels,moved.w,moved.h),restored,changed);
        // If all pieces on either back rank are present, that line may be
        // completely obscured. Exclude the adjacent blank row in both views.
        for(String position:new String[]{OPEN,reverse(OPEN),reverse(changed)}){
            Screen covered=new Screen(position,60,300,-1);
            Vision.Grid found=Locator.find(covered.pixels,covered.w,covered.h);
            check(found!=null && Math.abs(found.y0-covered.grid.y0)<4 &&
                Math.abs(found.y1-covered.grid.y1)<4,"row alignment with hidden back rank");
            covered.verify(found,restored,position);
        }
        Screen flipped=new Screen(reverse(changed),84,390,22);
        flipped.verify(flipped.grid,restored,reverse(changed));
        flipped.verify(Locator.find(flipped.pixels,flipped.w,flipped.h),restored,reverse(changed));
        Screen inverted=new Screen(reverse(OPEN),64,250,-1);
        Vision.Model reversed=inverted.train(inverted.grid,false);
        s.verify(g,reversed,OPEN);
        invalid(()->s.train(g,false));
        invalid(()->moved.train(moved.grid,true));
        invalid(()->s.train(new Vision.Grid(-1,0,0,0),true));
        bytes[100]^=1;
        invalid(()->Vision.Model.load(bytes));
        invalid(()->Vision.Model.load(null));
        invalid(()->Vision.read(new int[5],s.w,s.h,g,restored));
        Arrays.fill(s.pixels,0xff242424);
        check(s.locate()==null,"blank screen");
        check(Locator.find(s.pixels,s.w,s.h)==null,"false grid on a blank screen");
        invalid(()->s.train(g,true));
        System.out.println("Vision OK: auto grid, standard opening, moves, marker, scale, both orientations, persistence and invalid inputs");
    }
}
