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

public final class BridgeService extends Service implements
        BleHudClient.Listener, AmapAutoReceiver.StateListener {

    static final String ACTION_RELOAD = "cn.sinjet.hudbridge.RELOAD";
    static final String ACTION_STOP = "cn.sinjet.hudbridge.STOP";
    static final String ACTION_SCAN_NOW = "cn.sinjet.hudbridge.SCAN_NOW";
    private static final String CHANNEL_ID = "hud_bridge_service";
    private static final int NOTIFICATION_ID = 2109;
    private static volatile boolean running;
    private BleHudClient ble;
    private HudProtocol hud;
    private AmapAutoReceiver amap;
    private boolean navigating;
    private String bleState = "等待导航广播";
    private String amapState = "等待高德车机版导航";
    private String lastGuidance = "";

    @Override
    public void onCreate() {
        super.onCreate();
        running = !BridgePrefs.get(this).getBoolean(BridgePrefs.KEY_MANUAL_STOP, false);
        requestTileRefresh();
        createNotificationChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
        ble = new BleHudClient(this, this);
        hud = new HudProtocol(ble);
        amap = new AmapAutoReceiver(this, hud, this);
        amap.start();
        BridgeLog.i(this, "Bridge service created; waiting for valid AMap broadcast");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopManually(startId);
            return START_NOT_STICKY;
        }
        if (BridgePrefs.get(this).getBoolean(BridgePrefs.KEY_MANUAL_STOP, false)) {
            BridgeLog.i(this, "Manual stop is active; ignoring service restart");
            removeForegroundNotification();
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        running = true;
        requestTileRefresh();
        if (ACTION_RELOAD.equals(action)) updateNotification();
        if (ACTION_SCAN_NOW.equals(action)) ble.scanNow();
        return START_STICKY;
    }

    private void stopManually(int startId) {
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, true)
                .apply();
        running = false;
        requestTileRefresh();
        BridgeLog.i(this, "Bridge service stopped manually");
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
        if (amap != null) amap.stop();
        if (ble != null) ble.stop();
        removeForegroundNotification();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    static boolean isRunning() {
        return running;
    }

    private void requestTileRefresh() {
        if (Build.VERSION.SDK_INT < 24) return;
        try {
            TileService.requestListeningState(
                    this,
                    new ComponentName(this, HudQuickTileService.class));
        } catch (RuntimeException error) {
            BridgeLog.e(this, "Cannot refresh quick settings tile", error);
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        BridgeLog.i(this, "Settings task removed; foreground bridge remains active");
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onBleState(String state) {
        bleState = state;
        updateNotification();
    }

    @Override public void onBleReady() {
        hud.navigationRunning(navigating);
        amap.onTransportReady();
        updateNotification();
    }

    @Override public void onAmapScanTrigger(int type, int state) {
        amapState = type == 10019
                ? "高德导航状态 " + state
                : type == 13012 ? "已收到高德车道数据" : "已收到高德诱导数据";
        ble.scanFromAmap(type, state);
        updateNotification();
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

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.service_channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.service_channel_description));
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent settingsIntent = new Intent(this, ConfigActivity.class);
        PendingIntent settings = PendingIntent.getActivity(
                this, 1, settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stopIntent = new Intent(this, BridgeService.class).setAction(ACTION_STOP);
        PendingIntent stop = PendingIntent.getService(
                this, 2, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent scanIntent = new Intent(this, BridgeService.class).setAction(ACTION_SCAN_NOW);
        PendingIntent scanNow = PendingIntent.getService(
                this, 3, scanIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String title;
        String text;
        if ("HUD蓝牙就绪".equals(bleState)) {
            if (navigating) {
                title = "马自达HUD · 导航投送中";
                text = lastGuidance.isEmpty() ? "HUD 已连接 · 等待诱导数据" : lastGuidance;
            } else {
                title = "马自达HUD · HUD 已连接";
                text = amapState;
            }
        } else {
            title = "马自达HUD · " + notificationState(bleState);
            text = bleState + " · 有效导航广播触发扫描";
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return builder
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF1D5FA7)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(settings)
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
        if ("等待导航广播".equals(state)) return "等待导航";
        if (state.contains("等待新导航广播")) return "等待导航";
        if (state.contains("缺少") || state.contains("未开启")
                || state.contains("失败") || state.contains("错误") || state.contains("无法")) {
            return "需要处理";
        }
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
            if (meters >= 0) {
                distance = meters < 1000
                        ? meters + " m"
                        : String.format(java.util.Locale.CHINA, "%.1f km", meters / 1000.0);
            }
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
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
    }

    private void removeForegroundNotification() {
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        NotificationManager manager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
    }
}
