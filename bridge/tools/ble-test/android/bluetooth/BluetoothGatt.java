package android.bluetooth;
import java.util.*;
public class BluetoothGatt{
 public static final int GATT_SUCCESS=0,STATE_CONNECTED=2,STATE_DISCONNECTED=0;
 public BluetoothGattCallback cb; public BluetoothDevice d; public boolean closed;
 public BluetoothGattService service=new BluetoothGattService();
 public List<byte[]> attempts=new ArrayList<>();public int reject;
 BluetoothGatt(BluetoothDevice device,BluetoothGattCallback callback){cb=callback;d=device;}
 public BluetoothDevice getDevice(){return d;}
 public boolean requestMtu(int n){return false;}
 public boolean discoverServices(){cb.onServicesDiscovered(this,0);return true;}
 public List<BluetoothGattService> getServices(){return List.of(service);}
 public int writeCharacteristic(BluetoothGattCharacteristic c,byte[] data,int type){
   if(closed)throw new AssertionError();attempts.add(data);if(reject>0){reject--;return 201;}return 0;
 }
 public boolean writeCharacteristic(BluetoothGattCharacteristic c){return writeCharacteristic(c,c.value,2)==0;}
 public void ack(int status){cb.onCharacteristicWrite(this,service.c,status);}
 public void connect(){cb.onConnectionStateChange(this,0,2);}
 public void disconnect(){}
 public void close(){closed=true;}
}
