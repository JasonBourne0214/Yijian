package cn.yiju.xiangqi;

/** Estimates a regular midgame board without assuming starting-piece positions. */
public final class Locator {
    private Locator() {}

    public static Vision.Grid find(int[] pixels,int w,int h) {
        return find(pixels,w,h,false);
    }
    // For skin recovery only. The buttons and panels surrounding a faded
    // board can contain much stronger, shorter periodic edges than the grid.
    static Vision.Grid find(int[] pixels,int w,int h,boolean wide) {
        return find(pixels,w,h,wide,false);
    }
    static Vision.Grid find(int[] pixels,int w,int h,boolean wide,boolean diffuse) {
        if(pixels==null || w<144 || h<160 || (long)w*h>pixels.length) return null;
        float unit=Math.min(w/9f,h/10f);
        if(unit<16 || Math.max(w,h)>unit*72) return null;
        byte[] gray=new byte[w*h];
        for(int i=0;i<gray.length;i++){
            int c=pixels[i];
            gray[i]=(byte)((77*((c>>16)&255)+150*((c>>8)&255)+29*(c&255))>>8);
        }
        float[] x=profile(gray,w,h,true,unit,wide,diffuse);
        float[] y=profile(gray,w,h,false,unit,wide,diffuse);
        Axis horizontal=search(x,8,unit,wide),vertical=search(y,9,unit,wide);
        float best=0; int a=-1,b=-1;
        for(int i=0;i<horizontal.energy.length;i++){
            float s=i/8f;
            if(horizontal.energy[i]==0)continue;
            // Some rendered boards have slightly rectangular cells after
            // fitting the game viewport. Only widen this on the recovery pass.
            float tolerance=diffuse?.08f:.04f;
            int lo=(int)(s*9*(1-tolerance)),hi=Math.min(h,(int)(s*9*(1+tolerance))+1);
            for(int j=lo;j<hi;j++){
                float score=(horizontal.energy[i]*vertical.energy[j])*
                        (1-3*Math.abs(j/9f-s)/s);
                if(score>best){ best=score; a=i; b=j; }
            }
        }
        float required=diffuse?1.5f:2.5f;
        if(a<0 || horizontal.energy[a]<required || vertical.energy[b]<required) return null;
        int left=horizontal.start[a],top=vertical.start[b];
        // Include both end pixels of the detected line interval.
        return new Vision.Grid(left,top,left+a+1,top+b+1);
    }

    // A thin rule has approximately equal contrast on both sides, over
    // multiple neighboring scan lines. This suppresses text and shadows.
    private static float ridge(byte[] p,int pos,int off){
        int center=p[pos]&255;
        int a=(p[pos-off]&255)-center,b=(p[pos+off]&255)-center;
        return a*b<=0?0:Math.min(45,Math.min(Math.abs(a),Math.abs(b)));
    }
    private static float[] profile(byte[] p,int w,int h,boolean vertical,float unit,boolean wide,boolean diffuse){
        int n=vertical?w:h,m=vertical?h:w;
        int d=vertical?1:w,inc=vertical?w:1;
        // At a ~20 px grid spacing the two radii otherwise both round to 1,
        // so retrying the same blurred image adds no independent evidence.
        int off=Math.max(diffuse?2:1,Math.round(unit*(diffuse?.058f:.032f))),step=Math.max(2,Math.round(unit*.06f));
        float[] raw=new float[n],smoothed=new float[n];
        for(int i=off;i<n-off;i++){
            float sum=0;
            for(int j=step;j<m-step;j+=step){
                int k=i*d+j*inc;
                // A full back rank can hide the entire horizontal rule. In
                // that case two grids one rank apart tie on the visible
                // lines. Give a small weight to strokes crossing the rank so
                // its pieces win over an empty strip outside the board.
                if(!vertical){
                    int cross=Math.abs((p[k-off]&255)-(p[k+off]&255));
                    if(cross>12)sum+=.012f*Math.min(45,cross);
                }
                float edge=ridge(p,k,off*d);
                if(edge<(wide?4:8))continue;
                edge=Math.min(edge,ridge(p,k-step*inc,off*d));
                edge=Math.min(edge,ridge(p,k+step*inc,off*d));
                if(edge>(wide?3:5))sum+=edge;
            }
            raw[i]=sum*step;
        }
        for(int i=1;i<n-1;i++)
            smoothed[i]=raw[i]+.38f*(raw[i-1]+raw[i+1]);
        return smoothed;
    }

    private static class Axis {
        final float[] energy;
        final int[] start;
        Axis(int n) {energy=new float[n]; start=new int[n];}
    }
    private static Axis search(float[] p,int intervals,float unit,boolean wide) {
        Axis a=new Axis(p.length);
        int lo=(int)(Math.max(16,unit*(wide?.70f:.43f))*intervals);
        int hi=Math.min(p.length,(int)(unit*intervals*1.04f));
        for(int span=lo;span<hi;span++){
            float spacing=(float)span/intervals;
            int edge=Math.round(spacing*.30f);
            int frame=Math.round(spacing*.09f);
            float cap=spacing*155;
            int[] delta=new int[intervals+1];
            for(int i=0;i<=intervals;i++) delta[i]=Math.round(i*spacing);
            for(int start=edge;start+span<p.length-edge;start++){
                float score=0;
                for(int pos:delta) score+=Math.min(cap,p[start+pos]);
                int border1=start-frame,border2=start+span+frame;
                score+=.8f*Math.min(cap,Math.max(p[border1],Math.max(p[border1-1],p[border1+1])));
                score+=.8f*Math.min(cap,Math.max(p[border2],Math.max(p[border2-1],p[border2+1])));
                score/=cap;
                if(score>a.energy[span]){
                    a.energy[span]=score;
                    a.start[span]=start;
                }
            }
        }
        return a;
    }
}
