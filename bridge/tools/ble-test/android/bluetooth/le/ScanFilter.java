package android.bluetooth.le;
public class ScanFilter{public String addr;
 public static class Builder{
  ScanFilter f=new ScanFilter();
  public Builder setDeviceAddress(String mac){f.addr=mac;return this;}
  public Builder setDeviceName(String n){return this;}
  public ScanFilter build(){return f;}
 }}
