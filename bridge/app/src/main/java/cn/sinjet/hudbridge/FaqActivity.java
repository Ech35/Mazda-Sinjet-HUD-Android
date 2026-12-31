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
        if(Build.VERSION.SDK_INT>=35){
            // Keep the first card and final actions outside Android 15 system bars.
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return insets;
            });
        }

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

        content.addView(faqCard("如何使用原厂 SA0？",
                "原厂保留拓展区三个开关关闭即可。保存并启用后，在同一安卓设备打开高德车机版开始导航。设置只在保存后生效。"));
        content.addView(faqCard("为什么路线条只有蓝灰两色？",
                "灰色表示已行驶，蓝色表示未知，绿、黄、红、深红依次表示畅通、缓行、拥堵、严重拥堵。高德路况短暂缺失时沿用上次颜色，满 25 秒没有有效更新才退回蓝灰。重新规划成功或在本应用关闭实时路况时清除旧颜色。"));
        content.addView(faqCard("什么情况下会显示终点旗帜？",
                "与 1.5 一样，高德发出终点动作时才转发旗帜。收到到达或结束状态后立即清屏。若高德没有提前发出终点动作，可能直接回到仪表盘。"));
        content.addView(faqCard("时间、限速和车道如何显示？",
                "剩余时间取整分钟，优先使用高德到达时刻，缺失时按手机本地时间和剩余秒数估算。没有限速就清空。超过六条时尽量保留推荐车道，箭头无法准确表达时清空并按设置提醒。请以道路实际标志为准。"));
        content.addView(faqCard(
                "为什么保存后看不到运行界面？",
                "保存后设置页会从安卓系统的最近任务中移除，但前台服务和通知仍会继续运行。需要修改设置时，可点击桌面图标或通知中的“设置”。"));
        content.addView(faqCard(
                "怎样避免安卓系统清理后台？",
                "请在安卓系统的应用启动或电池管理中允许自启动、关联启动和后台活动，并把马自达HUD的电池优化设为“不限制”。不同品牌手机的入口名称可能略有不同。"));
        content.addView(faqCard(
                "为什么需要定位与附近设备权限？",
                "Android 11 及更早版本把 BLE 扫描归入定位权限；Android 12 及更新版本改为“附近设备”蓝牙权限。Android 10 和 11 若只能在前台搜到 HUD，可按需授权后台搜索。应用不读取地理位置。"));
        content.addView(faqCard(
                "为什么不再设置 CarLife 盒子的 Wi-Fi？",
                "Jovi InCar 可通过系统管理的无线链路连接盒子，该链路不一定显示为普通 Wi-Fi 网络。后台服务等待高德导航开始再连接 HUD，不读取 Wi-Fi，也不检测高德运行服务。"));
        content.addView(faqCard(
                "HUD 是怎样扫描和重试的？",
                "待命时不扫描。高德开始导航或收到有效引导后连接。首次按名称搜索，写入通道就绪后记住地址。下次先直连，失败后只扫描已记忆的设备。搜索最多 15 秒，失败后按 5、10、20、30 秒间隔继续，导航中断线会先等 1.5 秒尝试恢复。导航结束后取消未完成的连接和重试。连续 5 分钟没有新引导时暂停重试，等新引导再继续。"));
        content.addView(faqCard("搜索、重新连接和忘记设备有什么区别？",
                "未导航时也可手动连接，失败后不循环重试。搜索 HUD 会重新扫描，已连接时不打断。重新连接会断开旧连接再尝试。忘记设备会断开连接、关闭拓展功能，并暂停自动连接。换设备后请点搜索 HUD 或保存并启用。"));
        content.addView(faqCard(
                "什么时候会向高德发送 10062？",
                "服务启动和保存设置时都不会查询。只有 HUD 蓝牙连接、服务发现及写入通道全部准备成功后，应用才发送一次 10062，用于补取当前导航诱导数据。"));
        content.addView(faqCard(
                "模拟导航很快时会补播旧画面吗？",
                "不会。高德短时间重复或快速改变诱导数据时，应用会在尚未写入的转向距离、道路名、摄像头、限速和车道帧中按类型只保留最新一帧。已经交给蓝牙系统的当前帧无法撤回，但随后会直接投送最新状态，不再把整串历史画面依次补完。普通非导航控制帧仍保持原有先后顺序。"));
        content.addView(faqCard(
                "高德退出后为什么 HUD 蓝牙仍然连接？",
                "这是本版本的预期行为。HUD 一旦连接成功会继续保持连接；高德结束导航时应用会清除 HUD 导航画面，但不会主动断开 HUD。空闲时如果断线，等下次导航再连接。HUD 已连接或正在连接时，后续导航广播也不会重复触发扫描。点击“结束后台运行”即可断开并停止重试。"));
        content.addView(faqCard(
                "HUD 一直无法自动连接怎么办？",
                "先确认车载助手或另一部手机没有占用 HUD 蓝牙，并确认 HUD 已通电且正在广播，再观察通知中的连接状态。仍无法恢复时，先点“重新连接”，更换 HUD 再用“忘记设备”。"));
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
