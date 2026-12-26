package cn.yiju.xiangqi;

import java.util.concurrent.atomic.AtomicReference;

/** One outstanding screen sample. Only peek() and claim() run on the image thread. */
final class CaptureTiming {
    // Image delivery and full board discovery have very different time budgets.
    static final int FRAME_MS=850, DECODE_MS=3500;
    static final class Request {
        final long start;
        final boolean marks,restart,relocate,rapid;
        Request(long now,boolean marks,boolean restart,boolean relocate,boolean rapid){
            start=now;this.marks=marks;this.restart=restart;this.relocate=relocate;this.rapid=rapid;
        }
    }
    private final AtomicReference<Request> waiting=new AtomicReference<>();
    private Request pending;
    private boolean restart,relocate;
    private long activeSince,unstableSince=-1,nextFollowUp;
    private long lastPly=-1000,rapidUntil;

    Request begin(long now,boolean marks){
        if(pending!=null)throw new IllegalStateException("已有待确认的画面");
        pending=new Request(now,marks,restart,relocate,rapid(now));
        waiting.set(pending);
        return pending;
    }
    Request peek(){return waiting.get();}
    // Look up the request *before* acquiring an image. An older buffer must not
    // consume a request that appeared during acquireLatestImage().
    boolean claim(Request r){return r!=null&&waiting.compareAndSet(r,null);}
    boolean complete(Request r){
        if(r==null||r!=pending||waiting.get()!=null)return false;
        pending=null;restart=relocate=false;return true;
    }
    void interrupt(boolean locate){
        waiting.set(null);pending=null;restart=true;relocate|=locate;
        lastPly=-1000;rapidUntil=0;
    }
    // -1: no request; 0: expired; otherwise time to the next check. A slow
    // decoder must not be abandoned merely because the frame deadline passed.
    int timeout(long now){
        if(pending==null)return -1;
        long age=now-pending.start;
        if(age<FRAME_MS)return (int)(FRAME_MS-age);
        if(age<DECODE_MS&&!waiting.compareAndSet(pending,null))return (int)(DECODE_MS-age);
        interrupt(false);return 0;
    }
    void active(long now){activeSince=now;unstableSince=-1;nextFollowUp=0;}
    // Only two actual board changes close together start this short window.
    // Neither a bouncing piece nor an animation can extend it.
    void moved(long now){
        if(now-lastPly<1000)rapidUntil=now+3000;
        lastPly=now;
    }
    private boolean rapid(long now){return now<rapidUntil;}
    int review(long now){return rapid(now)?32:70;}
    int steady(long now,boolean mine){
        if(now-activeSince>=300_000)return 400;
        return mine&&!(rapid(now)&&now-lastPly<900)?200:145;
    }
    int moving(long now,boolean offBoard){
        int delay=unsettled(now,offBoard);
        // A moving probe only sampled the centres. Revisit promptly during
        // the initial burst so two rapid plies can still be distinguished.
        return rapid(now)||!offBoard&&delay==70?40:delay;
    }
    // Burst through motion/confirmation, but back off on a long animation or
    // an unrelated screen. The full-frame finder has its own independent cap.
    int unsettled(long now,boolean motionAfterLoss){
        if(unstableSince<0)unstableSince=now;
        long elapsed=now-unstableSince;
        if(elapsed<400)return review(now);
        if(elapsed<1200)return 70;
        // Once backed off, give a changing scene a quick second sample.
        // Bound this even when the unrelated screen is constantly moving.
        if(motionAfterLoss&&now>=nextFollowUp){
            nextFollowUp=now+1200;return 70;
        }
        return elapsed<4000?135:260;
    }
}
