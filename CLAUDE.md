# CLAUDE.md

本文件为 Claude Code (claude.ai/code) 在此代码仓库中工作时提供指导。

## 项目概述

TV2 是一个基于 CatVod 的 Android 视频应用程序，同时支持 **Android TV 大屏幕**与**手机**两种使用场景，并通过外部 JSON 配置灵活扩展内容来源，支持 Java、JavaScript 或 Python 编写的爬虫（Spider）。

**包名**: `com.fongmi.android.tv`
**MinSDK**: 24 (Android 7.0)
**TargetSDK**: 28
**主要语言**: Java，支持 JavaScript 和 Python 爬虫

## 构建命令

### 构建所有变体
```bash
./gradlew assembleDebug          # 所有变体的 Debug 构建
./gradlew assembleRelease        # 所有变体的 Release 构建
```

### 构建特定变体
```bash
./gradlew assembleLeanbackArm64_v8aDebug     # 电视版 (arm64)
./gradlew assembleMobileArmeabi_v7aRelease   # 手机版 (arm32)
```

### 清理构建
```bash
./gradlew clean
./gradlew assembleRelease
```

输出的 APK 会被复制到 `Release/apk/`，命名格式：`{mode}-{abi}.apk`

### Gradle 命令说明
这是 Windows 环境，可使用 `gradlew.bat` 或 `./gradlew`（两者皆可）。项目需求：
- Java 17
- Android SDK with API 37
- NDK 用于原生库 (arm64-v8a, armeabi-v7a)

## 项目架构

### 多模块结构

```
TV/
├── app/            主应用程序（共享业务逻辑 + 两套 UI flavors）
├── catvod/         爬虫抽象层（Spider 接口、OkHttp 网络栈）
├── quickjs/        QuickJS JavaScript 引擎包装器
├── chaquo/         Chaquopy Python 引擎集成
├── hook/           包管理器 hook（极简，几乎为空）
```

### App 模块结构

`app` 模块使用 **product flavors** 提供两套不同的 UI：

- **`leanback`**: Android TV UI (`app/src/leanback/`) - 使用 androidx.leanback，遥控器导航
- **`mobile`**: 手机 UI (`app/src/mobile/`) - 触控手势、生物识别、QR 扫描器

共享代码位于 `app/src/main/`：
- `api/` - 网络 API 客户端（LiveApi、SiteApi、Decoder）
- `bean/` - 数据模型（Vod、Channel、Epg、Config 等）
- `db/` - Room 数据库，用于历史记录、收藏
- `player/` - ExoPlayer 实现，含 DRM、弹幕、字幕
- `server/` - NanoHTTPD 本地服务器，用于远程控制（端口 9978-9998）
- `ui/` - 共享 UI 组件
- `utils/` - 工具类
- `impl/` - 接口实现

### 关键架构模式

1. **Spider 系统**: 抽象爬虫接口 (`com.github.catvod.crawler.Spider`) 搭配三种引擎实现：
   - Java JAR: DexClassLoader 从 .jar 文件加载类
   - JavaScript: QuickJS 引擎执行 .js spider 文件
   - Python: Chaquopy 执行 .py spider 文件

2. **配置驱动**: 应用加载 JSON 配置，定义：
   - `sites`: 视频来源与爬虫引用
   - `parses`: 视频解析规则
   - `lives`: 直播来源
   - 网络设置: DoH、proxy、hosts、ads 过滤

3. **本地 HTTP 服务器**: 启动时运行（端口 9978-9998），提供 REST API 用于：
   - 远程播放控制
   - 字幕/弹幕注入
   - 文件管理
   - 设备同步

4. **Flavor 特定 UI**: TV 与手机版 UI 完全分离：
   - TV: 焦点导航，无触控
   - 手机: 触控手势（亮度/音量/进度）、画中画

### Spider API 生命周期

每个爬虫遵循此生命周期（定义于 `catvod/src/main/java/com/github/catvod/crawler/Spider.java`）：

```
init(context, ext)
  → homeContent(filter)           # 首页分类
  → homeVideoContent()            # 首页推荐
  → categoryContent(tid, pg, ...) # 分类浏览
  → detailContent(ids)            # 视频详情
  → searchContent(key, quick)     # 搜索
  → playerContent(flag, id, ...)  # 视频 URL + DRM + headers
  → destroy()                     # 清理资源
```

完整 API 规格请参考 `docs/SPIDER.md`。

## 网络栈

`catvod` 模块提供网络基础：
- **OkHttp 5.3.2** 搭配 DNS over HTTPS
- 自定义 DNS 解析器，支持 hosts 覆盖
- 代理支持（HTTP/HTTPS/SOCKS4/SOCKS5）
- CORS 标头注入
- 通过域名黑名单拦截广告

## 播放器实现

位于 `app/src/main/java/com/fongmi/android/tv/player/`：
- **ExoPlayer (Media3)** 搭配 FFmpeg 软件解码器
- 硬解/软解自动降级切换
- DRM 支持: Widevine、PlayReady、ClearKey
- 弹幕集成（DanmakuFlameMaster）
- 外挂字幕（SRT/SSA/ASS）
- 画中画、背景音频、跳过片头/片尾

## 配置文件

### 文档
- `docs/CONFIG.md` - JSON 配置格式（sites/parses/lives）
- `docs/SPIDER.md` - Spider API 规格
- `docs/LOCAL.md` - 本地 HTTP API 端点
- `docs/LIVE.md` - 直播来源格式

### 关键配置
- JSON 配置中的 `sites` 数组定义视频来源
- `type` 字段决定 API 调用方式：
  - `0`: XML API
  - `1`: JSON API with filters
  - `3`: Spider 直接调用（JAR/JS/Py）
  - `4`: JSON API with Base64-encoded ext

### Spider 加载机制
- `api` 字段格式决定引擎：
  - `csp_ClassName`: 通过 DexClassLoader 从 JAR 加载
  - `xxx.js`: 使用 QuickJS 执行
  - `xxx.py`: 使用 Chaquopy 执行
- `ext` 字段提供初始化数据给 spider 的 `init()` 方法

## 发布流程

Release 构建使用 `local.properties` 签名：
```
storeFile=path/to/keystore
keyAlias=alias
storePassword=password
```

执行 `assembleRelease` 后，Release APK 会自动复制到 `Release/apk/`。

## 开发注意事项

### Flavor 特定代码
新增功能时，需考虑哪个 flavor 需要：
- **共享业务逻辑** → `app/src/main/`
- **仅 TV UI** → `app/src/leanback/`
- **仅手机 UI** → `app/src/mobile/`

### 数据持久化
- Room 数据库位于 `app/src/main/java/com/fongmi/android/tv/db/`
- Schema 文件位于 `app/schemas/`
- 历史记录保留：60 天

### EventBus
使用 `org.greenrobot:eventbus` 进行跨组件通信，配合注解处理器：
```java
@Subscribe(threadMode = ThreadMode.MAIN)
public void onEvent(Event event) { ... }
```
生成的 Event index: `com.fongmi.android.tv.event.EventIndex`

### Desugaring
启用核心库 desugaring，以在旧版 Android 上使用 Java 8+ API。使用 `com.android.tools:desugar_jdk_libs_nio` 以支持 java.nio APIs。

## 测试与调试

目前没有单元测试基础设施。测试通常通过以下方式进行：
1. 构建并安装 APK 至设备/模拟器
2. 使用本地 HTTP API 进行远程控制测试
3. 通过 logcat 检查日志

## 第三方集成

关键依赖库：
- **Media3 (ExoPlayer)**: 视频播放
- **Glide 5.0.5**: 图片加载，支持 AVIF
- **OkHttp 5.3.2**: HTTP 客户端，支持 DoH
- **Gson 2.13.2**: JSON 解析
- **Room 2.8.4**: 数据库
- **NewPipeExtractor**: YouTube 解析
- **Cling/JUPnP**: DLNA 支持
- **NanoHTTPD**: 本地 HTTP 服务器
- **DanmakuFlameMaster**: 弹幕渲染
- **Lottie**: 动画

## 文档参考

处理特定功能时，请参考：

- **新增/更新 spiders**: `docs/SPIDER.md` + `docs/CONFIG.md`
- **修改本地 API**: `docs/LOCAL.md`
- **直播格式**: `docs/LIVE.md`
- **配置结构**: `docs/CONFIG.md`

所有文档均使用繁体中文。代码使用英文，注释、字符串、文档使用中文。
