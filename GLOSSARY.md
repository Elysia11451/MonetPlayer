# 术语表（domain-modeling）

播放器只有三个概念在流动：**曲目 → 可播 → 正在播**。其余都是它们的属性。

## Track（曲目）
一首**歌**的元数据快照，不含任何"怎么拿到声音"的信息。
字段：`id`（曲库内稳定）、`title`、`artist`、`album`、`durationMs`、`sourceId`。
> 关键：Track 不知道自己来自本地还是网络。任何"这是本地文件"的判断出现在 Track 上都是设计错误。

## TrackSource（曲目来源）
能产出一批 Track 的东西：本地曲库、以后可能有"网易云歌单"。
`SourceResolver.resolve(track): Playable?` 是它唯一的动作。

## Playable（可播）
一个**已经拿到、可以直接交给播放器**的东西：URI + 该 URI 存活多久（`expiresAt`）。
本地文件的 `expiresAt` 是无限；在线地址会过期，所以必须有这个字段。
> 这是整个项目最重要的一处区分：**"知道有这么首歌" ≠ "现在能播它"**。UI 只认 Playable。

## Lyric（歌词）
`lines: List<LyricLine>`，每行有 `timeMs` 与 `text`。`timeMs == null` 表示无时间轴（纯文本歌词）。
逐字同步（karaoke）**不在本期**：lrclib 的 `hasWordSync` 实测多为 false。

## Artwork（封面）
`ArtworkKind`：`Embedded`（文件自带）→ `Local`（系统相册/曲库）→ `Remote`（Deezer/iTunes）→ `Generated`（RoundedPolygon 占位）。
按此顺序找，找到即停，**miss 不重试**。

## Fill（补全）
"Track 缺歌词/封面 → 去外面找 → 只写 App 私有 cache"这件事。
只在**开始播放时**触发一次。失败静默，绝不弹窗、绝不在 UI 留 loading 残留。

## Playback（播放）
`PlaybackState`：`Idle / Buffering / Playing / Paused / Error`。
`RepeatMode`：`Off / One / All`；`Shuffle`：布尔。

---
## 边界约定
- **不往 `/sdcard` 写任何东西**（不生成 `.lrc`、不存封面文件）。所有补全产物进 `context.cacheDir`。
- 通话录音目录（`MIUI/sound_recorder`）与 `.recycle` **永不扫描、永不读取**。
- UI 层不得出现 `content://media/external` 之类的字面量；那属于 `LocalFileSource` 内部。
