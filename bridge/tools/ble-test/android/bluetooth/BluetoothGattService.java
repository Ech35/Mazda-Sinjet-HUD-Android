package android.bluetooth;
import java.util.*;
public class BluetoothGattService{public BluetoothGattCharacteristic c=new BluetoothGattCharacteristic();
 public List<BluetoothGattCharacteristic> getCharacteristics(){return List.of(c);}}
