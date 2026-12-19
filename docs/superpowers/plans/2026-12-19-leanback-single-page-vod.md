# Leanback 单页点播台 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把首页与点播页合并成单页点播台——开机即内容，顶栏横向切分类，功能键收右上角。

**Architecture:** `HomeActivity` 改造为双面板结构：顶栏（站点名 / 分类标签 / 工具图标 / 时钟）常驻，内容区按当前标签在「推荐面板」与「分类面板」间切换。分类面板**复用**现有点播页的 `FolderFragment` + `TypeFragment`，通过 `FolderHost` 接口解耦宿主依赖，不重写筛选、分页、目录逻辑。

**Tech Stack:** Java 17 · Leanback 1.2.0 · AndroidX ViewPager · EventBus · ViewBinding · minSdk 23 / targetSdk 28

**Spec:** `docs/superpowers/specs/2026-12-19-leanback-single-page-vod-design.md`

## Global Constraints

- 目标设备：小米电视 Android 6.0.1（API 23）/ armeabi-v7a
- 设计基准 `960×540dp`；左右边距**必须**引用 `@dimen/content_padding`，代码侧用 `Product.SCREEN_PADDING_DP` / `Product.getScreenPadding()`，禁止再写字面 `24dp` 或 `dp2px(48)`
- 焦点描边：内 `2dp @color/focus_ring`（`blue_500` #2196F3）+ 外 `1dp @color/focus_ring_outer`（#E6000000）
- 顶栏**绝对不因滚动而隐藏**
- 首页与分类面板的网格**不得使用 `R.id.recycler`**（避免 `TypeFragment.setHeader` 把首页视图当 header 隐藏）
- 所有改动只落在 `app/src/leanback/`；`app/src/mobile/` 与 `app/src/main/` 不动
- 构建验证命令：`./gradlew :app:assembleLeanbackArmeabi_v7aDebug`

## 测试说明（重要，请勿跳过）

本项目**没有单元测试基础设施**（无 `src/test`、无 JUnit 依赖），且本次改动几乎全是 Android UI 编排。
因此本计划**不采用 TDD**，每个任务的验证是：

1. **编译通过**：`./gradlew :app:assembleLeanbackArmeabi_v7aDebug`
2. **真机回归**：安装到小米电视，按任务给出的验收步骤操作

不要为这些任务编造单元测试，也不要声称「测试通过」——只报告编译结果与真机观察到的现象。

## Review Focus

以下是 spec 隐含、但任务的自然验收路径不一定会碰到的输入。每个任务实现后都要专门验一次：

1. **数据源不返回 `types`** → 标签栏与分类面板应整体隐藏，只留推荐面板，不能出现空白标签栏或崩溃
2. **`HOME` 请求失败 / 返回空列表** → 走 `progressLayout.showEmpty()`，不能停在转圈
3. **无直播源**（`LiveConfig.hasUrl()` 为假）→ 直播图标不显示，且其余图标顺序收紧、焦点不断裂
4. **无历史记录** → 「最近观看」整行不渲染，不能留一个空标题
5. **切换站点后 `mResult` 变化** → 标签栏与分类面板必须整体重建，不能残留旧站点的分类
6. **连续访问 6+ 个分类** → 因 `destroyItem` 空实现，所有访问过的 Fragment 常驻；观察内存与滑动是否劣化
7. **焦点在顶栏与内容区之间往返** → 顶栏 ↑↓ 与内容区 ↑ 的穿越不能困住用户

---

### Task 1: FolderHost 解耦

**Files:**
- Create: `app/src/leanback/java/com/fongmi/android/tv/ui/base/FolderHost.java`
- Modify: `app/src/leanback/java/com/fongmi/android/tv/ui/fragment/FolderFragment.java:45-51,70-78`
- Modify: `app/src/leanback/java/com/fongmi/android/tv/ui/activity/VodActivity.java:37`

**Interfaces:**
- Produces: `com.fongmi.android.tv.ui.base.FolderHost`，方法 `void closeFilter()`
- Produces: `VodActivity implements TypeAdapter.OnClickListener, FolderHost`

**背景**：`FolderFragment.getParent()` 现在写死 `(VodActivity) getActivity()`。强转在方法体内，
`openFolder()` 里的 `Optional.ofNullable(getParent())` 在**参数求值阶段**就抛
`ClassCastException`，`Optional` 接不住。首页复用 `FolderFragment` 前必须解耦。

- [ ] **Step 1: 新建 `FolderHost` 接口**

```java
package com.fongmi.android.tv.ui.base;

/**
 * 承载 FolderFragment 的活动宿主。
 * 分类面板既可能挂在 VodActivity，也可能挂在 HomeActivity，
 * 因此不能用具体类型强转。
 */
public interface FolderHost {

    void closeFilter();
}
```

- [ ] **Step 2: 改 `FolderFragment`，删掉 `getParent()`**

删除 `private VodActivity getParent()` 方法及其 `VodActivity` import。
把 `openFolder(...)` 里的 `Optional.ofNullable(getParent()).ifPresent(VodActivity::closeFilter);`
替换为：

```java
if (getActivity() instanceof FolderHost host) host.closeFilter();
```

`openFolder` 其余逻辑（`ft.hide` / `ft.add` / `addToBackStack`）保持不变。

- [ ] **Step 3: `VodActivity` 实现接口**

在类声明追加 `FolderHost`，并确保 `closeFilter()` 带 `@Override`：

```java
public class VodActivity extends BaseActivity implements TypeAdapter.OnClickListener, FolderHost {
```

`closeFilter()` 方法体不变。

> **`HomeActivity` 也要实现 `FolderHost`**，但它的 `closeFilter()` 依赖筛选状态，
> 放在 Task 5 Step 1b 一起做（那时才有 `mTabIndex` 与 `updateFilter()`）。
> 本任务先让 `HomeActivity` 编译通过即可，不要现在加空实现——
> 分类面板此时还没接上，空实现会掩盖问题。

- [ ] **Step 4: 编译**

Run: `./gradlew :app:assembleLeanbackArmeabi_v7aDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: 真机回归（必须做，这一步在验证解耦没有破坏原路径）**

安装后进「收藏」→ 长按/点击一个目录项进入 `VodActivity` → 钻一层目录 → 按菜单键开筛选 → 按返回退一层。
Expected: 目录钻取、筛选开关、返回都与改动前一致。

- [ ] **Step 6: Commit**

```bash
git add app/src/leanback/java/com/fongmi/android/tv/ui/base/FolderHost.java \
        app/src/leanback/java/com/fongmi/android/tv/ui/fragment/FolderFragment.java \
        app/src/leanback/java/com/fongmi/android/tv/ui/activity/VodActivity.java
git commit -m "Decouple the folder host from VodActivity

FolderFragment cast its activity straight to VodActivity, and the cast
threw before Optional could catch it. The new home screen hosts the same
fragments, so the host is now an interface."
```

---

### Task 2: 顶栏与双面板骨架

**Files:**
- Create: `app/src/leanback/res/drawable/selector_tool.xml`
- Rewrite: `app/src/leanback/res/layout/activity_home.xml`
- Modify: `app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java`

**Interfaces:**
- Consumes: `FolderHost`（Task 1）
- Produces: `ActivityHomeBinding` 字段：`toolbar` / `logo` / `site` / `tabs` / `toolSearch` / `toolLive` / `toolKeep` / `toolPush` / `toolSetting` / `clock` / `progressLayout` / `panelRecommend` / `panelCategory` / `recommend` / `pager`
- Produces: `HomeActivity.isRecommendPanel(): boolean`

**这一步只搭骨架**：顶栏完整，推荐面板先只放一个占位 `VerticalGridView`，分类面板先只放一个空 `ViewPager`。
两个面板都渲染出来但内容为空——目的是让顶栏与焦点链先能跑通，后续任务再填内容。

- [ ] **Step 1: 新增工具图标焦点态 `selector_tool.xml`**

圆形、双层描边，与既有焦点体系一致：

```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- 顶栏工具图标的焦点态：圆形双层描边，理由同 shape_vod_focused。 -->
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_focused="true">
        <layer-list>
            <item>
                <shape android:shape="oval">
                    <solid android:color="@color/surface_focused" />
                    <stroke android:width="3dp" android:color="@color/focus_ring_outer" />
                </shape>
            </item>
            <item android:bottom="1dp" android:left="1dp" android:right="1dp" android:top="1dp">
                <shape android:shape="oval">
                    <stroke android:width="2dp" android:color="@color/focus_ring" />
                </shape>
            </item>
        </layer-list>
    </item>
    <item>
        <shape android:shape="oval">
            <solid android:color="@color/surface" />
        </shape>
    </item>
</selector>
```

- [ ] **Step 2: 重写 `activity_home.xml`**

顶栏保持原有的 `paddingTop=24dp` / `paddingBottom=8dp` 与 `@dimen/content_padding` 左右内边距。
结构（id 必须完全按此命名，后续任务依赖）：

```
LinearLayoutCompat (vertical, background=@drawable/shape_home_scrim)
├ toolbar (horizontal, gravity=center_vertical, padding 同上)
│  ├ logo (48dp, marginEnd 12dp)
│  ├ site  ← CustomTitleView，layout_width=0dp weight=1，textSize 24sp
│  ├ tabs  ← HorizontalGridView，wrap_content，focusOutEnd=false，horizontalSpacing 8dp
│  ├ 弹簧 View (0dp, weight=1)
│  ├ toolSearch / toolLive / toolKeep / toolPush / toolSetting
│  │    ← 每个 40dp×40dp ImageView，marginStart 8dp，
│  │       background=@drawable/selector_tool，focusable=true，padding 10dp
│  └ clock ← MaterialTextView，textSize 24sp
├ progressLayout (ProgressLayout, match/match)
│  ├ panelRecommend (FrameLayout, match/match)
│  │  └ recommend ← VerticalGridView，id 故意不叫 recycler
│  └ panelCategory (FrameLayout, match/match, visibility=gone)
│     └ pager ← CustomViewPager (match/match)
```

要点：

- `recommend` 与 `pager` **不得**命名为 `recycler`（Global Constraints）
- `site` 保留 `CustomTitleView`，用于站点名与左右键快切换源
- `tabs` 用 `HorizontalGridView`，`android:clipChildren="false"`、`clipToPadding="false"`
- 工具图标的 `src` 先用现有图标：`@drawable/ic_home_search` / `ic_home_live` / `ic_home_keep` / `ic_home_push` / `ic_home_setting`

- [ ] **Step 3: `HomeActivity` 改造到「能编译能跑」的最小状态**

必须同时完成以下替换，否则 `ActivityHomeBinding` 字段对不上会编译失败：

1. `mBinding.title` → `mBinding.site`（`setTitle()`、`initEvent()`、`setFocus()`、`dispatchKeyEvent()` 中所有引用）
2. `mBinding.recycler` → `mBinding.recommend`（`setRecyclerView()`、`initEvent()` 的选中监听、`onBackInvoked()`、`dispatchKeyEvent()`）
3. 删除 `mFuncAdapter` / `FuncPresenter` / `setFunc()` / `onItemClick(Func)` / `Func` 相关代码与 import
4. 删除 `openVod()` 与 `R.string.home_vod_empty` 引用（提交 4bec387b6 的产物，新方案无「点播」入口）
5. 新增工具图标监听，`initEvent()` 中：

```java
mBinding.toolSearch.setOnClickListener(v -> SearchActivity.start(this));
mBinding.toolLive.setOnClickListener(v -> LiveActivity.start(this));
mBinding.toolKeep.setOnClickListener(v -> KeepActivity.start(this));
mBinding.toolPush.setOnClickListener(v -> PushActivity.start(this));
mBinding.toolSetting.setOnClickListener(v -> SettingActivity.start(this));
```

6. 新增面板切换方法（本任务先只切可见性，标签数据下一步接）：

```java
private boolean isRecommendPanel() {
    return mBinding.panelRecommend.getVisibility() == View.VISIBLE;
}

private void showRecommend(boolean show) {
    mBinding.panelRecommend.setVisibility(show ? View.VISIBLE : View.GONE);
    mBinding.panelCategory.setVisibility(show ? View.GONE : View.VISIBLE);
}
```

7. `setLogo()` / `Clock` / `DLNARendererService` / `Updater` / 四个 `@Subscribe` 方法全部保留原样

保留 `implements CustomTitleView.Listener`、`onRefresh()`、`setSite()`、`showDialog()` 不动（换源交互）。

- [ ] **Step 4: 编译**

Run: `./gradlew :app:assembleLeanbackArmeabi_v7aDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: 真机验证（重点看 Review Focus 的第 3、7 条）**

安装后：
1. 顶栏显示 Logo、站点名、时钟、5 个工具图标
2. 方向键从站点名 → 标签区 → 工具图标 → 时钟能走通，不困住
3. 站点名上按 ←/→，站点名变化（换源仍可用）
4. 点工具图标能进搜索/直播/收藏/推送/设置
5. **无直播源时**（设置里清空直播源）直播图标消失，其余图标仍然可聚焦

- [ ] **Step 6: Commit**

```bash
git add app/src/leanback/res/drawable/selector_tool.xml \
        app/src/leanback/res/layout/activity_home.xml \
        app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java
git commit -m "Rebuild the home header as navigation

The six big function keys and the Vod entry are gone; the header now
carries the site name, the category tabs and the tool icons, so the
first screen can be content instead of buttons."
```

---

### Task 3: 推荐面板

**Files:**
- Modify: `app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java`

**Interfaces:**
- Consumes: `Panel` 字段（Task 2）
- Produces: `HomeActivity.getVideo()` / `getHistory()` / `addVideo(Result)` 语义不变，但作用于 `mBinding.recommend`

**说明**：推荐面板沿用现有的 `ArrayObjectAdapter` + `CustomSelector`。
现有代码里 `mAdapter` 挂的是「历史行 + 推荐行」的混合结构，**保持不变**，
只把承载它的 View 换成 `mBinding.recommend`，并去掉功能键那一行。

- [ ] **Step 1: 去掉功能键行**

`setAdapter()` 中删除：

```java
mAdapter.add(new ListRow(mFuncAdapter = new ArrayObjectAdapter(new FuncPresenter(this))));
```

保留两行标题与后续的 `addVideo` / `addGrid` 逻辑不变。

- [ ] **Step 2: 调整 `setRecyclerView()` 的 presenter 注册**

删除 `FuncPresenter` 对应的 `selector.addPresenter(...)` 行，其余保持。
`mAdapter` 现在只有三种行：`R.string.home_history` 标题、`R.string.home_recommend` 标题、影片行。

- [ ] **Step 3: 处理「无历史」与「数据为空」**

`getHistory(boolean renew)` 现有逻辑已经会在列表为空时移除历史行，保持不变。
新增：当 `mResult.getList()` 为空时，推荐面板走空态：

```java
private void showContent() {
    mBinding.progressLayout.showContent();
    checkAction(getIntent());
    setFocus();
}
```

保持不变（首屏仍按 `VodConfig` 回调 `showContent()`，不要改成等数据到齐）。
`addVideo(Result result)` 中若 `result.getList().isEmpty()`，调用
`mBinding.progressLayout.showEmpty()`。

- [ ] **Step 4: 编译**

Run: `./gradlew :app:assembleLeanbackArmeabi_v7aDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: 真机验证（重点看 Review Focus 的第 2、4 条）**

1. 开机后第一屏看到「最近观看」行（有历史时）与「更新推荐」行
2. **无历史时**：不出现「最近观看」空标题
3. **断网或换一个坏源**：显示空态页面，不是一直转圈
4. 点影片卡片能进详情页

- [ ] **Step 6: Commit**

```bash
git add app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java
git commit -m "Fill the recommend panel with history and updates"
```

---

### Task 4: 分类面板与标签驱动

**Files:**
- Modify: `app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java`
- Modify: `app/src/leanback/res/layout/activity_home.xml`（仅当 `tabs` 需要额外属性）

**Interfaces:**
- Consumes: `FolderFragment.newInstance(String key, Class type)`、`TypeAdapter`
- Produces: `HomeActivity.onItemClick(Class item)`、`onRefresh(Class item)`（`TypeAdapter.OnClickListener`）

**设计要点（必须遵守，否则会 off-by-one）**：
`tabs` 里**只有分类**，不含「推荐」虚拟项。推荐面板由 `showRecommend(boolean)` 控制，
与 `pager` 的 position 无关。`pager` 的 `position` 就是 `mResult.getTypes()` 的下标。

- [ ] **Step 1: `HomeActivity` 实现 `TypeAdapter.OnClickListener`**

类声明追加 `TypeAdapter.OnClickListener`，并实现两个方法：

```java
@Override
public void onItemClick(Class item) {
    // 标签被点击：切到该分类面板
    showRecommend(false);
}

@Override
public void onRefresh(Class item) {
    // CustomTypeView 在「上键」触发；语义定为刷新该分类
    FolderFragment folder = getFolder(mTabs.getSelectedPosition());
    if (folder != null) folder.onRefresh();
}
```

- [ ] **Step 2: 初始化标签与 pager**

新增字段 `private TypeAdapter mTypeAdapter;` 与 `private int mTabIndex;`。

**先补一个辅助方法**（`HomeActivity` 现有代码直接用字段 `mResult`，没有 getter）：

```java
private Result getResult() {
    return mResult == null ? Result.empty() : mResult;
}
```

新增方法：

```java
private void setTabs() {
    List<Class> types = getResult().getTypes();
    mBinding.tabs.setHorizontalSpacing(ResUtil.dp2px(8));
    mBinding.tabs.setAdapter(mTypeAdapter = new TypeAdapter(this));
    mTypeAdapter.addAll(types);
    mBinding.tabs.setVisibility(types.isEmpty() ? View.GONE : View.VISIBLE);
    mBinding.tabs.addOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener() {
        @Override
        public void onChildViewHolderSelected(@NonNull RecyclerView parent, @Nullable RecyclerView.ViewHolder child, int position, int subposition) {
            if (position < 0 || position >= getResult().getTypes().size()) return;
            mTabIndex = position;
            mBinding.pager.setCurrentItem(position, false);
            showRecommend(false);
        }
    });
}
```

标签为空时：`mBinding.tabs` `GONE`，且必须 `showRecommend(true)`（否则内容区是空 pager）。

- [ ] **Step 3: pager adapter**

在 `HomeActivity` 内新增 `PageAdapter`，与 `VodActivity.PageAdapter` 同构：

```java
class PageAdapter extends FragmentStatePagerAdapter {

    public PageAdapter(@NonNull FragmentManager fm) {
        super(fm);
    }

    @NonNull
    @Override
    public Fragment getItem(int position) {
        Class type = getResult().getTypes().get(position);
        return FolderFragment.newInstance(getHome().getKey(), type);
    }

    @Override
    public int getCount() {
        return getResult().getTypes().size();
    }

    @Override
    public void destroyItem(@NonNull ViewGroup container, int position, @NonNull Object object) {
        // 与 VodActivity 一致的刻意取舍：不回收 Fragment，
        // 避免切分类时重新发起 categoryContent 请求。
    }
}
```

`setPager()`：

```java
private void setPager() {
    mBinding.pager.setAdapter(new PageAdapter(getSupportFragmentManager()));
}
```

- [ ] **Step 4: 取当前 FolderFragment 的辅助方法**

```java
private FolderFragment getFolder(int position) {
    if (getResult() == null || position < 0 || position >= getResult().getTypes().size()) return null;
    Object item = mBinding.pager.getAdapter() == null ? null
            : mBinding.pager.getAdapter().instantiateItem(mBinding.pager, position);
    return item instanceof FolderFragment folder ? folder : null;
}
```

- [ ] **Step 5: 生命周期顺序**

`initView()` 中在 `setAdapter()` 之后调用 `setTabs()` 与 `setPager()`。
`mResult` 初始为 `Result.empty()`（`getTypes()` 为空）→ 标签栏 `GONE`、`showRecommend(true)`。
`mViewModel.getResult()` 回调里 `addVideo(mResult = result)` 之后，必须**重建标签与 pager**
（站点切换或首次加载都会走这里）：

```java
mViewModel.getResult().observe(this, result -> {
    mAdapter.remove("progress");
    addVideo(mResult = result);
    Cache.clear().put(result);
    rebuildTabs();
});
```

`rebuildTabs()` 必须**保留当前分类位置**（否则切站点或改尺寸后会跳回第一个分类）：

```java
private void rebuildTabs() {
    List<Class> types = getResult().getTypes();
    if (types.isEmpty()) {
        mTabIndex = 0;
        if (mBinding.pager.getAdapter() != null) mBinding.pager.setAdapter(null);
        mBinding.tabs.setAdapter(null);
        mBinding.tabs.setVisibility(View.GONE);
        showRecommend(true);
        return;
    }
    if (mTabIndex >= types.size()) mTabIndex = 0;
    setTabs();
    setPager();
    mBinding.pager.setCurrentItem(mTabIndex, false);
    if (!isRecommendPanel()) mBinding.tabs.setSelectedPosition(mTabIndex);
}
```

**注意**：`mTabIndex` 越界时要夹回 0，否则换到分类更少的站点后会 `IndexOutOfBounds`。

- [ ] **Step 6: 编译**

Run: `./gradlew :app:assembleLeanbackArmeabi_v7aDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 7: 真机验证（重点看 Review Focus 的第 1、5 条）**

1. 顶栏出现分类标签，按 → 切到「电影」，内容区变成电影网格
2. 左右切分类：**不重新转圈**，滚动位置保留
3. 进目录 → 再进一层 → 按返回逐层退出
4. **数据源不返回 types 的场景**（换一个不含分类的源）：标签栏消失，只剩推荐面板，不崩溃
5. **切换站点**：标签栏与网格整体换成新站点的分类，无残留

- [ ] **Step 8: Commit**

```bash
git add app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java
git commit -m "Drive the category panel from the header tabs"
```

---

### Task 5: 返回键与菜单键

**Files:**
- Modify: `app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java`

**Interfaces:**
- Consumes: `isRecommendPanel()`（Task 2）、`getFolder(int)`（Task 4）
- Produces: `HomeActivity.dispatchKeyEvent(KeyEvent)` 拦截 `KEYCODE_BACK`

**背景（必须遵守）**：`CustomVerticalGridView.dispatchKeyEvent` 在 **ACTION_DOWN** 就消费
`KEYCODE_BACK`（`return moveTop && moveToTop();`）。DOWN 被消费后 Activity 不会
`startTracking()`，`onBackInvoked()` **根本不会被调用**。所以必须在
`HomeActivity.dispatchKeyEvent` 拦截——Activity 层先于 View 层收到按键。

- [ ] **Step 1: 改写 `dispatchKeyEvent`**

```java
@Override
public boolean dispatchKeyEvent(KeyEvent event) {
    if (KeyUtil.isActionDown(event) && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
        if (handleBack()) return true;
    }
    if (KeyUtil.isMenuKey(event)) {
        handleMenu();
        return true;
    }
    if (KeyUtil.isActionDown(event) && KeyUtil.isDownKey(event) && getCurrentFocus() == mBinding.site) {
        return mBinding.tabs.requestFocus();
    }
    return super.dispatchKeyEvent(event);
}

private boolean handleBack() {
    if (mPresenter.isDelete()) {
        setHistoryDelete(false);
        return true;
    }
    if (!isRecommendPanel()) {
        FolderFragment folder = getFolder(mTabIndex);
        if (folder != null && folder.canBack()) {
            folder.goBack();
            return true;
        }
        showRecommend(true);
        mBinding.site.requestFocus();
        return true;
    }
    if (mBinding.recommend.getSelectedPosition() != 0) {
        mBinding.recommend.scrollToPosition(0);
        return true;
    }
    if (PlaybackService.isRunning()) {
        moveTaskToBack(true);
        return true;
    }
    return false;   // 交给系统退出
}

private void handleMenu() {
    if (isRecommendPanel()) {
        showDialog();
        return;
    }
    updateFilter();
}
```

**滚顶条件不要加 `tabs.getVisibility()` 判断**——推荐面板滚回第一行与标签栏是否存在无关，
加上该条件会导致无分类数据源的首页无法用返回键滚顶。

- [ ] **Step 1b: 筛选开关必须同步 `Class.filter` 状态**

菜单键的分流**不能**直接 `folder.toggleFilter(!x)`。`FolderFragment.toggleFilter()`
只转发给 `TypeFragment`，不更新 `Class.filter` 字段；而 `TypeAdapter.getIcon()`
读的正是这个字段（`TypeAdapter.java:63-65`）。必须与 `VodActivity.updateFilter(Class)` 同构：

```java
private boolean isFilterVisible() {
    List<Class> types = getResult().getTypes();
    if (mTabIndex < 0 || mTabIndex >= types.size()) return false;
    return types.get(mTabIndex).getFilter();
}

private void updateFilter() {
    List<Class> types = getResult().getTypes();
    if (mTabIndex < 0 || mTabIndex >= types.size()) return;
    updateFilter(types.get(mTabIndex));
}

private void updateFilter(Class item) {
    item.setFilter(!item.getFilter());
    FolderFragment folder = getFolder(mTabIndex);
    if (folder != null) folder.toggleFilter(item.getFilter());
    if (mTypeAdapter != null) mTypeAdapter.notifyItemRangeChanged(mTabIndex, 1);
}
```

`FolderHost` 实现（Task 1 要求 `VodActivity` 与 `HomeActivity` 都实现）：

```java
@Override
public void closeFilter() {
    if (isFilterVisible()) updateFilter();
}
```

注意：`HomeActivity` 的 `closeFilter()` 也要加 `@Override`，并在类声明实现 `FolderHost`。

- [ ] **Step 2: 删掉 `onBackInvoked()` 里的旧逻辑**

`BaseActivity` 的 `OnBackPressedCallback` 仍会走 `onBackInvoked()`，
但上面的拦截已经覆盖所有分支。保留一个最小实现，避免分类面板内漏出时直接 `finish()`：

```java
@Override
protected void onBackInvoked() {
    if (!handleBack()) super.onBackInvoked();
}
```

- [ ] **Step 3: 编译**

Run: `./gradlew :app:assembleLeanbackArmeabi_v7aDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: 真机验证（这是本方案风险最高的改动，逐条走）**

1. 推荐面板第一行按返回 → 不退出
2. 推荐面板滚到第二行，按返回 → **滚回第一行**（按一次即可，不是两次）
3. 切到「电影」，按返回 → **直接回推荐面板**（不需要先滚到顶）
4. 电影面板进目录两层，按返回 → 先退一层目录 → 再按 → 回推荐面板
5. 推荐面板第一行、后台无播放，按返回 → 退出应用
6. 后台有播放时按返回 → 切后台，不退出
7. **历史删除态**：长按历史卡片进入删除态，按返回 → 退出删除态而不是退出页面
8. 分类面板按菜单键 → 筛选面板开/关；推荐面板按菜单键 → 站点弹窗

- [ ] **Step 5: Commit**

```bash
git add app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java
git commit -m "Handle back and menu per panel on the home screen

The grids consume KEYCODE_BACK on ACTION_DOWN, so onBackInvoked never
runs inside them. The activity intercepts the key first and decides by
panel: leave the folder stack, return to recommend, or exit."
```

---

### Task 6: 尺寸统一与清理

**Files:**
- Modify: `app/src/leanback/java/com/fongmi/android/tv/ui/activity/HomeActivity.java`
- Modify: `app/src/leanback/res/values/strings.xml`、`values-zh-rCN/strings.xml`、`values-zh-rTW/strings.xml`（删除 `home_vod_empty`）
- Modify: `app/src/leanback/java/com/fongmi/android/tv/bean/Func.java`（仅当确认无引用后）

**Interfaces:**
- Consumes: `RefreshEvent.Type.SIZE`、`rebuildTabs()`（Task 4）

- [ ] **Step 1: `SIZE` 事件同时重建两个面板**

`onRefreshEvent` 的 `case SIZE:` 改为：

```java
case SIZE:
    getVideo();
    getHistory(true);
    rebuildTabs();
    break;
```

这是本次顺带修掉的现存缺陷：`TypeFragment` 不监听 `SIZE`，
现版本改卡片尺寸后点播页网格不更新，必须退出重进。

- [ ] **Step 2: 删掉 `home_vod_empty` 三个语言包里的字符串**

`values/strings.xml`、`values-zh-rCN/strings.xml`、`values-zh-rTW/strings.xml`
中的 `<string name="home_vod_empty">` 全部删除（`openVod()` 已在 Task 2 移除）。

- [ ] **Step 3: 清理 `Func`**

Task 2 Step 3 已删除 `HomeActivity` 里的全部 `Func` 用法。先确认确实无残留：

Run: `grep -rn "FuncPresenter\|bean.Func\|Func.create" app/src/leanback/java`
Expected: **无输出**（若仍有输出，说明 Task 2 没删干净，先回去补）

确认无输出后依次删除：

```bash
git rm app/src/leanback/java/com/fongmi/android/tv/bean/Func.java
git rm app/src/leanback/java/com/fongmi/android/tv/ui/presenter/FuncPresenter.java
git rm app/src/leanback/res/layout/adapter_func.xml
```

`ic_home_vod` 是**位图**，在三个密度目录各一份（`drawable-hdpi` / `-xhdpi` / `-xxhdpi`，
均为 `.png`，没有 `drawable/` 下的 XML）。删掉 `Func.java` 与 `adapter_func.xml` 后
它才真正无用。删除前确认：

Run: `grep -rn "ic_home_vod" app/src/leanback/`
Expected: 无输出 → 删除三个 PNG：

```bash
git rm app/src/leanback/res/drawable-hdpi/ic_home_vod.png \
       app/src/leanback/res/drawable-xhdpi/ic_home_vod.png \
       app/src/leanback/res/drawable-xxhdpi/ic_home_vod.png
```

**字符串一个都不要删**（含 `home_vod`）。理由：三个语言包里 `home_*` 是一组，
删单个会让翻译文件不一致；且保留它们零成本。`home_vod_empty` 例外——
它由提交 4bec387b6 新增，随 `openVod()` 一起删除（Step 2）。

- [ ] **Step 4: 编译并检查无用资源告警**

Run: `./gradlew :app:assembleLeanbackArmeabi_v7aDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 5: 真机验证（重点看 Review Focus 的第 6 条）**

1. 设置 › 尺寸，四档各切一次：推荐面板与分类面板**同时**按新尺寸重建
2. Extra 档（4 列）下，推荐面板不出现「第二行标题只露一半」
3. 连续访问 6 个以上分类，再左右快速切换，观察是否卡顿
4. `adb shell dumpsys meminfo com.fongmi.android.tv.api23` 记录 PSS，
   与改动前对比（`destroyItem` 空实现导致所有访问过的分类常驻，这是已知取舍）

- [ ] **Step 6: Commit**

```bash
git add -A app/src/leanback
git commit -m "Rebuild both panels on a size change and drop the dead Vod path"
```

---

### Task 7: 整体验收

**Files:** 无代码改动

- [ ] **Step 1: 逐条走 spec 的 14 条验收标准**

对照 `docs/superpowers/specs/2026-12-19-leanback-single-page-vod-design.md`
的「验收标准」一节，逐条在真机上确认，把结果写在提交信息或 PR 描述里。
特别注意第 11 条（四档尺寸）与第 13 条（内存）。

- [ ] **Step 2: 确认 mobile 版无变化**

Run: `./gradlew :app:assembleMobileArmeabi_v7aDebug`
Expected: `BUILD SUCCESSFUL`，且 `git diff` 不包含任何 `app/src/mobile/` 或
`app/src/main/` 下的改动。

- [ ] **Step 3: 确认旧路径未回归**

1. 收藏夹 → 目录项 → `VodActivity`：可正常浏览、筛选、返回
2. 播放页 → 换源 → `VodActivity`：可正常进入
3. 推送 / 投屏 / 开机自启（`BootReceiver`）三处入口仍可用

- [ ] **Step 4: 最终提交（若第 1-3 步有修补）**

```bash
git add -A app/src/leanback
git commit -m "Fix issues found in the single-page home acceptance pass"
```