package cn.sinjet.hudbridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        if (!BridgePrefs.get(context).getBoolean(BridgePrefs.KEY_BOOT, false)) return;
        if (!BridgePrefs.isServiceEnabled(context)) return;
        if (!PermissionCompat.hasHudScanPermissions(context)) {
            BridgeLog.i(context, "Boot start skipped: "
                    + PermissionCompat.missingHudPermissionLabel(context));
            return;
        }
        Intent service = new Intent(context, BridgeService.class)
                .setAction(BridgeService.ACTION_RELOAD);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service);
            else context.startService(service);
        } catch (Exception error) {
            BridgeLog.e(context, "Cannot start bridge service after boot", error);
        }
    }
}
