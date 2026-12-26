package cn.yiju.xiangqi;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class MatchBench {
 static final String INITIAL="rnbakabnr........."+".c.....c.p.p.p.p.p"+".................."+"P.P.P.P.P.C.....C."+".........RNBAKABNR";
 static final String[] OPEN = {
   "h2e2 h9g7 h0g2 i9h9 i0h0 b9c7 c3c4 g6g5 b0c2 h7i7",
   "c3c4 b7c7 h2e2 h9g7 h0g2 g6g5",
   "c0e2 g6g5 h0g2 b9c7 c3c4 h9g7",
   "h2e2 b7e7 h0g2 b9c7 i0h0 a9b9 b0c2 h9g7",
   "a3a4 g6g5 a4a5 a6a5 a0a5 h9g7",
   "b0a2 h7e7 a0b0 h9g7 b2b6 b9c7",
   "b2b9 a9b9 h0g2 b7e7 c0e2 h9g7",
   "c3c4 h7e7 c4c5 c6c5 b0c2 b9c7"
 };
 static final String[] NAME={"Central cannon","Vanguard pawn","Flying elephant",
   "Opposing cannons","Flank rook sortie","Edge horse","Cannon for horse","Early pawn concession"};
 static final int MAXPLY=180;
 static int budget;
 static int pikWins, javaWins, unresolved;
 static final List<Long> javaTimes=new ArrayList<>(), pikaTimes=new ArrayList<>();
 static final Locale L=Locale.ROOT;
 static int sq(String s, int off){
   int x=s.charAt(off)-'a',y=9-(s.charAt(off+1)-'0');
   if (x<0 || x>8 || y<0 || y>9) throw new IllegalArgumentException("Bad square: "+s);
   return y*9+x;
 }
 static String usq(int x){return ""+(char)('a'+x%9)+(char)('9'-x/9);}
 static String fen(char[] b,boolean red){
   StringBuilder s=new StringBuilder();
   for(int y=0;y<10;y++){
     if(y>0)s.append('/');
     int blanks=0;
     for(int x=0;x<9;x++){
       char p=b[x+9*y];
       if(p=='.'){blanks++;continue;}
       if(blanks>0)s.append(blanks);
       blanks=0;
       s.append(p);
     }
     if(blanks>0)s.append(blanks);
   }
   return s.append(red?" w - - 0 1":" b - - 0 1").toString();
 }
 static boolean apply(char[] b,boolean red,String mv){
   if(mv==null || mv.length()!=4) throw new AssertionError("Bad move: "+mv);
   int from=sq(mv,0),to=sq(mv,2);
   if(!Engine.legal(b,red,from,to)) throw new AssertionError("Illegal "+mv+" FEN="+fen(b,red));
   boolean capture=b[to]!='.';
   b[to]=b[from]; b[from]='.';
   String e=Engine.validate(b,!red);
   if(e!=null) throw new AssertionError("Invalid position "+fen(b,!red)+" "+e);
   return capture;
 }
 static char[] setup(int index){
   char[] b=INITIAL.toCharArray();
   boolean red=true;
   for(String m:OPEN[index].split(" ")){apply(b,red,m);red=!red;}
   if(!red)throw new AssertionError("Odd opening length");
   return b;
 }
 static int terminal(char[] b,boolean red){
   Engine.Position p=new Engine.Position(b); int side=red?1:-1;
   int[] all=new int[128]; int n=p.generate(side,all,false);
   for(int i=0;i<n;i++){
     int cap=p.make(all[i]);
     boolean legal=!p.inCheck(side); p.undo(all[i],cap);
     if(legal)return 0;
   }
   return p.inCheck(side)?1:2;
 }
 static final class UCI implements AutoCloseable {
   final Process process;
   final BufferedReader in;
   final PrintWriter out;
   final PrintWriter log;
   String id="",info="";
   UCI(String binary,String network) throws Exception {
     File exe=new File(binary).getCanonicalFile();
     File net=new File(network).getCanonicalFile();
     if(!exe.canExecute() || !net.canRead()) throw new IOException("Missing executable or model");
     log=new PrintWriter("uci.log","UTF-8");
     process=new ProcessBuilder(exe.getAbsolutePath()).redirectErrorStream(true).start();
     in=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8));
     out=new PrintWriter(new OutputStreamWriter(process.getOutputStream(),StandardCharsets.UTF_8),true);
     try {
       send("uci"); waitFor("uciok");
       send("setoption name Threads value 1");
       send("setoption name Hash value 16");
       send("setoption name EvalFile value "+network);
       ready();
       System.out.println("Engine: "+id+" / single-thread / 16 MiB hash / "+budget+" ms each");
     } catch(Exception e){ close(); throw e; }
   }
   void send(String s){log.println("> "+s);out.println(s);}
   String waitFor(String prefix)throws IOException{
     for(String s;(s=in.readLine())!=null;){
       log.println(s);
       if(s.startsWith("id name "))id=s.substring(8);
       if(s.startsWith("info depth "))info=s;
       if(s.startsWith("Unknown command") || s.startsWith("No such option") ||
           s.startsWith("info string ERROR") || s.startsWith("info string Error") || s.startsWith("error"))
           throw new IOException("Engine rejected request: "+s);
       if(s.startsWith(prefix)) {log.flush();return s;}
     }
     throw new EOFException("UCI stopped; see uci.log");
   }
   void ready()throws IOException{send("isready");waitFor("readyok");}
   void reset()throws IOException{send("ucinewgame");ready();}
   String choose(char[] b,boolean red)throws Exception{
     info="";
     send("position fen "+fen(b,red)); send("go movetime "+budget);
     return waitFor("bestmove ").split(" ")[1];
   }
   public void close()throws IOException{
     send("quit");
     try{ if(!process.waitFor(5,java.util.concurrent.TimeUnit.SECONDS))process.destroyForcibly();}
     catch(InterruptedException e){process.destroyForcibly();}
     log.close();out.close();in.close();
   }
 }
 static void game(UCI u,int index,boolean pikRed,PrintWriter record)throws Exception{
   u.reset();
   char[] b=setup(index);
   boolean red=true;
   int reversible=0,ply=0;
   Map<String,Integer> seen=new HashMap<>();
   String status;
   while(true){
     String position=fen(b,red);
     int terminal=terminal(b,red);
     if(terminal!=0){
       boolean pWins=red!=pikRed;
       status=(pWins?"Pikafish":"Java")+" "+(terminal==1?"checkmate":"stalemate");
       if(pWins)pikWins++;else javaWins++;
       break;
     }
     int count=seen.containsKey(position)?seen.get(position):0;
     if(count>=2 || reversible>=120 || ply>=MAXPLY){
       status="unresolved: "+(count>=2?"third occurrence":reversible>=120?"120 plies without capture":"ply cap");
       unresolved++;break;
     }
     seen.put(position,count+1);
     boolean pika=red==pikRed;
     long t=System.nanoTime();
     String move,detail;
     if(pika){
       move=u.choose(b,red);
       detail=u.info;
     }else{
       Engine.Result r=Engine.best(b,red,budget);
       if(r==null)throw new AssertionError("No Java reply to "+position);
       move=usq(r.from)+usq(r.to);
       detail="depth "+r.depth+" score "+r.score;
     }
     long elapsed=System.nanoTime()-t;
     (pika?pikaTimes:javaTimes).add(elapsed);
     boolean capture=apply(b,red,move);
     reversible=capture?0:reversible+1;
     ply++;
     record.printf(L,"%d\t%s\t%d\t%s\t%s\t%s\t%.3f\t%s\t%s%n",index+1,pikRed?"red":"black",ply,red?"red":"black",
          pika?"Pikafish":"Java",move,elapsed/1e6,position,detail);
     record.flush();
     red=!red;
   }
   System.out.printf(L,"Opening %d %s, Pika %s, %d post-opening plies: %s. Final FEN %s%n",
      index+1,NAME[index],pikRed?"red":"black",ply,status,fen(b,red));
 }
 static void stats(String name,List<Long> times){
   long n=0;for(long t:times)n+=t;
   Collections.sort(times);
   System.out.printf(L,"%s: %d plies, mean %.2f ms, median %.2f ms, p95 %.2f ms%n",
     name,times.size(),n/1e6/times.size(),(times.get(times.size()/2)+times.get((times.size()-1)/2))/2e6,times.get((int)(times.size()*.95))/1e6);
 }
 public static void main(String[] args)throws Exception{
   long start=System.nanoTime();
   for(int i=0;i<OPEN.length;i++)System.out.println("Opening "+(i+1)+" "+OPEN[i]+" -> "+fen(setup(i),true));
   if(args.length==0)return;
   budget=Integer.parseInt(args[2]);
   try (UCI u=new UCI(args[0],args[1]); PrintWriter log=new PrintWriter("games.tsv","UTF-8")) {
     log.println("opening\tpikaColor\tply\tside\tengine\tmove\telapsedMs\tbefore\tanalysis");
     for(int n=0;n<16;n++) Engine.best(setup(n%OPEN.length),true,budget);
     for(int i=0;i<OPEN.length;i++)apply(setup(i),true,u.choose(setup(i),true));
     long afterWarmup=System.nanoTime();
     for(int i=0;i<OPEN.length;i++){
       game(u,i,i%2==0,log);
       game(u,i,i%2!=0,log);
     }
     System.out.printf(L,"Pika W=%d L=%d unresolved=%d, %.2fs playing, %.2fs including warmup%n",pikWins,javaWins,unresolved,
       (System.nanoTime()-afterWarmup)/1e9,(System.nanoTime()-start)/1e9);
     stats("Pikafish",pikaTimes);stats("Java",javaTimes);
   }
 }
}
