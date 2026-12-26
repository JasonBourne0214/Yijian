package cn.yiju.xiangqi;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;

/**
 * Standalone single-frame detection. From the repository root run ColdReplay
 * with the directory from samples.tsv. Requires FFmpeg and JDK 17.
 * All labels are in screen order, including the black-at-bottom recording.
 * No opening image, crop, previous scan or expected position goes to find().
 */
public final class ColdReplay {
    private final Path samples;
    private final Counts total = new Counts();
    private final Counts reader = new Counts();
    private final Map<Integer, Counts> scales = new TreeMap<>();
    private int negatives, falsePositives;

    private ColdReplay(Path samples) { this.samples = samples; }

    private static final class Counts {
        int attempts, exact, missed, uncertain, wrong;
        void add(Counts other) {
            attempts += other.attempts;
            exact += other.exact;
            missed += other.missed;
            uncertain += other.uncertain;
            wrong += other.wrong;
        }
        void print(String label) {
            System.out.printf("cold %-22s attempts=%d exact=%d missed=%d uncertain=%d wrong=%d%n",
                    label, attempts, exact, missed, uncertain, wrong);
        }
    }

    private record Key(String board, int[] frames) {}

    // Each key is a fresh observation. A lifted piece still occupies its original square.
    private static Key at(String fen, int... frames) {
        String[] ranks = fen.split("/", -1);
        StringBuilder board = new StringBuilder(90);
        if (ranks.length != 10) throw new IllegalArgumentException(fen);
        for (String rank : ranks) {
            int start = board.length();
            for (char c : rank.toCharArray()) {
                if (c >= '1' && c <= '9') board.append(".".repeat(c - '0'));
                else if ("rnbakcpRNBAKCP".indexOf(c) >= 0) board.append(c);
                else throw new IllegalArgumentException(fen);
            }
            if (board.length() - start != 9) throw new IllegalArgumentException(fen);
        }
        return new Key(board.toString(), frames);
    }

    private static AutoBoard detect(BufferedImage source, int percent, boolean jj) {
        int w = Math.round(source.getWidth() * percent / 100f);
        int h = Math.round(source.getHeight() * percent / 100f);
        BufferedImage image = source;
        if (percent != 100) {
            image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            var g = image.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(source, 0, 0, w, h, null);
            } finally {
                g.dispose();
            }
        }
        return ColdBoard.find(image.getRGB(0, 0, w, h, null, 0, w), w, h, jj);
    }

    // A still board sampled twice. No saved grid, template or earlier position.
    // This also exercises the cropped RGBA path, unlike ColdBoard.find above.
    private static BoardReader.Reading stable(String id, BoardReader board, ByteBuffer pixels, int stride) {
        try {
            BoardReader.Reading first = board.read(pixels, stride, 0, true);
            BoardReader.Reading second = board.read(pixels, stride, 100, true);
            if (first.state == BoardReader.MISSING && second.state == BoardReader.MISSING) return null;
            if (first.state != PracticeProbe.MOVING || first.scan != null ||
                    second.state != PracticeProbe.NEW || second.scan == null)
                throw new AssertionError(id + " unexpected reader states " + first.state + "/" + second.state);
            return second;
        } finally {
            board.close();
        }
    }

    private void checkReader(String id, BufferedImage image, boolean jj, String expected) {
        int w = image.getWidth(), h = image.getHeight(), stride = 4 * w;
        ByteBuffer pixels = ByteBuffer.allocate(stride * h);
        for (int rgb : image.getRGB(0, 0, w, h, null, 0, w)) pixels.putInt(rgb << 8 | 255);
        pixels.flip();
        BoardReader.Reading fresh = stable(id,
                new BoardReader(w, h, jj, null, new Vision.Model[0]), pixels, stride);
        reader.attempts++;
        if (fresh == null) {
            reader.missed++;
        } else {
            boolean certain = true;
            for (boolean unsure : fresh.scan.unsure) if (unsure) certain = false;
            if (!certain) reader.uncertain++;
            else if (!expected.equals(new String(fresh.scan.board))) reader.wrong++;
            else {
                Vision.Model saved = Vision.Model.load(fresh.model.save());
                BoardReader.Reading restored = stable(id,
                        new BoardReader(w, h, jj, fresh.grid, new Vision.Model[]{saved}), pixels, stride);
                if (restored == null || restored.model != saved ||
                        !Arrays.equals(fresh.scan.board, restored.scan.board) ||
                        !Arrays.equals(fresh.scan.unsure, restored.scan.unsure))
                    throw new AssertionError(id + " changed after reloading learned template");
                reader.exact++;
                return;
            }
        }
        System.out.printf("cold reader %s %s%n", id, fresh == null ? "miss" : new String(fresh.scan.board));
        if (id.equals("rookie.mp4#844") || id.equals("jj-play.mp4#0") || id.equals("wood.mp4#708"))
            throw new AssertionError(id + " must be exact on reader cold start");
    }

    private void check(String id, BufferedImage image, boolean jj, String expected, Counts group) {
        checkReader(id, image, jj, expected);
        for (int percent : new int[]{100, 90, 150}) {
            AutoBoard result = detect(image, percent, jj);
            Counts one = new Counts();
            one.attempts++;
            if (result == null) {
                one.missed++;
            } else {
                if (result.grid == null || result.model == null || result.scan == null)
                    throw new AssertionError("Incomplete detection " + id);
                Vision.Scan scan = result.scan;
                int doubts = 0, errors = 0;
                StringBuilder diff = new StringBuilder();
                for (int i = 0; i < 90; i++) {
                    char want = expected.charAt(i);
                    if (scan.unsure[i]) doubts++;
                    if (scan.board[i] != want) errors++;
                    if (scan.unsure[i] || scan.board[i] != want)
                        diff.append(" ").append(i).append(scan.unsure[i] ? "?" : "!")
                                .append(want).append(">").append(scan.board[i]);
                }
                if (doubts > 0) one.uncertain++;
                else if (errors > 0) one.wrong++;
                else one.exact++;
                if (!diff.isEmpty()) System.out.printf("cold %s %d%% doubts=%d errors=%d%s%n",
                        id, percent, doubts, errors, diff);
            }
            if (Boolean.getBoolean("cold.verbose"))
                System.out.printf("cold %s %d%% %s%n", id, percent,
                        result == null ? "miss" : one.exact == 1 ? "exact" : "see diff");
            scales.computeIfAbsent(percent, k -> new Counts()).add(one);
            group.add(one);
        }
    }

    // Select by zero-based decoded frame number. Preserve GIF disposal/compositing
    // and keep the same TT video decode size as VideoReplay for comparability.
    private void replay(String file, int w, int h, boolean jj, Key... keys) throws IOException, InterruptedException {
        Map<Integer, String> frames = new TreeMap<>();
        for (Key key : keys) for (int n : key.frames())
            if (frames.put(n, key.board()) != null) throw new IllegalArgumentException(file + " #" + n);
        String select = frames.keySet().stream().map(n -> "eq(n\\," + n + ")").collect(Collectors.joining("+"));
        String filter = "select=" + select + (w == 540 ? ",scale=540:-2" : "");
        Process process = new ProcessBuilder("ffmpeg", "-nostdin", "-loglevel", "error",
                "-i", samples.resolve(file).toString(), "-vf", filter, "-fps_mode", "passthrough",
                "-pix_fmt", "bgr24", "-f", "rawvideo", "pipe:1")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        Counts group = new Counts();
        try (DataInputStream input = new DataInputStream(process.getInputStream())) {
            for (var entry : frames.entrySet()) {
                BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_3BYTE_BGR);
                input.readFully(((DataBufferByte) image.getRaster().getDataBuffer()).getData());
                check(file + "#" + entry.getKey(), image, jj, entry.getValue(), group);
            }
            if (input.read() != -1 || process.waitFor() != 0) throw new IOException("Decode failed " + file);
        } finally {
            process.destroy();
        }
        group.print(file);
        total.add(group);
    }

    private void negativeScreens() throws IOException {
        for (String name : List.of("screens/home", "follow/home", "live/home",
                "v05/homeFinal", "v05/webHome", "v06/shippedHome")) {
            BufferedImage image = ImageIO.read(Path.of("tests", name + ".png").toFile());
            for (boolean jj : new boolean[]{true, false}) for (int scale : new int[]{100, 90, 150}) {
                negatives++;
                if (detect(image, scale, jj) != null) {
                    falsePositives++;
                    System.out.printf("cold false-positive %s jj=%b %d%%%n", name, jj, scale);
                }
            }
        }
    }

    private void run() throws Exception {
        // JJ: green board, then sparse puzzle. Include lifted pawn, cannon and horse.
        replay("xm1718610304943_3.gif", 249, 400, true,
                at("rnbakab1r/9/1c4nc1/p1p1p3p/6p2/9/P1P1P1P1P/4C1NC1/9/RNBAKAB1R", 0, 5, 6),
                at("rnbakab1r/9/1c4nc1/p1p1p3p/6p2/2P6/P3P1P1P/4C1NC1/9/RNBAKAB1R", 12, 14),
                at("rnbakab1r/9/4c1nc1/p1p1p3p/6p2/2P6/P3P1P1P/4C1NC1/9/RNBAKAB1R", 20, 23, 24),
                at("rnbakab1r/9/4c1nc1/p1p1p3p/6p2/2P6/P3P1P1P/2N1C1NC1/9/R1BAKAB1R", 28));
        replay("xm1752731536059_3.gif", 245, 400, true,
                at("3akc1NC/4a4/9/9/5P3/9/9/9/9/4K4", 2, 4, 8),
                at("3akc2C/4aN3/9/9/5P3/9/9/9/9/4K4", 18, 21, 24),
                at("3ak3C/4aN3/9/9/5c3/9/9/9/9/4K4", 34, 35));
        // A single unchanged position. The blue warning covers the river in frames 17..695.
        replay("jj-play.mp4", 324, 720, true,
                at("4kab2/1R2a4/4b4/2r1p2N1/8p/9/3nP3P/3C4B/4A4/c2AK2c1", 0, 85, 200, 540, 696, 787));
        replay("j0-1.gif", 186, 400, true,
                at("rnbakabnr/9/1c5c1/p1p1p1p1p/9/6P2/P1P1P3P/1C5C1/9/RNBAKABNR", 0),
                at("rnbakabnr/9/1c5c1/p3p1p1p/2p6/6P2/P1P1P3P/2C4C1/9/RNBAKABNR", 12),
                at("r1bakabnr/9/1cn4c1/p3p1p1p/2p6/6P2/P1P1P3P/2C4C1/9/RNBAKABNR", 24));
        replay("j0-2.gif", 186, 400, true,
                at("r1bakab1r/9/1c4nc1/p3p1p1p/2P6/6P2/P3n3P/2C1C4/9/RNBAKABNR", 0),
                at("r1bakab1r/9/1c4nc1/p1P1p1p1p/9/6P2/P3n3P/2C1C4/9/RNBAKABNR", 24),
                at("1rbakab1r/9/1c4nc1/p1P1p1p1p/9/6P2/P3n3P/2C1C4/9/RNBAKABNR", 40));
        // TT: rookie58.txt plies 12, 20, 28, 37, 46, 58. Black pieces are below.
        replay("rookie.mp4", 540, 1172, false,
                at("RNBAKABR1/9/1C2C4/P1P1P3P/6P2/2p6/p3p1N1p/1c2bnc2/4a4/r2ak1bnr", 196),
                at("RNBAKABR1/9/4C4/P1P1P3P/5NP2/2p6/pcr1C3p/4bnc1n/4a4/3ak1b1r", 314),
                at("RNBAK3c/4A4/4C4/P1P1P3P/3N2P2/2p6/p4r2p/4bn1Rn/4a4/3ak1b1r", 434),
                at("R2AK3c/4A4/2N1BC3/P1P1P3P/3N5/2p3P2/p4r1np/4b1n2/4a4/3ak1b2", 578),
                at("1R1AK3c/4A4/2N1BCn2/P3P3P/2P6/2p2P3/p6rp/4b4/4a4/3ak1b2", 666),
                at("1c1A5/3K5/4B1n2/P3P3P/3N5/3r5/p1P5p/4b4/4a4/3ak1b2", 844));
        // The available wood clip ends after ply 7. Frame 708 shows a lifted cannon.
        replay("wood.mp4", 540, 960, false,
                at("r1bakabnr/9/1cn4c1/p1p1p1p1p/9/9/P1P1P1P1P/1C2C1N2/9/RNBAKAB1R", 397),
                at("r1bakab1r/9/1cn3nc1/p1p1p1p1p/9/9/P1P1P1P1P/1C2C1N2/9/RNBAKABR1", 500),
                at("r1bakabr1/9/1cn3nc1/p1p1p1p1p/9/9/P1P1P1P1P/1C2C1N2/9/RNBAKABR1", 650, 708),
                at("r1bakabr1/9/1cn3nc1/p1p1p1p1p/9/9/P1P1P1P1P/3CC1N2/9/RNBAKABR1", 726));
        replay("t5-1.gif", 200, 400, false,
                at("1Rbakabn1/9/7cr/p3p1p1p/2p6/6P2/P1P1P3P/C1N3NC1/9/2BAKAB1R", 0),
                at("1Rbakabn1/8r/7c1/p3p1p1p/2p6/6P2/P1P1P3P/C1N3NC1/9/2BAKAB1R", 4),
                at("2Rakabn1/9/7cr/p3p1p1p/2p6/6P2/P1P1P3P/C1N3NC1/9/2BAKAB1R", 32));
        replay("t5-3.gif", 200, 400, false,
                at("rnbakabnr/9/1c5c1/p3p1p1p/2p6/6P2/P1P1P3P/1CN4C1/9/R1BAKABNR", 0),
                at("r1bakabnr/9/1cn4c1/p3p1p1p/2p6/6P2/P1P1P3P/1CN4C1/9/R1BAKABNR", 16, 23),
                at("r1bakabnr/9/1cn4c1/p3p1p1p/2p6/6P2/P1P1P3P/C1N4C1/9/R1BAKABNR", 32));
        replay("t6-5.gif", 181, 400, false,
                at("1rbakabn1/9/1cn4c1/p3p1p1p/2pr5/2P3P2/P3P3P/N3C1N2/2C6/1RBAKABR1", 0),
                at("1rbakabn1/9/1cn4c1/p3p1p1p/2p2r3/2P3P2/P3P3P/N3C1N2/2C6/1RBAKABR1", 9),
                at("1rbakabn1/9/1cn4c1/pR2p1p1p/2p2r3/2P3P2/P3P3P/N3C1N2/2C6/2BAKABR1", 18),
                at("1rbakabn1/9/1cn4c1/pR2p1p1p/2p6/2P3P2/P3P3P/N3CrN2/2C6/2BAKABR1", 24),
                at("1rbakabn1/9/1cn4c1/pR2p1p1p/2p6/2P3P2/P3P3P/N3CrNR1/2C6/2BAKAB2", 28));
        negativeScreens();
        scales.forEach((percent, counts) -> counts.print(percent + "%"));
        total.print("all boards");
        reader.print("BoardReader 100%");
        System.out.printf("cold non-game attempts=%d false-positive=%d%n", negatives, falsePositives);
        if (total.exact < 110 || total.wrong > 0 || reader.exact < 40 || reader.wrong > 0 || falsePositives > 0)
            throw new AssertionError("Insufficient coverage or unsafe cold detection");
    }

    public static void main(String[] args) throws Exception {
        new ColdReplay(Path.of(args[0])).run();
    }
}
