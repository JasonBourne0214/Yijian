package cn.yiju.xiangqi;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public final class PracticeTurnsTest {
    private static final String START = "rnbakabnr........." + ".c.....c.p.p.p.p.p" +
            ".................." + "P.P.P.P.P.C.....C." + ".........RNBAKABNR";
    private static int tests;

    private static char[] board(String pieces, int... squares) {
        char[] b = new char[90];
        Arrays.fill(b, '.');
        for (int i = 0; i < squares.length; i++) b[squares[i]] = pieces.charAt(i);
        return b;
    }
    private static char[] play(char[] b, int... moves) {
        char[] out = b.clone();
        for (int i = 0; i < moves.length; i += 2) {
            out[moves[i+1]] = out[moves[i]];
            out[moves[i]] = '.';
        }
        return out;
    }
    private static void expect(int expected, char[] b, boolean red, char[] after, String label) {
        char[] left = b == null ? null : b.clone(), right = after == null ? null : after.clone();
        int got = PracticeTurns.advance(b, red, after);
        if (got != expected || !Arrays.equals(left,b) || !Arrays.equals(right,after))
            throw new AssertionError(label + ": expected " + expected + ", got " + got +
                    " / " + String.valueOf(b) + " -> " + String.valueOf(after));
        tests++;
    }
    private static void marker(int expected,char[] before,boolean red,char[] after,int... doubts) {
        boolean[] unsure = new boolean[90];
        for (int i : doubts) unsure[i] = true;
        char[] copy = after.clone();
        int result = PracticeTurns.source(before,red,after,unsure);
        if (result != expected || !Arrays.equals(after,copy))
            throw new AssertionError("source marker expected " + expected + ", got " + result);
        tests++;
    }
    private static void lift(boolean expected,char[] before,boolean red,char[] after,int... doubts) {
        boolean[] unsure=new boolean[90];
        for(int i:doubts)unsure[i]=true;
        if(PracticeTurns.possibleLift(before,red,after,unsure)!=expected)
            throw new AssertionError("Unexpected lift result at "+Arrays.toString(doubts));
        tests++;
    }
    private static void samples() {
        // Eight known positions, ending in checkmate. No screenshots required.
        int[] moves = {14,5, 4,5, 31,24, 5,14, 53,50, 27,32, 50,32};
        char[][] frames = new char[8][];
        frames[0] = board("akaPbrNRnKA", 3,4,5,14,22,27,31,53,65,85,86);
        for (int i = 0; i < 7; i++)
            frames[i+1] = play(frames[i], moves[2*i], moves[2*i+1]);
        for (int i = 0; i < 8; i++) {
            for (int j = i; j < 8; j++) {
                int steps = j - i;
                expect(steps <= 2 ? steps : -1, frames[i], i%2 == 0, frames[j],
                        "sample " + i + " -> " + j);
            }
        }
        expect(-1, frames[7], false, play(frames[7],14,5), "cannot move after mate");
    }

    // Independently enumerate every legal endpoint, including any collisions,
    // and compare to the bounded inference without peeking at its internals.
    private static int enumerate(char[] b, int side, int depth, Map<String,Integer> paths) {
        Engine.Position pos = new Engine.Position(b);
        int[] generated = new int[128];
        int n = pos.generate(side, generated, false), count = 0;
        for (int i = 0; i < n; i++) {
            int move = generated[i], cap = pos.make(move);
            boolean ok = !pos.inCheck(side);
            pos.undo(move,cap);
            if (!ok) continue;
            char[] next = play(b,move >> 7,move & 127);
            String key = String.valueOf(next);
            paths.put(key, paths.containsKey(key) ? -1 : depth);
            count++;
            if (depth == 1) count += enumerate(next,-side,2,paths);
        }
        return count;
    }
    private static void exhaustive(char[] b, boolean red, boolean start) {
        Map<String,Integer> paths = new HashMap<>();
        int n = enumerate(b, red?1:-1, 1, paths);
        if (start && n != 44+1920) throw new AssertionError("opening count " + n);
        for (Map.Entry<String,Integer> pair : paths.entrySet())
            expect(pair.getValue(), b, red, pair.getKey().toCharArray(), "enumerated endpoint");
    }
    public static void main(String[] args) {
        char[] open = START.toCharArray();
        expect(0,open,true,open,"same object");
        expect(0,open,false,open.clone(),"same contents");
        expect(1,open,true,play(open,70,67),"central cannon");
        expect(2,open,true,play(open,70,67,7,24),"rapid horse reply");
        expect(2,open,false,play(open,1,20,88,69),"black to move first");
        expect(1,open,true,play(open,64,1),"cannon capture");
        expect(2,open,true,play(open,64,1,0,1),"immediate recapture");
        expect(2,open,true,play(open,64,1,25,88),"two independent captures");
        char[] overlap = board("kKRr",4,84,38,20);
        expect(2,overlap,true,play(overlap,38,39,20,38),"reply occupies first source");
        char[] hidden = board("kKNpp",4,84,76,57,58);
        expect(2,hidden,true,play(hidden,76,57,58,57),"recapture restores target");
        char[] ambiguous = board("kKNppp",4,84,76,57,58,59);
        char[] a = play(ambiguous,76,57,58,57), b = play(ambiguous,76,59,58,59);
        if (!Arrays.equals(a,b)) throw new AssertionError("ambiguity fixture");
        expect(-1,ambiguous,true,a,"two different hidden recapture paths");
        expect(-1,open,false,play(open,70,67),"wrong side for single move");
        expect(-1,open,true,play(open,70,67,88,69),"same color twice");
        expect(-1,open,true,play(open,70,67,7,24,88,69),"three plies");
        expect(-1,open,true,play(open,70,67,7,24,67,76),"three plies with four changes");
        expect(-1,open,true,play(open,64,19),"cannon without screen");
        expect(-1,open,true,play(open,70,67,1,3),"illegal second move");
        char[] pin = board("kKP",4,85,40);
        expect(-1,pin,true,play(pin,40,39),"first move faces kings");
        expect(-1,pin,true,play(pin,40,39,4,5),"invalid first move repaired by reply");
        char[] otherPin = board("kKcP",4,85,40,54);
        expect(-1,otherPin,true,play(otherPin,54,45,40,39),"reply faces kings");
        char[] blocked = board("kKCN",4,84,67,76);
        expect(-1,blocked,true,play(blocked,76,57),"blocked horse leg");
        char[] invalid = open.clone();
        invalid[70]='?';
        expect(-1,open,true,invalid,"unknown observation");
        expect(-1,invalid,true,invalid,"unknown input");
        invalid[70]='.';
        expect(-1,open,true,invalid,"single disappearing piece");
        lift(true,open,true,invalid);
        lift(false,open,false,invalid);
        lift(true,open,true,open,70);
        lift(true,open,false,open,4);
        lift(false,open,true,open,70,64);
        lift(false,open,true,open,67);
        lift(false,open,true,open);
        lift(false,open,true,play(open,70,67),70);
        lift(false,open,true,play(open,70,67,7,24));
        lift(false,open,true,play(open,64,1),1);
        invalid[70]='P';
        lift(false,open,true,invalid);
        lift(true,open,true,invalid,70);
        invalid[70]='.';
        invalid[67]='R';
        expect(-1,open,true,invalid,"piece changed type");
        expect(-1,open,true,null,"missing output");
        expect(-1,null,true,open,"missing input");
        expect(-1,new char[89],true,open,"short input");
        expect(-1,open,true,new char[91],"long output");
        expect(-1,open,true,board("kK",4,84),"unrelated position");
        marker(70,open,true,play(open,70,67),70);
        marker(7,open,true,play(open,70,67,7,24),7);
        marker(1,open,false,play(open,1,20),1);
        marker(-1,open,true,open,70);
        marker(-1,open,true,play(open,70,67),69);
        marker(-1,open,true,play(open,70,67),67);
        marker(-1,open,true,play(open,70,67),70,69);
        marker(-1,open,false,play(open,70,67),70);
        marker(-1,open,true,play(open,64,19),64);
        marker(-1,ambiguous,true,a,76);
        marker(-1,open,true,play(open,70,67));
        samples();
        exhaustive(open,true,true);
        exhaustive(open,false,true);
        exhaustive(ambiguous,true,false);
        exhaustive(play(open,70,67,7,24,88,69,8,7,89,88,1,20),true,false);
        System.out.println("PracticeTurnsTest passed: " + tests + " transitions");
    }
}
