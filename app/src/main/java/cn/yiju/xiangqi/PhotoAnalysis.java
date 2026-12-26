package cn.yiju.xiangqi;

/** User-selected image. Do not treat a missing turn clue as an instruction to analyze. */
final class PhotoAnalysis {
    final Match match;
    final boolean known;
    final Vision.Model learned;
    private PhotoAnalysis(Match m,boolean known,Vision.Model learned){
        match=m;this.known=known;this.learned=learned;
    }
    static boolean readTurn(Match.Shot shot,Match m,boolean jj){
        LastMove mark=LastMove.detect(shot.pixels,shot.w,shot.h,m.grid,m.board,m.bottom,jj);
        int turn=BoardTurn.infer(m.board,BoardTurn.UNKNOWN,mark==null?BoardTurn.UNKNOWN:BoardTurn.color(mark.red));
        if(turn==BoardTurn.UNKNOWN||turn==BoardTurn.INVALID)return false;
        m.red=turn==BoardTurn.RED;
        return true;
    }
    static PhotoAnalysis find(Match.Shot shot,Match.Setup setup){
        AutoBoard.Finder finder=new AutoBoard.Finder(shot.pixels,shot.w,shot.h,setup.jj);
        for(Vision.Model template:setup.models()){
            Vision.Grid g=finder.relocate(template);
            if(g==null)continue;
            Match m=new Match(Vision.read(shot.pixels,shot.w,shot.h,g,template,setup.jj),setup.bottom(),g);
            if(m.doubts()!=0||!m.plausible())continue;
            return new PhotoAnalysis(m,readTurn(shot,m,setup.jj),null);
        }
        AutoBoard fresh=finder.learn();
        boolean fromStart=fresh!=null;
        if(!fromStart)fresh=finder.midgame();
        if(fresh==null)return null;
        Match m=new Match(fresh.scan,fresh.bottom,fresh.grid);m.red=fresh.red;
        return new PhotoAnalysis(m,fromStart||readTurn(shot,m,setup.jj),fresh.model);
    }
}
