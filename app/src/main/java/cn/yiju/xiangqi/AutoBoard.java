package cn.yiju.xiangqi;

import java.util.Arrays;

/** Detect a complete board without retaining the source image. Never infer
 * the orientation from the user's previous game or from a single piece. */
final class AutoBoard {
    final Vision.Grid grid;
    final Vision.Model model;
    final Vision.Scan scan;
    final boolean bottom,red;
    AutoBoard(Vision.Grid g,Vision.Model model,Vision.Scan scan,boolean bottom,boolean red) {
        this.grid=g;this.model=model;this.scan=scan;this.bottom=bottom;this.red=red;
    }

    // One short-lived finder per frame. All skin candidates use the same
    // geometry, including when a lookup fails and we try to learn a new skin.
    static final class Finder {
        private final int[] p;
        private final int w,h;
        private final boolean jj;
        private Vision.Grid opening,lines,alternate,lastAnchor,refitted;
        private boolean lookedOpening,lookedLines,lookedAlternate;
        Finder(int[] pixels,int width,int height,boolean jj){
            p=pixels;w=width;h=height;this.jj=jj;
        }
        private Vision.Grid opening(){
            if(!lookedOpening){opening=Vision.locate(p,w,h);lookedOpening=true;}
            return opening;
        }
        private Vision.Grid lines(){
            if(!lookedLines){
                lines=Locator.find(p,w,h);
                if(!usable(lines,w,h))lines=Locator.find(p,w,h,true);
                lookedLines=true;
            }
            return lines;
        }
        // A plausible grid can belong to a panel, or to an outer decorative
        // border. Keep a second estimate from broader, fainter rules. Compute
        // it at most once per frame, regardless of how many skins are saved.
        private Vision.Grid alternate(){
            if(!lookedAlternate){
                lookedAlternate=true;
                Vision.Grid a=Locator.find(p,w,h,true,true),g=lines();
                if(usable(a,w,h)&&(g==null||a.x0!=g.x0||a.y0!=g.y0||a.x1!=g.x1||a.y1!=g.y1))
                    alternate=a;
            }
            return alternate;
        }
        // A saved rectangle is only an address at which to read *this* frame.
        // Never assume an opening, a previous piece, or a previous orientation.
        private Vision.Grid fitAnchor(Vision.Grid anchor){
            if(lastAnchor!=anchor){
                lastAnchor=anchor;
                refitted=Vision.refit(p,w,h,anchor);
            }
            return refitted;
        }
        private boolean complete(Vision.Grid g,Vision.Model m){
            return Vision.valid(g,w,h)&&Vision.generals(p,w,h,g,m)&&matches(p,w,h,g,m,jj);
        }
        Vision.Grid recover(Vision.Grid saved,Vision.Model model,int pass){
            if(model==null||!Vision.valid(saved,w,h))return null;
            if(matches(p,w,h,saved,model,jj))return saved;
            Vision.Grid fit=fitAnchor(saved);
            if(fit!=saved&&complete(fit,model))return fit;
            if(pass<=0)return null;
            // After resizing system bars or changing the projection, a small
            // translation can survive even when the rule fit is poor. Spread
            // the search over frames. Reject offsets by the two palaces first.
            float dx=(saved.x1-saved.x0)/8,dy=(saved.y1-saved.y0)/9;
            int band=(pass-1)%6;
            for(int k=0;k<6;k++){
                float sign=k%2==0?1:-1;
                float y=band<4?(band*3+k/2+1)*.105f*sign:band==4?0:(k/2-1)*.085f;
                float x=band<4?0:band==4?(k/2+1)*.06f*sign:.07f*sign;
                Vision.Grid g=new Vision.Grid(saved.x0+x*dx,saved.y0+y*dy,
                        saved.x1+x*dx,saved.y1+y*dy);
                if(complete(g,model))return g;
            }
            return null;
        }
        AutoBoard anchored(Vision.Grid g){
            if(!Vision.valid(g,w,h))return null;
            return ColdBoard.find(p,w,h,jj,null,g);
        }
        AutoBoard learn(){
            AutoBoard candidate=check(p,w,h,opening(),jj);
            if(candidate==null)candidate=check(p,w,h,lines(),jj);
            if(candidate==null)candidate=check(p,w,h,alternate(),jj);
            return candidate;
        }
        AutoBoard midgame(){
            AutoBoard a=ColdBoard.find(p,w,h,jj,lines(),opening());
            if(a!=null||alternate()==null)return a;
            return ColdBoard.find(p,w,h,jj,alternate,null);
        }
        Vision.Grid relocate(Vision.Model model){
            if(model==null)return null;
            if(usable(lines(),w,h)&&matches(p,w,h,lines,model,jj))return lines;
            if(usable(opening(),w,h)&&matches(p,w,h,opening,model,jj))return opening;
            if(alternate()!=null&&Vision.generals(p,w,h,alternate,model)&&matches(p,w,h,alternate,model,jj))
                return alternate;
            if(!usable(lines,w,h))return null;
            // A covered back rank can move the line detector by one or two
            // rows. Test whole-row offsets and allow for the pixel centre of
            // a resampled rule. Never accept geometry alone as a recovery.
            float dy=(lines.y1-lines.y0)/9;
            for(int rank:new int[]{1,-1,2,-2}){
                float shift=(rank+.035f)*dy;
                // Endcap artwork can stretch the fitted span by a few
                // pixels. Keep the centre fixed when testing the inner rules.
                for(int pass=0;pass<2;pass++){
                    float inset=pass*.075f*dy;
                    Vision.Grid g=new Vision.Grid(lines.x0,lines.y0+shift+inset,
                            lines.x1,lines.y1+shift-inset);
                    if(usable(g,w,h)&&Vision.generals(p,w,h,g,model)&&matches(p,w,h,g,model,jj))return g;
                }
            }
            return null;
        }
    }
    static AutoBoard learn(int[] argb,int w,int h,boolean jj) {
        return new Finder(argb,w,h,jj).learn();
    }
    static Vision.Grid relocate(int[] p,int w,int h,Vision.Model model,boolean jj) {
        return new Finder(p,w,h,jj).relocate(model);
    }

    private static boolean usable(Vision.Grid grid,int w,int h){
        return Vision.valid(grid,w,h)&&grid.x1-grid.x0>=Math.min(w,h*.90f)*.62f;
    }

    private static int light(int c){
        return (77*(c>>16&255)+150*(c>>8&255)+29*(c&255))>>8;
    }
    // A blank dialog can hide only the river, leaving all 32 piece centres
    // untouched. Validate the two separating rules as well as the sprites.
    private static boolean river(int[] p,int w,Vision.Grid g){
        float dx=(g.x1-g.x0)/8,dy=(g.y1-g.y0)/9;
        int radius=Math.max(1,Math.round(dy*.12f)),offset=Math.max(1,Math.round(dy*.07f));
        for(int rank=4;rank<=5;rank++){
            int y=Math.round(g.y0+rank*dy),spans=0;
            for(int file=0;file<8;file++){
                for(int line=y-radius;line<=y+radius;line++){
                    int support=0;
                    for(int k=-3;k<=3;k++){
                        int x=Math.round(g.x0+(file+.5f+k*.06f)*dx),i=line*w+x;
                        int v=light(p[i]),a=light(p[i-w*offset])-v,b=light(p[i+w*offset])-v;
                        if(a*b>0 && Math.min(Math.abs(a),Math.abs(b))>=8)support++;
                    }
                    if(support>=4){spans++;break;}
                }
            }
            if(spans<5)return false;
        }
        return true;
    }

    private static boolean matches(int[] p,int w,int h,Vision.Grid grid,Vision.Model model,boolean jj){
        if(!Vision.valid(grid,w,h))return false;
        Vision.Scan scan=Vision.read(p,w,h,grid,model,jj);
        if(!ColdBoard.resolve(p,w,h,grid,jj,scan))return false;
        char[] board=scan.board;
        boolean redBelow=false;
        for(int i=0;i<27;i++){
            if(board[i]=='k')redBelow=true;
        }
        if(!redBelow){
            board=new char[90];
            for(int i=0;i<90;i++)board[i]=scan.board[89-i];
        }
        return Engine.validate(board,true)==null || Engine.validate(board,false)==null;
    }

    // A median of 16 samples per side is insensitive to an empty square, a
    // last-move light or one piece being raised. Measure the stroke colour,
    // not the often quite reddish wood or the outer selection ring.
    private static final class Face {
        final int ink,contrast;
        Face(int[] p,int w,float x,float y,float dx,float dy){
            int count=0,sum=0,squares=0;
            for(int j=-7;j<=7;j++)for(int i=-7;i<=7;i++){
                if(i*i+j*j>49)continue;
                int pixel=p[Math.round(y+j*dy/29)*w+Math.round(x+i*dx/29)];
                int green=(pixel>>>8)&255;
                sum+=green;squares+=green*green;count++;
            }
            int mean=sum/count;
            contrast=(int)Math.sqrt(Math.max(0,(squares-(long)sum*sum/count)/count));
            int strokes=0,redness=0;
            for(int j=-7;j<=7;j++)for(int i=-7;i<=7;i++){
                if(i*i+j*j>49)continue;
                int pixel=p[Math.round(y+j*dy/29)*w+Math.round(x+i*dx/29)];
                int green=(pixel>>>8)&255;
                if(green<mean-contrast/2){redness+=((pixel>>>16)&255)-green;strokes++;}
            }
            ink=strokes<5?0:redness/strokes;
        }
    }

    static AutoBoard check(int[] p,int w,int h,Vision.Grid g,boolean jj){
        if(!usable(g,w,h)||!river(p,w,g))return null;
        float dx=(g.x1-g.x0)/8,dy=(g.y1-g.y0)/9;
        int[] high=new int[16],low=new int[16],contrast=new int[32];
        Face[] faces=new Face[90];
        int a=0,b=0;
        for(int i=0;i<90;i++){
            Face face=faces[i]=new Face(p,w,g.x0+(i%9)*dx,g.y0+(i/9)*dy,dx,dy);
            if(Vision.START.charAt(i)=='.')continue;
            contrast[a+b]=face.contrast;
            if(i<45)high[a++]=face.ink;else low[b++]=face.ink;
        }
        Arrays.sort(high);Arrays.sort(low);Arrays.sort(contrast);
        boolean bottom=low[8]>high[8];
        int redInk=Math.max(high[8],low[8]),blackInk=Math.min(high[8],low[8]);
        if(contrast[16]<26||redInk<33||redInk-blackInk<24)return null;
        int threshold=Math.max((redInk+blackInk)/2,redInk*7/10);
        int floor=contrast[16]*63/100;
        int from=-1,to=-1;
        char[] layout=new char[90];
        for(int i=0;i<90;i++){
            int screen=bottom?i:89-i;
            char c=layout[screen]=Vision.START.charAt(i);
            Face f=faces[screen];
            boolean red=f.contrast>=floor&&f.ink>threshold;
            if(Character.isUpperCase(c)){
                if(!red){
                    if(from!=-1)return null;
                    from=i;
                }
            }else if(red){
                if(to!=-1)return null;
                to=i;
            }else if(c!='.'&&(f.contrast<floor||f.ink>blackInk+(redInk-blackInk)/3))return null;
        }
        if(from!=-1||to!=-1){
            if(!Engine.legal(Vision.START.toCharArray(),true,from,to))return null;
            int source=bottom?from:89-from,target=bottom?to:89-to;
            layout[target]=layout[source];layout[source]='.';
        }
        try {
            Vision.Model model=Vision.train(p,w,h,g,layout,true);
            Vision.Scan scan=Vision.read(p,w,h,g,model,jj);
            if(!Arrays.equals(scan.board,layout))return null;
            for(boolean doubt:scan.unsure)if(doubt)return null;
            return new AutoBoard(g,model,scan,bottom,from<0);
        }catch(IllegalArgumentException invalid){return null;}
    }
}
