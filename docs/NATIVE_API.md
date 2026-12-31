# Termux:Dsh 权限与原生能力接口

## 1. 权限清单
`AndroidManifest.xml` 已声明常见可申请权限，包括：

- 网络/WiFi：`INTERNET`、`ACCESS_NETWORK_STATE`、`CHANGE_NETWORK_STATE`、`ACCESS_WIFI_STATE`、`CHANGE_WIFI_STATE`、`CHANGE_WIFI_MULTICAST_STATE`、`NEARBY_WIFI_DEVICES`
- 存储/媒体：`READ/WRITE_EXTERNAL_STORAGE`、`MANAGE_EXTERNAL_STORAGE`、`READ_MEDIA_IMAGES/VIDEO/AUDIO`、`READ_MEDIA_VISUAL_USER_SELECTED`、`ACCESS_MEDIA_LOCATION`
- 相机/录音：`CAMERA`、`RECORD_AUDIO`、`MODIFY_AUDIO_SETTINGS`
- 定位：`ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION`、`ACCESS_BACKGROUND_LOCATION`
- 联系人/日历/账户：`READ/WRITE_CONTACTS`、`GET_ACCOUNTS`、`READ/WRITE_CALENDAR`、`READ/WRITE_SYNC_SETTINGS`、`READ_SYNC_STATS`
- 电话/短信：`READ_PHONE_STATE`、`READ_PHONE_NUMBERS`、`CALL_PHONE`、`ANSWER_PHONE_CALLS`、`READ/WRITE_CALL_LOG`、`READ/RECEIVE/SEND_SMS`、`RECEIVE_MMS`、`RECEIVE_WAP_PUSH`、`ADD_VOICEMAIL`、`USE_SIP`、`READ/WRITE_VOICEMAIL` 等
- 传感器/生物识别：`BODY_SENSORS`、`ACTIVITY_RECOGNITION`、`USE_BIOMETRIC`、`USE_FINGERPRINT`
- 蓝牙/NFC：`BLUETOOTH`、`BLUETOOTH_ADMIN`、`BLUETOOTH_SCAN/CONNECT/ADVERTISE`、`NFC`
- 系统/特殊：`SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE`、`POST_NOTIFICATIONS`、`VIBRATE`、`WAKE_LOCK`、`RECEIVE_BOOT_COMPLETED`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`SCHEDULE_EXACT_ALARM`、`USE_EXACT_ALARM`、`USE_FULL_SCREEN_INTENT`、`WRITE_SETTINGS`、`PACKAGE_USAGE_STATS`、`ACCESS_NOTIFICATION_POLICY`、`SET_ALARM`
- 包管理：`QUERY_ALL_PACKAGES`、`REQUEST_INSTALL_PACKAGES`、`REQUEST_DELETE_PACKAGES`
- 其他：`KILL_BACKGROUND_PROCESSES`、`REORDER_TASKS`、`GET_TASKS`、`EXPAND_STATUS_BAR`、`SET_WALLPAPER`

**运行时授权**：悬浮窗标题栏点“权限”打开权限页，点“一键申请全部运行时权限”逐项授权；短信/通话记录等敏感权限在 Android 12 上可能被系统拒绝或需要系统设置。特殊权限（所有文件、安装未知应用、修改系统设置、使用情况访问、勿扰模式、精确闹钟、忽略电池优化、悬浮窗）都在权限页提供入口。

> 系统签名/特权权限（如 `WRITE_SECURE_SETTINGS`、`INSTALL_PACKAGES`、`READ_LOGS`）普通应用无法获得，未列入。

## 2. WebView JS 桥（写 DSH 客户端插件最方便）
DSH 页面和客户端插件里可直接调用 `window.DshNative`：

```js
// 通知
DshNative.notify("DSH", "任务完成");
DshNative.notifyWithId("DSH", "任务完成", 1001);
DshNative.notifyJson(JSON.stringify({title:"DSH", content:"任务完成", id:1001, tag:"job"}));
DshNative.cancelNotification(1001);

// 其他原生能力
DshNative.toast("已复制");
DshNative.vibrate(200);
DshNative.setClipboard("hello");
const text = DshNative.getClipboard();
DshNative.openUrl("https://example.com");
DshNative.shareText("分享内容");
const info = DshNative.getDeviceInfo();      // JSON 字符串
const loc  = DshNative.getLocation();        // JSON 字符串（需定位权限）
const perm = DshNative.getPermissionStatus();// JSON 字符串
DshNative.requestPermissions();              // 打开权限页
const sms = DshNative.sendSms("10086", "hello"); // JSON 字符串
const contacts = DshNative.getContacts();       // 需要通讯录权限
const apps = DshNative.getInstalledApps();      // JSON 字符串
const accounts = DshNative.getAccounts();       // 需要账户权限
```

## 3. 本机 HTTP 接口
服务运行（悬浮窗打开）时监听 `127.0.0.1:3097`，所有请求需带令牌：

```
TOKEN=$(cat /data/data/com.termux/files/home/.termux-dsh-notify.token)
-H "X-DSH-Token: $TOKEN"   # 或 Authorization: Bearer $TOKEN
```

| 方法 | 路径 | JSON / 说明 |
|---|---|---|
| POST | `/notify` | `{"title","content","id","tag"}` |
| POST | `/toast` | `{"text"}` |
| POST | `/vibrate` | `{"ms":200}` |
| POST | `/clipboard/set` | `{"text"}` |
| GET | `/clipboard/get` | 返回 `{"ok":true,"text":"..."}` |
| POST | `/open` | `{"url"}` |
| POST | `/share` | `{"text"}` |
| POST | `/permissions/request` | 打开权限页 |
| GET | `/permissions/status` | 权限状态 JSON |
| GET | `/device` | 设备/电量 JSON |
| GET | `/location` | 最近位置 JSON（需定位权限） |
| POST | `/sms/send` | `{"address","text"}`（需 SEND_SMS） |
| GET | `/contacts` | 通讯录 JSON（需 READ_CONTACTS） |
| GET | `/apps` | 已安装应用 JSON |
| GET | `/accounts` | 账户 JSON（需 GET_ACCOUNTS） |

## 4. 广播接口
```
TOKEN=$(cat /data/data/com.termux/files/home/.termux-dsh-notify.token)
am broadcast -n com.termux.dsh/.NotifyReceiver \
  -a com.termux.dsh.action.NOTIFY \
  --es token "$TOKEN" --es title "DSH" --es content "任务完成" --ei id 1001
```
申请权限：`-a com.termux.dsh.action.REQUEST_PERMISSIONS --es token "$TOKEN"`。

## 5. 当前已实现 vs 仅声明权限
已实现接口：通知、toast、振动、剪贴板读写、打开 URL、分享、设备/电量信息、最近位置、权限状态/申请、短信发送、通讯录、已安装应用、账户列表。
相机拍照、录音、日历读写、文件选择等原生能力已声明权限，但尚未实现对应的脚本接口；可按同一套 JS 桥/HTTP/广播方式继续加。


## 6. 虚拟屏（vscreen）
Termux:Dsh 内置与 Termux:Float 同 UID 的 adb 调用：通过 Termux 里可用的 adb（无线调试/本机 adb server）把 APK 内的 `vscreen.jar` 推到 `/data/local/tmp`，以 shell(uid 2000) 启动虚拟屏服务，再由本应用代理给插件。

- 前置：Termux 里 `adb devices` 能看到本机设备（Termux:Dsh 共享 Termux UID，直接复用同一个 adb server）
- 首次调用会自动 push jar、启动 `app_process`，之后复用；60 秒无请求自动退出，悬浮窗服务运行时每 10 秒心跳续期
- 截图像素路径：`/sdcard/DeepSeekHarness/vscreen/vscreen-*.png`（虚拟屏服务写入，Termux/DSH 可读）

JS 桥（返回 JSON 字符串）：
```js
DshNative.vscreenCreate(720, 1280, 320);
DshNative.vscreenStatus();
DshNative.vscreenLaunch("com.android.settings");
DshNative.vscreenSee(0);          // 写 PNG，返回 path 与屏幕尺寸/缩放
DshNative.vscreenPreview();       // 返回 previewB64（JPEG）
DshNative.vscreenTap(0.5, 0.5);   // 分数坐标
DshNative.vscreenTapPx(360, 640); // 像素坐标
DshNative.vscreenSwipe(0.8, 0.5, 0.2, 0.5, 300);
DshNative.vscreenSwipePx(800, 600, 200, 600, 300);
DshNative.vscreenKey(4);          // KEYCODE_BACK
DshNative.vscreenClose();
```

HTTP：复用 `127.0.0.1:3097` 的令牌，直接代理 vscreen 的 GET API：
```
GET /vscreen/ping
GET /vscreen/status
GET /vscreen/create?width=720&height=1280&dpi=320
GET /vscreen/launch?pkg=com.android.settings
GET /vscreen/see?grid=0
GET /vscreen/preview
GET /vscreen/tap?fx=0.5&fy=0.5
GET /vscreen/swipe?fx1=0.8&fy1=0.5&fx2=0.2&fy2=0.5&dur=300
GET /vscreen/key?keycode=4
GET /vscreen/close
```
内部 vscreen 服务端口 `127.0.0.1:8997`，令牌文件 `/data/data/com.termux/files/home/.termux-dsh-vscreen.token`（一般不用手填，接口会自动处理）。源码与 LGPL-3.0 声明见 APK 内 `assets/vscreen-src/` 与 `assets/VSREEN_NOTICE.txt`。


## 7. WebView 上传/麦克风
- `<input type=file>` 由 `WebChromeClient.onShowFileChooser` + `FilePickerActivity` 调起系统选择器；选中的文件复制到应用缓存，通过 `content://com.termux.dsh.filecache/...` 交给 WebView（`FileCacheProvider`，只读、非导出）。
- `getUserMedia({audio:true})` 由 `WebChromeClient.onPermissionRequest` 处理：当 `RECORD_AUDIO` 已授权时直接 `grant(RESOURCE_AUDIO_CAPTURE)`，否则 deny。
