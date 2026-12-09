# 第四期验收报告（P4b：Jellyfin / Emby 媒体服务器）

- 日期：2026-12-08
- 被测包：`com.subplayer.app` v0.1.0 (debug)
- 设备：PNM-AN20（Android 16）
- 构建：`gradlew :app:assembleDebug` → BUILD SUCCESSFUL

## 1. 实现

`JellyfinClient` 覆盖 SubPlayer 需要的四个调用（Emby 同构，共用一套）：

| 用途 | 请求 |
|---|---|
| 登录 | `POST /Users/AuthenticateByName`，Header 带 `MediaBrowser Client/Device/DeviceId/Version` |
| 媒体库 | `GET /Users/{userId}/Views?api_key=` |
| 条目 | `GET /Users/{userId}/Items?parentId=&api_key=` |
| 直连播放 | `GET /Videos/{itemId}/stream?static=true&api_key=` |

接入统一的 `RemoteAccess`，于是复用同一套浏览 UI：

- `/` → 媒体库列表（`/v/<id>/`）
- `/v/<id>/`、`/i/<id>/` → 该父级下的条目；文件夹继续下钻 `/i/<id>/`，可播条目编码成 `/f/<itemId>/<name>`
- `playUrl()` 从 `/f/<itemId>/...` 里取出 itemId 拼直连流地址
- Token 按 `server|user|password` 缓存在内存，401/403 直接抛「账号或密码错误」

`ServerScreen` 从静态占位改成真表单：Jellyfin/Emby 切换、地址/用户名/密码、`连接服务器`
（地址为空时按钮禁用）；连接成功即写入连接列表并进入浏览页。

## 2. 测试方式

真实 Jellyfin 服务器不可得，因此写了一个最小 API mock `tools/jellyfin_mock.py`
（同样的 `adb reverse` 套路映射到设备本机）：

```
adb reverse tcp:19096 tcp:19096
python tools/jellyfin_mock.py testdata\dav 19096 test test123
```

curl 先验四类接口（登录返回 AccessToken、Views/Items 返回 JSON、stream 支持 Range 206），
再上真机走完整 UI 链路。

## 3. 实测结果（对 mock 服务器）

| 步骤 | 结果 | 证据 |
|---|---|---|
| 连接出现在「本地网络」并标 `Jellyfin` | ✅ | `jf01.xml` |
| 打开 → 拉到媒体库「测试媒体库」 | ✅（登录 + Views 通过） | `jf02-libraries.png` |
| 进入媒体库 → 条目 `remote_test` | ✅（Items 通过） | `jf03.xml` |
| 播放 → `1/1 • remote_test`，00:04/00:10 画面正常 | ✅（stream 直连 + Range） | `jf05-play.png` |
| 媒体库页新表单渲染 | ✅ | `jf07-server-form.png` |

进程全程存活（`ps` 可见 `com.subplayer.app`）。

## 4. 本轮修复的缺陷

1. **Jellyfin 条目点不进播放**：条目名 `remote_test` 没有扩展名，被「视频扩展名白名单」过滤，
   导致可播列表为空，播放页显示 `1/0 •` 黑屏。现在 Jellyfin 后端不做扩展名过滤。
2. **空列表仍打开播放页**：`playable` 为空时直接返回，不再构造残缺的播放页。
3. **切换侧栏 Tab 不退出远程浏览**：浏览态优先级高于 Tab，点其它 Tab 仍停在远程目录。
   现在选 Tab 会清掉 `browserConnection`。
4. **远程条目显示 `0 B`**：大小为 0 时不渲染尺寸胶囊（Jellyfin 列表不带体积）。

## 5. 未验证的部分（必须说明）

- **表单输入 → 点「连接服务器」**这段没有自动化跑通：设备的输入法会把 `http://127.0.0.1:19096`
  这类 ASCII 改写成全角（`HTTP：／／…`），换 Google Latin IME 仍复现，属 ROM/`adb input text` 的
  字符映射问题，不是应用缺陷。表单渲染已截图确认；连接逻辑本身用「已存储连接」跑通了
  （走的正是 `ServerScreen.onConnect` 之后同一条 `RemoteAccess` 路径）。
- 只验证了 Jellyfin；Emby 只是同一客户端的另一个入口标签，未单独验证。
- mock 只提供单个媒体库、单个条目，未验证分页（`StartIndex/Limit`）、搜索、剧集层级（Season/Episode）。
- 未接 Jellyfin 的图片接口（封面/缩略图仍是通用图标）。

## 6. 下一步

P5：音乐库（MediaStore audio + 迷你播放条联动）；P6：设置项落地（语言/深色/手势/播放器布局）、
搜索与排序。另外远程封面图（Jellyfin `Primary`/`Backdrop`）也需要补。
