package cn.yiju.xiangqi;

import java.util.Arrays;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Offline Xiangqi engine. White-space free, uncompressed FEN pieces in reading order,
 * black at top, '.' for empty. Search state belongs to one invocation.
 */
public final class Engine {
    private Engine() {}

    public static final class Result {
        public final int from, to, depth, score;
        public final String text;
        final boolean red;
        Result(char[] b, int move, int depth, int score) {
            this.from = move >> 7;
            this.to = move & 127;
            this.red = piece(b[from])>0;
            this.depth = depth;
            this.score = score; // relative to the side moving, roughly 100 per starting pawn
            this.text = notation(b, from, to);
        }
    }

    private static final int K=1, A=2, B=3, N=4, R=5, C=6, P=7;
    private static final int[] VALUE = {0, 25000, 210, 215, 430, 965, 460, 96};
    private static final String RED = ".KABNRCP", BLACK = ".kabnrcp";
    private static final String INITIAL =
        "rnbakabnr" + "........." + ".c.....c." + "p.p.p.p.p" + "........." +
        "........." + "P.P.P.P.P" + ".C.....C." + "........." + "RNBAKABNR";

    // Ordered nearest to farthest. For the short-range pieces, a destination's
    // high bits encode the optional horse leg or elephant eye, plus one.
    private static final int[][][] RAYS = new int[90][4][];
    private static final int[][][] STEP = new int[9][90][];
    private static final int[][] KNIGHT_ATTACKS = new int[90][];
    private static final int[][] PST = new int[15][90];
    private static final long[][] KEY = new long[15][90];
    private static final long TURN = 0x5d27b410cc8e2ab7L;
    private static final int MAX_MOVES = 128;

    private static boolean palace(int y, int x) {
        return (y <= 2 || y >= 7) && x >= 3 && x <= 5;
    }
    private static boolean guard(int y, int x) {
        return palace(y,x) && ((x + Math.min(y,9-y)) & 1) == 1;
    }
    private static boolean elephant(int y, int x) {
        int r = Math.min(y,9-y);
        return (r == 2 && x % 4 == 0) || ((r == 0 || r == 4) && x % 4 == 2);
    }
    private static int jump(int goal, int block) {
        return goal | ((block+1) << 7);
    }

    static {
        Random r = new Random(70207415L);
        int[] dx = {0,0,-1,1}, dy = {-1,1,0,0};
        for (int s=0; s<90; s++) {
            int x=s%9, y=s/9;
            for (int d=0; d<4; d++) {
                int[] a = new int[9]; int n=0;
                for (int i=x+dx[d], j=y+dy[d]; i>=0 && i<9 && j>=0 && j<10;
                     i+=dx[d], j+=dy[d]) a[n++] = j*9+i;
                RAYS[s][d] = Arrays.copyOf(a,n);
            }
            int[][] steps = new int[9][8];
            int[] count = new int[9], reverse = new int[8];
            int nr = 0;
            for (int t=0; t<90; t++) {
                int j=t/9, i=t%9, h=Math.abs(i-x), v=Math.abs(j-y);
                if (h+v==1 && palace(y,x) && palace(j,i)) steps[K][count[K]++] = t;
                if (h==1 && v==1 && guard(y,x) && guard(j,i)) steps[A][count[A]++] = t;
                if (h==2 && v==2 && elephant(y,x) && elephant(j,i) && y/5==j/5)
                    steps[B][count[B]++] = jump(t,(s+t)/2);
                if (h*v==2) {
                    int leg=(i-x)/2 + 9*((j-y)/2);
                    steps[N][count[N]++] = jump(t,s+leg);
                    reverse[nr++] = jump(t,t-leg);
                }
                if ((x==i && j==y-1) || (j==y && h==1 && y<=4)) steps[P][count[P]++] = t;
                if ((x==i && j==y+1) || (j==y && h==1 && y>=5)) steps[P+1][count[P+1]++] = t;
            }
            for (int k=1; k<=8; k++) STEP[k][s] = Arrays.copyOf(steps[k],count[k]);
            KNIGHT_ATTACKS[s] = Arrays.copyOf(reverse,nr);
            for (int k=1; k<=7; k++) {
                PST[k+7][s] = VALUE[k] + square(k,x,9-y);
                PST[7-k][s] = -VALUE[k] - square(k,x,y);
                KEY[k+7][s] = r.nextLong();
                KEY[7-k][s] = r.nextLong();
            }
        }
    }

    // y is the distance from the player's home rank.
    private static int square(int k, int x, int y) {
        int wing=Math.abs(x-4), center=4-wing;
        switch (k) {
            case P:
                if (y<5) return (y-3)*10 + ((wing==2 || wing==0) ? 6 : 0);
                return (y==9 ? 16 : 54 + (y-5)*8) + center*9 + (y>=7 && wing<=1 ? 24 : 0);
            case N:
                return center*8 + Math.min(y,9-y)*6 + (y>=5 ? 9 : 0)
                       - (wing==4 || y==0 || y==9 ? 19 : 0);
            case R: return center*3 + (y>0 ? 12 : 0) + ((y==5 || y==8) ? 14 : 0);
            case C: return center*3 + (y==2 || y==7 ? 8 : 0) + (wing==0 ? 7 : 0);
            case B: return wing==0 ? 13 : (wing==4 ? -7 : 0);
            case A: return wing==0 ? 10 : 0;
            case K: return -wing*15 - y*20;
            default: return 0;
        }
    }

    private static int piece(char c) {
        int n = RED.indexOf(c);
        if (n>=0) return n;
        n = BLACK.indexOf(c);
        return n<0 ? 99 : -n;
    }

    /** Returns null for a structurally consistent position, otherwise a short UI message. */
    public static String validate(char[] board, boolean red) {
        if (board==null || board.length!=90) return "棋盘应有 90 个交叉点";
        int[] counts = new int[15];
        int[] limit = {0,1,2,2,2,2,2,5};
        int pawnFiles = 0;
        for (int s=0; s<90; s++) {
            int p=piece(board[s]);
            if (p==0) continue;
            if (p==99) return "有未识别的棋子，请校正";
            int k=Math.abs(p), x=s%9, y=(p>0 ? 9-s/9 : s/9);
            if (++counts[p+7]>limit[k]) return (p>0?"红方":"黑方")+name(p)+"数量过多";
            if (k==K && (y>2 || !palace(y,x))) return "将帅应在各自九宫内，请核对朝向";
            if (k==A && (y>2 || !guard(y,x))) return "士或仕的位置不对";
            if (k==B && (y>4 || !elephant(y,x))) return "象或相的位置不对";
            if (k==P && y<5) {
                if (y<3 || (x&1)!=0) return "未过河的兵卒位置不对";
                int mask=1<<(x+(p>0?9:0));
                if ((pawnFiles & mask)!=0) return "未过河的同方兵卒不能同路";
                pawnFiles |= mask;
            }
        }
        if (counts[K+7]!=1 || counts[7-K]!=1) return "请确认棋盘上各有一个将和帅";
        Position pos=new Position(board);
        if (pos.kr%9==pos.kb%9) {
            int t=pos.kb+9;
            while (t<pos.kr && pos.b[t]==0) t+=9;
            if (t==pos.kr) return "将帅不能直接照面";
        }
        if (pos.inCheck(red?-1:1)) return red?"黑方正被将军，请核对行棋方":"红方正被将军，请核对行棋方";
        return null;
    }

    public static boolean legal(char[] board, boolean red, int from, int to) {
        if (from<0 || from>=90 || to<0 || to>=90 || from==to ||
                board==null || board.length!=90 || piece(board[from])*(red?1:-1)<=0 ||
                piece(board[to])*(red?1:-1)>0 || validate(board,red)!=null) return false;
        Position p=new Position(board);
        int side=red?1:-1;
        int[] buf = new int[MAX_MOVES];
        int num=p.generate(side,buf,false), m=(from<<7)|to;
        for (int i=0; i<num; i++) if (buf[i]==m) {
            p.make(m);
            return !p.inCheck(side);
        }
        return false;
    }

    public static Result best(char[] board, boolean red, int millis) {
        if (validate(board,red)!=null) return null;
        int book=book(board,red);
        if (book!=0 && legal(board,red,book>>7,book&127)) return new Result(board,book,0,0);
        return new Search(board,Math.max(1,Math.min(60000,millis))).run(board,red?1:-1);
    }

    // Board validity is checked before invoking the native engine.
    static int countLegal(char[] board,boolean red,int limit) {
        Position p=new Position(board);
        int[] moves=new int[MAX_MOVES];
        int side=red?1:-1, n=p.generate(side,moves,false),count=0;
        for(int i=0;i<n && count<limit;i++){
            int cap=p.make(moves[i]);
            if(!p.inCheck(side))count++;
            p.undo(moves[i],cap);
        }
        return count;
    }

    static int mateMoves(int score) {
        int plies=MATE-Math.abs(score);
        return plies>0 && plies<MAX_PLY ? Integer.signum(score)*((plies+1)/2) : 0;
    }

    /** Search each distinct root move on a single clock, with a shared transposition table. */
    static Result[][] variations(char[] board,boolean red,int millis,int limit,
                                 BooleanSupplier cancelled,Consumer<Result[][]> update) {
        if(validate(board,red)!=null)return new Result[0][];
        Search s=new Search(board,Math.max(1,Math.min(60000,millis)));
        s.cancelled=cancelled;
        return s.multiple(board,red?1:-1,limit,update);
    }

    private static final int[][] OPENINGS = {
        // Central cannon against screen horses, plus alternatives for either side.
        {70,67, 7,24, 88,69, 8,7, 89,88, 1,20, 56,47, 33,42, 82,65, 25,26},
        {70,67, 1,20, 88,69, 7,24, 89,88},
        {70,67, 25,22, 88,69, 7,24, 89,88},
        {70,67, 19,22, 88,69, 1,20, 89,88},
        {60,51, 25,24, 64,67, 1,20, 82,65},
        {88,69, 33,42, 64,67, 1,20, 82,65},
        {83,67, 33,42, 88,69, 1,20, 56,47}
    };
    private static int mirror(int i, boolean flip) { return flip?i+8-2*(i%9):i; }
    private static int book(char[] b, boolean red) {
        for (int[] line:OPENINGS) {
            for (int f=0; f<=1; f++) {
                char[] a=INITIAL.toCharArray();
                for (int n=0; n<line.length; n+=2) {
                    int src=mirror(line[n],f!=0), dst=mirror(line[n+1],f!=0);
                    if (((n&2)==0)==red && Arrays.equals(a,b)) return (src<<7)|dst;
                    a[dst]=a[src]; a[src]='.';
                }
            }
        }
        return 0;
    }

    private static String name(int p) {
        return String.valueOf((p>0?"·帅仕相马车炮兵":"·将士象马车炮卒").charAt(Math.abs(p)));
    }
    private static String digit(boolean red, int n) {
        return red?String.valueOf("〇一二三四五六七八九".charAt(n)):Integer.toString(n);
    }
    private static String file(boolean red, int square) {
        return digit(red,red ? 9-square%9 : 1+square%9);
    }
    private static String notation(char[] b, int src, int dst) {
        int p=piece(b[src]), k=Math.abs(p);
        boolean red=p>0;
        int dy=(dst/9-src/9)*(red?-1:1);
        String who=name(p)+file(red,src);
        if (k==P || k==C || k==N || k==R) {
            int total=0, front=0;
            for (int i=src%9; i<90; i+=9) if (b[i]==b[src]) {
                total++;
                if (red?i<src:i>src) front++;
            }
            if (total>1) {
                String order = front==0?"前":(front==total-1?"后":(total==3?"中":digit(red,front+1)));
                boolean duplicate=false;
                if (k==P) for (int col=0; col<9; col++) if (col!=src%9) {
                    int count=0;
                    for (int i=col; i<90; i+=9) if (b[i]==b[src] && ++count>1) duplicate=true;
                }
                who=order+(duplicate?file(red,src):name(p));
            }
        }
        return who+(dy==0?"平":(dy>0?"进":"退"))+
                (src%9==dst%9 ? digit(red,Math.abs(dy)) : file(red,dst));
    }

    static final class Position {
        final int[] b=new int[90];
        int kr,kb,eval,units;
        long key;
        Position(char[] board) {
            for (int i=0; i<90; i++) {
                int p=b[i]=piece(board[i]);
                if (p==0) continue;
                if (p==K) kr=i;
                if (p==-K) kb=i;
                if (Math.abs(p)>=N && Math.abs(p)<=C) units++;
                eval+=PST[p+7][i];
                key^=KEY[p+7][i];
            }
        }

        boolean inCheck(int side) {
            int s=side>0?kr:kb;
            int t=s-9*side;
            if (t>=0 && t<90 && b[t]==-side*P) return true;
            // The king is always inside its own palace; an enemy adjacent pawn has crossed.
            if (b[s+1]==-side*P || b[s-1]==-side*P) return true;
            for (int a:KNIGHT_ATTACKS[s])
                if (b[a&127]==-side*N && b[(a>>7)-1]==0) return true;
            for (int[] ray:RAYS[s]) {
                boolean screen=false;
                for (int q:ray) {
                    int p=b[q];
                    if (p==0) continue;
                    if (screen) {
                        if (p==-side*C) return true;
                        break;
                    }
                    if (p==-side*R || p==-side*K) return true;
                    screen=true;
                }
            }
            return false;
        }

        int generate(int side,int[] out,boolean captures) {
            int n=0;
            for (int s=0; s<90; s++) {
                int k=b[s]*side;
                if (k<=0) continue;
                int prefix=s<<7;
                if (k==R || k==C) {
                    for (int[] ray:RAYS[s]) {
                        boolean screen=false;
                        for (int t:ray) {
                            int dst=b[t]*side;
                            if (dst==0) {
                                if (!captures && !screen) out[n++]=prefix|t;
                            } else if (k==C && !screen) screen=true;
                            else {
                                if (dst<0 && dst!=-K) out[n++]=prefix|t;
                                break;
                            }
                        }
                    }
                } else {
                    for (int option:STEP[k==P && side<0 ? P+1 : k][s]) {
                        int t=option&127, dst=b[t]*side;
                        if (dst>0 || dst==-K || (captures && dst==0)) continue;
                        if (option>127 && b[(option>>7)-1]!=0) continue;
                        out[n++]=prefix|t;
                    }
                }
            }
            return n;
        }

        int make(int move) {
            int s=move>>7,t=move&127,p=b[s],cap=b[t];
            b[t]=p; b[s]=0;
            if (p==K) kr=t;
            if (p==-K) kb=t;
            if (Math.abs(cap)>=N && Math.abs(cap)<=C) units--;
            eval+=PST[p+7][t]-PST[p+7][s]-PST[cap+7][t];
            key^=KEY[p+7][s]^KEY[p+7][t]^KEY[cap+7][t];
            return cap;
        }
        void undo(int move,int cap) {
            int s=move>>7,t=move&127,p=b[t];
            b[s]=p; b[t]=cap;
            if (p==K) kr=s;
            if (p==-K) kb=s;
            if (Math.abs(cap)>=N && Math.abs(cap)<=C) units++;
            eval-=PST[p+7][t]-PST[p+7][s]-PST[cap+7][t];
            key^=KEY[p+7][s]^KEY[p+7][t]^KEY[cap+7][t];
        }
        int evaluate(int side) {
            int v=eval;
            for (int s=0; s<90; s++) {
                int p=b[s];
                if (p==0) continue;
                int k=Math.abs(p), sign=p>0?1:-1;
                if (k==N) {
                    int mobility=0;
                    for (int a:STEP[N][s])
                        if (b[(a>>7)-1]==0 && b[a&127]*sign<=0) mobility++;
                    v+=sign*((mobility-4)*6 + (units<=5?17:0));
                } else if (k==C && units<=5) v-=sign*24;
                else if (k==R) {
                    int mobility=0;
                    for (int[] ray:RAYS[s]) for (int t:ray) {
                        if (b[t]!=0) break;
                        mobility++;
                    }
                    v+=sign*(mobility-6)*3;
                } else if (k==P && units<=5) {
                    int king=sign>0?kb:kr;
                    int distance=Math.abs(s%9-king%9)+Math.abs(s/9-king/9);
                    v+=sign*Math.max(0,8-distance)*9;
                }
            }
            return side*v+7;
        }
    }

    private static final int MATE=29000, INF=30000, MAX_PLY=64, TABLE=65536;
    private static final int EXACT=1, UPPER=2, LOWER=3;

    private static final class Search {
        final Position pos;
        final long start;
        final long limit;
        final long[] keys=new long[TABLE], line=new long[MAX_PLY];
        final int[] moves=new int[TABLE], values=new int[TABLE];
        final byte[] depths=new byte[TABLE], flags=new byte[TABLE];
        final int[][] buf=new int[MAX_PLY][MAX_MOVES], order=new int[MAX_PLY][MAX_MOVES];
        final int[] first=new int[MAX_PLY], second=new int[MAX_PLY];
        final int[][] history=new int[2][90<<7];
        boolean stop;
        int nodes,rootMove;
        BooleanSupplier cancelled;
        int[] excluded;
        int excludedCount;

        Search(char[] board, int millis) {
            start=System.nanoTime();
            limit=millis*1000000L;
            pos=new Position(board);
        }
        boolean expired() {
            return System.nanoTime()-start>=limit || Thread.currentThread().isInterrupted()
                    || (cancelled!=null && cancelled.getAsBoolean());
        }
        Result[][] multiple(char[] board,int side,int limit,Consumer<Result[][]> update) {
            int n=pos.generate(side,buf[0],false), count=0;
            Result[] initial=new Result[n];
            for(int i=0;i<n;i++){
                int m=buf[0][i], cap=pos.make(m);
                if(!pos.inCheck(side))initial[count++]=new Result(board,m,0,-pos.evaluate(-side));
                pos.undo(m,cap);
            }
            Arrays.sort(initial,0,count,(a,b)->Integer.compare(b.score,a.score));
            int wanted=Math.min(count,limit);
            Result[][] answer=new Result[wanted][];
            if(wanted==0)return answer;
            for(int i=0;i<wanted;i++)answer[i]=new Result[]{initial[i]};
            excluded=new int[wanted];
            long notify=start+100_000_000L;
            for(int depth=1;depth<=28 && !expired();depth++){
                Result[][] ranked=new Result[wanted][];
                for(excludedCount=0;excludedCount<wanted;excludedCount++){
                    rootMove=0;
                    int score=search(side,depth,0,-INF,INF,false);
                    if(stop || rootMove==0)return answer;
                    excluded[excludedCount]=rootMove;
                    ranked[excludedCount]=principal(board,side,new Result(board,rootMove,depth,score));
                }
                // A time-out half way through an iteration must not mix old and new ranks.
                answer=ranked;
                if(mateMoves(answer[0][0].score)!=0)break;
                if(System.nanoTime()>=notify){
                    update.accept(answer);
                    notify=System.nanoTime()+800_000_000L;
                }
            }
            return answer;
        }
        private Result[] principal(char[] board,int side,Result root) {
            Result[] pv=new Result[Math.min(root.depth,4)];
            pv[0]=root;
            char[] copy=board.clone();
            int size=1;
            while(size<pv.length){
                Result last=pv[size-1];
                copy[last.to]=copy[last.from];
                copy[last.from]='.';
                side=-side;
                long key=new Position(copy).key^(side<0?TURN:0L);
                int index=(int)key&(TABLE-1), m=moves[index];
                if(keys[index]!=key || flags[index]!=EXACT || depths[index]<root.depth-size ||
                        !legal(copy,side>0,m>>7,m&127))break;
                pv[size++]=new Result(copy,m,depths[index],values[index]);
            }
            return Arrays.copyOf(pv,size);
        }
        private boolean excluded(int m) {
            for(int i=0;i<excludedCount;i++)if(m==excluded[i])return true;
            return false;
        }
        Result run(char[] board,int side) {
            int n=pos.generate(side,buf[0],false), fallback=0, count=0;
            int base=-INF;
            for (int i=0; i<n; i++) {
                int m=buf[0][i], c=pos.make(m);
                if (!pos.inCheck(side)) {
                    count++;
                    int v=-pos.evaluate(-side);
                    if (v>base) { base=v; fallback=m; }
                }
                pos.undo(m,c);
            }
            if (fallback==0) return null;
            Result answer=new Result(board,fallback,0,base);
            if (count==1) return answer;
            for (int depth=1; depth<=28 && !expired(); depth++) {
                rootMove=0;
                int score=search(side,depth,0,-INF,INF,false);
                if (stop || rootMove==0) break;
                answer=new Result(board,rootMove,depth,score);
                if (Math.abs(score)>MATE-MAX_PLY) break;
            }
            return answer;
        }
        int priority(int m,int hash,int ply,int side) {
            if (m==hash) return 3000000;
            int cap=Math.abs(pos.b[m&127]);
            if (cap!=0) return 2000000+VALUE[cap]*32-VALUE[Math.abs(pos.b[m>>7])];
            if (m==first[ply]) return 1500000;
            if (m==second[ply]) return 1400000;
            return history[side>0?0:1][m];
        }
        // Iterative deepening PVS. At leaves extend all captures and every check evasion.
        int search(int side,int depth,int ply,int alpha,int beta,boolean allowNull) {
            if ((++nodes&255)==0 && expired()) stop=true;
            if (stop) return 0;
            if (ply>=MAX_PLY-1) return pos.evaluate(side);
            long key=pos.key^(side<0?TURN:0L);
            for (int i=ply-2; i>=0; i-=2) if (line[i]==key) return 0;
            line[ply]=key;
            boolean check=pos.inCheck(side);
            boolean quiet=depth<=0;
            int original=alpha, best=-INF, bestMove=0, hash=0;
            int index=(int)key&(TABLE-1);
            if (!quiet && keys[index]==key) {
                hash=moves[index];
                if (ply>0 && depths[index]>=depth) {
                    int value=values[index];
                    if (value>MATE-MAX_PLY) value-=ply;
                    if (value<-MATE+MAX_PLY) value+=ply;
                    if (flags[index]==EXACT || (flags[index]==LOWER && value>=beta) ||
                            (flags[index]==UPPER && value<=alpha)) return value;
                }
            }
            if (quiet && !check) {
                best=pos.evaluate(side);
                if (best>=beta || depth<=-10) return best;
                if (best>alpha) alpha=best;
            }
            if (allowNull && depth>=4 && !check && beta==alpha+1 &&
                    pos.units>=6 && pos.eval*side>=beta && Math.abs(beta)<MATE-MAX_PLY) {
                int val=-search(-side,depth-3,ply+1,-beta,1-beta,false);
                if (stop) return 0;
                if (val>=beta) return val;
            }
            int[] mvs=buf[ply], ranks=order[ply];
            int n=pos.generate(side,mvs,quiet && !check), legal=0;
            for (int i=0; i<n; i++) ranks[i]=priority(mvs[i],hash,ply,side);
            for (int i=0; i<n; i++) {
                int peak=i;
                for (int j=i+1; j<n; j++) if (ranks[j]>ranks[peak]) peak=j;
                int m=mvs[peak];
                mvs[peak]=mvs[i]; ranks[peak]=ranks[i];
                if(ply==0 && excluded(m))continue;
                int cap=pos.make(m);
                if (pos.inCheck(side)) { pos.undo(m,cap); continue; }
                legal++;
                int val;
                if (legal==1 || quiet) val=-search(-side,depth-1,ply+1,-beta,-alpha,true);
                else {
                    boolean reduce=depth>=3 && legal>5 && ply>0 && cap==0 && !check &&
                            m!=first[ply] && m!=second[ply] && !pos.inCheck(-side);
                    val=-search(-side,depth-(reduce?2:1),ply+1,-alpha-1,-alpha,true);
                    if (!stop && reduce && val>alpha)
                        val=-search(-side,depth-1,ply+1,-alpha-1,-alpha,true);
                    if (!stop && val>alpha && val<beta)
                        val=-search(-side,depth-1,ply+1,-beta,-alpha,true);
                }
                pos.undo(m,cap);
                if (stop) return 0;
                if (val>best) {
                    best=val; bestMove=m;
                    if (ply==0) rootMove=m;
                }
                if (val>alpha) alpha=val;
                if (alpha>=beta) {
                    if (cap==0 && !quiet) {
                        if (first[ply]!=m) { second[ply]=first[ply]; first[ply]=m; }
                        int[] h=history[side>0?0:1];
                        h[m]=Math.min(1000000,h[m]+depth*depth);
                    }
                    break;
                }
            }
            // In Xiangqi, a side with no legal moves loses even if it is not in check.
            if (legal==0 && (!quiet || check)) return -MATE+ply;
            // A restricted root score cannot be reused for the unrestricted position.
            if (!quiet && (ply!=0 || excludedCount==0)) {
                keys[index]=key;
                moves[index]=bestMove;
                depths[index]=(byte)depth;
                flags[index]=(byte)(best>=beta?LOWER:(best<=original?UPPER:EXACT));
                values[index]=best>MATE-MAX_PLY?best+ply:(best<-MATE+MAX_PLY?best-ply:best);
            }
            return best;
        }
    }
}
