package cn.yiju.xiangqi;

import java.util.Arrays;

/** No stored skin or orientation required. Match the strokes independently of
 * the palette, then learn the local colours only from an unambiguous board. */
final class ColdBoard {
    private static final String TYPES="rnbakcpRNBAKCP";
    private static final int N=197;
    private static final int[] X=new int[N],Y=new int[N];
    private static final float[] NORM=new float[56];
    static {
        int k=0;
        for(int y=-8;y<=8;y++)for(int x=-8;x<=8;x++)if(x*x+y*y<=64){
            X[k]=x;Y[k++]=y;
        }
        for(int c=0;c<56;c++){
            int sum=0;
            for(int i=0;i<N;i++){
                int a=GlyphWeights.FILTERS[N*c+i];sum+=a*a;
            }
            NORM[c]=(float)(1/Math.sqrt(sum));
        }
    }
    private final int[] p;
    private final int w,h;
    private final boolean jj;
    private final int[] green=new int[N],red=new int[N],patch=new int[21*21];
    private final float[] score=new float[7];
    private final float[] lift=new float[90],scale=new float[90];
    private float dx,dy;
    private int family;
    private boolean palace;
    private ColdBoard(int[] p,int w,int h,boolean jj){
        this.p=p;this.w=w;this.h=h;this.jj=jj;
    }
    // Re-read an otherwise good template scan from this frame alone. The
    // template can corroborate a glyph, but is never used to supply one.
    static boolean resolve(int[] p,int w,int h,Vision.Grid g,boolean jj,Vision.Scan scan){
        int count=0;
        for(boolean u:scan.unsure)if(u&&++count>2)return false;
        if(count==0)return true;
        if(!Vision.valid(g,w,h)||p==null||(long)w*h>p.length)return false;
        ColdBoard r=new ColdBoard(p,w,h,jj);
        r.dx=(g.x1-g.x0)/8;r.dy=(g.y1-g.y0)/9;r.family=jj?14:0;
        char[] board=scan.board.clone();
        for(int i=0;i<90;i++)if(scan.unsure[i]){
            char label=r.verifyPiece(g,i,board[i]);
            if(label=='?')return false;
            board[i]=label;
        }
        // Validation can veto conflicting evidence, never choose between
        // ambiguous pieces. Commit both cells together or neither.
        boolean redBelow=false;
        for(int i=0;i<27;i++)if(board[i]=='k')redBelow=true;
        char[] oriented=board;
        if(!redBelow){
            oriented=new char[90];
            for(int i=0;i<90;i++)oriented[i]=board[89-i];
        }
        if(Engine.validate(oriented,true)!=null&&Engine.validate(oriented,false)!=null)return false;
        for(int i=0;i<90;i++)if(scan.unsure[i]){
            scan.board[i]=board[i];scan.unsure[i]=false;
        }
        return true;
    }
    // Try the centre first, then an enlarged or lifted face. An unclassified
    // square needs stronger evidence than a tentative template label. A
    // blank patch, selection ring or disappearing sprite proves no vacancy.
    private static final float[][] VERIFY={
        {0,0,1},{0,0,.88f},{0,0,1.14f},{0,0,1.27f},
        {.06f,-.18f,1.18f},{0,-.16f,1.14f},{0,-.25f,1.16f},
        {0,-.35f,1.14f},{0,-.39f,1.16f}
    };
    private char verifyPiece(Vision.Grid g,int i,char hint){
        if(Vision.sourceMarker(p,w,h,g,i))return '?';
        palace=(i<27||i>=63)&&i%9>=3&&i%9<=5;
        float min=hint=='.'?.71f:.63f,gap=hint=='.'?.14f:.10f;
        char result='?';
        for(float[] t:VERIFY){
            float x=g.x0+dx*(i%9+t[0]),y=g.y0+dy*(i/9+t[1]),zoom=t[2];
            if(x<dx*.32f*zoom||y<dy*.32f*zoom||x+dx*.32f*zoom>=w||y+dy*.32f*zoom>=h)continue;
            classify(x,y,zoom,true);
            if(contrast<21||best<min||best-second<gap)continue;
            char label=choice;
            classify(x,y,zoom*(zoom>1?.955f:1.045f),true);
            if(contrast<20||choice!=label||best<min-.04f||best-second<gap-.015f)continue;
            if((hint!='.'&&hint!=label)||(result!='?'&&result!=label))return '?';
            result=label;
        }
        return result;
    }
    static AutoBoard find(int[] p,int w,int h,boolean jj){
        return new AutoBoard.Finder(p,w,h,jj).midgame();
    }
    static AutoBoard find(int[] p,int w,int h,boolean jj,Vision.Grid lines,Vision.Grid opening){
        ColdBoard reader=new ColdBoard(p,w,h,jj);
        AutoBoard a=reader.check(lines);
        if(a!=null)return a;
        a=reader.check(opening);
        if(a!=null)return a;
        if(lines==null)return null; // Finder owns the alternate line search.
        float step=(lines.y1-lines.y0)/9;
        for(int offset:new int[]{0,1,-1,2,-2}){
            float shift=(offset+.035f)*step;
            for(int pass=0;pass<2;pass++){
                float inset=pass*.075f*step;
                a=reader.check(new Vision.Grid(lines.x0,lines.y0+shift+inset,lines.x1,lines.y1+shift-inset));
                if(a!=null)return a;
            }
        }
        return null;
    }
    private AutoBoard check(Vision.Grid g){
        if(!Vision.valid(g,w,h)||g.x1-g.x0<Math.min(w,h*.9f)*.62f)return null;
        dx=(g.x1-g.x0)/8;dy=(g.y1-g.y0)/9;
        family=jj?14:0;
        char[] b=new char[90];
        Arrays.fill(b,'.');Arrays.fill(lift,0);Arrays.fill(scale,1);
        // Reject other screens and rank aliases before scanning the rest.
        int kings=0;
        for(int start=0;start<=63;start+=63){
            int seen=0;
            for(int j=0;j<9;j++){
                int i=start+3+j%3+9*(j/3);
                char c=b[i]=cell(g,i);
                if(c=='?')return null;
                if(c=='k'||c=='K'){
                    int bit=c=='k'?1:2;
                    if(seen!=0||(kings&bit)!=0)return null;
                    kings|=bit;seen++;
                }
            }
            if(seen!=1)return null;
        }
        boolean bottom=false;
        for(int i=0;i<90;i++){
            if(!((i<27||i>=63)&&i%9>=3&&i%9<=5))b[i]=cell(g,i);
            if(b[i]=='?')return null;
            if(i<27&&b[i]=='k')bottom=true;
        }
        char[] normalized=b;
        if(!bottom){
            normalized=new char[90];
            for(int i=0;i<90;i++)normalized[i]=b[89-i];
        }
        boolean canRed=Engine.validate(normalized,true)==null;
        if(!canRed&&Engine.validate(normalized,false)!=null)return null;
        Vision.Model learned=Vision.midgame(p,w,h,g,b,lift,scale);
        if(learned==null)return null;
        Vision.Scan scan=Vision.read(p,w,h,g,learned,jj);
        if(!resolve(p,w,h,g,jj,scan)||!Arrays.equals(b,scan.board))return null;
        // The session or photo reader resolves the turn separately.
        return new AutoBoard(g,learned,scan,bottom,canRed);
    }
    private float contrast,best,second;
    private char choice;
    private static final float[][] EXTRA={{0,.91f},{0,1.10f},{-.16f,1.14f},{-.35f,1.14f},{0,1.26f},
        {-.25f,1.16f},{-.39f,1.16f}};
    private static final float[] FONT_SCALES={1,.86f,1.16f};
    // A colour filter can move an ivory disc to the wood palette or vice
    // versa. Test both sets of strokes together. Accept the same colour AND
    // glyph at two nearby scales; never use a legal move to supply the label.
    private char confirm(float x,float y,float zoom){
        classify(x,y,zoom,true);
        if(contrast<16||best<.63f||best-second<.095f)return '?';
        char label=choice;
        classify(x,y,zoom*(zoom>1?.965f:1.035f),true);
        return choice==label&&best>.59f&&best-second>.08f?label:'?';
    }
    private char cell(Vision.Grid g,int i){
        float x=g.x0+dx*(i%9),y=g.y0+dy*(i/9);
        palace=(i<27||i>=63)&&i%9>=3&&i%9<=5;
        classify(x,y,1,false);
        if(contrast<21){
            if(contrast>=16&&best>.50f)return confirm(x,y,1);
            return '.';
        }
        if(best>.54f&&best-second>.043f)return choice;
        float normal=best,sd=contrast;
        if(!jj&&sd<34&&normal<.41f)return '.';
        for(float[] alt:EXTRA){
            classify(x,y+dy*alt[0],alt[1],false);
            if(contrast>=19&&best>Math.max(.57f,normal+.030f)&&best-second>.069f){
                if(alt[0]!=0||alt[1]>1.2f){lift[i]=alt[0];scale[i]=alt[1];}
                return choice;
            }
        }
        if(sd<31&&normal<.44f)return '.';
        if(normal<.40f&&Vision.sourceMarker(p,w,h,g,i))return '.';
        for(float zoom:FONT_SCALES){
            char label=confirm(x,y,zoom);
            if(label!='?')return label;
        }
        return '?';
    }
    // Zero-mean correlation separates stroke shape from brightness.
    // The ivory/charcoal bank also covers light strokes on dark discs.
    private void classify(float x,float y,float zoom,boolean both){
        best=second=contrast=0;choice='.';Arrays.fill(score,0);
        float sx=dx*zoom/25,sy=dy*zoom/25;
        int base=-1;
        for(int j=-10;j<=10;j++)for(int i=-10;i<=10;i++)
            patch[21*(10+j)+10+i]=Vision.sample(p,w,h,x+i*sx,y+j*sy);
        for(int oy=-2;oy<=2;oy++)for(int ox=-2;ox<=2;ox++){
            int sum=0,squares=0,chroma=0,warmth=0;
            for(int k=0;k<N;k++){
                int rgb=patch[21*(10+Y[k]+oy)+10+X[k]+ox];
                int a=green[k]=rgb>>8&255;red[k]=rgb>>16;
                sum+=a;squares+=a*a;chroma+=red[k]-a;warmth+=a-(rgb&255);
            }
            int mean=(sum+N/2)/N;
            float variance=squares/(float)N-(sum/(float)N)*(sum/(float)N);
            if(variance<1)continue;
            float sd=(float)Math.sqrt(variance);
            if(ox==0&&oy==0)contrast=sd;
            if(sd<13)continue;
            int count=0,ink=0;
            for(int k=0;k<N;k++){
                green[k]-=mean;
                if(green[k]<-sd*.5f){count++;ink+=red[k]-mean-green[k];}
            }
            if(count<12)continue;
            boolean isRed=ink>count*45||ink>count*26&&ink>count*(chroma/N+6);
            boolean ivory=!both&&!jj&&warmth<N*23;
            int group=(ivory?28:family)+(isRed?7:0);
            float norm=(float)(1/Math.sqrt(variance*N));
            for(int bank=0;bank<(jj||both?2:1);bank++,group+=28)for(int c=0;c<7;c++){
                if(!palace&&(c==3||c==4))continue;
                int dot=0,kernel=(group+c)*N;
                for(int k=0;k<N;k++)dot+=green[k]*GlyphWeights.FILTERS[kernel+k];
                float value=dot*NORM[group+c]*norm;
                if(value>score[c])score[c]=value;
                if(value>best){best=value;choice=TYPES.charAt(group%14+c);base=c;}
            }
        }
        for(int c=0;c<7;c++)if(c!=base)second=Math.max(second,score[c]);
    }
}
