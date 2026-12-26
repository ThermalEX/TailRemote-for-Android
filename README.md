<p align="center"><img src="docs/images/icon.svg" width="96" alt="图标"></p>

# TailRemote for Android

用安卓手机全屏控制自己的 Windows 电脑。它在 WebView 里打开电脑上 [TailRemote](https://github.com/LewisOrton/tailremote) 自带的网页客户端，画面、触控和解码都由那个网页完成；app 负责连接、全屏和设置。

> **Unofficial personal project. 这是个人做的非官方项目**，和 TailRemote 作者无关，也没有得到其认可。图标不是官方图标，官方项目见上面的链接。

![横屏画面，右侧贴边的是悬浮球，右上角是实时信息](docs/images/desktop.png)

![横屏时设置从右侧滑出](docs/images/settings-landscape.png)

<p>
  <img src="docs/images/devices.png" width="300" alt="首页：在线的电脑在上面，离线的单独一组">
  <img src="docs/images/connect.png" width="300" alt="连接页：扫描二维码或粘贴链接">
  <img src="docs/images/settings-stats.png" width="300" alt="竖屏设置：实时信息、连接状态和关于">
</p>

图中的桌面、电脑名和数据都是示例。

## 功能

- 扫描电脑端窗口里的二维码，或粘贴“复制链接”得到的链接来添加电脑
- 可以保存多台电脑，首页显示名称、上次的画面和是否在线，离线的单独分组；可以改名、删除、设一台自动连接
- 只有一台电脑，或设了自动连接时，打开 app 直接进入画面
- 全屏显示，横屏和竖屏可切换，连接时屏幕常亮
- 切到别的 app 后最多保持连接 5 分钟，再久会断开，回来自动重连
- 悬浮球可以拖动，松手后吸附到左右边缘，会让开摄像头；点它或按返回打开设置
- 可以在画面上六个位置之一显示帧率、网络延迟、解码时间、码率和丢包
- 视频编码自动选择，也可以固定用 H.264

需要 Android 10 以上，手机和电脑都装好 Tailscale 并登录同一个网络，电脑端运行 TailRemote（按 2.5.0 开发）。

当前是测试版，用来在真机上确认画面、触控、延迟和视频编码。

## 构建

需要 JDK 17 以上和 Android SDK（`platforms;android-37.0`、`build-tools;37.0.0`），不需要 Android Studio。

```
export ANDROID_HOME=<SDK 目录>
./gradlew testDebugUnitTest assembleDebug
```

APK 在 `app/build/outputs/apk/debug/`。想让测试版能互相覆盖安装，要用同一个测试签名：
`export TEST_KEYSTORE=<test.keystore 路径>`。

测试版包名是 `dev.thermalex.deskshell.test`，开着 WebView 调试，签名是测试用的。
正式版用另一个包名和你自己保管的密钥，release 构建会关闭 WebView 调试。

## 结构

- `ConnectActivity.kt`：首页的设备列表，也是桌面图标的入口
- `AddActivity.kt`、`ScanActivity.kt`、`QrDecoder.kt`：添加电脑、扫码（ZXing，离线识别）
- `Device.kt`、`Saved.kt`、`Thumbnails.kt`：设备列表、设置和缩略图的保存
- `Reachability.kt`：检查电脑是否在线
- `FloatingBall.kt`、`Placement.kt`：可拖动的悬浮球，会让开摄像头和实时信息
- `SettingsPanel.kt`：设置界面
- `Stats.kt`、`StatsOverlay.kt`：连接统计，以及画面一角的实时信息
- `KeepAliveService.kt`：短暂切到后台时保持连接
- `MainActivity.kt`：全屏、WebView 安全设置
- `PcAddress.kt`：地址校验和同源判断
- `assets/inject.js`：所有对网页的注入都在这里
- `docs/upstream-notes.md`：上游网页客户端的源码结论

## 安全

- 只接受 `https://*.ts.net`；明文 HTTP 被系统配置禁止；证书错误直接断开。
- 主框架和子资源都只能访问正在连接的那台电脑，保存的其他电脑也不行，其他请求被拦截；用户点击的外部链接交给系统浏览器。
- 没有 `addJavascriptInterface`；网页申请摄像头、麦克风等权限一律拒绝。
- 关闭备份、WebView 使用统计和安全浏览查询。
- 切到后台超过 5 分钟就断开连接；在列表里删除正在连接的电脑会立即断开。
- 首页打开时每 10 秒向每台保存的电脑请求一次 `/api/status` 判断是否在线，证书照常验证，不读取返回内容。
- 缩略图是上次连接的画面，只存在 app 的私有目录，不进备份；可以在设置里关闭，关闭时立即删除。
- 权限有联网、前台服务、相机和“本地网络”。前台服务只用于短暂切到后台时保持连接。相机只在扫码时申请，画面不保存也不上传。“本地网络”只在系统以缺少该权限为由拒绝连接时才会弹窗申请。

## 许可证

Copyright © 2026 ThermalEX。本项目以 [AGPL-3.0](LICENSE) 授权。

### 来自上游的内容

`app/src/main/assets/upstream/zh-Hans.json` 原样取自 TailRemote v2.5.0 的 `web/i18n/zh-Hans.json`，按 AGPL-3.0 授权。
许可证全文和来源说明在同目录的 [LICENSE](app/src/main/assets/upstream/LICENSE) 和 [NOTICE.txt](app/src/main/assets/upstream/NOTICE.txt)。
依赖 ZXing core、androidx.webkit 和 Kotlin，均为 Apache License 2.0。
