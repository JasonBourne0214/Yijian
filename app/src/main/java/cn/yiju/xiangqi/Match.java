package cn.yiju.xiangqi;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.util.Base64;
import java.io.*;
import java.util.Arrays;

final class Match {
    static final String OPEN="rnbakabnr........." + ".c.....c."+"p.p.p.p.p"+
        ".................."+"P.P.P.P.P"+".C.....C."+".........RNBAKABNR";
    static final class Shot {
        final Bitmap bitmap;
        final int w,h;
        final int[] pixels;
        Shot(Bitmap b){
            bitmap=b;w=b.getWidth();h=b.getHeight();
            if(w<144 || h<160 || h>6*w)throw new IllegalArgumentException("请使用完整的竖屏棋盘截图");
            pixels=new int[w*h];b.getPixels(pixels,0,w,0,0,w,h);
        }
        static Shot load(Context c,Uri uri)throws IOException{
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inJustDecodeBounds=true;
            try(InputStream s=c.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(s,null,o);}
            if(o.outWidth<144 || o.outHeight<160)throw new IOException();
            o.inJustDecodeBounds=false;o.inSampleSize=1;
            while(o.outWidth/o.inSampleSize>1900 || o.outHeight/o.inSampleSize>3600)o.inSampleSize*=2;
            o.inPreferredConfig=Bitmap.Config.ARGB_8888;
            Bitmap b;
            try(InputStream s=c.getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(s,null,o);}
            if(b==null)throw new IOException();
            return new Shot(b);
        }
        Vision.Grid locate(){return Vision.locate(pixels,w,h);}
        Vision.Grid locateLines(){return Locator.find(pixels,w,h);}
    }
    static final class Setup {
        final SharedPreferences prefs;
        final String title;
        final boolean jj;
        static void select(Context c,boolean jj){
            c.getSharedPreferences("targets",Context.MODE_PRIVATE).edit().putBoolean("jj",jj).apply();
        }
        Setup(Context c){
            jj=c.getSharedPreferences("targets",Context.MODE_PRIVATE).getBoolean("jj",false);
            title=jj?"JJ象棋":"天天象棋";
            // Keep the original Tencent profile intact across upgrades.
            prefs=c.getSharedPreferences(jj?"board.jj.v1":"board.v1",Context.MODE_PRIVATE);
        }
        boolean ready(){return prefs.contains("sample");}
        void forget(){
            prefs.edit().remove("sample").remove("sample.1").remove("sample.2")
                 .remove("x0").remove("x1").remove("y0").remove("y1").remove("bottom").apply();
        }
        boolean thinkFirst(){return prefs.getBoolean("thinkFirst",false);}
        boolean bottom(){return prefs.getBoolean("bottom",true);}
        int time(){return prefs.getInt("pikaTime",5000);}
        boolean launch(){return prefs.getBoolean("launch",true);}
        Vision.Grid grid(Shot s){
            float x=prefs.getFloat("x0",-1);
            if(x<0)return guess(s);
            return savedGrid(s.w,s.h);
        }
        Vision.Grid savedGrid(int w,int h){
            return new Vision.Grid(prefs.getFloat("x0",-1)*w,prefs.getFloat("y0",0)*h,
                prefs.getFloat("x1",0)*w,prefs.getFloat("y1",0)*h);
        }
        static Vision.Grid guess(Shot s){
            float d=Math.min(s.w/9.4f,s.h/10.4f);
            return new Vision.Grid(s.w*.5f-4*d,s.h*.5f-4.5f*d,s.w*.5f+4*d,s.h*.5f+4.5f*d);
        }
        void save(Shot s,Vision.Grid g,boolean redBelow,Vision.Model model){
            save(s.w,s.h,g,redBelow,model);
        }
        void save(int w,int h,Vision.Grid g,boolean redBelow,Vision.Model model){
            SharedPreferences.Editor e=prefs.edit().putFloat("x0",g.x0/w).putFloat("x1",g.x1/w)
                .putFloat("y0",g.y0/h).putFloat("y1",g.y1/h).putBoolean("bottom",redBelow);
            if(model!=null){
                String raw=Base64.encodeToString(model.save(),Base64.NO_WRAP);
                String old=prefs.getString("sample",null), prev=prefs.getString("sample.1",null);
                if(old!=null&&!old.equals(raw)){
                    if(prev!=null&&!prev.equals(raw))e.putString("sample.2",prev);
                    e.putString("sample.1",old);
                }
                e.putString("sample",raw);
            }
            e.apply();
        }
        // Prefer calibrated geometry. Re-detect the board if the layout or
        // image aspect ratio changed. Never accept an impossible position.
        Match detect(Shot s) {
            Match known=null,found=null;
            try{known=read(s,grid(s),bottom());}catch(IllegalArgumentException ignored){}
            if(known!=null && known.plausible() && known.doubts()==0)return known;
            // The one-shot command uses the same grid recovery and fallback
            // skins as continuous capture. Keep manual correction available
            // if no complete, legal board can be established.
            AutoBoard.Finder finder=new AutoBoard.Finder(s.pixels,s.w,s.h,jj);
            for(Vision.Model sample:models()){
                Vision.Grid located=finder.relocate(sample);
                if(located!=null)return new Match(Vision.read(s.pixels,s.w,s.h,located,sample,jj),bottom(),located);
            }
            AutoBoard direct=finder.midgame();
            if(direct!=null)return new Match(direct.scan,direct.bottom,direct.grid);
            Vision.Grid g=s.locateLines();
            if(g!=null)try{found=read(s,g,bottom());}catch(IllegalArgumentException ignored){}
            if(found!=null && (known==null || (found.plausible() && (!known.plausible()||found.doubts()<known.doubts()))))return found;
            return known;
        }
        Vision.Model model(){
            String raw=prefs.getString("sample",null);
            if(raw==null)throw new IllegalArgumentException("请先用标准开局校准");
            return Vision.Model.load(Base64.decode(raw,Base64.DEFAULT));
        }
        Vision.Model[] models(){
            java.util.ArrayList<Vision.Model> list=new java.util.ArrayList<>(3);
            for(String name:new String[]{"sample","sample.1","sample.2"}){
                String raw=prefs.getString(name,null);
                if(raw!=null)try{list.add(Vision.Model.load(Base64.decode(raw,Base64.DEFAULT)));}
                catch(IllegalArgumentException ignored){}
            }
            return list.toArray(new Vision.Model[0]);
        }
        Match read(Shot s,Vision.Grid g,boolean below){
            Vision.Model m=model();
            return new Match(Vision.read(s.pixels,s.w,s.h,g,m,jj),below,g);
        }
    }

    char[] board=OPEN.toCharArray();
    boolean[] unsure=new boolean[90];
    boolean bottom=true,red=true;
    Vision.Grid grid;
    Match(){}
    Match(Vision.Scan scan,boolean below,Vision.Grid g){
        grid=g;
        int top=0,low=0;
        for(int i=0;i<90;i++){
            if(i%9<3||i%9>5 || (i>=27 && i<63))continue;
            if(scan.board[i]=='k') { if(i<27)top++;else low++; }
            if(scan.board[i]=='K') { if(i>=63)top++;else low++; }
        }
        bottom=top==low?below:top>low;
        red=bottom;
        for(int i=0;i<90;i++){
            board[index(i)]=scan.board[i];
            unsure[index(i)]=scan.unsure[i];
        }
    }
    int index(int i){return bottom?i:89-i;}
    int doubts(){int n=0;for(boolean b:unsure)if(b)n++;return n;}
    void reverseColorsView(){
        bottom=!bottom;
        for(int i=0;i<45;i++){
            char a=board[i];board[i]=board[89-i];board[89-i]=a;
            boolean b=unsure[i];unsure[i]=unsure[89-i];unsure[89-i]=b;
        }
    }
    boolean plausible(){return Engine.validate(board,true)==null || Engine.validate(board,false)==null;}
    String check(){return Engine.validate(board,red);}
    void accept(){Arrays.fill(unsure,false);}
}
