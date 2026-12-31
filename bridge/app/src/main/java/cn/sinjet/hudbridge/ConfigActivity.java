package cn.sinjet.hudbridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import java.io.FileInputStream;
import java.io.OutputStream;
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

    private static final int SAVE_LOG=2290;
    private final Bundle options=new Bundle();
    private final java.util.Map<String,Switch> switches=new java.util.LinkedHashMap<>();
    private final android.os.Handler ui=new android.os.Handler(android.os.Looper.getMainLooper());
    private TextView live;
    private final Runnable refresh=new Runnable(){
        @Override public void run(){
            live.setText(BridgeService.isRunning()?BridgeService.linkSummary+"  ·  "+BridgeService.routeSummary:"后台未启用");
            ui.postDelayed(this,1500);
        }
    };
    private Switch startOnBoot;
    private TextView permissionStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        setTitle("马自达HUD");
        if(savedInstanceState!=null)options.putAll(savedInstanceState);
        setContentView(buildView());
        requestNeededPermissions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionStatus();
        ui.removeCallbacks(refresh);
        refresh.run();
    }

    @Override protected void onPause(){ui.removeCallbacks(refresh);super.onPause();}

    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putAll(options);
        out.putBoolean(BridgePrefs.KEY_BOOT,startOnBoot.isChecked());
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

        LinearLayout panel=card();
        panel.setBackground(roundRect(Color.rgb(23,48,77),20));
        panel.setPadding(dp(18),dp(16),dp(18),dp(18));
        panel.addView(text("高德车机版   /   蓝牙投射",13,0xffa1ccf6,Typeface.BOLD));
        live=text("",17,Color.WHITE,Typeface.BOLD);
        live.setPadding(0,dp(8),0,dp(16));
        panel.addView(live);
        TextView save=primaryButton("保存并启用");
        save.setOnClickListener(v->saveAndStart());
        panel.addView(save,new LinearLayout.LayoutParams(-1,dp(50)));
        content.addView(panel,cardParams());

        content.addView(sectionTitle("导航显示"));
        LinearLayout nav=card();
        choice(nav,BridgePrefs.TOP,"顶部文字",BridgePrefs.TOP_LABELS,0,
                new String[]{"前方：人民大道","当前：中山路","剩余12.6公里","剩余25分钟","19:33到达",
                "25分钟 · 19:33到达","12.6km · 25min","右转：人民大道"});
        nav.addView(divider());
        choice(nav,BridgePrefs.ROUTE,"路线进度",BridgePrefs.ROUTE_LABELS,2,
                new String[]{"隐藏路线条","灰色已行驶，蓝色剩余","缺少路况时显示蓝灰进度"});
        toggle(nav,BridgePrefs.LONG_TURN,"远距离保留转向","超过 2 公里也显示下一动作",true);
        toggle(nav,BridgePrefs.LIMIT,"补充道路限速","优先显示电子眼限速，缺失时使用道路限速",true);
        toggle(nav,BridgePrefs.LANES,"车道短提示","超过六条或箭头无法完整显示时提醒",true);
        toggle(nav,BridgePrefs.EVENTS,"路线事件","提示路线更新结果和临近途经点",false);
        content.addView(nav,cardParams());

        content.addView(sectionTitle("拓展固件  ·  原厂请保持关闭"));
        LinearLayout extra=card();
        extra.addView(text("请确认 HUD 已支持对应功能。",13,SECONDARY,Typeface.NORMAL));
        toggle(extra,BridgePrefs.ICONS,"次世代转向图标","需要次世代图库，旧版补图固件不适用",false);
        toggle(extra,BridgePrefs.BOTTOM,"底部三栏","剩余时间、到达时刻和里程，需要 V2 文字通道",false);
        toggle(extra,BridgePrefs.CLOCK,"校准时钟","连接时同步手机时间，需 HUD 已开放时钟",false);
        content.addView(extra,cardParams());

        content.addView(sectionTitle("后台与连接"));
        LinearLayout statusCard = card();
        TextView triggerStatus = valueText("导航时自动连接");
        triggerStatus.setTextColor(IOS_GREEN);
        statusCard.addView(infoRow("连接方式", triggerStatus, false));
        statusCard.addView(divider());
        permissionStatus = valueText("正在检查…");
        statusCard.addView(infoRow("运行权限", permissionStatus, false));
        statusCard.addView(divider());
        if(Build.VERSION.SDK_INT==29 || Build.VERSION.SDK_INT==30){
            View background=navigationRow("后台蓝牙搜索授权","仅在后台搜不到 HUD 时需要，已记忆设备可先直连");
            background.setOnClickListener(v->{
                if(!hasRequiredPermissions()){requestNeededPermissions();return;}
                if(checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)==PackageManager.PERMISSION_GRANTED){
                    Toast.makeText(this,"已允许后台搜索",Toast.LENGTH_SHORT).show();
                    return;
                }
                new AlertDialog.Builder(this).setTitle("允许后台搜索 HUD")
                        .setMessage("此系统将后台蓝牙搜索归入定位权限。应用仅用它查找 HUD，不读取地理位置。可在应用权限中将位置设为始终允许，也可以跳过。")
                        .setNegativeButton("跳过",null)
                        .setPositiveButton("去设置",(d,w)->startActivity(new Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.parse("package:"+getPackageName())))).show();
            });
            statusCard.addView(background);
            statusCard.addView(divider());
        }
        startOnBoot=createSwitch();
        statusCard.addView(switchRow("开机自动启动","后台待命，高德开始导航后连接 HUD",startOnBoot));
        content.addView(statusCard,cardParams());

        content.addView(sectionTitle("维护"));
        LinearLayout maintenanceCard = card();
        View snapshot=navigationRow("诊断快照","查看广播计数、蓝牙状态和路线数据");
        snapshot.setOnClickListener(v->showSnapshot());
        maintenanceCard.addView(snapshot);
        maintenanceCard.addView(divider());
        View log=navigationRow("导出诊断日志","本地保存，可能含道路名和蓝牙地址");
        log.setOnClickListener(v->exportLog());
        maintenanceCard.addView(log);
        TextView forgetHud = actionButton(
                "忘记设备",
                IOS_RED,
                Color.argb(22, 255, 59, 48));
        forgetHud.setOnClickListener(v -> {
            SharedPreferences.Editor edit=BridgePrefs.get(this).edit().remove(BridgePrefs.KEY_HUD_MAC);
            for(String key:BridgePrefs.EXT_KEYS){
                options.putBoolean(key,false);
                switches.get(key).setChecked(false);
                edit.putBoolean(key,false);
            }
            edit.apply();
            if(BridgeService.isRunning())startService(new Intent(this,BridgeService.class).setAction(BridgeService.ACTION_FORGET));
            Toast.makeText(this, "已忘记设备，点击搜索 HUD 可重新连接", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams forgetParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        forgetParams.topMargin = dp(12);
        maintenanceCard.addView(forgetHud, forgetParams);

        TextView scanNow = actionButton(
                "搜索 HUD",
                IOS_BLUE,
                Color.argb(24, 0, 122, 255));
        scanNow.setOnClickListener(v -> requestLink(false));
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        scanParams.topMargin = dp(10);
        maintenanceCard.addView(scanNow, scanParams);
        TextView reconnect=actionButton("重新连接",IOS_BLUE,Color.argb(24,0,122,255));
        reconnect.setOnClickListener(v->requestLink(true));
        maintenanceCard.addView(reconnect,new LinearLayout.LayoutParams(scanParams));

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

        TextView apply = primaryButton("保存并启用");
        apply.setOnClickListener(v -> saveAndStart());
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
        saveParams.topMargin = dp(10);
        content.addView(apply, saveParams);

        TextView footer = text(
                "2.0.2a   ·   信界 SA0 导航桥接",
                12, Color.rgb(142, 142, 147), Typeface.NORMAL);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(16), 0, 0);
        content.addView(footer);

        SharedPreferences prefs = BridgePrefs.get(this);
        startOnBoot.setChecked(options.getBoolean(BridgePrefs.KEY_BOOT,prefs.getBoolean(BridgePrefs.KEY_BOOT,true)));
        return scroll;
    }

    private void choice(LinearLayout card,String key,String label,String[] labels,int def,String[] examples){
        int index=options.getInt(key,BridgePrefs.get(this).getInt(key,def));
        if(index<0 || index>=labels.length)index=def;
        options.putInt(key,index);
        LinearLayout row=navigationRow(label,"");
        TextView caption=(TextView)row.getTag();
        Runnable update=()->{
            int value=options.getInt(key);
            caption.setText(labels[value]+"  ·  "+examples[value]);
            caption.setTextColor(0xff185fac);
        };
        update.run();
        row.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(label)
                .setSingleChoiceItems(labels,options.getInt(key),(dialog,which)->{
                    options.putInt(key,which);update.run();dialog.dismiss();
                }).setNegativeButton("取消",null).show());
        card.addView(row);
    }

    private void toggle(LinearLayout card,String key,String title,String detail,boolean def){
        card.addView(divider());
        Switch sw=createSwitch();
        sw.setContentDescription(title);
        sw.setChecked(options.getBoolean(key,BridgePrefs.get(this).getBoolean(key,def)));
        switches.put(key,sw);
        options.putBoolean(key,sw.isChecked());
        sw.setOnCheckedChangeListener((button,value)->options.putBoolean(key,value));
        LinearLayout row=switchRow(title,detail,sw);
        row.setOnClickListener(v->sw.toggle());
        card.addView(row);
    }

    private void saveOptions(){
        SharedPreferences.Editor edit=BridgePrefs.get(this).edit();
        for(String key:switches.keySet())edit.putBoolean(key,options.getBoolean(key));
        edit.putInt(BridgePrefs.TOP,options.getInt(BridgePrefs.TOP));
        edit.putInt(BridgePrefs.ROUTE,options.getInt(BridgePrefs.ROUTE));
        edit.putBoolean(BridgePrefs.KEY_BOOT,startOnBoot.isChecked()).apply();
    }

    private void showSnapshot(){
        new AlertDialog.Builder(this).setTitle("诊断快照").setMessage(BridgeService.snapshot())
                .setPositiveButton("关闭",null).setNeutralButton("刷新",(d,w)->showSnapshot()).show();
    }

    private void exportLog(){
        if(!BridgeLog.file(this).exists()){Toast.makeText(this,"尚无日志",Toast.LENGTH_SHORT).show();return;}
        try{
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                    .putExtra(Intent.EXTRA_TITLE,"MazdaHUD-2.0.2a.txt"),SAVE_LOG);
        }catch(Exception e){Toast.makeText(this,"系统未提供文件保存器",Toast.LENGTH_LONG).show();}
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SAVE_LOG || result!=RESULT_OK || data==null || data.getData()==null)return;
        new Thread(()->{
            try(FileInputStream in=new FileInputStream(BridgeLog.file(this));
                    OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
                if(out==null)throw new java.io.IOException();
                out.write((BridgeService.snapshot()+"\n\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
                byte[] buf=new byte[8192];
                for(int n;(n=in.read(buf))>0;)out.write(buf,0,n);
                out.flush();
            }catch(Exception e){runOnUiThread(()->Toast.makeText(this,"保存失败",Toast.LENGTH_LONG).show());return;}
            runOnUiThread(()->Toast.makeText(this,"日志已保存",Toast.LENGTH_SHORT).show());
        },"log-export").start();
    }

    private void saveAndStart() {
        if (!hasRequiredPermissions()) {
            requestNeededPermissions();
            Toast.makeText(this,
                    "请先允许蓝牙扫描所需权限",
                    Toast.LENGTH_LONG).show();
            return;
        }
        saveOptions();
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, false)
                .apply();
        Intent service = new Intent(this, BridgeService.class).setAction(BridgeService.ACTION_RELOAD);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            Toast.makeText(this, "已启用，等待高德导航", Toast.LENGTH_SHORT).show();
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
        if(!BridgeService.isRunning()){
            finishAndRemoveTask();
            return;
        }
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

    private void requestLink(boolean reconnect) {
        if (!hasRequiredPermissions()) {
            requestNeededPermissions();
            Toast.makeText(this, "请先允许蓝牙扫描所需权限", Toast.LENGTH_LONG).show();
            return;
        }
        BridgePrefs.get(this).edit()
                .putBoolean(BridgePrefs.KEY_MANUAL_STOP, false)
                .apply();
        Intent service = new Intent(this, BridgeService.class)
                .setAction(reconnect?BridgeService.ACTION_RECONNECT:BridgeService.ACTION_SCAN_NOW);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
            else startService(service);
            Toast.makeText(this, reconnect?"正在重建 HUD 连接":"已请求扫描 HUD", Toast.LENGTH_SHORT).show();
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
        row.setTag(subtitleView);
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
