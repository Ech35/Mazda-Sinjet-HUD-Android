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
        if (!BridgePrefs.get(context).getBoolean(BridgePrefs.KEY_BOOT, true)) return;
        if (BridgePrefs.get(context).getBoolean(BridgePrefs.KEY_MANUAL_STOP, false)) return;
        // A package replacement can arrive before the first runtime permission grant.
        if(Build.VERSION.SDK_INT>=31 && (context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)!=android.content.pm.PackageManager.PERMISSION_GRANTED
                || context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN)!=android.content.pm.PackageManager.PERMISSION_GRANTED))return;
        if(Build.VERSION.SDK_INT<31 && context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        Intent service = new Intent(context, BridgeService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service);
            else context.startService(service);
        } catch (Exception error) {
            BridgeLog.e(context, "Cannot start bridge service after boot", error);
        }
    }
}
