package cn.sinjet.hudbridge;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.Arrays;
import java.util.Calendar;

import org.json.JSONArray;
import org.json.JSONObject;

final class AmapAutoReceiver extends BroadcastReceiver {
    static final String ACTION_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND";
    static final String ACTION_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV";

    interface StateListener {
        void onNavigationState(boolean navigating);
        void onGuidanceSample();
        void onNavigationMessage(String summary);
    }

    private final Context context;
    private final HudProtocol hud;
    private final StateListener listener;
    private boolean registered;
    private boolean navigating;
    private int lastDistance = -1;
    private int lastIcon = -1;
    private final RouteSession route;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable expireTraffic=()->refreshStrip(false);
    private SharedPreferences prefs;
    private int topMode,routeMode;
    private boolean footer,clock,expanded,farTurn,roadLimit,notices,events;
    private boolean connected,wasWaypoint;
    private int lastLaneWarning=-1, pendingWarning=-1;
    private long endedAt=-1;
    private final String[] slots=new String[3];
    private String next="",current="",eta="";
    private int left=-1,seconds=-1,cameraSpeed=-1,limit=-1,cameraDist=-1,cameraType=-1;
    private int[] laneIcons;
    private long guidanceAt=-1,lanesAt=-1;
    private int turnPacketsWithoutState;
    private int lastLimit = -1;
    private String lastRoad = "";
    private String lastLaneDiagnostic = "";

    AmapAutoReceiver(Context context, HudProtocol hud, StateListener listener) {
        this.context = context.getApplicationContext();
        this.hud = hud;
        this.listener = listener;
        route=new RouteSession(hud);
        prefs=BridgePrefs.get(this.context);
        reload();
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

    void endSession(){setNavigating(false);}

    void stop() {
        if (!registered) return;
        try {
            context.unregisterReceiver(this);
        } catch (IllegalArgumentException ignored) {
        }
        registered = false;
        timer.removeCallbacksAndMessages(null);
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

    void reload() {
        boolean oldBottom=footer,oldClock=clock;
        topMode=prefs.getInt(BridgePrefs.TOP,0);
        int oldMode=routeMode;
        routeMode=prefs.getInt(BridgePrefs.ROUTE,2);
        if(oldMode==2 && routeMode!=2){
            timer.removeCallbacks(expireTraffic);
            route.discard("用户关闭实时路况");
        }
        footer=prefs.getBoolean(BridgePrefs.BOTTOM,false);
        clock=prefs.getBoolean(BridgePrefs.CLOCK,false);
        expanded=prefs.getBoolean(BridgePrefs.ICONS,false);
        farTurn=prefs.getBoolean(BridgePrefs.LONG_TURN,true);
        roadLimit=prefs.getBoolean(BridgePrefs.LIMIT,true);
        notices=prefs.getBoolean(BridgePrefs.LANES,true);
        events=prefs.getBoolean(BridgePrefs.EVENTS,false);
        if(!connected)return;
        if(oldBottom && !footer)clearBottom();
        if(clock && !oldClock)hud.syncClock(Calendar.getInstance());
        if(navigating)restore(false);
    }

    void onTransportLost(){connected=false;}

    void onTransportReady() {
        connected=true;
        if(clock)hud.syncClock(Calendar.getInstance());
        if(navigating)restore(true);
        else {
            hud.strip(new byte[0]);
            if(footer)clearBottom();
        }
        requestCurrentInfo();
    }

    private void restore(boolean reconnected){
        lastRoad=null;
        lastLimit=-1;
        Arrays.fill(slots,null);
        long now=SystemClock.elapsedRealtime();
        // Do not replay old turn arrows from before a long power loss.
        if(guidanceAt>=0 && (!reconnected || now-guidanceAt<15000)){
            renderGuidance();
            refreshStrip(true);
        }else if(guidanceAt>=0){
            resetTrip(true);
        }else refreshStrip(true);
        if(lanesAt>=0 && now-lanesAt<10000){
            if(laneIcons!=null)sendLanes(laneIcons);
            else eraseLanes();
            warnLane(pendingWarning);
        }
    }

    private void refreshStrip(boolean force){
        if(navigating)route.render(routeMode,SystemClock.elapsedRealtime(),force);
        BridgeService.routeSummary=route.status();
        String event=route.takeEvent();
        if(event!=null)BridgeLog.i(context,"路线条 "+event);
    }

    private void traffic(String json){
        if(!navigating || routeMode!=2)return;
        TrafficParser parser=null;
        RouteStrip parsed=null;
        try {parser=new TrafficParser(json);parsed=parser.read();}
        catch(Exception e){BridgeLog.i(context,"13011: invalid traffic format");}
        if(parser!=null && parser.disabled()){
            route.reject("高德暂报路况关闭");
        }else if(route.traffic(parsed,SystemClock.elapsedRealtime())){
            timer.removeCallbacks(expireTraffic);
            timer.postDelayed(expireTraffic,RouteSession.FRESH_MS);
        }
        refreshStrip(false);
        BridgeLog.i(context,"13011 "+route.status());
    }

    private void clearBottom(){
        for(int i=0;i<3;i++)hud.bottom(i,"");
        Arrays.fill(slots,null);
    }

    private void resetTrip(boolean clear){
        timer.removeCallbacks(expireTraffic);
        route.reset(clear);
        BridgeService.routeSummary=route.status();
        if(clear){
            if(footer)clearBottom();
            hud.nextRoad("");
            clearLanes();
            hud.speedLimit(0,0);
            hud.camera(0,0,0);
        }
        next=current=eta=lastRoad=lastLaneDiagnostic="";
        left=seconds=cameraSpeed=limit=cameraDist=cameraType=lastLimit=-1;
        lastIcon=lastDistance=-1;
        lastLaneWarning=pendingWarning=-1;
        laneIcons=null;
        turnPacketsWithoutState=0;
        guidanceAt=lanesAt=-1;
        wasWaypoint=false;
        Arrays.fill(slots,null);
    }

    @Override
    public void onReceive(Context ignored, Intent intent) {
        if (!ACTION_SEND.equals(intent.getAction())) return;
        int type=0;
        try {
            type=intent.getIntExtra("KEY_TYPE",0);
            BridgeService.recordBroadcast(type);
            switch (type) {
                case 13011:
                    traffic(intent.getStringExtra("EXTRA_TMC_SEGMENT"));
                    break;
                case 12103:
                    if(navigating && intent.hasExtra("EXTRA_NAVI_REROUTE_RESULT")){
                        boolean ok=intent.getBooleanExtra("EXTRA_NAVI_REROUTE_RESULT",false);
                        if(ok){
                            hud.navigationRunning(false);
                            resetTrip(true);
                            hud.navigationRunning(true);
                            BridgeLog.i(context,"12103: route replaced");
                        }
                        if(events) hud.notice("路线",ok?"已更新":"更新失败");
                    }
                    break;
                case 10001:
                    if(!navigating && endedAt>=0 && SystemClock.elapsedRealtime()-endedAt<2500)break;
                    handleNavigation(intent);
                    break;
                case 10016:
                    clearLanes();
                    break;
                case 10019:
                    int state = intent.getIntExtra("EXTRA_STATE", -1);
                    handleState(state);
                    break;
                case 13012:
                    if(!navigating && endedAt>=0 && SystemClock.elapsedRealtime()-endedAt<2500)break;
                    String lanes = intent.getStringExtra("EXTRA_DRIVE_WAY");
                    if(lanes==null || lanes.isEmpty())clearLanes();
                    else handleDriveWay(lanes);
                    break;
                default:
                    break;
            }
        } catch (Exception error) {
            if(type==13012)clearLanes();
            BridgeLog.e(context, "Failed to parse AMap broadcast type=" + type, error);
        }
    }

    // 1.5 semantics: only a real guidance icon can display the destination.
    // An arrival or stop clears immediately, including the new 2.x channels.
    private void handleState(int state) {
        if (state == 8 || state == 10) setNavigating(true);
        else if (state == 9 || state == 11 || state == 12 || state == 39) setNavigating(false);
        else return;
        listener.onNavigationMessage("高德状态 " + state);
    }

    private static int iconOf(Intent intent){
        int value=intent.getIntExtra("ICON",-1);
        if(value>0)return value;
        int alternate=intent.getIntExtra("NEW_ICON",-1);
        return (alternate>=1 && alternate<=20) || alternate==65 || alternate==66?alternate:-1;
    }

    private static boolean hasValidGuidance(Intent intent) {
        String road=intent.getStringExtra("NEXT_ROAD_NAME");
        return intent.getIntExtra("SEG_REMAIN_DIS",-1)>=0 &&
                (iconOf(intent)>0 || (road!=null && !road.trim().isEmpty()));
    }

    private void handleNavigation(Intent intent) {
        boolean valid=hasValidGuidance(intent);
        if(!valid && !navigating)return;
        if(!navigating && valid){
            // Some head units omit 10019. Never start an idle session on a lone delayed frame.
            if(++turnPacketsWithoutState<3 && !(intent.getIntExtra("ROUTE_ALL_DIS",0)>0 &&
                    intent.getIntExtra("ROUTE_REMAIN_DIS",-1)>=0))return;
            setNavigating(true);
        }
        if(valid)listener.onGuidanceSample();
        int raw=iconOf(intent), distance=intent.getIntExtra("SEG_REMAIN_DIS",-1);
        if(raw>0 && distance>=0){lastIcon=raw;lastDistance=distance;}
        else {lastIcon=lastDistance=-1;}
        guidanceAt=SystemClock.elapsedRealtime();
        next=Guidance.clean(intent.getStringExtra("NEXT_ROAD_NAME"));
        current=Guidance.clean(intent.getStringExtra("CUR_ROAD_NAME"));
        left=intent.getIntExtra("ROUTE_REMAIN_DIS",-1);
        if(left<0 || left>Guidance.MAX_METERS)left=-1;
        seconds=intent.getIntExtra("ROUTE_REMAIN_TIME",-1);
        if(seconds<0 || seconds>14*86400)seconds=-1;
        eta=Guidance.arrival(intent.getStringExtra("ETA_TEXT"),seconds,System.currentTimeMillis());
        cameraDist=intent.getIntExtra("CAMERA_DIST",-1);
        cameraType=intent.getIntExtra("CAMERA_TYPE",-1);
        cameraSpeed=Guidance.validLimit(intent.getIntExtra("CAMERA_SPEED",-1));
        limit=Guidance.validLimit(intent.getIntExtra("LIMITED_SPEED",-1));
        renderGuidance();
        int total=intent.getIntExtra("ROUTE_ALL_DIS",-1);
        route.distance(total,left,guidanceAt);
        refreshStrip(false);
        boolean waypoint=raw==10 && distance>=0 && distance<=300;
        if(events && waypoint && !wasWaypoint)hud.notice("前方","途经点");
        wasWaypoint=waypoint;
        listener.onNavigationMessage("下一道路="+next+" 转向="+raw+" 距离="+distance+
                " 摄像头="+cameraDist+"/"+cameraType+"/"+cameraSpeed+" 限速="+limit+
                " 全程="+total+" 剩余="+left+" 秒="+seconds+" "+route.status());
    }

    private void renderGuidance(){
        if(lastIcon>0 && lastDistance>=0)
            hud.turn(Guidance.icon(lastIcon,lastDistance,farTurn,expanded),lastDistance);
        String top=Guidance.top(topMode,lastIcon,next,current,left,seconds,eta);
        if(!top.equals(lastRoad)){hud.nextRoad(top);lastRoad=top;}
        boolean camera=cameraType>0 || (cameraType==0 && cameraSpeed>0);
        hud.camera(camera?Math.min(65535,Math.max(cameraDist,0)):0,camera?1:0,
                camera && cameraType<=255?cameraType:0);
        int speed=cameraSpeed>0?cameraSpeed:roadLimit?limit:0;
        if(speed!=lastLimit){hud.speedLimit(0,speed);lastLimit=speed;}
        if(footer){
            String[] data={Guidance.duration(seconds,true),eta,Guidance.distance(left,true)};
            for(int i=0;i<3;i++){
                if(!data[i].equals(slots[i])){hud.bottom(i,data[i]);slots[i]=data[i];}
            }
        }
    }

    private void setNavigating(boolean value){
        if(value){
            endedAt=-1;
            if(!navigating)hud.navigationRunning(true);
        }else{
            endedAt=SystemClock.elapsedRealtime();
            hud.navigationRunning(false);
            resetTrip(true);
        }
        navigating=value;
        listener.onNavigationState(value);
    }

    private boolean handleDriveWay(String json) throws Exception {
        if(json.length()>65536){clearLanes();return false;}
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
        if (size <= 0 || size>32 || size!=array.length()) {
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
            raw[i] = lane.optInt("drive_way_lane_Back_icon", -1);
            ext[i] = lane.optInt("drive_way_lane_Extended", 0);
            advised[i] = lane.optBoolean("trafficLaneAdvised", false);
            extendedNew[i] = lane.optInt("trafficLaneExtendedNew", 0);
            laneType[i] = lane.optInt("trafficLaneType", 0);
        }
        int[] v1 = toLaneGroups(raw, false);
        int[] v2 = toLaneGroups(raw, true);
        logLaneDiagnostics(size, raw, ext, advised, extendedNew, laneType, v1, v2, json);
        int[] visible=Guidance.visibleLanes(raw,advised);
        int warning=visible==null?-2:size>6?size:0;
        if(visible==null)eraseLanes();
        else sendLanes(visible);
        laneIcons=visible;
        lanesAt=SystemClock.elapsedRealtime();
        pendingWarning=warning;
        warnLane(warning);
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

    private static boolean isMappedLaneIcon(int icon) {return Guidance.mapped(icon);}

    private static String limit(String value, int maxChars) {
        if (value == null || value.length() <= maxChars) return value;
        return value.substring(0, maxChars) + "...<truncated>";
    }

    private void warnLane(int warning){
        if(!connected || !navigating || !notices || warning==lastLaneWarning)return;
        if(warning==-2)hud.notice("车道","暂无法显示");
        if(warning>6)hud.notice("前方",warning+"条车道");
        lastLaneWarning=warning;
    }

    private void sendLanes(int[] visible){
        hud.lanesSimple(toSimpleLanes(visible));
        hud.lanesEx(0x12,toLaneGroups(visible,false));
        hud.lanesEx(0x15,toLaneGroups(visible,true));
    }

    private void clearLanes() {
        laneIcons=null;
        lastLaneWarning=pendingWarning=-1;
        lastLaneDiagnostic="";
        eraseLanes();
    }

    private void eraseLanes() {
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
