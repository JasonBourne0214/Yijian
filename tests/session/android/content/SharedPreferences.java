package android.content;
public interface SharedPreferences {
    boolean contains(String k);
    String getString(String k,String d);
    boolean getBoolean(String k,boolean d);
    float getFloat(String k,float d);
    Editor edit();
    interface Editor {
        Editor putString(String k,String value);
        Editor putFloat(String k,float value);
        Editor putBoolean(String k,boolean value);
        void apply();
    }
}
