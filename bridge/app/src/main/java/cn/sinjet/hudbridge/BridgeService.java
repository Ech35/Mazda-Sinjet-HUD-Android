package cn.sinjet.hudbridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.service.quicksettings.TileService;

public final class BridgeService extends Service implements
        BleHudClient.Listener, AmapAutoReceiver.StateListener {

    static final String ACTION_RELOAD = "cn.sinjet.hudbridge.RELOAD";
    static final String ACTION_STOP = "cn.sinjet.hudbridge.STOP";
    static final String ACTION_RECONNECT="cn.sinjet.hudbridge.RECONNECT";
    static final String ACTION_FORGET="cn.sinjet.hudbridge.FORGET";
    private final BroadcastReceiver bluetooth=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(stopping || !BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction()))return;
            int state=intent.getIntExtra(BluetoothAdapter.EXTRA_STATE,-1);
            if(state==BluetoothAdapter.STATE_ON || state==BluetoothAdapter.STATE_OFF)
                ble.adapterChanged(state==BluetoothAdapter.STATE_ON);
        }
    };
    static final String ACTION_SCAN_NOW = "cn.sinjet.hudbridge.SCAN_NOW";
    private static final String CHANNEL_ID = "hud_bridge_service";
    private static final int NOTIFICATION_ID = 2109;
    private static volatile boolean running;
    static volatile String routeSummary="等待全程数据", linkSummary="等待高德导航";
    private static volatile int infoCount,trafficCount,laneCount,updateCount;
    static void recordBroadcast(int type){
        switch(type){
            case 10001:infoCount++;break;
            case 13011:trafficCount++;break;
            case 13012:laneCount++;break;
            case 12103:updateCount++;break;
            default:break;
        }
    }
    static String snapshot(){
        return "马自达 HUD 2.0.2a · 本次服务\n"+(running?linkSummary:"后台已停止")+"\n"+routeSummary+
                "\n导航 10001   "+infoCount+"\n路况 13011   "+trafficCount+
                "\n车道 13012   "+laneCount+"\n重算 12103   "+updateCount;
    }
    private boolean stopping;
    private BleHudClient ble;
    private HudProtocol hud;
    private AmapAutoReceiver amap;
    private boolean navigating;
    private String bleState = "等待高德导航";
    private String amapState = "等待高德车机版导航";
    private String lastGuidance = "";

    @Override
    public void onCreate() {
        super.onCreate();
        running = !BridgePrefs.get(this).getBoolean(BridgePrefs.KEY_MANUAL_STOP, false);
        requestTileRefresh();
        createNotificationChannel();
        try{
            startForeground(NOTIFICATION_ID,buildNotification());
        }catch(SecurityException e){
            running=false;
            BridgeLog.e(this,"Cannot start foreground bridge; check nearby device permission",e);
            stopSelf();
            return;
        }
        linkSummary=bleState;
        routeSummary="等待全程数据";
        infoCount=trafficCount=laneCount=updateCount=0;
        ble = new BleHudClient(this, this);
        hud = new HudProtocol(ble);
        amap = new AmapAutoReceiver(this, hud, this);
        amap.start();
        IntentFilter filter=new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(bluetooth,filter,Context.RECEIVER_EXPORTED);
        else registerReceiver(bluetooth,filter);
        BridgeLog.i(this,"Bridge service created 2.0.2a");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if(ble==null){stopSelf(startId);return START_NOT_STICKY;}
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
        if(stopping){
            stopping=false;
            ble.cancelDrain();
            amap.start();
        }
        running = true;
        requestTileRefresh();
        if (ACTION_RELOAD.equals(action)) {amap.reload();updateNotification();}
        if(ACTION_FORGET.equals(action)){ble.forget();amap.reload();}
        else if(ACTION_SCAN_NOW.equals(action))ble.scanNow();
        else if(ACTION_RECONNECT.equals(action))ble.reconnect();
        else ble.start();
        return START_STICKY;
    }

    private void stopManually(int startId) {
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, true)
                .apply();
        running = false;
        requestTileRefresh();
        BridgeLog.i(this, "Bridge service stopped manually");
        stopping=true;
        amap.endSession();
        amap.stop();
        navigating=false;
        // Allow the queued clears to reach GATT, including navigation stop.
        ble.drainThen(()->{
            if(!stopping)return;
            ble.stop();
            removeForegroundNotification();
            stopSelf(startId);
        });
    }

    @Override
    public void onDestroy() {
        running = false;
        stopping=false;
        refreshHandler.removeCallbacksAndMessages(null);
        requestTileRefresh();
        if (amap != null) amap.stop();
        if(ble!=null)unregisterReceiver(bluetooth);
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
        linkSummary=bleState=state;
        if(!ble.isReady() && amap!=null)amap.onTransportLost();
        updateNotification();
    }

    @Override public void onBleReady() {
        hud.navigationRunning(navigating);
        amap.onTransportReady();
        updateNotification();
    }

    @Override public void onGuidanceSample(){
        ble.noteGuidance();
    }

    @Override public void onNavigationState(boolean value) {
        navigating = value;
        ble.setGuidanceActive(value);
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
            text = bleState;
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

    private final android.os.Handler refreshHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean refreshPending;
    private void updateNotification() {
        if(!running || refreshPending)return;
        // A navigation update can change three fields synchronously. Publish once.
        refreshPending=true;
        refreshHandler.postDelayed(this::publishNotification,200);
    }

    private void publishNotification() {
        refreshPending=false;
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (running && manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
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
