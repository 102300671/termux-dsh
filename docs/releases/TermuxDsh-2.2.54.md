# Termux:Dsh 2.2.54

- 修复浮球状态 WebView 被 `onPause`/`pauseTimers` 挂起，导致 DSH 页面在浮球期间和展开后都不再刷新。
- 浮球仍保留页面、不释放；只在全屏失焦隐藏时释放页面；移除浮球状态的 WebView 暂停逻辑。

APK 文件：`TermuxDsh-2.2.54.apk`  
大小：153121 字节  
SHA-256：`7d1d6fd45bd4b606f3a489a90fc69565da5b3b09d6e1b76e480fc1e4d399a83b`
