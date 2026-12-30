package cn.yiju.xiangqi;

import java.io.*;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Local template recognizer for a front-facing Xiangqi board.
 * No platform APIs, external models, image files or network requests.
 * Coordinates are pixel centers on the *screen*, including when black is below.
 */
public final class Vision {
    private Vision() {}

    public static final class Grid {
        public final float x0, y0, x1, y1;
        public Grid(float x0, float y0, float x1, float y1) {
            this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1;
        }
        private float dx() { return (x1-x0)/8; }
        private float dy() { return (y1-y0)/9; }
    }
    public static final class Scan {
        public final char[] board = new char[90];
        public final boolean[] unsure = new boolean[90];
        private Scan() { Arrays.fill(board, '.'); }
    }

    static final String START = "rnbakabnr........." + ".c.....c." + "p.p.p.p.p" +
        ".................." + "P.P.P.P.P" + ".C.....C." + ".........RNBAKABNR";
    private static boolean valid(int[] pixels, int w, int h) {
        return pixels!=null && w>=144 && h>=160 && (long)w*h<=pixels.length;
    }
    static boolean valid(Grid g, int w, int h) {
        return g!=null && g.dx()>=16 && g.dy()>=16 &&
            g.dx()/g.dy()>=0.75f && g.dx()/g.dy()<=1.33f &&
            g.x0>=g.dx()*.28f && g.y0>=g.dy()*.28f &&
            g.x1<=w-g.dx()*.28f && g.y1<=h-g.dy()*.28f;
    }
    private static int gray(int rgb) {
        return (77*((rgb>>16)&255) + 150*((rgb>>8)&255) + 29*(rgb&255))>>8;
    }
    private static int box(int[] integral, int pitch, int x, int y, int radius) {
        int a = (y-radius)*pitch + x-radius, b=a+(2*radius+1)*pitch;
        return integral[b+2*radius+1]-integral[b]-integral[a+2*radius+1]+integral[a];
    }

    /**
     * Search for the opening layout by its distribution of strokes at two
     * back ranks, two cannon ranks and the alternating pawn ranks. The
     * score subtracts empty-square energy, suppressing text outside the board.
     * A second pass fits the lines through unoccupied intersections.
     */
    public static Grid locate(int[] pixels, int w, int h) {
        if(!valid(pixels,w,h)) return null;
        float unit=Math.min(w/9f,h/10f);
        float scale=Math.max(1,unit/30f);
        int W=(int)(w/scale), H=(int)(h/scale);
        if((long)W*H>2000000) return null;
        int[] l=new int[W*H];
        for(int y=0;y<H;y++) {
            int a=(int)((y+.5f)*scale)*w;
            for(int x=0;x<W;x++) l[y*W+x]=gray(pixels[a+(int)((x+.5f)*scale)]);
        }
        int pitch=W+1;
        int[] ii=new int[pitch*(H+1)];
        for(int y=1;y<H-1;y++) {
            int sum=0;
            for(int x=1;x<W-1;x++) {
                int k=y*W+x;
                int d=Math.abs(l[k-1]-l[k+1])+Math.abs(l[k-W]-l[k+W]);
                sum+=Math.max(0,Math.min(100,d-9));
                ii[(y+1)*pitch+x+1]=sum+ii[y*pitch+x+1];
            }
        }
        float s=unit/scale, best=0;
        Grid result=null;
        int[] rank=new int[H], cannon=new int[H], pawn=new int[H];
        // Cache each horizontal pattern before trying different rank spacings.
        for(float dx=.75f*s;dx<=1.03f*s;dx+=.36f) {
            int r=Math.max(3,Math.round(dx*.25f));
            int margin=Math.max(r+1,(int)(dx*.35f));
            for(int x=margin;x+8*dx<=W-2-margin;x+=2) {
                for(int y=r+1;y<H-r-1;y++) {
                    int all=0, even=0, c=0;
                    for(int i=0;i<9;i++) {
                        int cell=box(ii,pitch,Math.round(x+i*dx),y,r);
                        all+=cell;
                        if((i&1)==0) even+=cell;
                        if(i==1||i==7) c+=cell;
                    }
                    rank[y]=all; pawn[y]=3*even-all; cannon[y]=3*c-all;
                }
                for(float dy=dx*.94f;dy<dx*1.071f;dy+=.35f) {
                    int d1=Math.round(dy), d2=Math.round(2*dy), d3=Math.round(3*dy);
                    int d4=Math.round(4*dy), end=Math.round(9*dy);
                    for(int y=margin;y+end<H-margin-1;y+=2) {
                        int b=y+end;
                        int positive=2*(rank[y]+rank[b])+pawn[y+d3]+pawn[b-d3]+cannon[y+d2]+cannon[b-d2];
                        int negative=rank[y+d1]+rank[b-d1]+rank[y+d4]+rank[b-d4];
                        int asymmetric=Math.abs(rank[y]-rank[b]);
                        float score=(positive-negative-asymmetric)/(float)((2*r+1)*(2*r+1));
                        if(score>best) {
                            best=score;
                            result=new Grid((x+.5f)*scale,(y+.5f)*scale,
                                (x+8*dx+.5f)*scale,(b+.5f)*scale);
                        }
                    }
                }
            }
        }
        if(best<180 || !valid(result,w,h)) return null;
        return refit(pixels,w,h,result);
    }

    // Fit the actual rules near a previously confirmed rectangle. No assumption
    // about the residents of the two end ranks is needed for this operation.
    static Grid refit(int[] pixels,int w,int h,Grid result) {
        if(!valid(result,w,h))return null;
        float[] x=fit(pixels,w,h,result,true),y=fit(pixels,w,h,result,false);
        Grid refined=new Grid(x[0],y[0],x[1],y[1]);
        return valid(refined,w,h)?refined:result;
    }

    // Match narrow dark or light grid lines. Use an end-to-end fit because
    // a single rank / file can be interrupted by palace lines or river text.
    private static float[] fit(int[] p,int w,int h,Grid g,boolean vertical) {
        float start=vertical?g.x0:g.y0, stop=vertical?g.x1:g.y1;
        float along=vertical?g.y0:g.x0, step=vertical?g.dy():g.dx();
        int count=vertical?9:10, length=vertical?10:9;
        int n=vertical?w:h, m=vertical?h:w;
        float[] profile=new float[n];
        int axis=vertical?1:w, perp=vertical?w:1;
        int off=Math.max(1,Math.round(.037f*step));
        for(int x=off;x<n-off;x++) {
            int edge=0,qty=0;
            for(int j=1;j<length-1;j++) {
                for(int k=-4;k<=4;k++) {
                    if(k==0) continue;
                    int a=Math.round(along+(j+k*.078f)*step);
                    if(a<0 || a>=m) continue;
                    int q=axis*x+perp*a;
                    int l=gray(p[q-axis*off]), r=gray(p[q+axis*off]), c=gray(p[q]);
                    int v=Math.abs(l+r-2*c)-Math.abs(l-r);
                    edge+=Math.min(100,Math.max(0,v)); qty++;
                }
            }
            profile[x]=(float)edge/Math.max(1,qty);
        }
        float[] ret={start,stop};
        float best=0;
        int range=Math.round(step*.40f);
        for(int a=-range;a<=range;a++) for(int b=-range;b<=range;b++) {
            float u=start+a,v=stop+b, score=0;
            for(int i=1;i<count-1;i++) {
                int x=Math.round(u+(v-u)*i/(count-1));
                if(x>0&&x<n-1) score+=Math.min(42f,profile[x]+.35f*(profile[x-1]+profile[x+1]));
            }
            score-=(Math.abs(a)+Math.abs(b)+Math.abs(a-b))*.9f/Math.max(1,range);
            if(score>best) { best=score; ret[0]=u; ret[1]=v; }
        }
        return ret;
    }

    // Compare the face of the piece only. Move indicators usually occupy
    // the rim. Sampling a small area per pixel keeps thin strokes stable
    // when the projection is rescaled or the initial image was compressed.
    private static final int SIDE=27, MID=SIDE/2, RAD=9, SHIFT=3;
    private static final int[] MASK=mask();
    private static int[] mask() {
        int[] m=new int[SIDE*SIDE]; int k=0;
        for(int j=-RAD;j<=RAD;j++) for(int i=-RAD;i<=RAD;i++)
            if(j*j+i*i<=RAD*RAD) m[k++]=(MID+j)*SIDE+MID+i;
        return Arrays.copyOf(m,k);
    }
    static int sample(int[] p,int w,int h, float x,float y) {
        int a=Math.min(w-2,Math.max(0,(int)x));
        int b=Math.min(h-2,Math.max(0,(int)y));
        int u=Math.max(0,Math.min(256,(int)((x-a)*256)));
        int v=Math.max(0,Math.min(256,(int)((y-b)*256)));
        int k=a+b*w;
        int A=p[k], B=p[k+1], C=p[k+w], D=p[k+w+1];
        int top=((A&0xff00ff)*(256-u)+(B&0xff00ff)*u)>>>8 & 0xff00ff;
        int bot=((C&0xff00ff)*(256-u)+(D&0xff00ff)*u)>>>8 & 0xff00ff;
        int g0=((A>>8)&255)*(256-u)+((B>>8)&255)*u;
        int g1=((C>>8)&255)*(256-u)+((D>>8)&255)*u;
        return ((top*(256-v)+bot*v)>>>8 & 0xff00ff) |
            (((g0*(256-v)+g1*v)>>>8)&0xff00);
    }
    private static void patch(int[] p,int w,int h,Grid g,int cell,int[] out) {
        patch(p,w,h,g.x0+g.dx()*(cell%9),g.y0+g.dy()*(cell/9),g.dx(),g.dy(),out);
    }
    private static void patch(int[] p,int w,int h,float x0,float y0,float dx,float dy,int[] out) {
        float stepX=dx/SIDE,stepY=dy/SIDE;
        float left=x0-MID*stepX;
        float top=y0-MID*stepY;
        for(int j=0,k=0;j<SIDE;j++) for(int i=0;i<SIDE;i++,k++) {
            float x=left+i*stepX, y=top+j*stepY;
            if(stepX<1.6f) out[k]=sample(p,w,h,x,y);
            else {
                float a=stepX*.24f,b=stepY*.24f;
                int v0=sample(p,w,h,x-a,y-b),v1=sample(p,w,h,x+a,y-b);
                int v2=sample(p,w,h,x-a,y+b),v3=sample(p,w,h,x+a,y+b);
                int rb=((v0&0xff00ff)+(v1&0xff00ff)+(v2&0xff00ff)+(v3&0xff00ff))>>>2;
                int gr=((v0&0xff00)+(v1&0xff00)+(v2&0xff00)+(v3&0xff00))>>>2;
                out[k]=(rb&0xff00ff)|(gr&0xff00);
            }
        }
    }
    private static int sq(int a) { return a*a; }
    // Explicitly include red - green. The same glyph (e.g. 炮) may appear
    // on both sides with only a difference in stroke color.
    private static int norm(int r,int g,int b) {
        return sq(r)+sq(g)+sq(b)+sq(r-g);
    }
    private static int energy(int[] tile,int[] face) {
        for(int i=0;i<face.length;i++) face[i]=tile[MASK[i]];
        return variance(face);
    }
    private static int variance(int[] face) {
        int r=0,g=0,b=0,energy=0,n=0;
        for(int v:face) {
            if(v<0) continue;
            int rr=v>>16,gg=(v>>8)&255,bb=v&255;
            r+=rr; g+=gg; b+=bb; energy+=norm(rr,gg,bb); n++;
        }
        if(n==0) return 0;
        return energy-(int)(((long)r*r+(long)g*g+(long)b*b+(long)(r-g)*(r-g))/n);
    }
    private static final class Template {
        final char piece;
        final int[] face;
        final int energy;
        Template(char piece,int[] face) {
            this.piece=piece;
            this.face=face;
            energy=variance(face);
        }
    }
    private static final int MAGIC=0x58475101;
    /** Only small circular face samples are kept. No full frame is stored. */
    public static final class Model {
        private final Template[] faces;
        private volatile Template[] softened;
        private final int floor, blank, colorLimit;
        private static final String TYPES="rnbakcpRNBAKCP";
        private final int kinds,richness;
        private Model(Template[] faces) {
            this.faces=faces;
            int mask=0;
            int[] counts=new int[TYPES.length()];
            for(Template t:faces){
                int i=TYPES.indexOf(t.piece);
                counts[i]++;mask|=1<<i;
            }
            kinds=mask;
            // Midgame models fill 32 slots by repeating surviving pieces.
            // The nominal slot count thus cannot identify a full opening.
            boolean complete=true;
            for(int i=0;i<counts.length;i++){
                int expected=i%7==4?1:i%7==6?5:2;
                if(counts[i]!=expected)complete=false;
            }
            richness=2*Integer.bitCount(kinds)+(complete?1:0);
            int[] en=new int[faces.length];
            for(int i=0;i<faces.length;i++) en[i]=faces[i].energy;
            Arrays.sort(en);
            floor=Math.max(1,Math.min(en[0]/2,en[4]/3));
            blank=Math.max(en[0]*3/4,en[4]*2/3);
            int limit=116;
            for(Template t:faces) for(int rgb:t.face)
                limit=Math.max(limit,Math.abs((rgb>>16)-((rgb>>8)&255))+25);
            colorLimit=limit;
        }

        int coverage(){return kinds;}

        // A template stores a circular patch, not its surrounding pixels.
        // Compare only the inner radius so every shifted point lands inside
        // the other circle. Missing pixels must never count as agreements.
        private boolean matchesType(Model other,char type,int[] tile){
            for(Template a:faces)if(a.piece==type){
                for(int k=0;k<MASK.length;k++)tile[MASK[k]]=a.face[k];
                for(Template b:other.faces)if(b.piece==type){
                    long limit=(long)(.16*(a.energy+(long)b.energy));
                    if(limit<=0)continue;
                    for(int off:OFFSETS){
                        int y=Math.round(off/(float)SIDE),x=off-y*SIDE;
                        if(x*x+y*y>4)continue;
                        int sum=0;
                        for(int k=0;k<MASK.length;k++){
                            int pos=MASK[k];
                            if(sq(pos%SIDE-MID)+sq(pos/SIDE-MID)>sq(RAD-2))continue;
                            int p=tile[pos+off],q=b.face[k];
                            sum+=norm((p>>16)-(q>>16),((p>>8)&255)-((q>>8)&255),(p&255)-(q&255));
                            if(sum>=limit)break;
                        }
                        if(sum<limit)return true;
                    }
                }
            }
            return false;
        }
        boolean sameSkin(Model other){
            if(this==other)return true;
            int[] tile=new int[SIDE*SIDE];
            if(!matchesType(other,'k',tile)||!matchesType(other,'K',tile))return false;
            int shared=kinds&other.kinds;
            int required=(Integer.bitCount(shared)-1)/2;
            for(int i=0;i<TYPES.length()&&required>0;i++){
                if(i%7!=4&&(shared&(1<<i))!=0&&matchesType(other,TYPES.charAt(i),tile))required--;
            }
            return required<=0;
        }
        // Keep the current reader's exact sample in slot zero. A partial
        // relearn may coexist with a richer opening, but cannot evict it by
        // repeatedly inserting new subsets of the same skin.
        static void remember(java.util.ArrayList<Model> list,Model current){
            if(current==null||!list.isEmpty()&&list.get(0)==current)return;
            java.util.ArrayList<Model> backups=new java.util.ArrayList<>(3);
            Model companion=null;
            for(Model old:list){
                if(old==current)continue;
                if(current.sameSkin(old)){
                    if((old.richness>current.richness||(old.coverage()&~current.coverage())!=0)
                            &&(companion==null||old.richness>companion.richness))companion=old;
                    continue;
                }
                int i=0;
                while(i<backups.size()&&!old.sameSkin(backups.get(i)))i++;
                if(i==backups.size())backups.add(old);
                else if(old.richness>backups.get(i).richness)backups.set(i,old);
            }
            // Stable sort retains recency for equally informative samples.
            backups.sort((a,b)->Integer.compare(b.richness,a.richness));
            list.clear();list.add(current);
            if(companion!=null)list.add(companion);
            for(Model old:backups)if(list.size()<3)list.add(old);
        }

        // A compressed 20px piece loses the finest strokes of a high-res
        // sample. Simulate the downsampling on the existing faces only.
        // Exclude the outside of the circular mask. Nothing extra is saved.
        private Template[] smallFaces(){
            Template[] cached=softened;
            if(cached!=null)return cached;
            Template[] result=new Template[faces.length];
            int[] tile=new int[SIDE*SIDE];
            Arrays.fill(tile,-1);
            for(int i=0;i<faces.length;i++){
                Template t=faces[i];
                int[] face=new int[MASK.length];
                for(int j=0;j<MASK.length;j++)tile[MASK[j]]=t.face[j];
                for(int j=0;j<MASK.length;j++){
                    int r=0,g=0,b=0,total=0;
                    for(int y=-1;y<=1;y++)for(int x=-1;x<=1;x++){
                        int c=tile[MASK[j]+x+y*SIDE];
                        if(c<0)continue;
                        int weight=(2-Math.abs(x))*(2-Math.abs(y));
                        r+=weight*(c>>16);g+=weight*(c>>8&255);b+=weight*(c&255);
                        total+=weight;
                    }
                    face[j]=(r/total<<16)|(g/total<<8)|b/total;
                }
                result[i]=new Template(t.piece,face);
            }
            softened=result;
            return result;
        }

        public byte[] save() {
            try {
                ByteArrayOutputStream raw=new ByteArrayOutputStream();
                DataOutputStream out=new DataOutputStream(raw);
                out.writeInt(MAGIC);
                for(Template t:faces) {
                    out.writeByte(t.piece);
                    for(int v:t.face) {
                        out.writeByte(v>>16); out.writeByte(v>>8); out.writeByte(v);
                    }
                }
                CRC32 crc=new CRC32(); crc.update(raw.toByteArray());
                out.writeInt((int)crc.getValue());
                return raw.toByteArray();
            } catch(IOException ex) { throw new IllegalStateException(ex); }
        }
        public static Model load(byte[] data) {
            String error="棋子样本已损坏，请重新校准";
            if(data==null || data.length!=8+32*(1+3*MASK.length))
                throw new IllegalArgumentException(error);
            try {
                DataInputStream in=new DataInputStream(new ByteArrayInputStream(data));
                if(in.readInt()!=MAGIC) throw new IllegalArgumentException(error);
                Template[] faces=new Template[32];
                for(int i=0;i<faces.length;i++) {
                    char piece=(char)in.readUnsignedByte();
                    if("rnbakcpRNBAKCP".indexOf(piece)<0) throw new IllegalArgumentException(error);
                    int[] a=new int[MASK.length];
                    for(int j=0;j<a.length;j++)
                        a[j]=(in.readUnsignedByte()<<16)|(in.readUnsignedByte()<<8)|in.readUnsignedByte();
                    faces[i]=new Template(piece,a);
                }
                CRC32 crc=new CRC32(); crc.update(data,0,data.length-4);
                if(in.readInt()!=(int)crc.getValue()) throw new IllegalArgumentException(error);
                return new Model(faces);
            } catch(IOException ex) { throw new IllegalArgumentException(error); }
        }
    }

    // An outward spiral order makes thresholding cheap on near-perfect matches.
    private static int[] offsets() {
        int[] out=new int[sq(2*SHIFT+1)]; int i=0;
        for(int d=0;d<=SHIFT;d++) for(int y=-d;y<=d;y++) for(int x=-d;x<=d;x++)
            if(Math.max(Math.abs(x),Math.abs(y))==d) out[i++]=y*SIDE+x;
        return out;
    }
    private static final int[] OFFSETS=offsets();
    private static float distance(int[] patch,Template t,int energy,float limit) {
        int denom=Math.max(1,t.energy+energy);
        int best=(int)Math.ceil(limit*denom);
        for(int off:OFFSETS) {
            int sum=0;
            for(int i=0;i<MASK.length;i++) {
                int a=patch[MASK[i]+off],b=t.face[i];
                if(a<0) continue;
                sum+=norm((a>>16)-(b>>16),((a>>8)&255)-((b>>8)&255),(a&255)-(b&255));
                if(sum>=best) break;
            }
            if(sum<best) best=sum;
            if(best==0) break;
        }
        return Math.min(limit,best/(float)denom);
    }
    public static Model train(int[] argb,int width,int height,Grid grid,boolean redAtBottom) {
        char[] layout=new char[90];
        for(int i=0;i<90;i++)layout[i]=START.charAt(redAtBottom?i:89-i);
        return train(argb,width,height,grid,layout,false);
    }

    // Automatic learning also covers the first legal red move. Require a
    // stronger match between duplicate glyphs than for a manual calibration.
    static Model train(int[] argb,int width,int height,Grid grid,char[] layout,boolean strict) {
        if(!valid(argb,width,height)||!valid(grid,width,height))
            throw new IllegalArgumentException("请对准左上角和右下角两枚车的中心");
        Template[] faces=new Template[32];
        int[] tile=new int[SIDE*SIDE], work=new int[MASK.length];
        int j=0,empty=0; long emptyEnergy=0,pieceEnergy=0;
        for(int i=0;i<90;i++) {
            char c=layout[i];
            patch(argb,width,height,grid,i,tile);
            if(c=='.') {empty++;emptyEnergy+=energy(tile,work);continue;}
            int[] face=new int[MASK.length];
            for(int k=0;k<face.length;k++) face[k]=tile[MASK[k]];
            Template t=new Template(c,face);
            faces[j++]=t;
            pieceEnergy+=t.energy;
        }
        String fail="请使用标准开局，确保 32 枚棋子完整可见，并对准两角";
        // Red can capture one of the two black horses on its first move.
        // Duplicate the surviving horse to retain the original model format.
        if(j==31&&strict){
            for(int i=0;i<31;i++)if(faces[i].piece=='n'){faces[31]=faces[i];break;}
            if(faces[31]==null)throw new IllegalArgumentException(fail);
        }else if(j!=32)throw new IllegalArgumentException(fail);
        if(pieceEnergy/32<Math.max(400*MASK.length,2*emptyEnergy/empty))
            throw new IllegalArgumentException(fail);
        // Check duplicate pieces independently. A calibration on a midgame
        // image or with the wrong scale must not silently save blank squares.
        int redInk=0, blackInk=0;
        for(Template t:faces) {
            int ink=0,n=0,avg=0;
            for(int v:t.face) avg+=((v>>8)&255);
            avg/=t.face.length;
            for(int v:t.face) {
                int green=(v>>8)&255;
                if(green<avg) { ink+=(v>>16)-green; n++; }
            }
            if(Character.isUpperCase(t.piece)) redInk+=ink/Math.max(1,n);
            else blackInk+=ink/Math.max(1,n);
        }
        if(blackInk>redInk+16*30)
            throw new IllegalArgumentException("请检查红方、黑方的上下位置");
        int repeated=0, bad=0;
        for(int i=0,jj=0;i<90;i++) {
            if(layout[i]=='.') continue;
            Template t=faces[jj++];
            if(t.energy<Math.max(160*MASK.length,pieceEnergy/(32*8))) throw new IllegalArgumentException(fail);
            patch(argb,width,height,grid,i,tile);
            float best=1f; boolean found=false;
            for(Template alt:faces) {
                if(t==alt||t.piece!=alt.piece) continue;
                best=distance(tile,alt,t.energy,best); found=true;
            }
            if(found) {
                repeated++;
                if(best>.5f) bad++;
            }
        }
        if(bad>(strict?0:repeated/8)) throw new IllegalArgumentException(fail);
        return new Model(faces);
    }

    // Fit a local model only to independently identified men still on the
    // screen. Captures cannot introduce a new kind of piece. Repeat existing
    // samples to stay compatible with the 32-slot on-device model format.
    static Model midgame(int[] p,int w,int h,Grid g,char[] layout,float[] lift,float[] scale){
        int[] tile=new int[SIDE*SIDE],work=new int[MASK.length];
        Template[] faces=new Template[32];
        int n=0;
        for(int i=0;i<90;i++){
            if(layout[i]=='.')continue;
            if(n==32)return null;
            patch(p,w,h,g.x0+g.dx()*(i%9),g.y0+g.dy()*(i/9+lift[i]),
                    g.dx()*scale[i],g.dy()*scale[i],tile);
            if(energy(tile,work)<MASK.length*160)return null;
            faces[n++]=new Template(layout[i],work.clone());
        }
        if(n<2)return null;
        for(int i=n;i<32;i++)faces[i]=faces[i%n];
        return new Model(faces);
    }

    // Cheap gate for ambiguous rank offsets. Verify opposite generals in
    // their palaces before spending a full scan on a shifted candidate.
    static boolean generals(int[] p,int w,int h,Grid g,Model model) {
        int[] tile=new int[SIDE*SIDE],work=new int[MASK.length];
        int top=0;
        for(int start=0;start<=63;start+=63){
            int found=0;
            for(int j=0;j<9;j++){
                patch(p,w,h,g,start+3+j%3+9*(j/3),tile);
                int e=energy(tile,work);
                if(e<model.floor)continue;
                for(Template t:model.faces){
                    if(t.piece!='k'&&t.piece!='K')continue;
                    if(distance(tile,t,e,.45f)<.44f)found|=t.piece=='K'?1:2;
                }
            }
            if(found==0)return false;
            if(start==0)top=found;
            else return (found|top)==3;
        }
        return false;
    }

    // Some boards mark the square just vacated with a small solid teal dot.
    // Only resolve a doubtful *empty* cell. Never erase a classified piece,
    // a large selection highlight, or an intersection with remaining ink.
    private static boolean sourceDot(int[] tile,int[] work,int floor) {
        int count=0;
        for(int j=0;j<MASK.length;j++) {
            int k=MASK[j], rgb=tile[k], r=rgb>>16, g=rgb>>8&255, b=rgb&255;
            int radius2=sq(k%SIDE-MID)+sq(k/SIDE-MID);
            if(g-r>45 && b-r>24 && g>92) {
                if(radius2>16)return false;
                count++;
            }
            work[j]=radius2<=16?-1:rgb;
        }
        return count>=6 && count<=32 && variance(work)<floor;
    }
    // A pale last-move dot and a separate thin white ring can have more
    // contrast than the pieces on a dark board. This test is restricted to
    // doubtful empty cells. Require both the core and an annulus, with a
    // darker gap between them and a darker outer band.
    private static boolean whiteSource(int[] tile){
        int core=0,gap=0,border=0;
        int[] ring=new int[4];
        for(int index:MASK){
            int c=tile[index],r=c>>16,g=c>>8&255,b=c&255;
            int lo=Math.min(r,Math.min(g,b)),hi=Math.max(r,Math.max(g,b));
            if(lo<172||hi-lo>35)continue;
            int x=index%SIDE-MID,y=index/SIDE-MID,rr=x*x+y*y;
            if(rr<=5)core++;
            else if(rr<=13)gap++;
            else if(rr<=46)ring[(x<0?1:0)+(y<0?2:0)]++;
            else border++;
        }
        if(core<6||gap>6||border>6)return false;
        for(int n:ring)if(n<2)return false;
        return true;
    }
    // A solid pale origin dot has no dark gap. Insist on a nearly uniform
    // centre, all four quadrants of the disc and a distinct, darker rim.
    // A pale piece with writing across the centre must fail this test.
    private static boolean solidSource(int[] tile){
        int center=0,rim=0,inside=0,outside=0;
        int[] quadrants=new int[4];
        for(int k:MASK){
            int x=k%SIDE-MID,y=k/SIDE-MID,r=x*x+y*y;
            int c=tile[k],red=c>>16,green=c>>8&255,blue=c&255;
            int lo=Math.min(red,Math.min(green,blue)),hi=Math.max(red,Math.max(green,blue));
            if(r<=16){
                if(lo<165||hi-lo>40)return false;
                inside+=green;center++;
            }else if(r<=36){
                if(lo>=160&&hi-lo<45)quadrants[(x<0?1:0)+(y<0?2:0)]++;
            }else if(r>=56){
                rim++;outside+=green;
                if(lo>175&&hi-lo<35)return false;
            }
        }
        for(int n:quadrants)if(n<7)return false;
        return inside/center-outside/rim>=14;
    }
    static boolean sourceMarker(int[] p,int w,int h,Grid g,int i){
        int[] tile=new int[SIDE*SIDE];
        patch(p,w,h,g,i,tile);
        return whiteSource(tile)||solidSource(tile);
    }
    public static Scan read(int[] argb,int width,int height,Grid grid,Model model) {
        return read(argb,width,height,grid,model,false);
    }

    // dx, dy and magnification in grid units. Some skins keep the origin
    // ring above the sprite, others draw it behind the selected piece.
    private static final float[][] LIFTS={
        {.06f,-.18f,1.18f},{.06f,-.18f,1f}, // ring in front
        {0,-.13f,1.10f},{.06f,-.18f,1.18f},{0,-.25f,1f},
        {.04f,-.31f,1.20f},{0,-.38f,1.12f},{0,-.07f,1f},
        {0,0,1.15f},{0,0,1.29f}, // centred pulse immediately after landing
        // Also test the exact lift transforms used by ColdBoard, so its
        // normalised template can be verified against the original frame.
        {0,-.16f,1.14f},{0,-.35f,1.14f},{0,-.25f,1.16f},{0,-.39f,1.16f}
    };
    private static char raised(int[] p,int w,int h,Grid g,int cell,Model model,float normal,
                               int[] tile,int[] work,boolean jj,boolean extended) {
        float best=Math.min(normal>=.81f?.18f:.34f,normal-.075f), next=best+.09f;
        char piece='.';
        for(int pass=jj?0:2;pass<(extended?LIFTS.length:2);pass++){
            float ox=LIFTS[pass][0],oy=LIFTS[pass][1],scale=LIFTS[pass][2];
            float x=g.x0+g.dx()*(cell%9+ox),y=g.y0+g.dy()*(cell/9+oy);
            patch(p,w,h,x,y,g.dx()*scale,g.dy()*scale,tile);
            // The app's own origin ring, centered on the intersection,
            // can cross the *lifted* glyph even when its usual face is clear.
            if(pass<2)for(int k:MASK){
                float xd=ox+scale*(k%SIDE-MID)/SIDE;
                float yd=oy+scale*(k/SIDE-MID)/SIDE;
                float d=xd*xd+yd*yd;
                if(d>.39f*.39f && d<.54f*.54f)tile[k]=-1;
            }
            int e=energy(tile,work);
            if(e<model.floor)continue;
            for(Template t:model.faces){
                float d=distance(tile,t,e,piece==t.piece?best:next);
                if(d<best){
                    if(t.piece!=piece && piece!='.')next=best;
                    best=d;piece=t.piece;
                }else if(t.piece!=piece && d<next)next=d;
            }
        }
        return next-best>=.085f?piece:'.';
    }

    private static char smallPiece(int[] tile,int energy,Model model){
        char piece='.';
        float best=.24f,next=.32f;
        for(Template t:model.smallFaces()){
            float score=distance(tile,t,energy,t.piece==piece?best:next);
            if(score<best){
                if(piece!='.'&&piece!=t.piece)next=best;
                best=score;piece=t.piece;
            }else if(piece!=t.piece&&score<next)next=score;
        }
        return next-best>=.075f?piece:'.';
    }

    static Scan read(int[] argb,int width,int height,Grid grid,Model model,boolean jj) {
        if(!valid(argb,width,height)||!valid(grid,width,height)||model==null)
            throw new IllegalArgumentException("未找到完整棋盘，请重新校准");
        Scan scan=new Scan();
        int[] tile=new int[SIDE*SIDE], work=new int[MASK.length];
        int[] raisedTile=new int[SIDE*SIDE];
        boolean small=grid.dx()<SIDE;
        int flat=0,extra=0;
        for(int i=0;i<90;i++) {
            patch(argb,width,height,grid,i,tile);
            int energy=energy(tile,work);
            // A solid dialog over a previously empty part of the board can
            // erase the grid without changing any piece. Prevent a "same"
            // confirmation when four adjacent intersections are featureless.
            if(i%9==0||energy>MASK.length*8)flat=0;
            if(energy<=MASK.length*8&&++flat>=4)Arrays.fill(scan.unsure,i-3,i+1,true);
            boolean faint=energy<model.floor;
            if(faint&&(!small||energy<model.floor*.65f))continue;
            // Ignore saturated arrow colors absent in the user's own samples.
            // Substantial occlusion always requires manual confirmation.
            int hidden=0;
            if(model.colorLimit<255) {
                for(int k=0;k<tile.length;k++) {
                    int rgb=tile[k];
                    if(Math.abs((rgb>>16)-((rgb>>8)&255))>model.colorLimit) tile[k]=-1;
                }
                for(int k:MASK) if(tile[k]<0) hidden++;
            }
            if(hidden>MASK.length/2) {scan.unsure[i]=true;continue;}
            if(hidden>0) {
                energy=energy(tile,work);
                if(energy<model.floor) {
                    scan.unsure[i]=hidden>MASK.length/13;
                    continue;
                }
            }
            if(faint){
                if(hidden==0)scan.board[i]=smallPiece(tile,energy,model);
                continue;
            }
            float best=.84f,next=.84f;
            char choice='.';
            for(Template t:model.faces) {
                float d=distance(tile,t,energy,choice==t.piece?best:next);
                if(d<best) {
                    if(t.piece!=choice) next=best;
                    best=d; choice=t.piece;
                } else if(t.piece!=choice && d<next) next=d;
            }
            // For ambiguous but visible glyphs require the original and
            // softened samples to agree on identity.
            if(small&&hidden==0&&best<.52f&&(best>.37f||next-best<.048f)
                    &&smallPiece(tile,energy,model)==choice){
                scan.board[i]=choice;
                continue;
            }
            // Bound the extra work on dialogs and unrelated screens. A lift
            // must beat the original match as well as competing identities.
            // Pulsing borders and status text give almost no resemblance
            // to any face. Do not spend the lift budget on them.
            boolean displaced=jj&&extra<2&&energy>=model.blank&&best>=.81f;
            if(hidden==0 && (displaced||best<.81f && (jj&&best>.17f || best>.30f&&extra<6))) {
                boolean extended=best>.30f && extra++<6;
                char lifted=raised(argb,width,height,grid,i,model,best,raisedTile,work,jj,extended);
                if(lifted!='.') {
                    scan.board[i]=lifted;
                    continue;
                }
            }
            if(best>=.59f && energy<model.blank) {
                // A flash can bleach a selected glyph to nearly board
                // contrast. With residual identity evidence, defer the read.
                if(energy>model.blank*.85f&&best<.70f&&next-best>.11f&&
                        !whiteSource(tile)&&!sourceDot(tile,work,model.floor))scan.unsure[i]=true;
                continue;
            }
            if(best<.52f) scan.board[i]=choice;
            scan.unsure[i]=best>.37f || next-best<.048f || hidden>MASK.length/13;
            if(scan.board[i]=='.' && scan.unsure[i] && hidden==0
                    && ((energy<model.blank&&sourceDot(tile,work,model.floor))||whiteSource(tile)||solidSource(tile)))
                scan.unsure[i]=false;
        }
        return scan;
    }
}
