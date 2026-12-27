package cn.sinjet.hudbridge;

import android.content.Intent;

/** Display-only AMap Auto state. It never participates in HUD frame generation. */
final class NavigationSnapshot {
    static final int MODE_IDLE = 0;
    static final int MODE_CRUISE = 1;
    static final int MODE_NAVI = 2;

    private static final String PREFIX = "navi_display_";

    int mode = MODE_IDLE;
    long updatedAt;
    int turnIcon;
    String segmentDistance = "";
    String exitName = "";
    String exitDirection = "";
    String nextRoadName = "";
    String currentRoadName = "";
    String routeRemainDistance = "";
    String routeRemainTime = "";
    String etaText = "";
    int routeProgress;
    int currentSpeed;
    int limitedSpeed;
    int cameraType;
    int cameraDistance;
    int cameraSpeed;
    int remainTrafficLights;
    int trafficLightStatus = -1;
    int trafficLightDirection = -1;
    int trafficLightCountdown;
    int[] cruiseLightStatuses = new int[0];
    int[] cruiseLightDirections = new int[0];
    int[] cruiseLightCountdowns = new int[0];
    int[] laneIcons = new int[0];
    boolean[] laneAdvised = new boolean[0];
    int tmcTotalDistance;
    int tmcFinishDistance;
    int[] tmcStatuses = new int[0];
    int[] tmcDistances = new int[0];

    static NavigationSnapshot idle() {
        return new NavigationSnapshot();
    }

    NavigationSnapshot copy() {
        NavigationSnapshot out = new NavigationSnapshot();
        out.mode = mode;
        out.updatedAt = updatedAt;
        out.turnIcon = turnIcon;
        out.segmentDistance = safe(segmentDistance);
        out.exitName = safe(exitName);
        out.exitDirection = safe(exitDirection);
        out.nextRoadName = safe(nextRoadName);
        out.currentRoadName = safe(currentRoadName);
        out.routeRemainDistance = safe(routeRemainDistance);
        out.routeRemainTime = safe(routeRemainTime);
        out.etaText = safe(etaText);
        out.routeProgress = routeProgress;
        out.currentSpeed = currentSpeed;
        out.limitedSpeed = limitedSpeed;
        out.cameraType = cameraType;
        out.cameraDistance = cameraDistance;
        out.cameraSpeed = cameraSpeed;
        out.remainTrafficLights = remainTrafficLights;
        out.trafficLightStatus = trafficLightStatus;
        out.trafficLightDirection = trafficLightDirection;
        out.trafficLightCountdown = trafficLightCountdown;
        out.cruiseLightStatuses = clone(cruiseLightStatuses);
        out.cruiseLightDirections = clone(cruiseLightDirections);
        out.cruiseLightCountdowns = clone(cruiseLightCountdowns);
        out.laneIcons = clone(laneIcons);
        out.laneAdvised = clone(laneAdvised);
        out.tmcTotalDistance = tmcTotalDistance;
        out.tmcFinishDistance = tmcFinishDistance;
        out.tmcStatuses = clone(tmcStatuses);
        out.tmcDistances = clone(tmcDistances);
        return out;
    }

    void putInto(Intent out) {
        out.putExtra(PREFIX + "mode", mode);
        out.putExtra(PREFIX + "updated_at", updatedAt);
        out.putExtra(PREFIX + "turn_icon", turnIcon);
        out.putExtra(PREFIX + "segment_distance", safe(segmentDistance));
        out.putExtra(PREFIX + "exit_name", safe(exitName));
        out.putExtra(PREFIX + "exit_direction", safe(exitDirection));
        out.putExtra(PREFIX + "next_road", safe(nextRoadName));
        out.putExtra(PREFIX + "current_road", safe(currentRoadName));
        out.putExtra(PREFIX + "route_distance", safe(routeRemainDistance));
        out.putExtra(PREFIX + "route_time", safe(routeRemainTime));
        out.putExtra(PREFIX + "eta", safe(etaText));
        out.putExtra(PREFIX + "progress", routeProgress);
        out.putExtra(PREFIX + "current_speed", currentSpeed);
        out.putExtra(PREFIX + "limited_speed", limitedSpeed);
        out.putExtra(PREFIX + "camera_type", cameraType);
        out.putExtra(PREFIX + "camera_distance", cameraDistance);
        out.putExtra(PREFIX + "camera_speed", cameraSpeed);
        out.putExtra(PREFIX + "remain_lights", remainTrafficLights);
        out.putExtra(PREFIX + "light_status", trafficLightStatus);
        out.putExtra(PREFIX + "light_direction", trafficLightDirection);
        out.putExtra(PREFIX + "light_countdown", trafficLightCountdown);
        out.putExtra(PREFIX + "cruise_light_statuses", clone(cruiseLightStatuses));
        out.putExtra(PREFIX + "cruise_light_directions", clone(cruiseLightDirections));
        out.putExtra(PREFIX + "cruise_light_countdowns", clone(cruiseLightCountdowns));
        out.putExtra(PREFIX + "lane_icons", clone(laneIcons));
        out.putExtra(PREFIX + "lane_advised", clone(laneAdvised));
        out.putExtra(PREFIX + "tmc_total", tmcTotalDistance);
        out.putExtra(PREFIX + "tmc_finish", tmcFinishDistance);
        out.putExtra(PREFIX + "tmc_statuses", clone(tmcStatuses));
        out.putExtra(PREFIX + "tmc_distances", clone(tmcDistances));
    }

    static NavigationSnapshot from(Intent in) {
        NavigationSnapshot out = new NavigationSnapshot();
        out.mode = in.getIntExtra(PREFIX + "mode", MODE_IDLE);
        out.updatedAt = in.getLongExtra(PREFIX + "updated_at", 0L);
        out.turnIcon = in.getIntExtra(PREFIX + "turn_icon", 0);
        out.segmentDistance = string(in, "segment_distance");
        out.exitName = string(in, "exit_name");
        out.exitDirection = string(in, "exit_direction");
        out.nextRoadName = string(in, "next_road");
        out.currentRoadName = string(in, "current_road");
        out.routeRemainDistance = string(in, "route_distance");
        out.routeRemainTime = string(in, "route_time");
        out.etaText = string(in, "eta");
        out.routeProgress = in.getIntExtra(PREFIX + "progress", 0);
        out.currentSpeed = in.getIntExtra(PREFIX + "current_speed", 0);
        out.limitedSpeed = in.getIntExtra(PREFIX + "limited_speed", 0);
        out.cameraType = in.getIntExtra(PREFIX + "camera_type", 0);
        out.cameraDistance = in.getIntExtra(PREFIX + "camera_distance", 0);
        out.cameraSpeed = in.getIntExtra(PREFIX + "camera_speed", 0);
        out.remainTrafficLights = in.getIntExtra(PREFIX + "remain_lights", 0);
        out.trafficLightStatus = in.getIntExtra(PREFIX + "light_status", -1);
        out.trafficLightDirection = in.getIntExtra(PREFIX + "light_direction", -1);
        out.trafficLightCountdown = in.getIntExtra(PREFIX + "light_countdown", 0);
        out.cruiseLightStatuses = array(in, "cruise_light_statuses");
        out.cruiseLightDirections = array(in, "cruise_light_directions");
        out.cruiseLightCountdowns = array(in, "cruise_light_countdowns");
        out.laneIcons = array(in, "lane_icons");
        out.laneAdvised = boolArray(in, "lane_advised");
        out.tmcTotalDistance = in.getIntExtra(PREFIX + "tmc_total", 0);
        out.tmcFinishDistance = in.getIntExtra(PREFIX + "tmc_finish", 0);
        out.tmcStatuses = array(in, "tmc_statuses");
        out.tmcDistances = array(in, "tmc_distances");
        return out;
    }

    private static String string(Intent in, String name) {
        return safe(in.getStringExtra(PREFIX + name));
    }

    private static int[] array(Intent in, String name) {
        int[] value = in.getIntArrayExtra(PREFIX + name);
        return value == null ? new int[0] : value;
    }

    private static boolean[] boolArray(Intent in, String name) {
        boolean[] value = in.getBooleanArrayExtra(PREFIX + name);
        return value == null ? new boolean[0] : value;
    }

    private static int[] clone(int[] value) {
        return value == null ? new int[0] : value.clone();
    }

    private static boolean[] clone(boolean[] value) {
        return value == null ? new boolean[0] : value.clone();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
