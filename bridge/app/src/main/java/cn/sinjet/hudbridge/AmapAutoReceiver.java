package cn.sinjet.hudbridge;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

final class AmapAutoReceiver extends BroadcastReceiver {
    static final String ACTION_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND";
    static final String ACTION_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV";

    interface StateListener {
        void onAmapScanTrigger(int type, int state);
        void onNavigationState(boolean navigating);
        void onNavigationMessage(String summary);
    }

    private final Context context;
    private final HudProtocol hud;
    private final StateListener listener;
    private boolean registered;
    private boolean navigating;
    private int lastDistance = -1;
    private int lastIcon = -1;
    private int turnPacketsWithoutState;
    private int lastLimit = -1;
    private String lastRoad = "";
    private String lastLaneDiagnostic = "";

    AmapAutoReceiver(Context context, HudProtocol hud, StateListener listener) {
        this.context = context.getApplicationContext();
        this.hud = hud;
        this.listener = listener;
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    void start() {
        if (registered) return;
        IntentFilter filter = new IntentFilter(ACTION_SEND);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(this, filter);
        }
        registered = true;
        BridgeLog.i(context, "AMap Auto receiver registered in passive mode");
    }

    void stop() {
        if (!registered) return;
        try {
            context.unregisterReceiver(this);
        } catch (IllegalArgumentException ignored) {
        }
        registered = false;
        navigating = false;
        lastDistance = -1;
        lastIcon = -1;
        lastLimit = -1;
        lastRoad = "";
        lastLaneDiagnostic = "";
        turnPacketsWithoutState = 0;
        listener.onNavigationState(false);
        BridgeLog.i(context, "AMap Auto receiver unregistered");
    }

    private void requestCurrentInfo() {
        Intent request = new Intent(ACTION_RECV);
        request.putExtra("KEY_TYPE", 10062);
        context.sendBroadcast(request);
        BridgeLog.i(context, "Requested current AMap Auto navigation info (10062)");
    }

    void onTransportReady() {
        lastRoad = "";
        lastLimit = -1;
        requestCurrentInfo();
    }

    @Override
    public void onReceive(Context ignored, Intent intent) {
        if (!ACTION_SEND.equals(intent.getAction())) return;
        int type = intent.getIntExtra("KEY_TYPE", 0);
        try {
            switch (type) {
                case 10001:
                    boolean validGuidance = hasValidGuidance(intent);
                    handleNavigation(intent);
                    if (validGuidance) listener.onAmapScanTrigger(10001, -1);
                    break;
                case 10016:
                    clearLanes();
                    break;
                case 10019:
                    int state = intent.getIntExtra("EXTRA_STATE", -1);
                    handleState(state);
                    if (state == 8 || state == 10) {
                        listener.onAmapScanTrigger(10019, state);
                    }
                    break;
                case 13012:
                    String lanes = intent.getStringExtra("EXTRA_DRIVE_WAY");
                    if (lanes != null && !lanes.isEmpty() && handleDriveWay(lanes)) {
                        listener.onAmapScanTrigger(13012, -1);
                    }
                    break;
                default:
                    break;
            }
        } catch (Exception error) {
            BridgeLog.e(context, "Failed to parse AMap broadcast type=" + type, error);
        }
    }

    private void handleState(int state) {
        if (state == 8 || state == 10) {
            setNavigating(true);
        } else if (state == 9 || state == 11 || state == 12 || state == 39) {
            setNavigating(false);
        } else {
            return;
        }
        listener.onNavigationMessage("高德状态 " + state);
    }

    private static boolean hasValidGuidance(Intent intent) {
        String nextRoad = intent.getStringExtra("NEXT_ROAD_NAME");
        int icon = intent.getIntExtra("ICON", -1);
        int distance = intent.getIntExtra("SEG_REMAIN_DIS", -1);
        return distance >= 0 && (icon > 0 || (nextRoad != null && !nextRoad.trim().isEmpty()));
    }

    private void handleNavigation(Intent intent) {
        String nextRoad = intent.getStringExtra("NEXT_ROAD_NAME");
        if (nextRoad != null && !nextRoad.isEmpty() && !nextRoad.equals(lastRoad)) {
            lastRoad = nextRoad;
            hud.nextRoad(nextRoad);
        }

        int cameraDistance = intent.getIntExtra("CAMERA_DIST", -1);
        int cameraType = intent.getIntExtra("CAMERA_TYPE", -1);
        int cameraSpeed = intent.getIntExtra("CAMERA_SPEED", -1);
        handleCamera(cameraDistance, cameraType);
        handleLimit(cameraDistance, cameraType, cameraSpeed);

        int icon = intent.getIntExtra("ICON", -1);
        int distance = intent.getIntExtra("SEG_REMAIN_DIS", -1);
        if (icon != -1 && distance != -1) handleTurn(distance, icon);

        listener.onNavigationMessage("下一道路=" + safe(nextRoad)
                + " 转向=" + icon + " 距离=" + distance
                + " 摄像头=" + cameraDistance + "/" + cameraType + "/" + cameraSpeed);
    }

    private void handleCamera(int distance, int type) {
        if ((type == -1 || type == 0) && (distance == 0 || distance == -1)) {
            hud.camera(0, 0, 0);
        } else if (type != 0 && type != -1) {
            hud.camera(Math.max(0, distance), 1, type);
        }
    }

    private void handleLimit(int distance, int cameraType, int speed) {
        int normalized = speed <= 0 ? 0 : speed;
        if (normalized != lastLimit) {
            lastLimit = normalized;
            hud.speedLimit(0, normalized);
        }
        if (speed > 0 && cameraType == 0) hud.camera(Math.max(0, distance), 1, 0);
    }

    private void handleTurn(int distance, int rawIcon) {
        if (distance != lastDistance || rawIcon != lastIcon) {
            lastDistance = distance;
            lastIcon = rawIcon;
            if (!navigating && ++turnPacketsWithoutState >= 3) {
                turnPacketsWithoutState = 0;
                setNavigating(true);
            }
        }
        int icon = normalizeTurnIcon(rawIcon);
        if (distance >= 2000 && icon != 9) icon = 9;
        hud.turn(icon, distance);
    }

    private static int normalizeTurnIcon(int icon) {
        if (icon > 0 && icon < 17) return icon;
        switch (icon) {
            case 17: return 11;
            case 18: return 12;
            case 19: return 8;
            case 20: return 9;
            case 65: return 4;
            case 66: return 5;
            default: return 1;
        }
    }

    private void setNavigating(boolean value) {
        navigating = value;
        if (value) {
            hud.navigationRunning(true);
        } else {
            turnPacketsWithoutState = 0;
            lastRoad = "";
            lastLimit = -1;
            hud.clearNavigation();
        }
        listener.onNavigationState(value);
    }

    private boolean handleDriveWay(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        if (!root.optBoolean("drive_way_enabled", false)) {
            clearLanes();
            return false;
        }
        int size = root.optInt("drive_way_size", 0);
        JSONArray array;
        Object info = root.opt("drive_way_info");
        if (info instanceof JSONArray) array = (JSONArray) info;
        else array = new JSONArray(String.valueOf(info));
        if (size <= 0) size = array.length();
        if (size <= 0 || array.length() <= 0) {
            clearLanes();
            return false;
        }
        int[] raw = new int[size];
        int[] ext = new int[size];
        boolean[] advised = new boolean[size];
        int[] extendedNew = new int[size];
        int[] laneType = new int[size];
        for (int i = 0; i < array.length() && i < size; i++) {
            JSONObject lane = array.getJSONObject(i);
            // AMap Auto 9.5 emits drive_way_number as a zero-based ordinal while
            // the older protocol document shows one-based examples. The JSON
            // array is already ordered from left to right, so preserve its order
            // instead of interpreting the version-dependent number again.
            raw[i] = lane.optInt("drive_way_lane_Back_icon", 0);
            ext[i] = lane.optInt("drive_way_lane_Extended", 0);
            advised[i] = lane.optBoolean("trafficLaneAdvised", false);
            extendedNew[i] = lane.optInt("trafficLaneExtendedNew", 0);
            laneType[i] = lane.optInt("trafficLaneType", 0);
        }
        int[] v1 = toLaneGroups(raw, false);
        int[] v2 = toLaneGroups(raw, true);
        logLaneDiagnostics(size, raw, ext, advised, extendedNew, laneType, v1, v2, json);
        hud.lanesSimple(toSimpleLanes(raw));
        hud.lanesEx(0x12, v1);
        hud.lanesEx(0x15, v2);
        listener.onNavigationMessage("车道数=" + size);
        return true;
    }

    private void logLaneDiagnostics(int size, int[] raw, int[] ext, boolean[] advised,
                                    int[] extendedNew, int[] laneType,
                                    int[] v1, int[] v2, String sourceJson) {
        StringBuilder summary = new StringBuilder(192);
        summary.append("AMap lane 13012 size=").append(size).append(" [");
        for (int i = 0; i < raw.length; i++) {
            if (i > 0) summary.append("; ");
            summary.append('#').append(i + 1)
                    .append(" back=").append(raw[i])
                    .append(" ext=").append(ext[i])
                    .append(" advised=").append(advised[i])
                    .append(" extNew=").append(extendedNew[i])
                    .append(" type=").append(laneType[i])
                    .append(" v1=").append(v1[i * 2]).append('/').append(v1[i * 2 + 1])
                    .append(" v2=").append(v2[i * 2]).append('/').append(v2[i * 2 + 1]);
            if (!isMappedLaneIcon(raw[i])) summary.append(" UNSUPPORTED");
        }
        summary.append(']');
        String diagnostic = summary.toString();
        if (diagnostic.equals(lastLaneDiagnostic)) return;
        lastLaneDiagnostic = diagnostic;
        BridgeLog.i(context, diagnostic);
        BridgeLog.i(context, "AMap lane 13012 raw=" + limit(sourceJson, 4096));
    }

    private static boolean isMappedLaneIcon(int icon) {
        return (icon >= 0 && icon <= 48)
                || icon == 54 || icon == 55 || icon == 61 || icon == 62;
    }

    private static String limit(String value, int maxChars) {
        if (value == null || value.length() <= maxChars) return value;
        return value.substring(0, maxChars) + "...<truncated>";
    }

    private void clearLanes() {
        hud.lanesSimple(null);
        hud.lanesEx(0x12, null);
        hud.lanesEx(0x15, null);
    }

    private static int[] toSimpleLanes(int[] raw) {
        int[] result = new int[raw.length];
        for (int i = 0; i < raw.length; i++) result[i] = raw[i] > 14 ? 1 : 0;
        return result;
    }

    private static int[] toLaneGroups(int[] raw, boolean v2) {
        int[] result = new int[raw.length * 2];
        for (int i = 0; i < raw.length; i++) {
            int[] pair = laneGroup(raw[i], v2);
            result[i * 2] = pair[0];
            result[i * 2 + 1] = pair[1];
        }
        return result;
    }

    private static int[] laneGroup(int icon, boolean v2) {
        int[] base = {0, 0};
        if (icon >= 0 && icon <= 14) base = new int[]{icon, 15};
        else if (icon >= 15 && icon <= 29) base = new int[]{icon - 15, icon - 15};

        if (v2) {
            if (icon == 54) return new int[]{21, 15};
            if (icon == 55) return new int[]{23, 15};
            if (icon == 61) return new int[]{21, 21};
            if (icon == 62) return new int[]{23, 23};
        }

        switch (icon) {
            case 30: return new int[]{2, 0};
            case 31: return new int[]{2, 1};
            case 32: return new int[]{4, 0};
            case 33: return new int[]{4, 3};
            case 34: return new int[]{6, 1};
            case 35: return new int[]{6, 3};
            case 36: return new int[]{7, 0};
            case 37: return new int[]{7, 1};
            case 38: return new int[]{7, 3};
            case 39: return new int[]{9, 0};
            case 40: return new int[]{9, 5};
            case 41: return new int[]{10, 0};
            case 42: return new int[]{10, 8};
            case 43: return new int[]{11, 1};
            case 44: return new int[]{11, 5};
            case 45: return new int[]{12, 3};
            case 46: return new int[]{12, 8};
            case 47: return new int[]{14, 1};
            case 48: return new int[]{14, 5};
            default: return base;
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
