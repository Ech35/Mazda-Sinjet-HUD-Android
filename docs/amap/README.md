# 高德车机版广播开发资料

**[打开 120 页《AmapAuto 标准广播协议》](AmapAuto-20180813.pdf) · [下载 PDF 原件](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.2.0/AmapAuto-20180813.pdf)**

[马自达 HUD 2.0.2a](../../bridge/) 与 [马自达助手 0.6.0](../../assistant/) 共用这一份资料。原件来自 [a8257 社区存档](https://gitcode.com/Open-source-documentation-tutorial/a8257)，原文件名 `AmapAuto标准广播协议_20180813.pdf`。仓库内只改了文件名，保留[存档随附许可文本](LICENSE.txt)。日期取自文件名。这是历史接口资料，不保证所有高德版本或定制车机均支持，也不代表高德向本项目作了兼容背书。

SHA-256 为 `6679b37d4dde15fdcf989e04968ad08847bb59b87f4edbb47f69a6e6c78ce1e3`。GitHub 如无法预览，可下载后在本地阅读。以下按 PDF 页码查找。

| 要查的内容 | 页码 | 读代码时看哪里 |
| --- | ---: | --- |
| 广播方向与 `KEY_TYPE` | 1–2 | `AmapAutoReceiver.start`、`onReceive` |
| 运行状态 `10019` | 26–27 | `handleState`、助手的 `handleDisplayState` |
| 下一道路、转向、路段距离、限速与电子眼 `10001` | 49–59 | `handleNavigation`、`handleTurn` |
| 主动取一次当前诱导 `10062` | 63–64 | `onTransportReady` |
| 车道 JSON `13012` | 64–65 | `handleDriveWay`、`laneGroup` |
| 路况条 `13011` | 65–66 | 桥接 `TrafficParser` 与 `RouteSession`，助手 `handleDisplayTmc` |
| `10016` 的历史定义 | 111–112 | 注意下文的差异 |
| 车道图标附录 | 116–120 | [实际转换表与检查入口](../mapping.md) |

## 先弄清是谁在发送

`SEND` 和 `RECV` 都从高德视角命名。两款应用动态接收 `AUTONAVI_STANDARD_BROADCAST_SEND`，读整数 `KEY_TYPE` 决定如何处理。桥接请求高德补发诱导时反过来发 `AUTONAVI_STANDARD_BROADCAST_RECV`，键值为 `10062`。这两个动作只在同一 Android 系统内交互。HUD 端收到的是蓝牙二进制数据。

| 输入 | 应用的处理规则 | 哪个画面会变 |
| --- | --- | --- |
| `10019 / EXTRA_STATE` | 8、10 开始，9、11、12、39 结束。助手另用 37、38 区分日夜 | HUD 导航页、助手仪表 |
| `10001` | `ICON` 和 `SEG_REMAIN_DIS` 是整数，距离按米。`NEXT_ROAD_NAME` 为字符串。电子眼读取 `CAMERA_TYPE / CAMERA_DIST / CAMERA_SPEED` | 两款都可发 HUD |
| `13012 / EXTRA_DRIVE_WAY` | 外层是字符串，内部 `drive_way_info` 可为数组或数组字符串。按照数组原顺序处理 | 两款都发 HUD，助手另存仪表车道 |
| `13011 / EXTRA_TMC_SEGMENT` | `total_distance`、`finish_distance` 和 `tmc_info` 数组中的 `tmc_status / tmc_segment_distance` | 桥接 HUD 路况条和助手导航仪表 |
| `12103` | 桥接在导航中读取 `EXTRA_NAVI_REROUTE_RESULT`，成功后重置旧行程和颜色 | 桥接 HUD 路线更新 |
| `60073` | 巡航解析 `lightsData` 数组的 `status / dir / countdown`，导航还读 `trafficLightStatus / dir / redLightCountDownSeconds` | 仅助手仪表，依赖实际地图数据 |
| `10016` | 两款均调用 `clearLanes()`。助手保留横屏车道缓存 | 清 HUD 车道，不触发新扫描 |

桥接 2.0.2a 还从 `10001` 读取 `ROUTE_ALL_DIS` 与 `ROUTE_REMAIN_DIS`（米）、`ROUTE_REMAIN_TIME`（秒）及 `ETA_TEXT`。全程进度不使用到下一路口的 `SEG_REMAIN_DIS`。等待导航时，单独收到 `13011` 或 `13012` 不启动连接。

**两处容易踩坑的差异**

1. PDF 第 111–112 页把 `10016` 放在大灯状态请求中。两个应用现有的清车道行为属于项目实现。其他版本上若车道消失，先核对实际广播时序，勿据此给高德的所有版本下定义。
2. 本存档正文没有检索到 `60073`。表中的红绿灯字段来自助手实现。没有数据时应先确认地图是否发出广播。不能从仪表倒计时推断 HUD 也具备同样控件。

## 一个最小的输入样例

在模拟器或闲置 Android 测试机上启动桥接监听，保持与车辆及 HUD 断开。以下合成数据只验证广播入口和解析。装好 ADB 后逐行运行。

```sh
adb shell am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10019 --ei EXTRA_STATE 8
adb shell am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10001 --ei ICON 4 --ei SEG_REMAIN_DIS 300 --es NEXT_ROAD_NAME DemoRoad
adb shell am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND --ei KEY_TYPE 10019 --ei EXTRA_STATE 9
```

预期顺序为开始、收到图号 4 和 300 米、结束。未连接时可能触发扫描或跳过发送。ADB 命令执行成功只说明系统接到了广播请求。观察应用内状态或 `SinjetHudBridge` 日志确认是否被接收。要验证打包与队列，可在电脑上运行[离线测试](../development.md)。

**源码入口**　[桥接版接收器](../../bridge/app/src/main/java/cn/sinjet/hudbridge/AmapAutoReceiver.java) · [助手版接收器](../../assistant/app/src/main/java/cn/sinjet/hudbridge/AmapAutoReceiver.java) · [车道 JSON 样例](../research-notes.md)
