<div align="center">

<img src="docs/images/icon.svg" width="88" alt="">

# TailRemote for Android

用安卓手机全屏控制自己的 Windows 电脑

[下载最新版本](https://github.com/ThermalEX/TailRemote-for-Android/releases) · [功能](#功能) · [安全](#安全) · [构建](#构建)

<br>

<img src="docs/images/desktop.png" width="100%" alt="横屏时的远程画面，右侧是悬浮球，右上角是实时信息">

<br><br>

<img src="docs/images/devices.png" width="33%" alt="设备列表"><img src="docs/images/connect.png" width="33%" alt="添加电脑"><img src="docs/images/settings.png" width="33%" alt="设置">

<sub>图中的桌面、电脑名和数据都是示例</sub>

</div>

<br>

它在 WebView 里打开电脑上 [TailRemote](https://github.com/LewisOrton/tailremote) 自带的网页客户端，画面、触控和解码由网页完成，app 负责连接、全屏和设置。

> [!NOTE]
> 这是个人做的非官方项目，和 TailRemote 作者无关，也没有得到其认可。<br>
> This is an unofficial personal project, not affiliated with TailRemote.

## 功能

- **多台电脑**：首页显示每台的名称、上次的画面和是否在线，可以分组，也可以设一台自动连接
- **扫码添加**：扫描电脑端窗口里的二维码，或粘贴链接
- **全屏画面**：横屏竖屏可切换，连接时屏幕常亮，短暂切到后台不断开
- **悬浮球**：自动吸附左右边缘，让开摄像头，点它打开设置
- **实时信息**：帧率、网络延迟、解码时间、码率和丢包，可以放在六个位置
- **应用内更新**：从本仓库的 Release 下载，核对签名后由你确认安装

## 开始使用

1. 手机（Android 10 以上）和电脑都装好 [Tailscale](https://tailscale.com/download)，登录同一个网络。
2. 电脑上运行 TailRemote。这个 app 按 2.5.0 开发。
3. 手机安装 [APK](https://github.com/ThermalEX/TailRemote-for-Android/releases)，扫描电脑窗口里的二维码。

## 安全

- 只接受 `https://*.ts.net`。禁止明文 HTTP，证书有问题就断开，没有“继续访问”。
- 网页只能访问正在连接的那台电脑；你点的外部链接交给系统浏览器。
- 不向网页暴露任何原生接口，拒绝网页申请摄像头、麦克风等权限。
- 没有统计、广告和第三方上报，关闭系统备份。电脑地址和缩略图只存在手机里。
- 切到后台超过 5 分钟就断开。

<details>
<summary>app 会连接哪些地址，申请哪些权限</summary>

<br>

| 连接 | 用途 |
| --- | --- |
| 你保存的电脑 | 远程画面；首页打开时每 10 秒查一次是否在线 |
| `api.github.com`、`github.com`、`*.githubusercontent.com` | 每次启动后首次打开首页时查一次新版本，点“更新”后下载。可以在设置里关闭自动检查 |

| 权限 | 用途 |
| --- | --- |
| 联网 | 连接电脑、检查更新 |
| 相机 | 只在扫码时使用，画面不保存也不上传 |
| 前台服务 | 短暂切到后台时保持连接 |
| 安装应用 | 应用内更新，每次都要在系统界面里确认 |
| 本地网络 | 只在系统以缺少该权限为由拒绝连接时才申请 |

</details>

## 构建

需要 JDK 17 以上和 Android SDK（`platforms;android-37.0`、`build-tools;37.0.0`）。

```sh
export ANDROID_HOME=<SDK 目录>
./gradlew testDebugUnitTest assembleDebug
```

APK 在 `app/build/outputs/apk/debug/`。测试版的包名带 `.test`，可以和正式版同时安装。

<details>
<summary>代码结构</summary>

<br>

| 文件 | 内容 |
| --- | --- |
| `ConnectActivity.kt` | 首页的设备列表，也是桌面图标的入口 |
| `AddActivity.kt`、`ScanActivity.kt`、`QrDecoder.kt` | 添加电脑、离线识别二维码 |
| `MainActivity.kt` | 全屏画面和 WebView 安全设置 |
| `SettingsPanel.kt`、`SettingsActivity.kt` | 设置：盖在画面上的，和从首页打开的 |
| `FloatingBall.kt`、`Placement.kt`、`StatsOverlay.kt`、`Stats.kt` | 悬浮球和实时信息 |
| `Device.kt`、`Saved.kt`、`Thumbnails.kt`、`Reachability.kt` | 设备和分组、设置、缩略图、在线检查 |
| `Updater.kt` | 应用内更新 |
| `KeepAliveService.kt` | 短暂切到后台时保持连接 |
| `PcAddress.kt` | 地址校验和同源判断 |
| `assets/inject.js` | 对网页的全部注入 |

上游网页客户端的源码结论在 [docs/upstream-notes.md](docs/upstream-notes.md)，真机测试清单在 [docs/test-checklist.md](docs/test-checklist.md)。

</details>

## 许可证

[AGPL-3.0](LICENSE)，Copyright © 2026 ThermalEX

`zh-Hans.json` 原样取自 TailRemote v2.5.0，按 AGPL-3.0 授权，见[来源说明](app/src/main/assets/upstream/NOTICE.txt)。依赖 ZXing core、androidx.webkit 和 Kotlin，均为 Apache License 2.0。
