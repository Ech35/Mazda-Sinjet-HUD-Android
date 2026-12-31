# 从源码到安装包

两个独立的 Android 工程保留各自版本的代码，便于比较差异。下载整仓或克隆后，在仓库根目录执行命令。Android Studio 也可以分别打开 `bridge`、`assistant`，选择 JDK 17 和 Gradle 8.10.2。

| 项目 | 轻量桥接 | 横屏仪表 |
| --- | --- | --- |
| 工程目录 | [bridge](../bridge/) | [assistant](../assistant/) |
| 应用版本 / versionCode | 2.0.2a / 23 | 0.6.0 / 25 |
| applicationId | `cn.sinjet.hudbridge` | `com.apple.android.music` |
| 启动入口 | `ConfigActivity` | `DashboardActivity` |
| 共同设置 | Java 17，AGP 8.7.3，Gradle 8.10.2 | minSdk 23，compileSdk / targetSdk 35，两版相同 |

助手的包名用于原有投屏兼容实验，签名与官方 Apple Music 不同。不要用它覆盖官方应用。两套工程均以 `cn.sinjet.hudbridge` 为 Java 命名空间。公开副本仅保留本次分发的两个构建目标，省去停用的实验包名选项。构建脚本和测试工具不包含维护者的私有路径、签名密钥或真实日志。

## 1　先跑不需要手机的检查

安装 Python 3.9+、JDK 17，确认 `java` 和 `javac` 可在终端使用。脚本只用 Python 标准库。首次运行请在仓库根目录执行。

```sh
python tools/check.py
```

它逐个编译两套原始 Java 队列与打包器，抽取接收器的纯函数，检查每版 3 组帧、9 个转向输入和 0–63 共 64 个车道输入。助手还测通知分片、粘包和合成车况数据，车况解析仅替代 Android 的单调计时接口。车道预期值在 [lanes.csv](lanes.csv)。该脚本不会连接 HUD、请求定位或发送广播。

Windows 还可以在 PowerShell 中分别执行 `.\bridge\tools\verify_protocol.ps1` 和 `.\assistant\tools\verify_protocol.ps1`，检查原有关键代码及资源。用 `JAVA_HOME` 指定 JDK。

桥接 2.0.2a 另有两组脱离实机的回放检查。在 PowerShell 中执行以下命令。

```powershell
.\bridge\tools\verify_ble.ps1
.\bridge\tools\verify_session.ps1
```

前者在模拟 Android API 30 和 35 下执行 144 项检查。后者运行 4,096 项检查，包含 2,000 条合成路线，首次运行会从 Maven Central 获取固定摘要的 JSON 测试依赖。两组测试都不操作真实蓝牙设备。

## 2　编译两款应用

独立源码 ZIP 解压后直接打开项目，命令中省略 `-p bridge`。整仓用户按下文执行。

安装 Android SDK Platform 35 及对应构建工具，配置 `ANDROID_HOME` 或在每个工程内设置自己的 `local.properties`。初次构建需要下载 Gradle 和 Android 插件依赖。仓库根目录附有 Gradle Wrapper，两套工程分别用 `-p` 指定。

```powershell
.\gradlew.bat -p bridge :app:assembleDebug :app:assembleRelease
.\gradlew.bat -p assistant :app:assembleDebug :app:assembleRelease
```

macOS 或 Linux 将命令开头换成 `./gradlew`。Debug 输出位于对应工程的 `app/build/outputs/apk/debug/app-debug.apk`，使用本机调试签名。Release 输出为 `app/build/outputs/apk/release/app-release-unsigned.apk`。未签名包不能直接安装，通常自测用 Debug 即可。调试签名和已发布的签名不一致时，建议使用另一台测试设备。

## 3　核对发布件

从 [v0.3.0](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/tag/v0.3.0) 下载 MazdaHUD_2.0.2a.apk，从 [v0.2.0](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/tag/v0.2.0) 下载 MazdaAssistant_0.6.0.apk，保留文件名放在同一目录。先完成上节的 Release 构建，再执行以下命令，`downloads` 换成实际目录。

```sh
python tools/check.py --apk-dir downloads
```

工具先核对原始 APK 的 SHA-256，再逐项比较 APK 内的未签名内容。签名文件与 ZIP 容器元数据不参与内容比较。不同构建环境可能造成产物变化，请先定位差异。还可用 Android SDK 构建工具中的 `apksigner verify --verbose --print-certs` 加 APK 路径核对签名。

| 本次本地核验 | 马自达 HUD | 马自达助手 |
| --- | --- | --- |
| 原 APK 的 v2、v3 签名 | 通过 | 通过 |
| Debug 与未签名 Release | 编译通过 | 编译通过 |
| 原件对比重建内容 | 9 项一致 | 113 项一致 |

两个原件的签名证书 SHA-256 均为 `983f1db8b70222bb51585130c9c6cfd034ef8a8fd06c5f0e67380971bfc0eaf6`。完整文件校验见 [桥接版](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.3.0/SHA256SUMS.txt) 和 [助手版](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/releases/download/v0.2.0/SHA256SUMS.txt)。本次重建验证在 Windows、JDK 17、已缓存依赖的环境完成，没有新增实车测试。2.0.2a 的 Release Lint 报告为零错误、两项图标警告，涉及快捷开关矢量路径长度和启动图标留白。

## 4　定位功能

| 想做什么 | 先读哪里 |
| --- | --- |
| 支持新的地图广播 | [高德协议原件、索引、模拟示例](amap/) |
| 改图号或车道映射 | [对照表](mapping.md)，两份 `AmapAutoReceiver.java` |
| 查断连、堵塞和残留 | [BLE 时序与帧结构](ble.md)、[模拟导航排障笔记](research-notes.md) |
| 改横屏仪表 | [助手首页与数据模型](../assistant/) |
| 分清哪些内容由 HUD 固件绘制 | [轻量版数据路径](../bridge/)、[车况回包方向](ble.md) |

## 5　真机复核与反馈

停车后从一次只运行一个应用开始。按顺序确认收到广播、蓝牙就绪、导航出图、车道清除、结束导航和下一次重连。助手另测进入首页、返回后台和重新打开仪表。记录哪一步与预期不同。

[提交问题](https://github.com/Ech35/Mazda-Sinjet-HUD-Android/issues) 时附上应用版本、Android 版本、高德车机版版本、HUD 型号和固件版本。`BridgeLog` 会在应用文件目录中轮换 `hud-bridge.log` 和 `hud-bridge.old.log`，其中可能出现路名、附近设备和车道原始字段。只摘取相关片段并遮去位置、设备地址及个人信息。
