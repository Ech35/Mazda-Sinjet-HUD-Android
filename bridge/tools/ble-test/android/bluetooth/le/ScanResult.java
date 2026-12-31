package android.bluetooth.le;
import android.bluetooth.*;
public class ScanResult{private BluetoothDevice d;public ScanResult(BluetoothDevice dev){d=dev;}
 public BluetoothDevice getDevice(){return d;}
 public ScanResult getScanRecord(){return this;} public String getDeviceName(){return d.getName();}}
