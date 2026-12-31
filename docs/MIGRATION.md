# Termux:Dsh 迁移说明（自签 Termux 全家桶）

## 为什么必须迁移
- 现有 `com.termux` / `Termux:Float` / `Termux:API` / `Termux:GUI` / `Termux:Styling` 共用 UID 10338、`sharedUserId=com.termux`，签名来自 F-Droid。
- `Termux:Dsh` 要直接复用这个环境（共享 UID、直接访问 `$PREFIX` 和 proot），必须与它们同签名。
- 无法拿到 F-Droid 私钥，所以只能用**同一把自签密钥**重签整套 Termux，并卸载旧包后重新安装。
- 重签本身不删数据；删数据的是卸载安装。以下 APK 已全部用 `termux-dsh.keystore`（CN=Termux:Dsh，SHA-256 `bd920b9a631143ac892d850fd0f6b6da061ef19e03962a740160d00ca5758bd1`）重签。

## 已准备好的文件
设备上 `/sdcard/termux-dsh-migration/`：
- `termux-files.tar`：当前 `/data/data/com.termux/files` 的完整备份（**压缩包内路径是 `files/...`，解压到 `/data/data/com.termux`**）
- `apks/termux-0.118.3-resigned.apk`
- `apks/termux-api-0.53.0-resigned.apk`
- `apks/termux-gui-0.1.6-resigned.apk`
- `apks/termux-styling-0.32.1-resigned.apk`
- `apks/TermuxDsh-2.0.0-plugin.apk`（新 Termux:Dsh，`sharedUserId=com.termux`，直接用同 UID 启动 proot dsh）
- `apks/optional-termux-float-0.17.0-resigned.apk`（可选：旧的 Float 重签版；Termux:Dsh 不再需要它）
- `restore-in-termux.sh`（备用恢复脚本）

## 迁移步骤（会终止当前 Termux 里的 DSH 会话，请在方便时操作）
1. 确认 Chrome（`com.android.chrome` 136）还在，别卸载它。
2. 用系统设置、MT 管理器或 adb，**卸载所有共享 UID 包**：
   - `com.termux.dsh`（旧的独立版 Termux:Dsh，也一起卸载）
   - `com.termux.window`（Termux:Float）
   - `com.termux.api`
   - `com.termux.gui`
   - `com.termux.styling`
   - `com.termux`（Termux 主程序，最后卸）
   注意：只卸载共享 UID 的包；`com.termux.x11` 是独立 UID，可以不动。
3. 按顺序安装（都在 `/sdcard/termux-dsh-migration/apks/`）：
   - `termux-0.118.3-resigned.apk`
   - `termux-api-0.53.0-resigned.apk`
   - `termux-gui-0.1.6-resigned.apk`
   - `termux-styling-0.32.1-resigned.apk`
   - `TermuxDsh-2.0.0-plugin.apk`
   
   安装时华为会弹“外部来源/风险提示”，选“继续安装 / 仍然安装”。这些 APK 已与旧包签名不同，必须先卸载旧包，不能覆盖安装。
4. **先打开 `Termux:Dsh`**（不要先打开 Termux 主程序）：
   - 首次启动会请求存储权限，点“允许”（Files and media / 文件和媒体）。
   - App 会自动把 `/sdcard/termux-dsh-migration/termux-files.tar` 解压回 `/data/data/com.termux`，显示“正在恢复 Termux 环境（首次迁移）…”。
   - 恢复完成后会自动启动 `dsh web`（直接以 shared UID 运行 `proot-distro login ubuntu`，不再需要 RUN_COMMAND / allow-external-apps），并自动读取 proot 里的 `/root/dsh.log` 中最新 token 注入登录页。
   - 若期间弹出 Chrome 内核准备进度，属正常。
5. 恢复完成后再打开 Termux 主程序检查终端是否正常；`Termux:Float` 不用再装（它只是浮窗终端；Termux:Dsh 已是 DSH 前端）。

## 如果自动恢复失败
在 Termux 主程序里打开终端（首次启动会有自己的 bootstrap），授予存储权限后执行：
```
/system/bin/tar -xof /sdcard/termux-dsh-migration/termux-files.tar -C /data/data/com.termux
```
等它跑完，退出并重启 Termux / Termux:Dsh。注意不要用正在运行的 Termux 自己的 `tar` 解压到正在使用的 `$PREFIX` 上；用 `/system/bin/tar` 或在 Termux:Dsh 里完成。

## 说明
- 迁移后 `Termux:Dsh` 的包数据是新的（WebView Cookie 等会丢），但会自动读 `/root/dsh.log` 中的 token 登录；会话和工作区都随 Termux 数据恢复。
- 已重签 APK 以后不能再通过 F-Droid/Google Play 更新（更新要重新用同一把自签密钥签名）。Chrome 136 APK 未改动。
- 当前安装的官方 Termux 全家桶和旧 `com.termux.dsh` 尚未卸载；本目录只是准备好的迁移包。

## 备份范围（核心环境）
完整 rootfs 超过 60GB（大量 AI 工具/虚拟环境/文档），因此 `termux-files.tar` 是**核心环境备份**，保留：
- `/data/data/com.termux/files/home`（Termux 家目录）
- `/data/data/com.termux/files/usr`（Termux prefix、proot-distro、Ubuntu 容器）
- proot 内 `/root/.nvm`、`/root/.dsh` 的会话/配置/插件、`/root/code/re` 等主要工作区
排除（清单见 `backup-excludes.txt`，均可在需要时重新安装/下载）：
- 缓存/文档：`/root/.cache`、`/root/.npm`、`.cargo/registry`、`.gradle`、`.m2`、`.rustup` 的 HTML 文档与下载、`.local/share/pnpm`、`.local/share/uv`、`/usr/share/{doc,man}`、cmake Help、Ruby gem 文档、`/var/cache`、`/var/log`
- 大型用户项目/工具：`/root/Napcat`、`/root/venv`、`/root/.bailian`、`/root/code/bot`、`/root/.vscode-server`、`.dsh/{tools,work,backups,cache,attachments,exports}`
- 占位/异常目录：`.l2s`、`rootfs/mnt/sdcard`
如果你需要上述被排除目录，请在卸载前先自行用 MT/终端另外拷贝；当前备份只覆盖核心 Termux + DSH 环境。

## 最终备份范围（52GB，已校验 tar 结束块完整）
`termux-files.tar` 是核心环境备份，保留 Termux home/prefix、proot Ubuntu 基本系统、`/root/.nvm`、`/root/.dsh` 主体、`/root/code` 工作区（含 `/root/code/re`）等。
因完整环境超过 100GB，排除以下可重装/可重新下载的内容（完整清单见同目录 `backup-excludes.txt`）：
- 缓存/文档：`/root/.cache`、`/root/.npm`、`.cargo/registry`、`.gradle`、`.m2`、`.rustup` 的文档与 downloads、`.local/share/pnpm`、`.local/share/uv`、`/usr/share/{doc,man}`、cmake Help、Ruby gem 文档、`/var/cache`、`/var/log`、`/root/.dsh/*/uv-cache`；Termux home 的 `.cache` 未排除（含 ccache 等）
- 大型工具链/项目环境：`/root/uk`(Android SDK)、`/root/miniforge3`、`/home/linuxbrew`、`/root/.trae-cn-server`、`/root/.venvs`、`/root/venv`、`/root/Napcat`、`/root/.bailian`、`/root/code/bot`、各项目 `.venv`、`/root/.vscode-server`、`.dsh/{tools,work,backups,cache,attachments,exports}`
- 会递归/指向 `/sdcard` 的挂载别名：`rootfs/data/data/com.termux`、`rootfs/storage`、`rootfs/mnt`、`rootfs/sdcard`、`rootfs/.l2s`、`rootfs/proc`、`rootfs/sys`、`rootfs/dev`
上面被排除的大型开发环境/项目数据仍在旧 Termux 数据里；**一旦卸载就没了**。如需要，请在卸载前另行备份（当前 /sdcard 剩余空间约 54GB，可能放不下全部）。
`tar` 退出码为 2，仅因备份期间 `proot-distro/ubuntu/shm` 下的临时 socket/policy 文件被删除（`File removed before we read it`），不影响归档结束和核心内容。
