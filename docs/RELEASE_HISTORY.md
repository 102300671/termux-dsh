# Termux:Dsh 历史里程碑 APK

这些 APK 是 Termux:Dsh 开发过程中的标志性版本，随 v2.2.53 Release 一并归档。
它们都要求设备上的 Termux 全家桶使用**同一把自签密钥**（`sharedUserId=com.termux`），
不能与官方 F-Droid 版混装。历史版本保留当时的已知问题；日常使用请下载最新版
`TermuxDsh-2.2.53.apk`。

## 版本与日志

### TermuxDsh-1.0.0.apk

- 大小：74,772 字节
- SHA-256：`bddef40291ae62ba47aa9ba91faec348bedafa0e5bf8d39efea25ed44d3c4549`
- 日志：初始前端版本，使用全屏 Activity + WebView 加载 DSH Web。

### TermuxDsh-2.0.0.apk

- 大小：78,868 字节
- SHA-256：`def875c3d57a8c959c3a34e423784d202a7dcab4a75be5bebb75817951325e85`
- 日志：改为共享 UID 方案（`com.termux`，需同签名）；自动读取 proot 中
  `/root/dsh.log` 的 token 加载 DSH；仍为全屏 Activity 前端。

### TermuxDsh-2.1.0.apk

- 大小：95,252 字节
- SHA-256：`7f6280953203b082e07935c35bc43515e41d905da41189a0944aa913882a8c2b`
- 日志：改为悬浮窗前端，可拖动/缩放；首次使用需授予“显示在其他应用上层”权限。

### TermuxDsh-2.2.0.apk

- 大小：136,737 字节
- SHA-256：`9672f048cf701d2c479124327b9b62a3197256d2754a076f3c3fef497bb597cd`
- 日志：加入虚拟屏（vscreen）与 adb 集成；补齐原生通知、权限页和 `DshNative` JS bridge。

### TermuxDsh-2.2.16.apk

- 大小：144,929 字节
- SHA-256：`140de16c40db380a647996deaf9b71b21d31436830335413a30cd4e168f2602c`
- 日志：输入框键盘适配；文件上传改走 `FileChooserHelper` + 应用内缓存
  ContentProvider；补齐 WebView 麦克风权限请求。

### TermuxDsh-2.2.23.apk

- 大小：153,121 字节
- SHA-256：`1fb237db16d84970caf020fe28963c8daaeb5ad345ed23372067b3ff1d70ddf1`
- 日志：全屏不再启动独立 `DshFullscreenActivity`/WebView；浮窗、全屏、浮球共用
  同一个 WindowManager 窗口和 WebView，切态不丢加载/滚动状态。

### TermuxDsh-2.2.33.apk

- 大小：157,217 字节
- SHA-256：`bb98364fb9eefb16c7503f22b2ced06fb81b64654cc685a82f17aaea59bb3e42`
- 日志：文件打开改用只读 token 化 ContentProvider（`com.termux.dsh.openfiles`），
  避免 SAF 临时授权失效导致的 `SecurityException`；不复制、不导出文件。

### TermuxDsh-2.2.44.apk

- 大小：161,390 字节
- SHA-256：`d818151559ed85939be67c00635f01e42ead813b489eba087856d422c536047b`
- 日志：全屏页面铺满整屏，顶部填充改用 DSH Web 自身背景；Web 内加入
  刷新/重启/缩小/退出全屏按钮。该版本修复了 `BUTTONS` 定义缺失导致 Web 按钮
  一直不生效的问题。

### TermuxDsh-2.2.50.apk

- 大小：161,390 字节
- SHA-256：`a45186dcdb7f1499d21442cff31031136aab574c8f4e29bab0465a30bc6e59cd`
- 日志：全屏失焦或最小化成浮球时，把 WebView 页面释放到 `about:blank`，
  回来时重新加载，以降低隐藏态占用。这个行为在 2.2.51/2.2.52 中被调整：
  浮球不再释放页面。

### TermuxDsh-2.2.52.apk

- 大小：161,390 字节
- SHA-256：`d1acc7e98f847cf22087250ad9242ebe3bbc7ee8c029cca67c6a7e84d5231afd`
- 日志：缩到浮球不再释放页面，保留原页面状态；浮球状态暂停 WebView
  JS 定时器/动画。只有全屏切换到其他 App 并隐藏浮层时才释放页面。

### TermuxDsh-2.2.54.apk

- 大小：153121 字节
- SHA-256：`7d1d6fd45bd4b606f3a489a90fc69565da5b3b09d6e1b76e480fc1e4d399a83b`
- 日志：修复浮球状态暂停 WebView 导致 DSH 界面不刷新；浮球保留页面但不暂停页面。

## 当前版本

当前 Release 的 `TermuxDsh-2.2.53.apk` 是阶段 1 壳层清理版本：移除 App 内兜底
注入、调试文件写入、SW/缓存清理和版本清理；Web 按钮与布局完全由
`dsh-mobile-xc` 补丁提供，事件驱动替代 350ms 轮询，浮球继续保留页面。
