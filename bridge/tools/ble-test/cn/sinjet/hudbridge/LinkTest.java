package cn.sinjet.hudbridge;

import android.content.Context;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.os.*;
import java.util.Arrays;

/** Exercise production callbacks in simulated time. No device or radio needed. */
public class LinkTest implements BleHudClient.Listener{
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("link check "+(checks+1));checks++;}
    public void onBleState(String s){}
    public void onBleReady(){ready++;}
    int ready;
    Context ctx=new Context();
    BluetoothAdapter adapter=ctx.manager.adapter;
    BluetoothDevice dev=adapter.device;
    BluetoothLeScanner sc=adapter.scanner;
    BleHudClient link=new BleHudClient(ctx,this);
    HudProtocol hud=new HudProtocol(link);
    void advance(long ms){Handler.advance(ms);}
    BluetoothGatt ready(){
        BluetoothGatt g=dev.last;
        g.connect();advance(0);check(link.isReady() && !g.closed);return g;
    }
    void run(){
        link.start();advance(86400000);check(sc.starts==0 && dev.connections==0);
        link.setGuidanceActive(true);check(sc.starts==1 && sc.filters.size()==3);
        ScanCallback old=sc.cb;
        old.onScanResult(1,new ScanResult(dev));advance(0);
        check(ctx.prefs.mac.isEmpty() && sc.cb==null);
        BluetoothGatt g=ready();check(ready==1 && ctx.prefs.mac.equals(dev.address));
        link.scanNow();check(dev.connections==1 && !g.closed);
        link.reconnect();check(g.closed && !link.isReady() && dev.connections==2);
        g.connect();advance(0);check(!link.isReady());
        advance(8000);check(dev.last.closed && sc.starts==2 && sc.filters.get(0).addr.equals(dev.address));
        BluetoothDevice other=new BluetoothDevice();other.address="00:11:22:33:44:56";
        old.onScanResult(1,new ScanResult(dev));sc.cb.onScanResult(1,new ScanResult(other));
        advance(0);check(dev.connections==2 && other.connections==0);
        sc.cb.onScanResult(1,new ScanResult(dev));advance(0);g=ready();
        // A synchronous rejection midway through a multi-part frame must retain the offset.
        hud.nextRoad("test-".repeat(10));check(g.attempts.get(0).length==20);
        g.reject=1;g.ack(0);advance(16);check(g.attempts.size()==2);
        hud.turn(2,300);advance(79);check(g.attempts.size()==2);
        advance(1);check(Arrays.equals(g.attempts.get(1),g.attempts.get(2)));
        g.ack(0);advance(16);check(g.attempts.get(3).length==16);
        g.ack(0);advance(16);check(g.attempts.get(4)[4]==0);
        g.ack(0);advance(16);hud.turn(2,300);check(g.attempts.size()==5);
        advance(1000);hud.turn(2,300);check(g.attempts.size()==6);
        g.ack(133);advance(80);check(g.attempts.size()==7 && !g.closed);
        g.ack(0);advance(16);link.setGuidanceActive(true);
        g.reject=3;hud.turn(3,100);advance(279);check(!g.closed);
        advance(1);check(g.closed && !link.isReady());
        advance(1499);check(dev.connections==3);
        advance(1);check(dev.connections==4);
        g=ready();hud.turn(2,50);advance(4000);check(!link.isReady() && g.closed);
        advance(1499);check(dev.connections==4);advance(1);check(dev.connections==5);
        g=ready();g.service.c.props=4;hud.turn(2,20);hud.turn(3,5);
        g.ack(0);advance(15);check(g.attempts.size()==1);
        advance(1);check(g.attempts.size()==2);advance(16);
        adapter.enabled=false;link.adapterChanged(false);check(g.closed);
        adapter.enabled=true;link.adapterChanged(true);check(dev.connections==6);
        g=ready();link.forget();advance(60000);check(ctx.prefs.mac.isEmpty() && g.closed && sc.cb==null);
        link.scanNow();check(sc.filters.isEmpty());
        BluetoothDevice unknown=new BluetoothDevice(){public String getName(){return "other";}};
        sc.cb.onScanResult(1,new ScanResult(unknown));advance(0);
        check(unknown.connections==0 && sc.cb!=null);
        for(long delay:new long[]{5000,10000,20000,30000,30000}){
            advance(15000);check(sc.cb==null);
            advance(delay-1);check(sc.cb==null);
            advance(1);check(sc.cb!=null);
        }
        link.stop();advance(60000);check(sc.cb==null && dev.connections==6);
        ctx.permission=-1;link.start();link.setGuidanceActive(true);check(sc.cb==null);ctx.permission=0;
        advance(5000);check(sc.cb!=null);link.stop();
    }
    void idle(){
        ctx.prefs.mac=dev.getAddress();
        link.start();link.start();link.adapterChanged(true);advance(86400000);
        check(sc.starts==0 && dev.connections==0);
        link.setGuidanceActive(true);link.noteGuidance();link.start();
        check(dev.connections==1 && sc.starts==0);
        BluetoothGatt old=dev.last;
        link.setGuidanceActive(false);old.connect();advance(86400000);
        check(old.closed && dev.connections==1 && sc.starts==0 && ready==0);
        link.setGuidanceActive(true);advance(8000);check(sc.cb!=null);
        ScanCallback late=sc.cb;link.setGuidanceActive(false);
        late.onScanResult(1,new ScanResult(dev));advance(86400000);
        check(sc.cb==null && sc.starts==1 && dev.connections==2);
        link.setGuidanceActive(true);BluetoothGatt g=ready();
        hud.navigationRunning(false);link.setGuidanceActive(false);
        check(!g.closed && g.attempts.get(0)[5]==0);
        g.ack(0);advance(16);g.cb.onConnectionStateChange(g,0,0);advance(86400000);
        check(g.closed && sc.starts==1 && dev.connections==3);
        link.setGuidanceActive(true);g=ready();
        g.cb.onConnectionStateChange(g,133,0);advance(1499);link.setGuidanceActive(false);
        link.adapterChanged(false);link.adapterChanged(true);advance(86400000);
        check(dev.connections==4 && sc.starts==1);
        link.scanNow();check(sc.cb!=null);advance(86400000);
        check(sc.starts==2 && dev.connections==4 && sc.cb==null);
        link.reconnect();check(dev.connections==5);advance(86400000);
        check(dev.last.closed && sc.starts==3 && dev.connections==5);
        link.setGuidanceActive(true);advance(86400000);
        int attempts=dev.connections;advance(86400000);
        check(dev.connections==attempts && sc.cb==null);
        link.noteGuidance();check(dev.connections==attempts+1);
        link.stop();advance(86400000);check(dev.connections==attempts+1 && sc.cb==null);
    }
    public static void main(String[] args){
        for(int api:new int[]{30,35}){Build.VERSION.SDK_INT=api;new LinkTest().idle();new LinkTest().run();}
        System.out.println("BLE recovery: "+checks+" checks passed (mock API 30 and 35)");
    }
}
