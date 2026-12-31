# Termux:Dsh 2.2.53

> 当前版本。源码树与 APK 对应本 tag。

- 删除 App 侧兜底注入脚本、调试文件写入、WebView profile 清理、SW/缓存清理、localhost 与 cache-buster、3.5 秒后的补注入。
- App 只保留 WebView + `DshNative` bridge；Web 内按钮与布局由 `dsh-mobile-xc` 补丁提供。
- `dsh-mobile-xc` 的 350ms 轮询改为 `resize` / `visibilitychange` 事件，以及 native 侧模式切换时调用 `sync`。
- 从 AndroidManifest 移除遗留的 `DshFullscreenActivity`，并删除对应死源码。
- 浮球不释放页面；全屏失焦隐藏时才释放。

APK 文件：`TermuxDsh-2.2.53.apk`
