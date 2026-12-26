package cn.yiju.xiangqi;
import java.util.*;
import java.io.*;
public class ForecastNative {
    static char[] play(char[] board,boolean side,Engine.Result m){
        if(!Engine.legal(board,side,m.from,m.to))throw new AssertionError("illegal");
        char[] n=board.clone();n[m.to]=n[m.from];n[m.from]='.';return n;
    }
    public static void main(String[] args)throws Exception{
        try(Pika c=new Pika(new File(args[0]),Arrays.copyOfRange(args,1,args.length),3,64,new Pika.Ticket())){
            ArrayDeque<Runnable> queue=new ArrayDeque<>();
            int[] count={0};
            Forecast forecast=new Forecast((b,side,ms,callback)->{
                Pika.Ticket ticket=new Pika.Ticket();
                queue.add(()->{
                    try{
                        Pika.Report r=c.search(b,side,ms,ticket,s->{});
                        if(ticket.cancelled)return;
                        if(r.choices.length!=3)throw new AssertionError("short");
                        count[0]++;
                        callback.accept(r);
                    }catch(IOException ex){throw new RuntimeException(ex);}
                });
                return ticket;
            });
            char[] start=EngineTest.INITIAL.toCharArray();
            for(boolean red:new boolean[]{true,false}){
                forecast.clear();
                count[0]=0;
                if(!red)start=play(start,true,Pika.parse(start,true,"a3a4",1,0));
                Pika.Report root=c.search(start,red,650,new Pika.Ticket(),s->{});
                System.out.println("Root "+root.move.text+" "+root.evaluation());
                long t=Pika.now();
                forecast.plan(start,red,root,0);
                while(!queue.isEmpty()){
                    queue.remove().run();
                    if(count[0]==2||count[0]==4)System.out.println("First "+(count[0]-1)+" replies ready at "+(Pika.now()-t)+"ms");
                }
                System.out.println("All 3x3 replies in "+(Pika.now()-t)+"ms. Calls "+count[0]);
                if(count[0]!=12)throw new AssertionError("unexpected calls");
                for(Pika.Choice m:root.choices){
                    char[] b=play(start,red,m.move);
                    Pika.Report opp=forecast.get(b,!red);
                    for(Pika.Choice n:opp.choices){
                        char[] f=play(b,!red,n.move);
                        long begin=System.nanoTime();
                        Pika.Report answer=forecast.get(f,red);
                        long hit=System.nanoTime()-begin;
                        if(answer==null||answer.choices.length!=3||forecast.get(f,!red)!=null)throw new AssertionError("mismatch");
                        for(Pika.Choice a:answer.choices)play(f,red,a.move);
                        System.out.println(m.move.text+" "+n.move.text+" -> "+answer.move.text+" "+answer.evaluation()+" in "+(hit/1000)+"us");
                    }
                }
            }
        }
    }
}
