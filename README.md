# TailRemote for Android

自用的安卓外壳：在全屏 WebView 里打开自己电脑上 [TailRemote](https://github.com/LewisOrton/tailremote) 自带的网页客户端。

> **Unofficial personal project. 这是个人做的非官方项目**，和 TailRemote 作者无关，也没有得到其认可。app 里显示的名称只为自己用着方便，图标不是官方图标。官方项目见上面的链接。

当前是测试版：只连一台电脑，用来在真机上确认画面、触控、延迟和视频编码。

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

- `ConnectActivity.kt`、`ScanActivity.kt`、`QrDecoder.kt`：添加电脑、扫码（ZXing，离线识别）
- `FloatingBall.kt`、`BallPlacement.kt`：可拖动的悬浮球，会让开摄像头
- `SettingsPanel.kt`：设置界面和连接状态
- `MainActivity.kt`：全屏、WebView 安全设置
- `PcAddress.kt`：地址校验和同源判断
- `assets/inject.js`：所有对网页的注入都在这里
- `docs/upstream-notes.md`：上游网页客户端的源码结论

## 安全

- 只接受 `https://*.ts.net`；明文 HTTP 被系统配置禁止；证书错误直接断开。
- 主框架和子资源都只能访问保存的那个来源，其他请求被拦截；用户点击的外部链接交给系统浏览器。
- 没有 `addJavascriptInterface`；网页申请摄像头、麦克风等权限一律拒绝。
- 关闭备份、WebView 使用统计和安全浏览查询。
- 权限有联网、相机和“本地网络”。相机只在扫码时申请，画面不保存也不上传。“本地网络”只在系统以缺少该权限为由拒绝连接时才会弹窗申请。

## 来自上游的内容

`app/src/main/assets/upstream/zh-Hans.json` 原样取自 TailRemote v2.5.0 的 `web/i18n/zh-Hans.json`，按 AGPL-3.0 授权。
许可证全文和来源说明在同目录的 [LICENSE](app/src/main/assets/upstream/LICENSE) 和 [NOTICE.txt](app/src/main/assets/upstream/NOTICE.txt)。
依赖 ZXing core、androidx.webkit 和 Kotlin，均为 Apache License 2.0。
