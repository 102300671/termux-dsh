# Termux:Dsh 2.2.55

- 修复 DSH Web 首页从 WebView HTTP 缓存加载旧 HTML，导致页面继续使用旧 `dsh-mobile-xc` bundle、标题行/右侧内容再次下移。
- 应用加载和“刷新”都通过带时间戳参数的 URL 重新请求首页，不清理 WebView profile、不注入脚本；新 HTML 会引用当前插件 rev。

APK 文件：`TermuxDsh-2.2.55.apk`  
大小：153121 字节  
SHA-256：`4f003b6930c141e3270a7a9f04bc0d840a434fd7e84166463c6c80aeecb3648b`
