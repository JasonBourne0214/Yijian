package cn.yiju.xiangqi;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.StringJoiner;

/**
 * Observers used by audit.sh only. Keep the all-frame decoder independent of the
 * simulated session. Screen-order boards are compared without correcting doubtful cells.
 */
public final class MissAudit {
    private static final int W = 540, H = 1172, TOTAL = 904;
    private static final List<String> positions = new ArrayList<>();
    private static final List<BitSet> exact = new ArrayList<>(), decoded = new ArrayList<>();
    private static final BitSet published = new BitSet(), sampled = new BitSet(), marked = new BitSet();
    private static final String[] trace = new String[TOTAL];
    private static final Vision.Scan[] raw = new Vision.Scan[TOTAL];
    private static final int[] rgb = new int[W * H];
    private static List<Integer> keys;
    private static int n = -1;
    private static AutoBoard grid;

    static void start(List<String> canonical, List<Integer> anchors) {
        keys = List.copyOf(anchors);
        for (String board : canonical) {
            positions.add(new StringBuilder(board).reverse().toString());
            exact.add(new BitSet());
            decoded.add(new BitSet());
        }
    }

    private static int doubts(Vision.Scan scan) {
        int count = 0;
        for (boolean flag : scan.unsure) if (flag) count++;
        return count;
    }

    private static int ply(Vision.Scan scan) {
        return doubts(scan) == 0 ? positions.indexOf(new String(scan.board)) : -1;
    }

    /** Called before advancing the simulated clock, for every frame including unsampled ones. */
    static void frame(int index, byte[] rgba) {
        if (index != ++n) throw new AssertionError("Nonconsecutive input");
        for (int i = 0, j = 0; i < rgb.length; i++, j += 4)
            rgb[i] = ((rgba[j] & 255) << 16) | ((rgba[j + 1] & 255) << 8) | (rgba[j + 2] & 255);
        if (n == 0) {
            grid = AutoBoard.learn(rgb, W, H, false);
            if (grid == null) throw new AssertionError("Opening not detected");
        }
        raw[n] = Vision.read(rgb, W, H, grid.grid, grid.model, false);
        int id = ply(raw[n]);
        if (id >= 0) {
            exact.get(id).set(n);
            // This clip has black at the bottom. Check for usable last-move evidence
            // even on frames skipped by the service, without feeding it back.
            char[] b = new StringBuilder(new String(raw[n].board)).reverse().toString().toCharArray();
            if (LastMove.detect(rgb, W, H, grid.grid, b, false, false) != null) marked.set(n);
        }
    }

    static void sample(BoardReader.Reading reading) {
        sampled.set(n);
        trace[n] = switch (reading.state) {
            case PracticeProbe.MOVING -> "moving";
            case PracticeProbe.SAME -> "same";
            case PracticeProbe.NEW -> "new";
            case PracticeProbe.RECHECK -> "recheck";
            case BoardReader.MISSING -> "missing";
            default -> throw new AssertionError("Unknown state " + reading.state);
        };
        if (reading.scan != null) {
            int id = ply(reading.scan);
            if (id >= 0) decoded.get(id).set(n);
            int d = doubts(reading.scan);
            if (d == 1) {
                for (int i = 0; i < 90; i++)
                    if (reading.scan.unsure[i]) note("?1@" + i);
            } else note(d > 0 ? "?" + d : id >= 0 ? "p" + id : "off");
        }
    }

    private static String color(int side) {
        return side == BoardTurn.RED ? "R" : side == BoardTurn.BLACK ? "B"
                : side == BoardTurn.UNKNOWN ? "-" : "!";
    }

    static void turn(int path, int mark, int result) {
        note(color(path) + color(mark) + color(result));
    }

    static void note(String message) { trace[n] += "/" + message; }

    static void publish(int id) {
        published.set(id);
        note("ok" + id);
    }

    private static String ranges(BitSet frames) {
        StringJoiner s = new StringJoiner(",");
        for (int i = frames.nextSetBit(0); i >= 0; ) {
            int end = frames.nextClearBit(i) - 1;
            s.add(i == end ? "" + i : i + "-" + end);
            i = frames.nextSetBit(end + 1);
        }
        return s.length() == 0 ? "-" : s.toString();
    }

    private static String diff(int id) {
        Vision.Scan scan = raw[keys.get(id)];
        StringJoiner out = new StringJoiner(",");
        for (int i = 0; i < 90; i++) {
            char want = positions.get(id).charAt(i);
            if (scan.unsure[i] || want != scan.board[i])
                out.add(i + (scan.unsure[i] ? "?" : "!") + scan.board[i] + ">" + want);
        }
        return out.length() == 0 ? "ok" : out.toString();
    }

    static void finish(int requests) {
        if (n + 1 != TOTAL || positions.size() != 59 || sampled.cardinality() != requests)
            throw new AssertionError("Incomplete frame, label or session trace");
        int correct = 0, doubtful = 0;
        for (Vision.Scan scan : raw) {
            if (doubts(scan) > 0) doubtful++;
            else if (ply(scan) >= 0) correct++;
        }
        System.out.printf("frames=%d onSequence=%d doubtful=%d offSequence=%d exactPlies=%d sampled=%d published=%d%n",
                TOTAL, correct, doubtful, TOTAL - doubtful - correct,
                exact.stream().filter(s -> !s.isEmpty()).count(), requests, published.cardinality());
        System.out.println("exact=all certain 90/90 frames, sampled=exact frames requested, " +
                "decoded=service scan 90/90, mark=validated marker on exact frames, " +
                "anchorDiff=screenIndex ?uncertain/!wrong actual>expected");
        System.out.println("trace=videoFrame:probe/ply or ?doubts or off/path+mark+turn " +
                "(R red, B black, - unknown, ! invalid)/action; trace windows are approximate.");
        for (int i = 0; i < positions.size(); i++) {
            BitSet requestsOnExact = (BitSet) exact.get(i).clone();
            requestsOnExact.and(sampled);
            BitSet markerFrames = (BitSet) exact.get(i).clone();
            markerFrames.and(marked);
            System.out.printf("p%02d %s anchor=%d exact=%s sampled=%s decoded=%s mark=%s anchorDiff=%s%n",
                    i, published.get(i) ? "ok" : "MISS", keys.get(i), ranges(exact.get(i)),
                    ranges(requestsOnExact), ranges(decoded.get(i)), ranges(markerFrames), diff(i));
            if (published.get(i)) continue;
            int lo = i == 0 ? 0 : keys.get(i - 1), hi = i + 1 == keys.size() ? TOTAL - 1 : keys.get(i + 1);
            StringJoiner events = new StringJoiner(" ");
            for (int j = lo; j <= hi; j++) if (trace[j] != null) events.add(j + ":" + trace[j]);
            System.out.println("  " + events);
        }
    }
}
