package cn.sinjet.hudbridge;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/** Keeps the HUD page-0 car-data channel active only while the dashboard requests it. */
final class VehicleDataController {
    interface Listener { void onVehicleSnapshot(VehicleSnapshot snapshot); }

    private static final int MAX_INIT_ATTEMPTS = 12;
    private static final int MAX_PAGE_ATTEMPTS = 12;
    private static final long PAGE_RETRY_MS = 1_000L;

    private final Context context;
    private final BleHudClient transport;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final VehicleTelemetryParser parser = new VehicleTelemetryParser();

    private VehicleSnapshot snapshot = VehicleSnapshot.empty();
    private boolean active;
    private boolean transportReady;
    private boolean initialized;
    private boolean meterReceived;
    private int initAttempts;
    private int pageAttempts;

    private final Runnable initTask = new Runnable() {
        @Override public void run() {
            if (!active || !transportReady || initialized) return;
            if (initAttempts++ >= MAX_INIT_ATTEMPTS) {
                BridgeLog.i(context, "HUD vehicle channel init timed out");
                return;
            }
            transport.send(VehicleProtocol.init());
            handler.postDelayed(this, 1_000L);
        }
    };

    private final Runnable heartbeatTask = new Runnable() {
        @Override public void run() {
            if (!active || !transportReady || !initialized) return;
            transport.send(VehicleProtocol.heartbeat());
            handler.postDelayed(this, 3_000L);
        }
    };

    /**
     * The original assistant selects page 0 when its meter page is entered.  A
     * single page command sent immediately after connect-ECU can be ignored
     * while the MCU/ECU side is still changing state, so retry it only until
     * the first page-0 meter frame arrives.
     */
    private final Runnable pageTask = new Runnable() {
        @Override public void run() {
            if (!active || !transportReady || !initialized || meterReceived) return;
            if (pageAttempts++ >= MAX_PAGE_ATTEMPTS) {
                BridgeLog.i(context, "HUD vehicle page 0 timed out without meter data");
                return;
            }
            transport.send(VehicleProtocol.appPage(0));
            handler.postDelayed(this, PAGE_RETRY_MS);
        }
    };

    VehicleDataController(Context context, BleHudClient transport, Listener listener) {
        this.context = context.getApplicationContext();
        this.transport = transport;
        this.listener = listener;
    }

    void setActive(boolean value) {
        if (active == value) return;
        active = value;
        cancelTasks();
        if (value) {
            snapshot = VehicleSnapshot.empty();
            parser.reset();
            listener.onVehicleSnapshot(snapshot);
            if (transportReady) beginSession();
        } else {
            if (transportReady && initialized) transport.send(VehicleProtocol.appPage(4));
            initialized = false;
            meterReceived = false;
            initAttempts = 0;
            pageAttempts = 0;
        }
    }

    boolean isActive() { return active; }

    void onTransportReady() {
        transportReady = true;
        if (active) beginSession();
    }

    void onTransportLost() {
        transportReady = false;
        initialized = false;
        meterReceived = false;
        initAttempts = 0;
        pageAttempts = 0;
        cancelTasks();
    }

    void onPayload(byte[] payload) {
        if (!active || payload == null || payload.length < 2 || (payload[0] & 0xFF) != 0x03) return;
        int command = payload[1] & 0xFF;
        if (command == 0x00 && payload.length > 2 && payload[2] == 0x01) {
            if (!initialized) finishInitialization();
            return;
        }
        if (command == 0x10) {
            if (!initialized) adoptLiveSession();
            if (!meterReceived) {
                meterReceived = true;
                handler.removeCallbacks(pageTask);
                BridgeLog.i(context, "HUD vehicle page 0 meter data received");
            }
        }
        VehicleSnapshot updated = parser.parse(payload, snapshot);
        if (updated != snapshot) {
            snapshot = updated;
            listener.onVehicleSnapshot(updated);
        }
    }

    VehicleSnapshot getSnapshot() { return snapshot; }

    private void beginSession() {
        initialized = false;
        meterReceived = false;
        initAttempts = 0;
        pageAttempts = 0;
        handler.removeCallbacks(initTask);
        initTask.run();
    }

    private void finishInitialization() {
        initialized = true;
        meterReceived = false;
        pageAttempts = 0;
        handler.removeCallbacks(initTask);
        transport.send(VehicleProtocol.connectEcu());
        handler.removeCallbacks(pageTask);
        handler.postDelayed(pageTask, 250L);
        BridgeLog.i(context, "HUD vehicle channel initialized; connect ECU sent, page 0 pending");
        handler.post(heartbeatTask);
    }

    private void adoptLiveSession() {
        initialized = true;
        handler.removeCallbacks(initTask);
        BridgeLog.i(context, "HUD vehicle telemetry arrived before init ACK; session accepted");
        handler.removeCallbacks(heartbeatTask);
        handler.post(heartbeatTask);
    }

    private void cancelTasks() {
        handler.removeCallbacks(initTask);
        handler.removeCallbacks(heartbeatTask);
        handler.removeCallbacks(pageTask);
    }
}
