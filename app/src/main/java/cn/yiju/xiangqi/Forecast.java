package cn.yiju.xiangqi;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/** Per practice session. Only exact board and side matches are eligible for reuse.
 * Calls, including completion, are serialized by the UI thread. */
final class Forecast {
    interface Done { void accept(Pika.Report report); }
    interface Search { Pika.Ticket run(char[] position, boolean red, int ms, Done callback); }
    private static final int LIMIT=32;
    private final Search search;
    private final Map<String,Pika.Report> cache=new LinkedHashMap<String,Pika.Report>(LIMIT,0.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,Pika.Report> e){return size()>LIMIT;}
    };
    private final ArrayDeque<Task> queue=new ArrayDeque<>();
    private Pika.Ticket active;
    private long generation;
    private static final class Task {
        final char[] board;
        final boolean red,expand;
        final Done update;
        Task(char[] board,boolean red,boolean expand,Done update){
            this.board=board;this.red=red;this.expand=expand;this.update=update;
        }
    }
    Forecast(Search search){this.search=search;}
    private static String key(char[] board,boolean red){return (red?"r":"b")+new String(board);}
    Pika.Report get(char[] board,boolean red){return cache.get(key(board,red));}
    void stop(){
        generation++;
        if(active!=null)active.cancel();
        active=null;queue.clear();
    }
    void clear(){stop();cache.clear();}
    private static char[] play(char[] board,boolean red,Engine.Result move){
        if(move==null||!Engine.legal(board,red,move.from,move.to))return null;
        char[] next=board.clone();
        next[move.to]=next[move.from];next[move.from]='.';
        return Engine.validate(next,!red)==null?next:null;
    }
    // While the player considers the recommendations, prioritize the selected line.
    // For each of up to three choices, try three replies and analyze each resulting board.
    void plan(char[] board,boolean red,Pika.Report result,int focus){
        stop();
        if(!result.nativeSearch)return;
        for(int i=-1;i<Math.min(3,result.choices.length);i++){
            if(i==focus)continue;
            int at=i<0?focus:i;
            if(at<0||at>=result.choices.length)continue;
            char[] next=play(board,red,result.choices[at].move);
            if(next!=null)queue.addLast(new Task(next,!red,true,null));
        }
        pump();
    }
    // Once a new board is confirmed, all branches other than this one are obsolete.
    void opponent(char[] board,boolean red,Done update){
        stop();
        queue.addLast(new Task(board.clone(),red,true,update));pump();
    }
    private void expand(Task task,Pika.Report result){
        if(task.expand&&result.nativeSearch){
            for(int i=Math.min(result.choices.length,3)-1;i>=0;i--){
                char[] next=play(task.board,task.red,result.choices[i].move);
                if(next!=null)queue.addFirst(new Task(next,!task.red,false,null));
            }
        }
        if(task.update!=null)task.update.accept(result);
    }
    private void pump(){
        final long id=generation;
        while(id==generation&&!queue.isEmpty()){
            Task task=queue.removeFirst();
            Pika.Report hit=get(task.board,task.red);
            if(hit!=null){expand(task,hit);continue;}
            active=search.run(task.board,task.red,task.expand?260:380,result->{
                if(id!=generation)return;
                active=null;
                if(result!=null&&result.nativeSearch&&result.move!=null){
                    cache.put(key(task.board,task.red),result);
                    expand(task,result);
                }else if(task.update!=null&&result!=null)task.update.accept(result);
                if(id==generation)pump();
            });
            return;
        }
    }
}
