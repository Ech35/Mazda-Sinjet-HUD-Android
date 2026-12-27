# 马自达助手 0.6.0 · 横屏仪表与 HUD 桥接

**安装前请先看包名。** 原版使用 `com.apple.android.music`，与官方 Apple Music 相同，签名不同。本项目是车友开发的独立应用，与 Apple 无关。同一 Android 用户下无法与官方应用正常共存或互相覆盖。已经在用 Apple Music 的车友可选[轻量桥接版](../bridge/)，或在独立测试设备上使用助手。包名本身不保证 Jovi InCar 或车机音乐键一定识别。

[下载助手 0.6.0 原签名 APK](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.2.0/MazdaAssistant_0.6.0.apk) · [高德广播开发文档 PDF](../docs/amap/AmapAuto-20180813.pdf) · [字段索引](../docs/amap/) · [编译与测试](../docs/development.md)

## 第一次使用

1. 在同一台 Android 6.0 或更新设备上安装助手和支持标准广播的高德车机版。先停止其他 HUD 应用，点亮 HUD。
2. 打开助手，按提示授予精确定位，Android 12 起还需附近设备。允许通知。助手的 `PermissionCompat` 对定位要求比轻量版严格，只有大致位置时可能无法扫描。
3. 横屏首页开启车辆数据时会主动连接。也可在设置内点「立即开始扫描」。在「HUD 桥接设置」选择「保存并启用导航后台」。
4. 开始高德导航，分别观察手机横屏仪表和信界 HUD。首页可以设置日夜显示、超速红框和余量。离开首页后，车辆仪表会话停止，导航服务可继续在后台运行。

## 两条数据通路

```mermaid
flowchart LR
    A[高德车机版] --> B[广播接收器]
    B --> C[导航指令和待发队列]
    C -->|通道 01| H[信界 HUD]
    B --> N[NavigationSnapshot]
    N --> V[Android 横屏仪表]
    H -->|蓝牙通知| D[帧解码与车况解析]
    D --> S[VehicleSnapshot]
    S --> V
    V -.首页可见且开启车辆数据.-> Q[车况会话]
    Q -->|通道 03| H
```

**手机上能看到红绿灯，为什么 HUD 没有？** 手机的 `DashboardView` 可以自己绘制倒计时、路况和车道。发往 HUD 的是另一组有限的指令，最终由 HUD 固件选图。助手没有把横屏画面作为图片发给 HUD。

| 模块 | 具体行为 |
| --- | --- |
| [DashboardActivity](app/src/main/java/cn/sinjet/hudbridge/DashboardActivity.java) | `onResume` 检查权限并启动会话，`onStop` 释放车况页。关闭车辆数据仍可监听导航 |
| [AmapAutoReceiver](app/src/main/java/cn/sinjet/hudbridge/AmapAutoReceiver.java) | `10001` 同时交给 HUD 处理和本机显示。仪表优先使用非零 `NEW_ICON`，再取 `ICON`，两者均为零时按巡航处理 |
| [NavigationSnapshot](app/src/main/java/cn/sinjet/hudbridge/NavigationSnapshot.java) | 保存出口、当前路名、下一道路、到达时间、车道与路况快照。导航更新后有 6 秒宽限期，避免巡航消息立刻覆盖导航 |
| [DashboardView](app/src/main/java/cn/sinjet/hudbridge/DashboardView.java) | 出口方向、编号和路名分别排版。距离小于 500 米或为「现在」时闪烁转向图标。启用超速提醒且超过设定余量时显示红框 |
| [VehicleDataController](app/src/main/java/cn/sinjet/hudbridge/VehicleDataController.java) | 车况初始化、仪表页请求、心跳、停止与断线处理 |
| [VehicleTelemetryParser](app/src/main/java/cn/sinjet/hudbridge/VehicleTelemetryParser.java) | 把通知中的车身、仪表字段合并为车况快照，详见[逐字节说明](../docs/ble.md) |

### 调试时如何区分问题

- **横屏有导航，HUD 没有**。查 `ICON` 与 `SEG_REMAIN_DIS` 是否齐全、蓝牙是否就绪。仅有 `NEW_ICON` 足以让仪表出图，却不一定触发 HUD 转向。
- **HUD 能导航，车况空白**。先看车辆数据开关、首页可见状态、通知订阅和 `03 10` 返回。写入通道成功并不保证收到通知。
- **仪表与 HUD 的车道不同步**。`10016` 会清除 HUD 车道，助手会保留本地车道缓存，直到明确结束或收到禁用的 `13012` 等状态。查看[对应广播定义](../docs/amap/)。
- **车况字段不全**。各型号提供的字段可能不同。不要把缺失数据当成真实零值，或用界面展示推断车辆上存在某种功能。

仪表的导航、车道、电子眼和信号灯图形参考并使用了 [Navi-Link](https://github.com/shuhao1022/Navi-Link) 的资源。感谢原项目作者。相关素材归各自权利人所有，本次随助手提供，不据此授予独立素材包或其他项目的再分发许可。

[返回两个版本的选择页](../README.md) · [转向与车道映射](../docs/mapping.md) · [原始问题与验证范围](../docs/research-notes.md)
