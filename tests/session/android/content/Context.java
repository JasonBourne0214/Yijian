package android.content;

import java.util.HashMap;

public class Context {
    private final HashMap<String,Prefs> settings=new HashMap<>();
    private static final class Prefs extends HashMap<String,Object> implements SharedPreferences,SharedPreferences.Editor {
        public boolean contains(String k){return containsKey(k);}
        public String getString(String k,String d){return (String)getOrDefault(k,d);}
        public boolean getBoolean(String k,boolean d){return (boolean)getOrDefault(k,d);}
        public float getFloat(String k,float d){return (float)getOrDefault(k,d);}
        public Editor edit(){return this;}
        public Editor putString(String k,String v){put(k,v);return this;}
        public Editor putBoolean(String k,boolean v){put(k,v);return this;}
        public Editor putFloat(String k,float v){put(k,v);return this;}
        public void apply(){}
    }
    public SharedPreferences getSharedPreferences(String key,int mode){return settings.computeIfAbsent(key,k->new Prefs());}
}
