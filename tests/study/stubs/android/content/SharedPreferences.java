package android.content;
public interface SharedPreferences {
    boolean getBoolean(String n,boolean d);
    int getInt(String n,int d);
    Editor edit();
    interface OnSharedPreferenceChangeListener { void onSharedPreferenceChanged(SharedPreferences p,String key); }
    void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);
    void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener);
    interface Editor { Editor putBoolean(String n,boolean v);void apply(); }
}
