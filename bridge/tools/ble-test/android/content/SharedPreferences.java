package android.content;
public class SharedPreferences{
 public String mac="";
 public SharedPreferences edit(){return this;}
 public SharedPreferences remove(String key){mac="";return this;}
 public SharedPreferences putString(String key,String value){mac=value;return this;}
 public String getString(String k,String d){return mac;}
 public void apply(){}
}
