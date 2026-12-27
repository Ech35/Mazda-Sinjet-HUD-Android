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
    private static final long CONNECT_TIMEOUT_MS = 20_000L;
    private static final long SETUP_TIMEOUT_MS = 12_000L;
    private static final long RETRY_DELAY_MS = 5_000L;
    private static final int MAX_SCAN_ATTEMPTS = 12;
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
    private boolean scanCycleActive;
    private boolean writing;
    private LatestFrameQueue.Frame currentWrite;
    private int currentWriteOffset;
    private int inFlightLength;
    private int inFlightWriteType;
    private int payloadMtu = 20;
    private int scanAttempt;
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
        if (!scanCycleActive) return;
        connectOrScan();
    };

    BleHudClient(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
    }

    void scanFromAmap(int type, int state) {
        if (isReady() || connecting || gatt != null || scanning || retryScheduled
                || scanCycleActive) return;
        if (!active) {
            active = true;
            BridgeLog.i(context, "BLE client enabled by AMap broadcast");
        }
        beginScanCycle();
        listener.onBleState("导航触发扫描HUD");
        BridgeLog.i(context, "AMap-triggered HUD scan cycle type=" + type + " state=" + state
                + " maxAttempts=" + MAX_SCAN_ATTEMPTS);
        connectOrScan();
    }

    void scanNow() {
        if (!active) active = true;
        beginScanCycle();

        if (isReady()) {
            scanCycleActive = false;
            listener.onBleState("HUD蓝牙就绪");
            BridgeLog.i(context, "Immediate scan skipped: HUD already ready");
            return;
        }
        if (connecting || gatt != null) {
            listener.onBleState("HUD正在连接");
            BridgeLog.i(context, "Immediate scan deferred: HUD connection is in progress");
            return;
        }
        if (scanning) stopScan();
        listener.onBleState("立即扫描HUD");
        BridgeLog.i(context, "Immediate HUD scan requested");
        connectOrScan();
    }

    @SuppressLint("MissingPermission")
    void stop() {
        active = false;
        scanCycleActive = false;
        scanAttempt = 0;
        connectionGeneration++;
        handler.removeCallbacksAndMessages(null);
        retryScheduled = false;
        cancelTimeouts();
        stopScan();
        writes.clear();
        writing = false;
        currentWrite = null;
        currentWriteOffset = 0;
        inFlightLength = 0;
        inFlightWriteType = 0;
        connecting = false;
        servicesRequested = false;
        writeCharacteristic = null;
        closeGatt();
        listener.onBleState("已停止");
        BridgeLog.i(context, "BLE client stopped");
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

    private void connectOrScan() {
        if (!active || !scanCycleActive || isReady() || gatt != null || connecting || scanning) return;
        if (scanAttempt >= MAX_SCAN_ATTEMPTS) {
            finishScanCycle("attempt limit reached before scan");
            return;
        }
        scanAttempt++;
        BridgeLog.i(context, "BLE scan/connect attempt " + scanAttempt + "/" + MAX_SCAN_ATTEMPTS);
        if (!hasPermissions()) {
            listener.onBleState("缺少蓝牙/定位权限");
            scheduleRetry("missing Bluetooth/location permission");
            return;
        }
        if (adapter == null || !adapter.isEnabled()) {
            listener.onBleState("蓝牙未开启");
            scheduleRetry("Bluetooth disabled");
            return;
        }

        // The remembered address is a scan filter, never a reason to issue a
        // blind GATT connection while the HUD is powered off.
        scan();
    }

    @SuppressLint("MissingPermission")
    private void scan() {
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            listener.onBleState("无法启动BLE扫描");
            scheduleRetry("BLE scanner unavailable");
            return;
        }

        stopScan();
        scanning = true;
        String savedMac = BridgePrefs.get(context).getString(BridgePrefs.KEY_HUD_MAC, "");
        listener.onBleState(savedMac == null || savedMac.isEmpty()
                ? "扫描HUD（" + scanAttempt + "/" + MAX_SCAN_ATTEMPTS + "）"
                : "扫描已记忆HUD（" + scanAttempt + "/" + MAX_SCAN_ATTEMPTS + "）");
        BridgeLog.i(context, "BLE scan started target="
                + (savedMac == null || savedMac.isEmpty() ? "known HUD names" : savedMac)
                + " attempt=" + scanAttempt + "/" + MAX_SCAN_ATTEMPTS);
        try {
            scanner.startScan(scanCallback);
            scanTimeout = () -> {
                if (!active || !scanning) return;
                stopScan();
                listener.onBleState("未扫描到HUD，5秒后重试（"
                        + scanAttempt + "/" + MAX_SCAN_ATTEMPTS + "）");
                scheduleRetry("target HUD not advertising");
            };
            handler.postDelayed(scanTimeout, SCAN_WINDOW_MS);
        } catch (Exception error) {
            scanning = false;
            BridgeLog.e(context, "BLE scan failed", error);
            listener.onBleState("BLE扫描失败");
            scheduleRetry("BLE scan exception");
        }
    }

    @SuppressLint("MissingPermission")
    private void stopScan() {
        if (scanTimeout != null) {
            handler.removeCallbacks(scanTimeout);
            scanTimeout = null;
        }
        if (!scanning) return;
        scanning = false;
        try {
            if (scanner != null) scanner.stopScan(scanCallback);
        } catch (Exception ignored) {
        }
    }

    @SuppressLint("MissingPermission")
    private boolean isTarget(ScanResult result) {
        BluetoothDevice device = result.getDevice();
        String savedMac = BridgePrefs.get(context).getString(BridgePrefs.KEY_HUD_MAC, "");
        if (savedMac != null && !savedMac.isEmpty()) {
            return savedMac.equalsIgnoreCase(device.getAddress());
        }
        String name = device.getName();
        if (name == null && result.getScanRecord() != null) {
            name = result.getScanRecord().getDeviceName();
        }
        return HUD_NAMES.contains(name);
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            handler.post(() -> handleScanResult(result));
        }

        @Override
        public void onScanFailed(int errorCode) {
            handler.post(() -> {
                if (!active || !scanning) return;
                scanning = false;
                if (scanTimeout != null) {
                    handler.removeCallbacks(scanTimeout);
                    scanTimeout = null;
                }
                listener.onBleState("BLE扫描错误 " + errorCode);
                BridgeLog.i(context, "BLE scan callback failed code=" + errorCode);
                scheduleRetry("BLE scan callback failure " + errorCode);
            });
        }
    };

    @SuppressLint("MissingPermission")
    private void handleScanResult(ScanResult result) {
        // Queued callbacks can arrive after stopScan(); exactly one advertisement
        // is allowed to create a GATT client.
        if (!active || !scanning || connecting || isReady() || !isTarget(result)) return;

        BluetoothDevice device = result.getDevice();
        String name = device.getName();
        if (name == null && result.getScanRecord() != null) {
            name = result.getScanRecord().getDeviceName();
        }
        stopScan();
        BridgePrefs.get(context).edit().putString(BridgePrefs.KEY_HUD_MAC, device.getAddress()).apply();
        BridgeLog.i(context, "Found HUD " + name + " " + device.getAddress());
        connect(device);
    }

    @SuppressLint("MissingPermission")
    private void connect(BluetoothDevice device) {
        if (!active || connecting || isReady()) return;

        stopScan();
        closeGatt();
        connecting = true;
        servicesRequested = false;
        payloadMtu = 20;
        int generation = ++connectionGeneration;
        listener.onBleState("正在连接 " + device.getName());
        BridgeLog.i(context, "BLE connect attempt #" + generation + " " + device.getAddress());
        try {
            gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            if (gatt == null) {
                failCurrentConnection("connectGatt returned null");
                return;
            }
            connectTimeout = () -> {
                if (!active || !connecting || generation != connectionGeneration) return;
                failCurrentConnection("application connect timeout after " + CONNECT_TIMEOUT_MS + "ms");
            };
            handler.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS);
        } catch (Exception error) {
            BridgeLog.e(context, "BLE connect failed", error);
            failCurrentConnection("connectGatt exception");
        }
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
            handler.post(() -> handleServicesDiscovered(callbackGatt, status));
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt callbackGatt,
                                          BluetoothGattCharacteristic characteristic,
                                          int status) {
            handler.post(() -> {
                if (!isCurrentGatt(callbackGatt)) return;
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    BridgeLog.i(context, "BLE write failed status=" + status);
                }
                if (inFlightWriteType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                        && status == BluetoothGatt.GATT_SUCCESS) return;
                completeWrite(status == BluetoothGatt.GATT_SUCCESS);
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

            if (!callbackGatt.requestMtu(185)) requestServices(callbackGatt);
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
        if (!callbackGatt.discoverServices()) {
            failCurrentConnection("discoverServices rejected");
        }
    }

    private void handleServicesDiscovered(BluetoothGatt callbackGatt, int status) {
        if (!isCurrentGatt(callbackGatt)) return;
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
        handler.removeCallbacks(retryRunnable);
        retryScheduled = false;
        scanCycleActive = false;
        scanAttempt = 0;
        listener.onBleState("HUD蓝牙就绪");
        BridgeLog.i(context, "HUD BLE ready characteristic=" + writeCharacteristic.getUuid()
                + " payloadMtu=" + payloadMtu);
        listener.onBleReady();
    }

    private boolean isCurrentGatt(BluetoothGatt candidate) {
        return candidate != null && candidate == gatt;
    }

    private void scheduleRetry(String reason) {
        if (!active || !scanCycleActive || retryScheduled || scanning || connecting || isReady()) return;
        if (scanAttempt >= MAX_SCAN_ATTEMPTS) {
            finishScanCycle(reason);
            return;
        }
        retryScheduled = true;
        handler.removeCallbacks(retryRunnable);
        handler.postDelayed(retryRunnable, RETRY_DELAY_MS);
        BridgeLog.i(context, "BLE retry scheduled in " + RETRY_DELAY_MS + "ms nextAttempt="
                + (scanAttempt + 1) + "/" + MAX_SCAN_ATTEMPTS + " reason=" + reason);
    }

    private void beginScanCycle() {
        handler.removeCallbacks(retryRunnable);
        retryScheduled = false;
        scanAttempt = 0;
        scanCycleActive = true;
    }

    private void finishScanCycle(String reason) {
        handler.removeCallbacks(retryRunnable);
        retryScheduled = false;
        scanCycleActive = false;
        listener.onBleState("已尝试" + MAX_SCAN_ATTEMPTS + "次，等待新导航广播");
        BridgeLog.i(context, "BLE scan cycle exhausted attempts=" + scanAttempt
                + "/" + MAX_SCAN_ATTEMPTS + " reason=" + reason);
    }

    private void failCurrentConnection(String reason) {
        if (!active) return;
        BridgeLog.i(context, "BLE connection reset: " + reason);
        connectionGeneration++;
        connecting = false;
        servicesRequested = false;
        writing = false;
        writes.clear();
        currentWrite = null;
        currentWriteOffset = 0;
        inFlightLength = 0;
        inFlightWriteType = 0;
        writeCharacteristic = null;
        cancelTimeouts();
        closeGatt();
        if (scanCycleActive) {
            listener.onBleState("HUD未连接，5秒后重试（"
                    + scanAttempt + "/" + MAX_SCAN_ATTEMPTS + "）");
            scheduleRetry(reason);
        } else {
            listener.onBleState("HUD连接已断开，等待新导航广播");
        }
    }

    private void cancelTimeouts() {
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

    @SuppressLint("MissingPermission")
    private synchronized void writeNext() {
        if (writing || !isReady()) return;
        if (currentWrite == null) {
            currentWrite = writes.poll();
            currentWriteOffset = 0;
        }
        if (currentWrite == null) return;
        int length = Math.min(payloadMtu, currentWrite.data.length - currentWriteOffset);
        byte[] data = Arrays.copyOfRange(
                currentWrite.data, currentWriteOffset, currentWriteOffset + length);
        int properties = writeCharacteristic.getProperties();
        int writeType = (properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        boolean accepted;
        try {
            writing = true;
            inFlightLength = length;
            inFlightWriteType = writeType;
            lastWriteStartedAt = SystemClock.elapsedRealtime();
            if (Build.VERSION.SDK_INT >= 33) {
                accepted = gatt.writeCharacteristic(writeCharacteristic, data, writeType)
                        == BluetoothStatusCodes.SUCCESS;
            } else {
                writeCharacteristic.setWriteType(writeType);
                writeCharacteristic.setValue(data);
                accepted = gatt.writeCharacteristic(writeCharacteristic);
            }
        } catch (Exception error) {
            accepted = false;
            BridgeLog.e(context, "BLE write exception", error);
        }
        if (!accepted) {
            writing = false;
            BridgeLog.i(context, "BLE stack rejected write; dropping current frame command=0x"
                    + Integer.toHexString(currentWrite.command));
            currentWrite = null;
            currentWriteOffset = 0;
            inFlightLength = 0;
            inFlightWriteType = 0;
            scheduleNextWrite();
        } else if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
            handler.postDelayed(() -> completeWrite(true), WRITE_INTERVAL_MS);
        }
    }

    private synchronized void completeWrite(boolean success) {
        if (!writing) return;
        writing = false;
        if (currentWrite != null && success) {
            currentWriteOffset += inFlightLength;
            if (currentWriteOffset >= currentWrite.data.length) {
                currentWrite = null;
                currentWriteOffset = 0;
            }
        } else {
            currentWrite = null;
            currentWriteOffset = 0;
        }
        inFlightLength = 0;
        inFlightWriteType = 0;
        scheduleNextWrite();
    }

    private void scheduleNextWrite() {
        long elapsed = SystemClock.elapsedRealtime() - lastWriteStartedAt;
        handler.postDelayed(this::writeNext, Math.max(0L, WRITE_INTERVAL_MS - elapsed));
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
