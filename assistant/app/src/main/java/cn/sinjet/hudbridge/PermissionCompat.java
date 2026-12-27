package cn.sinjet.hudbridge;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/** Centralises the BLE/location permission policy used by every entry point. */
final class PermissionCompat {
    private PermissionCompat() {}

    static boolean hasNearbyDevices(Context context) {
        if (Build.VERSION.SDK_INT < 31) return true;
        return context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                == PackageManager.PERMISSION_GRANTED
                && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    static boolean hasFineLocation(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Keep precise location alongside Nearby devices.  AOSP no longer needs
     * location for BLE on Android 12+, but several Mazda-assistant target
     * phones/ROMs still gate scanner availability behind this permission.
     */
    static boolean hasHudScanPermissions(Context context) {
        return hasNearbyDevices(context) && hasFineLocation(context);
    }

    static List<String> missingRuntimePermissions(Context context,
                                                  boolean includeNotifications) {
        List<String> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            addIfMissing(context, out, Manifest.permission.BLUETOOTH_SCAN);
            addIfMissing(context, out, Manifest.permission.BLUETOOTH_CONNECT);
        }
        // Android 12+ requires coarse and fine to appear in the same request
        // when asking for precise location. Include coarse again if the user
        // previously chose approximate-only; requesting an already-granted
        // permission is harmless.
        if (!hasFineLocation(context)) {
            out.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            out.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (includeNotifications && Build.VERSION.SDK_INT >= 33) {
            addIfMissing(context, out, Manifest.permission.POST_NOTIFICATIONS);
        }
        return out;
    }

    static String missingHudPermissionLabel(Context context) {
        boolean nearby = hasNearbyDevices(context);
        boolean location = hasFineLocation(context);
        if (!nearby && !location) return "缺少附近设备与精确定位权限";
        if (!nearby) return "缺少附近设备/蓝牙权限";
        if (!location) return "缺少精确定位权限";
        return "权限已允许";
    }

    private static void addIfMissing(Context context, List<String> out, String permission) {
        if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            out.add(permission);
        }
    }
}
