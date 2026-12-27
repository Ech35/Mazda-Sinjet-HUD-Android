package cn.sinjet.hudbridge;

import android.annotation.SuppressLint;
import android.app.Activity;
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
import android.widget.TextView;

@SuppressLint("SetTextI18n")
public final class FaqActivity extends Activity {
    private static final int PAGE_BG = Color.rgb(242, 242, 247);
    private static final int CARD_BG = Color.WHITE;
    private static final int LABEL = Color.rgb(28, 28, 30);
    private static final int SECONDARY = Color.rgb(110, 110, 115);
    private static final int IOS_BLUE = Color.rgb(0, 122, 255);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        setTitle("常见问题");
        setContentView(buildView());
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
        content.setPadding(dp(20), dp(14), dp(20), dp(36));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout navigation = new LinearLayout(this);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        navigation.setGravity(Gravity.CENTER_VERTICAL);
        navigation.setPadding(0, 0, 0, dp(17));

        TextView back = text("‹", 38, IOS_BLUE, Typeface.NORMAL);
        back.setGravity(Gravity.CENTER);
        back.setClickable(true);
        back.setFocusable(true);
        back.setContentDescription("返回");
        back.setBackground(ripple(Color.TRANSPARENT, Color.argb(24, 0, 122, 255), 20));
        back.setOnClickListener(v -> finish());
        navigation.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = text("常见问题", 27, LABEL, Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(dp(7));
        navigation.addView(title, titleParams);
        content.addView(navigation);

        content.addView(faqCard(
                "为什么保存后看不到运行界面？",
                "保存后设置页会从安卓系统的最近任务中移除，但前台服务和通知仍会继续运行。需要修改设置时，可点击桌面图标或通知中的“设置”。"));
        content.addView(faqCard(
                "怎样避免安卓系统清理后台？",
                "请在安卓系统的应用启动或电池管理中允许自启动、关联启动和后台活动，并把马自达HUD的电池优化设为“不限制”。不同品牌手机的入口名称可能略有不同。"));
        content.addView(faqCard(
                "为什么需要定位与附近设备权限？",
                "Android 11 及更早版本把 BLE 扫描归入定位权限；Android 12 及更新版本改为“附近设备”蓝牙权限。应用不再读取 Wi-Fi 名称，也不会上传定位数据。"));
        content.addView(faqCard(
                "为什么不再设置 CarLife 盒子的 Wi-Fi？",
                "Jovi InCar 可通过系统管理的无线链路连接盒子，该链路不一定显示为普通 Wi-Fi 网络。本版本常驻监听高德广播，但仅在收到有效导航数据后启动 HUD 蓝牙，不读取 Wi-Fi，也不检测高德运行服务。"));
        content.addView(faqCard(
                "HUD 是怎样扫描和重试的？",
                "启用后台桥接后只监听高德广播，不会定时扫描。只有 10019 状态 8/10、有效 10001 诱导数据或有效 13012 车道数据会触发自动扫描；10019=116、普通状态和清除广播不会触发。收到有效广播且 HUD 未连接时立即开始一轮：每次扫描持续 15 秒，失败后固定等待 5 秒，单轮最多尝试 12 次；一轮进行期间的连续广播不会重置次数。12 次全部失败后停止扫描，下一条有效广播或点击“立即扫描”会重新获得 12 次机会。已有记忆地址时只接受该地址，没有记忆时识别 Sinjet、FAWMazda、ChanganMazda。只有实际扫描到目标后才连接，不会在 HUD 未广播时盲连。"));
        content.addView(faqCard(
                "什么时候会向高德发送 10062？",
                "服务启动和保存设置时都不会查询。只有 HUD 蓝牙连接、服务发现及写入通道全部准备成功后，应用才发送一次 10062，用于补取当前导航诱导数据。"));
        content.addView(faqCard(
                "模拟导航很快时会补播旧画面吗？",
                "不会。高德短时间重复或快速改变诱导数据时，应用会在尚未写入的转向距离、道路名、摄像头、限速和车道帧中按类型只保留最新一帧。已经交给蓝牙系统的当前帧无法撤回，但随后会直接投送最新状态，不再把整串历史画面依次补完。普通非导航控制帧仍保持原有先后顺序。"));
        content.addView(faqCard(
                "高德退出后为什么 HUD 蓝牙仍然连接？",
                "这是本版本的预期行为。HUD 一旦连接成功会继续保持连接；高德结束导航时应用会清除 HUD 导航画面，但不会主动断开 HUD。HUD 已连接或正在连接时，后续导航广播也不会重复触发扫描。只有点击“结束后台运行”才会主动断开。"));
        content.addView(faqCard(
                "HUD 一直无法自动连接怎么办？",
                "先确认车载助手或另一部手机没有占用 HUD 蓝牙，并确认 HUD 已通电且正在广播，再观察通知中的连接状态。仍无法恢复时，可返回设置页清除已记忆的 HUD 后重新扫描。"));
        content.addView(faqCard(
                "日志会不会无限增长？",
                "不会。日志最多保留 2 个文件，每个不超过 512 KiB。当前日志位于：\n" +
                        BridgeLog.file(this).getAbsolutePath()));

        TextView footer = text("马自达HUD · 帮助与连接说明", 12,
                Color.rgb(142, 142, 147), Typeface.NORMAL);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(7), 0, 0);
        content.addView(footer);
        return scroll;
    }

    private LinearLayout faqCard(String question, String answer) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(15), dp(16), dp(15));
        card.setBackground(roundRect(CARD_BG, 16));
        card.setElevation(dp(1));

        TextView questionView = text(question, 16, LABEL, Typeface.BOLD);
        TextView answerView = text(answer, 14, SECONDARY, Typeface.NORMAL);
        answerView.setLineSpacing(0, 1.16f);
        answerView.setPadding(0, dp(9), 0, 0);
        answerView.setTextIsSelectable(true);
        card.addView(questionView);
        card.addView(answerView);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);
        return card;
    }

    private TextView text(String value, int sp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(Typeface.DEFAULT, style));
        return view;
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
