package cn.sinjet.hudbridge;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Concise landscape help page for dashboard and bridge behaviour. */
public final class FaqActivity extends Activity {
    private static final int BG = Color.rgb(7, 7, 9);
    private static final int CARD = Color.rgb(22, 22, 25);
    private static final int TEXT = Color.rgb(245, 245, 247);
    private static final int SECONDARY = Color.rgb(151, 151, 158);
    private static final int RED = Color.rgb(238, 38, 72);

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        setContentView(build());
    }

    private ScrollView build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(18), dp(24), dp(28));
        scroll.addView(content);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("‹  返回", 15, RED, Typeface.BOLD);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setOnClickListener(v -> finish());
        header.addView(back, new LinearLayout.LayoutParams(dp(120), dp(44)));
        header.addView(text("常见问题", 25, TEXT, Typeface.BOLD));
        content.addView(header);

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.HORIZONTAL);
        grid.setBaselineAligned(false);
        content.addView(grid);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginEnd(dp(7));
        grid.addView(left, lp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rp.setMarginStart(dp(7));
        grid.addView(right, rp);

        left.addView(card("仪表何时读取车况？",
                "只有“首页读取车辆数据”已开启且车辆仪表首页仍在显示时，才启用HUD车况通道。进入首页时若HUD尚未连接会立即开启一轮扫描；进入二级设置或退出界面后停止车况读取，但独立的导航前台服务继续运行。"));
        left.addView(card("导航投送和车况读取会冲突吗？",
                "不会。导航使用 HUD 0x01 通道，车况使用 0x03 通道；两者共用同一个 GATT 连接和串行写入队列，避免两个蓝牙客户端争用 HUD。"));
        left.addView(card("为什么取消了方向显示？",
                "Jovi In Car 投屏环境不能稳定向应用转发手机姿态传感器，方向会停住或无效。为避免显示不可信的信息，方向模块及后台传感器监听已移除，原位置用于扩大中央时钟表盘。"));
        left.addView(card("为什么只保留 page 0？",
                "车辆数据固定使用 page 0，不再每 10 秒切到 page 1。连接 ECU 后会有限重发 page 0，收到首帧仪表数据即停止重发。首页只显示速度、转速、水温、燃油、电压，以及公共车身报文中的档位和异常提醒。"));
        left.addView(card("超速与转向闪烁何时触发？",
                "转向图标在高德显示“现在”或距下一动作小于500米时闪烁。超速红框只在导航/巡航提供有效限速且当前速度超过“限速+设定余量”时出现；红框仅包住内层导航内容窗，不会覆盖外围秒表点阵。"));

        right.addView(card("自动扫描与重试逻辑",
                "仪表首页激活，或收到有效高德车机版 10019=8/10、10001 诱导或 13012 车道数据时立即扫描。每次扫描 15 秒，失败等待 5 秒，单轮最多 12 次。新的有效导航广播或手动“立即扫描”可开启新一轮。"));
        right.addView(card("为什么不直接连已记忆的 HUD？",
                "记忆的 MAC 只用作扫描过滤。必须先扫描到 HUD 正在广播才发起连接，避免 HUD 断电时 Android 蓝牙栈长时间卡在“正在连接”。"));
        right.addView(card("为什么模拟导航快速变化时不补播旧画面？",
                "延续 1.5.0 的及时投送策略：未写入的转向、距离、道路名、摄像头、限速和车道帧按类型只保留最新一帧。车况 0x03 控制帧不参与这种替换。"));
        right.addView(card("界面关闭后后台如何运行？",
                "恢复桥接软件1.5.0的方式：在首页仍可见时先启动导航前台服务、关闭Page 0车况读取，再移除界面任务。因此退出后通知与导航监听继续存在，而车辆数据不会继续轮询。安卓设置中的“强行停止”以及厂商强力后台清理仍无法由应用自行绕过。"));
        right.addView(card("为什么快捷磁贴以前可能点不亮？",
                "旧合并版本把磁贴启动绑在界面/绑定服务上，容易在后台失败。现在恢复桥接软件1.5.0已经验证的直接前台服务启动方式；若系统明确拒绝，会打开真实首页，由可见页面完成启动。"));
        right.addView(card("为什么同时需要蓝牙与定位权限？",
                "Android 12及更新版本主要使用“附近设备”权限，但部分iQOO/OriginOS版本的BLE扫描仍与精确定位权限或定位服务联动。为保持与原桥接软件一致，新版会同时申请附近设备和精确定位；应用不读取轨迹，也不会上传定位数据。"));
        right.addView(card("日志会不会无限变大？",
                "不会。最多保留 2 个日志文件，每个不超过 512 KiB。当前路径：\n" + BridgeLog.file(this).getAbsolutePath()));
        return scroll;
    }

    private LinearLayout card(String question, String answer) {
        LinearLayout out = new LinearLayout(this);
        out.setOrientation(LinearLayout.VERTICAL);
        out.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable background = new GradientDrawable();
        background.setColor(CARD);
        background.setCornerRadius(dp(16));
        background.setStroke(dp(1), Color.rgb(52, 52, 57));
        out.setBackground(background);
        out.addView(text(question, 15, TEXT, Typeface.BOLD));
        TextView body = text(answer, 13, SECONDARY, Typeface.NORMAL);
        body.setPadding(0, dp(8), 0, 0);
        body.setLineSpacing(0, 1.13f);
        body.setTextIsSelectable(true);
        out.addView(body);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(12);
        out.setLayoutParams(p);
        return out;
    }

    private TextView text(String value, int size, int color, int style) {
        TextView out = new TextView(this);
        out.setText(value);
        out.setTextSize(size);
        out.setTextColor(color);
        out.setTypeface(Typeface.create("sans-serif", style));
        return out;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
