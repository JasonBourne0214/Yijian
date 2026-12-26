package cn.yiju.xiangqi;

import java.util.Arrays;
import java.util.Random;

public final class EngineTest {
    static final String INITIAL="rnbakabnr........." + ".c.....c.p.p.p.p.p" +
            ".................." + "P.P.P.P.P.C.....C." + ".........RNBAKABNR";
    static int assertions;
    static void ok(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    static char[] board(String pieces, int... positions) {
        char[] b=new char[90];
        Arrays.fill(b,'.');
        for (int i=0; i<pieces.length(); i++) b[positions[i]]=pieces.charAt(i);
        return b;
    }
    static void apply(char[] b, int s, int t) {
        b[t]=b[s]; b[s]='.';
    }

    static long perft(Engine.Position p, int side, int depth, int[][] buffer) {
        if (depth==0) return 1;
        long nodes=0;
        int[] moves=buffer[depth];
        int n=p.generate(side,moves,false);
        for (int i=0; i<n; i++) {
            int m=moves[i], cap=p.make(m);
            if (!p.inCheck(side)) nodes+=perft(p,-side,depth-1,buffer);
            p.undo(m,cap);
        }
        return nodes;
    }

    private static void verifyBook() throws ReflectiveOperationException {
        java.lang.reflect.Field book = Engine.class.getDeclaredField("OPENINGS");
        book.setAccessible(true);
        for (int[] line:(int[][])book.get(null)) for (int f=0; f<2; f++) {
            char[] b=INITIAL.toCharArray();
            boolean turn=true;
            for (int i=0;i<line.length;i+=2) {
                int a=line[i], z=line[i+1];
                if (f==1) { a+=8-2*(a%9); z+=8-2*(z%9); }
                ok(Engine.legal(b,turn,a,z),"illegal book entry "+a+" -> "+z);
                apply(b,a,z);
                turn=!turn;
            }
        }
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        verifyBook();
        char[] start=INITIAL.toCharArray();
        ok(start.length==90,"board");
        ok(Engine.validate(start,true)==null,"start: "+Engine.validate(start,true));
        Engine.Position position=new Engine.Position(start);
        long hash=position.key;
        int eval=position.eval;
        long[] expected={1,44,1920,79666,3290240};
        for (int d=1; d<=4; d++) {
            long n=perft(position,1,d,new int[5][128]);
            System.out.println("perft "+d+"  "+n);
            ok(n==expected[d],"perft failed at "+d);
            ok(position.key==hash && position.eval==eval && position.kr==85 && position.kb==4 &&
               position.units==12,"position not restored");
        }
        ok(!Engine.legal(start,true,81,88),"rook cannot jump");
        ok(Engine.legal(start,true,70,7),"cannon with one screen");
        ok(!Engine.legal(start,true,70,25),"cannon with no screen");
        ok(Engine.legal(start,true,70,34),"cannon may slide before screen");
        ok(!Engine.legal(start,true,70,16),"cannon cannot jump into empty square");
        ok(!Engine.legal(start,true,56,55),"pawn before crossing");
        ok(Engine.legal(start,true,56,47),"normal red pawn move");
        ok(!Engine.legal(start,false,56,47),"wrong side");
        ok(Engine.legal(start,true,83,67),"elephant move");
        ok(Engine.legal(start,true,84,76),"guard move");
        char[] blocked=start.clone();
        blocked[73]='P'; blocked[56]='.';
        ok(Engine.validate(blocked,true)!=null,"invalid pawn");
        blocked[73]='R'; blocked[81]='.';
        ok(!Engine.legal(blocked,true,82,65),"blocked leg");
        blocked[73]='.'; blocked[75]='R';
        ok(!Engine.legal(blocked,true,83,67),"blocked elephant eye");
        char[] kings=board("kK",4,85);
        ok(Engine.validate(kings,true)!=null,"facing kings");
        kings[40]='P';
        ok(Engine.validate(kings,true)==null,"valid passed pawn");
        ok(!Engine.legal(kings,true,40,41),"exposed king");
        kings[49]='r';
        ok(Engine.validate(kings,true)==null,"checked king");
        ok(Engine.validate(kings,false)!=null,"wrong checked side");
        ok(!Engine.legal(kings,true,40,39),"must escape check");
        ok(Engine.legal(kings,true,85,84),"king escapes check");
        ok(Engine.validate(board("kKB",4,84,38),true)!=null,"elephant cannot cross river");
        ok(Engine.validate(board("kKA",4,84,85),true)!=null,"guard wrong square");
        ok(Engine.validate(board("kKPP",4,84,54,45),true)!=null,"duplicate pawn");
        ok(Engine.validate(board("kK?",4,84,44),true)!=null,"unrecognized");
        ok(Engine.validate(board("kKp",4,84,49),true)==null,"crossed pawn");
        ok(Engine.validate(board("kKp",4,84,49),false)==null,"black to move");
        ok(Engine.legal(board("kKp",4,84,49),false,49,50),"black pawn horizontal");
        ok(!Engine.legal(board("kKp",4,84,49),false,49,40),"black pawn backward");
        Engine.Result red=Engine.best(start,true,100);
        ok(red.text.equals("炮二平五") && red.from==70 && red.to==67,"red book");
        apply(start,red.from,red.to);
        Engine.Result black=Engine.best(start,false,100);
        ok(black.text.equals("马8进7") && black.from==7 && black.to==24,"black book");
        char[] mate=board("kKRR",4,84,9,17);
        Engine.Result win=Engine.best(mate,true,200);
        ok(win!=null && win.score>=28990,"mate in one");
        ok(Engine.legal(mate,true,win.from,win.to),"legal mate");
        apply(mate,win.from,win.to);
        ok(Engine.best(mate,false,20)==null && Engine.validate(mate,false)==null,"checkmate recognized");
        char[] stale=board("kKR",4,84,14);
        ok(Engine.validate(stale,false)==null && Engine.best(stale,false,20)==null,"stalemate");
        // A short, deterministic random playout exercises position restoration and validity.
        Random rand=new Random(32457);
        char[] play=INITIAL.toCharArray();
        boolean redTurn=true;
        int ply=0;
        for (;ply<100;ply++) {
            char[] before=play.clone();
            Engine.Result suggestion=Engine.best(play,redTurn,5);
            ok(Arrays.equals(play,before),"best mutated caller");
            Engine.Position p=new Engine.Position(play);
            int side=redTurn?1:-1;
            int[] moves=new int[128];
            int n=p.generate(side,moves,false), legal=0;
            for (int i=0;i<n;i++) {
                int mv=moves[i], cap=p.make(mv);
                if (!p.inCheck(side)) moves[legal++]=mv;
                p.undo(mv,cap);
            }
            if (legal==0) { ok(suggestion==null,"no move"); break; }
            ok(suggestion!=null && Engine.legal(play,redTurn,suggestion.from,suggestion.to),"illegal suggestion");
            int chosen=moves[rand.nextInt(legal)];
            apply(play,chosen>>7,chosen&127);
            redTurn=!redTurn;
            ok(Engine.validate(play,redTurn)==null,"invalid after "+ply+" halfmoves");
        }
        char[] mid=INITIAL.toCharArray();
        apply(mid,54,45);
        long startTime=System.nanoTime();
        Engine.Result move=Engine.best(mid,false,500);
        long ms=(System.nanoTime()-startTime)/1000000;
        ok(Engine.legal(mid,false,move.from,move.to),"legal middlegame recommendation");
        ok(ms<1500,"time budget");
        System.out.println("500 ms search: "+move.text+" depth "+move.depth+" score "+move.score+" took "+ms+" ms");
        System.out.println("EngineTest passed: "+assertions+" checks.");
    }
}
