package cn.sinjet.hudbridge;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.PendingIntent;
import android.content.Intent;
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
        BridgeLog.i(this, "TILE_CLICK actual=" + BridgeService.isRunning()
                + " desired=" + BridgePrefs.isServiceEnabled(this));
        if (BridgeService.isRunning()) {
            stopBridge();
            updateTile(false);
            return;
        }
        if (!PermissionCompat.hasHudScanPermissions(this)) {
            Toast.makeText(this, PermissionCompat.missingHudPermissionLabel(this),
                    Toast.LENGTH_LONG).show();
            openSettings();
            updateTile(false);
            return;
        }
        startBridge();
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private void startBridge() {
        BridgePrefs.setServiceEnabled(this, true);
        Intent service = new Intent(this, BridgeService.class)
                .setAction(BridgeService.ACTION_RELOAD);
        try {
            // Keep the proven bridge-1.5.0 path: a quick-settings click is an
            // explicit user action and may start the connected-device FGS.
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            updateTile(true);
        } catch (RuntimeException error) {
            BridgePrefs.setServiceEnabled(this, false);
            BridgeLog.e(this, "Cannot start bridge from quick settings tile", error);
            Toast.makeText(this,
                    "系统限制了后台启动，请在已打开的页面中重试："
                            + error.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
            updateTile(false);
            openSettings();
        }
    }

    private void stopBridge() {
        BridgePrefs.setServiceEnabled(this, false);
        Intent service = new Intent(this, BridgeService.class)
                .setAction(BridgeService.ACTION_STOP);
        try {
            if (BridgeService.isRunning()) startService(service);
            else stopService(new Intent(this, BridgeService.class));
        } catch (RuntimeException error) {
            stopService(new Intent(this, BridgeService.class));
            BridgeLog.e(this, "Cannot stop bridge from quick settings tile", error);
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private void openSettings() {
        Intent intent = new Intent(this, DashboardActivity.class)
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
            tile.setSubtitle("");
        }
        if (Build.VERSION.SDK_INT >= 30) {
            tile.setStateDescription("");
        }
        tile.updateTile();
    }
}
