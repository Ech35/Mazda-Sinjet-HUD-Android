package cn.sinjet.hudbridge;

import android.content.Context;
import android.content.SharedPreferences;

final class BridgePrefs {
    static final String FILE = "bridge";
    static final String KEY_BOOT = "start_on_boot";
    static final String KEY_HUD_MAC = "hud_mac";
    static final String KEY_MANUAL_STOP = "manual_stop";

    static final String TOP="nav_top", ROUTE="nav_route", LIMIT="nav_limit",
            LONG_TURN="nav_far", LANES="nav_lane_notice", EVENTS="nav_events",
            CLOCK="ext_clock", BOTTOM="ext_bottom", ICONS="ext_icons";
    static final String[] TOP_LABELS={"下一道路","当前道路","剩余里程","剩余时间","到达时刻","时间与到达","里程与时间","转向与道路"};
    static final String[] ROUTE_LABELS={"关闭","蓝灰进度","实时路况"};
    static final String[] EXT_KEYS={CLOCK,BOTTOM,ICONS};
    private BridgePrefs() {}

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
