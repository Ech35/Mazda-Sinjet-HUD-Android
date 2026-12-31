package android.content;
public class Context{
 public static int MODE_PRIVATE=0;
 public int permission;
 public android.bluetooth.BluetoothManager manager=new android.bluetooth.BluetoothManager();
 public SharedPreferences prefs=new SharedPreferences();
 public SharedPreferences getSharedPreferences(String key,int mode){return prefs;}
 public static final String BLUETOOTH_SERVICE="ble";
 public Context getApplicationContext(){return this;}
 public Object getSystemService(String key){return manager;}
 public int checkSelfPermission(String key){return permission;}
}
