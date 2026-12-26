package cn.yiju.xiangqi;

import android.content.Context;
import android.view.View;
import android.widget.Switch;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.Arrays;

public final class StudyPanelTest {
    private static Object get(StudyPanel panel, String key) throws Exception {
        Field field=StudyPanel.class.getDeclaredField(key);
        field.setAccessible(true);
        return field.get(panel);
    }

    private static void click(StudyPanel panel, String key) throws Exception {
        ((TextView)get(panel,key)).click.run();
    }

    private static void expectRequests(StudyPanel panel, int total) {
        panel.flush();
        assert total==Brain.total : "Expected "+total+" requests, got "+Brain.total;
    }

    private static Pika.Report answer(Match game, int from, int to) {
        assert Engine.legal(game.board,game.red,from,to);
        Engine.Result move=new Engine.Result(game.board,(from<<7)|to,6,100);
        return new Pika.Report(move,0,1,"",true);
    }

    private static String label(StudyPanel panel,String key)throws Exception{
        return ((TextView)get(panel,key)).text;
    }
    private static void concealed(StudyPanel panel,Pika.Report report)throws Exception{
        assert get(panel,"hint")==null;
        assert ((View)get(panel,"variations")).vis==View.GONE;
        for(TextView t:(TextView[])get(panel,"candidates")){
            assert t.vis==View.GONE && t.text.isEmpty() && t.description==null;
        }
        String text=label(panel,"info");
        for(Pika.Choice c:report.choices){
            assert !text.contains(c.move.text);
            assert c.line.isEmpty() || !text.contains(c.line);
        }
    }
    private static void training()throws Exception{
        int n=Brain.total;
        Context context=new Context();
        Match game=new Match();
        Match.Setup setup=new Match.Setup(context);
        setup.prefs.edit().putBoolean("studyAuto",false).apply();
        StudyPanel panel=new StudyPanel(context,game,false,()->{},null);
        panel.onAttachedToWindow();
        expectRequests(panel,n);
        click(panel,"think");
        expectRequests(panel,++n);
        assert setup.prefs.getBoolean("thinkFirst",false);
        assert label(panel,"action").equals("支招");
        Pika.Report red=answer(game,54,45);
        Pika.Report withPv=new Pika.Report(red.move,0,20,"马8进7",true);
        Pika.Report multi=new Pika.Report(new Pika.Choice[]{
            withPv.choices[0],answer(game,56,47).choices[0],answer(game,58,49).choices[0]},20,true);
        Brain.listener.interim(multi);
        concealed(panel,multi);
        assert label(panel,"info").contains("红优 100 分");
        Brain.listener.done(multi);
        concealed(panel,multi);
        assert label(panel,"action").equals("支招");
        TextView[] moves=(TextView[])get(panel,"candidates");
        moves[1].click.run();
        concealed(panel,multi);
        click(panel,"action");
        expectRequests(panel,n);
        assert get(panel,"hint")==red.move && moves[2].description!=null;
        assert label(panel,"info").contains(withPv.line);
        // Concealing an already displayed report must clear its accessibility text.
        click(panel,"think");
        // Enabling the same profile from the floating bar hides an open study too.
        setup.prefs.edit().putBoolean("thinkFirst",true).apply();
        expectRequests(panel,n);
        concealed(panel,multi);
        click(panel,"action");
        panel.tap(54);panel.tap(45);
        concealed(panel,multi);
        expectRequests(panel,++n);
        Pika.Report black=answer(game,27,36);
        Pika.Report mate=new Pika.Report(black.move,-3,1,"炮二平五",true);
        Brain.listener.interim(mate);
        concealed(panel,mate);
        assert label(panel,"info").contains("红方 3 步杀");
        click(panel,"action");
        assert !Brain.latest.stop && get(panel,"hint")==black.move;
        Brain.listener.done(mate);
        assert get(panel,"hint")==black.move;
        expectRequests(panel,n);
        panel.onWindowVisibilityChanged(View.GONE);
        panel.onWindowVisibilityChanged(View.VISIBLE);
        concealed(panel,mate);
        expectRequests(panel,n);
        click(panel,"undo");
        concealed(panel,mate);
        expectRequests(panel,++n);
        // The click before any iteration should reveal the first incoming result.
        click(panel,"action");
        assert !Brain.latest.stop;
        Brain.Listener old=Brain.listener;
        old.interim(multi);
        assert get(panel,"hint")==red.move;
        click(panel,"orient");
        assert Brain.latest.cancelled;
        old.done(multi);
        concealed(panel,multi);
        expectRequests(panel,++n);
        Brain.listener.done(multi);
        concealed(panel,multi);
        click(panel,"action");
        click(panel,"side");
        concealed(panel,multi);
        expectRequests(panel,++n);
        panel.onDetachedFromWindow();
        // Checking an uncertain overlay position never bypasses confirmation.
        game.red=true;game.unsure[54]=true;
        int before=sent;
        panel=new StudyPanel(context,game,true,()->{},(m,r)->sent++);
        panel.onAttachedToWindow();
        assert label(panel,"action").equals("确认并分析");
        expectRequests(panel,n);
        click(panel,"action");
        expectRequests(panel,++n);
        Brain.listener.interim(multi);
        assert before==sent;
        concealed(panel,multi);
        Brain.listener.done(multi);
        assert sent==before+1;
        concealed(panel,multi);
        panel.onDetachedFromWindow();
        Match.Setup.select(context,true);
        assert !new Match.Setup(context).prefs.getBoolean("thinkFirst",false);
    }
    private static int sent;
    public static void main(String[] args) throws Exception {
        Context context=new Context();
        Match game=new Match();
        StudyPanel panel=new StudyPanel(context,game,false,()->{},null);
        Switch auto=(Switch)get(panel,"auto");
        assert auto.isChecked() && auto.vis==View.VISIBLE;
        expectRequests(panel,0);
        panel.onAttachedToWindow();
        panel.onWindowVisibilityChanged(View.VISIBLE);
        assert panel.q.size()==1;
        auto.setChecked(false);
        assert panel.q.isEmpty();
        expectRequests(panel,0);
        auto.setChecked(true);
        expectRequests(panel,1);

        // Move during search, then deliver an old result after the next request.
        Pika.Ticket ticket=Brain.latest;
        Brain.Listener previous=Brain.listener;
        Pika.Report red=answer(game,54,45);
        panel.tap(54);
        previous.progress("old");
        assert !((TextView)get(panel,"info")).text.contains("old");
        panel.tap(45);
        assert ticket.cancelled && !game.red && game.board[45]=='P';
        expectRequests(panel,2);
        assert !Brain.red && Arrays.equals(Brain.position,game.board);
        previous.done(red);
        assert get(panel,"hint")==null;
        Pika.Report black=answer(game,27,36);
        Pika.Report second=answer(game,29,38);
        Pika.Report third=answer(game,31,40);
        Pika.Report multi=new Pika.Report(new Pika.Choice[]{
            black.choices[0],second.choices[0],third.choices[0]},5,true);
        Brain.listener.interim(multi);
        TextView[] buttons=(TextView[])get(panel,"candidates");
        assert buttons[2].vis==View.VISIBLE;
        buttons[2].click.run();
        assert get(panel,"hint")==third.move;
        assert ((TextView)get(panel,"info")).text.contains("黑优 100 分");
        assert ((TextView)get(panel,"info")).text.contains("备选 "+third.move.text);
        Brain.listener.done(new Pika.Report(new Pika.Choice[]{
            black.choices[0],third.choices[0],second.choices[0]},8,true));
        assert get(panel,"hint")==third.move && (int)get(panel,"focus")==1;
        buttons[0].click.run();
        assert get(panel,"hint")==black.move && Arrays.equals(Brain.position,game.board);
        assert !game.red;

        // Coalesce repeated flips and keep manual analysis available when switched off.
        click(panel,"undo");
        expectRequests(panel,3);
        assert game.red && game.board[54]=='P';
        ticket=Brain.latest;
        click(panel,"orient");
        assert ticket.cancelled && !game.bottom;
        click(panel,"orient");
        expectRequests(panel,4);
        click(panel,"side");
        expectRequests(panel,5);
        assert !Brain.red;
        ticket=Brain.latest;
        auto.setChecked(false);
        assert ticket.cancelled;
        expectRequests(panel,5);
        click(panel,"side");
        expectRequests(panel,5);
        click(panel,"action");
        expectRequests(panel,6);
        assert Brain.red;
        click(panel,"action");
        assert Brain.latest.stop;
        Brain.listener.done(red);
        assert get(panel,"hint")==red.move;
        panel.onDetachedFromWindow();

        // Reopening the same profile remembers the preference. A fresh one defaults on.
        panel=new StudyPanel(context,game,false,()->{},null);
        panel.onAttachedToWindow();
        assert !((Switch)get(panel,"auto")).isChecked();
        expectRequests(panel,6);
        panel.onDetachedFromWindow();
        Match.Setup.select(context,true);
        panel=new StudyPanel(context,game,true,()->{},null);
        panel.onAttachedToWindow();
        auto=(Switch)get(panel,"auto");
        assert auto.isChecked() && auto.vis==View.GONE;
        expectRequests(panel,6);

        // A hidden or invalid board must never launch a new search.
        click(panel,"mode");
        expectRequests(panel,7);
        ticket=Brain.latest;
        panel.onWindowVisibilityChanged(View.GONE);
        assert ticket.cancelled;
        expectRequests(panel,7);
        panel.onWindowVisibilityChanged(View.VISIBLE);
        expectRequests(panel,8);
        ticket=Brain.latest;
        click(panel,"mode");
        assert ticket.cancelled;
        panel.tap(85); // Erase the red general.
        assert game.check()!=null;
        click(panel,"mode");
        expectRequests(panel,8);
        click(panel,"undo");
        expectRequests(panel,9);
        ticket=Brain.latest;
        panel.onDetachedFromWindow();
        assert ticket.cancelled;

        // Uncertain cells need confirmation. Overlay verification is always manual.
        game.unsure[54]=true;
        panel=new StudyPanel(context,game,false,()->{},null);
        panel.onAttachedToWindow();
        expectRequests(panel,9);
        assert game.doubts()==1;
        click(panel,"action");
        expectRequests(panel,10);
        assert game.doubts()==0;
        panel.onDetachedFromWindow();
        panel=new StudyPanel(context,game,true,()->{},(v,r)->sent++);
        panel.onAttachedToWindow();
        assert get(panel,"auto")==null;
        click(panel,"mode");
        expectRequests(panel,10);
        click(panel,"action");
        expectRequests(panel,11);
        panel.tap(54);
        panel.tap(45);
        assert game.board[54]=='P' && game.red;
        Brain.listener.done(red);
        assert sent==1;
        panel.onDetachedFromWindow();
        training();
        System.out.println("StudyPanelTest PASS ("+Brain.total+" requests, lifecycle, stale results, manual verification, hidden analysis and instant reveal)");
    }
}
