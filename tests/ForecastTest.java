package cn.yiju.xiangqi;

import java.util.Arrays;

/** A deterministic worker delivers real legal moves, even after explicit cancellation. */
public final class ForecastTest {
    private static final String START="rnbakabnr........." + ".c.....c.p.p.p.p.p" +
            ".................." + "P.P.P.P.P.C.....C." + ".........RNBAKABNR";
    private static final String[] RED={"h2e2","b2e2","h0g2"}, BLACK={"h9g7","b9c7","g6g5"};
    private static int checks;
    private static void check(boolean ok,String message){
        checks++;
        if(!ok)throw new AssertionError(message);
    }
    private static char[] after(char[] b,boolean red,Engine.Result move){
        check(Engine.legal(b,red,move.from,move.to),"illegal step "+move.text);
        char[] out=b.clone();
        out[move.to]=out[move.from];out[move.from]='.';
        check(Engine.validate(out,!red)==null,"broken position");
        return out;
    }
    private static Pika.Choice choice(Engine.Result move){
        return new Pika.Choice(new Engine.Result[]{move},0,0);
    }
    private static Pika.Report book(char[] b,boolean red){
        String[] codes=red?RED:BLACK;
        Pika.Choice[] options=new Pika.Choice[codes.length];
        for(int i=0;i<codes.length;i++){
            Engine.Result move=Pika.parse(b,red,codes[i],12,30-10*i);
            check(move!=null,"opening "+codes[i]);
            options[i]=choice(move);
        }
        return new Pika.Report(options,1024,true);
    }
    private static Pika.Report continuation(char[] b,boolean red){
        Engine.Position p=new Engine.Position(b);
        int[] moves=new int[128];
        int n=p.generate(red?1:-1,moves,false),count=0;
        Pika.Choice[] choices=new Pika.Choice[3];
        for(int i=0;i<n && count<3;i++){
            int move=moves[i];
            if(Engine.legal(b,red,move>>7,move&127))
                choices[count++]=choice(new Engine.Result(b,move,8,5));
        }
        check(count==3,"opening has three replies");
        return new Pika.Report(choices,512,true);
    }
    private static final class Request {
        final Pika.Ticket ticket=new Pika.Ticket();
        final char[] board;
        final boolean red;
        final Forecast.Done callback;
        Request(char[] board,boolean red,Forecast.Done callback){
            this.board=board;this.red=red;this.callback=callback;
        }
    }
    private static final class Worker implements Forecast.Search {
        Request active;
        int calls;
        @Override public Pika.Ticket run(char[] b,boolean red,int ms,Forecast.Done answer){
            check(active==null || active.ticket.cancelled,"overlapping jobs");
            check(ms>0 && ms<=1200,"unbounded prediction");
            check(Engine.validate(b,red)==null,"invalid task");
            calls++;
            active=new Request(b,red,answer);
            return active.ticket;
        }
        void expect(char[] b,boolean red){
            check(active!=null && !active.ticket.cancelled,"no active job");
            check(active.red==red && Arrays.equals(active.board,b),"wrong turn, focus or reply order");
        }
        void send(Pika.Report r){
            Request request=active;
            active=null;
            request.callback.accept(r);
        }
    }
    private static void branches(boolean player){
        char[] board=START.toCharArray();
        if(!player)board=after(board,true,Pika.parse(board,true,"a3a4",1,0));
        char[] original=board.clone();
        Pika.Report root=book(board,player);
        Worker worker=new Worker();
        Forecast forecast=new Forecast(worker);
        forecast.plan(board,player,root,1);
        for(int index:new int[]{1,0,2}){
            char[] first=after(board,player,root.choices[index].move);
            worker.expect(first,!player);
            Pika.Report opposition=book(first,!player);
            worker.send(opposition);
            check(forecast.get(first,!player)==opposition,"opponent result cached");
            for(Pika.Choice option:opposition.choices){
                char[] next=after(first,!player,option.move);
                worker.expect(next,player);
                check(forecast.get(next,player)==null,"no result before completion");
                Pika.Report reply=continuation(next,player);
                worker.send(reply);
                check(forecast.get(next,player)==reply,"matching result");
                check(forecast.get(next,!player)==null,"wrong side must miss");
            }
        }
        check(worker.active==null && worker.calls==12,"three roots plus nine responses");
        check(Arrays.equals(original,board),"caller board mutated");
        char[] first=after(board,player,root.move);
        String code=player?"a6a5":"c3c4";
        char[] unexpected=after(first,!player,Pika.parse(first,!player,code,1,0));
        check(forecast.get(unexpected,player)==null,"unpredicted move must miss");
        Pika.Report[] shown={null};
        forecast.opponent(first,!player,result->shown[0]=result);
        check(shown[0]==forecast.get(first,!player) && shown[0]!=null,"synchronous hit");
        forecast.plan(board,player,root,2);
        check(worker.active==null && worker.calls==12,"skip duplicate work");
        forecast.stop();
        check(forecast.get(first,!player)!=null,"stop retains completed results");
        forecast.clear();
        check(forecast.get(first,!player)==null,"clear drops completed results");
    }
    private static void cancellation(){
        char[] b=START.toCharArray();
        Pika.Report root=book(b,true);
        char[] first=after(b,true,root.move), switched=after(b,true,root.choices[2].move);
        Worker worker=new Worker();
        Forecast forecast=new Forecast(worker);
        forecast.plan(b,true,root,0);
        worker.expect(first,false);
        Request early=worker.active;
        forecast.plan(b,true,root,2);
        worker.expect(switched,false);
        check(early.ticket.cancelled,"manual refocus must cancel");
        early.callback.accept(book(first,false));
        check(forecast.get(first,false)==null && worker.calls==2,"stale callback changed new plan");
        worker.send(book(switched,false));
        Request pending=worker.active;
        forecast.stop();
        check(pending.ticket.cancelled,"stop cancelled child");
        pending.callback.accept(continuation(pending.board,pending.red));
        check(forecast.get(pending.board,pending.red)==null && worker.calls==3,"stopped child not cached");
        int[] updates={0};
        forecast.opponent(first,false,r->updates[0]++);
        Request waiting=worker.active;
        forecast.clear();
        waiting.callback.accept(book(first,false));
        check(waiting.ticket.cancelled && updates[0]==0 && forecast.get(first,false)==null &&
                forecast.get(switched,false)==null,"clear blocks stale UI and cache");
        forecast.opponent(first,false,r->{updates[0]++;forecast.stop();});
        worker.send(book(first,false));
        check(updates[0]==1 && worker.active==null,"stop within callback prevents child jobs");
        forecast.clear();
        forecast.plan(b,true,new Pika.Report(root.choices,0,false),0);
        check(worker.active==null,"no heavy predictions on fallback");
    }
    public static void main(String[] args){
        branches(true);
        branches(false);
        cancellation();
        System.out.println("ForecastTest two sides, 3×3 replies, exact hits, missed lines, focus, cancellation and stale callbacks OK ("+checks+" checks)");
    }
}
