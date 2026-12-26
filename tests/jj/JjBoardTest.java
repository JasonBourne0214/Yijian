package cn.yiju.xiangqi;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/** Optional offline test against four local images. Does not download or save images. */
public final class JjBoardTest {
    // Expected intersections in screen order. The last three boards show black at the bottom.
    private static final String[] EXPECTED = {
        "rnbakabnr" + "........." + ".c.....c." + "p.p.p.p.p" + "........." +
        "........." + "P.P.P.P.P" + ".C.....C." + "........." + "RNBAKABNR",
        "..BAK...R" + "....A...." + "..N.C.NCB" + "P.P...P.P" + ".R..P...." +
        ".c...np.." + "p.p.p...p" + "..n.c...." + "........." + ".rbakabr.",
        "..BAK...R" + "....A...." + "..N.C.NC." + "P.P.....P" + ".R..P.B.." +
        ".c...n..." + "p.p.p...p" + "..n.c...." + "........." + ".rbakabr.",
        "..BAKR..." + "....A...." + "..N.C.NC." + "P.P....rP" + ".R..P.B.." +
        ".c...n..." + "p.p.p...p" + "..n.c...." + "........." + ".rbakab.."
    };

    private static final Vision.Grid MIDDLE = new Vision.Grid(30, 95, 445, 549);

    private static final class Frame {
        final int width, height, stride;
        final int[] pixels;
        final ByteBuffer rgba;

        Frame(String file, boolean opening) throws IOException {
            this(ImageIO.read(new File(file)), opening);
        }

        Frame(BufferedImage image, boolean opening) throws IOException {
            if (image == null) throw new IOException("Unsupported image");
            width = image.getWidth();
            height = image.getHeight();
            if (width != (opening ? 400 : 474) || height != (opening ? 433 : 639))
                throw new IOException("Unexpected dimensions: " + width + "x" + height);
            pixels = image.getRGB(0, 0, width, height, null, 0, width);
            // Recreate RGBA_8888, with padding like an Android ImageReader plane.
            stride = ((width * 4 + 63) / 64) * 64;
            rgba = ByteBuffer.allocateDirect((height - 1) * stride + width * 4);
            for (int y = 0; y < height; y++) {
                rgba.position(y * stride);
                for (int x = 0; x < width; x++) {
                    int c = pixels[y * width + x];
                    rgba.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) 255);
                }
            }
            rgba.flip();
        }
    }

    private static void compare(int number, String step, Vision.Scan scan) {
        for (int i = 0; i < 90; i++) {
            char expected = EXPECTED[number].charAt(i);
            if (scan.board[i] != expected || scan.unsure[i]) {
                throw new AssertionError("Image " + number + " " + step + " at column " + (i % 9 + 1)
                        + ", row " + (i / 9 + 1) + " expected " + expected + ", found " + scan.board[i]
                        + ", uncertain=" + scan.unsure[i]);
            }
        }
    }

    private static void verify(int number, Frame frame, Vision.Grid grid, Vision.Model model,
                               PracticeProbe probe) {
        compare(number, "Vision", Vision.read(frame.pixels, frame.width, frame.height, grid, model,true));
        int[] expected = {PracticeProbe.MOVING, PracticeProbe.NEW, PracticeProbe.SAME};
        for (int state : expected) {
            try {
                int actual = probe.observe(frame.rgba, frame.stride);
                if (actual != state) throw new AssertionError("Image " + number
                        + " expected probe state " + state + ", found " + actual);
                if (actual == PracticeProbe.NEW) compare(number, "PracticeProbe", probe.read(model));
            } finally {
                probe.releaseFrame();
            }
        }
        System.out.println("Image " + number + " OK  Vision 90/90  PracticeProbe 90/90  uncertain 0");
    }

    static char[] normalize(String screen){
        return new StringBuilder(screen).reverse().toString().toCharArray();
    }

    private static void markers(int number,String file,Vision.Model model)throws IOException{
        ImageReader reader=ImageIO.getImageReadersByFormatName("GIF").next();
        try(ImageInputStream in=ImageIO.createImageInputStream(new File(file))){
            reader.setInput(in);
            int count=reader.getNumImages(true);
            for(int i=0;i<count;i++){
                BufferedImage image=reader.read(i);
                int[] pixels=image.getRGB(0,0,474,639,null,0,474);
                compare(number,"marker frame "+i,Vision.read(pixels,474,639,MIDDLE,model,true));
            }
            System.out.println("Image "+number+" markers OK  "+count+" frames");
        }finally{reader.dispose();}
    }

    // This sample contains a moving black rook. Check the two settled positions
    // before and after the animation, including the red reply from the next GIF.
    private static void animation(String file, Vision.Model model) throws IOException {
        ImageReader reader=ImageIO.getImageReadersByFormatName("GIF").next();
        // Run different sampling phases, including the old every-fourth-frame test.
        PracticeProbe[] probes=new PracticeProbe[21];
        for(int k=0;k<probes.length;k++)probes[k]=new PracticeProbe(474,639,MIDDLE,true);
        boolean[] stable=new boolean[probes.length];
        char[] initial=normalize(EXPECTED[2]);
        char[] moved=initial.clone();moved[55]=moved[1];moved[1]='.';
        char[] next=normalize(EXPECTED[3]);
        int held=0,landed=0;
        try(ImageInputStream in=ImageIO.createImageInputStream(new File(file))){
            reader.setInput(in);
            int n=reader.getNumImages(true);
            if(n!=43)throw new AssertionError("Expected 43 frames");
            for(int i=0;i<n;i++){
                Frame frame=new Frame(reader.read(i),false);
                // The rook bobs up and grows before it actually leaves (23).
                // Frame 6 used to look like a confident black pawn instead.
                if(i<23 || i>=26){
                    Vision.Scan full=Vision.read(frame.pixels,474,639,MIDDLE,model,true);
                    if(!java.util.Arrays.equals(normalize(new String(full.board)),i<23?initial:moved))
                        throw new AssertionError("Unexpected full board at frame "+i);
                    for(boolean u:full.unsure)if(u)throw new AssertionError("Unclear frame "+i);
                    if(i<23)held++;else landed++;
                }
                for(int stride=1;stride<=6;stride++){
                    int k=stride*(stride-1)/2+i%stride;
                    PracticeProbe probe=probes[k];
                    try{
                        int status=probe.observe(frame.rgba,frame.stride);
                        if(status!=PracticeProbe.NEW && status!=PracticeProbe.RECHECK)continue;
                        Vision.Scan scan=probe.read(model);
                        if(i>=23 && i<26){
                            if(status==PracticeProbe.NEW)throw new AssertionError("In-flight move at "+i);
                            continue;
                        }
                        for(boolean u:scan.unsure)if(u)throw new AssertionError("Unclear crop at "+i);
                        char[] board=normalize(new String(scan.board));
                        if(!java.util.Arrays.equals(board,i<26?initial:moved))
                            throw new AssertionError("Unexpected reading at animation frame "+i);
                        if(i>=26 && status==PracticeProbe.NEW)stable[k]=true;
                    }finally{probe.releaseFrame();}
                }
            }
        }finally{
            reader.dispose();
            for(PracticeProbe probe:probes)probe.close();
        }
        for(int k=0;k<stable.length;k++)
            if(!stable[k])throw new AssertionError("Unconfirmed rook landing on sampling path "+k);
        if(PracticeTurns.advance(initial,false,moved)!=1
          || PracticeTurns.advance(moved,true,next)!=1 || PracticeTurns.advance(initial,false,next)!=2)
            throw new AssertionError("Move recognition failed");
        System.out.println("Animation OK  "+held+" raised and "+landed+
            " landed frames, "+probes.length+" sampling paths, red reply and two-ply transition");
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 4)
            throw new IllegalArgumentException("Expected opening.jpg middle1.gif middle2.gif middle3.gif");
        ImageIO.setUseCache(false);
        Frame opening = new Frame(args[0], true);
        Vision.Grid grid = Vision.locate(opening.pixels, opening.width, opening.height);
        if (grid == null) throw new AssertionError("Opening board not found");
        Vision.Model model = Vision.Model.load(Vision.train(opening.pixels, opening.width,
                opening.height, grid, true).save());
        PracticeProbe first = new PracticeProbe(opening.width, opening.height, grid,true);
        try {
            verify(0, opening, grid, model, first);
        } finally {
            first.close();
        }
        PracticeProbe follow = new PracticeProbe(474, 639, MIDDLE,true);
        try {
            for (int i = 1; i < args.length; i++) {
                verify(i, new Frame(args[i], false), MIDDLE, model, follow);
            }
        } finally {
            follow.close();
        }
        markers(1,args[1],model);
        markers(3,args[3],model);
        animation(args[2],model);
    }
}
