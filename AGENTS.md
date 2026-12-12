# AGENTS.md

面向在本仓库工作的开发者与 AI 编码助手的项目说明。开始修改前请先阅读本文件；其中记录了当前实现范围、架构、关键决策和已知限制。

> 本文件只描述代码与通用环境，不包含任何真实服务器地址、账号、密码、设备序列号或个人目录。新增文档、截图、日志时请同样遵守。

## 1. 项目概览

| 项目 | 内容 |
| --- | --- |
| 中文名 | 螭吻文件管理器 |
| 工程名 | `cwFileManager` |
| 包名 / applicationId | `com.chiwen.filemanager` |
| 平台 | Android |
| 当前版本 | `0.1.0`（versionCode 1） |
| 当前阶段 | 早期可用原型 |

产品定位是面向 NAS / 局域网场景的 Android 文件管理器，长期核心目标是高吞吐 SMB 传输。当前版本已经完成本地文件浏览、SMB 连接管理与真实认证、SMB 共享目录浏览、SMB 远程缩略图 / 打开 / 下载、缩略图、图片查看、网格 / 列表布局以及外部程序打开；**SMB 上传、重命名与删除尚未实现**。

`README.md` 中的功能列表是产品规划，不代表当前进度。规划里的 Hilt、Room、DataStore 全量迁移等也尚未落地。

## 2. 技术栈与版本

| 类别 | 选型 / 版本 |
| --- | --- |
| 语言 | Kotlin 2.5.0 |
| UI | Jetpack Compose + Material 3 |
| Compose BOM | 2026.09.00 |
| AGP | 9.5.3 |
| Gradle | 9.6.0（Wrapper） |
| compileSdk / targetSdk | 37 |
| minSdk | 26 |
| Java 编译目标 | 17 |
| Gradle daemon JVM | 25（`gradle/gradle-daemon-jvm.properties` 固定，首次构建自动下载） |
| SMB | SMBJ 0.15.0 |
| 图片加载 | Glide 5.0.10 |
| 持久化 | DataStore Preferences 1.3.0 + SharedPreferences |
| 导航 | Navigation Compose 2.10.2 |
| 异步 | Kotlin Coroutines / Flow |

版本选择原因：

- 本机 SDK 为 API 37，必须使用支持该平台的 AGP / Compose 版本。
- SMBJ 0.15.0 对 SMB 3.1.1 / 3.0.2 / 3.0 与 SMB 2.1 / 2.0.2 的协商支持较完整。
- Glide 5.x 可直接加载本地图片与视频帧，避免再引入一套图片管线。

## 3. 构建与安装

环境要求：

- JDK 21 或更高（launcher 可用 21，daemon 按仓库配置使用 25）。
- Android SDK Platform 37、Build Tools 与 platform-tools。
- 在本地创建 `local.properties` 并写入自己的 `sdk.dir`；该文件已被 `.gitignore` 忽略，**不要提交**。

常用命令：

```bash
# Debug
./gradlew :app:assembleDebug

# Release（当前交付 / 真机验证使用）
./gradlew :app:assembleRelease
```

产物路径：

```text
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk
```

安装与保留数据：

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

说明：

- Release 使用 **debug 签名**（`signingConfig = signingConfigs.getByName("debug")`），仅用于内部测试；正式发布前必须替换为独立发布签名并妥善保管密钥。
- Release 开启 R8、资源压缩与混淆；SMBJ、BouncyCastle、mbassador、SLF4J 在 `app/proguard-rules.pro` 中保守保留，新增反射 / ServiceLoader 依赖时要同步补充规则。
- 使用 `adb install -r` 升级可保留 DataStore、SharedPreferences 与已保存的 SMB 连接；除非明确需要，不要执行 `adb uninstall` 或清除应用数据。
- 首次构建会下载 Gradle 与 daemon JVM，耗时明显长于增量构建。

## 4. 代码地图

```text
app/src/main/java/com/chiwen/filemanager/
├── MainActivity.kt                     # 入口 Activity，edge-to-edge + 主题
├── data/
│   ├── SmbConnection.kt                # 连接数据模型、版本枚举
│   ├── SmbSessionPool.kt               # 数据连接池 + 目录枚举专用 Share、会话复用、租约缓存
│   └── SmbRepository.kt                # DataStore 读写、SMBJ 认证测试、目录列表、文件下载、旧数据迁移
├── ui/
│   ├── CwFileManagerApp.kt             # NavHost、路由、无转场导航、启动看图 Activity
│   ├── HomeScreen.kt                   # 首页：存储卡片、本地入口、SMB 列表与增删改
│   ├── SmbViewModel.kt                 # SMB 列表 Flow 与连接测试状态
│   ├── SmbConnectionDialog.kt          # SMB 表单、校验、版本选择、测试 / 保存
│   ├── SmbBrowserScreen.kt             # 加载 SMB 连接并复用 BrowserScreen
│   ├── BrowserSource.kt                # 本地 / SMB 统一条目与数据源、权限适配
│   ├── FileBrowserScreen.kt            # BrowserScreen 通用浏览 UI；本地 / SMB 共用布局、排序、隐藏、刷新、捏合列数
│   ├── GlideThumbnail.kt               # 图片 / 视频 Glide 缩略图 Composable
│   ├── OpenWithDialog.kt               # “仅一次 / 始终”应用选择框
│   ├── ImageActivity.kt                # 看图 Activity，透明系统栏与无转场退出
│   ├── ImageViewerScreen.kt            # 本地 / SMB 横向图库、按需加载、缩放、双击、预加载
│   └── theme/Theme.kt                  # Material 3 动态取色与明暗主题
└── util/
    ├── ThumbnailSupport.kt             # 扩展名 → 缩略图 / 可查看图片 / 视频判定
    ├── DocumentThumbnailLoader.kt      # PDF 首页与 APK 图标缩略图（LruCache + 并发限制）
    ├── ImageGallerySession.kt          # 浏览器 → 看图页的本地/SMB 图片列表、索引与返回时跳过刷新标记
    ├── ImagePreviewCache.kt            # 单张预解码 Bitmap 交接，避免进入后黑屏
    └── ExternalFileOpener.kt           # MIME 判定、FileProvider URI、应用查询与默认应用记忆
```

资源与配置：

| 文件 | 作用 |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | 权限、Activity、FileProvider、`queries` 声明 |
| `app/src/main/res/xml/file_paths.xml` | FileProvider 可共享路径 |
| `app/src/main/res/values/themes.xml` | 主界面与看图页主题 |
| `app/src/main/res/values-night/themes.xml` | 深色主题背景 |
| `gradle/libs.versions.toml` | 版本目录，新增依赖优先放这里 |
| `devices/` | 测试设备规格记录；提交前确认不含序列号等个人信息 |

## 5. 架构与数据流

当前是单模块、轻量 MVVM，没有引入依赖注入框架：

```text
Compose Screen
    ├── 本地 UI 状态（remember / rememberSaveable）
    ├── SmbViewModel（仅 SMB 列表与测试）
    │       └── SmbRepository
    │               └── DataStore Preferences
    └── java.io.File（本地浏览）
```

约定：

- 页面级状态优先留在 Composable 内；只有跨重组、跨页面或需要业务复用的状态才上提。
- 本地目录读取、SMB 认证等阻塞操作必须切到 `Dispatchers.IO`。
- 导航使用字符串路由：`home`、`browser/{root}`；`root` 为 `storage` 或 `downloads`。
- 看图使用独立 `ImageActivity`，通过进程内单例传递图片列表和预解码 Bitmap，不通过 Intent 传大对象。
- 所有页面切换均无转场动画，避免从浏览页 / 看图页返回时出现状态栏或页面滑动。

## 6. 关键实现与决策

### 6.1 SMB 连接管理

- 数据模型：`SmbConnection(displayName, host, port, username, password, share, version, id)`，默认端口 445。
- 存储：DataStore Preferences，文件 `smb_connection`，键 `connections`，值为 JSON 数组；同时兼容旧版单连接键，读取后会在下次写入时清理旧键。
- 认证：使用 SMBJ 真实 `connect + authenticate`；填写共享名时额外 `connectShare` 后立即关闭，只验证访问权限，**不读写任何文件**。
- 目录浏览：点击首页连接卡片进入 `SmbBrowserScreen`，加载连接后通过 `SmbBrowserSource` 复用 `BrowserScreen`；`listDirectory` 使用独立的 metadata Share 读取目录，不与图片下载复用连接，从而保留 SMB2 目录租约缓存并避免目录列表排在下载任务后面。
- 双页面缓冲：`BrowserScreen` 复用两个页面实例循环切换。当前页显示时，另一页被移到屏幕外，只组合与布局下一级目录的结构（不加载缩略图）；准备好后整体切换标题、列表与滚动位置，切换本身不重绘、不闪烁。目录缓存 `directoryCache` 按路径保存已加载列表：命中时第二页立即切换并静默刷新；未命中时当前页保持不动，超过 150ms 才显示轻量“正在加载…”提示。返回上一级或重新进入刚访问过的目录会复用另一页的列表和滚动位置。
- 连接池：`SmbSessionPool` 的数据池按连接配置复用 `SMBClient / Session / DiskShare`，最多 10 个数据 Share；目录枚举另有一个长期 metadata Share；数据 Share 独占租用、闲置 5 分钟回收；编辑或删除连接时关闭对应池化会话；AUTO 协商仍在建池时回退 SMB2。
- 远程文件：图片 / PDF / APK 首次缩略图会完整下载到 `cache/smb_previews`（上限 2GB，最多 10 个并发），再复用本地 Glide / 文档缩略图管线；缓存命中直接返回，不占用下载许可；点击远程文件默认直接打开，长按显示打开 / 下载操作框；打开时复用预览缓存或下载到 `cache/smb_open`，下载保存到公共下载目录（无权限时回退应用外部目录）。
- 超时：认证测试使用 5 秒独立 `SMBClient`；连接池建连/请求超时 15 秒，Socket 读取超时 120 秒。
- 版本策略：
  - `AUTO`：先尝试 SMB 3.1.1 / 3.0.2 / 3.0；只有协商阶段失败才回退 SMB 2.1 / 2.0.2。
  - 认证失败、共享不存在等错误不回退，直接返回明确提示。
  - `SMB3` / `SMB2` 为强制模式，不做跨代回退。
- 成功提示包含实际协商方言，例如 `SMB 认证成功（SMB 3.1.1）`。
- 错误文案统一为中文，覆盖用户名密码错误、访问被拒绝、共享不存在、协议不支持等常见 `NtStatus`。
- **密码目前以明文存入 DataStore**，代码中有 TODO；正式版本应迁移到 Keystore / 加密存储，并考虑迁移旧数据。
- 删除连接采用两次点击确认：第一次进入待删除态，再次点击才删除；点击页面其他位置或返回会取消待删除态，不给普通操作加震动反馈。

### 6.2 权限

| 权限 | 用途 | 处理 |
| --- | --- | --- |
| `INTERNET` / `ACCESS_NETWORK_STATE` | SMB 网络访问 | 安装即授予 |
| `ACCESS_LOCAL_NETWORK` | Android 17 / target 37 访问局域网 | 测试连接前动态申请；拒绝时在对话框中提示去系统设置允许“附近的设备” |
| `MANAGE_EXTERNAL_STORAGE` | 直接浏览内部存储与下载目录 | Android 11+ 检查 `Environment.isExternalStorageManager()`，跳转“所有文件访问”设置 |
| `READ_EXTERNAL_STORAGE` | Android 10 及以下读取 | 旧系统动态申请，`maxSdkVersion=32` |
| `WRITE_EXTERNAL_STORAGE` | 旧系统写入预留 | `maxSdkVersion=28` |

本地浏览在 `ON_RESUME` 后会重新检查权限；从系统设置等返回时刷新目录，从看图页返回时通过 `ImageGallerySession` 跳过本次刷新，复用已有列表和滚动位置。

### 6.3 缩略图

- 图片与视频：Glide 5.0.10，`override(sizePx, sizePx)` + `centerCrop`；视频取第 15 秒帧。
- 缓存失效：以 `absolutePath:length:lastModified` 作为签名，文件变化后自动重新加载。
- PDF：`PdfRenderer` 渲染首页。
- APK：读取应用图标。
- PDF / APK 不走 Glide，由 `DocumentThumbnailLoader` 处理：`LruCache` 上限约为最大内存的 1/8，`Semaphore(2)` 限制并发，避免快速滚动时解码风暴。
- 列表缩略图请求 160px，网格请求 400px。
- 新增可缩略类型时，需要同时更新 `ThumbnailSupport` 与 `FileBrowserScreen.fileCategory`。

### 6.4 图片查看

- 入口：`BrowserScreen.requestOpenImage` 收集当前目录所有可查看图片，写入 `ImageGallerySession`，并用 Glide 预解码当前图片 2048px 后放入 `ImagePreviewCache`，然后启动 `ImageActivity`。
- SMB 图片：`RemoteImageGalleryScreen` 按需调用 `SmbBrowserSource.openFile` 下载到预览缓存；已通过缩略图下载过的图片直接命中缓存，切换左右页时不会重复下载。
- `ImageActivity` 使用 `Theme.ChiwenImageViewer`：黑色背景、无 ActionBar；状态栏和导航栏始终显示，但背景透明、浮在图片之上，图片内容延伸到系统栏下面。
- 退出时直接 `finish()`，不再等待系统栏恢复；通过 `overridePendingTransition(0, 0)` 与启动时的 `ActivityOptions.makeCustomAnimation(0, 0)` 保证无转场。
- 横向 `HorizontalPager`，`beyondViewportPageCount = 1`，相邻图片提前 `preload`。
- 缩放：双指围绕手势中心缩放，范围 1x–6x，带平移；双击在 1x 与 2.5x 间切换；缩放到 1x 时归零偏移。
- 加载失败显示重试按钮；页面退出时清理 Glide target。

### 6.5 列表 / 网格与捏合列数

- 默认网格布局、每列 5 个；范围 5–8 列。
- 布局与列数持久化在 SharedPreferences `browser_preferences`：
  - `is_grid`：是否网格
  - `grid_columns`：列数
- 排序：名称 / 大小 / 日期 / 类型，升序或降序；文件夹始终排在文件前。排序状态目前只在页面内保存，不跨启动持久化。
- 网格捏合：
  - 双指过程中实时计算 `目标列数 = 起始列数 / 累计缩放`，四舍五入并限制在 5–8。
  - 列数变化立即生效，网格当场重排，不等松手。
  - 用连续 `liveGridScale` 补偿整数列跳变，让内容大小跟手；松手后 180ms 回弹到 1x。
  - 顶部提示胶囊实时显示 `每列 N 个`。
  - 缩放期间叠加白色半透明遮罩，降低内容存在感。
  - 触达 5 / 8 列边界时：尺寸不再继续变化、提示胶囊左右抖动、触发一次轻微触感；触感有 500ms 冷却。
- 除上述边界反馈外，应用不使用触感反馈；正常列数变化也不震动。
- 布局切换按钮只切换列表 / 网格并持久化，不触发额外动画或触感。

### 6.6 外部程序打开

打开规则：

```text
文件夹        → 进入目录
可查看图片    → 内置看图
其他所有文件  → 外部应用
```

实现要点：

- `FileProvider` authority 为 `${applicationId}.fileprovider`，`file_paths.xml` 当前使用 `root-path "/"`，以便覆盖内部存储与下载目录。
- Manifest 声明 `VIEW` + `*/*` 的 `<queries>`，Android 11+ 才能查询到可处理应用。
- MIME 判定优先使用自定义扩展名映射（mkv、m4v、apk、epub、mobi、7z、rar、iso、md、log/ini/conf 等），再回退 `MimeTypeMap`，最后 `application/octet-stream`。
- 选择框列出应用图标、名称与单选状态，按钮为“仅一次 / 始终 / 取消”。
- “仅一次”：以显式 Component 启动，不写入记忆。
- “始终”：把 `ComponentName.flattenToString()` 写入 SharedPreferences `external_open_preferences`，键为 `default:<mimeType>`。
- 下次打开同 MIME 类型时先读取记忆，并校验：
  - `getActivityInfo` 存在且 `enabled && exported`
  - 所属 Application 仍启用
  - 启动时不抛 `ActivityNotFoundException` / `SecurityException` / `IllegalArgumentException`
- 校验或启动失败会清除该 MIME 的记忆，并回退到应用选择框，避免应用被卸载后无法打开文件。
- 记忆粒度是 MIME 类型而非扩展名；例如多种文本格式可能共用 `text/plain`，这是当前有意取舍。

### 6.7 动效与系统栏

- `NavHost` 的进入 / 退出 / pop 转场全部为 `None`。
- 目录切换是双页面整体替换，没有滑动、淡入或缩放缓动，只在结构就绪后直接换页。
- 看图 Activity 的系统栏始终显示且透明，返回直接结束，不再做系统栏恢复动画。
- 网格缩放遮罩、提示抖动、回弹均为短时动画（120–180ms），不引入页面级转场。
- 除网格边界外，不新增触感反馈。

## 7. 持久化与数据位置

| 存储 | 文件 / 键 | 内容 | 备注 |
| --- | --- | --- | --- |
| DataStore | `smb_connection` → `connections` | SMB 连接 JSON 数组 | 含密码明文，待加密 |
| DataStore | 旧版 `host` / `port` / `username` / `password` 等 | 单连接旧数据 | 读取兼容，写入时清理 |
| SharedPreferences | `browser_preferences` → `is_grid` | 列表 / 网格 | 默认网格 |
| SharedPreferences | `browser_preferences` → `grid_columns` | 列数 5–8 | 默认 5 |
| SharedPreferences | `external_open_preferences` → `default:<mime>` | 默认外部应用 Component | 失效自动清除 |
| 进程内单例 | `ImageGallerySession` | 当前图库列表与索引 | 不持久化 |
| 进程内单例 | `ImagePreviewCache` | 单张预解码 Bitmap | 取走即清空 |

调试持久化内容时，优先使用可调试构建配合 `run-as`；Release 包不可调试，无法直接读取应用私有目录。

## 8. 编码约定

- Kotlin 官方代码风格；Compose 使用 Material 3 组件与主题色，不随意硬编码颜色（文件分类色除外）。
- 用户可见文案目前直接写在 Compose 代码中，统一使用中文；后续如做多语言，再迁移到 `strings.xml`。
- 错误提示面向用户、可理解，不把异常堆栈直接展示到界面。
- 新增阻塞操作必须指定 `Dispatchers.IO`；解码密集任务使用 `Dispatchers.Default` 或并发限制。
- Glide 的 `CustomTarget` / `FutureTarget` 必须在 `onDispose` / `finally` 中清理。
- 需要跨配置变更保留的 UI 状态用 `rememberSaveable`；只有明确需要跨启动保留时才写 SharedPreferences / DataStore。
- 新增文件类型时至少检查三处：`ThumbnailSupport`、`FileBrowserScreen.fileCategory`、`ExternalFileOpener.mimeTypeFor`。
- 不要把 `local.properties`、`.idea/`、APK、签名文件提交到仓库；`reference-apks/` 仅用于本地研究，已被忽略。
- 提交信息沿用现有风格：`feat: ...`、`fix: ...`，描述聚焦本次变更。

## 9. 已知限制与待办

已实现：

- 本地存储 / 下载目录浏览，返回上级与系统返回键处理。
- 名称 / 大小 / 日期 / 类型排序，文件夹优先。
- 列表 / 网格切换与列数持久化。
- 网格双指实时调列（5–8），边界抖动与触感。
- 图片 / 视频 / PDF / APK 缩略图。
- 本地 / SMB 全屏图片查看、横向翻页、双指缩放、双击缩放、相邻预加载。
- SMB 多连接增删改、真实 SMB2 / SMB3 认证、AUTO 回退、方言提示。
- SMB 共享目录浏览，支持进入子目录、返回上级和刷新。
- SMB 连接池复用 Session / Share，减少重复 Negotiate、认证和 Tree Connect。
- 目录枚举使用独立 metadata Share，并配合双页面缓冲、目录内存缓存、SMB2 目录租约、缓存命中静默刷新和 150ms 延迟加载提示。
- SMB 远程缩略图（图片 / PDF / APK）、下载后打开、保存到本地下载目录。
- 其他格式文件的外部打开、应用选择与默认应用记忆。

未实现 / 待完善：

- SMB 上传、重命名、删除；远程视频暂不生成缩略图；远程图片切换时未缓存的相邻图片仍需等待下载。
- SMB 传输队列、断点续传、多通道、实时速度与吞吐统计。
- SMB 密码加密存储（当前明文，优先级高）。
- 首页“回收站”和“设置”入口尚未实现实际功能。
- 搜索、多选 / 批量操作、压缩包、存储分析、隐藏文件开关。
- 排序状态跨启动持久化。
- 自动化测试（当前无单元测试 / UI 测试，依赖手工验证）。
- 多指捏合只能手工验证；`adb shell input` 无法可靠注入真实双指手势。
- `FileProvider` 使用根路径 `/`，范围偏大；后续可收窄到实际需要的目录。
- 网格缩放通过整块 `graphicsLayer` 缩放实现，极端比例下缩略图可能略微发虚；如追求像素级清晰可改为按单元格尺寸重排。

## 10. 手工验证清单

发布或交付前至少检查：

1. `./gradlew :app:assembleRelease` 成功，安装后能正常启动。
2. 首页显示本地入口与已保存 SMB 连接；升级安装后数据仍在。
3. 进入“主存”和“下载”，能返回上级；从系统设置授权返回后目录自动刷新。
4. 排序各项与升降序正确，文件夹始终在前。
5. 列表 / 网格切换后重启应用仍保持；网格默认 5 列。
6. 双指缩放时列数实时变化、提示同步、松手回弹；到 5 / 8 列时抖动并轻微震动；正常切换列数不震动。
7. 打开图片：无黑屏闪烁；状态栏/导航栏始终显示且透明浮在图片上；左右翻页、双指缩放、双击缩放 / 复位正常；返回立即完成且无转场。
8. 打开非图片文件：首次出现应用选择框；“仅一次”不记忆；“始终”后再次打开直接进入；卸载目标应用或使 Component 失效后能回到选择框。
9. SMB：新增、编辑、删除（两次确认）、连接测试成功提示包含方言；点击连接卡片能进入共享根目录，子目录可进入/返回，刷新可用；进入子目录时当前页保持到新结构准备好后再整体切换，返回上一级能复用列表和滚动位置；AUTO 在仅支持 SMB2 的服务端能回退；Android 17 上会先申请局域网权限。
10. 全程不要清除应用数据，避免丢失已保存连接与布局设置。

测试请使用无敏感信息的临时服务器、临时账号与占位文件；不要把真实凭据、内网地址、设备标识或个人目录写进代码、文档、截图或提交记录。

## 11. 安全与隐私

- 仓库与文档中只保留占位示例，不写入真实 IP、主机名、共享名、账号、密码、设备序列号、个人路径。
- 日志、截图、录屏在提交前检查并脱敏。
- SMB 密码当前明文存储，调试时避免导出 DataStore；正式版本必须改为加密存储。
- FileProvider 仅授予 `FLAG_GRANT_READ_URI_PERMISSION`，外部应用只能读取被打开的文件。
- 正式发布前替换 debug 签名，检查 R8 规则与权限声明，避免把测试配置带入发布包。
