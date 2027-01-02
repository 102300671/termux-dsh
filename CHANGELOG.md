# Changelog

## 2.2.77

- 首次加载页面时注销 Service Worker、删除 Cache Storage 和 WebView 缓存后重载一次，保证新的 `dsh-mobile-xc` bundle 真正生效。
- `mainPanel` 改为绝对定位填满 `centerCol`，修复中心会话容器高度只有 358 CSS 导致输入框上移、底部大块空白。
- 键盘不再由 App 重复让位；DSH Web 的键盘 frame 脚本在 Termux:Dsh 下停用。

## 2.2.75

- 修复 DSH 0.4 会话容器高度：`centerCol` 高 578 而 `mainPanel` 只有 358，导致 `scrollBody` 仅 282、输入框上方/下方错位。
- `dsh-mobile-xc` 移动壳样式强制 `mainPanel` 填满 `centerCol`（`height:100%; flex:1 1 0`）。
- 键盘由 App 原生按窗口与键盘实际重叠量让位，DSH Web 键盘 frame 脚本在 Termux:Dsh 下停用。

## 2.2.64

- 去掉 App 原生的 IME bottomMargin 让位，键盘显示时不再与 DSH Web 的 `visualViewport` 让位叠加，解决“唤起输入法后内容再上移一截”。
- 浮窗/全屏底部的原生容器尺寸在 2.2.62 日志中已确认填满；本版去掉重复的 IME 留白。

## 2.2.63

- 浮窗/全屏底部 inset 修复落地：只有在 `WindowInsets.isVisible(ime)` 为真时才让出输入法高度；退出浮球、进出全屏时底部 margin 归零并重新请求 insets。
- 运行日志确认浮窗 `window=2059、webContainer/WebView=1913、页面 frame=577 CSS`，三者都填满可用高度。
- 移除诊断日志。

## 2.2.59

- 浮球裁切修复：优先取可见且面积最大的聊天区域，取最后一条可见内容并居中；找不到消息时回退到输入框上方的中心区域。
- 浮球裁切日志已移除。
- 相机/相册仍位于 `/` 菜单“添加”分组。

## 2.2.58

- 修复浮球裁切取到隐藏聊天容器、显示左上角的问题：只选择可见且面积最大的 `[data-chat-flow]`，并取其中最后一条可见消息/状态块的中心裁切。
- 相机/相册入口保持在“添加”分组，随 2.2.57 一起发布。

## 2.2.57

- DSH `/` 指令菜单新增“相机”“相册”，放在“添加”分组下；点击后直接唤起系统相机/相册，选中的图片由 DSH 作为附件处理。
- App 的 WebView 文件选择器支持 `capture` 请求，走系统相机拍照并用 FileCacheProvider 的临时写权限保存结果。
- 浮球不再缩放整页，改为按 1:1 裁切并居中显示最近一条消息/状态块（之前回复或停止状态附近）；每 2.5 秒刷新裁切位置。
- 增加 `patches/dsh-commands-add-media.py`，用于把相机/相册命令放进“添加”分组。

## 2.2.56

- 浮窗尺寸/最大高度改用真实屏幕 `getRealMetrics()`，修复服务拿到半屏兼容尺寸时浮窗“拉不长”、默认高度只有半屏的问题。
- 浮窗右下角缩放手柄从 34dp 增大到 44dp，并置于最上层，减少被页面按钮遮挡。
- 浮球移动范围同步按真实屏幕计算。

## 2.2.55

- 修复 DSH Web 首页从 WebView HTTP 缓存加载旧 HTML，导致页面继续使用旧 `dsh-mobile-xc` bundle、标题行/右侧内容再次下移。
- 应用加载和“刷新”都通过带时间戳参数的 URL 重新请求首页，不清理 WebView profile、不注入脚本；新 HTML 会引用当前插件 rev。

## 2.2.54

- 修复浮球状态 WebView 被 `onPause`/`pauseTimers` 挂起，导致 DSH 页面在浮球期间和展开后都不再刷新。
- 浮球仍保留页面、不释放；只在全屏失焦隐藏时释放页面；移除浮球状态的 WebView 暂停逻辑。

## 2.2.53

- 阶段 1：清理 App 壳层。删除兜底注入脚本、调试文件写入、SW/缓存/WebView profile 清理、localhost 与 cache-buster、3.5 秒后的补注入。
- App 只保留 WebView + `DshNative` bridge；Web 内按钮和布局全部由 `dsh-mobile-xc` 补丁提供。
- `dsh-mobile-xc` 的 350ms 轮询改为 `resize` / `visibilitychange` 事件，以及 native 侧模式切换时调用 `sync`。
- 从 AndroidManifest 移除遗留的 `DshFullscreenActivity`。
- 浮球不释放页面；全屏失焦隐藏时才释放。

## 2.2.52

- 缩到浮球不再释放 WebView 页面，取消 30 秒回收计时；浮球展开保留页面状态。
- 浮球状态暂停 WebView JS 定时器/动画，展开时恢复。

## 2.2.51

- 缩到浮球后保留页面 30 秒；期间展开不重新加载；超时或系统内存不足才释放。
- 切到其他 App 仍立即释放页面。

## 2.2.50

- 全屏失焦或最小化成浮球时，把 WebView 页面释放为 `about:blank`，返回时重载；降低隐藏态 WebView 渲染器占用。

## 2.2.49

- Web 内刷新/重启/缩小/退出全屏按钮可在整个视口内拖动。
- 顶栏和左侧栏按钮随移动端 app shell 一起下移，修复侧栏按钮单独顶格的问题。

## 2.2.44

- 全屏 WebView 铺满整屏；顶部填充改用 DSH Web 页面自身背景。
- Web 顶部按钮改由 DSH Web 内渲染；浮窗标题栏去掉“权限”按钮。
- 修复 `BUTTONS` 定义缺失导致 Web 内按钮一直未生效的问题。

## 2.2.33

- 文件打开改用只读 token 化 ContentProvider（`com.termux.dsh.openfiles`），避免 SAF 临时授权失效；不复制、不导出文件。

## 2.2.23

- 全屏不再启动独立 `DshFullscreenActivity/WebView`；同一窗口/同一页面在浮窗、全屏、浮球间切换，加载和滚动状态不丢。

## 2.2.0–2.2.22

- 浮窗、全屏、浮球三态；自动读取 `/root/dsh.log` token；WebViewUpgrade 内核。
- 虚拟屏（vscreen）和 adb 集成。
- 原生文件桌面接口：`/desktop/open`。
- 原生通知接口、DshNative bridge、本机 HTTP 3097、权限页。
- 无键盘适配、文件上传、麦克风请求、焦点归还、共享 UI 状态和审批路由。

## 2.0.0–2.1.0

- 共享 UID 方案：与 Termux 同签名、同 `sharedUserId=com.termux`，直接访问 Termux 环境和 proot Ubuntu。
- 从全屏 Activity 前端演进到可拖动缩放的悬浮窗前端。
