package cn.sinjet.hudbridge;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

final class AmapAutoReceiver extends BroadcastReceiver {
    static final String ACTION_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND";
    static final String ACTION_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV";

    interface StateListener {
        void onAmapScanTrigger(int type, int state);
        void onAmapDayNight(boolean night);
        void onNavigationState(boolean navigating);
        void onNavigationMessage(String summary);
        void onNavigationDisplay(NavigationSnapshot snapshot);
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
    private final Handler displayHandler = new Handler(Looper.getMainLooper());
    private NavigationSnapshot display = NavigationSnapshot.idle();
    private NavigationSnapshot pendingCruise = NavigationSnapshot.idle();
    // Navi-Link keeps 13012 independently from the current navigation window:
    // the lane broadcast may arrive before the next 10001 or a UI recreation.
    private int[] cachedLaneIcons = new int[0];
    private boolean[] cachedLaneAdvised = new boolean[0];
    private long lastNaviDisplayAt;
    private final Runnable naviDisplayTimeout = new Runnable() {
        @Override public void run() {
            if (display.mode != NavigationSnapshot.MODE_NAVI) return;
            long elapsed = System.currentTimeMillis() - lastNaviDisplayAt;
            if (elapsed < 6_000L) {
                displayHandler.postDelayed(this, 6_000L - elapsed);
                return;
            }
            if (pendingCruise.mode == NavigationSnapshot.MODE_CRUISE
                    && System.currentTimeMillis() - pendingCruise.updatedAt < 12_000L) {
                display = pendingCruise.copy();
            } else {
                display = NavigationSnapshot.idle();
            }
            emitDisplay();
        }
    };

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
        requestDayNightState();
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
        displayHandler.removeCallbacks(naviDisplayTimeout);
        display = NavigationSnapshot.idle();
        pendingCruise = NavigationSnapshot.idle();
        cachedLaneIcons = new int[0];
        cachedLaneAdvised = new boolean[0];
        listener.onNavigationDisplay(display.copy());
        listener.onNavigationState(false);
        BridgeLog.i(context, "AMap Auto receiver unregistered");
    }

    void requestCurrentInfo() {
        Intent request = new Intent(ACTION_RECV);
        request.putExtra("KEY_TYPE", 10062);
        context.sendBroadcast(request);
        BridgeLog.i(context, "Requested current AMap Auto navigation info (10062)");
    }

    void requestDayNightState() {
        Intent request = new Intent(ACTION_RECV);
        request.putExtra("KEY_TYPE", 13030);
        request.putExtra("SOURCE_APP", context.getPackageName());
        context.sendBroadcast(request);
        BridgeLog.i(context, "Requested current AMap Auto day/night state (13030)");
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
                    handleDisplayInfo(intent);
                    if (validGuidance) listener.onAmapScanTrigger(10001, -1);
                    break;
                case 10016:
                    clearLanes();
                    // Navi-Link does not treat this transient HUD clear packet as
                    // the end of the display lane cache. Explicit 10019 end states
                    // and disabled 13012 data clear the dashboard instead.
                    break;
                case 10019:
                    int state = intent.getIntExtra("EXTRA_STATE", -1);
                    if (state == 37 || state == 38) {
                        listener.onAmapDayNight(state == 38);
                        break;
                    }
                    handleState(state);
                    handleDisplayState(state);
                    if (state == 8 || state == 10) {
                        listener.onAmapScanTrigger(10019, state);
                    }
                    break;
                case 60073:
                    handleDisplayTrafficLight(intent);
                    break;
                case 13011:
                    handleDisplayTmc(intent.getStringExtra("EXTRA_TMC_SEGMENT"));
                    break;
                case 13012:
                    String lanes = intent.getStringExtra("EXTRA_DRIVE_WAY");
                    if (lanes != null && !lanes.isEmpty()) {
                        boolean usableLanes = handleDriveWay(lanes);
                        handleDisplayLanes(lanes);
                        if (usableLanes) listener.onAmapScanTrigger(13012, -1);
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

    /** Mirrors Navi-Link's normal navigation/cruise mode decision for dashboard display only. */
    private void handleDisplayInfo(Intent intent) {
        int icon = getIntSafe(intent, "NEW_ICON", 0);
        if (icon == 0) icon = getIntSafe(intent, "ICON", 0);
        long now = System.currentTimeMillis();

        if (icon != 0) {
            NavigationSnapshot next = display.copy();
            next.mode = NavigationSnapshot.MODE_NAVI;
            next.updatedAt = now;
            next.turnIcon = icon;
            next.segmentDistance = firstNonEmpty(intent.getStringExtra("SEG_REMAIN_DIS_AUTO"),
                    distanceFallback(intent));
            next.exitName = safe(intent.getStringExtra("EXIT_NAME_INFO"));
            next.exitDirection = safe(intent.getStringExtra("EXIT_DIRECTION_INFO"));
            next.nextRoadName = firstNonEmpty(intent.getStringExtra("NEXT_ROAD_NAME"),
                    intent.getStringExtra("CUR_ROAD_NAME"), "未知道路");
            next.currentRoadName = safe(intent.getStringExtra("CUR_ROAD_NAME"));
            next.routeRemainDistance = safe(intent.getStringExtra("ROUTE_REMAIN_DIS_AUTO"));
            next.routeRemainTime = safe(intent.getStringExtra("ROUTE_REMAIN_TIME_AUTO"));
            next.etaText = safe(intent.getStringExtra("ETA_TEXT"));
            int remain = getIntSafe(intent, "ROUTE_REMAIN_DIS", 0);
            int total = getIntSafe(intent, "ROUTE_ALL_DIS", 0);
            next.routeProgress = total <= 0 ? 0
                    : clamp(Math.round((1f - remain / (float) total) * 100f), 0, 100);
            next.currentSpeed = getIntSafe(intent, "CUR_SPEED", 0);
            next.limitedSpeed = getIntSafe(intent, "LIMITED_SPEED", 0);
            next.cameraType = getIntSafe(intent, "CAMERA_TYPE", 0);
            next.cameraDistance = getIntSafe(intent, "CAMERA_DIST", 0);
            next.cameraSpeed = getIntSafe(intent, "CAMERA_SPEED", 0);
            next.remainTrafficLights = getIntSafe(intent, "routeRemainTrafficLightNum", 0);
            next.cruiseLightStatuses = new int[0];
            next.cruiseLightDirections = new int[0];
            next.cruiseLightCountdowns = new int[0];
            applyCachedDisplayLanes(next);
            display = next;
            lastNaviDisplayAt = now;
            displayHandler.removeCallbacks(naviDisplayTimeout);
            displayHandler.postDelayed(naviDisplayTimeout, 6_000L);
            emitDisplay();
            return;
        }

        NavigationSnapshot next = pendingCruise.mode == NavigationSnapshot.MODE_CRUISE
                ? pendingCruise.copy() : display.copy();
        next.mode = NavigationSnapshot.MODE_CRUISE;
        next.updatedAt = now;
        next.turnIcon = 0;
        next.segmentDistance = "";
        next.exitName = "";
        next.exitDirection = "";
        next.nextRoadName = "";
        next.currentRoadName = firstNonEmpty(intent.getStringExtra("CUR_ROAD_NAME"), "未知道路");
        next.routeRemainDistance = "";
        next.routeRemainTime = "";
        next.etaText = "";
        next.routeProgress = 0;
        next.currentSpeed = getIntSafe(intent, "CUR_SPEED", 0);
        next.limitedSpeed = getIntSafe(intent, "LIMITED_SPEED", 0);
        next.cameraType = getIntSafe(intent, "CAMERA_TYPE", 0);
        next.cameraDistance = getIntSafe(intent, "CAMERA_DIST", 0);
        next.cameraSpeed = getIntSafe(intent, "CAMERA_SPEED", 0);
        next.remainTrafficLights = 0;
        next.trafficLightStatus = -1;
        next.trafficLightDirection = -1;
        next.trafficLightCountdown = 0;
        next.tmcTotalDistance = 0;
        next.tmcFinishDistance = 0;
        next.tmcStatuses = new int[0];
        next.tmcDistances = new int[0];
        applyCachedDisplayLanes(next);
        pendingCruise = next;

        // Navi-Link gives active navigation a six-second grace period so the
        // background cruise heartbeat cannot make the window flicker.
        if (display.mode != NavigationSnapshot.MODE_NAVI || now - lastNaviDisplayAt >= 6_000L) {
            display = next.copy();
            emitDisplay();
        }
    }

    private void handleDisplayState(int state) {
        if (state != 9 && state != 11 && state != 12 && state != 25 && state != 39) return;
        displayHandler.removeCallbacks(naviDisplayTimeout);
        cachedLaneIcons = new int[0];
        cachedLaneAdvised = new boolean[0];
        display = NavigationSnapshot.idle();
        if (state == 25) pendingCruise = NavigationSnapshot.idle();
        else applyCachedDisplayLanes(pendingCruise);
        emitDisplay();
    }

    private void handleDisplayTrafficLight(Intent intent) {
        String lightsData = intent.getStringExtra("lightsData");
        if (lightsData != null && !lightsData.trim().isEmpty()) {
            try {
                JSONArray source = new JSONArray(lightsData);
                int count = Math.min(source.length(), 6);
                int[] statuses = new int[count];
                int[] directions = new int[count];
                int[] countdowns = new int[count];
                int used = 0;
                for (int i = 0; i < count; i++) {
                    JSONObject light = source.optJSONObject(i);
                    if (light == null) continue;
                    int countdown = light.optInt("countdown", 0);
                    if (countdown <= 0) continue;
                    statuses[used] = light.optInt("status", -1);
                    directions[used] = light.optInt("dir", 2);
                    countdowns[used] = countdown;
                    used++;
                }
                statuses = trim(statuses, used);
                directions = trim(directions, used);
                countdowns = trim(countdowns, used);
                NavigationSnapshot cruise = pendingCruise.mode == NavigationSnapshot.MODE_CRUISE
                        ? pendingCruise.copy() : NavigationSnapshot.idle();
                cruise.mode = NavigationSnapshot.MODE_CRUISE;
                cruise.updatedAt = System.currentTimeMillis();
                cruise.cruiseLightStatuses = statuses;
                cruise.cruiseLightDirections = directions;
                cruise.cruiseLightCountdowns = countdowns;
                pendingCruise = cruise;
                if (display.mode == NavigationSnapshot.MODE_CRUISE) {
                    display.cruiseLightStatuses = statuses.clone();
                    display.cruiseLightDirections = directions.clone();
                    display.cruiseLightCountdowns = countdowns.clone();
                    display.updatedAt = cruise.updatedAt;
                    emitDisplay();
                }
            } catch (Exception error) {
                BridgeLog.e(context, "Failed to parse AMap cruise lights", error);
            }
            return;
        }

        if (display.mode != NavigationSnapshot.MODE_NAVI) return;
        display.trafficLightStatus = getIntSafe(intent, "trafficLightStatus", -1);
        display.trafficLightDirection = getIntSafe(intent, "dir", 4);
        display.trafficLightCountdown = Math.max(0,
                getIntSafe(intent, "redLightCountDownSeconds", 0));
        display.updatedAt = System.currentTimeMillis();
        emitDisplay();
    }

    private void handleDisplayTmc(String json) {
        if (display.mode != NavigationSnapshot.MODE_NAVI || json == null || json.isEmpty()) return;
        try {
            JSONObject root = new JSONObject(json);
            JSONArray info = root.optJSONArray("tmc_info");
            int count = info == null ? 0 : info.length();
            int[] statuses = new int[count];
            int[] distances = new int[count];
            for (int i = 0; i < count; i++) {
                JSONObject segment = info.optJSONObject(i);
                if (segment == null) continue;
                statuses[i] = segment.optInt("tmc_status", 0);
                distances[i] = segment.optInt("tmc_segment_distance", 0);
            }
            display.tmcTotalDistance = root.optInt("total_distance", 0);
            display.tmcFinishDistance = root.optInt("finish_distance", 0);
            display.tmcStatuses = statuses;
            display.tmcDistances = distances;
            display.updatedAt = System.currentTimeMillis();
            emitDisplay();
        } catch (Exception error) {
            BridgeLog.e(context, "Failed to parse AMap TMC data", error);
        }
    }

    private void handleDisplayLanes(String json) {
        try {
            JSONObject root = new JSONObject(json);
            if (!jsonBoolean(root, "drive_way_enabled")) {
                clearDisplayLanes();
                return;
            }
            JSONArray info = jsonArray(root.opt("drive_way_info"));
            int count = info == null ? 0 : info.length();
            if (count <= 0) {
                clearDisplayLanes();
                return;
            }
            int[] icons = new int[count];
            boolean[] advised = new boolean[count];
            // Preserve the JSON's left-to-right order. Some AMap Auto builds
            // use a zero-based drive_way_number and others use one-based data.
            for (int i = 0; i < count; i++) {
                JSONObject lane = jsonObject(info.opt(i));
                if (lane == null) continue;
                icons[i] = lane.optInt("drive_way_lane_Back_icon", -1);
                advised[i] = lane.optBoolean("trafficLaneAdvised", false)
                        || "1".equals(lane.optString("trafficLaneAdvised"));
            }
            cachedLaneIcons = icons.clone();
            cachedLaneAdvised = advised.clone();
            applyCachedDisplayLanes(display);
            applyCachedDisplayLanes(pendingCruise);
            display.updatedAt = System.currentTimeMillis();
            emitDisplay();
        } catch (Exception error) {
            BridgeLog.e(context, "Failed to parse AMap dashboard lane data", error);
            clearDisplayLanes();
        }
    }

    private void clearDisplayLanes() {
        cachedLaneIcons = new int[0];
        cachedLaneAdvised = new boolean[0];
        applyCachedDisplayLanes(display);
        applyCachedDisplayLanes(pendingCruise);
        if (display.mode != NavigationSnapshot.MODE_IDLE) emitDisplay();
    }

    private void applyCachedDisplayLanes(NavigationSnapshot target) {
        if (target == null) return;
        target.laneIcons = cachedLaneIcons.clone();
        target.laneAdvised = cachedLaneAdvised.clone();
    }

    private void emitDisplay() {
        listener.onNavigationDisplay(display.copy());
    }

    private static String distanceFallback(Intent intent) {
        int distance = getIntSafe(intent, "SEG_REMAIN_DIS", -1);
        return distance < 0 ? "" : distance + "米";
    }

    private static int getIntSafe(Intent intent, String key, int fallback) {
        Bundle extras = intent == null ? null : intent.getExtras();
        if (extras == null || !extras.containsKey(key)) return fallback;
        Object value = extras.get(key);
        if (value instanceof Number) return ((Number) value).intValue();
        if (value instanceof String) {
            try {
                return Math.round(Float.parseFloat((String) value));
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static String firstNonEmpty(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) return value.trim();
        }
        return "";
    }

    private static int[] trim(int[] source, int length) {
        int[] out = new int[Math.max(0, length)];
        if (length > 0) System.arraycopy(source, 0, out, 0, length);
        return out;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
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
        if (!jsonBoolean(root, "drive_way_enabled")) {
            clearLanes();
            return false;
        }
        int size = root.optInt("drive_way_size", 0);
        JSONArray array = jsonArray(root.opt("drive_way_info"));
        if (array == null) {
            clearLanes();
            return false;
        }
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
            JSONObject lane = jsonObject(array.opt(i));
            if (lane == null) continue;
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

    private static boolean jsonBoolean(JSONObject source, String key) {
        Object value = source == null ? null : source.opt(key);
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).intValue() != 0;
        if (value instanceof String) {
            String text = ((String) value).trim();
            return "true".equalsIgnoreCase(text) || "1".equals(text);
        }
        return false;
    }

    private static JSONArray jsonArray(Object value) {
        if (value instanceof JSONArray) return (JSONArray) value;
        if (value instanceof String) {
            String text = ((String) value).trim();
            if (!text.isEmpty()) {
                try {
                    return new JSONArray(text);
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private static JSONObject jsonObject(Object value) {
        if (value instanceof JSONObject) return (JSONObject) value;
        if (value instanceof String) {
            String text = ((String) value).trim();
            if (!text.isEmpty()) {
                try {
                    return new JSONObject(text);
                } catch (Exception ignored) {
                }
            }
        }
        return null;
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
