package cn.yiju.xiangqi;

import android.app.ActivityManager;
import android.content.Context;
import android.util.Log;
import java.io.*;
import java.security.MessageDigest;
import java.util.ArrayList;
import static cn.yiju.xiangqi.UI.*;

/** Runs one persistent native UCI process per application, only on the analysis worker. */
final class Brain {
    private static final String DIGEST="071aefc0730e124876a97609a4a75624d62fa5d3155858c9646a1a8272e9e458";
    private static final long LENGTH=50308806L;
    private static Pika client;
    private static boolean verified;
    private static long lastUse;
    private static final Runnable RELEASE=()->JOB.execute(()->{
        if(client!=null && Pika.now()-lastUse>=89000)discard();
    });
    static final class Tuning {
        final int threads,hash,limit;
        Tuning(Context c){
            ActivityManager manager=c.getSystemService(ActivityManager.class);
            ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();manager.getMemoryInfo(m);
            long mib=m.totalMem>>20,free=m.availMem>>20;
            boolean low=manager.isLowRamDevice()||m.lowMemory||mib<2900||free<600;
            limit=Math.max(1,Math.min(8,Runtime.getRuntime().availableProcessors()));
            int preferred=new Match.Setup(c).prefs.getInt("threads",0);
            int auto=mib>=7100?6:mib>=3600?4:2;
            threads=Math.min(limit,Math.min(low?2:8,preferred>0?preferred:auto));
            hash=low?16:(mib>=7100&&free>=1500?128:mib>=3600&&free>=850?64:32);
        }
    }
    interface Listener {
        void progress(String s);
        default void interim(Pika.Report report){}
        void done(Pika.Report report);
    }
    // Requests and callbacks are made on the main thread. Predictions use the same
    // worker and engine as foreground searches so they never double the thread budget.
    private static final ArrayList<Pika.Ticket> predictions=new ArrayList<>();
    static Pika.Ticket request(Context context,char[] initial,boolean red,int ms,Listener listener){
        for(Pika.Ticket token:predictions)token.cancel();
        predictions.clear();
        return submit(context,initial,red,ms,listener,false);
    }
    static Pika.Ticket predict(Context context,char[] initial,boolean red,int ms,Listener listener){
        return submit(context,initial,red,Math.max(80,Math.min(ms,1200)),listener,true);
    }
    private static Pika.Ticket submit(Context context,char[] initial,boolean red,int ms,
                                      Listener listener,boolean prediction){
        final Context c=context.getApplicationContext();
        final Pika.Ticket token=new Pika.Ticket();
        if(prediction)predictions.add(token);
        final char[] board=initial.clone();
        Pika.Progress progress=new Pika.Progress(){
            public void update(String s){
                MAIN.post(()->{if(!token.cancelled)listener.progress(s);});
            }
            public void interim(Pika.Report report){
                MAIN.post(()->{if(!token.cancelled)listener.interim(report);});
            }
        };
        MAIN.removeCallbacks(RELEASE);
        JOB.execute(()->{
            Pika.Report outcome;
            try{
                if(token.cancelled)return;
                Tuning t=new Tuning(c);
                if(client==null || !client.alive() || t.threads!=client.threads || t.hash!=client.hash){
                    discard();
                    progress.update("加载皮卡鱼…");
                    File dir=prepare(c,token);
                    if(token.cancelled)return;
                    File executable=new File(c.getApplicationInfo().nativeLibraryDir,"libpikafish.so");
                    if(!executable.isFile()||!executable.canExecute())throw new IOException("找不到可执行引擎");
                    client=new Pika(dir,new String[]{executable.getAbsolutePath()},t.threads,t.hash,token);
                }
                outcome=client.search(board,red,ms,token,progress);
            }catch(Exception|OutOfMemoryError issue){
                discard();
                if(token.cancelled)return;
                Log.w("Yijian","Pikafish unavailable",issue);
                progress.update("转用基础引擎");
                outcome=Pika.fallback(board,red,ms,token,progress);
            }finally{
                lastUse=Pika.now();MAIN.removeCallbacks(RELEASE);MAIN.postDelayed(RELEASE,90000);
                if(prediction && token.cancelled)MAIN.post(()->predictions.remove(token));
            }
            final Pika.Report result=outcome;
            MAIN.post(()->{
                if(prediction)predictions.remove(token);
                if(!token.cancelled)listener.done(result);
            });
        });
        return token;
    }
    private static void discard(){if(client!=null){client.close();client=null;}}
    private static File prepare(Context ctx,Pika.Ticket t)throws Exception{
        File root=new File(ctx.getNoBackupFilesDir(),"analysis");
        if(!root.isDirectory()&&!root.mkdirs())throw new IOException("无法创建网络目录");
        File net=new File(root,"pikafish.nnue");
        if(net.length()==LENGTH && (verified||transfer(new FileInputStream(net),null,t))){
            verified=true;return root;
        }
        verified=false;
        File stage=new File(root,"pikafish.part");
        try{
            boolean valid;
            try(FileOutputStream to=new FileOutputStream(stage)){
                valid=transfer(ctx.getAssets().open("pikafish.nnue"),to,t);
                to.getFD().sync();
            }
            if(!valid||stage.length()!=LENGTH||!stage.renameTo(net))throw new IOException("网络校验或保存失败");
            verified=true;
        }finally{if(stage.exists())stage.delete();}
        return root;
    }
    private static boolean transfer(InputStream input,OutputStream copy,Pika.Ticket t)throws Exception{
        try(InputStream stream=input){
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            byte[] buf=new byte[128*1024];
            for(int n;(n=stream.read(buf))>=0;){
                if(t.cancelled)throw new InterruptedIOException("取消加载");
                digest.update(buf,0,n);
                if(copy!=null)copy.write(buf,0,n);
            }
            byte[] actual=digest.digest();
            for(int i=0;i<actual.length;i++){
                int wanted=Integer.parseInt(DIGEST.substring(2*i,2*i+2),16);
                if((actual[i]&255)!=wanted)return false;
            }
            return true;
        }
    }
}
