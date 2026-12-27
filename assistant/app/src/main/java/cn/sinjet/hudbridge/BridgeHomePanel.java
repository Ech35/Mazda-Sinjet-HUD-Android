package cn.sinjet.hudbridge;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Bridge-style home page: the familiar light iOS shell owns app actions and HUD state,
 * while the existing Soul Red instrument view is embedded as the primary content.
 */
@SuppressLint({"SetTextI18n", "ViewConstructor"})
final class BridgeHomePanel extends LinearLayout {
    interface Actions {
        void onOpenSettings();
        void onScanNow();
    }

    private static final int PAGE_BG = Color.rgb(242, 242, 247);
    private static final int CARD_BG = Color.WHITE;
    private static final int LABEL = Color.rgb(28, 28, 30);
    private static final int SECONDARY = Color.rgb(110, 110, 115);
    private static final int SEPARATOR = Color.rgb(229, 229, 234);
    private static final int IOS_BLUE = Color.rgb(0, 122, 255);
    private static final int IOS_GREEN = Color.rgb(52, 199, 89);
    private static final int IOS_ORANGE = Color.rgb(255, 149, 0);

    private final Actions actions;
    private final DashboardView dashboard;
    private final View hudDot;
    private final TextView hudStatus;
    private final LinearLayout hudPill;

    BridgeHomePanel(Context context, Actions actions) {
        super(context);
        this.actions = actions;
        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        boolean compact = screenWidthDp > 0 && screenWidthDp < 720;
        boolean tiny = screenWidthDp > 0 && screenWidthDp < 600;
        int outerHorizontal = tiny ? 8 : compact ? 10 : 16;
        int outerTop = compact ? 8 : 12;
        int heroHorizontal = tiny ? 6 : compact ? 8 : 14;
        int logoSize = tiny ? 38 : compact ? 44 : 58;
        int buttonHeight = tiny ? 38 : compact ? 40 : 44;
        setOrientation(VERTICAL);
        setPadding(dp(outerHorizontal), dp(outerTop), dp(outerHorizontal),
                dp(compact ? 9 : 14));
        setBackgroundColor(PAGE_BG);

        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(heroHorizontal), dp(compact ? 7 : 10),
                dp(tiny ? 6 : compact ? 8 : 12), dp(compact ? 7 : 10));
        hero.setBackground(roundRect(CARD_BG, 22, SEPARATOR));
        hero.setElevation(dp(2));

        ImageView logo = new ImageView(context);
        logo.setImageResource(R.drawable.ic_launcher_kodo);
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setBackground(roundRect(Color.TRANSPARENT, 15, Color.TRANSPARENT));
        logo.setClipToOutline(true);
        LayoutParams logoParams = new LayoutParams(dp(logoSize), dp(logoSize));
        logoParams.setMarginEnd(dp(tiny ? 6 : compact ? 8 : 13));
        hero.addView(logo, logoParams);

        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(VERTICAL);
        titles.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("马自达助手", tiny ? 19 : compact ? 21 : 25,
                LABEL, Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(title);
        TextView subtitle = text("车机版导航 · 信界 HUD", 14, SECONDARY, Typeface.NORMAL);
        subtitle.setPadding(0, dp(2), 0, 0);
        if (!compact) titles.addView(subtitle);
        hero.addView(titles, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        hudPill = new LinearLayout(context);
        hudPill.setGravity(Gravity.CENTER_VERTICAL);
        hudPill.setPadding(dp(tiny ? 7 : compact ? 9 : 12), 0,
                dp(tiny ? 7 : compact ? 9 : 12), 0);
        hudPill.setBackground(roundRect(Color.rgb(247, 247, 250), 14, SEPARATOR));
        hudDot = new View(context);
        hudDot.setBackground(roundRect(IOS_ORANGE, 99, Color.TRANSPARENT));
        hudPill.addView(hudDot, new LayoutParams(dp(compact ? 7 : 8), dp(compact ? 7 : 8)));
        hudStatus = text("HUD 准备中", compact ? 12 : 13, LABEL, Typeface.BOLD);
        hudStatus.setSingleLine(true);
        hudStatus.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams statusTextParams = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusTextParams.setMarginStart(dp(compact ? 6 : 8));
        hudPill.addView(hudStatus, statusTextParams);
        LayoutParams pillParams = new LayoutParams(
                dp(tiny ? 110 : compact ? 132 : 158), dp(tiny ? 38 : compact ? 40 : 42));
        pillParams.setMarginEnd(dp(tiny ? 5 : compact ? 6 : 10));
        hero.addView(hudPill, pillParams);

        TextView scan = button("立即扫描", IOS_BLUE, Color.WHITE);
        scan.setOnClickListener(v -> {
            if (this.actions != null) this.actions.onScanNow();
        });
        LayoutParams scanParams = new LayoutParams(
                dp(tiny ? 78 : compact ? 90 : 112), dp(buttonHeight));
        scanParams.setMarginEnd(dp(tiny ? 5 : compact ? 6 : 9));
        hero.addView(scan, scanParams);

        TextView settings = button("设置", Color.rgb(239, 239, 244), IOS_BLUE);
        settings.setOnClickListener(v -> {
            if (this.actions != null) this.actions.onOpenSettings();
        });
        hero.addView(settings, new LayoutParams(
                dp(tiny ? 56 : compact ? 64 : 82), dp(buttonHeight)));

        addView(hero, new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout instrumentCard = new FrameLayout(context);
        instrumentCard.setBackground(roundRect(Color.rgb(5, 5, 7), 22, Color.TRANSPARENT));
        instrumentCard.setClipToOutline(true);
        instrumentCard.setElevation(dp(3));
        LayoutParams instrumentParams = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        instrumentParams.topMargin = dp(compact ? 8 : 12);
        addView(instrumentCard, instrumentParams);

        dashboard = new DashboardView(context, null, true);
        instrumentCard.addView(dashboard, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void setVehicleSnapshot(VehicleSnapshot value) {
        dashboard.setVehicleSnapshot(value);
    }

    void setHudState(String state, boolean ready) {
        String value = state == null || state.trim().isEmpty() ? "HUD 准备中" : state.trim();
        dashboard.setHudState(value, ready);
        hudDot.setBackground(roundRect(ready ? IOS_GREEN : IOS_ORANGE,
                99, Color.TRANSPARENT));
        hudStatus.setText(ready ? "HUD 已连接" : compactState(value));
        hudPill.setBackground(roundRect(
                ready ? Color.rgb(238, 249, 241) : Color.rgb(247, 247, 250),
                14, ready ? Color.rgb(205, 235, 213) : SEPARATOR));
    }

    void setActive(boolean value) {
        dashboard.setActive(value);
    }

    private TextView button(String value, int fill, int color) {
        TextView out = text(value, 14, color, Typeface.BOLD);
        out.setGravity(Gravity.CENTER);
        out.setClickable(true);
        out.setFocusable(true);
        out.setBackground(new RippleDrawable(
                ColorStateList.valueOf(Color.argb(54, 255, 255, 255)),
                roundRect(fill, 14, Color.TRANSPARENT), null));
        return out;
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView out = new TextView(getContext());
        out.setText(value);
        out.setTextSize(sp);
        out.setTextColor(color);
        out.setTypeface(Typeface.create("sans-serif", style));
        out.setIncludeFontPadding(false);
        return out;
    }

    private GradientDrawable roundRect(int color, int radius, int border) {
        GradientDrawable out = new GradientDrawable();
        out.setColor(color);
        out.setCornerRadius(dp(radius));
        if (border != Color.TRANSPARENT) out.setStroke(dp(1), border);
        return out;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String compactState(String value) {
        if (value.contains("扫描")) return "正在扫描 HUD";
        if (value.contains("连接")) return "正在连接 HUD";
        if (value.contains("权限") || value.contains("定位")) return "需要权限";
        if (value.contains("未开启")) return "请开启蓝牙";
        if (value.contains("断开")) return "HUD 已断开";
        return value.length() > 10 ? value.substring(0, 10) : value;
    }
}
