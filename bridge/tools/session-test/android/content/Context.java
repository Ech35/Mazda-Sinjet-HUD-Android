package android.content;
public class Context{
 public static int RECEIVER_EXPORTED=2,MODE_PRIVATE=0;
 public SharedPreferences prefs=new SharedPreferences();
 public SharedPreferences getSharedPreferences(String key,int mode){return prefs;}
 public Context getApplicationContext(){return this;}
 public void registerReceiver(Object...o){}
 public void unregisterReceiver(Object o){}
 public void sendBroadcast(Intent i){if(i.getIntExtra("KEY_TYPE",0)!=10062)throw new AssertionError();}
}
