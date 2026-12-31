package android.bluetooth;
import android.bluetooth.le.*;
public class BluetoothAdapter{
 public BluetoothLeScanner scanner=new BluetoothLeScanner();
 public BluetoothDevice device=new BluetoothDevice();
 public boolean enabled=true;
 public boolean isEnabled(){return enabled;}
 public BluetoothLeScanner getBluetoothLeScanner(){return scanner;}
 public static boolean checkBluetoothAddress(String a){return a!=null && a.length()==17;}
 public BluetoothDevice getRemoteDevice(String mac){if(!device.getAddress().equals(mac))throw new AssertionError();return device;}
}
