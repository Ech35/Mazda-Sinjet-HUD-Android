package cn.sinjet.hudbridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

final class BridgePrefs {
    static final String FILE = "bridge";
    static final String KEY_BOOT = "start_on_boot";
    static final String KEY_HUD_MAC = "hud_mac";
    static final String KEY_MANUAL_STOP = "manual_stop";
    static final String KEY_VEHICLE_DASHBOARD = "vehicle_dashboard";
    static final String KEY_THEME_MODE = "theme_mode";
    static final String KEY_AMAP_NIGHT = "amap_night";
    static final String KEY_OVERSPEED_WARNING = "overspeed_warning_enabled";
    static final String KEY_OVERSPEED_THRESHOLD = "overspeed_threshold";

    static final int THEME_AUTO = 0;
    static final int THEME_DAY = 1;
    static final int THEME_NIGHT = 2;

    private BridgePrefs() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static boolean isServiceEnabled(Context context) {
        return !get(context).getBoolean(KEY_MANUAL_STOP, false);
    }

    static void setServiceEnabled(Context context, boolean enabled) {
        get(context).edit()
                .putBoolean(KEY_MANUAL_STOP, !enabled)
                .remove("service_enabled")
                .apply();
    }

    static int themeMode(Context context) {
        int mode = get(context).getInt(KEY_THEME_MODE, THEME_AUTO);
        return mode < THEME_AUTO || mode > THEME_NIGHT ? THEME_AUTO : mode;
    }

    static void setThemeMode(Context context, int mode) {
        int safeMode = mode < THEME_AUTO || mode > THEME_NIGHT ? THEME_AUTO : mode;
        get(context).edit().putInt(KEY_THEME_MODE, safeMode).apply();
    }

    static void recordAmapNight(Context context, boolean night) {
        get(context).edit().putBoolean(KEY_AMAP_NIGHT, night).apply();
    }

    static boolean effectiveNight(Context context) {
        int mode = themeMode(context);
        if (mode == THEME_DAY) return false;
        if (mode == THEME_NIGHT) return true;
        SharedPreferences prefs = get(context);
        if (prefs.contains(KEY_AMAP_NIGHT)) return prefs.getBoolean(KEY_AMAP_NIGHT, true);
        int uiMode = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    static boolean isOverspeedWarningEnabled(Context context) {
        return get(context).getBoolean(KEY_OVERSPEED_WARNING, true);
    }

    static int overspeedThreshold(Context context) {
        return sanitizeOverspeedThreshold(
                get(context).getInt(KEY_OVERSPEED_THRESHOLD, 0));
    }

    static void setOverspeedWarning(Context context, boolean enabled, int threshold) {
        get(context).edit()
                .putBoolean(KEY_OVERSPEED_WARNING, enabled)
                .putInt(KEY_OVERSPEED_THRESHOLD, sanitizeOverspeedThreshold(threshold))
                .apply();
    }

    static int sanitizeOverspeedThreshold(int threshold) {
        switch (threshold) {
            case 10:
            case 20:
            case 30:
            case 50:
                return threshold;
            default:
                return 0;
        }
    }
}
