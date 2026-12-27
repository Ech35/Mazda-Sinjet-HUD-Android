package cn.sinjet.hudbridge;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Low-frequency bridge options moved off the vehicle-data home page. */
@SuppressLint("SetTextI18n")
public final class ConfigActivity extends Activity {
    private static final int PERMISSION_REQUEST = 2233;
    private static final int IOS_BLUE = Color.rgb(0, 122, 255);
    private static final int IOS_RED = Color.rgb(255, 59, 48);
    private static final int IOS_GREEN = Color.rgb(52, 199, 89);
    private static final int SOUL_RED = Color.rgb(155, 16, 38);

    private int PAGE_BG;
    private int CARD_BG;
    private int LABEL;
    private int SECONDARY;
    private int SEPARATOR;
    private int CHOICE_BG;
    private boolean nightTheme;

    private Switch startOnBoot;
    private Switch vehicleDashboard;
    private Switch overspeedWarning;
    private LinearLayout overspeedThresholdRow;
    private final TextView[] overspeedThresholdChoices = new TextView[5];
    private int selectedOverspeedThreshold;
    private TextView themeAuto;
    private TextView themeDay;
    private TextView themeNight;
    private int selectedThemeMode = BridgePrefs.THEME_AUTO;
    private TextView permissionStatus;
    private TextView serviceStatus;
    private boolean permissionRequestInFlight;
    private boolean saveAfterPermission;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyPalette(BridgePrefs.effectiveNight(this));
        configureSystemBars();
        setContentView(buildView());
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    private View buildView() {
        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        boolean compact = screenWidthDp > 0 && screenWidthDp < 720;
        boolean tiny = screenWidthDp > 0 && screenWidthDp < 600;
        selectedThemeMode = BridgePrefs.themeMode(this);
        selectedOverspeedThreshold = BridgePrefs.overspeedThreshold(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAGE_BG);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(tiny ? 10 : compact ? 12 : 22), dp(compact ? 10 : 16),
                dp(tiny ? 10 : compact ? 12 : 22), dp(compact ? 16 : 24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = button("‹  车辆仪表", Color.TRANSPARENT, IOS_BLUE);
        back.setOnClickListener(v -> closeSettings());
        header.addView(back, new LinearLayout.LayoutParams(
                dp(tiny ? 82 : compact ? 96 : 132), dp(compact ? 40 : 44)));
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.addView(text("HUD 桥接设置", tiny ? 18 : compact ? 21 : 26,
                LABEL, Typeface.BOLD));
        TextView subtitle = text("马自达助手 " + currentVersionName() + " · 桥接核心 1.5.0", 13,
                SECONDARY, Typeface.NORMAL);
        subtitle.setPadding(0, dp(3), 0, 0);
        if (!compact) titleBox.addView(subtitle);
        header.addView(titleBox, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView grant = button("授权蓝牙与定位", SOUL_RED, Color.WHITE);
        grant.setOnClickListener(v -> requestNeededPermissions());
        header.addView(grant, new LinearLayout.LayoutParams(
                dp(tiny ? 112 : compact ? 128 : 150), dp(compact ? 40 : 44)));
        content.addView(header);
        content.addView(space(15));

        LinearLayout columns = new LinearLayout(this);
        columns.setOrientation(compact ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        columns.setBaselineAligned(false);
        content.addView(columns, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout left = verticalColumn();
        LinearLayout right = verticalColumn();
        LinearLayout.LayoutParams leftParams = compact
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!compact) leftParams.setMarginEnd(dp(7));
        columns.addView(left, leftParams);
        LinearLayout.LayoutParams rightParams = compact
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!compact) rightParams.setMarginStart(dp(7));
        columns.addView(right, rightParams);

        LinearLayout status = card();
        status.addView(section("当前状态"));
        serviceStatus = valueText("检查中");
        status.addView(row("导航后台", serviceStatus));
        status.addView(divider());
        permissionStatus = valueText("检查中");
        status.addView(row("蓝牙与定位权限", permissionStatus));
        status.addView(divider());
        TextView trigger = text("有效高德导航广播会触发 HUD 扫描；首页打开时则为读取车辆数据主动连接。",
                13, SECONDARY, Typeface.NORMAL);
        trigger.setLineSpacing(0, 1.12f);
        status.addView(trigger);
        left.addView(status, cardParams());

        LinearLayout behavior = card();
        behavior.addView(section("后台与仪表"));
        startOnBoot = createSwitch();
        behavior.addView(switchRow("开机自动启动", "重启手机后恢复导航广播监听", startOnBoot));
        behavior.addView(divider());
        vehicleDashboard = createSwitch();
        behavior.addView(switchRow("首页读取车辆数据",
                "只在车辆仪表首页可见时请求 HUD Page 0 数据", vehicleDashboard));
        behavior.addView(space(13));
        TextView save = button("保存并启用导航后台", SOUL_RED, Color.WHITE);
        save.setOnClickListener(v -> saveAndStart());
        behavior.addView(save, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        left.addView(behavior, cardParams());

        LinearLayout overspeed = card();
        overspeed.addView(section("超速提醒"));
        overspeedWarning = createSwitch();
        overspeed.addView(switchRow("超速红框闪烁",
                "超过道路限速及所选余量时，仅在导航内容窗内侧闪烁", overspeedWarning));
        overspeed.addView(divider());
        overspeedThresholdRow = verticalColumn();
        overspeedThresholdRow.addView(text("触发余量", 13, SECONDARY, Typeface.BOLD));
        overspeedThresholdRow.addView(space(9));
        LinearLayout thresholdChoices = new LinearLayout(this);
        thresholdChoices.setOrientation(LinearLayout.HORIZONTAL);
        int[] thresholds = {0, 10, 20, 30, 50};
        for (int i = 0; i < thresholds.length; i++) {
            int threshold = thresholds[i];
            TextView choice = overspeedThresholdChoice(threshold + "%", threshold);
            overspeedThresholdChoices[i] = choice;
            addThemeChoice(thresholdChoices, choice, i == 0 ? 0 : 3,
                    i == thresholds.length - 1 ? 0 : 3);
        }
        overspeedThresholdRow.addView(thresholdChoices, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        overspeed.addView(overspeedThresholdRow);
        left.addView(overspeed, cardParams());

        LinearLayout appearance = card();
        appearance.addView(section("日夜显示"));
        TextView appearanceCopy = text("自动模式跟随高德车机版昼夜广播；也可以固定为白天或夜间仪表。",
                13, SECONDARY, Typeface.NORMAL);
        appearanceCopy.setLineSpacing(0, 1.12f);
        appearance.addView(appearanceCopy);
        appearance.addView(space(12));
        LinearLayout themeChoices = new LinearLayout(this);
        themeChoices.setOrientation(LinearLayout.HORIZONTAL);
        themeAuto = themeChoice("自动跟随", BridgePrefs.THEME_AUTO);
        themeDay = themeChoice("白天", BridgePrefs.THEME_DAY);
        themeNight = themeChoice("夜间", BridgePrefs.THEME_NIGHT);
        addThemeChoice(themeChoices, themeAuto, 0, 5);
        addThemeChoice(themeChoices, themeDay, 5, 5);
        addThemeChoice(themeChoices, themeNight, 5, 0);
        appearance.addView(themeChoices, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        right.addView(appearance, cardParams());

        LinearLayout maintenance = card();
        maintenance.addView(section("连接维护"));
        TextView scan = actionRow("立即开始扫描", "重新获得 12 次扫描机会", IOS_BLUE);
        scan.setOnClickListener(v -> startScanNow());
        maintenance.addView(scan);
        maintenance.addView(divider());
        TextView forget = actionRow("清除已记忆的 HUD", "下次重新识别 HUD 蓝牙设备", SOUL_RED);
        forget.setOnClickListener(v -> {
            BridgePrefs.get(this).edit().remove(BridgePrefs.KEY_HUD_MAC).apply();
            Toast.makeText(this, "已清除，下次扫描将重新识别 HUD", Toast.LENGTH_SHORT).show();
        });
        maintenance.addView(forget);
        maintenance.addView(divider());
        TextView faq = actionRow("常见问题", "后台、权限、扫描、车辆数据与日志说明", LABEL);
        faq.setOnClickListener(v -> startActivity(new Intent(this, FaqActivity.class)));
        maintenance.addView(faq);
        right.addView(maintenance, cardParams());

        LinearLayout stopCard = card();
        stopCard.addView(section("结束运行"));
        TextView stopCopy = text("停止导航监听、车辆数据和 HUD 蓝牙，并从通知栏移除服务。",
                13, SECONDARY, Typeface.NORMAL);
        stopCard.addView(stopCopy);
        stopCard.addView(space(12));
        TextView stop = button("停止全部后台服务", IOS_RED, Color.WHITE);
        stop.setOnClickListener(v -> stopBridge());
        stopCard.addView(stop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        right.addView(stopCard, cardParams());

        SharedPreferences prefs = BridgePrefs.get(this);
        startOnBoot.setChecked(prefs.getBoolean(BridgePrefs.KEY_BOOT, true));
        vehicleDashboard.setChecked(prefs.getBoolean(BridgePrefs.KEY_VEHICLE_DASHBOARD, true));
        overspeedWarning.setChecked(BridgePrefs.isOverspeedWarningEnabled(this));
        overspeedWarning.setOnCheckedChangeListener((buttonView, isChecked) ->
                updateOverspeedVisibility());
        updateOverspeedVisibility();
        return scroll;
    }

    private void saveAndStart() {
        if (!PermissionCompat.hasHudScanPermissions(this)) {
            saveAfterPermission = true;
            requestNeededPermissions();
            Toast.makeText(this, PermissionCompat.missingHudPermissionLabel(this),
                    Toast.LENGTH_LONG).show();
            return;
        }
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_BOOT, startOnBoot.isChecked())
                .putBoolean(BridgePrefs.KEY_VEHICLE_DASHBOARD, vehicleDashboard.isChecked())
                .putInt(BridgePrefs.KEY_THEME_MODE, selectedThemeMode)
                .putBoolean(BridgePrefs.KEY_OVERSPEED_WARNING, overspeedWarning.isChecked())
                .putInt(BridgePrefs.KEY_OVERSPEED_THRESHOLD, selectedOverspeedThreshold)
                .apply();
        if (startBridge(BridgeService.ACTION_RELOAD)) {
            Toast.makeText(this, "设置已保存，导航后台正在运行", Toast.LENGTH_SHORT).show();
            finishSettingsTask();
        }
    }

    /**
     * A notification action can launch this page as the root of a fresh task.
     * In that case there is no DashboardActivity underneath whose Back handler
     * can confirm the foreground bridge before removing the UI. Reuse the same
     * foreground-first exit contract here, while preserving the normal
     * settings-to-dashboard Back behaviour when this page is not the task root.
     */
    private void closeSettings() {
        if (!isTaskRoot()) {
            finish();
            return;
        }
        if (BridgePrefs.isServiceEnabled(this)) {
            if (!PermissionCompat.hasHudScanPermissions(this)) {
                requestNeededPermissions();
                Toast.makeText(this, "允许蓝牙与定位权限后即可转入后台",
                        Toast.LENGTH_LONG).show();
                return;
            }
            if (!startBridge(BridgeService.ACTION_RELOAD)) return;
            BridgeLog.i(this, "SETTINGS_ROOT_EXIT_TO_BACKGROUND via foreground-first flow");
            Toast.makeText(this, "导航桥接已转入后台运行", Toast.LENGTH_SHORT).show();
        }
        finishSettingsTask();
    }

    private void finishSettingsTask() {
        if (isTaskRoot()) finishAndRemoveTask();
        else finish();
    }

    @Override public void onBackPressed() {
        closeSettings();
    }

    private void startScanNow() {
        if (!PermissionCompat.hasHudScanPermissions(this)) {
            requestNeededPermissions();
            Toast.makeText(this, PermissionCompat.missingHudPermissionLabel(this),
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (startBridge(BridgeService.ACTION_SCAN_NOW)) {
            Toast.makeText(this, "已请求立即扫描 HUD", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean startBridge(String action) {
        BridgePrefs.setServiceEnabled(this, true);
        Intent service = new Intent(this, BridgeService.class).setAction(action);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            return true;
        } catch (RuntimeException error) {
            BridgeLog.e(this, "Cannot start bridge from settings action=" + action, error);
            Toast.makeText(this, "后台启动失败：" + error.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void stopBridge() {
        BridgePrefs.setServiceEnabled(this, false);
        try {
            if (BridgeService.isRunning()) {
                startService(new Intent(this, BridgeService.class)
                        .setAction(BridgeService.ACTION_STOP));
            } else {
                stopService(new Intent(this, BridgeService.class));
            }
        } catch (RuntimeException error) {
            stopService(new Intent(this, BridgeService.class));
            BridgeLog.e(this, "Cannot stop bridge", error);
        }
        Toast.makeText(this, "马自达助手后台已停止", Toast.LENGTH_LONG).show();
        finishAffinity();
    }

    private void requestNeededPermissions() {
        if (permissionRequestInFlight) return;
        List<String> permissions = PermissionCompat.missingRuntimePermissions(this, true);
        if (permissions.isEmpty()) {
            refreshStatus();
            return;
        }
        permissionRequestInFlight = true;
        requestPermissions(permissions.toArray(new String[0]), PERMISSION_REQUEST);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                                     int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != PERMISSION_REQUEST) return;
        permissionRequestInFlight = false;
        refreshStatus();
        if (saveAfterPermission && PermissionCompat.hasHudScanPermissions(this)) {
            saveAfterPermission = false;
            saveAndStart();
        } else {
            saveAfterPermission = false;
        }
    }

    private void refreshStatus() {
        if (permissionStatus != null) {
            boolean granted = PermissionCompat.hasHudScanPermissions(this);
            permissionStatus.setText(granted ? "已允许" : PermissionCompat.missingHudPermissionLabel(this));
            permissionStatus.setTextColor(granted ? IOS_GREEN : IOS_RED);
        }
        if (serviceStatus != null) {
            serviceStatus.setText(BridgeService.isRunning() ? "正在运行" : "已停止");
            serviceStatus.setTextColor(BridgeService.isRunning() ? IOS_GREEN : SECONDARY);
        }
    }

    private TextView themeChoice(String label, int mode) {
        TextView out = text(label, 14, LABEL, Typeface.BOLD);
        out.setGravity(Gravity.CENTER);
        out.setClickable(true);
        out.setFocusable(true);
        out.setOnClickListener(v -> selectThemeMode(mode));
        updateThemeChoice(out, selectedThemeMode == mode);
        return out;
    }

    private TextView overspeedThresholdChoice(String label, int threshold) {
        TextView out = text(label, 13, LABEL, Typeface.BOLD);
        out.setGravity(Gravity.CENTER);
        out.setClickable(true);
        out.setFocusable(true);
        out.setOnClickListener(v -> selectOverspeedThreshold(threshold));
        updateOverspeedThresholdChoice(out, selectedOverspeedThreshold == threshold);
        return out;
    }

    private void selectOverspeedThreshold(int threshold) {
        selectedOverspeedThreshold = BridgePrefs.sanitizeOverspeedThreshold(threshold);
        int[] thresholds = {0, 10, 20, 30, 50};
        for (int i = 0; i < overspeedThresholdChoices.length; i++) {
            updateOverspeedThresholdChoice(overspeedThresholdChoices[i],
                    selectedOverspeedThreshold == thresholds[i]);
        }
    }

    private void updateOverspeedThresholdChoice(TextView view, boolean selected) {
        if (view == null) return;
        view.setTextColor(selected ? Color.WHITE : LABEL);
        int fill = selected ? SOUL_RED : CHOICE_BG;
        view.setBackground(ripple(fill,
                selected ? Color.argb(48, 255, 255, 255) : Color.argb(28, 0, 0, 0), 12));
    }

    private void updateOverspeedVisibility() {
        if (overspeedThresholdRow != null && overspeedWarning != null) {
            overspeedThresholdRow.setVisibility(
                    overspeedWarning.isChecked() ? View.VISIBLE : View.GONE);
        }
    }

    private void addThemeChoice(LinearLayout parent, TextView child,
                                int marginStart, int marginEnd) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        params.setMarginStart(dp(marginStart));
        params.setMarginEnd(dp(marginEnd));
        parent.addView(child, params);
    }

    private void selectThemeMode(int mode) {
        selectedThemeMode = mode;
        BridgePrefs.setThemeMode(this, mode);
        if (mode == BridgePrefs.THEME_AUTO && BridgeService.isRunning()) {
            startBridge(BridgeService.ACTION_RELOAD);
        }
        boolean targetNight = BridgePrefs.effectiveNight(this);
        if (targetNight != nightTheme) {
            recreate();
            return;
        }
        updateThemeChoice(themeAuto, mode == BridgePrefs.THEME_AUTO);
        updateThemeChoice(themeDay, mode == BridgePrefs.THEME_DAY);
        updateThemeChoice(themeNight, mode == BridgePrefs.THEME_NIGHT);
    }

    private void updateThemeChoice(TextView view, boolean selected) {
        if (view == null) return;
        view.setTextColor(selected ? Color.WHITE : LABEL);
        int fill = selected ? SOUL_RED : CHOICE_BG;
        view.setBackground(ripple(fill,
                selected ? Color.argb(48, 255, 255, 255) : Color.argb(28, 0, 0, 0), 12));
    }

    private LinearLayout verticalColumn() {
        LinearLayout out = new LinearLayout(this);
        out.setOrientation(LinearLayout.VERTICAL);
        return out;
    }

    private LinearLayout card() {
        LinearLayout out = verticalColumn();
        out.setPadding(dp(17), dp(14), dp(17), dp(14));
        out.setBackground(roundRect(CARD_BG, 17));
        out.setElevation(dp(1));
        return out;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams out = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        out.bottomMargin = dp(13);
        return out;
    }

    private TextView section(String value) {
        TextView out = text(value, 13, SECONDARY, Typeface.BOLD);
        out.setLetterSpacing(0.04f);
        out.setPadding(0, 0, 0, dp(11));
        return out;
    }

    private LinearLayout row(String label, TextView value) {
        LinearLayout out = new LinearLayout(this);
        out.setGravity(Gravity.CENTER_VERTICAL);
        out.addView(text(label, 15, LABEL, Typeface.NORMAL),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        out.addView(value);
        return out;
    }

    private LinearLayout switchRow(String title, String subtitle, Switch toggle) {
        LinearLayout out = new LinearLayout(this);
        out.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = verticalColumn();
        labels.addView(text(title, 15, LABEL, Typeface.NORMAL));
        TextView sub = text(subtitle, 12, SECONDARY, Typeface.NORMAL);
        sub.setPadding(0, dp(4), dp(10), 0);
        labels.addView(sub);
        out.addView(labels, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        out.addView(toggle);
        return out;
    }

    private Switch createSwitch() {
        Switch out = new Switch(this);
        int[][] states = {new int[]{android.R.attr.state_checked}, new int[]{}};
        out.setThumbTintList(new ColorStateList(states, new int[]{Color.WHITE, Color.WHITE}));
        out.setTrackTintList(new ColorStateList(states,
                new int[]{IOS_GREEN, Color.rgb(199, 199, 204)}));
        return out;
    }

    private TextView actionRow(String title, String subtitle, int color) {
        TextView out = text(title + "\n" + subtitle, 15, color, Typeface.BOLD);
        out.setLineSpacing(dp(3), 1f);
        out.setPadding(dp(2), dp(4), dp(2), dp(4));
        out.setClickable(true);
        out.setFocusable(true);
        out.setBackground(ripple(Color.TRANSPARENT, Color.argb(24, 0, 122, 255), 10));
        return out;
    }

    private TextView button(String value, int fill, int color) {
        TextView out = text(value, 14, color, Typeface.BOLD);
        out.setGravity(Gravity.CENTER);
        out.setClickable(true);
        out.setFocusable(true);
        out.setBackground(ripple(fill, Color.argb(48, 255, 255, 255), 13));
        return out;
    }

    private TextView valueText(String value) {
        return text(value, 14, SECONDARY, Typeface.BOLD);
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView out = new TextView(this);
        out.setText(value);
        out.setTextSize(sp);
        out.setTextColor(color);
        out.setTypeface(Typeface.create("sans-serif", style));
        return out;
    }

    private View divider() {
        View out = new View(this);
        out.setBackgroundColor(SEPARATOR);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        params.topMargin = dp(11);
        params.bottomMargin = dp(11);
        out.setLayoutParams(params);
        return out;
    }

    private View space(int value) {
        View out = new View(this);
        out.setLayoutParams(new LinearLayout.LayoutParams(1, dp(value)));
        return out;
    }

    private GradientDrawable roundRect(int color, int radius) {
        GradientDrawable out = new GradientDrawable();
        out.setColor(color);
        out.setCornerRadius(dp(radius));
        return out;
    }

    private RippleDrawable ripple(int fill, int ripple, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(ripple), roundRect(fill, radius), null);
    }

    private void configureSystemBars() {
        Window window = getWindow();
        window.setStatusBarColor(PAGE_BG);
        window.setNavigationBarColor(PAGE_BG);
        int flags = 0;
        if (!nightTheme) {
            flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        window.getDecorView().setSystemUiVisibility(flags);
    }

    private void applyPalette(boolean night) {
        nightTheme = night;
        if (night) {
            PAGE_BG = Color.rgb(8, 8, 10);
            CARD_BG = Color.rgb(28, 28, 30);
            LABEL = Color.rgb(242, 242, 247);
            SECONDARY = Color.rgb(174, 174, 178);
            SEPARATOR = Color.rgb(58, 58, 60);
            CHOICE_BG = Color.rgb(44, 44, 46);
        } else {
            PAGE_BG = Color.rgb(242, 242, 247);
            CARD_BG = Color.WHITE;
            LABEL = Color.rgb(28, 28, 30);
            SECONDARY = Color.rgb(110, 110, 115);
            SEPARATOR = Color.rgb(229, 229, 234);
            CHOICE_BG = Color.rgb(232, 232, 237);
        }
    }

    private String currentVersionName() {
        try {
            String versionName = getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName;
            return versionName == null || versionName.isEmpty() ? "未知版本" : versionName;
        } catch (Exception ignored) {
            return "未知版本";
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
