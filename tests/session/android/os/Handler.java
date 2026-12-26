package android.os;

import java.util.PriorityQueue;

/** Deterministic queue. Tests explicitly advance the clock, including across a timeout. */
public final class Handler {
    private static long sequence;
    private static final class Task implements Comparable<Task> {
        Handler owner;
        Runnable action;
        long deadline,order;
        public int compareTo(Task b){
            return deadline==b.deadline?Long.compare(order,b.order):Long.compare(deadline,b.deadline);
        }
    }
    private static final PriorityQueue<Task> queue=new PriorityQueue<>();
    public Handler(Looper ignored){}
    public void post(Runnable r){postDelayed(r,0);}
    public void postDelayed(Runnable r,int delay){
        Task t=new Task();t.owner=this;t.action=r;t.deadline=SystemClock.now+delay;t.order=sequence++;
        queue.add(t);
    }
    public void removeCallbacks(Runnable r){queue.removeIf(t->t.owner==this&&t.action==r);}
    public void removeCallbacksAndMessages(Object unused){queue.removeIf(t->t.owner==this);}
    public static void step(){
        Task t=queue.remove();
        SystemClock.now=Math.max(SystemClock.now,t.deadline);t.action.run();
    }
    public static void flush(){while(!queue.isEmpty()&&queue.peek().deadline<=SystemClock.now)step();}
    public static void advanceTo(long time){
        while(!queue.isEmpty()&&queue.peek().deadline<=time)step();
        SystemClock.now=time;
    }
    public static boolean empty(){return queue.isEmpty();}
}
