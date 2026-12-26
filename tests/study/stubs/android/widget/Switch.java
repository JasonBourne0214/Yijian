package android.widget;
public class Switch extends TextView {
    public Switch(android.content.Context c){super(c);}
    public void setSwitchPadding(int p){}
    public interface Listener{void call(Switch v,boolean checked);}
    Listener l;boolean checked;
    public void setOnCheckedChangeListener(Listener l){this.l=l;}
    public void setChecked(boolean b){checked=b;if(l!=null)l.call(this,b);}
    public boolean isChecked(){return checked;}
}
