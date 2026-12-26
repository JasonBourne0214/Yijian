package cn.yiju.xiangqi;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Real boards interrupted by black frames or a home screenshot. Reports reader latency, not UI time. */
public final class SwitchReplay {
    private static final int TICK_MS = 100, AWAY = 8, LIMIT = 25;
    // Screen order. In JJ the red rook at (1,1) is raised even in frame zero.
    private static final String JJ = "....kab.." + ".R..a...." + "....b...." + "..r.p..N." +
            "........p" + "........." + "...nP...P" + "...C....B" + "....A...." + "c..AK..c.";
    private static final String FLIPPED = new StringBuilder(Vision.START).reverse().toString();

    private static BufferedImage frame(Path file, int number, boolean jj) throws Exception {
        String filter = "select=eq(n\\," + number + ")" + (jj ? "" : ",scale=540:-2");
        Process p = new ProcessBuilder("ffmpeg", "-nostdin", "-loglevel", "error", "-i",
                file.toString(), "-vf", filter, "-frames:v", "1", "-f", "image2pipe",
                "-vcodec", "png", "pipe:1").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var stream = p.getInputStream()) {
            BufferedImage image = ImageIO.read(stream);
            if (p.waitFor() != 0 || image == null)
                throw new IOException("Cannot decode " + file + " frame " + number);
            return image;
        } finally {
            p.destroy();
        }
    }

    // Encode RGBA_8888 as seen by BoardReader. A null image is opaque black.
    private static ByteBuffer rgba(BufferedImage image, int w, int h, int dy) {
        ByteBuffer out = ByteBuffer.allocate(w * h * 4);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = image == null || y < dy ? 0 : image.getRGB(x, y - dy);
                out.putInt((rgb << 8) | 255);
            }
        }
        return out.flip().asReadOnlyBuffer();
    }

    // Do not use the answer key to decide when to retry. Either orientation may be legal.
    private static boolean plausible(Vision.Scan scan) {
        if (scan == null) return false;
        char[] b = scan.board;
        if (Engine.validate(b, true) == null || Engine.validate(b, false) == null) return true;
        b = new StringBuilder(new String(b)).reverse().toString().toCharArray();
        return Engine.validate(b, true) == null || Engine.validate(b, false) == null;
    }

    private static boolean certain(Vision.Scan scan) {
        for (boolean doubt : scan.unsure) if (doubt) return false;
        return true;
    }

    private final BoardReader reader;
    private final int stride;
    private long now;

    private SwitchReplay(int w, int h, Vision.Model model) {
        stride = w * 4;
        reader = new BoardReader(w, h, model != null, null,
                model == null ? new Vision.Model[0] : new Vision.Model[]{model});
    }

    private BoardReader.Reading tick(ByteBuffer pixels) {
        now += TICK_MS;
        return reader.read(pixels, stride, now, true);
    }

    private record Acquisition(int frame, boolean correct) {
        public String toString() {
            if (frame == 0) return "MISS";
            return correct ? Integer.toString(frame) : "WRONG@" + frame;
        }
    }

    private Acquisition acquire(ByteBuffer pixels, String expected) {
        for (int i = 1; i <= LIMIT; i++) {
            BoardReader.Reading r = tick(pixels);
            if (r.state == PracticeProbe.MOVING) continue;
            if (r.state != PracticeProbe.NEW || !plausible(r.scan) || !certain(r.scan)) {
                reader.retry(r.state != PracticeProbe.SAME && r.state != PracticeProbe.RECHECK);
                continue;
            }
            if (!expected.equals(new String(r.scan.board))) return new Acquisition(i, false);
            reader.verified(r.model);
            return new Acquisition(i, true);
        }
        return new Acquisition(0, false);
    }

    private void replay(String label, ByteBuffer start, ByteBuffer away, ByteBuffer back,
                        String before, String after) {
        try {
            Acquisition cold = acquire(start, before);
            if (!cold.correct()) {
                System.out.printf("%s cold=%s return=SKIPPED%n", label, cold);
                assert false : label;
                return;
            }
            int falseBoards = 0;
            for (int i = 0; i < AWAY; i++) {
                BoardReader.Reading r = tick(away);
                // Raw NEW can be an empty scan on the old grid. It must never be a legal board.
                if (r.state == PracticeProbe.SAME || plausible(r.scan)) falseBoards++;
                if (r.state != PracticeProbe.MOVING) reader.retry(true);
            }
            Acquisition recovered = acquire(back, after);
            System.out.printf("%s cold=%s awayFalse=%d/%d return=%s%n",
                    label, cold, falseBoards, AWAY, recovered);
            assert falseBoards == 0 && recovered.correct() && recovered.frame() == 2 : label;
        } finally {
            reader.close();
        }
    }

    private static void run(Path dir, String name, Vision.Model model, String board,
                            int shift, int from, int to) throws Exception {
        Path path = dir.resolve(name + ".mp4");
        BufferedImage zero = frame(path, 0, model != null);
        int w = zero.getWidth(), h = zero.getHeight();
        ByteBuffer start = rgba(zero, w, h, 0), black = rgba(null, w, h, 0);
        BufferedImage home = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var graphics = home.createGraphics();
        try {
            graphics.drawImage(ImageIO.read(Path.of("tests/v05/homeFinal.png").toFile()),0,0,w,h,null);
        } finally {
            graphics.dispose();
        }
        ByteBuffer menu = rgba(home,w,h,0);
        new SwitchReplay(w, h, model).replay(name + "/home", start, menu, start, board, board);
        new SwitchReplay(w, h, model).replay(name + "/home+shift", start, menu,
                rgba(zero, w, h, shift), board, board);
        new SwitchReplay(w, h, model).replay(name + "/same", start, black, start, board, board);
        new SwitchReplay(w, h, model).replay(name + "/down+" + shift, start, black,
                rgba(zero, w, h, shift), board, board);
        if (from >= 0) {
            char[] moved = board.toCharArray();
            moved[to] = moved[from];
            moved[from] = '.';
            ByteBuffer one = rgba(frame(path, 66, false), w, h, 0);
            new SwitchReplay(w, h, model).replay(name + "/ply1", start, black, one,
                    board, new String(moved));
        }
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        System.out.printf("First certain 90/90 NEW, frames from 1, tick=%dms, limit=%d%n",
                TICK_MS, LIMIT);
        run(dir, "rookie", null, FLIPPED, 57, 7, 2 * 9 + 6);
        run(dir, "wood", null, Vision.START, 50, 7 * 9 + 7, 7 * 9 + 4);
        BufferedImage ref = ImageIO.read(dir.resolve("opening.jpg").toFile());
        int w = ref.getWidth(), h = ref.getHeight();
        AutoBoard learned = AutoBoard.learn(ref.getRGB(0, 0, w, h, null, 0, w), w, h, true);
        if (learned == null) {
            System.out.println("jj-play cold=NO_MODEL return=SKIPPED");
            assert false : "No JJ model";
            return;
        }
        run(dir, "jj-play", learned.model, JJ, 34, -1, -1);
    }
}
