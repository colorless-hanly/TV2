package com.fongmi.android.tv.api.loader;

import android.os.Build;

import com.fongmi.android.tv.App;
import com.fongmi.chaquo.Loader;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderNull;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PyLoader {

    private final ConcurrentHashMap<String, Spider> spiders;
    private volatile String recent;
    private Loader loader;
    private boolean unavailable;

    public PyLoader() {
        spiders = new ConcurrentHashMap<>();
    }

    /**
     * Python 引擎（Chaquopy）要求 API 24+，在更低版本上首次使用时才判定不可用，
     * 避免拖慢启动，也避免影响其它类型的源。
     */
    private Loader loader() {
        if (unavailable) return null;
        if (loader == null) loader = new Loader();
        return loader;
    }

    public void clear() {
        spiders.values().forEach(Spider::destroy);
        spiders.clear();
        recent = null;
    }

    public void setRecent(String recent) {
        this.recent = recent;
    }

    public Spider getSpider(String key, String api, String ext) {
        if (unavailable || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return new SpiderNull();
        return spiders.computeIfAbsent(key, k -> {
            try {
                Loader loader = loader();
                if (loader == null) return new SpiderNull();
                Spider spider = loader.spider(api);
                spider.siteKey = key;
                spider.init(App.get(), ext);
                return spider;
            } catch (Throwable e) {
                // Python 引擎在 API 23 上无法启动，标记为不可用，后续请求直接降级。
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) unavailable = true;
                e.printStackTrace();
                return new SpiderNull();
            }
        });
    }

    public Object[] proxy(Map<String, String> params) throws Exception {
        if (recent == null) return null;
        Spider spider = spiders.get(recent);
        return spider != null ? spider.proxy(params) : null;
    }
}