package cn.sinjet.hudbridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

final class BleHudClient implements HudProtocol.Sender {
    interface Listener {
        void onBleState(String state);
        void onBleReady();
    }

    private static final UUID FF02 = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb");
    private static final UUID FFE2 = UUID.fromString("0000ffe2-0000-1000-8000-00805f9b34fb");
    private static final UUID FFE1 = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb");
    private static final Set<String> HUD_NAMES = new HashSet<>(Arrays.asList(
            "Sinjet", "FAWMazda", "ChanganMazda"
    ));

    private static final long SCAN_WINDOW_MS = 15_000L;
    private static final long CONNECT_TIMEOUT_MS = 15_000L;
    private static final long SETUP_TIMEOUT_MS = 12_000L;
    private static final long DIRECT_TIMEOUT_MS = 8_000L;
    private static final long[] RETRY_MS = {5000, 10000, 20000, 30000};
    private static final long DROP_LOG_INTERVAL_MS = 10_000L;
    private static final long WRITE_INTERVAL_MS = 16L;
    private static final long COALESCE_LOG_INTERVAL_MS = 10_000L;

    private final Context context;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LatestFrameQueue writes = new LatestFrameQueue();
    private final BluetoothAdapter adapter;

    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeCharacteristic;
    private boolean active;
    private boolean scanning;
    private boolean connecting;
    private boolean servicesRequested;
    private boolean retryScheduled;
    private boolean guidanceActive, direct, paused;
    private ScanCallback scanCallback;
    private int retryStep, retryCount, directCount, scanCount, writeRetries;
    private long startedAt;
    private final Runnable writeTimeout=()->{
        if(this.writing && this.inFlightWriteType==BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            failCurrentConnection("write callback timeout");
    };
    // Foreground service lifetime is independent of radio activity. If AMap
    // disappears without an end event, stale guidance cannot sustain retries.
    private static final long GUIDANCE_FRESH_MS=300_000L;
    private long lastGuidanceAt;
    private boolean guiding(){
        return guidanceActive && SystemClock.elapsedRealtime()-lastGuidanceAt<GUIDANCE_FRESH_MS;
    }
    void setGuidanceActive(boolean value){
        guidanceActive=value;
        if(value){
            lastGuidanceAt=SystemClock.elapsedRealtime();
            if(!active && !paused)restart(false,"navigation started");
        }else if(active && !isReady()){
            // Let an established connection carry the clear frames. Cancel
            // everything else, including late direct-connect fallback callbacks.
            standby("navigation ended");
        }
    }
    void noteGuidance(){
        if(guidanceActive)setGuidanceActive(true);
    }
    private void standby(String reason){
        active=false;
        resetLink();
        listener.onBleState("等待高德导航");
        BridgeLog.i(context,"BLE standby: "+reason);
    }

    private Runnable drain;
    void cancelDrain(){
        if(drain!=null)handler.removeCallbacks(drain);
        drain=null;
    }
    void drainThen(Runnable done){
        cancelDrain();
        long deadline=SystemClock.elapsedRealtime()+1200;
        drain=()->{
            if(!isReady() || (!writing && currentWrite==null && writes.size()==0)
                    || SystemClock.elapsedRealtime()>=deadline){
                drain=null;
                done.run();
            }else handler.postDelayed(drain,30);
        };
        drain.run();
    }
    private boolean writing;
    private LatestFrameQueue.Frame currentWrite;
    private int currentWriteOffset;
    private int inFlightLength;
    private int inFlightWriteType;
    private int payloadMtu = 20;
    private int connectionGeneration;
    private long lastDropLogAt;
    private long lastWriteStartedAt;
    private long lastCoalesceLogAt;
    private int coalescedSinceLog;

    private Runnable scanTimeout;
    private Runnable connectTimeout;
    private Runnable setupTimeout;

    private final Runnable retryRunnable = () -> {
        retryScheduled = false;
        if(!active)return;
        if(!guiding()){standby("retry cancelled: no fresh guidance");return;}
        connectOrScan(false);
    };

    BleHudClient(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
    }

    // Called on service start, package upgrade and settings reload.
    void start(){
        if(active)return;
        paused=false;
        if(guiding())restart(false,"active navigation");
        else listener.onBleState("等待高德导航");
    }
    void scanNow(){
        if(isReady()){
            listener.onBleState("HUD蓝牙就绪");
            BridgeLog.i(context,"BLE scan skipped: already ready");
        }else restart(true,"manual scan");
    }
    void reconnect(){restart(false,"manual reconnect");}
    void forget(){
        boolean wasGuiding=guidanceActive;
        stop();
        guidanceActive=wasGuiding;
        BridgePrefs.get(context).edit().remove(BridgePrefs.KEY_HUD_MAC).apply();
        paused=true;
        listener.onBleState("已忘记设备，请搜索 HUD");
    }
    void adapterChanged(boolean enabled){
        if(!active || paused)return;
        if(!guiding()){
            if(!enabled)standby("Bluetooth disabled while idle");
            return;
        }
        if(enabled){
            if(!isReady() && !connecting && !scanning && gatt==null)restart(false,"Bluetooth enabled");
        }else{
            resetLink();
            listener.onBleState("蓝牙未开启");
            scheduleRetry("Bluetooth disabled",false);
        }
    }
    private void restart(boolean scanOnly,String reason){
        resetLink();
        active=true;
        paused=false;
        retryStep=0;
        BridgeLog.i(context,"BLE start: "+reason);
        connectOrScan(scanOnly);
    }
    private void resetLink(){
        connectionGeneration++;
        handler.removeCallbacks(retryRunnable);
        retryScheduled=false;
        cancelTimeouts();
        stopScan();
        writes.clear();
        recent.clear();
        writing=false;
        currentWrite=null;
        currentWriteOffset=inFlightLength=inFlightWriteType=0;
        writeFailures=unconfirmedFailures=0;
        nextWriteAt=0;
        handler.removeCallbacks(pump);
        connecting=servicesRequested=direct=false;
        closeGatt();
    }
    void stop(){
        cancelDrain();
        guidanceActive=false;
        active=false;
        resetLink();
        listener.onBleState("已停止");
        BridgeLog.i(context,"BLE stopped direct="+directCount+" scans="+scanCount+
                " retries="+retryCount+" writeRetries="+writeRetries);
    }

    boolean isReady() {
        return active && gatt != null && writeCharacteristic != null;
    }

    @Override
    public synchronized void send(byte[] frame) {
        if (!isReady()) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastDropLogAt >= DROP_LOG_INTERVAL_MS) {
                lastDropLogAt = now;
                BridgeLog.i(context, "Drop HUD frame while BLE not ready: " + hex(frame));
            }
            return;
        }
        int replaced = writes.offer(frame);
        if (replaced > 0) {
            coalescedSinceLog += replaced;
            long now = SystemClock.elapsedRealtime();
            if (now - lastCoalesceLogAt >= COALESCE_LOG_INTERVAL_MS) {
                BridgeLog.i(context, "BLE latest-state queue replaced=" + coalescedSinceLog
                        + " stale navigation frames; pending=" + writes.size());
                coalescedSinceLog = 0;
                lastCoalesceLogAt = now;
            }
        }
        writeNext();
    }

    private boolean hasPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private String saved(){
        String address=BridgePrefs.get(context).getString(BridgePrefs.KEY_HUD_MAC,"");
        return BluetoothAdapter.checkBluetoothAddress(address)?address:"";
    }

    @SuppressLint("MissingPermission")
    private void connectOrScan(boolean scanOnly){
        if(!active || paused || gatt!=null || connecting || scanning || retryScheduled)return;
        if(!hasPermissions()){scheduleRetry("缺少蓝牙/定位权限",false);return;}
        try{
            if(adapter==null || !adapter.isEnabled()){scheduleRetry("蓝牙未开启",false);return;}
            String mac=saved();
            if(!scanOnly && !mac.isEmpty()){
                connect(adapter.getRemoteDevice(mac),true);
            }else scan(mac,scanOnly && mac.isEmpty());
        }catch(RuntimeException e){
            BridgeLog.e(context,"BLE start failed",e);
            failCurrentConnection("无法启动蓝牙");
        }
    }

    // Each scan owns its callback. A delayed result cannot replace a newer peer.
    @SuppressLint("MissingPermission")
    private void scan(String mac,boolean allowCachedName){
        scanner=adapter.getBluetoothLeScanner();
        if(scanner==null){scheduleRetry("扫描器不可用",false);return;}
        ArrayList<ScanFilter> filters=new ArrayList<>();
        // A foreground manual scan can also match a cached Android name when
        // the name is missing from the current advertisement. Never widen a saved target.
        if(!mac.isEmpty())filters.add(new ScanFilter.Builder().setDeviceAddress(mac).build());
        else if(!allowCachedName)for(String name:HUD_NAMES)filters.add(new ScanFilter.Builder().setDeviceName(name).build());
        scanning=true;
        long began=SystemClock.elapsedRealtime();
        listener.onBleState(mac.isEmpty()?"扫描 HUD":"扫描已记忆的 HUD");
        BridgeLog.i(context,"BLE scan #"+(++scanCount)+" saved="+!mac.isEmpty());
        scanCallback=new ScanCallback(){
            @Override public void onScanResult(int type,ScanResult result){
                handler.post(()->{
                    if(!active || !scanning || scanCallback!=this || result==null)return;
                    try{
                        BluetoothDevice device=result.getDevice();
                        if(!mac.isEmpty()){
                            if(!mac.equalsIgnoreCase(device.getAddress()))return;
                        }else{
                            String name=result.getScanRecord()==null?null:result.getScanRecord().getDeviceName();
                            if(!HUD_NAMES.contains(name) && !HUD_NAMES.contains(device.getName()))return;
                        }
                        BridgeLog.i(context,"BLE scan matched ms="+(SystemClock.elapsedRealtime()-began));
                        stopScan();
                        connect(device,false);
                    }catch(RuntimeException e){failCurrentConnection("scan result "+e.getClass().getSimpleName());}
                });
            }
            @Override public void onScanFailed(int error){
                handler.post(()->{
                    if(scanCallback!=this || !scanning)return;
                    stopScan();
                    scheduleRetry("扫描错误 "+error,false);
                });
            }
        };
        scanner.startScan(filters,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scanCallback);
        scanTimeout=()->{
            stopScan();
            scheduleRetry("未扫描到 HUD",false);
        };
        handler.postDelayed(scanTimeout,SCAN_WINDOW_MS);
    }

    @SuppressLint("MissingPermission")
    private void stopScan(){
        if(scanTimeout!=null)handler.removeCallbacks(scanTimeout);
        scanTimeout=null;
        ScanCallback old=scanCallback;
        scanCallback=null;
        scanning=false;
        try{if(old!=null && scanner!=null)scanner.stopScan(old);}catch(RuntimeException ignored){}
    }

    @SuppressLint("MissingPermission")
    private void connect(BluetoothDevice device,boolean known){
        direct=known;
        if(known)directCount++;
        connecting=true;
        payloadMtu=20;
        int generation=++connectionGeneration;
        long timeout=known?DIRECT_TIMEOUT_MS:CONNECT_TIMEOUT_MS;
        startedAt=SystemClock.elapsedRealtime();
        listener.onBleState(known?"正在连接已记忆的 HUD":"正在连接 HUD");
        BridgeLog.i(context,"BLE connect #"+generation+" direct="+known+" directCount="+directCount);
        try{
            gatt=device.connectGatt(context,false,gattCallback,BluetoothDevice.TRANSPORT_LE);
            if(gatt==null){failCurrentConnection("connectGatt returned null");return;}
            connectTimeout=()->{
                if(active && connecting && generation==connectionGeneration)
                    failCurrentConnection("connect timeout ms="+timeout);
            };
            handler.postDelayed(connectTimeout,timeout);
        }catch(RuntimeException e){failCurrentConnection("connectGatt "+e.getClass().getSimpleName());}
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt callbackGatt, int status, int newState) {
            handler.post(() -> handleConnectionStateChange(callbackGatt, status, newState));
        }

        @Override
        public void onMtuChanged(BluetoothGatt callbackGatt, int mtu, int status) {
            handler.post(() -> {
                if (!isCurrentGatt(callbackGatt)) return;
                if (status == BluetoothGatt.GATT_SUCCESS) payloadMtu = Math.max(20, mtu - 3);
                requestServices(callbackGatt);
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt callbackGatt, int status) {
            handler.post(()->{
                try{handleServicesDiscovered(callbackGatt,status);}
                catch(SecurityException e){failCurrentConnection("missing permission");}
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt callbackGatt,
                                          BluetoothGattCharacteristic characteristic,
                                          int status) {
            handler.post(() -> {
                if (!isCurrentGatt(callbackGatt)) return;
                if (characteristic != writeCharacteristic) return;
                // Unacknowledged writes use a pacing timer. Never advance twice.
                if (noResponse()) {
                    // There is no offset in this callback. Never retry a later fragment
                    // as if it were the failed one. Escalate bursts, not a single error.
                    long now=SystemClock.elapsedRealtime();
                    if(status==BluetoothGatt.GATT_SUCCESS)unconfirmedFailures=0;
                    else{
                        if(now-lastUnconfirmedError>3000)unconfirmedFailures=0;
                        lastUnconfirmedError=now;
                        recent.clear();
                        BridgeLog.i(context,"BLE no-response callback status="+status);
                        if(++unconfirmedFailures>=3)failCurrentConnection("repeated no-response failures");
                    }
                    return;
                }
                if (!writing || inFlightLength==0) return;
                if (status!=BluetoothGatt.GATT_SUCCESS) rejected("callback status="+status);
                else completeWrite();
            });
        }
    };

    @SuppressLint("MissingPermission")
    private void handleConnectionStateChange(BluetoothGatt callbackGatt, int status, int newState) {
        if (!isCurrentGatt(callbackGatt)) {
            try {
                callbackGatt.close();
            } catch (Exception ignored) {
            }
            return;
        }
        if (!active) {
            closeGatt();
            return;
        }

        if (newState == BluetoothGatt.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
            if(!connecting)return;
            removeConnectTimeout();
            connecting = false;
            listener.onBleState("已连接，发现服务");
            BridgeLog.i(context, "HUD connected; requesting MTU/services");

            int generation = connectionGeneration;
            setupTimeout = () -> {
                if (!active || generation != connectionGeneration || isReady()) return;
                failCurrentConnection("GATT setup timeout after " + SETUP_TIMEOUT_MS + "ms");
            };
            handler.postDelayed(setupTimeout, SETUP_TIMEOUT_MS);

            try {
                if (!callbackGatt.requestMtu(185)) requestServices(callbackGatt);
            } catch(RuntimeException e){requestServices(callbackGatt);}
            return;
        }

        if (newState == BluetoothGatt.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
            BridgeLog.i(context, "HUD disconnected status=" + status + " state=" + newState);
            failCurrentConnection("GATT disconnected status=" + status + " state=" + newState);
        }
    }

    @SuppressLint("MissingPermission")
    private void requestServices(BluetoothGatt callbackGatt) {
        if (!isCurrentGatt(callbackGatt) || servicesRequested) return;
        servicesRequested = true;
        try{
            if(!callbackGatt.discoverServices())failCurrentConnection("discoverServices rejected");
        }catch(RuntimeException e){failCurrentConnection("service discovery "+e.getClass().getSimpleName());}
    }

    @SuppressLint("MissingPermission")
    private void handleServicesDiscovered(BluetoothGatt callbackGatt, int status) {
        if (!isCurrentGatt(callbackGatt) || isReady()) return;
        if (status != BluetoothGatt.GATT_SUCCESS) {
            failCurrentConnection("service discovery failed status=" + status);
            return;
        }

        writeCharacteristic = findWriteCharacteristic(callbackGatt, FF02);
        if (writeCharacteristic == null) writeCharacteristic = findWriteCharacteristic(callbackGatt, FFE2);
        if (writeCharacteristic == null) writeCharacteristic = findWriteCharacteristic(callbackGatt, FFE1);
        if (writeCharacteristic == null) {
            failCurrentConnection("no supported HUD write characteristic");
            return;
        }

        removeSetupTimeout();
        direct=false;
        retryStep=0;
        // Remember a new device only after discovering a supported writable endpoint.
        String address=callbackGatt.getDevice().getAddress();
        if(!address.equals(saved()))BridgePrefs.get(context).edit().putString(BridgePrefs.KEY_HUD_MAC,address).apply();
        listener.onBleState("HUD蓝牙就绪");
        BridgeLog.i(context,"HUD BLE ready characteristic="+writeCharacteristic.getUuid()
                +" payloadMtu="+payloadMtu+" ms="+(SystemClock.elapsedRealtime()-startedAt)
                +" noResponse="+noResponse());
        listener.onBleReady();
    }

    private boolean isCurrentGatt(BluetoothGatt candidate) {
        return candidate != null && candidate == gatt;
    }

    private void scheduleRetry(String reason, boolean fast){
        if(!active || paused || retryScheduled || isReady() || scanning || connecting)return;
        // An explicit manual operation outside navigation gets one attempt only.
        if(!guiding()){
            standby(reason);
            listener.onBleState(reason+" · 等待高德导航");
            return;
        }
        long delay=fast?1500:RETRY_MS[retryStep];
        if(!fast && retryStep<RETRY_MS.length-1)retryStep++;
        retryScheduled=true;
        listener.onBleState(reason+"，"+(fast?"1.5":Long.toString(delay/1000))+" 秒后重试");
        handler.postDelayed(retryRunnable,delay);
        BridgeLog.i(context,"BLE retry #"+(++retryCount)+" delay="+delay+" reason="+reason);
    }

    private void failCurrentConnection(String reason){
        if(!active)return;
        boolean fast=isReady() && guidanceActive, fallback=direct;
        BridgeLog.i(context,"BLE reset: "+reason+" directFallback="+fallback);
        resetLink();
        listener.onBleState("HUD 连接中断");
        if(fallback)connectOrScan(true);
        else scheduleRetry("HUD 未连接",fast);
    }

    private void cancelTimeouts() {
        handler.removeCallbacks(writeTimeout);
        removeConnectTimeout();
        removeSetupTimeout();
        if (scanTimeout != null) {
            handler.removeCallbacks(scanTimeout);
            scanTimeout = null;
        }
    }

    private void removeConnectTimeout() {
        if (connectTimeout != null) {
            handler.removeCallbacks(connectTimeout);
            connectTimeout = null;
        }
    }

    private void removeSetupTimeout() {
        if (setupTimeout != null) {
            handler.removeCallbacks(setupTimeout);
            setupTimeout = null;
        }
    }

    private BluetoothGattCharacteristic findWriteCharacteristic(BluetoothGatt targetGatt, UUID uuid) {
        for (BluetoothGattService service : targetGatt.getServices()) {
            for (BluetoothGattCharacteristic characteristic : service.getCharacteristics()) {
                if (!uuid.equals(characteristic.getUuid())) continue;
                int properties = characteristic.getProperties();
                if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                        || (properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
                    return characteristic;
                }
            }
        }
        return null;
    }

    private static final class Sent {
        final byte[] data;
        final long at;
        Sent(byte[] data,long at){this.data=data;this.at=at;}
    }
    private final HashMap<Integer,Sent> recent=new HashMap<>();
    private final Runnable pump=this::writeNext;
    private long nextWriteAt, writeTicket;
    private int writeFailures, unconfirmedFailures;
    private long lastUnconfirmedError;

    private boolean noResponse(){
        return writeCharacteristic!=null &&
            (writeCharacteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE)==0;
    }

    // Only coalesce known state frames, never control, alerts or a multi-part tail.
    private boolean repeated(LatestFrameQueue.Frame frame,long now){
        int cmd=frame.command;
        if(cmd==0xe0){recent.clear();return false;}
        Sent sent=recent.get(cmd);
        return sent!=null && now-sent.at<1000 && Arrays.equals(sent.data,frame.data);
    }
    private void remember(long now){
        int cmd=currentWrite.command;
        if(cmd==0 || cmd==1 || cmd==2 || cmd==0x10 || cmd==0x11 || cmd==0x12
                || cmd==0x13 || cmd==0x15 || cmd==0x3431 || cmd==5)
            recent.put(cmd,new Sent(currentWrite.data,now));
    }
    private void delayPump(long ms){
        nextWriteAt=SystemClock.elapsedRealtime()+ms;
        handler.removeCallbacks(pump);
        handler.postDelayed(pump,ms);
    }

    @SuppressLint("MissingPermission")
    private synchronized void writeNext(){
        if(writing || !isReady())return;
        long now=SystemClock.elapsedRealtime();
        if(now<nextWriteAt)return;
        handler.removeCallbacks(pump);
        while(currentWrite==null){
            LatestFrameQueue.Frame next=writes.poll();
            if(next==null)return;
            if(!repeated(next,now))currentWrite=next;
        }
        int length=Math.min(payloadMtu,currentWrite.data.length-currentWriteOffset);
        byte[] data=Arrays.copyOfRange(currentWrite.data,currentWriteOffset,currentWriteOffset+length);
        int type=noResponse()?BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                :BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        writing=true;
        inFlightLength=length;
        inFlightWriteType=type;
        lastWriteStartedAt=now;
        long ticket=++writeTicket;
        try{
            if(Build.VERSION.SDK_INT>=33){
                int code=gatt.writeCharacteristic(writeCharacteristic,data,type);
                if(code!=BluetoothStatusCodes.SUCCESS){rejected("submit code="+code);return;}
            }else{
                writeCharacteristic.setWriteType(type);
                if(!writeCharacteristic.setValue(data) || !gatt.writeCharacteristic(writeCharacteristic)){
                    rejected("legacy submit=false");return;
                }
            }
        }catch(RuntimeException e){
            failCurrentConnection("write exception "+e.getClass().getSimpleName());
            return;
        }
        if(type==BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE){
            int generation=connectionGeneration;
            handler.postDelayed(()->{
                if(generation==connectionGeneration && ticket==writeTicket)completeWrite();
            },WRITE_INTERVAL_MS);
        }else handler.postDelayed(writeTimeout,4000);
    }

    // A rejected submission has not advanced the HUD frame. Retain its exact
    // offset across two bounded retries. Unknown completion (timeout) resets GATT.
    private void rejected(String reason){
        handler.removeCallbacks(writeTimeout);
        writing=false;
        inFlightLength=inFlightWriteType=0;
        writeFailures++;
        BridgeLog.i(context,"BLE write rejected "+reason+" command="+currentWrite.command+
                " offset="+currentWriteOffset+" failure="+writeFailures);
        if(writeFailures>=3){failCurrentConnection("consecutive write failures");return;}
        writeRetries++;
        delayPump(writeFailures==1?80:200);
    }

    private synchronized void completeWrite(){
        if(!writing)return;
        handler.removeCallbacks(writeTimeout);
        if(writeFailures>0)BridgeLog.i(context,"BLE write recovered retries="+writeFailures);
        writeFailures=0;
        writing=false;
        currentWriteOffset+=inFlightLength;
        if(currentWriteOffset>=currentWrite.data.length){
            remember(SystemClock.elapsedRealtime());
            currentWrite=null;
            currentWriteOffset=0;
        }
        inFlightLength=inFlightWriteType=0;
        long elapsed=SystemClock.elapsedRealtime()-lastWriteStartedAt;
        delayPump(Math.max(0L, WRITE_INTERVAL_MS - elapsed));
    }

    @SuppressLint("MissingPermission")
    private void closeGatt() {
        BluetoothGatt old = gatt;
        gatt = null;
        writeCharacteristic = null;
        if (old != null) {
            try {
                old.disconnect();
            } catch (Exception ignored) {
            }
            try {
                old.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static String hex(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (byte value : data) out.append(String.format("%02X", value));
        return out.toString();
    }
}
