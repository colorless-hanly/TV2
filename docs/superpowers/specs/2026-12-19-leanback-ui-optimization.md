# Leanback TV 版界面优化建议

日期：2026-12-19
状态：待评估
前置文档：`2026-12-19-leanback-ui-redesign-design.md`（暗色影院风改造，已实施）

## 本文档的由来

暗色影院风改造完成后，在真实电视规格下（1920×1080 / 320dpi，对应设计基准 960dp）
对首页、点播页、详情页、播放页、搜索页、设置页做了逐页实测，并对关键颜色计算了
WCAG 对比度。同时通读了页面层级与布局实现。

结论：视觉方向是对的，但有一批**可用性缺陷**和**页面层级结构问题**在真机上才暴露出来，
模拟器竖屏比例下看不出来。

---

## 第一部分：可用性缺陷（实测数据支撑）

### P0-1 焦点框在浅色海报上等于隐形 ⚠️ 最严重

**现状**：`focus_ring` = `blue_500` #2196F3，全部 9 个焦点 drawable 统一用它。

**实测对比度**（海报底色来自数据源，不可控）：

| 海报底色 | 焦点框对比度 | 判定 |
|---|---|---|
| 中蓝 #42A5F5 | **1.18 : 1** | 完全不可见 |
| 浅蓝 #4FC3F7 | **1.56 : 1** | 几乎不可见 |
| 黄 #FFCA28 | 2.04 : 1 | 勉强 |
| 深色海报 #1A1A1A | 约 6.9 : 1 | 可见 |

真机截图已确认：蓝色海报获焦时，焦点框肉眼几乎看不出来。

**根因**：用单一颜色描边，而背景色是任意的。任何单色方案都会在某些海报上失效。

**主流应用的做法**：

| 应用 | 方案 | 为什么不依赖单色 |
|---|---|---|
| Netflix | 白色描边 + 卡片外扩留白 | 边框落在留白区，不在海报上 |
| Disney+ | 放大 + 白色柔光 | 光晕在卡片外圈 |
| Apple TV+ | 放大 + 投影 | 靠明暗差，不靠色差 |
| Google TV 规范 | 焦点态与背景 ≥ 3:1 | 要求设计者自己保证 |

**建议方案：双层描边（保留品牌蓝 + 外圈近黑）**

```
内层 2dp 品牌蓝 #2196F3 + 外层 1dp 近黑 #E6000000
```

选蓝而非白：焦点色是产品识别的一部分，`blue_500` 已经是全局强调色
（进度条、选中态、胶囊边框都在用），换成白会让强调色体系分裂成两套。
外圈只做「保证可见」的兜底，不喧宾夺主。

实测：蓝对深色海报约 6.9:1，近黑对任意亮色海报 ≥ 10.5:1 —— 任一端总能保证可见。

实现方式：`layer-list` 套两个 `shape`，外层 `stroke` 3dp 黑并内缩 1dp 叠 2dp 蓝，
露出 1dp 黑边。需要改的 9 个文件：

```
shape_item_focused.xml       shape_item_round_focused.xml
shape_text_focused.xml       shape_keyboard_focused.xml
shape_live_focused.xml       shape_vod_focused.xml
shape_vod_oval_focused.xml   shape_subtitle_focused.xml
shape_video_focused.xml
```

**成本**：纯资源改动，9 个 XML，零性能开销，不改任何 Java 代码。

> **补充依据（官方规范核对）**：Google TV Material3 的 `Card` 默认
> `focusedScale = 1.1f`、禁用态聚焦描边 `2dp`，与本项目现有实现一致；
> 官方认可的焦点手段是「缩放 / 描边(含边衬 inset) / 光晕(2–32dp) / 颜色提亮」
> 可叠加组合，而非单一手段。本项目「功能键缩放 + 卡片描边 + 表面色提亮」
> 的分级组合方向正确，只需补足描边在任意底色下的可见性。

---

### P0-2 安全边距 24dp 会被老电视切掉

**现状**：所有页面左右边距 24dp。

设计基准 960dp 下，24dp 只占 **2.5%** 屏宽。

**Google TV 规范要求**：overscan 安全区 **5%**（960dp 下 = 48dp）。
老电视普遍有 3–5% 的 overscan 裁切，24dp 会被切掉一半。

**真机截图佐证**：播放页控制栏「循环」按钮已经贴到右边缘，没有余量。

**建议**：全局左右边距 24dp → **48dp**。

**⚠️ 隐蔽的耦合点**：卡片宽度是按「屏宽 − 边距 − 间距」算的，
`48dp` 这个魔数**就是左右各 24dp 之和**。改边距必须同步改这 5 处，
否则卡片会算错宽度、网格错位：

```
app/src/leanback/java/com/fongmi/android/tv/Product.java:22
app/src/leanback/java/com/fongmi/android/tv/ui/adapter/EpisodeAdapter.java:27
app/src/leanback/java/com/fongmi/android/tv/ui/adapter/KeepAdapter.java:37
app/src/leanback/java/com/fongmi/android/tv/ui/adapter/PartAdapter.java:25
app/src/leanback/java/com/fongmi/android/tv/ui/presenter/HistoryPresenter.java:38
```

**顺带的改进**：把这 5 处的 `dp2px(48)` 抽成一个常量（如 `ResUtil.SCREEN_PADDING`），
以后改边距只改一处。这是本次改造里**最值得做的重构**——现在这个魔数复制了 5 份。

**⚠️ 实测结论（2026-12-19 更正）**：48dp 已实现并上机验证，**体验倒退，已回调 24dp**。
在 960dp 设计基准下，左右各 48dp 合计吃掉 10% 屏宽，一屏内容明显变少：
点播页从 6 列掉到 5 列、卡片变小、横向留白显得空。用户判定「之前效果更好」。

结论修正：**Google 的 5% 是 overscan 安全上限，不是推荐值**。24dp（2.5%）对
现代 HDMI 电视足够；只有接老式 CRT / 复合视频、确实存在裁切时才需要加大。
因此本项**不再是缺陷**，降级为「可按需调整的用户偏好」。

重构成果保留：边距现在只有一个定义点（`Product.SCREEN_PADDING_DP` +
`@dimen/content_padding`），将来若要让用户自选边距，改两处数值即可。

---

### P0-3 控制栏时间文字过暗

`view_control_seek.xml` 的 `position` / `duration` 用了 `grey_700` #616161。

| 文字色 | 对黑底对比度 | 判定 |
|---|---|---|
| grey_700 #616161（现状） | **3.39 : 1** | 3 米外明显偏暗 |
| grey_300 #E0E0E0（建议） | 15.9 : 1 | 清晰 |

**建议**：改 `grey_300`。

---

### P0-4 卡片角标小字对比度不足

14sp 属小字，WCAG AA 要求 4.5:1：

| 角标 | 底色 | 对比度 | 判定 |
|---|---|---|---|
| 年份 | 蓝 #2196F3 | **3.12 : 1** | ✗ |
| 站点 | 红 #F44336 | **3.68 : 1** | ✗ |
| 更新 | 绿 #177535 | 5.78 : 1 | ✓ |

**建议**：蓝/红角标底色改用深色档（blue_700 #1976D2 / red_700 #D32F2F），
或把当前 `B3`（70%）不透明度提到 `E6`（90%）。

---

## 第二部分：页面层级与布局结构（本次重点探寻）

### L-1 点播页 Fragment 嵌套过深，且可无限叠加

**现状结构**：

```
VodActivity
 └ FragmentStatePagerAdapter      ← 每个分类一个 Fragment，全部常驻内存
    └ FolderFragment
       └ TypeFragment             ← 主内容
          └ TypeFragment          ← 进目录时 add + addToBackStack
             └ TypeFragment       ← 再进目录，无限叠
```

`FolderFragment.openFolder()` 用 `ft.add()` 而非 `replace()`，
每钻一层目录就新增一个 TypeFragment 实例，旧的只是 `hide()`。

**问题**：

1. **内存**：`FragmentStatePagerAdapter` 每个分类都实例化，`destroyItem()` 是空实现
   （`VodActivity.PageAdapter` 第 194 行），所有分类的 TypeFragment 都不回收。
   一部剧 10 个分类 = 10 个常驻 Fragment，各自持有 RecyclerView 与图片缓存。
2. **返回层级深**：钻 3 层目录后要按 4 次返回才退出。
3. **状态泄漏**：`setUserVisibleHint` 已废弃（deprecated），但代码仍在用，
   与 ViewPager2 / Fragment 生命周期不匹配。

**建议**（按代价排序）：

| 方案 | 代价 | 收益 |
|---|---|---|
| ~~A. `destroyItem()` 恢复默认实现~~ | ~~1 行删除~~ | **已验证不可行，见下方更正** |
| B. 目录层级压成单层 + 面包屑 | 中 | 返回只需 1 次，位置可感知 |
| C. 迁移 ViewPager2 | 大 | 生命周期正确，但回归风险高 |

**推荐 B**：用顶部面包屑替代深层 Fragment 栈，视觉上让用户知道「我在哪一层」。

#### ⚠️ 更正：`destroyItem()` 空实现是有意为之，不能删

初稿里我把 `PageAdapter.destroyItem()` 的空实现当成了遗漏，建议删掉。
实施时核查发现**这是刻意设计**，删掉会造成严重回归：

`FragmentStatePagerAdapter` 一旦回收 Fragment，`TypeFragment.initView()`
里的 `getVideo()` 会在下次滑回该分类时重新执行：

```java
// TypeFragment.initView()
setRecyclerView();
setViewModel();
setFilters();
getVideo();          // ← 重新发 categoryContent 网络请求
```

而 `SiteViewModel.categoryContent()` 直接调 `SiteApi.categoryContent()`，
**没有内存缓存**。后果：用户左右滑分类时，每滑回一个分类就重新请求一次，
在网络慢的源上会反复转圈、并丢失已滚动位置。

所以这是**用内存换流畅**的权衡：宁可不回收 Fragment，也不要切 tab 时转圈。
在 TV 这种「遥控器左右快速切换分类」的交互下，这个取舍是对的。

**结论**：该项从「缺陷」降级为「已知权衡」，不列为待办。
真要省内存，正确做法是给 `categoryContent` 加结果缓存，
而不是删 `destroyItem`——那是另一件事，成本与回归面都更大。

仍然成立的部分：**目录层级过深**（B 方案）与 **`setUserVisibleHint` 已废弃**
这两条问题真实存在，与 `destroyItem` 无关。

---

### L-2 分类标签栏用 GONE 隐藏，内容整体跳动 ⚠️

**现状**：`CustomVerticalGridView` 在向下滚动时，把分类标签栏设为 `View.GONE`：

```java
public void hideHeader() {
    if (views != null) for (View view : views) view.setVisibility(View.GONE);
}
```

**问题**：`GONE` 会让 View 完全退出布局，**下方整个内容区向上跳 24dp+**。
滚动时出现明显的位置突跳，破坏「焦点稳定」这个 TV 端第一原则。

**主流做法**：用 `INVISIBLE`（保留占位），或做位移动画（`translationY`）。
Netflix / YouTube TV 的分类栏是**平滑上移淡出**，不是瞬间消失。

**建议**：`GONE` → `INVISIBLE`（1 行改动，立即消除跳动）；
有余力再加 `animate().translationY(-h).alpha(0)`。

---

### L-3 页面切换零动画，缺乏空间感

`Theme.Base` 里 `windowAnimationStyle` 全部设为 `@null`：

```xml
<style name="NoAnim">
    <item name="android:activityOpenEnterAnimation">@null</item>
    ...4 项全 null
</style>
```

TV 端主流应用都有轻微的页面转场（淡入 / 侧滑），用来建立**层级感**——
用户需要知道「我是进入下一层，还是返回上一层」。

**建议**：保留 `NoAnim` 但给关键跳转加轻量动画：
- 首页 → 点播页：淡入 150ms
- 任意页 → 详情页：淡入 + 轻微放大
- 返回：反向

老设备注意用 `@android:anim/fade_in` 这类系统内置动画，零额外开销。

---

### L-4 搜索 → 结果 → 详情，缺少上下文

**现状链路**：

```
HomeActivity → SearchActivity → CollectActivity → VideoActivity
                                 (标题="xxx"的搜索结果)
```

`CollectActivity` 的布局顶部只有一个结果文本（`android:id="@+id/result"`），
没有页面标题、没有返回暗示。

**问题**：用户在搜索结果页看不出「这是搜索的第二步」，也不知道按返回会回到键盘页。

**建议**：`CollectActivity` 顶部加一行标题栏：
```
←  “沙丘”的搜索结果                共 N 个站点
```

同类问题也在 `KeepActivity`（收藏页只有纯网格，无标题无计数）。

---

### L-5 详情页背景与正在看的影片无关

**现状**：`BaseActivity.setContentView()` 会给所有页面垫一层 `CustomWallView`
（用户配置的动态壁纸）。所以详情页背景永远是那张壁纸，换任何影片都一样。

**主流做法**：详情页用**当前影片海报做高斯模糊 + 压暗**（Netflix、Disney+、
爱奇艺 TV、Plex 全部如此）。用户一眼就知道「这一页是关于这部片的」。

**现成条件**：`ImgUtil.load(context, url, target)` 已支持全屏加载，
`mHistory.getVodPic()` 就是海报地址，`VideoActivity.setArtwork()` 已经在加载它
（但只设给了内嵌播放器的 `setDefaultArtwork`，没用于背景）。

**建议**：
```java
// VideoActivity 中，把已有海报也铺到背景层
mBinding.getRoot().setBackground(blurredDrawable);
```
模糊用 `RenderEffect`（API 31+）或 Glide 的 `blurTransformation`（API 23 可用）。

**成本**：中。需要处理 API 23 兼容与模糊性能（老设备建议用降采样 + 小半径）。

---

### L-6 控制栏 16 个按钮主次不分

**现状**：`view_control_vod_action.xml` 里 16 个按钮同尺寸平铺一行：

```
下集 上集 刷新 换源 EXO 硬解 倍速 画面 字幕 音轨 视轨 片头 片尾 循环
```

「下集」看起来突出，只是因为它默认获得焦点，**不是设计上的主操作**。

**主流分层**：

| 层级 | 内容 | 呈现 |
|---|---|---|
| 主操作 | 播放/暂停、进度、下一集 | 大按钮 + 进度条 |
| 次操作 | 字幕、音轨、视轨、倍速、画面 | 图标 + 短文字，或收进「更多」 |
| 调试类 | EXO、硬解、换源、刷新、片头、片尾 | 收进二级面板 |

**建议**：分两行或收进「更多」弹出面板。优先级最高的「下一集」做成大按钮。

**注意**：这会改动焦点导航结构，是本次建议里回归风险最高的一项，建议单独做。

---

### L-6b 菜单键承担了过多核心功能 ⚠️ 违反官方硬性规范

**官方原文**（Google TV App Quality 清单 + 导航规范）：

> 不得依赖"菜单键"（Do not rely on the MENU key）。
> 遥控器按键能力因厂商而异，MENU 键在部分遥控器上根本不存在。

**现状**：TVBox 把菜单键用作**四个页面的核心入口**：

| 页面 | 菜单键行为 | 无菜单键的后果 |
|---|---|---|
| `HomeActivity` | 打开站点切换弹窗 | 无法换源/换站点 |
| `SearchActivity` | 打开站点选择（搜索范围） | 无法限定搜索源 |
| `VodActivity` | 切换分类筛选面板 | 无法使用筛选 |
| `VideoActivity` | 呼出播放控制栏 | 见下方更正 |

**建议**（按优先级）：

1. ~~播放页必须双通道~~ → **✅ 已完成**（见下方更正）
2. **首页换源**：已有 `SiteDialog`，把它挂到功能区一个「换源」按钮上，
   与菜单键并存。功能区已有 6 个键，加第 7 个成本可控。
3. 搜索/筛选页：长按确认键作为替代入口（官方推荐的兼容做法）。

---

#### ⚠️ 更正：播放页并非「只能用菜单键」

初稿写「菜单键是播放页控制栏的唯一呼出方式」，这个判断**不准确**。
逐行核查 `VideoActivity.dispatchKeyEvent()` 与 `CustomKeyDownVod` 后确认：

```java
// dispatchKeyEvent 第 1359 行：控制栏隐藏时，方向键全部交给 mKeyDown 处理
if (isFullscreen() && isGone(control) && mKeyDown.hasEvent(event) && service() != null)
    return mKeyDown.onKeyDown(event);

// CustomKeyDownVod：下键抬起 -> listener.onKeyDown()
// VideoActivity.onKeyDown() -> showControl(getFocus2())
```

也就是说 **下方向键同样能呼出控制栏**。菜单键不是唯一入口。

但确实存在一个真实缺陷：**确认键（OK/DPAD_CENTER）在控制栏隐藏时
直接切换播放/暂停，且不显示任何 UI**（实测确认）。
后果是用户按 OK 暂停后，屏幕上没有任何控制栏，无法调进度或切集——
此时只能再去试下方向键或菜单键，而后者在部分遥控器上并不存在。

**已实施修复**（`87fa645ef`）：

```java
public void onKeyCenter() {
    // 控制栏隐藏时先呼出，可见时才是播放/暂停
    if (isGone(mBinding.control.getRoot())) {
        showControl(getFocus2());
        return;
    }
    togglePlay();
}
```

同时把原 `onKeyCenter()` 里的播放/暂停逻辑抽成 `togglePlay()`，
并让 `onDoubleTap()` 改为直接调它——双击的语义是「立即暂停」，
不该因为控制栏隐藏就变成「呼出控制栏」。

**验证结果**（模拟器 1920×1080）：
- 控制栏隐藏 → 按 OK → 控制栏与顶部信息栏一同出现，**未误触发暂停** ✅
- 控制栏可见且按钮获焦 → 按 OK → 按钮正常响应（常规焦点行为，无回归）✅
- 双击 → 直接暂停/恢复，不受控制栏显隐影响 ✅

**仍待处理**：首页/搜索/点播三处菜单键入口（上表前三条），尚未做替代通道。

---

### L-7 设置页 12 项平铺，无分组

**现状**：`activity_setting.xml` 单列 12 项，无分组标题。

**主流做法**：分组 + 组标题。

```
内容源     点播 / 直播 / 壁纸
播放       播放设置 / 无痕模式
系统       DoH / 图片尺寸 / 备份 / 恢复 / 缓存 / 版本
```

纯布局改动，风险低。

---

### L-8 列表模式与网格模式尺寸规则不一致

| 页面 | 列数来源 |
|---|---|
| 首页 | `Product.getColumn(style)` |
| 点播页 | `Product.getColumn(style)` |
| 收藏页 | `Product.getColumn()` ← 少了 style 参数 |

收藏页忽略了数据源的样式配置，固定按默认列数渲染。
若数据源设为横版（16:9），收藏页仍是竖版网格，与其他页不一致。

**建议**：`KeepActivity` 改为读取 `Keep` 的 style，或至少与其他页保持同一默认。

---

## 第三部分：体验增强（非缺陷，但主流应用都有）

### E-0 官方数值基准（供后续所有尺寸决策参照）

调研 Google TV 设计规范与 androidx 源码后，得到一组可直接对照的数值。
本节数值均来自官方文档或 androidx 源码，非经验估算。

| 项目 | 官方值 | 本项目现状 | 差距 |
|---|---|---|---|
| 设计基准 | 960×540 mdpi（1px = 1dp） | 960×540 | ✅ 一致 |
| 过扫安全区（左右） | **48dp**（约 5%，为上限） | 24dp | ⚠️ 实测 48dp 观感更差，保持 24dp |
| 过扫安全区（上下） | 27dp（或 24dp） | 24dp | ✅ 基本一致 |
| 栅格 | 12 列 × 52dp，沟槽 20dp | 自适应列数，间距 16dp | 自定义，可接受 |
| 卡片间距 | 20dp | 16dp | 略窄，可接受 |
| 焦点缩放（卡片） | 1.025 / 1.05 / **1.1** 三档 | 功能键 1.1，卡片不加缩放 | ✅ 符合 |
| 焦点描边 | 2dp | 2dp（本次改为双层） | ✅ 一致 |
| 焦点光晕 | 2–32dp | 无 | 可选 |
| 行间距（容纳放大） | Apple 要求 100pt | 16dp | ⚠️ 偏紧 |
| 正文最小字号 | 14sp（Android）/ 23pt（tvOS） | 14sp 共 21 处 | ✅ 达下限 |
| 行标题 | 20sp | 24sp | ✅ 偏大但合理 |
| 控制栏自动隐藏 | 3s（Leanback 默认）/ 5s（Kodi 交互后） | 5s | ✅ 合理 |

**结论**：字号、焦点缩放、圆角这三项本来就符合规范，无需改动。
左右安全区曾按 48dp 实做，实测观感倒退（一屏列数减少、留白过重），已回调 24dp，
详见 P0-2 的更正说明。

**行间距偏紧**值得注意：卡片焦点缩放 1.1 倍时，上下各溢出约 5%，
16dp 行距在卡片高度约 200dp 时只够 10dp 溢出余量，实际会贴边。
这是 L-6「控制栏」之外少数需要动布局数值的地方。

### E-0b「继续观看」的官方定义

Google 的 Watch Next 规范把继续观看分为四类，且对 `CONTINUE` 有硬性要求：

> CONTINUE 类型**必须**带上一次播放进度与总时长。

本项目 `History` 已有 `position` / `duration`，字段齐备，只是没渲染（见 E-1）。
这条不是「锦上添花」，而是官方对「继续观看」这个功能本身的定义要求。

### E-1 「继续观看」没有进度条 ⭐ 成本最低收益最高

### E-1 「继续观看」没有进度条 ⭐ 成本最低收益最高

`History` 已有 `position` / `duration` 字段，`canSave()` 也实现了，
但 **UI 完全没用上**。Netflix / Disney+ / 爱奇艺 的「继续观看」卡片底部
都有一条 2–3dp 进度条。

**改法**：`adapter_vod.xml` 加一条 `View`，宽度按 `position/duration` 设权重。
约 20 行代码，纯布局 + 一行绑定逻辑。

### E-2 没有「自动下一集」倒计时

`checkEnded()` 现在直接 `checkNext()` 秒切。主流是播完显示
「下一集 5 秒后播放」+ 可取消。连看剧集时体验差距明显。

### E-3 剧集列表没有「已看」标记

`EpisodeAdapter` 只渲染当前选中集（`isActivated`）。看到第 20 集时，
前面 19 集没有任何视觉区分。主流做法是已看集数打勾或变暗。

### E-4 加载态是居中转圈，会跳动

`view_progress.xml` 是居中的 `CircularProgressIndicator`。
TV 端主流用**骨架屏**：保持网格结构，用灰色占位块。加载完成时无跳动。

### E-5 播放器退出后应回到详情页，而不是首页

**官方要求**：播放结束或用户退出播放时，应回到该片详情页并聚焦「继续播放」，
且**续播不弹确认框**。

**现状**：`VideoActivity` 是全屏播放页（不是从详情页跳出），
退出后回到首页/上一页，观看上下文丢失。

这条与 E-1（继续观看进度条）是同一套「续播体验」的两端：
一个负责「下次能看见进度」，一个负责「退出时不丢上下文」。建议一起做。

### E-6 快进快退缺少可见反馈

Kodi 默认：单击 10s、连击 30s、连击窗口 750ms，且 OSD 上显示
「快进 10 秒」文字提示。

本项目 `Constant.INTERVAL_SEEK = 10s`，步长一致 ✅，
但 `onSeeking()` 只切换了一个图标（`ic_widget_forward`），**没有秒数文字**。
3 米外看图标很难判断快进了多少。建议在图标下方加「+10s / -10s」文字。

---

## 实施建议

### 第一批：零风险资源改动 —— ✅ 已完成

| 项 | 改动范围 | 状态 |
|---|---|---|
| P0-1 双层焦点描边 | 9 个 drawable + 1 个色值 | ✅ |
| P0-3 时间文字色 grey_700→grey_300 | `view_control_seek.xml` 2 处 | ✅ |
| P0-4 角标底色加深 | leanback 源集覆盖 2 个 drawable | ✅ |
| L-2 分类栏 GONE→INVISIBLE | `CustomVerticalGridView.java` | ✅ |

实施中发现一个**必须记录的坑**：`shape_vod_year.xml` / `shape_vod_site.xml`
位于 `src/main/res/drawable`，mobile 版也在用（`mobile/res/layout/adapter_vod.xml`
等 4 处）。直接在 main 里改会**同时改变 mobile 版界面**，违反「不改动 mobile 版」
的约束。正确做法是在 `src/leanback/res/drawable/` 放同名文件覆盖。
本文档后续所有 drawable 改动都要先确认资源归属源集。

### 第二批：边距改造 —— ✅ 已完成（仅重构，数值回调 24dp）

魔数抽常量：新增 `Product.SCREEN_PADDING_DP` + `@dimen/content_padding`，
5 处 `dp2px(48)` 与 14 个布局的 24dp 内边距统一引用，以后改边距只改两处。

数值按原计划改成 48dp 上线验证后观感倒退（点播页 6 列→5 列），已按用户反馈回调 24dp。
所以这一批的净收益是**可维护性**，不是视觉变化。网格在 24dp 下验证无错位。

### 第二批补：播放页确认键双通道 —— ✅ 已完成（`87fa645ef`）

`onKeyCenter()` 改为「控制栏隐藏时先呼出，可见时才是播放/暂停」，
`onDoubleTap()` 改走独立的 `togglePlay()`。已在模拟器验证无回归。

### 第三批：布局结构与续播体验（中等风险）

L-4（标题栏）、L-7（设置分组）、L-8（收藏页列数）、E-1（进度条）、
E-5（退出回详情页）。

### 第四批：需要单独设计与回归

L-5（模糊背景）、L-6（控制栏分层）、L-6b 第 2/3 条（首页/搜索/点播的
菜单键替代通道）、E-2（自动下一集）、E-3（已看标记）、E-4（骨架屏）、
E-6（快进反馈）。

### 已移出待办

| 项 | 原因 |
|---|---|
| L-1 方案 A（删 `destroyItem`） | 核查后确认是刻意设计，删除会导致切分类反复请求网络 |
| 焦点缩放 / 字号 / 圆角 | 对照官方数值本就达标，无需改动 |

---

## 附：本文档所有数据的来源

- 对比度：按 WCAG 2.1 相对亮度公式计算，底色取自实际 drawable 与依赖库色值
- 安全边距：设计基准宽度取自 `app/src/leanback/AndroidManifest.xml` 的
  `design_width_in_dp = 960`
- 真机截图：小米电视 MiTV4（Android 6.0.1 / API 23 / 1920×1080）
- 布局验证：本地模拟器切换到 1920×1080 / 320dpi 后逐页截图
- Leanback 缩放常量：从 `leanback-1.2.0.aar` 反编译确认

### 官方规范来源（第二部分 E-0 与 L-6b）

- Google TV 设计指南（官方镜像 `developer.android.google.cn/design/ui/tv/guides/`）：
  `foundations/design-for-tv`（960×540 基准、48dp 安全区）、
  `foundations/navigation-on-tv`、`styles/focus-system`（焦点手段）、
  `styles/typography`（字阶）、`components/cards`
- TV 应用质量清单 `docs/quality-guidelines/tv-app-quality`：
  「不得依赖菜单键」「播放中方向键中心 = 暂停/恢复」「不要画虚拟返回按钮」
- androidx 源码：`androidx/tv/material3`（`Card.focusedScale = 1.1f`、描边 2dp）、
  `androidx/leanback` 的 `dimens.xml` / `integers.xml`（缩放档位、控制栏 3s 隐藏）
- Watch Next 规范：CONTINUE 类型必须携带进度与总时长
- Kodi `skin.estuary`：快进步长 10s / 连击 30s / 连击窗口 750ms
- Leanback 缩放常量：从 `leanback-1.2.0.aar` 反编译确认
  （`ZOOM_FACTOR_SMALL = 1`）