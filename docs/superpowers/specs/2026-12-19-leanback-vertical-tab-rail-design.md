# Leanback 首页左侧竖排分类栏 设计文档（草稿）

日期：2026-12-19
状态：**草稿（DRAFT）** —— 未批准，未实施，仅作为后续讨论的底稿。
　　　在获批之前不要据此改动代码；若最终不采纳，直接删除本文件即可。
前置文档：`2026-12-19-leanback-single-page-vod-design.md`（单页点播台，已实施）

## 意图

横向标签项一多就要左右滚动，且横向标签与横向内容行同为「横」，
导航层级在视觉上分不开。改成左侧竖向承载大分类、右侧横向承载内容行，
与主流 TV 端点播应用一致，滚动压力也更集中在项数更少的侧栏。

## 目标

- 分类栏移到左侧，竖向排列，上/下键切换分类
- 侧栏首项固定为「推荐」，其后才是各分类
- 内容区（继续观看 + 推荐行 / 分类网格）保持横向不变
- 卡片保留原列数，宽度按扣除侧栏后的可用宽度重算

## 非目标

- 搜索 / 直播 / 收藏 / 推送 / 设置**不进**侧栏，仍留在顶栏右侧
- `VodActivity`（收藏夹目录、播放器内换源）保持横向标签与上键刷新
- 不改数据层、不新增请求
- mobile 版不动

## 反目标（即使技术可用也算失败）

- 切分类触发重新请求或丢失滚动位置
- 卡片被侧栏裁切、或相邻卡片互相压盖
- 侧栏焦点一落下就把首页从推荐面板顶到分类面板
- 返回键 / 菜单键行为变得不可预期

## 约束

- 960dp 设计基准，`design_width_in_dp`，minSdk 23 / armeabi-v7a
- 卡片尺寸在 `VodPresenter` 构造时由 `Product.getSpec()` 求值，改尺寸必须重建 presenter
- `TypeFragment` 同时服务首页与 `VodActivity`，**不能全局扣侧栏宽度**
- `HistoryPresenter` 自己另算一套宽度，需同步
- 顶栏常驻，不因滚动隐藏

## 已定的取舍（用户选择）

| 决策点 | 选择 |
|---|---|
| 侧栏内容 | 只放分类；功能图标留在顶栏右侧 |
| 标签上键刷新 | 首页移除；上/下键专用于切换分类 |
| 卡片排布 | 保留原列数，卡片按扣除侧栏后的宽度缩小 |
| 推荐入口 | 侧栏首项固定为「推荐」 |

## 布局

```
┌──────────┬────────────────────────────────────┐
│  logo    │ 站点名      🔍 📺 ⭐ ⏏ ⚙    09:20 │
│          ├────────────────────────────────────┤
│  推荐    │  继续观看   [片] [片] [片] [片]     │
│  电影    │  更新推荐   [片] [片] [片] [片]     │
│  剧集    │             [片] [片] [片] [片]     │
│  综艺    │                                    │
│  动漫    │                                    │
└──────────┴────────────────────────────────────┘
```

根布局由 vertical 改为 horizontal：

```
LinearLayoutCompat (horizontal)
├ 侧栏 (vertical, width=@dimen/rail_width, 固定)
│  ├ logo (48dp)
│  └ VerticalGridView @id/tabs  (推荐 + 分类，行高 44dp)
└ 右侧 (vertical, weight=1)
   ├ 顶栏：站点名 / Space(weight=1) / 工具图标 / 时钟
   └ ProgressLayout（推荐面板 / 分类面板，结构不变）
```

- 新增 `@dimen/rail_width = 160dp`（侧栏自身宽度，含内部 padding）
- 侧栏内边距：`paddingStart=@dimen/content_padding`，`paddingEnd=16dp`
- 内容区网格的左右 padding 仍用 `@dimen/content_padding`，与现状一致
- 顶栏去掉 `tabs` 后，站点名与工具图标之间放一个 `Space(weight=1)`，
  否则工具图标会贴在站点名右侧

## 宽度计算

内容区可用宽度 = 屏宽 − 侧栏宽。卡片宽度计算改为：

```
space = 侧栏宽 + getScreenPadding() + 16dp * (column - 1)
base  = 屏宽 - space
width = base / column
```

960dp 基准、默认档（5 列）实测：卡片从 169dp 降到约 137dp。
四档设置继续有效，用户可自行调大一档补偿。

**参数化方式（不能全局改）**：

```java
// Product
public static int[] getSpec(Style style)                  // 保持现状，reservedWidth = 0
public static int[] getSpec(Style style, int reservedWidth)

// VodPresenter
new VodPresenter(listener, style)            // 现状，reservedWidth = 0
new VodPresenter(listener, style, reservedWidth)
```

- `HistoryPresenter` 构造增加 `reservedWidth` 参数，`setLayoutSize()` 同步扣减
- `TypeFragment` / `FolderFragment` 的 `newInstance` 增加 `reservedWidth`（int，默认 0），
  由 `PageAdapter` 在首页传 `railWidth`，`VodActivity` 路径不传（0）
- `TypeFragment.addVideo()` 创建 `VodPresenter` 时透传该值

## 侧栏索引

侧栏位置 = types 下标 + 1（位置 0 是「推荐」）。转换集中在一处：

```java
private int typeIndexOf(int railPosition) { return railPosition - 1; }   // -1 表示推荐
private int railIndexOfType(int typeIndex) { return typeIndex + 1; }
```

**TypeAdapter 增加头部虚拟项**，不污染 `types` 数据：

- 构造参数 `boolean hasRecommend`（默认 false，`VodActivity` 不受影响）
- `getItemCount()` = `items.size() + (hasRecommend ? 1 : 0)`
- 位置 0 绑定 `R.string.home_recommend`，不显示筛选图标
- `get(position)` 在位置 0 返回一个静态的虚拟 `Class`（`typeId` 为空），
  使 `OnClickListener` 接口保持不变
- `mCurrent`：`0` 表示推荐面板，`n+1` 表示第 n 个分类

`HomeActivity` 侧的映射：

- `applyTabFocus(position)`：`position == 0` → `showRecommend(true)`；
  否则 `mTabIndex = position - 1`、`pager.setCurrentItem`、`showRecommend(false)`
- `onItemClick(item)`：虚拟项 → `showRecommend(true)`；其余按 `types.indexOf(item)` 处理
- `showRecommend()` 里 `mTypeAdapter.setCurrent(show ? 0 : railIndexOfType(mTabIndex))`

## 标签控件与刷新

首页竖排时上键必须用于「选上一项」，不能再触发刷新：

- `TypeAdapter` 增加 `boolean allowUpRefresh`（默认 true）
- 为 false 时**不调用** `text.setListener(...)`
- `CustomTypeView` 在 `listener == null` 时放行按键：
  `if (hasEvent(event)) return listener == null ? super.dispatchKeyEvent(event) : onKeyDown();`
- 首页传 false，`VodActivity` 保持默认 true，行为不变

竖排标签的宽度与排布与横排不同，新增布局 `adapter_type_rail.xml`：

- 根节点 `AppCompatTextView`，`layout_width=match_parent`，`layout_height=44dp`
- 文本 `gravity=center_vertical|start`，左右 padding 12dp
- 复用 `selector_item_round.xml`
- `TypeAdapter` 按 `vertical` 标志选择布局；`ViewHolder` 改为持有通用 `View` + `TextView`

## 焦点导航

| 当前位置 | 方向键行为 |
|---|---|
| 侧栏 | ↑↓ 切上一/下一项；→ 进入内容区第一行 |
| 内容区行首 | ← 回到侧栏（当前项保持选中） |
| 顶栏站点名 | ↓ 进入侧栏；确认/菜单键开站点弹窗（左右快切已在首页关闭） |
| 顶栏工具图标 | ←→ 在图标间移动 |

实现要点：

- 侧栏 `→` 出界：在 `HomeActivity.dispatchKeyEvent` 拦截右方向键
  （焦点在侧栏内时）→ 内容区 `requestFocus()`，与现有「站点名下键」分支同一处处理
- 内容区 `←` 回到侧栏：依赖内容网格的 `focusOutFront="true"`，
  Android 焦点系统向左侧寻找 focusable；**必须真机验证**，
  若出不去则在 `dispatchKeyEvent` 里补一条左方向键拦截
- 侧栏获得焦点时 Leanback 自动选中第 0 项：现有「焦点在侧栏内才应用」的判据
  （`onTabSelected` + `isInTabs`）继续有效，启动时不会被顶到分类面板
- `showRecommend(true)` 时侧栏选中标记落在「推荐」而不是无标记

## 尺寸重建

`RefreshEvent.SIZE` 的现有流程（重建推荐面板 + 分类面板 + 历史）不变。
新增的 `reservedWidth` 是常量，不随尺寸档位变化，无需额外处理。

## 影响文件

**布局**
- `app/src/leanback/res/layout/activity_home.xml` — 根改横排，拆侧栏与右侧
- 新增 `app/src/leanback/res/layout/adapter_type_rail.xml`
- `fragment_type.xml` / `fragment_folder.xml` 不改

**资源**
- `app/src/leanback/res/values/dimens.xml` — 新增 `rail_width`

**代码**
- `ui/activity/HomeActivity.java` — 布局绑定、索引映射、焦点与按键
- `ui/adapter/TypeAdapter.java` — 头部虚拟项、竖排布局、`allowUpRefresh`
- `ui/custom/CustomTypeView.java` — listener 为空时放行
- `Product.java` — `getSpec(style, reservedWidth)`
- `ui/presenter/VodPresenter.java` — 构造参数 `reservedWidth`
- `ui/presenter/HistoryPresenter.java` — 同步扣减
- `ui/fragment/TypeFragment.java` / `FolderFragment.java` — 透传 `reservedWidth`

**不动**
- `VodActivity` 及其标签栏
- `SiteApi` / `SiteViewModel` / `Result` / `Class`
- `CustomVerticalGridView` / `CustomTitleView`
- mobile 版全部

## 风险与对策

| 风险 | 对策 |
|---|---|
| 卡片变小观感变差 | 保留列数可一屏看全一行；用户可调大一档；真机确认无裁切 |
| 内容区行首 ← 回不到侧栏 | 优先依赖 `focusOutFront`；真机不通过则在 Activity 拦截左键 |
| 侧栏首帧自动选中第 0 项顶掉推荐面板 | 沿用「焦点在侧栏内才应用」判据，并在真机验证启动态 |
| 首页与 VodActivity 共用 TypeAdapter 被改坏 | 新增能力全部默认关闭，VodActivity 不传参即保持原行为 |
| 尺寸计算漏扣侧栏（历史行与网格不一致） | 两处共用同一个 `reservedWidth` 常量；真机对照历史行与推荐行卡片宽度 |
| 分类过多时侧栏仍需滚动 | 已知限制：44dp 行高下 960dp 基准一屏约 10 项；滚动项远少于横向标签 |

## 验收标准

1. 首页左侧竖排显示「推荐 + 各分类」，宽度稳定，分类名不被截断到不可读
2. ↑↓ 切换分类，内容即时出现，无转圈、无重新请求，滚动位置保留
3. 侧栏 → 进入内容区；内容区行首 ← 回到侧栏当前项
4. 启动后停在推荐面板，侧栏选中标记在「推荐」上
5. 四档卡片尺寸设置下，卡片完整可见、不被侧栏裁切、行内不重叠
6. 首页分类标签按上键不再刷新；`VodActivity` 上键刷新仍可用
7. 返回键、菜单键（推荐开换源、分类开筛选）行为不变
8. 「继续观看」行与推荐行卡片宽度一致
9. 收藏夹目录、播放器内换源进入的 `VodActivity` 界面无变化
10. API 23 真机（小米电视）上侧栏滚动与内容切换无明显掉帧