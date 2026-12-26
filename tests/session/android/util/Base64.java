package android.util;
public class Base64 {
    public static String encodeToString(byte[] b,int flags){return java.util.Base64.getEncoder().encodeToString(b);}
    public static byte[] decode(String s,int flags){return java.util.Base64.getDecoder().decode(s);}
}
