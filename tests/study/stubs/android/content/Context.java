package android.content;
public class Context {
    static final int MODE_PRIVATE=0;
    final java.util.Map<String,SharedPreferences> saved=new java.util.HashMap<>();
    private static class Pref implements SharedPreferences,SharedPreferences.Editor{
       final java.util.Map<String,Boolean> b=new java.util.HashMap<>();
       final java.util.Set<OnSharedPreferenceChangeListener> listeners=new java.util.HashSet<>();
       String key;
       public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener){listeners.add(listener);}
       public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener){listeners.remove(listener);}
       public boolean getBoolean(String n,boolean d){return b.getOrDefault(n,d);}
       public int getInt(String n,int d){return d;}
       public Editor edit(){return this;}
       public Editor putBoolean(String n,boolean v){b.put(n,v);key=n;return this;}
       public void apply(){for(OnSharedPreferenceChangeListener l:listeners)l.onSharedPreferenceChanged(this,key);}
    }
    public SharedPreferences getSharedPreferences(String n,int mode){return saved.computeIfAbsent(n,k->new Pref());}
}
