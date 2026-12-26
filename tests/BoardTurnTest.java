package cn.yiju.xiangqi;

import static cn.yiju.xiangqi.BoardTurn.*;

public final class BoardTurnTest {
    private static int checks;
    static void expect(int actual,int desired,String message){
        if(actual!=desired)throw new AssertionError(message+" expected "+desired+" got "+actual);
        checks++;
    }
    static char[] move(char[] before,int from,int to,boolean red){
        if(!Engine.legal(before,red,from,to))throw new AssertionError("invalid fixture "+from+" -> "+to);
        char[] after=before.clone();after[to]=after[from];after[from]='.';
        return after;
    }
    public static void main(String[] args){
        char[] start=Vision.START.toCharArray();
        expect(infer(start,UNKNOWN,BLACK),RED,"new game ignores obsolete markers");
        expect(infer(new char[90],UNKNOWN,RED),INVALID,"missing kings");
        int[][] line={{70,67},{7,24},{88,69},{8,7},{89,88},{29,38},{56,47},{1,20},
                {82,65},{38,47},{88,34},{19,18},{81,82},{0,1}};
        char[][] boards=new char[line.length+1][];
        boards[0]=start;
        for(int i=0;i<line.length;i++){
            int side=i%2==0?RED:BLACK;
            char[] a=boards[i],b=boards[i+1]=move(a,line[i][0],line[i][1],side==RED);
            expect(after(a,side,b),-side,"legal transition "+i);
            expect(after(a,UNKNOWN,b),-side,"resolve unknown after "+i);
            expect(after(a,UNKNOWN,a),UNKNOWN,"unmarked static "+i);
            expect(after(a,side,a),side,"unchanged "+i);
            expect(infer(b,after(a,side,b),side),-side,"stale marker "+i);
            expect(infer(b,UNKNOWN,-side),-side,"valid mark "+i);
            if(i<2)expect(infer(b,UNKNOWN,UNKNOWN),-side,"join opening "+i);
            if(i>0)expect(after(boards[i-1],-side,b),-side,"fast reply "+i);
        }
        expect(infer(boards[13],UNKNOWN,UNKNOWN),UNKNOWN,"do not assign bottom in a midgame");
        expect(after(boards[1],BLACK,boards[13]),UNKNOWN,"long gap");
        char[] puzzle=("...aka..."+ ".....P..."+"....b...."+"r...N...."+"........."+
                "........R"+"........."+"..n......"+"........."+"....KA...").toCharArray();
        char[] check=move(puzzle,14,5,true);
        expect(infer(check,UNKNOWN,RED),BLACK,"check forces black");
        for(int i=0;i<45;i++){
            char left=check[i];check[i]=check[89-i];check[89-i]=left;
        }
        for(int i=0;i<90;i++)if(check[i]!='.')check[i]=Character.isLowerCase(check[i])?
                Character.toUpperCase(check[i]):Character.toLowerCase(check[i]);
        expect(infer(check,UNKNOWN,BLACK),RED,"check forces red");
        System.out.println("BoardTurnTest "+checks+" checks: opening, check, transitions, late join, stale or absent marks");
    }
}
