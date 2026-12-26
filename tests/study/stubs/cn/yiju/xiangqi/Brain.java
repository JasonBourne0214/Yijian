package cn.yiju.xiangqi;

import android.content.Context;

/** Test-controlled completion lets us deliver a stale answer after cancellation. */
final class Brain {
    interface Listener { void progress(String text); default void interim(Pika.Report report) {} void done(Pika.Report report); }
    static Listener listener;
    static int total;
    static boolean red;
    static char[] position;
    static Pika.Ticket latest;

    static Pika.Ticket request(Context c, char[] board, boolean turn, int ms, Listener next) {
        listener=next;
        red=turn;
        position=board.clone();
        total++;
        return latest=new Pika.Ticket();
    }
}
