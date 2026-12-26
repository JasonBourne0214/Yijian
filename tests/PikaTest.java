package cn.yiju.xiangqi;
import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
public final class PikaTest {
    static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    static char[] board(String fen){
        StringBuilder b=new StringBuilder();
        for(char p:fen.toCharArray())if(p>='1'&&p<='9'){for(int i=0;i<p-'0';i++)b.append('.');}
            else if(p!='/')b.append(p);
        return b.toString().toCharArray();
    }
    static void verify(Pika.Report report,char[] board,boolean red){
        check(report.choices.length==Engine.countLegal(board,red,3),"expected all legal ranks up to 3");
        HashSet<Integer> roots=new HashSet<>();
        for(Pika.Choice c:report.choices){
            check(c.move==c.pv[0] && roots.add(c.move.from*90+c.move.to),"distinct root moves");
            char[] b=board.clone();
            boolean turn=red;
            for(Engine.Result r:c.pv){
                check(r.red==turn && Engine.legal(b,turn,r.from,r.to),"illegal continuation "+r.text);
                b[r.to]=b[r.from];b[r.from]='.';turn=!turn;
            }
        }
    }
    static void scores(char[] b){
        Pika.Lines lines=new Pika.Lines(3);
        lines.add("info depth 14 multipv 1 score cp 38 nodes 221 pv h2e2 h9g7");
        lines.add("info depth 14 multipv 2 score cp 0 nodes 221 pv b2e2 b9c7");
        check(lines.report(b,true,null)==null,"do not publish a partial set");
        lines.add("info depth 14 multipv 3 score cp -5 nodes 221 pv h0g2 h9g7");
        Pika.Report r=lines.report(b,true,null);
        verify(r,b,true);
        check(r.evaluation().equals("红优 38 分") && r.move.depth==14 && r.nodes==221,"red advantage");
        check(r.choices[1].evaluation().equals("均势"),"zero");
        check(r.choices[2].evaluation().equals("黑优 5 分"),"red losing");
        check(lines.report(b,true,"b2e2").evaluation().equals("均势"),"bestmove keeps its own score");
        check(lines.report(b,true,"a0a1")==null,"no invented score for an unknown bestmove");
        lines.add("info depth 15 multipv 1 score cp 9 nodes 245 pv b2e2 h9g7 b0c2");
        Pika.Report stopped=lines.report(b,true,"b2e2");
        verify(stopped,b,true);
        check(stopped.choices.length==3 && stopped.move.from==64 && stopped.move.score==9,
                "stop between ranks preserves three distinct legal choices");
        lines.add("info depth 15 multipv 2 score cp 7 nodes 245 pv h2e2 h9g7 h0g2");
        lines.add("info depth 15 multipv 3 score cp -12 nodes 245 pv h0g2 h9g7");
        lines.add("info depth 16 multipv 1 score cp 11 lowerbound nodes 330 pv h2e2");
        lines.add("info depth 16 multipv 2 score cp 8 upperbound nodes 330 pv b2e2");
        lines.add("info depth 16 multipv 3 score mate -3 nodes 330 pv h0g2");
        for(String best:new String[]{null,"h2e2"}){
            r=lines.report(b,true,best);
            verify(r,b,true);
            check(r.nodes==330 && r.move.depth==15 && r.evaluation().equals("红优 7 分") &&
                    r.choices[0].pv.length==3 && r.line.contains("马二进三"),"preserve score, PV and actual depth");
            check(r.choices[1].evaluation().equals("红优 9 分") && r.choices[1].line.contains("马八进七"),
                    "keep latest exact by move, not by rank");
            check(r.choices[2].evaluation().equals("黑方 3 步杀") && r.choices[2].move.depth==16,
                    "exact mate takes precedence");
        }
        lines=new Pika.Lines(3);
        lines.add("info depth 15 multipv 1 score mate 2 nodes 430 pv h9g7 h2e2");
        lines.add("info depth 15 multipv 2 score cp -45 nodes 430 pv b9c7 b2e2");
        lines.add("info depth 14 multipv 3 score mate -3 nodes 430 pv b7e7 h0g2");
        r=lines.report(b,false,"h9g7");
        verify(r,b,false);
        check(r.evaluation().equals("黑方 2 步杀"),"black mate");
        check(r.choices[1].evaluation().equals("红优 45 分"),"black losing");
        check(r.choices[2].evaluation().equals("红方 3 步杀"),"negative mate");
        lines.add("info depth 16 multipv 1 score cp 6 lowerbound nodes 489 pv h9g7");
        lines.add("info depth 16 multipv 2 score mate 2 lowerbound nodes 489 pv b9c7");
        lines.add("info depth 16 multipv 3 score mate -3 lowerbound nodes 489 pv b7e7");
        r=lines.report(b,false,"h9g7");
        check(r.evaluation().equals("黑优 ≥6 分"),"stale mate is not restored");
        check(r.choices[1].evaluation().equals("黑方 ≤2 步杀"),"current mate is not replaced");
        lines=new Pika.Lines(3);
        lines.add("info depth 16 multipv 1 score cp 6 lowerbound nodes 519 pv h9g7");
        lines.add("info depth 16 multipv 2 score cp 5 upperbound nodes 519 pv b9c7");
        lines.add("info depth 16 multipv 3 score mate -3 lowerbound nodes 519 pv b7e7");
        r=lines.report(b,false,"h9g7");
        check(r.evaluation().equals("黑优 ≥6 分"),"black positive lower bound");
        check(r.choices[1].evaluation().equals("红方 ≥-5 分"),"bound crosses zero");
        check(r.choices[2].evaluation().equals("杀棋待定"),"unproven mate");
        lines.add("info depth 17 multipv 1 score cp 16 nodes 770 pv h2e2 h9g7 x");
        lines.add("info depth 17 multipv 2 score cp 15 nodes 770 pv h2e2");
        lines.add("info depth 17 multipv 3 score cp 10 nodes 770 pv x9y0");
        r=lines.report(b,true,"h2e2");
        check(r.choices.length==1 && r.choices[0].pv.length==2,"reject duplicate/illegal PV");
        System.out.println("PikaTest MultiPV, scores, bounds, mate orientation and legal continuations OK");
    }
    static void fallback(char[] start){
        char[] b=start.clone();
        for(boolean red:new boolean[]{true,false}){
            Pika.Report r=Pika.fallback(b,red,180,new Pika.Ticket(),ignored->{});
            verify(r,b,red);
            check(!r.nativeSearch && Arrays.equals(b,start),"fallback board unchanged");
        }
        char[] mate=board("4k4/R7R/9/9/9/9/9/9/9/3K5");
        Pika.Report r=Pika.fallback(mate,true,300,new Pika.Ticket(),ignored->{});
        verify(r,mate,true);
        check(r.evaluation().equals("红方 1 步杀"),"fallback one move mate");
        mate[r.move.to]=mate[r.move.from];mate[r.move.from]='.';
        r=Pika.fallback(mate,false,100,new Pika.Ticket(),ignored->{});
        check(r.choices.length==0 && r.move==null,"fallback terminal board");
        System.out.println("PikaTest Java fallback MultiPV, mate and terminal board OK");
    }
    public static void main(String[] args)throws Exception{
        String start="rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR";
        char[] b=board(start);
        check(Pika.fen(b,true).equals(start+" w - - 0 1"),"red FEN");
        check(Pika.fen(b,false).equals(start+" b - - 0 1"),"black FEN");
        check(Pika.parse(b,true,"h2e2",5,0).text.equals("炮二平五"),"red move");
        check(Pika.parse(b,false,"h9g7",5,0).text.equals("马8进7"),"black move");
        for(String m:new String[]{"h2h8","i9a0","a0j2","a2a1","e0e7","9999","0000","(none)"})
            check(Pika.parse(b,true,m,0,0)==null,"bad move "+m);
        System.out.println("PikaTest FEN, coordinates, notation and invalid moves OK");
        scores(b);
        fallback(b);
        if(args.length<2)return;
        Pika.Ticket t=new Pika.Ticket();
        try(Pika c=new Pika(new File(args[0]),Arrays.copyOfRange(args,1,args.length),3,64,t)){
            char[] puzzle=board("3aka3/5P3/4b4/r3N4/9/8R/9/2n6/9/4KA3");
            int[] f={14,4,31,5,53,27,50},to={5,5,24,14,50,32,32};
            for(int i=0;i<8;i++){
                Pika.Report r=c.search(puzzle,(i&1)==0,550,t,ignored->{});
                verify(r,puzzle,(i&1)==0);
                if(i==7){check(r.move==null,"checkmate");break;}
                check(r.nativeSearch && r.move!=null && r.move.from==f[i] && r.move.to==to[i],"move "+i);
                if(i==0)check(r.mate==4 && r.line.contains("马五进三"),"mate PV");
                check(r.evaluation().equals("红方 "+((8-i)/2)+" 步杀"),"mate sign or distance "+i+" "+r.evaluation());
                System.out.println(r.details()+"  "+r.evaluation()+"  "+r.move.text+"  "+r.line);
                puzzle[to[i]]=puzzle[f[i]];puzzle[f[i]]='.';
            }
            long clock=Pika.now();
            Pika.Report r=c.search(b,true,15000,t,s->{if(Pika.now()-clock>350)t.stop=true;});
            check(Pika.now()-clock<6500&&t.stop&&r.move!=null&&r.nodes>0,"stop");
            verify(r,b,true);
            Pika.Ticket background=new Pika.Ticket();
            long startSearch=Pika.now();
            long[] preview={0};
            Pika.Report cancelled=c.search(b,true,60000,background,new Pika.Progress(){
                public void update(String ignored){}
                public void interim(Pika.Report report){
                    preview[0]=Pika.now()-startSearch;
                    verify(report,b,true);
                    background.cancel();
                }
            });
            long elapsed=Pika.now()-startSearch;
            check(cancelled==null && c.alive() && preview[0]>0 && elapsed<2500,"prompt cancellation");
            System.out.println("PikaTest first three choices in "+preview[0]+"ms; cancelled in "+(elapsed-preview[0])+"ms");
            Pika.Report next=c.search(b,false,250,new Pika.Ticket(),ignored->{});
            verify(next,b,false);
            check(next.move!=null&&Engine.legal(b,false,next.move.from,next.move.to),"reuse and black side");
            System.out.println("PikaTest NNUE, 7 plies, checkmate, stop, reuse and black side OK");
        }
    }
}
