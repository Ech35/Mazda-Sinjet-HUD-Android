# 信界 HUD · Android 导航桥接与横屏仪表

在同一台 Android 设备上运行高德地图车机版和下方任一应用，就可以尝试把转向、距离、道路名和车道引导通过蓝牙发给信界 HUD。两个应用独立安装，**同时只启用一个桥接服务**。

![Android 设备将导航提示发往独立的抬头显示器](assets/hud-bridge-cover.png)

*GPT 生成的连接示意图，界面为概念插画。*

## 选哪个版本？

| 你想做什么 | 版本 | 安装与开发 |
| --- | --- | --- |
| 只让 HUD 显示导航，手机在后台运行 | **马自达 HUD 1.5.0** | [下载 APK](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.1.0/MazdaHUD_1.5.0.apk) · [使用与源码](bridge/) |
| 还想看横屏仪表、转速、水温、车道和路况 | **马自达助手 0.6.0** | [下载 APK](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.2.0/MazdaAssistant_0.6.0.apk) · [使用与源码](assistant/) |

> **安装助手前请注意**　0.6.0 是独立的车友应用，使用 `com.apple.android.music` 包名，与官方 Apple Music 签名不同，无法在同一 Android 用户下正常共存或覆盖安装。已在使用 Apple Music 时，推荐 1.5.0。0.6.0 与 1.5.0 分属两个应用，数字大小不表示新旧。

[两款原签名 APK 与校验清单](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/tag/v0.2.0) · [高德广播开发文档 PDF](docs/amap/AmapAuto-20180813.pdf) · [开发手册](docs/development.md) · [问题反馈](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/issues)

## 先跑通一条导航

1. Android 6.0 或更新设备上安装能发送标准广播的高德地图车机版。两款应用都需要与高德在同一 Android 系统中运行。Jovi InCar 属于可选投屏方式。
2. 停车后打开蓝牙，点亮信界 HUD，退出原厂车载助手和其他桥接服务。根据所选版本授予附近设备、定位及通知权限。
3. **轻量版**点「保存并启用」，再开始高德导航，也可点「立即扫描」。**助手版**打开横屏首页，开启车况后可主动连接，设置里点「保存并启用导航后台」。
4. 查看导航开始、距离变化和结束清屏是否正常。结束导航后蓝牙可以保持连接。要换另一个应用时先停止当前后台服务。

## 开发资料

| 从哪里开始 | 内容 |
| --- | --- |
| [高德标准广播协议和页码速查](docs/amap/) | 原始 120 页 PDF、广播方向、版本差异、合成输入样例 |
| [转换表](docs/mapping.md) · [车道 CSV](docs/lanes.csv) | 距离对图号的影响、车道数组顺序与 V1/V2 差异 |
| [蓝牙通信原理](docs/ble.md) | 连接、组帧、写队列、助手车况回传和逐字节示例 |
| [构建和离线自测](docs/development.md) | 两套 Android 工程、Gradle Wrapper、测试与原 APK 内容比对 |
| [研究笔记](docs/research-notes.md) | 早期高倍速模拟导航、实车反馈、延迟原因和参考项目 |

## 已知范围

1.5.0 的车主反馈来自 2016 款昂克塞拉配信界 HUD。0.6.0 的横屏图形由 Android 自己绘制，红绿灯、路况及部分车况取决于地图广播和 HUD 回传。横屏有图不等于 HUD 也会显示。两个版本都已做离线构建与安装包核对，未覆盖全部车型、手机系统和地图渠道。

本项目面向外置信界 BLE HUD，未验证 iOS、高德手机版或所有原厂 HUD。请在停车状态下配置与测试，以实际道路标志为准。感谢 [Navi-Link](https://github.com/shuhao1022/Navi-Link) 等项目提供参考，助手相关图形归原权利人所有。
