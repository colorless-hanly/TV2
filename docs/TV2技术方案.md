# TV2 项目技术方案

## 项目概述

TV2 是一个基于 CatVod 架构的多平台视频流媒体播放器，支持 Android TV 和移动设备两种形态。项目采用插件化架构，通过外部 JSON 配置灵活扩展视频内容来源，支持 Java、JavaScript 和 Python 三种爬虫实现方式。

### 核心特性
- **双端适配**：同时支持 Android TV（遥控器导航）和手机（触控手势）两种UI形态
- **插件化架构**：通过 Spider 接口实现内容来源动态加载
- **多语言爬虫**：支持 Java JAR、JavaScript (QuickJS)、Python (Chaquopy) 爬虫
- **媒体播放**：基于 Media3 (ExoPlayer) 的强大播放能力，支持 DRM、弹幕、字幕
- **远程控制**：内置 HTTP 服务器，提供远程播放控制 API
- **数据持久化**：Room 数据库存储历史记录、收藏、配置等

## 技术栈

### 开发环境
- **语言**: Java 17
- **构建工具**: Gradle 8.x
- **最小SDK**: 24 (Android 7.0)
- **目标SDK**: 37 (Android 14)

### 核心依赖库
```
Media3 (ExoPlayer): 1.10.0          // 媒体播放引擎
Glide: 5.0.5                       // 图片加载，支持 AVIF
OkHttp: 5.3.2                      // HTTP 客户端，支持 DoH
Gson: 2.13.2                       // JSON 解析
Room: 2.8.4                        // 数据库
EventBus: 3.3.1                    // 事件总线
NewPipeExtractor: v0.26.1          // YouTube 解析
DanmakuFlameMaster: 弹幕渲染
NanoHTTPD: 2.3.1                   // 本地 HTTP 服务器
JUPnP: 3.0.4                       // DLNA 支持
Chaquopy: 17.0.0                   // Python 运行时
QuickJS: 3.2.3                     // JavaScript 引擎
Lottie: 6.7.1                      // 动画支持
```

## 架构设计

### 模块结构

项目采用多模块设计，实现关注点分离和代码复用：

```
TV2/
├── app/                     # 主应用程序
│   ├── src/
│   │   ├── main/            # 共享业务逻辑
│   │   ├── leanback/        # Android TV UI
│   │   └── mobile/          # 手机 UI
├── catvod/                  # 爬虫抽象层
├── quickjs/                 # QuickJS JavaScript 引擎
├── chaquo/                  # Chaquopy Python 引擎
├── hook/                    # 包管理器 hook
└── 其他集成模块
```

### 核心模块职责

#### 1. App 模块
负责应用的主逻辑和UI实现，分为三个子目录：

- **main**: 共享业务逻辑，包括：
  - API 客户端（`api/`）：网络请求、数据解析
  - 数据模型（`bean/`）：实体类定义
  - 数据库（`db/`）：Room 数据库和 DAO
  - 播放器（`player/`）：ExoPlayer 封装
  - 本地服务（`server/`）：HTTP 服务器实现
  - 工具类（`utils/`）：通用工具方法

- **leanback**: Android TV 专属组件
  - 使用 `androidx.leanback` 库实现 TV UI
  - 焦点导航系统，适配遥控器操作
  - 自定义 TV 控件和布局
  - DLNA 投屏功能

- **mobile**: 手机专属组件
  - 触控手势支持（亮度/音量/进度调节）
  - 二维码扫描功能
  - 生物识别解锁
  - 画中画支持

#### 2. Catvod 模块
提供爬虫抽象层和网络基础设施：

- **Spider 接口**：定义爬虫生命周期 API
- **网络栈**：基于 OkHttp 的封装，支持：
  - DNS over HTTPS
  - 自定义 DNS 解析和 hosts 映射
  - 代理支持（HTTP/HTTPS/SOCKS4/SOCKS5）
  - CORS 标头注入
  - 广告拦截（域名黑名单）

#### 3. QuickJS 模块
封装 QuickJS JavaScript 引擎，用于执行 .js 爬虫脚本。

#### 4. Chaquo 模块
集成 Chaquopy Python 运行时，用于执行 .py 爬虫脚本。

### 架构模式

#### 1. Spider 系统
爬虫抽象接口提供统一的内容获取能力：

```java
public abstract class Spider {
    public void init(Context context, String extend);
    public String homeContent(boolean filter);
    public String categoryContent(String tid, String pg, boolean filter, HashMap<String, String> extend);
    public String detailContent(List<String> ids);
    public String searchContent(String key, boolean quick);
    public String playerContent(String flag, String id, List<String> vipFlags);
    public void destroy();
}
```

**实现方式**：
- **Java JAR**: 通过 `DexClassLoader` 从 .jar 文件加载类
- **JavaScript**: QuickJS 引擎执行 .js 文件
- **Python**: Chaquopy 执行 .py 文件

#### 2. 配置驱动
应用通过 JSON 配置文件定义内容来源和解析规则：

- **sites**: 视频源站点配置
- **parses**: 视频解析规则
- **lives**: 直播源配置
- **网络设置**: DoH、代理、hosts、广告过滤

**API 类型判断**：
- `type=0`: XML API
- `type=1`: JSON API with filters
- `type=3`: Spider 直接调用
- `type=4`: JSON API with Base64-encoded ext

#### 3. 双端 UI 模式
通过 Product Flavors 实现双端分离：

```gradle
flavorDimensions = ["mode", "abi"]

productFlavors {
    leanback {
        dimension "mode"
    }
    mobile {
        dimension "mode"
    }
    arm64_v8a {
        dimension "abi"
    }
    armeabi_v7a {
        dimension "abi"
    }
}
```

**TV 特性**：
- 焦点导航系统
- 遥控器按键映射
- 横屏固定方向
- Leanback 组件库

**手机特性**：
- 触控手势识别
- 垂直方向适配
- 相机调用（二维码）
- 生物识别

#### 4. 本地 HTTP 服务器
基于 NanoHTTPD 实现，监听端口 9978-9998，提供：

- 播放控制 API（播放、暂停、上下集）
- 字幕/弹幕注入
- 文件管理
- 设备发现与同步

#### 5. 事件驱动架构
使用 EventBus 实现组件间通信：

```java
@Subscribe(threadMode = ThreadMode.MAIN)
public void onEvent(Event event) { ... }
```

**主要事件类型**：
- `ActionEvent`: 播放器操作事件
- `ConfigEvent`: 配置变更事件
- `RefreshEvent`: 数据刷新事件
- `CastEvent`: 投屏事件
- `StateEvent`: 状态变更事件

## 核心功能实现

### 1. 播放器系统

基于 Media3 (ExoPlayer) 构建的多媒体播放引擎：

**核心组件**：
- `ExoPlayerEngine`: 播放器引擎封装
- `MediaSourceFactory`: 媒体源工厂
- `TrackUtil`: 轨道管理工具
- `DanPlayer`: 弹幕播放器

**支持功能**：
- 硬解/软解自动降级
- DRM 支持：Widevine、PlayReady、ClearKey
- 多格式支持：DASH、HLS、RTSP、RTMP
- 弹幕集成（DanmakuFlameMaster）
- 外挂字幕（SRT/SSA/ASS）
- 画中画、背景音频
- 片头/片尾跳过

**播放流程**：
```
用户操作 → PlayerManager → ParseJob (解析任务) → MediaSourceFactory → ExoPlayerEngine → 媒体播放
```

### 2. Spider 加载机制

**配置解析**：
```java
// api 字段格式决定引擎类型
csp_ClassName     → DexClassLoader (Java JAR)
xxx.js            → QuickJS (JavaScript)
xxx.py            → Chaquopy (Python)
```

**生命周期管理**：
```
init(context, ext) → homeContent → categoryContent → detailContent → playerContent → destroy()
```

**动态加载器**：
- `JarLoader`: JAR 文件动态加载
- `JsLoader`: JS 文件执行管理
- `PyLoader`: Python 脚本执行管理

### 3. 数据持久化

**数据库设计**：
```java
@Database(entities = {
    Keep.class,    // 收藏
    Site.class,    // 站点
    Live.class,    // 直播源
    Track.class,   // 轨道
    Config.class,  // 配置
    Device.class,  // 设备
    History.class  // 历史记录
}, version = 35)
```

**备份恢复**：
- 自动备份最近7天数据
- Gzip 压缩存储
- 支持手动导入导出

### 4. 网络架构

**请求拦截器链**：
```
RequestInterceptor ← AuthInterceptor ← OkHttp ← ResponseInterceptor
```

**功能特性**：
- DNS over HTTPS
- 自定义 DNS 和 hosts
- 代理支持
- 请求/响应日志
- 广告过滤（域名黑名单）

### 5. DLNA 全屏投屏

**实现组件**：
- `DLNAServiceConfiguration`: JUPnP 服务配置
- `DLNACastService`: 媒体控制点
- `DLNARendererService`: 媒体渲染器

**支持功能**：
- 设备发现
- 媒体投屏
- 远程控制
- 状态同步

## 性能优化

### 1. 内存管理
- 大堆内存启用 (`largeHeap = true`)
- 图片加载优化（Glide AVIF 支持）
- 及时释放播放器资源
- 软引用缓存策略

### 2. 启动优化
- App 启动初始化优化
- 懒加载 Spider 实例
- 网络请求预处理
- 数据库查询优化

### 3. 播放性能
- 硬件解码优先
- 预加载关键帧
- 网络自适应
- 缓存策略优化

## 安全与权限

### 权限申请
```xml
<!-- 网络权限 -->
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

<!-- 存储权限 -->
<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />

<!-- 其他权限 -->
<uses-permission android:name="android.permission.CAMERA" />
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
```

### 隐私保护
- 本地数据加密存储
- 网络传输 HTTPS 支持
- 用户数据本地化
- 敏感数据脱敏

## 构建与发布

### 构建变体
```gradle
// 8 种变体组合
leanback + arm64_v8a      // TV 版 (arm64)
leanback + armeabi_v7a   // TV 版 (arm32)
mobile + arm64_v8a        // 手机版 (arm64)
mobile + armeabi_v7a     // 手机版 (arm32)
```

### 构建命令
```bash
./gradlew assembleDebug           # Debug 构建
./gradlew assembleRelease         # Release 构建
./gradlew clean && assembleRelease  # 清理并构建
```

### 输出路径
Release APK 自动复制到 `Release/apk/{mode}-{abi}.apk`

### 签名配置
```properties
# local.properties
storeFile=path/to/keystore.jks
keyAlias=alias
storePassword=password
keyPassword=password
```

## 扩展与集成

### 1. 自定义 Spider
支持三种方式扩展内容来源：

**Java JAR**:
```java
public class CustomSpider extends Spider {
    @Override
    public String homeContent(boolean filter) {
        // 实现...
    }
}
```

**JavaScript**:
```javascript
function homeContent(filter) {
    // 实现...
    return JSON.stringify(result);
}
```

**Python**:
```python
def homeContent(filter):
    # 实现...
    return json.dumps(result)
```

### 2. 自定义解析器
通过 JSON 配置添加自定义视频解析规则。

### 3. 本地 HTTP API
提供丰富的 REST API 用于远程控制和集成。

## 测试与调试

### 调试工具
- SpiderDebug 日志系统
- 网络请求拦截器
- 数据库查看工具
- 崩溃报告 (CustomActivityOnCrash)

### 常见问题
- 网络请求失败：检查 DNS、代理配置
- 播放卡顿：检查硬件解码、网络状况
- Spider 崩溃：查看 SpiderDebug 日志
- 内存泄漏：使用 MAT 分析堆转储

## 技术特色

### 1. 架构灵活性
- 插件化设计，易于扩展
- 配置驱动，无需重编译
- 多语言支持，降低开发门槛

### 2. 跨平台适配
- 双端 UI 完美适配
- 硬件抽象统一接口
- 平台特性差异化处理

### 3. 稳定性保障
- 崩溃自动恢复
- 资源自动清理
- 数据自动备份

### 4. 性能优化
- 智能降级策略
- 资源缓存管理
- 网络请求优化

## 总结

TV2 项目是一个技术架构完善的视频流媒体播放器，通过精心的模块化设计、插件化架构和双端适配，实现了高度的灵活性和可扩展性。项目充分利用了现代 Android 技术栈，在功能丰富性和开发便捷性之间取得了良好平衡，是学习和参考 Android 多媒体应用开发的优秀案例。

其核心优势在于：
- **架构清晰**：模块化设计，职责明确
- **扩展性强**：插件化架构，配置驱动
- **用户体验好**：双端适配，功能完善
- **技术先进**：使用最新的 Media3、ChaquoPy 等技术