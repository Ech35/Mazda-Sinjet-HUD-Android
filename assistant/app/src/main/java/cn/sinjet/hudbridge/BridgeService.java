package cn.sinjet.hudbridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.service.quicksettings.TileService;

/** Independent foreground bridge using the proven 1.5.0 service lifecycle. */
public final class BridgeService extends Service implements
        BleHudClient.Listener, AmapAutoReceiver.StateListener, VehicleDataController.Listener {

    static final String ACTION_RELOAD = "com.apple.android.music.RELOAD";
    static final String ACTION_STOP = "com.apple.android.music.STOP";
    static final String ACTION_SCAN_NOW = "com.apple.android.music.SCAN_NOW";
    static final String ACTION_DASHBOARD_ON = "com.apple.android.music.DASHBOARD_ON";
    static final String ACTION_DASHBOARD_OFF = "com.apple.android.music.DASHBOARD_OFF";

    static final String BROADCAST_VEHICLE = "com.apple.android.music.VEHICLE_SNAPSHOT";
    static final String BROADCAST_HUD_STATE = "com.apple.android.music.HUD_STATE";
    static final String BROADCAST_THEME = "com.apple.android.music.DASHBOARD_THEME";
    static final String BROADCAST_NAVIGATION_DISPLAY =
            "com.apple.android.music.NAVIGATION_DISPLAY";
    static final String EXTRA_HUD_STATE = "hud_state";
    static final String EXTRA_HUD_READY = "hud_ready";
    static final String EXTRA_THEME_NIGHT = "theme_night";
    static final String EXTRA_SPEED = "speed";
    static final String EXTRA_RPM = "rpm";
    static final String EXTRA_COOLANT = "coolant";
    static final String EXTRA_FUEL = "fuel";
    static final String EXTRA_MILEAGE = "mileage";
    static final String EXTRA_VOLTAGE = "voltage";
    static final String EXTRA_GEAR_CODE = "gear_code";
    static final String EXTRA_GEAR_NUMBER = "gear_number";
    static final String EXTRA_DOOR = "door";
    static final String EXTRA_BRAKE = "brake";
    static final String EXTRA_BELT = "belt";
    static final String EXTRA_METER_AT = "meter_at";
    static final String EXTRA_BODY_AT = "body_at";

    private static final String CHANNEL_ID = "hud_bridge_service";
    private static final int NOTIFICATION_ID = 2109;
    private static volatile boolean running;

    private BleHudClient ble;
    private HudProtocol hud;
    private AmapAutoReceiver amap;
    private VehicleDataController vehicleData;
    private boolean startupReady;
    private boolean dashboardActive;
    private boolean navigating;
    private String bleState = "等待导航广播";
    private String amapState = "等待高德车机版导航";
    private String lastGuidance = "";
    private NavigationSnapshot navigationDisplay = NavigationSnapshot.idle();

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        if (!PermissionCompat.hasHudScanPermissions(this)) {
            BridgeLog.i(this, "Bridge creation rejected: "
                    + PermissionCompat.missingHudPermissionLabel(this));
            running = false;
            requestTileRefresh();
            stopSelf();
            return;
        }
        try {
            // As in bridge 1.5.0, foreground promotion happens before BLE and
            // navigation objects are created. No Activity binding owns us.
            startForeground(NOTIFICATION_ID, buildNotification());
            running = true;
            requestTileRefresh();
        } catch (RuntimeException error) {
            BridgeLog.e(this, "Cannot enter connected-device foreground mode", error);
            running = false;
            requestTileRefresh();
            stopSelf();
            return;
        }
        try {
            ble = new BleHudClient(this, this);
            hud = new HudProtocol(ble);
            vehicleData = new VehicleDataController(this, ble, this);
            amap = new AmapAutoReceiver(this, hud, this);
            amap.start();
            startupReady = true;
            broadcastThemeState();
        } catch (RuntimeException error) {
            BridgeLog.e(this, "Cannot initialize bridge components", error);
            running = false;
            requestTileRefresh();
            if (amap != null) amap.stop();
            if (ble != null) ble.stop();
            removeForegroundNotification();
            stopSelf();
            return;
        }
        BridgeLog.i(this, "Bridge service created in 1.5.0 lifecycle; waiting for AMap");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        BridgeLog.i(this, "SERVICE_START action=" + action + " ready=" + startupReady);
        if (!startupReady) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            stopManually(startId);
            return START_NOT_STICKY;
        }
        if (ACTION_RELOAD.equals(action) || ACTION_SCAN_NOW.equals(action)
                || ACTION_DASHBOARD_ON.equals(action)) {
            BridgePrefs.setServiceEnabled(this, true);
        }
        if (!BridgePrefs.isServiceEnabled(this)) {
            BridgeLog.i(this, "Manual stop is active; ignoring service restart");
            removeForegroundNotification();
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        running = true;
        requestTileRefresh();
        if (ACTION_RELOAD.equals(action)) {
            if (amap != null && BridgePrefs.themeMode(this) == BridgePrefs.THEME_AUTO) {
                amap.requestDayNightState();
            }
            broadcastThemeState();
            updateNotification();
        }
        if (ACTION_SCAN_NOW.equals(action)) ble.scanNow();
        if (ACTION_DASHBOARD_ON.equals(action)) setDashboardActive(true);
        if (ACTION_DASHBOARD_OFF.equals(action)) setDashboardActive(false);
        return START_STICKY;
    }

    private void setDashboardActive(boolean value) {
        if (dashboardActive == value) {
            if (value) {
                broadcastHudState();
                broadcastThemeState();
                broadcastNavigationDisplay();
                if (vehicleData != null) onVehicleSnapshot(vehicleData.getSnapshot());
            }
            return;
        }
        dashboardActive = value;
        vehicleData.setActive(value);
        ble.setDashboardActive(value);
        BridgeLog.i(this, "DASHBOARD_ACTIVE=" + value);
        broadcastHudState();
        broadcastThemeState();
        if (value) {
            broadcastNavigationDisplay();
        }
        updateNotification();
    }

    private void stopManually(int startId) {
        BridgePrefs.setServiceEnabled(this, false);
        running = false;
        requestTileRefresh();
        BridgeLog.i(this, "Bridge service stopped manually");
        dashboardActive = false;
        if (vehicleData != null) {
            vehicleData.setActive(false);
            vehicleData.onTransportLost();
        }
        if (amap != null) amap.stop();
        if (ble != null) {
            if (ble.isReady() && hud != null) hud.clearNavigation();
            ble.stop();
        }
        navigating = false;
        removeForegroundNotification();
        stopSelf(startId);
    }

    @Override
    public void onDestroy() {
        running = false;
        requestTileRefresh();
        if (vehicleData != null) {
            vehicleData.setActive(false);
            vehicleData.onTransportLost();
        }
        if (amap != null) amap.stop();
        if (ble != null) ble.stop();
        removeForegroundNotification();
        BridgeLog.i(this, "Bridge service destroyed");
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    static boolean isRunning() { return running; }

    private void requestTileRefresh() {
        if (Build.VERSION.SDK_INT < 24) return;
        try {
            TileService.requestListeningState(
                    this, new ComponentName(this, HudQuickTileService.class));
        } catch (RuntimeException error) {
            BridgeLog.e(this, "Cannot refresh quick settings tile", error);
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        BridgeLog.i(this, "UI task removed; independent foreground bridge remains active");
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onBleState(String state) {
        bleState = state;
        broadcastHudState();
        updateNotification();
    }

    @Override public void onBleReady() {
        if (vehicleData != null) vehicleData.onTransportReady();
        hud.navigationRunning(navigating);
        amap.onTransportReady();
        broadcastHudState();
        updateNotification();
    }

    @Override public void onBleDisconnected() {
        if (vehicleData != null) vehicleData.onTransportLost();
        broadcastHudState();
    }

    @Override public void onHudPayload(byte[] payload) {
        if (vehicleData != null) vehicleData.onPayload(payload);
    }

    @Override public void onVehicleSnapshot(VehicleSnapshot snapshot) {
        Intent out = new Intent(BROADCAST_VEHICLE).setPackage(getPackageName());
        out.putExtra(EXTRA_METER_AT, snapshot.meterUpdatedAt);
        out.putExtra(EXTRA_BODY_AT, snapshot.bodyUpdatedAt);
        out.putExtra(EXTRA_SPEED, snapshot.speedKph);
        out.putExtra(EXTRA_RPM, snapshot.rpm);
        out.putExtra(EXTRA_COOLANT, snapshot.coolantCelsius);
        out.putExtra(EXTRA_FUEL, snapshot.fuelPercent);
        out.putExtra(EXTRA_MILEAGE, snapshot.mileageKm);
        out.putExtra(EXTRA_VOLTAGE, snapshot.voltageMillivolts);
        out.putExtra(EXTRA_GEAR_CODE, snapshot.gearCode);
        out.putExtra(EXTRA_GEAR_NUMBER, snapshot.gearNumber);
        out.putExtra(EXTRA_DOOR, snapshot.doorMask);
        out.putExtra(EXTRA_BRAKE, snapshot.handBrake);
        out.putExtra(EXTRA_BELT, snapshot.seatBelt);
        sendBroadcast(out);
    }

    private void broadcastHudState() {
        Intent out = new Intent(BROADCAST_HUD_STATE).setPackage(getPackageName());
        out.putExtra(EXTRA_HUD_STATE, bleState);
        out.putExtra(EXTRA_HUD_READY, ble != null && ble.isReady());
        sendBroadcast(out);
    }

    private void broadcastThemeState() {
        Intent out = new Intent(BROADCAST_THEME).setPackage(getPackageName());
        out.putExtra(EXTRA_THEME_NIGHT, BridgePrefs.effectiveNight(this));
        sendBroadcast(out);
    }

    private void broadcastNavigationDisplay() {
        if (!dashboardActive) return;
        Intent out = new Intent(BROADCAST_NAVIGATION_DISPLAY).setPackage(getPackageName());
        navigationDisplay.putInto(out);
        sendBroadcast(out);
    }

    @Override public void onAmapScanTrigger(int type, int state) {
        amapState = type == 10019
                ? "高德导航状态 " + state
                : type == 13012 ? "已收到高德车道数据" : "已收到高德诱导数据";
        ble.scanFromAmap(type, state);
        updateNotification();
    }

    @Override public void onAmapDayNight(boolean night) {
        BridgePrefs.recordAmapNight(this, night);
        BridgeLog.i(this, "AMap day/night state=" + (night ? "night" : "day")
                + " mode=" + BridgePrefs.themeMode(this));
        broadcastThemeState();
    }

    @Override public void onNavigationState(boolean value) {
        navigating = value;
        if (!value) {
            lastGuidance = "";
            amapState = "等待高德车机版导航";
        }
        updateNotification();
    }

    @Override public void onNavigationMessage(String summary) {
        String guidance = compactGuidance(summary);
        if (!guidance.isEmpty()) lastGuidance = guidance;
        BridgeLog.i(this, "AMap: " + summary);
        updateNotification();
    }

    @Override public void onNavigationDisplay(NavigationSnapshot snapshot) {
        navigationDisplay = snapshot == null ? NavigationSnapshot.idle() : snapshot.copy();
        broadcastNavigationDisplay();
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, getString(R.string.service_channel), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.service_channel_description));
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        PendingIntent dashboard = PendingIntent.getActivity(
                this, 1, new Intent(this, DashboardActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent settings = PendingIntent.getActivity(
                this, 4, new Intent(this, ConfigActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(
                this, 2, new Intent(this, BridgeService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent scanNow = PendingIntent.getService(
                this, 3, new Intent(this, BridgeService.class).setAction(ACTION_SCAN_NOW),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title;
        String text;
        if (dashboardActive && "HUD蓝牙就绪".equals(bleState)) {
            title = "马自达助手 · 汽车仪表";
            text = "HUD 已连接 · 正在读取车辆数据";
        } else if ("HUD蓝牙就绪".equals(bleState)) {
            if (navigating) {
                title = "马自达助手 · 导航投送中";
                text = lastGuidance.isEmpty() ? "HUD 已连接 · 等待诱导数据" : lastGuidance;
            } else {
                title = "马自达助手 · HUD 已连接";
                text = amapState;
            }
        } else {
            title = "马自达助手 · " + notificationState(bleState);
            text = bleState + " · 有效导航广播触发扫描";
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        return builder.setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF9B1026)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(dashboard)
                .addAction(new Notification.Action.Builder(0, "设置", settings).build())
                .addAction(new Notification.Action.Builder(0, "结束", stop).build())
                .addAction(new Notification.Action.Builder(0, "立即扫描", scanNow).build())
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setShowWhen(false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private static String notificationState(String state) {
        if (state == null || state.isEmpty()) return "准备中";
        if ("等待导航广播".equals(state) || state.contains("等待新导航广播")) return "等待导航";
        if (state.contains("缺少") || state.contains("未开启") || state.contains("失败")
                || state.contains("错误") || state.contains("无法")) return "需要处理";
        if (state.startsWith("扫描")) return "正在扫描 HUD";
        if (state.startsWith("正在连接") || state.startsWith("已连接")) return "正在连接 HUD";
        if (state.contains("重试") || state.startsWith("未扫描到")) return "等待重试";
        return state;
    }

    private static String compactGuidance(String summary) {
        if (summary == null || !summary.startsWith("下一道路=")) return "";
        String road = between(summary, "下一道路=", " 转向=");
        String distanceText = between(summary, " 距离=", " 摄像头=");
        String distance = "";
        try {
            int meters = Integer.parseInt(distanceText);
            if (meters >= 0) distance = meters < 1000 ? meters + " m"
                    : String.format(java.util.Locale.CHINA, "%.1f km", meters / 1000.0);
        } catch (NumberFormatException ignored) {
        }
        if (!road.isEmpty() && !distance.isEmpty()) return "下一道路：" + road + " · " + distance;
        if (!road.isEmpty()) return "下一道路：" + road;
        return distance.isEmpty() ? "导航数据传输中" : "距转向 " + distance;
    }

    private static String between(String value, String start, String end) {
        int from = value.indexOf(start);
        if (from < 0) return "";
        from += start.length();
        int to = value.indexOf(end, from);
        return (to < 0 ? value.substring(from) : value.substring(from, to)).trim();
    }

    private void updateNotification() {
        if (!startupReady) return;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
    }

    private void removeForegroundNotification() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
    }
}
