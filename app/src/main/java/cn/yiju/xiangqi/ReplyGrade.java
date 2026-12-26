package cn.yiju.xiangqi;

/** Compares a confirmed opponent move with the search at its exact root. */
final class ReplyGrade {
    private ReplyGrade() {}
    private static final int POOR_LOSS=100;

    // A quick exchange may skip the entire opponent turn between captures.
    static char[] intermediate(char[] before,boolean playerRed,char[] after){
        int[] first=new int[1];
        if(PracticeTurns.paths(before,playerRed,after,first)!=2)return null;
        char[] mid=before.clone();
        mid[first[0]&127]=mid[first[0]>>7];
        mid[first[0]>>7]='.';
        return mid;
    }

    private static boolean usable(char[] board,boolean red,Pika.Report report){
        if(report==null||report.move==null||!report.nativeSearch)return false;
        Engine.Result move=report.move;
        return move.red==red && move.depth>0 && Engine.legal(board,red,move.from,move.to);
    }

    static String describe(char[] before,boolean opponentRed,Pika.Report best,
                           char[] after,Pika.Report reply){
        if(!usable(before,opponentRed,best))return "";
        int[] step=new int[1];
        if(PracticeTurns.paths(before,opponentRed,after,step)!=1)return "";
        Engine.Result played=new Engine.Result(before,step[0],0,0);
        Pika.Choice top=best.choices[0];
        String label=played.text+" · ";
        for(Pika.Choice choice:best.choices){
            Engine.Result m=choice.move;
            if(m.from!=played.from||m.to!=played.to)continue;
            if(choice==top)return label+"正着";
            // Interrupted MultiPV iterations can include older lines or bounds.
            if(!top.exact()||!choice.exact()||m.depth!=top.move.depth)break;
            return grade(label,top,choice.mate,m.score);
        }
        // Outside MultiPV, the new search evaluates from the opposite side.
        // Only compare completed scores. A shallow estimate cannot prove a tie.
        if(!top.exact()||!usable(after,!opponentRed,reply)||!reply.choices[0].exact()
                ||Math.min(best.move.depth,reply.move.depth)<5)return "";
        int mate=reply.mate<0?1-reply.mate:-reply.mate;
        return grade(label,top,mate,-reply.move.score);
    }

    private static String grade(String label,Pika.Choice best,int mate,int score){
        if(best.mate!=0||mate!=0){
            int expected=Integer.signum(best.mate),actual=Integer.signum(mate);
            if(actual<expected)return label+"差招"; // lost forced win or conceded mate
            if(actual>expected||mate<best.mate)return ""; // contradictory searches
            if(mate==best.mate)return label+"正着";
            return label+"平招"; // same outcome, slower win or faster loss
        }
        int loss=best.move.score-score;
        if(loss<0)return "";
        if(loss==0)return label+"正着";
        return label+(loss>=POOR_LOSS?"差招":"平招");
    }
}
