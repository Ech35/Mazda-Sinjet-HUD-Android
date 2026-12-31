package android.content;
public class SharedPreferences extends java.util.HashMap<String,Object>{
 public boolean getBoolean(String k,boolean d){return (boolean)getOrDefault(k,d);}
 public int getInt(String k,int d){return (int)getOrDefault(k,d);}
}
