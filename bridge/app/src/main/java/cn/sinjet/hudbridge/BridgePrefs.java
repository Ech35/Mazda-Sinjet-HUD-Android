package cn.sinjet.hudbridge;

import android.content.Context;
import android.content.SharedPreferences;

final class BridgePrefs {
    static final String FILE = "bridge";
    static final String KEY_BOOT = "start_on_boot";
    static final String KEY_HUD_MAC = "hud_mac";
    static final String KEY_MANUAL_STOP = "manual_stop";

    private BridgePrefs() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
