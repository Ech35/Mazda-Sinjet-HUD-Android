package android.bluetooth;
import java.util.UUID;
public class BluetoothGattCharacteristic{
 public static final int PROPERTY_WRITE=8,PROPERTY_WRITE_NO_RESPONSE=4,WRITE_TYPE_DEFAULT=2,WRITE_TYPE_NO_RESPONSE=1;
 public int props=8;byte[] value;
 public UUID getUuid(){return UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb");}
 public int getProperties(){return props;}
 public void setWriteType(int t){}public boolean setValue(byte[] b){value=b;return true;}
}
