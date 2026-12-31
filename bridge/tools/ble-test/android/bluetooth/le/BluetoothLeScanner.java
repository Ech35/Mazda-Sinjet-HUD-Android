package android.bluetooth.le;
import java.util.*;
public class BluetoothLeScanner{
 public ScanCallback cb; public List<ScanFilter> filters; public int starts;
 public void startScan(List<ScanFilter> f, ScanSettings s,ScanCallback c){if(cb!=null)throw new AssertionError(); cb=c;filters=f;starts++;}
 public void stopScan(ScanCallback c){if(cb==c)cb=null;}
}
