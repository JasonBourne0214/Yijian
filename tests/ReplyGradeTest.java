package cn.yiju.xiangqi;

import java.util.Arrays;

public final class ReplyGradeTest {
    private static final char[] OPEN=("rnbakabnr........." + ".c.....c.p.p.p.p.p" +
            ".................." + "P.P.P.P.P.C.....C." + ".........RNBAKABNR").toCharArray();
    private static int checks;

    private static char[] play(char[] b,int... steps){
        char[] out=b.clone();
        for(int i=0;i<steps.length;i+=2){
            out[steps[i+1]]=out[steps[i]];
            out[steps[i]]='.';
        }
        return out;
    }
    private static Pika.Choice choice(char[] board,boolean red,String code,int score,int mate,int bound){
        Engine.Result move=Pika.parse(board,red,code,12,score);
        if(move==null)throw new AssertionError(code);
        return new Pika.Choice(new Engine.Result[]{move},mate,bound);
    }
    private static Pika.Choice red(String code,int score,int mate){
        return choice(OPEN,true,code,score,mate,0);
    }
    private static Pika.Report report(Pika.Choice... options){return new Pika.Report(options,1000,true);}
    private static void check(boolean ok,String description){
        if(!ok)throw new AssertionError(description);
        checks++;
    }
    private static void expect(String expected,String result){
        check(expected.equals(result),"want ["+expected+"], got ["+result+"]");
    }
    private static String grade(Pika.Report best,char[] after,Pika.Report reply){
        return ReplyGrade.describe(OPEN,true,best,after,reply);
    }
    public static void main(String[] args){
        char[] original=OPEN.clone(),mid=play(OPEN,70,67),after=play(mid,7,24);
        char[] other=play(OPEN,64,67);
        Pika.Choice first=red("h2e2",50,0);
        Pika.Report best=report(first);
        expect("炮二平五 · 正着",grade(best,mid,null));
        expect("炮八平五 · 正着",grade(report(first,red("b2e2",50,0)),other,null));
        expect("炮八平五 · 平招",grade(report(first,red("b2e2",-49,0)),other,null));
        expect("炮八平五 · 差招",grade(report(first,red("b2e2",-50,0)),other,null));
        expect("",grade(report(first,choice(OPEN,true,"b2e2",-60,0,1)),other,null));
        expect("",grade(report(first,red("b2e2",55,0)),other,null));
        expect("",grade(best,other,null));
        expect("炮八平五 · 正着",grade(best,other,report(choice(other,false,"h9g7",-50,0,0))));
        expect("",grade(best,other,new Pika.Report(Pika.parse(other,false,"h9g7",2,140),0,1,"",true)));
        expect("炮八平五 · 平招",grade(best,other,report(choice(other,false,"h9g7",-10,0,0))));
        expect("炮八平五 · 差招",grade(best,other,report(choice(other,false,"h9g7",80,0,0))));
        expect("",grade(best,other,report(choice(other,false,"h9g7",80,0,1))));
        expect("",grade(best,other,best));
        expect("马8进7 · 正着",ReplyGrade.describe(mid,false,report(choice(mid,false,"h9g7",-35,0,0)),after,null));
        expect("马8进7 · 差招",ReplyGrade.describe(mid,false,report(choice(mid,false,"b9c7",-35,0,0)),
                after,report(choice(after,true,"b0c2",150,0,0))));
        Pika.Choice win=red("h2e2",0,3),lose=red("h2e2",0,-5);
        expect("炮八平五 · 正着",grade(report(win,red("b2e2",0,3)),other,null));
        expect("炮八平五 · 平招",grade(report(win,red("b2e2",0,4)),other,null));
        expect("炮八平五 · 平招",grade(report(lose,red("b2e2",0,-3)),other,null));
        expect("炮八平五 · 差招",grade(report(win,red("b2e2",500,0)),other,null));
        expect("炮八平五 · 差招",grade(best,other,report(choice(other,false,"h9g7",0,2,0))));
        expect("炮八平五 · 正着",grade(report(win),other,report(choice(other,false,"h9g7",0,-2,0))));
        expect("",grade(null,mid,null));
        expect("",grade(best,after,null));
        expect("",grade(best,OPEN,null));
        expect("",grade(best,play(OPEN,70,7),null));
        expect("",grade(new Pika.Report(first.move,0,0,"",false),mid,null));
        expect("",ReplyGrade.describe(OPEN,false,best,mid,null));
        check(Arrays.equals(mid,ReplyGrade.intermediate(OPEN,true,after)),"fast reply");
        check(Arrays.equals(play(OPEN,64,1),ReplyGrade.intermediate(OPEN,true,play(OPEN,64,1,0,1))),"recapture");
        check(Arrays.equals(play(OPEN,1,20),ReplyGrade.intermediate(OPEN,false,play(OPEN,1,20,88,69))),"black first");
        check(ReplyGrade.intermediate(OPEN,true,mid)==null,"one step");
        check(ReplyGrade.intermediate(null,true,mid)==null,"missing position");
        char[] amb=new char[90];
        Arrays.fill(amb,'.');
        amb[4]='k';amb[84]='K';amb[76]='N';amb[57]=amb[58]=amb[59]='p';
        check(ReplyGrade.intermediate(amb,true,play(amb,76,57,58,57))==null,"ambiguous recapture");
        check(Arrays.equals(original,OPEN),"unchanged root");
        System.out.println("ReplyGradeTest "+checks+" checks");
    }
}
