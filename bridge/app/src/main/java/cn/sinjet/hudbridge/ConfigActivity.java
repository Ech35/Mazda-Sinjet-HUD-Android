package cn.sinjet.hudbridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@SuppressLint("SetTextI18n")
public final class ConfigActivity extends Activity {
    private static final int PERMISSION_REQUEST = 2233;
    private static final int PAGE_BG = Color.rgb(242, 242, 247);
    private static final int CARD_BG = Color.WHITE;
    private static final int LABEL = Color.rgb(28, 28, 30);
    private static final int SECONDARY = Color.rgb(110, 110, 115);
    private static final int SEPARATOR = Color.rgb(229, 229, 234);
    private static final int IOS_BLUE = Color.rgb(0, 122, 255);
    private static final int IOS_RED = Color.rgb(255, 59, 48);
    private static final int IOS_GREEN = Color.rgb(52, 199, 89);

    private Switch startOnBoot;
    private TextView permissionStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        setTitle("马自达HUD");
        setContentView(buildView());
        requestNeededPermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionStatus();
    }

    private void configureSystemBars() {
        Window window = getWindow();
        window.setStatusBarColor(PAGE_BG);
        window.setNavigationBarColor(PAGE_BG);
        int systemUi = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) {
            systemUi |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        window.getDecorView().setSystemUiVisibility(systemUi);
    }

    private View buildView() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAGE_BG);
        scroll.setClipToPadding(false);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(22), dp(20), dp(36));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(2), 0, dp(2), dp(18));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher_mazda);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setClipToOutline(true);
        logo.setBackground(roundRect(Color.TRANSPARENT, 18));
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(70), dp(70));
        logoParams.setMarginEnd(dp(15));
        hero.addView(logo, logoParams);

        LinearLayout heroText = new LinearLayout(this);
        heroText.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("马自达HUD", 27, LABEL, Typeface.BOLD);
        TextView subtitle = text("车机版导航 · 信界 HUD", 15, SECONDARY, Typeface.NORMAL);
        subtitle.setPadding(0, dp(3), 0, 0);
        heroText.addView(title);
        heroText.addView(subtitle);
        hero.addView(heroText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(hero);

        content.addView(sectionTitle("当前状态"));
        LinearLayout statusCard = card();
        TextView triggerStatus = valueText("导航广播触发");
        triggerStatus.setTextColor(IOS_GREEN);
        statusCard.addView(infoRow("触发方式", triggerStatus, false));
        statusCard.addView(divider());
        permissionStatus = valueText("正在检查…");
        statusCard.addView(infoRow("运行权限", permissionStatus, false));
        content.addView(statusCard, cardParams());

        content.addView(sectionTitle("自动启用"));
        LinearLayout triggerCard = card();
        TextView triggerTitle = text("高德导航触发扫描", 16, LABEL, Typeface.BOLD);
        TextView triggerCopy = text(
                "后台仅常驻监听高德车机版广播，不做周期扫描。收到有效诱导、导航开始或车道数据且 HUD 未连接时立即扫描；失败后每隔 5 秒重试，单轮最多 12 次。",
                14, SECONDARY, Typeface.NORMAL);
        triggerCopy.setPadding(0, dp(7), 0, 0);
        triggerCopy.setLineSpacing(0, 1.12f);
        triggerCard.addView(triggerTitle);
        triggerCard.addView(triggerCopy);
        content.addView(triggerCard, cardParams());

        content.addView(sectionTitle("后台运行"));
        LinearLayout backgroundCard = card();
        startOnBoot = createSwitch();
        backgroundCard.addView(switchRow(
                "开机自动启动",
                "重启手机后恢复前台桥接服务",
                startOnBoot));
        content.addView(backgroundCard, cardParams());

        content.addView(sectionTitle("维护"));
        LinearLayout maintenanceCard = card();
        maintenanceCard.addView(text(
                "设备与运行控制",
                16, LABEL, Typeface.NORMAL));
        TextView forgetHud = actionButton(
                "清除已记忆的 HUD",
                IOS_RED,
                Color.argb(22, 255, 59, 48));
        forgetHud.setOnClickListener(v -> {
            BridgePrefs.get(this).edit().remove(BridgePrefs.KEY_HUD_MAC).apply();
            Toast.makeText(this, "已清除，下次触发时重新扫描", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams forgetParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        forgetParams.topMargin = dp(12);
        maintenanceCard.addView(forgetHud, forgetParams);

        TextView scanNow = actionButton(
                "立刻开始扫描",
                IOS_BLUE,
                Color.argb(24, 0, 122, 255));
        scanNow.setOnClickListener(v -> startScanNow());
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        scanParams.topMargin = dp(10);
        maintenanceCard.addView(scanNow, scanParams);

        TextView stop = actionButton(
                "结束后台运行",
                Color.WHITE,
                IOS_RED);
        stop.setOnClickListener(v -> stopBridge());
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        stopParams.topMargin = dp(10);
        maintenanceCard.addView(stop, stopParams);
        content.addView(maintenanceCard, cardParams());

        content.addView(sectionTitle("帮助"));
        LinearLayout helpCard = card();
        View faqEntry = navigationRow(
                "常见问题",
                "后台运行、权限、HUD 扫描与连接排查");
        faqEntry.setOnClickListener(v -> startActivity(new Intent(this, FaqActivity.class)));
        helpCard.addView(faqEntry);
        content.addView(helpCard, cardParams());

        TextView save = primaryButton("保存并启用");
        save.setOnClickListener(v -> saveAndStart());
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        saveParams.topMargin = dp(10);
        content.addView(save, saveParams);

        TextView footer = text(
                "版本 1.5.0 · 最新导航优先投射",
                12, Color.rgb(142, 142, 147), Typeface.NORMAL);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(16), 0, 0);
        content.addView(footer);

        SharedPreferences prefs = BridgePrefs.get(this);
        startOnBoot.setChecked(prefs.getBoolean(BridgePrefs.KEY_BOOT, true));
        return scroll;
    }

    private void saveAndStart() {
        if (!hasRequiredPermissions()) {
            requestNeededPermissions();
            Toast.makeText(this,
                    "请先允许蓝牙扫描所需权限",
                    Toast.LENGTH_LONG).show();
            return;
        }
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_BOOT, startOnBoot.isChecked())
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, false)
                .apply();
        Intent service = new Intent(this, BridgeService.class).setAction(BridgeService.ACTION_RELOAD);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            Toast.makeText(this, "已启用，正在等待高德导航广播", Toast.LENGTH_SHORT).show();
            finishAndRemoveTask();
        } catch (Exception error) {
            BridgeLog.e(this, "Cannot start bridge service", error);
            Toast.makeText(this, "启动失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stopBridge() {
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, true)
                .apply();
        Intent service = new Intent(this, BridgeService.class).setAction(BridgeService.ACTION_STOP);
        try {
            startService(service);
        } catch (Exception error) {
            stopService(new Intent(this, BridgeService.class));
            BridgeLog.e(this, "Cannot send manual stop action", error);
        }
        Toast.makeText(this, "后台运行已结束；再次“保存并启用”可恢复", Toast.LENGTH_LONG).show();
        finishAndRemoveTask();
    }

    private void startScanNow() {
        if (!hasRequiredPermissions()) {
            requestNeededPermissions();
            Toast.makeText(this, "请先允许蓝牙扫描所需权限", Toast.LENGTH_LONG).show();
            return;
        }
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, false)
                .apply();
        Intent service = new Intent(this, BridgeService.class)
                .setAction(BridgeService.ACTION_SCAN_NOW);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            Toast.makeText(this, "已请求立刻扫描 HUD", Toast.LENGTH_SHORT).show();
        } catch (Exception error) {
            BridgeLog.e(this, "Cannot request immediate HUD scan", error);
            Toast.makeText(this, "扫描启动失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private boolean hasRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestNeededPermissions() {
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            addIfMissing(permissions, Manifest.permission.BLUETOOTH_SCAN);
            addIfMissing(permissions, Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            addIfMissing(permissions, Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            addIfMissing(permissions, Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!permissions.isEmpty()) {
            requestPermissions(permissions.toArray(new String[0]), PERMISSION_REQUEST);
        }
    }

    private void addIfMissing(List<String> list, String permission) {
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            list.add(permission);
        }
    }

    private void refreshPermissionStatus() {
        if (permissionStatus == null) return;
        boolean granted = hasRequiredPermissions();
        permissionStatus.setText(granted ? "已允许" : "需要授权");
        permissionStatus.setTextColor(granted ? IOS_GREEN : IOS_RED);
    }

    @Override
    public void onBackPressed() {
        finishAndRemoveTask();
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(roundRect(CARD_BG, 16));
        card.setElevation(dp(1));
        return card;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        return params;
    }

    private TextView sectionTitle(String value) {
        TextView view = text(value.toUpperCase(Locale.getDefault()), 13, SECONDARY, Typeface.BOLD);
        view.setLetterSpacing(0.04f);
        view.setPadding(dp(4), dp(14), 0, dp(8));
        return view;
    }

    private LinearLayout infoRow(String label, TextView value, boolean multiline) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(multiline ? Gravity.TOP : Gravity.CENTER_VERTICAL);
        TextView left = text(label, 16, LABEL, Typeface.NORMAL);
        row.addView(left, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        value.setGravity(Gravity.END);
        row.addView(value);
        return row;
    }

    private LinearLayout switchRow(String title, String subtitle, Switch toggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = text(title, 16, LABEL, Typeface.NORMAL);
        TextView subtitleView = text(subtitle, 13, SECONDARY, Typeface.NORMAL);
        subtitleView.setPadding(0, dp(3), dp(12), 0);
        subtitleView.setLineSpacing(0, 1.08f);
        copy.addView(titleView);
        copy.addView(subtitleView);
        row.addView(copy, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(toggle);
        return row;
    }

    private Switch createSwitch() {
        Switch toggle = new Switch(this);
        toggle.setShowText(false);
        int[][] states = {
                new int[]{android.R.attr.state_checked},
                new int[]{}
        };
        toggle.setThumbTintList(new ColorStateList(states, new int[]{Color.WHITE, Color.WHITE}));
        toggle.setTrackTintList(new ColorStateList(
                states,
                new int[]{IOS_GREEN, Color.rgb(199, 199, 204)}));
        return toggle;
    }

    private TextView valueText(String value) {
        return text(value, 15, SECONDARY, Typeface.BOLD);
    }

    private TextView actionButton(String value, int textColor, int backgroundColor) {
        TextView view = text(value, 15, textColor, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setFocusable(true);
        view.setBackground(ripple(backgroundColor, Color.argb(32, 0, 122, 255), 12));
        return view;
    }

    private LinearLayout navigationRow(String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(3), 0, dp(3));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(ripple(Color.TRANSPARENT, Color.argb(18, 0, 0, 0), 8));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = text(title, 16, LABEL, Typeface.NORMAL);
        TextView subtitleView = text(subtitle, 13, SECONDARY, Typeface.NORMAL);
        subtitleView.setPadding(0, dp(3), dp(10), 0);
        copy.addView(titleView);
        copy.addView(subtitleView);
        row.addView(copy, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = text("›", 25, Color.rgb(174, 174, 178), Typeface.NORMAL);
        chevron.setGravity(Gravity.CENTER);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(44)));
        return row;
    }

    private TextView primaryButton(String value) {
        TextView view = text(value, 17, Color.WHITE, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setFocusable(true);
        view.setBackground(ripple(IOS_BLUE, Color.argb(64, 255, 255, 255), 15));
        view.setElevation(dp(1));
        return view;
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(Typeface.DEFAULT, style));
        return view;
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(SEPARATOR);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        params.topMargin = dp(13);
        params.bottomMargin = dp(13);
        line.setLayoutParams(params);
        return line;
    }

    private View spacer(int heightDp) {
        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return spacer;
    }

    private GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private RippleDrawable ripple(int fillColor, int rippleColor, int radiusDp) {
        return new RippleDrawable(
                ColorStateList.valueOf(rippleColor),
                roundRect(fillColor, radiusDp),
                null);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
