package cn.yiju.xiangqi;

import java.util.Arrays;

/** Turn is independent of the viewer's seat. A missing clue never votes for the bottom player. */
final class BoardTurn {
    static final int RED=1, BLACK=-1, UNKNOWN=0, INVALID=2;
    private static final char[] OPEN=Vision.START.toCharArray();
    private BoardTurn(){}
    static int color(boolean red){return red?RED:BLACK;}
    static int after(char[] before,int turn,char[] board){
        if(before==null)return UNKNOWN;
        int a=turn==BLACK?-1:PracticeTurns.advance(before,true,board);
        int b=turn==RED?-1:PracticeTurns.advance(before,false,board);
        if(a<0&&b<0)return UNKNOWN;
        if(a>=0&&b>=0)return UNKNOWN;
        if(a>=0)return a==1?BLACK:RED;
        return b==1?RED:BLACK;
    }
    static int infer(char[] board,int path,int mark){
        boolean canRed=Engine.validate(board,true)==null, canBlack=Engine.validate(board,false)==null;
        if(!canRed&&!canBlack)return INVALID;
        if(Arrays.equals(board,OPEN))return RED;
        if(canRed!=canBlack)return color(canRed);
        if(path!=UNKNOWN)return path;
        if(mark==RED||mark==BLACK)return mark;
        // The observer may have joined at the first reply, before any history exists.
        return after(OPEN,RED,board);
    }
}
