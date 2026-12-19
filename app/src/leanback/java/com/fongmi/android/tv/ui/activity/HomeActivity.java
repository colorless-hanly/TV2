package com.fongmi.android.tv.ui.activity;

import android.annotation.SuppressLint;
import android.app.SearchManager;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.splashscreen.SplashScreen;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.FocusHighlight;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.ListRow;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.leanback.widget.OnChildViewHolderSelectedListener;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Cache;
import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.ActivityHomeBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.CastEvent;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.service.DLNARendererService;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.ui.adapter.BaseDiffCallback;
import com.fongmi.android.tv.ui.adapter.TypeAdapter;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.base.FolderHost;
import com.fongmi.android.tv.ui.fragment.FolderFragment;
import com.fongmi.android.tv.ui.custom.CustomRowPresenter;
import com.fongmi.android.tv.ui.custom.CustomSelector;
import com.fongmi.android.tv.ui.custom.CustomTitleView;
import com.fongmi.android.tv.ui.dialog.SiteDialog;
import com.fongmi.android.tv.ui.presenter.HeaderPresenter;
import com.fongmi.android.tv.ui.presenter.HistoryPresenter;
import com.fongmi.android.tv.ui.presenter.ProgressPresenter;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.Clock;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.ImgUtil;
import com.fongmi.android.tv.utils.KeyUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.net.OkHttp;
import com.google.common.collect.Lists;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class HomeActivity extends BaseActivity implements CustomTitleView.Listener, VodPresenter.OnClickListener, HistoryPresenter.OnClickListener, TypeAdapter.OnClickListener, FolderHost {

    /**
     * 推荐面板 adapter 的第 0 项是「更新推荐」标题，影片行从 1 开始，
     * 所以「已在第一行」的判定值是 1 而不是 0。
     */
    private static final int FIRST_CONTENT_POSITION = 1;

    private ActivityHomeBinding mBinding;
    private ArrayObjectAdapter mHistoryAdapter;
    private ArrayObjectAdapter mAdapter;
    private HistoryPresenter mPresenter;
    private SiteViewModel mViewModel;
    private Result mResult;
    private Clock mClock;
    private TypeAdapter mTypeAdapter;
    private int mTabIndex;
    /**
     * 显式记录当前面板。不要用 panelRecommend.getVisibility() 判断：
     * ProgressLayout 在 showProgress/showEmpty 时会把子系统里的内容 View 设为 INVISIBLE，
     * 读可见性会在加载态下给出错误答案。
     */
    private boolean mShowRecommend = true;

    private Site getHome() {
        return VodConfig.get().getHome();
    }

    private Config getConfig() {
        return VodConfig.get().getConfig();
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityHomeBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        checkAction(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        mResult = Result.empty();
        mClock = Clock.create(mBinding.clock);
        mBinding.progressLayout.showProgress();
        DLNARendererService.start(this);
        Updater.create().start(this);
        setRecyclerView();
        setTabsView();
        setViewModel();
        setAdapter();
        showRecommend(true);
        rebuildTabs();
        initConfig();
        setTitle();
        setLogo();
        setTools();
    }

    @Override
    protected void initEvent() {
        mBinding.site.setListener(this);
        // 站点名紧挨在标签栏左边，左右键快切会和「向右移动焦点」抢同一个键，
        // 顶栏导航会被卡在站点名上。快切关掉，换源走确认键/菜单键弹窗。
        mBinding.site.setQuickSwitch(false);
        // 焦点回到站点名就回到推荐面板：顶栏这一段代表「首页/推荐」这一层，
        // 停在分类面板上会让用户以为自己还在某个分类里。
        mBinding.site.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) showRecommend(true);
        });
        mBinding.recommend.addOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener() {
            @Override
            public void onChildViewHolderSelected(@NonNull RecyclerView parent, @Nullable RecyclerView.ViewHolder child, int position, int subposition) {
                if (mPresenter.isDelete()) setHistoryDelete(false);
            }
        });
        mBinding.tabs.addOnChildViewHolderSelectedListener(new OnChildViewHolderSelectedListener() {
            @Override
            public void onChildViewHolderSelected(@NonNull RecyclerView parent, @Nullable RecyclerView.ViewHolder child, int position, int subposition) {
                onTabSelected(position);
            }
        });
        // 首次从站点名右移到标签栏时，Leanback 选中的是第 0 项，
        // 而选中回调只在「选中项变化」时触发——第 0 项本来就是选中项，
        // 回调不会再走一遍，光靠选中回调会漏掉这一下。
        // 也不能用 tabs.setOnFocusChangeListener：焦点落在子 item 上，
        // 父 View 自己的焦点回调不会触发。这里监听整棵树的焦点变化。
        mBinding.tabs.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (isInTabs(newFocus)) applyTabFocus(mBinding.tabs.getSelectedPosition());
        });
        mBinding.toolSearch.setOnClickListener(v -> SearchActivity.start(this));
        mBinding.toolLive.setOnClickListener(v -> LiveActivity.start(this));
        mBinding.toolKeep.setOnClickListener(v -> KeepActivity.start(this));
        mBinding.toolPush.setOnClickListener(v -> PushActivity.start(this));
        mBinding.toolSetting.setOnClickListener(v -> SettingActivity.start(this));
    }

    private boolean isRecommendPanel() {
        return mShowRecommend;
    }

    /**
     * HorizontalGridView 默认会把行高撑满父容器，在顶栏里会把 toolbar 拉成整屏。
     * VodActivity 对分类标签栏也做了同样处理（setRowHeight(WRAP_CONTENT)）。
     */
    @SuppressLint("RestrictedApi")
    private void setTabsView() {
        mBinding.tabs.setRowHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
        mBinding.tabs.setHorizontalSpacing(ResUtil.dp2px(8));
    }

    private void showRecommend(boolean show) {
        mShowRecommend = show;
        mBinding.panelRecommend.setVisibility(show ? View.VISIBLE : View.GONE);
        mBinding.panelCategory.setVisibility(show ? View.GONE : View.VISIBLE);
        // 推荐面板没有对应分类，此时不留选中标记。
        if (mTypeAdapter != null) mTypeAdapter.setCurrent(show ? -1 : mTabIndex);
        if (show) {
            // 从分类面板返回时把列表归位，否则下一次按返回会先吃掉一次「滚到顶」，
            // 用户要按两次才退出。用 setSelectedPosition 而不是 scrollToPosition：
            // 后者不保证同步更新 getSelectedPosition()，handleBack() 读的正是它。
            mBinding.recommend.scrollToPosition(0);
            if (mBinding.recommend.getAdapter() != null && mBinding.recommend.getAdapter().getItemCount() > 0) {
                mBinding.recommend.setSelectedPosition(0);
            }
        }
    }

    private Result getResult() {
        return mResult == null ? Result.empty() : mResult;
    }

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

    /**
     * 必须同步 Class.filter：FolderFragment.toggleFilter() 只转发给 TypeFragment，
     * 而 TypeAdapter 的筛选图标读的是 Class.filter。只调 toggleFilter 会让图标不刷新。
     */
    private void updateFilter(Class item) {
        item.setFilter(!item.getFilter());
        // 用 item 自己的下标，不要用 mTabIndex：调用方可能来自标签栏回调，
        // 而 mTabIndex 是「当前正在看的分类」，两者在切换途中会短暂不一致。
        int index = getResult().getTypes().indexOf(item);
        FolderFragment folder = getFolder(index);
        if (folder != null) folder.toggleFilter(item.getFilter());
        if (mTypeAdapter != null && index >= 0) mTypeAdapter.notifyItemRangeChanged(index, 1);
    }

    @Override
    public void closeFilter() {
        if (isFilterVisible()) updateFilter();
    }

    /**
     * 标签栏只装分类，不含「推荐」虚拟项——推荐面板由 showRecommend() 控制，
     * 与 pager 的 position 无关，这样 pager position 就等于 types 下标。
     */
    private void setTabs() {
        List<Class> types = getResult().getTypes();
        mTypeAdapter = new TypeAdapter(this);
        mBinding.tabs.setAdapter(mTypeAdapter);
        mTypeAdapter.addAll(types);
        // 新 adapter 从「无选中」开始，把当前分类补回去，
        // 否则换源/改尺寸重建后，选中标记会消失。
        mTypeAdapter.setCurrent(isRecommendPanel() ? -1 : mTabIndex);
        // 用 INVISIBLE 而不是 GONE：GONE 不参与测量，weight=1 失效，
        // 右侧工具图标会先靠左排，等分类回来再跳到右边。
        mBinding.tabs.setVisibility(types.isEmpty() ? View.INVISIBLE : View.VISIBLE);
    }

    /**
     * 焦点落在哪个标签，就切到哪个分类。
     * <p>
     * 这里必须区分「用户选中」和「布局自己选中」：Leanback 在标签栏拿到焦点时
     * 会自动选中第一项，adapter 重建时也会在布局阶段再触发一次。这两种都不是
     * 用户意图，跟着切面板会让首页在启动时被顶到分类面板。
     * 判据是标签栏有没有焦点——有焦点才是用户在标签之间移动。
     */
    private void onTabSelected(int position) {
        if (isInTabs(getCurrentFocus())) applyTabFocus(position);
    }

    /**
     * 焦点落在标签栏上时，真正持有焦点的是某个标签子 View，
     * 不是 HorizontalGridView 自己，所以 hasFocus() 会给出 false。
     */
    private boolean isInTabs(View focus) {
        for (View v = focus; v != null; v = v.getParent() instanceof View parent ? parent : null) {
            if (v == mBinding.tabs) return true;
        }
        return false;
    }

    private void applyTabFocus(int position) {
        List<Class> types = getResult().getTypes();
        if (position < 0 || position >= types.size()) return;
        mTabIndex = position;
        mBinding.pager.setCurrentItem(position, false);
        showRecommend(false);
    }

    private void setPager() {
        mBinding.pager.setAdapter(new PageAdapter(getSupportFragmentManager()));
    }

    /**
     * 站点切换或首次加载后重建标签与 pager，并保留当前分类位置。
     * mTabIndex 越界时必须夹回 0，否则换到分类更少的站点会 IndexOutOfBounds。
     */
    private void rebuildTabs() {
        List<Class> types = getResult().getTypes();
        if (types.isEmpty()) {
            mTabIndex = 0;
            mBinding.pager.setAdapter(null);
            mBinding.tabs.setAdapter(null);
            // INVISIBLE 而不是 GONE：分类还没回来时它也要占住 weight=1 的空间，
            // 否则右侧工具图标会先贴左排，等数据到了再整体跳到右边。
            mBinding.tabs.setVisibility(View.INVISIBLE);
            showRecommend(true);
            return;
        }
        if (mTabIndex >= types.size()) mTabIndex = 0;
        boolean wasRecommend = isRecommendPanel();
        setTabs();
        setPager();
        mBinding.pager.setCurrentItem(mTabIndex, false);
        // 不主动 setSelectedPosition：那会触发 onTabSelected，把首页从推荐面板
        // 顶到分类面板。标签栏保持未选中，用户按键时由 Leanback 自己选中。
        if (wasRecommend) showRecommend(true);
    }

    /**
     * 取当前分类的 FolderFragment。不要用 instantiateItem：那会顺手创建
     * 一个尚未存在的 Fragment，提前触发一次 categoryContent 请求。
     * 只在该位置已经有实例时返回，没有就让调用方跳过。
     */
    private FolderFragment getFolder(int position) {
        List<Class> types = getResult().getTypes();
        if (position < 0 || position >= types.size()) return null;
        Object item = mBinding.pager.getAdapter() == null ? null : mBinding.pager.getAdapter().instantiateItem(mBinding.pager, position);
        return item instanceof FolderFragment folder ? folder : null;
    }

    @Override
    public void onItemClick(Class item) {
        // 确认键表示「我要这个分类」；已经在看的那个分类再按确认，就是开关筛选。
        // 与 VodActivity 一致：那里同一个回调用 onItemClick 来切换筛选。
        int index = getResult().getTypes().indexOf(item);
        if (index < 0) return;
        if (!isRecommendPanel() && index == mTabIndex) {
            updateFilter(item);
            return;
        }
        mTabIndex = index;
        mBinding.pager.setCurrentItem(mTabIndex, false);
        showRecommend(false);
    }

    @Override
    public void onRefresh(Class item) {
        // CustomTypeView 在「上键」触发；语义定为刷新该分类
        FolderFragment folder = getFolder(mTabIndex);
        if (folder != null) folder.onRefresh();
    }

    private void checkAction(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            VideoActivity.push(this, intent.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            PermissionUtil.requestFile(this, allGranted -> checkType(intent));
        } else if (Intent.ACTION_SEARCH.equals(intent.getAction())) {
            String keyword = intent.getStringExtra(SearchManager.QUERY);
            if (!TextUtils.isEmpty(keyword)) SearchActivity.start(this, keyword);
        }
    }

    private void checkType(Intent intent) {
        if ("text/plain".equals(intent.getType()) || UrlUtil.path(intent.getData()).endsWith(".m3u")) {
            loadLive("file:/" + FileChooser.getPathFromUri(intent.getData()));
        } else {
            VideoActivity.push(this, intent.getData().toString());
        }
    }

    @SuppressLint("RestrictedApi")
    private void setRecyclerView() {
        CustomSelector selector = new CustomSelector();
        selector.addPresenter(Integer.class, new HeaderPresenter());
        selector.addPresenter(String.class, new ProgressPresenter());
        selector.addPresenter(Vod.class, new VodPresenter(this, Style.list()));
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16), VodPresenter.class);
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16, FocusHighlight.ZOOM_FACTOR_SMALL, HorizontalGridView.FOCUS_SCROLL_ALIGNED), HistoryPresenter.class);
        mBinding.recommend.setAdapter(new ItemBridgeAdapter(mAdapter = new ArrayObjectAdapter(selector)));
        mBinding.recommend.setVerticalSpacing(ResUtil.dp2px(16));
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.getResult().observe(this, result -> {
            mAdapter.remove("progress");
            addVideo(mResult = result);
            Cache.clear().put(result);
            rebuildTabs();
        });
    }

    private void setAdapter() {
        mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
        mAdapter.add(R.string.home_recommend);
    }

    private void setTitle() {
        List<String> items = Arrays.asList(getHome().getName(), getConfig().getName(), getString(R.string.app_name));
        Optional<String> optional = items.stream().filter(s -> !TextUtils.isEmpty(s)).findFirst();
        optional.ifPresent(s -> mBinding.site.setText(s));
    }

    private void initConfig() {
        VodConfig.get().init().load(getCallback());
        LiveConfig.get().init().load();
        WallConfig.get().init();
    }

    private Callback getCallback() {
        return new Callback() {
            @Override
            public void success() {
                showContent();
            }

            @Override
            public void error(String msg) {
                Notify.show(msg);
                showContent();
            }
        };
    }

    private void showContent() {
        mBinding.progressLayout.showContent();
        checkAction(getIntent());
        setFocus();
    }

    private void loadLive(String url) {
        LiveConfig.load(Config.find(url, 1), new Callback() {
            @Override
            public void success() {
                LiveActivity.start(getActivity());
            }
        });
    }

    private void setFocus() {
        mBinding.site.setSelected(true);
        App.post(() -> mBinding.site.setFocusable(true), 500);
        if (!mBinding.site.hasFocus()) mBinding.recommend.requestFocus();
    }

    private void getVideo() {
        mResult = Result.empty();
        int index = getRecommendIndex();
        boolean gone = mAdapter.indexOf("progress") == -1;
        boolean hasItem = gone && mAdapter.size() > index;
        if (hasItem) mAdapter.removeItems(index, mAdapter.size() - index);
        if (gone) mAdapter.add("progress");
        mViewModel.homeContent();
    }

    private void addVideo(Result result) {
        // 首页数据为空（源挂了或返回空列表）：走空态，不要停在转圈。
        if (result.getList().isEmpty()) {
            mBinding.progressLayout.showEmpty();
            return;
        }
        Style style = result.getStyle(getHome().getStyle());
        if (style.isList()) mAdapter.addAll(mAdapter.size(), result.getList());
        else addGrid(result.getList(), style);
    }

    private void addGrid(List<Vod> items, Style style) {
        List<ListRow> rows = new ArrayList<>();
        VodPresenter presenter = new VodPresenter(this, style);
        for (List<Vod> part : Lists.partition(items, Product.getColumn(style))) {
            ArrayObjectAdapter adapter = new ArrayObjectAdapter(presenter);
            adapter.addAll(0, part);
            rows.add(new ListRow(adapter));
        }
        mAdapter.addAll(mAdapter.size(), rows);
    }

    /**
     * 直播图标的显隐依赖 LiveConfig 异步加载的结果，
     * 不能只在 initView() 判断一次。
     */
    private void setTools() {
        mBinding.toolLive.setVisibility(LiveConfig.hasUrl() ? View.VISIBLE : View.GONE);
    }

    private void getHistory() {
        getHistory(false);
    }

    /**
     * 历史区是「标题 + 影片行」成对出现的两行。
     * 无历史时两行都不渲染，不能留一个空标题（验收标准里明确要求）。
     */
    private void getHistory(boolean renew) {
        List<History> items = History.get();
        if (renew) mHistoryAdapter = new ArrayObjectAdapter(mPresenter = new HistoryPresenter(this));
        mHistoryAdapter.setItems(items, new BaseDiffCallback<History>());
        boolean exist = hasHistorySection();
        if (items.isEmpty()) {
            if (exist) mAdapter.removeItems(0, 2);
            return;
        }
        if (exist) return;
        mAdapter.add(0, R.string.home_history);
        mAdapter.add(1, new ListRow(mHistoryAdapter));
    }

    private boolean hasHistorySection() {
        return mAdapter.size() > 0 && Integer.valueOf(R.string.home_history).equals(mAdapter.get(0));
    }

    private void setHistoryDelete(boolean delete) {
        mPresenter.setDelete(delete);
        mHistoryAdapter.notifyArrayItemRangeChanged(0, mHistoryAdapter.size());
    }

    private void clearHistory() {
        if (hasHistorySection()) mAdapter.removeItems(0, 2);
        History.delete(VodConfig.getCid());
        mPresenter.setDelete(false);
        mHistoryAdapter.clear();
    }

    private int getRecommendIndex() {
        return mAdapter.indexOf(R.string.home_recommend) + 1;
    }

    private void setLogo() {
        ImgUtil.logo(mBinding.logo);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onConfigEvent(ConfigEvent event) {
        switch (event.type()) {
            case VOD:
                RefreshEvent.history();
                RefreshEvent.home();
                setLogo();
                break;
            case COMMON:
                setTools();
                break;
            case BOOT:
                LiveActivity.start(this);
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onRefreshEvent(RefreshEvent event) {
        switch (event.getType()) {
            case HOME:
                getVideo();
                setTitle();
                break;
            case HISTORY:
                getHistory();
                break;
            case SIZE:
                // 分类面板也必须重建：它的卡片尺寸同样来自 Product.getSpec()，
                // 而 TypeFragment 自己不监听 SIZE（现版本改尺寸后点播页网格不更新）。
                //
                // 注意顺序：getVideo() 会先把 mResult 置空再异步请求，
                // 紧跟其后的 rebuildTabs() 会读到空 types，把内容区清空。
                // 所以这里只重建布局，数据刷新交给 getVideo() 的回调
                // （observe 里已经调了 rebuildTabs()）。
                getHistory(true);
                rebuildTabs();
                getVideo();
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onServerEvent(ServerEvent event) {
        switch (event.type()) {
            case SEARCH:
                SearchActivity.start(this, event.text());
                break;
            case PUSH:
                VideoActivity.push(this, event.text());
                break;
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCastEvent(CastEvent event) {
        if (VodConfig.get().getConfig().equals(event.config())) {
            VideoActivity.cast(this, event.history().save(VodConfig.getCid()));
        } else {
            VodConfig.load(event.config(), getCallback(event));
        }
    }

    private Callback getCallback(CastEvent event) {
        return new Callback() {
            @Override
            public void success() {
                onCastEvent(event);
            }

            @Override
            public void error(String msg) {
                Notify.show(msg);
            }
        };
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) mViewModel.action(getHome().getKey(), item.getAction());
        else if (getHome().isIndex()) CollectActivity.start(this, item.getName());
        else VideoActivity.start(this, getHome().getKey(), item.getId(), item.getName(), item.getPic());
    }

    @Override
    public boolean onLongClick(Vod item) {
        if (item.isAction()) return false;
        CollectActivity.start(this, item.getName());
        return true;
    }

    @Override
    public void onItemClick(History item) {
        VideoActivity.start(this, item.getSiteKey(), item.getVodId(), item.getVodName(), item.getVodPic());
    }

    @Override
    public void onItemDelete(History item) {
        mHistoryAdapter.remove(item.delete());
        if (mHistoryAdapter.size() > 0) return;
        if (hasHistorySection()) mAdapter.removeItems(0, 2);
        mPresenter.setDelete(false);
    }

    @Override
    public boolean onLongClick() {
        if (mPresenter.isDelete()) clearHistory();
        else setHistoryDelete(true);
        return true;
    }

    @Override
    public void showDialog() {
        SiteDialog.create(this).show();
    }

    @Override
    public void onRefresh() {
        getVideo();
    }

    @Override
    public void setSite(Site item) {
        VodConfig.get().setHome(item);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // CustomVerticalGridView 在 ACTION_DOWN 就消费 KEYCODE_BACK，一旦让它先拿到，
        // Activity 不会 startTracking，onBackInvoked 根本不会被调用。
        // 所以必须在 Activity 层拦下来，按当前面板决定行为。
        if (KeyUtil.isActionDown(event) && event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (handleBack()) return true;
        }
        if (KeyUtil.isMenuKey(event)) {
            handleMenu();
            return true;
        }
        if (KeyUtil.isActionDown(event) && KeyUtil.isDownKey(event)) {
            if (getCurrentFocus() == mBinding.site) {
                if (isRecommendPanel()) return mBinding.recommend.getChildAt(0) != null && mBinding.recommend.getChildAt(0).requestFocus();
                return mBinding.tabs.getVisibility() == View.VISIBLE && mBinding.tabs.requestFocus();
            }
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
        if (mBinding.recommend.getSelectedPosition() > FIRST_CONTENT_POSITION) {
            // scrollToPosition 只滚视图、不改 selectedPosition，handleBack 读的正是后者。
            // 用 setSelectedPosition 才能真正把「已到第一行」这个状态落地，
            // 否则用户要按两次返回才退出。
            mBinding.recommend.setSelectedPosition(FIRST_CONTENT_POSITION);
            return true;
        }
        if (PlaybackService.isRunning()) {
            moveTaskToBack(true);
            return true;
        }
        return false;
    }

    private void handleMenu() {
        if (isRecommendPanel()) {
            showDialog();
            return;
        }
        updateFilter();
    }

    @Override
    protected void onResume() {
        super.onResume();
        mClock.start();
    }

    @Override
    protected void onPause() {
        super.onPause();
        mClock.stop();
    }

    @Override
    protected void onBackInvoked() {
        // dispatchKeyEvent 已经处理了绝大多数情况；这里只是兜底，
        // 避免分类面板内漏出的返回直接把页面 finish 掉。
        if (!handleBack()) super.onBackInvoked();
    }

    @Override
    protected void onDestroy() {
        DLNARendererService.stop(this);
        LiveConfig.get().clear();
        VodConfig.get().clear();
        AppDatabase.backup();
        OkHttp.get().clear();
        Source.get().exit();
        Server.get().stop();
        super.onDestroy();
    }

    class PageAdapter extends FragmentStatePagerAdapter {

        public PageAdapter(@NonNull FragmentManager fm) {
            super(fm);
        }

        @NonNull
        @Override
        public Fragment getItem(int position) {
            Class type = getResult().getTypes().get(position);
            // 首页顶栏常驻，分类网格不能再把自己当顶栏隐藏。
            return FolderFragment.newInstance(getHome().getKey(), type, false);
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
}