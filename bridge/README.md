# 马自达 HUD 1.5.0 · 轻量导航桥接

[下载原签名 APK](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.1.0/MazdaHUD_1.5.0.apk) · [高德广播开发文档 PDF](../docs/amap/AmapAuto-20180813.pdf) · [页码与示例](../docs/amap/) · [编译与测试](../docs/development.md)

想在信界抬头显示器上看导航，又不需要额外的横屏仪表，选这个版本。Android 6.0 起，包名 `cn.sinjet.hudbridge`，版本号 15。配合能向外发送广播的高德地图车机版使用，不依赖无线 CarPlay 盒子。

## 第一次连接

1. 高德车机版和本应用装在同一台 Android 设备上。停车后让 HUD 通电，先停止其他 HUD 桥接服务。
2. 打开蓝牙。Android 12 起授权附近设备，旧系统按提示授予定位并打开定位服务。允许通知和后台运行，便于观察连接状态。
3. 点「保存并启用」。此时只启动监听。要马上测试连接，点「立即扫描」，或者在高德开始导航。
4. 结束导航应清除诱导，蓝牙可以保持连接。如需把 HUD 交给另一款应用，选择「结束后台运行」。

## 一条导航广播怎样改变 HUD

```mermaid
sequenceDiagram
    participant A as 高德车机版
    participant S as 前台桥接服务
    participant B as 蓝牙写入队列
    participant H as 信界 HUD
    A->>S: 10019 开始或有效的 10001 / 13012
    S->>H: 未就绪时扫描并建立 BLE 连接
    H-->>S: GATT 可写
    S->>A: 10062 请求当前诱导
    A->>S: 10001 图号、路段距离、路名
    S->>B: 分拆成转向帧、路名帧等
    B->>H: 合并待发旧状态，串行写入
    A->>S: 10019 结束
    S->>B: 丢弃待发导航状态，排入结束与清除帧
    B->>H: 清除导航，保留连接
```

## 开发时先读这几处

| 想修改的行为 | 代码入口 | 容易忽略的地方 |
| --- | --- | --- |
| 启用、停止与扫描 | [BridgeService](app/src/main/java/cn/sinjet/hudbridge/BridgeService.java) | 导航结束和退出服务是两件事 |
| 广播与图号 | [AmapAutoReceiver](app/src/main/java/cn/sinjet/hudbridge/AmapAutoReceiver.java) | `hasValidGuidance` 控制扫描触发，`handleTurn` 另有两公里规则 |
| 蓝牙连接 | [BleHudClient](app/src/main/java/cn/sinjet/hudbridge/BleHudClient.java) | 扫到设备、连接成功、特征可写是三个阶段 |
| 组包 | [HudProtocol](app/src/main/java/cn/sinjet/hudbridge/HudProtocol.java) | 路名按 UTF-8 字节计，距离按米 |
| 解决补播旧画面 | [LatestFrameQueue](app/src/main/java/cn/sinjet/hudbridge/LatestFrameQueue.java) | 只替换尚未开始的同类帧，已交给蓝牙的分片不会撤回 |

**为什么 300 米后左转可能先出现旧距离？** 如果连续收到 300、290、280 米，300 米已经在写，队列中待发的 290 米会被 280 米替换。300 米仍需传完。这样既保留完整帧，也避免逐条补播。详见[早期延迟排查与实车反馈](../docs/research-notes.md)。

[转向和车道编号表](../docs/mapping.md) · [帧格式与连接时序](../docs/ble.md) · [返回两个版本的选择页](../README.md)
