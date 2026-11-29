# 马自达HUD · 信界 HUD 导航桥接

在一台 Android 设备上运行高德地图车机版和马自达HUD，便可尝试把转向、剩余距离、下一道路和车道诱导等信息通过蓝牙低功耗（BLE）发送到信界抬头显示器。

**[⬇ 下载马自达HUD 1.5.0 APK](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.1.0/MazdaHUD_1.5.0.apk)** · [首发 Release v0.1.0](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/tag/v0.1.0) · [SHA256SUMS.txt](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.1.0/SHA256SUMS.txt)

![手机将转向和距离通过蓝牙发往独立抬头显示器](assets/hud-bridge-cover.png)

*GPT 生成的连接示意图。图中的手机界面和 HUD 外观为概念插画。*

## 怎样连接

1. 准备一台 **Android 6.0 或更新版本**的设备，在同一台设备上安装能发送标准导航广播的**高德地图车机版**和本页的马自达HUD。安装包内的应用版本是 `1.5.0`（`versionCode 15`），GitHub 首发标签是 `v0.1.0`。
2. 停车后点亮信界 HUD，打开手机蓝牙，退出信界原厂车载助手或其他 HUD 桥接应用，让马自达HUD独占连接。打开马自达HUD并授权蓝牙。Android 12 起请授予「附近设备」，Android 11 及以下还需授予定位权限并打开系统定位。若系统限制后台活动，可允许马自达HUD持续运行。
3. 在马自达HUD里点「保存并启用」，然后打开高德地图车机版开始导航。收到有效诱导后，应用会扫描并通过 BLE 连接 HUD。也可以在设置或通知栏点「立即扫描」。HUD 的导航信息应随高德更新。
4. 结束高德导航后，桥接会发送清屏指令并保持 BLE 连接。需要结束桥接时，用应用或通知栏里的停止按钮。Android 7.0 起还可添加「马自达HUD」快捷磁贴。

Jovi InCar 可用于投屏，但这条 HUD 链路直接发生在 Android 设备与信界 HUD 之间。高德车机版和桥接若分装在两台设备上，高德本机广播不会直接跨设备到达桥接应用。

## 已验证的范围

| 验证方式 | 结果与范围 |
| --- | --- |
| 实车体验 | 车主在 2016 款昂克塞拉和信界 HUD 上对比了多个桥接版本，反馈 1.5.0 在导航信息快速变化时更及时。属于单车体验。 |
| 模拟导航与日志 | 早期 1.4.9 的高倍速模拟导航能够复现诱导突发和延迟，具体统计见研究笔记。 |
| 安装包与代码检查 | 已核对 APK 版本、Android 签名和 SHA-256。应用支持扫描常见的 `Sinjet`、`FAWMazda`、`ChanganMazda` 广播名，实机能否连接和显示各项字段取决于设备与固件。 |

本项目属于车友自制测试工具，面向兼容的外置信界 BLE HUD，未验证原厂 HUD、iOS、高德手机版或所有高德车机版变体的兼容性。无目的地巡航时的独立车道显示，以及不同固件对特殊车道、电子眼和道路名称的支持，仍需逐项验证。请以道路标志和实际路况为准。

## 校验下载文件

APK 的 SHA-256 为 `200a76d07a57ba55406108a866201cd77601f77f6eec690600ba0559955d8ba5`。Windows 上在下载目录运行以下命令，将结果与 Release 的 `SHA256SUMS.txt` 对比。

```powershell
Get-FileHash -Algorithm SHA256 -LiteralPath '.\MazdaHUD_1.5.0.apk'
```

## 研究与反馈

- [研究笔记 · 广播、蓝牙、1.5.0 排障与车道映射](docs/research-notes.md)
- 马自达助手 0.6.0 是另一个横屏仪表研究原型。当前仅介绍研究方向，待确认 Navi-Link 素材分发许可或替换为自制图标后再考虑发布该 APK。
- 欢迎在 [Issues](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/issues) 反馈手机型号、Android 版本、高德车机版版本、HUD 型号和固件版本。请用概括或脱敏片段描述问题，避免贴出完整路线、蓝牙地址和个人日志。
