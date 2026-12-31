package android.bluetooth;
public class BluetoothDevice{
 public static int TRANSPORT_LE=2;
 public String address="00:11:22:33:44:55";public String getName(){return "ChanganMazda";}
 public String getAddress(){return address;}
 public BluetoothGatt last;public int connections;
 public BluetoothGatt connectGatt(Object ctx,boolean auto,BluetoothGattCallback cb,int transport){
    if(last!=null && !last.closed)throw new AssertionError("parallel connection");
    connections++;return last=new BluetoothGatt(this,cb);
 }
}
