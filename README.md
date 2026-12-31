# 信界 HUD · Android 导航桥接与横屏仪表

在同一台 Android 设备上运行高德地图车机版和下方任一应用，就可以尝试把转向、距离、道路名和车道引导通过蓝牙发给信界 HUD。两个应用独立安装，**同时只启用一个桥接服务**。

![Android 设备将导航提示发往独立的抬头显示器](assets/hud-bridge-cover.png)

*GPT 生成的连接示意图，界面为概念插画。*

## 下载与使用

| 使用场景 | 安装包 | 教程与源码 |
| --- | --- | --- |
| 高德车机版在后台向信界 HUD 转发导航 | [马自达 HUD 2.0.2a](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.3.0/MazdaHUD_2.0.2a.apk) | [首次连接、显示设置与排障](bridge/) · [独立源码 ZIP](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.3.0/MazdaHUD_2.0.2a_source.zip) |
| 还需要 Android 横屏仪表、转速、水温或车况 | [马自达助手 0.6.0](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.2.0/MazdaAssistant_0.6.0.apk) | [助手使用与源码](assistant/) |

**2.0.2a** 在导航开始时连接，导航期间断线会尝试恢复。实时路况数据短暂缺失时，最多保留上次有效颜色 25 秒，小车位置继续按剩余里程更新。已有车友反馈蓝绿闪烁消失，反馈未注明具体安装版本。其他连接和到达场景仍需实车复核。

[本次 Release 与校验文件](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/tag/v0.3.0) · [旧版 HUD 1.5.0 与助手 0.6.0](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/tag/v0.2.0) · [高德广播开发文档 PDF](docs/amap/AmapAuto-20180813.pdf) · [提交反馈](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/issues)

> 助手 0.6.0 是独立应用，使用 `com.apple.android.music` 包名，与官方 Apple Music 签名不同，无法在同一 Android 用户下正常共存或覆盖安装。已使用 Apple Music 时请选择马自达 HUD。

## 第一次使用桥接软件

1. 在同一台 Android 6.0 或更新设备安装高德地图车机版和马自达 HUD。高德手机版和 CarPlay 投屏画面无法提供本应用所需的广播。
2. 停车后让 HUD 通电，退出其他占用 HUD 的蓝牙应用或盒子。按系统提示授权附近设备或定位、通知及后台运行。
3. 原厂固件保持拓展区三个开关关闭。点「保存并启用」，看到「等待高德导航」后，在高德车机版启动模拟导航。想单独检查蓝牙时，用维护区的「搜索 HUD」。
4. 检查转向、距离和结束清屏。无分段路况时，蓝灰进度是正常的回退显示。需要横屏仪表时，先停止桥接后台，再按[助手教程](assistant/)启用。

## 开发资料

| 从哪里开始 | 内容 |
| --- | --- |
| [高德标准广播协议和页码速查](docs/amap/) | 原始 120 页 PDF、广播方向、版本差异、合成输入样例 |
| [转换表](docs/mapping.md) · [车道 CSV](docs/lanes.csv) | 距离对图号的影响、车道数组顺序与 V1/V2 差异 |
| [蓝牙通信原理](docs/ble.md) | 连接、组帧、写队列、助手车况回传和逐字节示例 |
| [构建和离线自测](docs/development.md) | 两套 Android 工程、Gradle Wrapper、测试与原 APK 内容比对 |
| [研究笔记](docs/research-notes.md) | 早期高倍速模拟导航、实车反馈、延迟原因和参考项目 |

## 已知范围

1.5.0 的车主反馈来自 2016 款昂克塞拉配信界 HUD。0.6.0 的横屏图形由 Android 自己绘制，红绿灯、路况及部分车况取决于地图广播和 HUD 回传。横屏有图不等于 HUD 也会显示。2.0.2a 和 0.6.0 都已做离线构建与安装包核对，未覆盖全部车型、手机系统和地图渠道。

本项目面向外置信界 BLE HUD，未验证 iOS、高德手机版或所有原厂 HUD。请在停车状态下配置与测试，以实际道路标志为准。感谢 [Navi-Link](https://github.com/shuhao1022/Navi-Link) 等项目提供参考，助手相关图形归原权利人所有。
