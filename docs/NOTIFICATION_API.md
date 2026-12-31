# Termux:Dsh 原生通知接口

Termux:Dsh 提供两种方式让 DSH 插件触发 Android 原生通知（Android 12 上无需额外通知权限）：

## 0. 令牌
应用第一次启动（或弹出悬浮窗）后会在 Termux home 生成令牌文件：

```
/data/data/com.termux/files/home/.termux-dsh-notify.token
```

权限 600，只有 Termux UID（以及宿主的 Termux 插件/DSH）能读。插件使用前先读取：

```sh
TOKEN=$(cat /data/data/com.termux/files/home/.termux-dsh-notify.token)
```

## 方式一：本机 HTTP 接口（推荐，Termux:Dsh 悬浮窗运行时可用）
端口：`127.0.0.1:3097`

```sh
curl -sS -X POST http://127.0.0.1:3097/notify \
  -H "X-DSH-Token: $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"title":"DSH","content":"任务完成","id":1001}'
```

JSON 字段：
- `title`：标题，默认 `Termux:Dsh`
- `content`：正文（也接受 `message` / `text` 字段）
- `id`：通知 ID，默认 `1001`；相同 ID 会更新旧通知，不同 ID 则叠加
- `tag`：可选通知 tag

返回 `{"ok":true}`。App 没运行（没有悬浮窗服务）时该端口不可用。

## 方式二：广播接口（App 进程未运行时也可拉起）
```sh
am broadcast -n com.termux.dsh/.NotifyReceiver \
  -a com.termux.dsh.action.NOTIFY \
  --es token "$TOKEN" \
  --es title "DSH" \
  --es content "任务完成" \
  --ei id 1001
```

可用 extra：`token`（必填）、`title`、`content`/`message`/`text`、`id`（int）、`tag`。
在 proot Ubuntu 里可以用 `/system/bin/am`；Termux 宿主里可以用 `am` 或 `termux-am`。

## 通知行为
- 通知渠道 `dsh_alerts`，重要性 HIGH（可振动、可弹横幅）
- 点击通知会打开 Termux:Dsh（启动/恢复悬浮窗）
- 应用同时另有低重要性的悬浮窗保活通知（渠道 `dsh_float`）


## 通知选项（可点击按钮）
`/notify` 和广播接口可额外传：
- `options`：数组，最多 5 项；每项是字符串，或 `{"id":"allow","label":"允许"}`。会渲染成 Android 通知操作按钮。
- `resultKey`：可选，结果文件 key；不传时按 `tag-id`（无 tag 时按 `id`）生成。
- 点击某个选项后：写入 `/data/data/com.termux/files/home/.termux-dsh-notify-results/<resultKey>.json`，内容含 `id/tag/resultKey/optionId/label/title/content/at` 与 `ok:true`，并取消该通知。
- 本机 HTTP 读取结果：`GET /notify/result?key=<resultKey>`（需要令牌）；`&clear=1` 读取后删除。也可直接读上面的 JSON 文件。
- 广播方式：`--es options '<JSON 数组>' --es resultKey '<key>'`（JSON 里的非 ASCII 可先转成 `\uXXXX`，避免 `am` 传参问题）。
- JS 桥 `DshNative.notifyJson(...)` 同样支持 `options` / `resultKey`。

示例：
```json
{
  "title": "需要你批准",
  "content": "允许执行这个操作吗？",
  "id": 20001,
  "options": [
    {"id": "allow", "label": "允许"},
    {"id": "deny", "label": "拒绝"}
  ],
  "resultKey": "approval-20001"
}
```


## App 表面状态（审批路由）
`GET /ui/state`（需要令牌）返回 `{"ok":true,"mode":"fullscreen|float|bubble|background","updatedAt":...}`：
- `fullscreen`：全屏 Activity 在前台
- `float`：普通浮窗可见
- `bubble`：浮球
- `background`：应用不在上述表面（含服务未运行）
供 `@local/termux-notify` 决定审批走 App 卡片还是通知。
