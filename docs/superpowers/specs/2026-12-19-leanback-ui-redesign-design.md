# Leanback 界面美化 + 播放器信息栏 设计文档

日期：2026-12-19
状态：待批准

## 意图

把 leanback TV 版界面从「能用」提升到「有设计感」，风格方向为**暗色影院风**
（参考 Netflix / Disney+ 的 TV 端体验），并在播放界面顶部菜单显示当前视频的
名称与分辨率。

## 目标

- 首页与播放页建立统一的视觉语言：主色强调、统一圆角、清晰的焦点反馈
- 播放界面按菜单键时，顶部稳定显示「名称 + 分辨率」，而非只在暂停时闪现
- 在 API 23 / armeabi-v7a 老设备上保持流畅（这是关键约束）

## 非目标

- 不改动 mobile 版界面（`src/mobile` 保持原样）
- 不改动 catvod / hook / chaquo 等模块
- 不重做页面结构，不引入新页面或新交互流程
- 不新增视频编码、码率等信息（用户已明确只要名称和分辨率）

## 反目标（即使技术可用也算失败）

- 焦点动画在老设备上掉帧、卡顿
- 暗色改造后字幕、图标、文字对比度下降导致看不清
- 破坏现有遥控器焦点导航顺序

## 约束

- 目标设备：小米电视 Android 6.0.1（API 23）/ armeabi-v7a
- Leanback 库版本 1.2.0
- 主色来自 `com.github.bassaer:materialdesigncolors`，`blue_500 = #2196F3`
- 现有 `@color/text` 是颜色选择器（选中态 `yellow_500`），与焦点白描边是两套强调色
- 播放控制栏背景目前是 `white_90`（90% 白），暗色风必须替换

## 现状问题（改造依据）

1. 9 种焦点样式全部是「1.5dp 白描边」，无主色参与，界面无视觉重心
2. 圆角 4dp / 8dp / 20dp 混用，无规则
3. 强调色分裂：焦点=白，选中文字=黄，主题 accent=蓝
4. 播放控制栏 90% 白底，与暗色影院风冲突
5. `onKeyDown()` 只调 `showControl()`，不调 `showInfo()`，导致按菜单键看不到名称/分辨率

## 方案选择

**A. 纯资源改造** — 只改 drawable / colors / 布局。零性能开销，但做不出卡片浮起感。

**B. 资源改造 + 分级动效** — 在 A 基础上，对**数量少**的功能键加焦点缩放，
对**数量多**的影片卡片只做描边与渐变。兼顾观感与老设备帧率。

**C. 全量重构** — 重做所有页面。风险与回归成本过高。

**选定：B**。理由是观感提升明显，且用「按元素数量分级」规避老设备掉帧。
用户已确认。

## 设计规格

### 1. 配色体系（新增到 leanback `colors.xml`）

保持对现有库颜色的引用，新增语义色，不改动库本身：

| 语义 | 值 | 用途 |
|---|---|---|
| `accent` | `@color/blue_500` (#2196F3) | 焦点描边、进度、强调 |
| `scrim_top` | `#CC000000` (80% 黑) | 播放器顶部信息栏渐变背景 |
| `scrim_bottom` | `#E6000000` (90% 黑) | 播放控制栏背景（替换 white_90） |
| `surface` | `#CC1A1A1A` | 功能键/卡片默认底 |
| `surface_focused` | `#E61F1F1F` | 功能键焦点底 |
| `focus_ring` | `@color/blue_500` | 统一焦点描边色 |

**强调色统一**：焦点描边由白改为 `accent` 蓝。`@color/text` 选择器的选中黄保留
（用于「当前选中项」语义，与「焦点」是两个不同概念），但在暗色背景下提高对比。

### 2. 圆角规则（统一）

| 元素 | 圆角 |
|---|---|
| 功能键、剧集/标签等小控件 | 8dp |
| 影片海报卡片 | 12dp |
| 顶部信息栏胶囊标签 | 999dp（全圆角） |
| 播放控制栏 | 顶部 16dp |

### 3. 焦点反馈（分级）

**A 级 — 少数量元素（功能键，一屏 ≤ 6 个）**
- 描边：2dp `accent` 蓝
- 背景：`surface_focused`
- 缩放：1.08x，150ms（复用 `KeepAdapter` 已有的 `animate()` 写法）
- 图标与文字同步微亮

**B 级 — 多数量元素（影片卡片，一屏 20+）**
- 描边：2dp `accent` 蓝
- 背景：`surface_focused`
- **不缩放**，避免批量动画掉帧

**C 级 — 列表文字项（剧集、标题、设置项）**
- 背景：`surface_focused`
- 描边：1.5dp `accent`
- 不缩放

### 4. 顶部播放信息栏

**布局**（`view_widget_vod.xml` 的 `top` 容器）：

```
┌────────────────────────────────────────────────────────┐
│ 庆余年：第1集        [ 1920×1080 ]              09:20:00 │
└────────────────────────────────────────────────────────┘
```

- 名称：20sp 白色，单行 marquee，占剩余宽度
- 分辨率：胶囊标签，14sp，`surface` 底 + `accent` 文字，跟在名称后
- 时钟：20sp 白色，右对齐（保持现有）
- 整体背景：顶部向下渐变 `scrim_top` → 透明，高度约 160dp
- 顶部 padding 与原布局一致（16dp）

**显示时机**（核心修复）：
- `onKeyDown()` 中同时调用 `showInfo()` 与 `showControl()` —— 按菜单键即可看到信息
- 保持现有：暂停时 `showInfo()`
- `hideControl()` 时同步 `hideInfo()`，避免信息栏与控制器分离残留

**分辨率文本**：
- 复用 `PlayerManager.getSizeText()`，但改为 `1920 × 1080`（乘号替换 x）
- 尺寸为 0 时隐藏胶囊标签（而非显示空字符串），避免出现空框
- 切换剧集时先清空，等 `onSizeChanged` 回调再填，避免残留上一集分辨率

### 5. 播放控制栏

- 背景：`white_90` → `scrim_bottom`（90% 黑）+ 顶部 16dp 圆角
- 按钮焦点：`accent` 描边替代白描边
- 按钮文字保持白色，焦点时不变色（避免蓝色文字在暗底上对比不足）

## 影响范围（文件清单）

**资源**
- `app/src/leanback/res/values/colors.xml` — 新增语义色
- `app/src/leanback/res/drawable/` — 焦点样式改为 accent 描边
  - `shape_item_focused.xml`、`shape_item_round_focused.xml`
  - `shape_vod_focused.xml`、`shape_vod_oval_focused.xml`
  - `shape_live_focused.xml`、`shape_text_focused.xml`
  - `shape_keyboard_focused.xml`、`shape_subtitle_focused.xml`
  - `shape_video_focused.xml`
  - 新增 `shape_controller.xml` 改用 scrim
  - 新增 `shape_widget_top_scrim.xml`（顶部渐变）
  - 新增 `shape_info_badge.xml`（分辨率胶囊）
- `app/src/leanback/res/layout/adapter_func.xml` — 功能键结构微调
- `app/src/leanback/res/layout/view_widget_vod.xml`（及 live/cast 对应文件）— 信息栏
- `app/src/leanback/res/layout/view_control_vod.xml` 等 — 控制栏背景

**代码**
- `app/src/leanback/java/.../ui/presenter/FuncPresenter.java` — 功能键焦点缩放
- `app/src/leanback/java/.../ui/activity/VideoActivity.java` — `onKeyDown` 显示信息、切集清空
- `app/src/main/java/.../player/PlayerManager.java` — `getSizeText()` 改用 ×

## 风险与对策

| 风险 | 对策 |
|---|---|
| 老设备缩放动画掉帧 | 仅功能键（≤6 个）缩放；卡片只换 drawable |
| 暗色后文字对比不足 | 正文保持纯白；只在标签用 accent 文字 |
| 焦点导航顺序被破坏 | 不改 `nextFocus*` 属性，只改视觉样式 |
| 控制栏变暗后按钮看不清 | 焦点态用 accent 描边 + 提高不透明度 |
| 改动波及 mobile 版 | UI 改动只落在 `src/leanback`；`PlayerManager.getSizeText()` 的格式变化会同步作用于 mobile，已确认接受 |

## 已决定的实现细节

- **分辨率格式**：直接修改共享的 `PlayerManager.getSizeText()`，改为 `1920 × 1080`。
  该改动会同时作用于 mobile 版——已确认接受（两个版本保持一致的格式）。
- **信息栏覆盖范围**：点播（`VideoActivity`）、直播（`LiveActivity`）、
  投屏（`CastActivity`）三个页面统一改造，各自对应的
  `view_widget_vod.xml` / `view_widget_live.xml` / `view_widget_cast.xml` 保持结构一致。

## 验收标准

1. 首页功能键焦点时有蓝色描边 + 轻微放大，切换流畅无卡顿
2. 影片卡片焦点时有蓝色描边，滚动时不错位
3. 点播、直播、投屏三个播放页按菜单键，顶部均出现「名称 + 分辨率胶囊 + 时钟」
4. 切换剧集后分辨率立即更新，无残留
5. API 23 真机（小米电视）上操作流畅，无掉帧
6. mobile 版界面无变化（仅分辨率文本格式统一为 ×）