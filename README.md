# 莫奈 · MonetPlayer

一个本地优先的 Android 音乐播放器，界面按 Material 3 Expressive 设计：动态取色、连续曲率圆角、弹簧动效和玻璃质感的底栏，同时支持本地曲库与网易云音乐。

> 当前版本：0.9.5 · 最低 Android 10（API 29）· Kotlin + Jetpack Compose

## 功能

- **本地曲库**：自动扫描系统音频库，也可以从系统文件选择器手动导入音频；搜索、排序、多选和批量加入队列。
- **播放**：基于 Media3 / ExoPlayer，支持后台播放、媒体通知栏与 Media Session；顺序 / 随机 / 单曲循环；可拖拽排序的播放队列。
- **歌词**：读取内嵌歌词和 LRC，联网补全缺失歌词；支持逐字歌词高亮、点击歌词行跳转、全屏歌词页。
- **封面与配色**：读取内嵌封面，缺失时从 Deezer / iTunes 检索；根据壁纸或专辑封面生成 Material You 配色。
- **网易云音乐**：账号登录、每日推荐、推荐歌单、我的歌单、搜索与在线播放（可选音质）。
- **歌单与收藏**：收藏歌曲、创建和管理歌单、拖拽调整顺序；歌单详情支持多选后批量收藏 / 取消收藏、加入其他歌单，歌单页可在「网易云」与「本地」之间左右横滑切换。
- **更新与缓存**：设置里检查更新，发现新版本后可直接下载并调起安装器，也可前往 GitHub 发布页；清理缓存前显示当前占用，确认后清理应用缓存与音乐缓存。
- **外观**：深色模式、2021 / 2025 配色规范、10 档圆角、三档动效（沉浸 / 标准 / 灵动）、G2 连续曲率形状、悬浮胶囊底栏与迷你播放条；播放页动画设计可选「经典」（默认，保持仓库 0.9.4 的配色、封面回弹与简洁控制条）或「律动」（黑胶跟手翻页、临界阻尼翻页弹簧、2025 表面着色、壁纸 Fidelity 取色和玻璃质感底栏）。律动模式的播放页底部按钮统一收进高斯模糊玻璃导航条，支持一键横屏；首页迷你条增加进度条和切歌键。首页与歌单页使用干净的实色顶栏与 M3E 组件，支持下拉刷新和 M3E 标签切换。
- **屏幕适配**：手机单栏；宽度达到 600dp 时播放页使用封面 + 歌词左右分栏。

## 安装

从 [Releases](https://github.com/Elysia11451/MonetPlayer/releases) 页面下载 APK 安装即可。

- 系统要求：Android 10 及以上。
- 调试版本的包名带 `.debug` 后缀，可以与正式版本同时安装。

## 构建

需要：

- JDK 21
- Gradle 9.4.1（仓库自带 Gradle Wrapper）
- Android SDK Platform 37（`compileSdk = 37`，`compileSdkMinor = 1`）

```bash
git clone https://github.com/Elysia11451/MonetPlayer.git
cd MonetPlayer
./gradlew :app:assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

补充说明：

- `settings.gradle.kts` 优先使用阿里云 Maven 镜像，海外网络可以删掉镜像地址，改用 `google()` / `mavenCentral()`。
- 默认的 `gradle.properties` 使用较保守的 JVM 内存设置，低内存机器也能构建；内存充足时可以调大 `org.gradle.jvmargs`。
- 如果构建环境缺少可用的 `aapt2`（例如 ARM 设备或裁剪过的 SDK），可以通过 Gradle 属性 `android.aapt2FromMavenOverride=/path/to/aapt2` 指定自己的可执行文件。
- `release` 构建目前沿用调试签名配置；发布正式版前请换成自己的签名配置。

## 项目结构

```
app/src/main/java/top/yg/monetplayer/
├── data/        设置、收藏、歌单、用户数据等本地存储
├── fill/        离线/在线元数据补全（歌词、封面）
├── model/       曲目、歌词等数据模型
├── netease/     网易云音乐接口与加密
├── playback/    Media3 播放服务与控制器
├── source/      本地媒体库扫描与导入
└── ui/          Compose 界面、主题、形状与动效
GLOSSARY.md      领域术语与架构约定
scripts/         开发辅助脚本（构建后 dex 校验）
```

## 权限

- `READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE`（Android 12 及以下）：读取本地音乐。
- `INTERNET` / `ACCESS_NETWORK_STATE`：在线歌词、封面补全与网易云音乐功能。
- `FOREGROUND_SERVICE_MEDIA_PLAYBACK` / `WAKE_LOCK`：后台播放。
- `POST_NOTIFICATIONS`：媒体播放通知。

## 隐私

本地音乐不会被上传。联网仅用于补全歌曲的歌词和封面、以及用户主动使用的网易云音乐功能；诊断日志只写入应用私有目录。应用不包含统计或广告 SDK。

## 第三方组件

使用的开源库及许可证见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)，主要包括：

- Jetpack Compose / AndroidX / Media3
- MaterialKolor
- Accompanist Lyrics UI & Core
- Reorderable
- Kyant Shapes 与 Capsule

界面中的 Material Symbols Rounded 图标来自 Google Fonts，使用 Apache 2.0 许可证。

## 许可

本项目以 **GPL-3.0** 许可证开源，详见 [LICENSE](LICENSE)。

网易云音乐相关接口是非官方接口，本项目与网易云音乐官方无关。音乐版权归原作者及版权方所有，本项目仅供学习与个人使用。
