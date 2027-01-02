# Termux:Dsh

> **非官方项目**。Termux:Dsh 不是 Termux 或 DeepSeek 的官方插件；名称中的 “Termux” 仅用于说明它在 Termux 生态中的兼容位置。发布前请阅读下面的[上游与合规说明](#上游与合规说明)。

Termux:Dsh 是一个 Android 悬浮窗前端：窗口里运行 DeepSeek Harness（DSH）Web，后端复用 Termux 里的 proot Ubuntu 环境，并直接以 Termux 用户身份执行 `dsh web`。同一个窗口可以在**浮窗 / 全屏 / 浮球**之间切换，不需要另起 Activity 或第二个 WebView。

当前版本：**2.2.58**

仓库：<https://github.com/102300671/termux-dsh>  
发布：<https://github.com/102300671/termux-dsh/releases/tag/v2.2.58>

![Termux:Dsh screenshot](docs/screenshot.png)

## 功能

- 浮窗、全屏、浮球共用同一个 WindowManager 窗口和 WebView；浮窗可拖动、缩放；浮球展开保留原页面；浮球内按 1:1 显示最近消息/状态的局部裁切，不缩小整页
- 全屏时不申请额外 Activity：隐藏系统栏，DSH Web 页面自身背景填顶部；页面内按钮由 DSH 侧 `dsh-mobile-xc` 补丁提供
- 自动读取 `/root/dsh.log` 的 DSH token；后端未运行时在 App 内启动 `proot-distro login ubuntu -- ... dsh web --no-open`
- `DshNative` JS bridge：通知、剪贴板、打开链接、文件桌面、虚拟屏（vscreen）等
- 本机 HTTP `127.0.0.1:3097` 与 `NotifyReceiver` 广播，供 DSH 插件调用原生能力；详见 [docs/NATIVE_API.md](docs/NATIVE_API.md) 和 [docs/NOTIFICATION_API.md](docs/NOTIFICATION_API.md)
- 文件桌面：只读 `DocumentsProvider` + token 化只读内容 URI，打开/定位真实文件，不复制、不导出
- 虚拟屏：`assets/vscreen.jar` + `assets/vscreen-src/`，LGPL-3.0 对应源码随包附带

## 运行要求

1. Android 7.0+（`minSdk 24`，`targetSdk 28`）。
2. **Termux 全家桶必须是同一把自签密钥签名的版本**。本应用声明了 `sharedUserId="com.termux"`、包名 `com.termux.dsh`，必须和 Termux 主程序及其共享 UID 插件使用同一用户和签名；不能和 F-Droid 官方 Termux 或官方插件混装。首次使用前需要卸载官方 `com.termux` 全家桶，迁移与重签步骤见 [docs/MIGRATION.md](docs/MIGRATION.md)。
3. 已安装可用的 Termux/Ubuntu（proot-distro）环境，里面装有 DSH；本应用不会把 DSH 或 Ubuntu 塞进 APK。
4. 用于加载 DSH 的 WebView/Chrome 内核（当前实现使用 WebViewUpgrade 和已安装的 Chrome）。
5. 首次启动需要在系统设置中授予“显示在其他应用的上层”权限；其他权限由应用内权限页申请。

### 上游与合规说明

这些是发布仓库时核对过的上游约束，不是法律意见：

- **Termux**（<https://github.com/termux/termux-app>）：README 说明 Termux 主程序及其插件使用 `sharedUserId="com.termux"`，设备上所有这些 APK 必须来自同一签名源；混装不同签名会失败。README 的 Forking 一节要求真正 fork Termux 主程序时修改包名并重编 bootstrap；本项目不是 Termux 主程序的 fork，而是额外插件，但同样受到共享 UID/签名约束。README 没有给出第三方使用 “Termux” 名称或官方图标的明确授权，因此这里是**非官方**使用，使用前请自行确认商标/名称风险；若上游提出要求，应改名或换图标。
- **DeepSeek Harness**（<https://github.com/deepseek-ai/deepseek-harness>）：`@deepseek-ai/dsh` 的许可证是 MIT（见 `LICENSES/MIT-dsh.txt`）。安装包中的 DSH 文档没有发现 CLA 或额外商标限制；本项目不冒充官方 DSH，只调用用户环境里已安装的 DSH。如果分发 DSH 代码或 `dsh-mobile-xc` 补丁，保留 MIT 许可和版权声明。
- **dsh-mobile-xc 0.6.19**：MIT，用来提供 DSH Web 内移动端顶部按钮和布局修正。本项目只附带针对它的 diff：`patches/dsh-mobile-xc-android-chrome.diff`。
- **WebViewUpgrade**：Apache-2.0，见 `LICENSES/Apache-2.0.txt`；用于绕过部分设备上旧 WebView/Chrome 内核的兼容问题。
- **vscreen**：LGPL-3.0；`assets/vscreen.jar` 的对应源码在 `assets/vscreen-src/`，许可证在 `assets/LGPL-3.0.txt`，来源见 `assets/VSREEN_NOTICE.txt`。

本仓库自身代码按 **GPL-3.0-only** 发布（`LICENSE`），与 Termux 生态常用许可证一致；第三方组件保留各自许可证。

## 仓库结构

```
AndroidManifest.xml
build.sh                 构建脚本（签名密钥不提交）
java/                    App 源码（DshFloatService、DshJsBridge 等）
res/                     Android 资源
libs/webviewup.jar       WebViewUpgrade
assets/                  虚拟屏 jar/源码、LGPL 文本
docs/                    接口、迁移、截图
patches/                 配套 DSH 补丁（dsh-mobile-xc 等）
LICENSE / LICENSES/      项目及第三方许可证
THIRD_PARTY_NOTICES.md   第三方声明
CHANGELOG.md             版本变更
```

配套的 DSH 侧插件/补丁（例如 `@local/android-desktop`、`@local/dsh-vscreen`、`@local/termux-notify`）需要在 DSH profile 中单独安装或打补丁；本仓库只带 App 需要的最小 dsh-mobile-xc diff 和说明。虚拟屏的 DSH 面板还会使用 `assets/vscreen-src/` 对应的 Android 服务。

## 构建

构建工具（`aapt2`、`javac`、`d8`、`zipalign`、`apksigner`）需在 PATH 中。签名密钥和密码不进入仓库，通过环境变量提供：

```bash
export ANDROID_JAR="$ANDROID_SDK_ROOT/platforms/android-33/android.jar"
export LAMBDA_STUBS="$ANDROID_SDK_ROOT/build-tools/35.0.0/core-lambda-stubs.jar"
export R8_JAR="$HOME/android-tools/r8.jar"
export DSH_KEYSTORE="$HOME/termux-dsh-signing/termux-dsh.keystore"
export DSH_KEYSTORE_PASS='<keystore password>'
export DSH_KEY_ALIAS=termuxdsh
export DSH_KEY_PASS='<key password>'
export VERSION_CODE=62
export VERSION_NAME=2.2.58
./build.sh
# 输出 dist/TermuxDsh-2.2.58.apk
```

`ANDROID_JAR`、`LAMBDA_STUBS`、`R8_JAR` 在脚本里有本机默认值，其他环境请显式设置。脚本不会自动生成密钥；请保存好签名密钥，后续升级必须继续使用同一把密钥。

## 发布

APK **不放在源码树里**，发布时作为 GitHub Release 的附件上传，例如：

```bash
gh release create v2.2.58 dist/TermuxDsh-2.2.58.apk \
  --title "Termux:Dsh 2.2.58" --notes-file CHANGELOG.md
```

当前仓库未配置 CI；构建机需要 Android SDK、Chrome/WebView 相关依赖和签名密钥。

## 文档

- [docs/MIGRATION.md](docs/MIGRATION.md)：从官方 Termux 迁到同签名全家桶
- [docs/NATIVE_API.md](docs/NATIVE_API.md)：`DshNative` JS bridge、HTTP 和广播接口
- [docs/NOTIFICATION_API.md](docs/NOTIFICATION_API.md)：通知接口和审批卡片
- [CHANGELOG.md](CHANGELOG.md)：版本记录
- [docs/RELEASE_HISTORY.md](docs/RELEASE_HISTORY.md)：历史里程碑 APK 总览
- `docs/releases/`：每个版本单独的 Release 日志

## 免责声明

这是社区项目，与 Termux 维护者和 DeepSeek 都没有隶属或背书关系。使用、分发或修改前请自行核对所用上游版本、许可证、商标和签名要求。
