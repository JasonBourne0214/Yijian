package android.widget;
public class TextView extends android.view.View {
    public String text;
    public TextView(android.content.Context c){super(c);}
    public void setText(String s){text=s;}
    public void setTextColor(int c){} public void setMinLines(int n){}public void setMaxLines(int n){}
    public void setTextSize(float s){}public void setMinHeight(int h){}public void setSingleLine(){}
    public void setAutoSizeTextTypeUniformWithConfiguration(int a,int b,int c,int d){}
    public Runnable click;
}
