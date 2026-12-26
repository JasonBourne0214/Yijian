package cn.yiju.xiangqi;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;

/** Compare only piece centers. Never store full frames, even between observations. */
final class PracticeProbe {
    static final int MOVING=0, NEW=1, SAME=2, RECHECK=3;
    private final int w,h;
    private final Vision.Grid grid;
    private final boolean jj;
    private final float dx,dy;
    private final int[] reference=new int[90*49], sample=new int[90*49];
    private int[] crop;
    private boolean have,stable,sceneChanged;
    private IntBuffer pixels;
    private int pitch;
    PracticeProbe(int w,int h,Vision.Grid g){
        this(w,h,g,false);
    }
    PracticeProbe(int w,int h,Vision.Grid g,boolean jj){
        this.w=w;this.h=h;grid=g;this.jj=jj;
        dx=(g.x1-g.x0)/8f;dy=(g.y1-g.y0)/9f;
        if(!(dx>=16&&dy>=16&&g.x0>=dx*.28f&&g.y0>=dy*.28f&&
                g.x1<=w-dx*.28f&&g.y1<=h-dy*.28f))
            throw new IllegalArgumentException("棋盘范围无效");
    }
    // RGBA_8888, including padding at the end of each row.
    int observe(ByteBuffer input,int rowStride){
        return observe(input,rowStride,false);
    }
    int observe(ByteBuffer input,int rowStride,boolean rapid){
        if(rowStride%4!=0||rowStride<4*w)throw new IllegalArgumentException("图像行宽无效");
        pitch=rowStride/4;
        pixels=input.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        if(pixels.limit()<(h-1)*pitch+w)throw new IllegalArgumentException("图像不完整");
        int changed=0;
        int n=0;
        for(int cell=0;cell<90;cell++){
            float x=grid.x0+cell%9*dx,y=grid.y0+cell/9*dy;
            int different=0;
            for(int j=-4;j<=4;j++)for(int i=-4;i<=4;i++){
                if(i*i+j*j>16)continue;
                int now=pixels.get(Math.round(y+dy*.06f*j)*pitch+Math.round(x+dx*.06f*i));
                int old=reference[n];
                int d=Math.abs((now&255)-(old&255))+Math.abs((now>>>8&255)-(old>>>8&255))
                    +Math.abs((now>>>16&255)-(old>>>16&255));
                if(d>105)different++;
                sample[n++]=now;
            }
            if(different>=6)changed++;
        }
        sceneChanged=have&&changed>=18;
        if(!have||changed>0){
            // One piece can bob indefinitely. During rapid exchanges also
            // inspect small changes after the initial motion, while pieces
            // are settling. A changed board still needs two matching reads.
            boolean recheck=have&&(changed==1||rapid&&!stable&&changed<=4);
            System.arraycopy(sample,0,reference,0,n);
            stable=false;have=true;return recheck?RECHECK:MOVING;
        }
        if(stable)return SAME;
        stable=true;return NEW;
    }
    // Copy the board alone when a different position has settled. No image file is created.
    interface Inspect {
        void accept(int[] crop,int width,int height,Vision.Grid local,Vision.Scan scan);
    }
    Vision.Scan read(Vision.Model model){return read(model,null);}
    Vision.Scan read(Vision.Model model,Inspect inspect){
        int x=Math.max(0,(int)(grid.x0-.55f*dx)),y=Math.max(0,(int)(grid.y0-.85f*dy));
        int width=Math.min(w,(int)Math.ceil(grid.x1+(jj?.68f:.55f)*dx)+1)-x;
        int height=Math.min(h,(int)Math.ceil(grid.y1+.55f*dy)+1)-y;
        if(crop==null)crop=new int[width*height];
        try{
            for(int j=0;j<height;j++){
                pixels.position((y+j)*pitch+x);
                pixels.get(crop,j*width,width);
            }
            for(int i=0;i<crop.length;i++){
                int bgr=crop[i];
                crop[i]=(bgr&255)<<16|(bgr&0xff00)|(bgr>>>16&255);
            }
            Vision.Grid local=new Vision.Grid(grid.x0-x,grid.y0-y,grid.x1-x,grid.y1-y);
            Vision.Scan scan=Vision.read(crop,width,height,local,model,jj);
            if(inspect!=null)inspect.accept(crop,width,height,local,scan);
            return scan;
        }finally{Arrays.fill(crop,0);}
    }
    // A settings hold may span several moves. Reconfirm from two fresh frames.
    boolean sceneChanged(){return sceneChanged;}
    void restart(){have=false;stable=false;sceneChanged=false;}
    void retry(){stable=false;}
    void releaseFrame(){pixels=null;}
    void close(){
        pixels=null;crop=null;
        Arrays.fill(reference,0);Arrays.fill(sample,0);
    }
}
