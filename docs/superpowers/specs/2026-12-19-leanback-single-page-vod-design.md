# Leanback 单页点播台 设计文档

日期：2026-12-19
状态：待批准
前置文档：
- `2026-12-19-leanback-ui-redesign-design.md`（暗色影院风，已实施）
- `2026-12-19-leanback-ui-optimization.md`（可用性缺陷与层级问题测评）

## 意图

用户以点播为主要用途。当前「开机 → 首页（功能区+推荐）→ 点播页（分类+网格）→ 目录」
的层级对点播用户来说多了一次无谓跳转。本次改造把首页与点播页合并为**单页点播台**：
开机即内容，顶部横向切换推荐/分类，功能键收进右上角图标。

目标是把「开机 → 选片」从 3–4 跳压缩到 1 跳（开机即可见内容，左右切分类）。

## 目标

- 开机直接看到「继续观看 + 推荐内容」，不再需要点「点播」按钮进入分类页
- 顶部横向切换「推荐 / 电影 / 剧集 / 综艺 / …」，切换不触发页面跳转
- 直播、搜索、收藏、推送、设置从整块功能区降为顶栏图标，让出主视觉
- 保留控件页原有的分类筛选与目录钻取能力，且不需要离开首页
- 在 API 23 / armeabi-v7a 老设备上不引入掉帧与明显等待

## 非目标

- 不改动 mobile 版界面（`src/mobile` 保持原样）
- 不改数据层：不新增接口、不改 `SiteApi` / `SiteViewModel` 的行为
- 不重做详情页、播放页
- 不删除 `VodActivity`（降为内部页，见「已决定的实现细节」）
- 不改动焦点描边、配色体系（沿用暗色影院风既有规格）

## 反目标（即使技术可用也算失败）

- 左右切分类时出现转圈重新请求（破坏现有「用内存换流畅」的取舍）
- 顶栏图标的焦点导航把用户困在顶栏，或方向键需要在顶栏与内容间反复穿越
- 首屏因新增请求而变慢
- 遥控器返回键行为变得不可预期

## 约束

- 目标设备：小米电视 Android 6.0.1（API 23）/ armeabi-v7a
- Leanback 1.2.0，`design_width_in_dp = 960`
- `FolderFragment.getParent()` 目前强转 `(VodActivity)`，首页复用前必须解耦
- `homeContent` 返回的 `Result` 含 `types`（分类列表）与 `list`（混合影片列表），
  `list` **不携带分类归属**
- 现有页面无转场动画（`NoAnim`），不依赖动画建立层级感

## 现状

```
HomeActivity
├─ 顶栏：Logo / 标题 / 时钟
├─ 功能区（6 个大按钮）：点播 直播 搜索 收藏 推送 设置
├─ 历史记录行
└─ 推荐内容（homeContent 拆行）

VodActivity（点「点播」进入）
├─ 分类标签栏（HorizontalGridView + TypeAdapter）
└─ ViewPager → FolderFragment → TypeFragment
   └─ openFolder() 用 add + addToBackStack 无限叠层
```

`HomeActivity.onItemClick(Func)` 第 388 行：`VodActivity.start(this, mResult)` —— 这就是
「多出来的一层」。

## 方案选择

**A. 单页点播台（首页与点播页合并）**
顶栏放推荐/分类标签，内容区按当前标签渲染。点「点播」这一步消失。
改动最大，但真正消掉层级。**用户已选定。**

**B. 首页内容化（首页按分类各一行横滑，「查看全部」进点播页）**
改动中等，观感接近主流 TV 端，但仍保留两页，没有解决「多一层」。

**C. 轻量直达（默认焦点落在点播、开机可配置直达点播页）**
改动极小，本质仍是两页，治标不治本。

**选定：A。** 理由：用户明确以点播为主，且明确表示「两段都烦」，
B 与 C 都只缓解而不消除层级。代价是首页改动面最大，靠「保留 VodActivity」
与「复用现有 Fragment 结构」把回归面压住。

## 设计规格

### 1. 布局结构

```
HomeActivity
└ LinearLayoutCompat (vertical)
  ├ 顶栏（固定高度，不随内容滚动）
  │  ├ Logo + TVBOX
  │  ├ 标签栏 HorizontalGridView  ← 推荐 / 电影 / 剧集 / …
  │  ├ 弹簧
  │  ├ 工具图标区（搜索 / 直播 / 收藏 / 推送 / 设置）
  │  └ 时钟
  └ 内容区 FrameLayout
     ├ 推荐面板（继续观看 + 推荐行）
     └ 分类面板（筛选 chips + ViewPager）
```

顶栏常驻，不因滚动隐藏——这是与原首页「滚到第二行就隐藏顶栏」相反的取舍：
标签栏本身就是导航，隐藏会让用户失去「我在哪个分类」的感知。

### 2. 标签栏

- 数据来源：`mResult.getTypes()`（来自 `homeContent`，**零额外请求**）
- 首项固定是「推荐」，其后按 `types` 顺序拼接
- 控件：复用 `HorizontalGridView` + `TypeAdapter`
- 选中态：**需新增 selector**。现有 `selector_item_round.xml` 的 activated 态是
  `shape_item_round_activated.xml`（`@color/black_40` 半透明黑），不是 accent 蓝底。
  视觉目标为「accent 蓝底 + 白字」，实现时要新写一个 selector，不能照搬现有资源。
- 若 `types` 为空：隐藏整个标签栏与分类面板，只显示推荐面板，顶栏只剩站点名与工具图标

**复用 `TypeAdapter` 的三个已知坑（实现时必须处理）：**

1. **position off-by-one**：「推荐」是虚拟首项，但 `TypeAdapter` 只接受 `List<Class>`。
   `VodActivity.getFragment()` 直接用 `pager.getCurrentItem()` 索引 `mAdapter.get()`
   （`VodActivity.java:63-69`）。首页若在标签列表头部插入虚拟项，`pager` 的 position
   与 `types` 下标会相差 1，复用前必须明确「pager 只装 `types`，推荐面板独立于 pager」。
2. **上键行为**：`CustomTypeView.dispatchKeyEvent` 在**上键**触发 `onRefresh`
   （`CustomTypeView.java:32-47`）。首页必须提供有意义的 `onRefresh(Class)`，
   否则顶栏标签的上键是未定义行为。建议：上键 = 刷新该分类。
3. **筛选图标会自动出现**：`TypeAdapter.getIcon()` 按 `Cache.get(item)` 决定是否显示筛选图标
   （`TypeAdapter.java:63-65`），而首页的 `Cache.clear().put(result)`
   （`HomeActivity.java:181`）会填充缓存。若不想要图标，需改布局或调整 `TypeAdapter`。

### 3. 推荐面板

- 第 1 行：继续观看（复用 `HistoryPresenter`，无历史时整行不渲染）
- 其后：`homeContent` 返回的 `list` 按 `Product.getColumn(style)` 拆成多行网格
  （复用现有 `addGrid()` 逻辑）
- 行标题：仅第一行给「推荐」，其余行不重复标题

**已知限制**：`homeContent` 的 `list` 是混合列表，**不可靠地**携带分类归属——
`Vod` 虽有序号 `typeName` 字段（`Vod.java`），但它无法可靠映射回 `types` 的 `typeId`。
因此推荐面板做不出「热门电影」「热播剧集」按分类分行。要做到那样必须对每个分类
各发一次 `categoryContent`，与「不改数据层、不增加首屏请求」的约束冲突，
本次不做。落地后推荐面板为单一「更新推荐」区块。

### 4. 分类面板

复用点播页的既有结构，不做重写：

```
分类面板
└ ViewPager（CustomViewPager，不响应滑动，由标签焦点驱动 setCurrentItem）
  └ FolderFragment（每分类一个，destroyItem 保持空实现）
     └ TypeFragment（网格 + 筛选 + 目录钻取）
```

- 切分类：标签焦点变化 → `pager.setCurrentItem(position)`，**不重新请求**
- 切到某分类才首次初始化该分类的 Fragment，推荐面板是首屏（`ViewPager.setOffscreenPageLimit`
  保持默认，避免开机就并发 N 个分类请求）
- 首次进入分类面板时延迟一帧初始化，避免顶栏与内容同时在首屏抢焦点
- 筛选：菜单键 → `toggleFilter()`，与 `VodActivity` 一致
- 目录钻取：`openFolder()` 维持现状（add + addToBackStack）

### 5. FolderFragment 解耦（必做前置）

`FolderFragment.getParent()` 现在硬转 `(VodActivity) getActivity()`
（`FolderFragment.java:49-51`）：

```java
private VodActivity getParent() {
    return (VodActivity) getActivity();
}
```

**注意**：强转发生在方法体内，`openFolder()` 里的
`Optional.ofNullable(getParent())` 在**参数求值阶段**就已抛出 `ClassCastException`，
`Optional` 接不住。所以「取不到时跳过」的写法必须放在强转之前。

改为接口：

```java
public interface FolderHost {
    void closeFilter();
}
```

`VodActivity` 与 `HomeActivity` 均实现该接口，`FolderFragment` 改为：

```java
if (getActivity() instanceof FolderHost host) host.closeFilter();
```

不要再包 `Optional`。

### 6. 顶栏：站点名 + 工具图标

**站点名（保留现有换源交互，用户已确认）**

现有首页标题由 `CustomTitleView` 承担，它有两条不能用「Logo + wordmark」替代的交互
（`CustomTitleView.java:59-85`）：

| 按键 | 行为 |
|---|---|
| ← | `listener.setSite(getSite(false))` 切上一个站点 |
| → | `listener.setSite(getSite(true))` 切下一个站点 |
| ↑ | `listener.onRefresh()` 刷新 |
| 点击 / 菜单键 | `listener.showDialog()` 打开站点弹窗 |

新顶栏保留该控件，显示**当前站点名**（`VodConfig.get().getHome().getName()`），
沿用 `HomeActivity implements CustomTitleView.Listener` 与 `setSite()` → `VodConfig.setHome()`。
不改成纯 wordmark，否则左右快切换源会丢失。

**工具图标**

| 图标 | 行为 |
|---|---|
| 搜索 | `SearchActivity.start(this)` |
| 直播 | `LiveActivity.start(this)`（`LiveConfig.hasUrl()` 为假时不显示） |
| 收藏 | `KeepActivity.start(this)` |
| 推送 | `PushActivity.start(this)` |
| 设置 | `SettingActivity.start(this)` |

- 视觉：圆形、`surface` 底、细描边
- 焦点：2dp `accent` 描边 + 外圈近黑兜底（与 P0-1 双层描边一致）
- 不缩放（顶栏空间固定，缩放会顶到时钟）
- **直播图标的显隐时机**：`LiveConfig` 异步加载完成后发 `ConfigEvent.COMMON`
  （`BaseConfig.java` + `LiveConfig`），`HomeActivity` 现在靠它调 `setFunc()`
  （`HomeActivity.java:325-327`）。重构后必须继续监听 `COMMON` 来刷新图标显隐，
  不能在 `initView()` 里只判断一次。

### 7. 焦点导航与返回键

| 位置 | 方向键行为 |
|---|---|
| 顶栏站点名 | ←→ 切上一个/下一个站点；↑ 刷新；点击/菜单键开站点弹窗 |
| 顶栏标签 | ←→ 在标签间移动；↓ 进入内容区第一行 |
| 顶栏工具图标 | → 继续在工具图标间移动；未显示直播时顺序自动收紧 |
| 内容区第一行 | ↑ 回到顶栏当前标签 |
| 内容区 | 维持现有 RecyclerView 导航 |

#### 返回键：必须先解决一个机械冲突

`CustomVerticalGridView.dispatchKeyEvent`（第 77-91 行）：

```java
if (event.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event);
if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) return moveTop && moveToTop();
```

它消费的是 **ACTION_DOWN**。按 Android 按键跟踪机制，DOWN 被消费后
Activity 不会 `startTracking()`，UP 到达时 `isTracking()` 为假，
**`onBackInvoked()` 根本不会被调用**。所以现状是「View 层把整次返回吃掉」，
不是「两个回调都跑一遍」。

**用户已决定：直接退一层，放弃「先滚到顶」。** 因此：

- 必须在 **`HomeActivity.dispatchKeyEvent`** 拦截 `KEYCODE_BACK`（Activity 层先于 View 层），
  不能靠 `onBackInvoked` —— 后者在分类面板内根本收不到事件。
- 拦截后按下列顺序处理，命中即 `return true`：

```
1. 历史删除态          → 退出删除态
2. 分类面板有目录栈    → popBackStack()
3. 当前在分类面板      → 切回推荐面板
4. 推荐面板不在第一行  → 滚回第一行
5. 后台有播放          → moveTaskToBack(true)
6. 否则                → super 交给系统退出
```

不在列表里的「加载中转圈」判断（现有 `isProgress()` 分支）保留语义但降级为：
转圈态时按返回不做特殊处理，直接走上面的流程——
因为分类面板的 `progressLayout` 在 `TypeFragment` 内部（`fragment_type.xml`），
Activity 层的 `progressLayout` 看不到它，无法统一判断。

#### 第二个冲突：`R.id.recycler` 的 id 复用

`TypeFragment.initView()` 硬编码：

```java
mBinding.recycler.setHeader(getActivity(), R.id.recycler);   // TypeFragment.java:133
```

`setHeader` 内部是 `activity.findViewById(id)`。而现有首页内容网格的 id **就是** `recycler`
（`activity_home.xml:57-58`）。若新首页沿用该 id：

- `moveToTop()` 会把焦点 `requestFocus()` 到推荐面板的网格，焦点串面板
- `hideHeader()`（滚到 position 1 时触发）会把**推荐面板整个设成 INVISIBLE**
- 违反「顶栏常驻」硬规格

**解法（本项目采用）**：首页的两个内容网格**不使用 `R.id.recycler` 这个 id**
（改用 `home_recommend_grid` / `home_category_pager` 等）。
这样 `setHeader` 取到 null → `views == null` → `hideHeader()` / `moveToTop()` 全部空转，
既不影响 `TypeFragment` 的代码，也满足顶栏常驻。

**代价**：分类面板内「返回滚到顶」的能力随之消失——这与用户「直接退一层」的选择一致，
不是副作用。

#### 「顶栏常驻」的边界

顶栏**绝对不因滚动而隐藏**。实现约束：顶栏容器不参与
`CustomVerticalGridView.setHeader(...)` 的任何注册，也不使用 `R.id.recycler`。

### 8. 菜单键

现有 `dispatchKeyEvent` 无条件 `showDialog()`（`HomeActivity.java:447`）。新首页需按面板分流：

| 位置 | 行为 |
|---|---|
| 推荐面板 | 打开 `SiteDialog`（换源），与现状一致 |
| 分类面板 | `toggleFilter()`（筛选），与 `VodActivity` 一致 |
| 顶栏（站点名/标签/图标） | 打开 `SiteDialog` |

### 9. 状态与刷新

- **首屏加载时机**：现状是 `VodConfig` 配置加载完成的回调里就 `showContent()`
  （`HomeActivity.java:204-223`），推荐数据是之后异步 `addVideo` 到的。
  新方案照现状实现，**不要**改成「等数据到齐再 showContent」。
- `RefreshEvent.HOME`：重新拉 `homeContent`，同时刷新推荐面板与标签栏
- `RefreshEvent.HISTORY`：只刷继续观看行
- `RefreshEvent.SIZE`：**重建推荐面板 + 重建分类面板 + 重刷历史**。
  这里顺带修掉一个现存缺陷：`TypeFragment` 不监听 `SIZE`，现版本改卡片尺寸后
  点播页内部网格不更新，必须退出重进。合并进首页后统一处理。
- 切换站点（`ConfigEvent.VOD`）：重置推荐与分类面板，回到推荐标签
- `ConfigEvent.COMMON`：刷新直播图标的显隐（见第 6 节）

### 10. 卡片尺寸自适应（四档）

卡片尺寸由 `Product.getSpec(style)` **每次现算**，无写死像素：

```
column = Math.abs(Setting.getSize() - 7)        // 设置选项：Small/Medium/Large/Extra
base   = screenWidth - Product.getScreenPadding() - dp2px(16*(column-1))
width  = base / column
height = width / style.getRatio()               // 竖版默认 0.75
```

**边距已收口（提交 2124cacc0）**：`24dp` 现在是唯一的定义来源——
代码侧 `Product.SCREEN_PADDING_DP`，布局侧 `@dimen/content_padding`。
新首页的布局必须引用 `@dimen/content_padding`，**不得再写字面 24dp**；
任何按屏宽算宽度的新增代码必须走 `Product.getScreenPadding()`，不要重新引入 `dp2px(48)`。

960dp 基准下四档实测：

| 设置 | size | 列数 | 卡片 | 一屏可见（内容区 460dp） |
|---|---|---|---|---|
| Small | 0 | 7 | 116×154dp | 两整行 |
| Medium | 1 | 6 | 138×184dp | 一行 + 第二行大部分 |
| Large（默认） | 2 | 5 | 169×225dp | 一行 + 第二行露 114dp |
| Extra | 3 | 4 | 216×288dp | 仅一行 |

**约束**：`Product.getSpec()` 在 `VodPresenter` 构造时求值，改尺寸后必须重建
presenter/adapter 才生效——这正是第 9 节 `case SIZE` 要做的事。

**推荐面板的行数不写死**，按 `SIZE` 事件动态重建，避免 Extra 档下出现
「第二行标题孤零零露一半」的观感。

### 11. 内存：`destroyItem` 空实现的真实代价

`VodActivity.PageAdapter.destroyItem()` 空实现（`VodActivity.java:193-195`）
是刻意取舍（提交 `ead980235` 同批删掉了 `setOffscreenPageLimit`），
但它导致 **所有访问过的分类 Fragment 及其 View 全部常驻**，
不是「仅当前分类 + 相邻分类」。

一部剧 10 个分类、每个都点过 = 10 个常驻 Fragment，各自持有 RecyclerView 与图片。
**这是老设备内存评估的真实基线**，不能按「相邻分类」估算。
合并进首页后该行为不变（有意保持）。

## 影响范围（文件清单）

**布局（`app/src/leanback/res/layout/`）**
- `activity_home.xml` — 重写顶栏结构，内容区改双层。
  **内容网格不得使用 `R.id.recycler`**（见第 7 节）
- 新增 `view_home_tabs.xml` — 标签栏容器（或直接内联进 `activity_home.xml`）
- 新增 `adapter_home_tool.xml` — 顶栏工具图标
- `view_widget_*` / `view_control_*` 不改

**资源（`app/src/leanback/res/drawable/`）**
- 新增标签选中态 selector（accent 蓝底），**不复用** `selector_item_round.xml`

**代码（`app/src/leanback/java/.../`）**
- `ui/activity/HomeActivity.java` — 主要改动点：双面板、标签驱动、
  `dispatchKeyEvent` 拦截 BACK、保留 `CustomTitleView.Listener`
- `ui/fragment/FolderFragment.java` — `getParent()` 改为 `instanceof FolderHost`
- `ui/activity/VodActivity.java` — 实现 `FolderHost`；入口保留
- 新增 `ui/base/FolderHost.java`
- 新增 `ui/presenter/HomeToolPresenter.java`（顶栏图标）
- `ui/adapter/TypeAdapter.java` — 视需要处理筛选图标与本地上键行为，
  优先复用而非改造

**不动的部分**
- `SiteApi` / `SiteViewModel` / `Result` / `Class` 等数据层
- **`Result.writeToParcel`**（只 Parcel `types`）——`VodActivity` 的深层路径仍依赖它
- `TypeFragment` 的筛选、分页、目录逻辑
- `CustomVerticalGridView` / `CustomTypeView` / `CustomTitleView` 本体
- `VodActivity` 的活动本体（仅加接口实现）
- mobile 版全部

## 已决定的实现细节

- **VodActivity 去留**：保留，但首页不再进入它。它只服务于收藏夹目录
  （`CollectFragment.onItemClick`）与播放器内换源（`VideoActivity:471`）这类深层场景。
  理由：这两条路径依赖 `VodActivity` 的 categories 上下文，改造收益低于回归风险。
- **首页「点播」空数据提示（提交 4bec387b6）**：该提交新增的 `openVod()`
  用于解决「数据没回来时点播无反应」。新方案里首页不再有「点播」入口，
  分类标签直接由 `mResult.getTypes()` 渲染——**无数据时标签栏本身就不显示**，
  这个失败模式自然消失。实现时 `openVod()` 及其 `home_vod_empty` 字符串
  一并移除，不要保留成死代码。推荐面板的空数据态由 `progressLayout.showEmpty()` 承担。
- **推荐面板内容来源**：复用 `homeContent`，不新增请求。代价是失去按分类分行，
  已在上文「已知限制」标注，用户已知悉。
- **标签数据来源**：`homeContent` 返回的 `types`，与 `VodActivity` 同一份数据，
  保证两处分类顺序一致。
- **顶栏不做滚动隐藏**：标签栏是导航主体，隐藏会让用户失去当前位置感。
- **分类面板首帧不并发初始化**：避免开机瞬时并发多个分类请求。

## 风险与对策

| 风险 | 对策 |
|---|---|
| 首页与点播页逻辑重复，后续两处改 | 分类面板复用 `FolderFragment` + `TypeFragment`，首页只负责标签与 pager 驱动 |
| 切分类重新请求、丢滚动位置 | 沿用 `FragmentStatePagerAdapter` + `destroyItem` 空实现（既有刻意取舍） |
| 顶栏焦点困住用户 | 明确 ↓ 进入内容、↑ 回顶栏；真机验证方向键 |
| 首屏变慢 | 不新增请求；分类面板延迟初始化 |
| 老设备内存压力 | 主要风险之一。`destroyItem` 空实现使**所有访问过的分类全部常驻**（见第 11 节），按最坏情况评估，真机实测内存与滑动流畅度 |
| 返回键被 View 层吃掉 | 在 `HomeActivity.dispatchKeyEvent` 拦截 BACK，不依赖 `onBackInvoked`（见第 7 节） |
| 首页网格 id 冲突导致焦点串面板 | 首页网格不使用 `R.id.recycler`（见第 7 节） |
| 换源交互丢失 | 顶栏保留 `CustomTitleView` 显示站点名，左右键快切不变（见第 6 节） |
| `FolderFragment` 解耦引入回归 | 用 `instanceof` 软判断，**必须先判类型再强转**，否则 `Optional` 接不住 `ClassCastException` |
| `TypeAdapter` 复用出现 off-by-one | 推荐面板独立于 pager，pager 只装 `types`（见第 2 节） |
| 首页原有事件入口失效 | 核对清单：`checkAction`/`onNewIntent`、`ServerEvent`、`CastEvent`、`ConfigEvent`、`RefreshEvent`、`CustomTitleView.Listener`（易漏）、`DLNARendererService`/`Updater`/`Clock`/`Server.stop` |

## 验收标准

1. 开机进入首页，第一屏直接可见「继续观看 + 推荐」内容，无需先点「点播」
2. 顶部标签左右切换，分类内容即时出现，无页面转场、无重新转圈
3. 首次切到某分类时有一次加载，再次切回不重新请求、滚动位置保留
4. 右上角五个图标（无直播源时四个）可用，焦点样式与既有焦点体系一致
5. 顶栏 ↓ 进入内容、内容 ↑ 回顶栏，焦点穿越顺畅
6. 分类面板菜单键可开筛选；推荐面板菜单键可换源
7. 分类面板按返回：有目录栈则先退一层，否则直接回推荐面板（**不需要先滚到顶**）
8. 推荐面板第一行按返回才退出；后台有播放时按返回是切后台而非退出
9. 顶栏站点名可聚焦，左右键切换上一个/下一个站点立即生效，上键刷新
10. 顶栏在分类面板向下滚动时**始终可见**，不被隐藏
11. 设置里切换 Small/Medium/Large/Extra 四档，推荐面板与分类面板**同时**按新尺寸重建
12. 收藏夹进入目录、播放器内换源仍走 `VodActivity` 且行为不变
13. API 23 真机（小米电视）上首屏与切分类流畅，无明显掉帧；连续访问 6+ 个分类后内存无异常增长
14. mobile 版界面无任何变化