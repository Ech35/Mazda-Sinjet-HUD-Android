package cn.sinjet.hudbridge;

import android.app.Activity;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import java.util.List;

/**
 * Full-screen vehicle dashboard. It never binds the service: the bridge remains
 * a standalone started foreground service.
 */
public final class DashboardActivity extends Activity implements DashboardView.Actions {
    private static final int REQUEST_PERMISSIONS = 2301;

    private DashboardView home;
    private boolean resumed;
    private boolean receiverRegistered;
    private boolean permissionRequestInFlight;
    private boolean exitAfterPermission;
    private boolean dashboardSessionRequested;
    private boolean nightMode;

    private final BroadcastReceiver bridgeUpdates = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || home == null) return;
            String action = intent.getAction();
            if (BridgeService.BROADCAST_HUD_STATE.equals(action)) {
                home.setHudState(intent.getStringExtra(BridgeService.EXTRA_HUD_STATE),
                        intent.getBooleanExtra(BridgeService.EXTRA_HUD_READY, false));
            } else if (BridgeService.BROADCAST_VEHICLE.equals(action)) {
                home.setVehicleSnapshot(snapshotFrom(intent));
            } else if (BridgeService.BROADCAST_THEME.equals(action)) {
                applyTheme(intent.getBooleanExtra(BridgeService.EXTRA_THEME_NIGHT,
                        BridgePrefs.effectiveNight(DashboardActivity.this)));
            } else if (BridgeService.BROADCAST_NAVIGATION_DISPLAY.equals(action)) {
                home.setNavigationSnapshot(NavigationSnapshot.from(intent));
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        nightMode = BridgePrefs.effectiveNight(this);
        configureWindow();
        home = new DashboardView(this, this);
        home.setNightMode(nightMode);
        setContentView(home);
        home.setHudState(PermissionCompat.hasHudScanPermissions(this)
                ? "等待连接 HUD" : PermissionCompat.missingHudPermissionLabel(this), false);
        requestNeededPermissions();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        requestNeededPermissions();
    }

    @Override protected void onStart() {
        super.onStart();
        registerBridgeUpdates();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        applyTheme(BridgePrefs.effectiveNight(this));
        home.reloadDisplayPreferences();
        hideSystemUi();
        home.setActive(true);
        if (PermissionCompat.hasHudScanPermissions(this)) activateDashboardSession();
        else requestNeededPermissions();
    }

    @Override protected void onPause() {
        resumed = false;
        home.setActive(false);
        super.onPause();
    }

    @Override protected void onStop() {
        // Page-0 vehicle polling belongs only to the visible instrument page.
        // The AMap receiver, BLE transport and notification remain in the
        // independent started service.
        deactivateDashboardSession();
        unregisterBridgeUpdates();
        super.onStop();
    }

    @Override protected void onDestroy() {
        unregisterBridgeUpdates();
        super.onDestroy();
    }

    @Override public void onOpenSettings() {
        startActivity(new Intent(this, ConfigActivity.class));
    }

    @Override public void onScanNow() {
        if (!PermissionCompat.hasHudScanPermissions(this)) {
            requestNeededPermissions();
            Toast.makeText(this, PermissionCompat.missingHudPermissionLabel(this),
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (startBridge(BridgeService.ACTION_SCAN_NOW, true)) {
            home.setHudState("已请求立即扫描 HUD", false);
        }
    }

    private void activateDashboardSession() {
        if (!resumed) return;
        boolean vehicleDashboard = BridgePrefs.get(this)
                .getBoolean(BridgePrefs.KEY_VEHICLE_DASHBOARD, true);
        // Navigation listening is the app's independent core service.  The
        // vehicle-data option controls only HUD page 0 and must never prevent
        // that core from starting when the launcher/Jovi page is opened.
        String action = vehicleDashboard
                ? BridgeService.ACTION_DASHBOARD_ON : BridgeService.ACTION_RELOAD;
        if (startBridge(action, true) && vehicleDashboard) {
            dashboardSessionRequested = true;
        }
    }

    private void deactivateDashboardSession() {
        if (!dashboardSessionRequested) return;
        dashboardSessionRequested = false;
        // Do not recreate a service which was stopped from the quick tile or
        // settings merely to deliver a page-off command.
        if (!BridgeService.isRunning()) return;
        try {
            startService(new Intent(this, BridgeService.class)
                    .setAction(BridgeService.ACTION_DASHBOARD_OFF));
        } catch (RuntimeException error) {
            BridgeLog.e(this, "Cannot close vehicle dashboard session", error);
        }
    }

    /** Start while this Activity is still visible, then remove the UI task. */
    private void exitToBackground() {
        if (!PermissionCompat.hasHudScanPermissions(this)) {
            exitAfterPermission = true;
            requestNeededPermissions();
            Toast.makeText(this, "允许蓝牙与定位权限后即可转入后台", Toast.LENGTH_LONG).show();
            return;
        }
        if (!startBridge(BridgeService.ACTION_RELOAD, true)) return;
        deactivateDashboardSession();
        BridgeLog.i(this, "UI_EXIT_TO_BACKGROUND via 1.5.0 foreground-first flow");
        Toast.makeText(this, "导航桥接已转入后台运行", Toast.LENGTH_SHORT).show();
        finishAndRemoveTask();
    }

    @Override public void onBackPressed() { exitToBackground(); }

    private boolean startBridge(String action, boolean enable) {
        if (!PermissionCompat.hasHudScanPermissions(this)) return false;
        if (enable) BridgePrefs.setServiceEnabled(this, true);
        Intent service = new Intent(this, BridgeService.class).setAction(action);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            return true;
        } catch (RuntimeException error) {
            BridgeLog.e(this, "Cannot start bridge from visible dashboard action=" + action, error);
            String detail = error.getClass().getSimpleName();
            Toast.makeText(this, "后台服务启动失败：" + detail, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void requestNeededPermissions() {
        if (permissionRequestInFlight) return;
        List<String> permissions = PermissionCompat.missingRuntimePermissions(this, true);
        if (permissions.isEmpty()) return;
        permissionRequestInFlight = true;
        requestPermissions(permissions.toArray(new String[0]), REQUEST_PERMISSIONS);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                                     int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_PERMISSIONS) return;
        permissionRequestInFlight = false;
        boolean shouldExit = exitAfterPermission;
        exitAfterPermission = false;
        if (PermissionCompat.hasHudScanPermissions(this)) {
            home.setHudState("权限已允许，准备连接 HUD", false);
            if (shouldExit) exitToBackground();
            else if (resumed) {
                activateDashboardSession();
            }
        } else {
            String missing = PermissionCompat.missingHudPermissionLabel(this);
            home.setHudState(missing, false);
            Toast.makeText(this, missing, Toast.LENGTH_LONG).show();
            if (shouldExit) finishAndRemoveTask();
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerBridgeUpdates() {
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(BridgeService.BROADCAST_VEHICLE);
        filter.addAction(BridgeService.BROADCAST_HUD_STATE);
        filter.addAction(BridgeService.BROADCAST_THEME);
        filter.addAction(BridgeService.BROADCAST_NAVIGATION_DISPLAY);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(bridgeUpdates, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(bridgeUpdates, filter);
        }
        receiverRegistered = true;
    }

    private void unregisterBridgeUpdates() {
        if (!receiverRegistered) return;
        try {
            unregisterReceiver(bridgeUpdates);
        } catch (IllegalArgumentException ignored) {
        }
        receiverRegistered = false;
    }

    private static VehicleSnapshot snapshotFrom(Intent intent) {
        VehicleSnapshot.Builder out = new VehicleSnapshot.Builder();
        out.meterUpdatedAt = intent.getLongExtra(BridgeService.EXTRA_METER_AT, 0L);
        out.bodyUpdatedAt = intent.getLongExtra(BridgeService.EXTRA_BODY_AT, 0L);
        out.speedKph = intent.getIntExtra(BridgeService.EXTRA_SPEED, VehicleSnapshot.UNKNOWN);
        out.rpm = intent.getIntExtra(BridgeService.EXTRA_RPM, VehicleSnapshot.UNKNOWN);
        out.coolantCelsius = intent.getIntExtra(
                BridgeService.EXTRA_COOLANT, VehicleSnapshot.UNKNOWN);
        out.fuelPercent = intent.getIntExtra(BridgeService.EXTRA_FUEL, VehicleSnapshot.UNKNOWN);
        out.mileageKm = intent.getIntExtra(BridgeService.EXTRA_MILEAGE, VehicleSnapshot.UNKNOWN);
        out.voltageMillivolts = intent.getIntExtra(
                BridgeService.EXTRA_VOLTAGE, VehicleSnapshot.UNKNOWN);
        out.gearCode = intent.getIntExtra(BridgeService.EXTRA_GEAR_CODE, VehicleSnapshot.UNKNOWN);
        out.gearNumber = intent.getIntExtra(
                BridgeService.EXTRA_GEAR_NUMBER, VehicleSnapshot.UNKNOWN);
        out.doorMask = intent.getIntExtra(BridgeService.EXTRA_DOOR, VehicleSnapshot.UNKNOWN);
        out.handBrake = intent.getIntExtra(BridgeService.EXTRA_BRAKE, VehicleSnapshot.UNKNOWN);
        out.seatBelt = intent.getIntExtra(BridgeService.EXTRA_BELT, VehicleSnapshot.UNKNOWN);
        return out.build();
    }

    private void configureWindow() {
        Window window = getWindow();
        int barColor = nightMode ? 0xFF050507 : 0xFFE8EBEE;
        window.setStatusBarColor(barColor);
        window.setNavigationBarColor(barColor);
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUi();
    }

    private void applyTheme(boolean night) {
        nightMode = night;
        if (home != null) home.setNightMode(night);
        configureWindow();
    }

    private void hideSystemUi() {
        int flags = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        if (!nightMode) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }
}
