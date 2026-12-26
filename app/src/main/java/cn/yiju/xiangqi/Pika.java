package cn.yiju.xiangqi;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.concurrent.*;

/** Android-independent UCI transport. All requests are serialized on one worker. */
final class Pika implements Closeable {
    static final class Ticket {
        volatile boolean stop, cancelled;
        void cancel(){cancelled=true;stop=true;}
    }
    static final int MULTI=3;
    interface Progress {
        void update(String status);
        default void interim(Report report){}
    }
    // UCI scores and mate distances are relative to the side that made the root move.
    // Keep them that way internally and orient them only when labelling the result.
    static final class Choice {
        final Engine.Result[] pv;
        final Engine.Result move;
        final int mate;
        final String line;
        private final int bound;
        boolean exact(){return bound==0;}
        Choice(Engine.Result[] pv,int mate,int bound){
            this(pv,mate,bound,continuation(pv));
        }
        private Choice(Engine.Result[] pv,int mate,int bound,String line){
            this.pv=pv;move=pv[0];this.mate=mate;this.bound=bound;
            this.line=line;
        }
        private static String continuation(Engine.Result[] pv){
            StringBuilder follow=new StringBuilder();
            for(int i=1;i<pv.length;i++){
                if(i>1)follow.append("  ");
                follow.append(pv[i].text);
            }
            return follow.toString();
        }
        String evaluation(){
            if(mate!=0){
                if(bound*mate<0)return "杀棋待定";
                return (move.red==(mate>0)?"红方 ":"黑方 ")+(bound!=0?"≤":"")+Math.abs(mate)+" 步杀";
            }
            int score=move.score;
            if(bound!=0 && bound*score<=0){
                // A lower bound of -20 cp does not establish which side is ahead.
                int redScore=move.red?score:-score;
                return "红方 "+((bound>0)==move.red?"≥":"≤")+redScore+" 分";
            }
            if(score==0)return "均势";
            return (move.red==(score>0)?"红优 ":"黑优 ")+(bound!=0?"≥":"")+Math.abs(score)+" 分";
        }
    }
    static final class Report {
        final Choice[] choices;
        final Engine.Result move;
        final int mate;
        final String line;
        final long nodes;
        final boolean nativeSearch;
        Report(Engine.Result move,int mate,long nodes,String line,boolean nativeSearch){
            this(move==null?new Choice[0]:
                 new Choice[]{new Choice(new Engine.Result[]{move},mate,0,line)},nodes,nativeSearch);
        }
        Report(Choice[] choices,long nodes,boolean nativeSearch){
            this.choices=choices;this.nodes=nodes;this.nativeSearch=nativeSearch;
            Choice best=choices.length>0?choices[0]:null;
            move=best==null?null:best.move;
            mate=best==null?0:best.mate;
            line=best==null?"":best.line;
        }
        String evaluation(){return move==null?"无合法着法":choices[0].evaluation();}
        String details(){return details(choices.length>0?choices[0]:null);}
        String details(Choice selected){
            String name=nativeSearch?"皮卡鱼":"基础引擎";
            return selected==null?name:name+" · "+selected.move.depth+" 层";
        }
    }
    private static Report basic(Engine.Result[][] moves){
        Choice[] options=new Choice[moves.length];
        for(int i=0;i<moves.length;i++)
            options[i]=new Choice(moves[i],Engine.mateMoves(moves[i][0].score),0);
        return new Report(options,0,false);
    }
    static Report fallback(char[] b,boolean red,int ms,Ticket ticket,Progress progress){
        return basic(Engine.variations(b,red,Math.min(ms,1800),MULTI,()->ticket.stop,
                moves->progress.interim(basic(moves))));
    }
    static String fen(char[] b,boolean red){
        if(b==null||b.length!=90)throw new IllegalArgumentException("棋盘尺寸错误");
        StringBuilder s=new StringBuilder(100);
        for(int y=0;y<10;y++){
            if(y!=0)s.append('/');
            int spaces=0;
            for(int x=0;x<9;x++){
                char p=b[y*9+x];if(p=='.'){spaces++;continue;}
                if("rnbakcpRNBAKCP".indexOf(p)<0)throw new IllegalArgumentException("棋子错误");
                if(spaces!=0){s.append(spaces);spaces=0;}
                s.append(p);
            }
            if(spaces!=0)s.append(spaces);
        }
        return s.append(red?" w - - 0 1":" b - - 0 1").toString();
    }
    static int square(String move,int start){
        int x=move.charAt(start)-'a',y='9'-move.charAt(start+1);
        return x>=0&&x<=8&&y>=0&&y<10?9*y+x:-1;
    }
    static Engine.Result parse(char[] b,boolean red,String s,int depth,int score){
        if(s==null||s.length()!=4)return null;
        int f=square(s,0),t=square(s,2);
        return Engine.legal(b,red,f,t)?new Engine.Result(b,(f<<7)|t,depth,score):null;
    }
    private static final class Info {
        int depth,cp,mate,bound,rank=1;
        long nodes;
        String[] pv;
        static Info read(String s){
            if(!s.startsWith("info depth "))return null;
            Info o=new Info();
            boolean scored=false;
            String[] a=s.split(" +");
            try{
                for(int i=1;i+1<a.length;i++){
                    switch(a[i]){
                        case "depth":o.depth=Integer.parseInt(a[++i]);break;
                        case "nodes":o.nodes=Long.parseLong(a[++i]);break;
                        case "cp":o.cp=Integer.parseInt(a[++i]);scored=true;break;
                        case "mate":o.mate=Integer.parseInt(a[++i]);scored=o.mate!=0;break;
                        case "multipv":o.rank=Integer.parseInt(a[++i]);break;
                        case "lowerbound":o.bound=1;break;
                        case "upperbound":o.bound=-1;break;
                        case "pv":
                            if(!scored || o.rank<1 || o.rank>MULTI)return null;
                            o.pv=Arrays.copyOfRange(a,i+1,Math.min(i+5,a.length));
                            return o;
                    }
                }
            }catch(NumberFormatException ignored){}
            return null;
        }
        Choice choice(char[] board,boolean red){
            char[] b=board.clone();
            Engine.Result[] moves=new Engine.Result[pv.length];
            int n=0;
            for(String code:pv){
                Engine.Result m=parse(b,red,code,n==0?depth:0,n==0?cp:0);
                if(m==null)break;
                moves[n++]=m;
                b[m.to]=b[m.from];b[m.from]='.';red=!red;
            }
            return n==0?null:new Choice(Arrays.copyOf(moves,n),mate,bound);
        }
    }
    // One UCI update consists of consecutive multipv 1..N lines. During the
    // last iteration some ranks may be one depth behind their neighbours.
    static final class Lines {
        final int count;
        // Always local to one search. A move may change ranks at any depth.
        private final HashMap<String,Info> exact=new HashMap<>();
        private Info[] current,complete;
        private long currentNodes,completeNodes;
        int depth;
        boolean changed;
        Lines(int count){this.count=count;}
        void add(String line){
            Info info=Info.read(line);
            if(info==null || info.rank>count)return;
            if(info.rank==1){
                current=new Info[count];
                depth=info.depth;
                currentNodes=info.nodes;
            }
            if(current==null || (info.rank>1 && current[info.rank-2]==null))return;
            // An interrupted aspiration search can emit a one-sided bound with a
            // short PV. Keep the latest exact score, depth and full PV together
            // for this same move. Never replace a mate or revive a stale mate.
            int rank=info.rank;
            String move=info.pv[0];
            if(info.bound==0)exact.put(move,info);
            else if(info.mate==0){
                Info previous=exact.get(move);
                if(previous!=null && previous.mate==0)info=previous;
            }
            current[rank-1]=info;
            if(rank==count){complete=current;completeNodes=currentNodes;changed=true;}
        }
        Report report(char[] board,boolean red,String best){
            changed=false;
            Info[] group=complete;
            if(best!=null && current!=null && best.equals(current[0].pv[0]))group=current;
            if(group==null)return null;
            Choice[] result=new Choice[count];
            int used=0;
            // If bestmove changed, match by move code, never by the rank of an older score.
            if(best!=null){
                for(Info info:group)if(info!=null && best.equals(info.pv[0])){
                    Choice top=info.choice(board,red);
                    if(top==null)return null;
                    result[used++]=top;
                    break;
                }
                if(used==0)return null;
            }
            // A stop may split a multipv group. Fill any missing ranks with
            // distinct legal alternatives from this search's last complete set.
            Info[] source=group;
            while(source!=null){
                for(Info info:source){
                    if(info==null || used==count)break;
                    Choice c=info.choice(board,red);
                    if(c==null)continue;
                    boolean duplicate=false;
                    for(int i=0;i<used;i++)if(c.move.from==result[i].move.from &&
                            c.move.to==result[i].move.to)duplicate=true;
                    if(!duplicate)result[used++]=c;
                }
                if(source==complete||used==count)break;
                source=complete;
            }
            return used==0?null:new Report(Arrays.copyOf(result,used),
                    group==current?currentNodes:completeNodes,true);
        }
    }
    private static final String END=new String("eof");
    private final Process process;
    private final BufferedWriter out;
    private final BlockingQueue<String> queue=new LinkedBlockingQueue<>();
    private boolean nnue,identified;
    final int threads,hash;
    static long now(){return System.nanoTime()/1000000L;}
    Pika(File cwd,String[] command,int threads,int hash,Ticket ticket)throws IOException{
        this.threads=threads;this.hash=hash;
        process=new ProcessBuilder(command).directory(cwd).redirectErrorStream(true).start();
        out=new BufferedWriter(new OutputStreamWriter(process.getOutputStream(),StandardCharsets.UTF_8));
        Thread stream=new Thread(()->{
            try(BufferedReader in=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))){
                for(String line;(line=in.readLine())!=null;)queue.offer(line);
            }catch(IOException ignored){}finally{queue.offer(END);}
        },"Pikafish-stdout");
        stream.setDaemon(true);stream.start();
        try{
            send("uci");await("uciok",ticket);
            if(!identified)throw new IOException("引擎版本异常");
            send("setoption name Threads value "+threads);
            send("setoption name Hash value "+hash);
            send("setoption name MultiPV value "+MULTI);
            send("setoption name Ponder value false");
            send("isready");await("readyok",ticket);
        }catch(IOException|RuntimeException e){close();throw e;}
    }
    boolean alive(){return process.isAlive();}
    private void send(String s)throws IOException{out.write(s);out.newLine();out.flush();}
    private String poll()throws IOException{
        try{
            String s=queue.poll(25,TimeUnit.MILLISECONDS);
            if(s==END)throw new IOException("引擎已退出");
            if(s!=null){
                if(s.startsWith("id name Pikafish"))identified=true;
                if(s.contains("NNUE evaluation using "))nnue=true;
                if(s.startsWith("info string ERROR")||s.startsWith("Unknown command")||s.startsWith("No such option"))
                    throw new IOException("引擎未能处理本次局面");
            }
            return s;
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
    }
    private void await(String token,Ticket t)throws IOException{
        long end=now()+40000;
        while(now()<end){
            if(t.cancelled)throw new InterruptedIOException("已取消");
            if(token.equals(poll()))return;
        }
        throw new IOException("引擎初始化超时");
    }
    Report search(char[] b,boolean red,int ms,Ticket ticket,Progress notice)throws IOException{
        if(Engine.validate(b,red)!=null)throw new IllegalArgumentException("无效局面");
        if(ticket.cancelled)return null;
        int count=Engine.countLegal(b,red,MULTI);
        if(count==0)return new Report(new Choice[0],0,true);
        ms=Math.max(20,Math.min(ms,60000));
        Lines lines=new Lines(count);
        send("position fen "+fen(b,red));
        send("go movetime "+ms);
        long start=now(),deadline=start+ms+5000,reportTime=0,previewTime=start+Math.min(160,ms/2);
        boolean sent=false;
        while(true){
            long clock=now();
            if(clock>deadline)throw new IOException("引擎响应超时");
            // On cancellation consume bestmove before reusing the process. This keeps
            // its NNUE and hash table hot without leaking old lines to the next board.
            if(!sent && (ticket.cancelled || (ticket.stop && lines.depth>0) || clock-start>=ms+500)){
                send("stop");sent=true;deadline=clock+(ticket.cancelled?450:4500);
            }
            if(!sent && nnue && clock>=previewTime && lines.changed){
                Report preview=lines.report(b,red,null);
                if(preview!=null && preview.choices.length==count){
                    notice.interim(preview);
                    previewTime=clock+800;
                }
            }
            if(!ticket.cancelled && clock>=reportTime){
                String p=sent?"正在收尾":(lines.depth==0?"皮卡鱼":lines.depth+" 层")+" · "+
                  Math.max(1,(ms-(clock-start)+999)/1000)+" 秒";
                notice.update(p);reportTime=clock+330;
            }
            String s=poll();
            if(s==null)continue;
            if(s.startsWith("bestmove ")){
                if(ticket.cancelled)return null;
                if(!nnue)throw new IOException("神经网络未加载");
                Report report=lines.report(b,red,s.split(" +")[1]);
                if(report==null)throw new IOException("着法或评分未通过校验");
                return report;
            }
            lines.add(s);
        }
    }
    @Override public void close(){
        try{send("quit");}catch(IOException ignored){}
        try{if(!process.waitFor(180,TimeUnit.MILLISECONDS))process.destroyForcibly();}
        catch(InterruptedException e){process.destroyForcibly();Thread.currentThread().interrupt();}
        try{out.close();}catch(IOException ignored){}
    }
}
