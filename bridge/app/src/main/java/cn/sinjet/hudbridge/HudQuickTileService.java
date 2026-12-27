package cn.sinjet.hudbridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

/** Control-center switch for starting and stopping the bridge foreground service. */
@TargetApi(Build.VERSION_CODES.N)
public final class HudQuickTileService extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile(BridgeService.isRunning());
    }

    @Override
    public void onClick() {
        super.onClick();
        if (BridgeService.isRunning()) {
            stopBridge();
            updateTile(false);
            return;
        }
        if (!hasBluetoothPermission()) {
            Toast.makeText(this, "请先在马自达HUD中允许蓝牙权限", Toast.LENGTH_LONG).show();
            openSettings();
            updateTile(false);
            return;
        }
        startBridge();
    }

    private void startBridge() {
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, false)
                .apply();
        Intent service = new Intent(this, BridgeService.class)
                .setAction(BridgeService.ACTION_RELOAD);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            updateTile(true);
        } catch (RuntimeException error) {
            BridgePrefs.get(this).edit()
                    .putBoolean(BridgePrefs.KEY_MANUAL_STOP, true)
                    .apply();
            BridgeLog.e(this, "Cannot start bridge from quick settings tile", error);
            Toast.makeText(this, "马自达HUD后台启动失败", Toast.LENGTH_LONG).show();
            updateTile(false);
        }
    }

    private void stopBridge() {
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, true)
                .apply();
        Intent service = new Intent(this, BridgeService.class)
                .setAction(BridgeService.ACTION_STOP);
        try {
            startService(service);
        } catch (RuntimeException error) {
            stopService(new Intent(this, BridgeService.class));
            BridgeLog.e(this, "Cannot stop bridge from quick settings tile", error);
        }
    }

    private boolean hasBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                            == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                            == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private void openSettings() {
        Intent intent = new Intent(this, ConfigActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pendingIntent = PendingIntent.getActivity(
                    this,
                    2233,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            startActivityAndCollapse(pendingIntent);
        } else {
            startActivityAndCollapse(intent);
        }
    }

    private void updateTile(boolean active) {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.quick_tile_label));
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_quick_tile));
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(active
                    ? getString(R.string.quick_tile_running)
                    : getString(R.string.quick_tile_stopped));
        }
        if (Build.VERSION.SDK_INT >= 30) {
            tile.setStateDescription(active
                    ? getString(R.string.quick_tile_running)
                    : getString(R.string.quick_tile_stopped));
        }
        tile.updateTile();
    }
}
