package cn.yiju.xiangqi;

/**
 * Evidence from the previous move. Coordinates stay in screen order until
 * valid() checks a predecessor of the normalized board. The marker colors
 * never identify the player. Both sides may use the same marking color.
 */
final class LastMove {
    final int from,to;
    final boolean red; // side to play next, opposite the man at 'to'
    private LastMove(int from,int to,char moved){
        this.from=from;this.to=to;red=Character.isLowerCase(moved);
    }

    /** Validate the piece's direction, blockers, checks and possible captures.
     * Captured material is unknown. Try each admissible occupant in the prior
     * position, including a cannon capture which requires a screen. */
    boolean valid(char[] normalized,boolean redBottom){
        if(normalized==null||normalized.length!=90)return false;
        int f=redBottom?from:89-from,t=redBottom?to:89-to;
        if(normalized[f]!='.'||normalized[t]=='.'||Character.isUpperCase(normalized[t])==red||
                Engine.validate(normalized,red)!=null)return false;
        char[] before=normalized.clone();
        before[f]=before[t];
        String removed=red?".PNRCAB":".pnrcab";
        for(int i=0;i<removed.length();i++){
            before[t]=removed.charAt(i);
            if(Engine.legal(before,!red,f,t))return true;
        }
        return false;
    }

    static LastMove detect(int[] rgb,int w,int h,Vision.Grid grid,char[] normalized,boolean bottom,boolean jj){
        if(normalized==null||normalized.length!=90)return null;
        char[] screen=normalized;
        if(!bottom){
            screen=new char[90];
            for(int i=0;i<90;i++)screen[i]=normalized[89-i];
        }
        LastMove mark=read(rgb,w,h,grid,screen,jj);
        return mark!=null&&mark.valid(normalized,bottom)?mark:null;
    }

    /** Read a pair from the existing board crop. The caller must check valid()
     * after orientation is known. Do not retain any pixels between frames. */
    static LastMove read(int[] rgb,int w,int h,Vision.Grid grid,char[] screen,boolean jj){
        if(rgb==null||w<=0||h<=0||(long)w*h>rgb.length||screen==null||
                screen.length!=90||!Vision.valid(grid,w,h))return null;
        return new Frame(rgb,w,h,grid).read(screen,jj);
    }

    private static final int N=40;
    private static final float[] X=new float[N],Y=new float[N];
    static {
        for(int i=0;i<N;i++){
            X[i]=(float)Math.cos(2*Math.PI*i/N);
            Y[i]=(float)Math.sin(2*Math.PI*i/N);
        }
    }

    private static final class Frame {
        final int[] rgb;
        final int w,h;
        final float x0,y0,dx,dy;
        float x,y;
        Frame(int[] p,int w,int h,Vision.Grid grid){
            rgb=p;this.w=w;this.h=h;x0=grid.x0;y0=grid.y0;
            dx=(grid.x1-x0)/8;dy=(grid.y1-y0)/9;
        }
        void cell(int i){x=x0+(i%9)*dx;y=y0+(i/9)*dy;}
        int pixel(float rx,float ry){
            int xx=Math.round(x+dx*rx),yy=Math.round(y+dy*ry);
            return xx<0||yy<0||xx>=w||yy>=h?0:rgb[yy*w+xx];
        }
        int polar(int i,float r){return pixel(X[i]*r,Y[i]*r);}
        // High on a white halo, low on warm wooden pieces or green legal dots.
        static int white(int c){
            int r=c>>16&255,g=c>>8&255,b=c&255;
            int hi=Math.max(r,Math.max(g,b)),lo=Math.min(r,Math.min(g,b));
            return lo-((hi-lo)>>1);
        }
        // The board grid can be off by a few pixels near a bevel. Use
        // the centroid of the small white disc for subcell registration.
        boolean whiteDot(){
            int sum=0,sx=0,sy=0;
            for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
                int value=Math.max(0,white(pixel(i*.034f,j*.034f))-187);
                sx+=value*i;sy+=value*j;sum+=value;
            }
            if(sum<120)return false;
            x+=sx*.034f*dx/sum;y+=sy*.034f*dy/sum;
            int light=0,core=0,outer=0,edge=0;
            for(int i=0;i<N;i+=2){
                int value=white(polar(i,.044f));
                core+=value;
                if(value>=188)light++;
                outer+=white(polar(i,.291f));
                int peak=0;
                for(int k=0;k<=12;k++)peak=Math.max(peak,white(polar(i,.142f+k*.009f)));
                edge+=peak;
            }
            // A bright center and a faint outer ring on a darker intersection.
            return light>=7&&core>=174*(N/2)&&core-outer>=47*(N/2)&&edge-outer>=18*(N/2);
        }
        int halo(boolean jj){
            int score=0;float vx=0,vy=0;
            for(int i=0;i<N;i++){
                int peak=0;
                // The light rim can be thin and off-center due to the piece shadow.
                for(int k=0;k<=21;k++)peak=Math.max(peak,white(polar(i,.411f+.010f*k)));
                int weight=Math.min(24,Math.max(0,peak-(jj?154:144)));
                score+=weight;vx+=weight*X[i];vy+=weight*Y[i];
            }
            // Local glare on one side or a nearby bright dot can look
            // like part of a ring. Reward coverage around the piece.
            return score-Math.round(.85f*(float)Math.hypot(vx,vy));
        }
        // The white pieces on a two-tone board can all saturate halo(). For a
        // dark piece measure a separate bright rim against the dark face
        // and the board just outside it. The lower arc is often in
        // shadow, so require contrast on both sides of the upper arc.
        boolean darkRim(){
            int dark=0,rim=0,bright=0,left=0,right=0;
            for(int i=0;i<N;i++){
                int inner=white(polar(i,.39f));
                if(inner<130)dark++;
                int peak=0;
                for(int k=0;k<=11;k++)peak=Math.max(peak,white(polar(i,.437f+.009f*k)));
                if(peak<150||peak-inner<35||peak-white(polar(i,.59f))<16)continue;
                rim++;
                if(peak>=168)bright++;
                if(i>=3*N/4)right++;
                else if(i>=N/2)left++;
            }
            return dark>=26&&rim>=9&&bright>=5&&left>=3&&right>=3;
        }

        // Colored skins. Keep red, green, blue and violet separate and
        // suppress the ochre board, black strokes and white highlights.
        static int accent(int c){
            int r=c>>16&255,g=c>>8&255,b=c&255;
            if(r>=120&&r-g>64&&r-b>42&&g-b<36)return 1;
            if(g>=85&&g-r>40&&g>=b-12)return 2;
            if(b>=105&&b-r>45&&b-g>28)return 3;
            if(b>=116&&b-g>55&&r-g>45)return 4;
            return 0;
        }
        int dot(){
            int type=accent(pixel(0,0));
            if(type==0)return 0;
            // A task-return animation may leave a slightly scaled grid. The
            // small filled dot is less tolerant of this than the piece face.
            // Recentre inside the dot, then check the solid core and clear rim.
            int count=0,sx=0,sy=0;
            for(int i=-5;i<=5;i++)for(int j=-5;j<=5;j++){
                if(accent(pixel(i*.032f,j*.032f))!=type)continue;
                sx+=i;sy+=j;count++;
            }
            if(count<9)return 0;
            float cx=x,cy=y;
            x+=sx*.032f*dx/count;y+=sy*.032f*dy/count;
            int inner=0,outer=0;
            for(int i=0;i<N;i+=2){
                if(accent(polar(i,.048f))==type)inner++;
                if(accent(polar(i,.27f))==type)outer++;
            }
            x=cx;y=cy;
            return inner>=14&&outer<=4?type:0;
        }
        boolean ring(int type){
            int hits=0;
            for(int i=0;i<N;i++){
                for(int k=0;k<=16;k++)if(accent(polar(i,.416f+k*.01f))==type){
                    hits++;break;
                }
            }
            return hits>=N*3/5;
        }
        // A four-corner or square highlight is distinct from the circular
        // marker on our own arrow's origin. Sample beyond that circle.
        int corners(){
            int shared=0;
            for(int sy=-1;sy<=1;sy+=2)for(int sx=-1;sx<=1;sx+=2){
                // 34 samples fit in each of four packed six-bit counters.
                int count=0;
                for(int a=0;a<7;a++)for(int b=0;b<7;b++){
                    if(a+b<5)continue;
                    int c=accent(pixel((.318f+.026f*a)*sx,(.318f+.026f*b)*sy));
                    if(c!=0)count+=1<<((c-1)*6);
                }
                int type=0;
                for(int k=0;k<4;k++)if((count>>(k*6)&63)>=9)type=k+1;
                if(type==0||shared!=0&&type!=shared)return 0;
                shared=type;
            }
            return shared;
        }
        // The offset of the source disc may come from the shape of a
        // highlight, or from displacement of the entire grid. Prefer
        // the calibrated centers. Retry with the offset if ambiguous.
        LastMove illuminated(char[] board,boolean jj,int from,float ax,float ay){
            int best=0,runner=0,to=-1;
            int darkBest=0,darkRunner=0,darkTo=-1,black=0,red=0,saturated=0;
            for(int i=0;i<90;i++)if(board[i]!='.'){
                cell(i);x+=ax;y+=ay;
                int score=halo(jj);
                if(score>best){runner=best;best=score;to=i;}
                else if(score>runner)runner=score;
                if(Character.isLowerCase(board[i])){
                    black++;
                    if(score>darkBest){darkRunner=darkBest;darkBest=score;darkTo=i;}
                    else if(score>darkRunner)darkRunner=score;
                }else{
                    red++;
                    if(score>=22*N)saturated++;
                }
            }
            if(!jj&&saturated>=3&&3*saturated>=2*red){
                // A unique white source has already been observed. Only try
                // same-side contrast when the opposing faces are washed out.
                if(black<3||darkBest<160||darkBest-darkRunner<100||darkBest<2*darkRunner)return null;
                cell(darkTo);x+=ax;y+=ay;
                if(!darkRim())return null;
                to=darkTo;
            }else if(best<100||best-runner<40||(!jj&&runner>14*N)){
                // Even a small grid offset can turn two nearly full bright
                // faces into a false winner. Wait for an isolated ring.
                return null;
            }
            int file=Math.abs(to%9-from%9),rank=Math.abs(to/9-from/9);
            switch(Character.toLowerCase(board[to])){
                case 'r': case 'c': if(file*rank!=0)return null;break;
                case 'p': case 'k': if(file+rank!=1)return null;break;
                case 'n': if(file*rank!=2)return null;break;
                case 'a': if(file!=1||rank!=1)return null;break;
                case 'b': if(file!=2||rank!=2)return null;break;
                default:return null;
            }
            return new LastMove(from,to,board[to]);
        }
        LastMove read(char[] board,boolean jj){
            int whiteFrom=-1,dotFrom=-1,type=0,frameFrom=-1,frameTo=-1;
            float ax=0,ay=0;
            for(int i=0;i<90;i++){
                cell(i);
                boolean empty=board[i]=='.';
                if(corners()!=0){
                    if(empty)frameFrom=frameFrom==-1?i:-2;
                    else frameTo=frameTo==-1?i:-2;
                }
                if(!empty)continue;
                int c=dot();
                if(c!=0){dotFrom=dotFrom==-1?i:-2;type=c;}
                float xx=x,yy=y;
                if(whiteDot()){
                    whiteFrom=whiteFrom==-1?i:-2;
                    ax=x-xx;ay=y-yy;
                }
            }
            // White markers coexist with green legal-move dots and colored
            // threat highlights. Never pair the latter with the white dot.
            if(whiteFrom==-2)return null;
            if(whiteFrom>=0){
                LastMove m=illuminated(board,jj,whiteFrom,0,0);
                if(m!=null)return m;
                return illuminated(board,jj,whiteFrom,ax,ay);
            }
            if(frameFrom>=0&&frameTo>=0)return new LastMove(frameFrom,frameTo,board[frameTo]);
            if(dotFrom<0)return null;
            int to=-1;
            for(int i=0;i<90;i++)if(board[i]!='.'){
                cell(i);
                if(!ring(type))continue;
                if(to!=-1)return null;
                to=i;
            }
            return to<0?null:new LastMove(dotFrom,to,board[to]);
        }
    }
}
