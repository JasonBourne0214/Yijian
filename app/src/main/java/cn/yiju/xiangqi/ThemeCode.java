package cn.yiju.xiangqi;

import android.content.SharedPreferences;
import org.json.JSONException;
import org.json.JSONObject;

/** One whitelisted profile. Never export or accept capture data or engine preferences. */
final class ThemeCode {
    private static final String[] FIELDS={"tone","size","format","guide","ink","alpha","width","appTone","paper","appSize"};
    private static final int[] DEFAULTS={0,1,0,0,0,96,358,0,0,1};
    private static final int[] LO={0,0,0,0,0,60,300,0,0,0};
    private static final int[] HI={2,2,1,2,3,100,420,2,2,2};
    private ThemeCode(){}
    static String export(SharedPreferences p){
        try{
            JSONObject obj=new JSONObject().put("v",1);
            for(int i=0;i<FIELDS.length;i++){
                int def=FIELDS[i].equals("appTone")?p.getInt("look.tone",0):DEFAULTS[i];
                obj.put(FIELDS[i],p.getInt("look."+FIELDS[i],def));
            }
            return obj.put("simple",p.getBoolean("homeSimple",false)).toString();
        }catch(JSONException e){throw new IllegalStateException(e);}
    }
    static boolean apply(SharedPreferences p,String text){
        if(text==null||text.length()>1024)return false;
        try{
            JSONObject obj=new JSONObject(text);
            if(obj.length()!=FIELDS.length+2||!Integer.valueOf(1).equals(obj.get("v"))||
                !(obj.get("simple") instanceof Boolean))return false;
            SharedPreferences.Editor editor=p.edit();
            for(int i=0;i<FIELDS.length;i++){
                Object value=obj.get(FIELDS[i]);
                if(!(value instanceof Integer)||(int)value<LO[i]||(int)value>HI[i])return false;
                editor.putInt("look."+FIELDS[i],(int)value);
            }
            editor.putBoolean("homeSimple",obj.getBoolean("simple"));
            editor.apply();
            return true;
        }catch(JSONException e){return false;}
    }
}
