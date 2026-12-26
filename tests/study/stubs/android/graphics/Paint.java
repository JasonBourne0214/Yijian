package android.graphics;
public class Paint {
    public Paint(int f){}
    public static final int ANTI_ALIAS_FLAG=0;
    public enum Style{FILL,STROKE}
    public enum Align{CENTER}
    public void setTextSize(float f){} public void setTextAlign(Align a){} public void setTypeface(Typeface t){}
    public void setStyle(Style s){} public void setColor(int c){} public void setStrokeWidth(float w){}
    public float ascent(){return 0;}public float descent(){return 0;}
}
