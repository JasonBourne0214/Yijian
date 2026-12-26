package android.content;
import java.util.*;
public class SharedPreferences {
  Map<String,Float> data=new HashMap<>();
  public float getFloat(String k,float d){return data.getOrDefault(k,d);}
  public SharedPreferences edit(){return this;}
  public SharedPreferences putFloat(String k,float v){data.put(k,v);return this;}
  public void apply(){}
}
