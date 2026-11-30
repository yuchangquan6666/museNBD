package com.fongmi.android.tv.api.config;

import android.text.TextUtils;
import android.util.Log;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.loader.BaseLoader;
import com.fongmi.android.tv.api.node.NodeRuntime;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Depot;
import com.fongmi.android.tv.bean.Parse;
import com.fongmi.android.tv.bean.Rule;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.exception.SpiderLoadException;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.bean.Doh;
import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;
import com.github.catvod.runtime.NodeRuntimeApi;
import com.github.catvod.utils.Decoder;
import com.github.catvod.utils.Json;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

public class VodConfig extends BaseConfig {

    private static final String TAG = VodConfig.class.getSimpleName();

    private Site home;
    private String wall;
    private Parse parse;
    private String spiderSkipNotice;
    private List<Doh> doh;
    private List<Rule> rules;
    private List<Site> sites;
    private List<String> ads;
    private List<String> flags;
    private List<Parse> parses;

    public static VodConfig get() {
        return Loader.INSTANCE;
    }

    public static int getCid() {
        return get().getConfig().getId();
    }

    public static String getUrl() {
        return get().getConfig().getUrl();
    }

    public static String getDesc() {
        return get().getConfig().getDesc();
    }

    public static int getHomeIndex() {
        return get().getSites().indexOf(get().getHome());
    }

    public static boolean hasParse() {
        return !get().getParses().isEmpty();
    }

    public static void load(Config config, Callback callback) {
        load(config, callback, null);
    }

    // source：reselect／sync／keep／receive 等调用方自报的来源；不传即沿用上次的设定值
    public static void load(Config config, Callback callback, String source) {
        VodConfig vod = get().clear().config(config);
        if (source != null) vod.loadSource(source);
        vod.load(callback);
        Log.d(TAG, "muse_cfg_load static source=" + vod.loadSource + " url=" + urlSummary(config == null ? null : config.getUrl()) + " taskId=" + vod.currentTaskId());
    }

    public VodConfig init() {
        VodConfig result = config(Config.vod());
        // 行在不在用 id 判：查不到行时 vod() 返回 create(0) 临时对象（id 为 0，未入库）
        Log.d(TAG, "muse_cfg_vod init rowFound=" + (getConfig().getId() != 0) + " urlEmpty=" + TextUtils.isEmpty(getConfig().getUrl()));
        return result;
    }

    // 协变覆写：BaseConfig.loadSource 返回 BaseConfig（包内可见类），在 ui 包里链式调用会报
    // "defined in an inaccessible class"；VodConfig 版返回自身，链式类型保持 VodConfig 才可编译
    @Override
    public VodConfig loadSource(String source) {
        super.loadSource(source);
        return this;
    }

    public VodConfig config(Config config) {
        this.config = config;
        return this;
    }

    public VodConfig clear() {
        return clear(false);
    }

    public void destroy() {
        clear(true);
    }

    private VodConfig clear(boolean exiting) {
        ads = null;
        doh = null;
        wall = null;
        parse = null;
        spiderSkipNotice = null;
        flags = null;
        rules = null;
        parses = null;
        if (exiting) BaseLoader.get().destroy();
        else BaseLoader.get().clear();
        RuleConfig.get().invalidate();
        return this;
    }

    @Override
    protected String getTag() {
        return TAG;
    }

    @Override
    protected Config defaultConfig() {
        return Config.vod();
    }

    @Override
    protected void cancelLoad() {
        NodeRuntime.get().cancelLoad();
    }

    @Override
    protected void postEvent() {
        super.postEvent();
        ConfigEvent.vod();
    }

    @Override
    protected void load(Config config) throws Throwable {
        // null 态守卫：空地址不再流到 Decoder.load 里抛无文案 NPE（此前静默，只剩 logcat 能看到）
        if (config == null || TextUtils.isEmpty(config.getUrl())) throw new Exception("配置地址为空，未选择配置文件，请先选择配置文件");
        boolean node = NodeRuntime.isConfig(config.getUrl());
        NodeRuntime runtime = NodeRuntime.get();
        if (!node) runtime.clear();
        NodeRuntimeApi.LoadedConfig loaded = null;
        try {
            if (node) loaded = runtime.loadConfig(config.getUrl());
            String json = node ? loaded.json() : Decoder.getJson(UrlUtil.convert(config.getUrl()), TAG);
            runtime.prune(loaded, Config.getAll(VOD).stream().map(Config::getUrl).toList(), config.getUrl());
            checkJson(config, Json.parse(json).getAsJsonObject(), loaded);
        } catch (Throwable e) {
            if (node) runtime.fail(loaded);
            throw e;
        }
    }

    @Override
    protected boolean isLoaded() {
        return !getSites().isEmpty();
    }

    private void checkJson(Config config, JsonObject object, NodeRuntimeApi.LoadedConfig loaded) throws Throwable {
        if (object.has("msg")) throw new Exception(object.get("msg").getAsString());
        if (object.has("urls")) {
            List<Depot> items = Depot.arrayFrom(object.getAsJsonArray("urls").toString());
            if (items.isEmpty()) throw new Exception("Depot urls is empty");
            if (loaded != null) NodeRuntime.get().accept(loaded);
            parseDepot(config, items);
            return;
        }
        parseConfig(config, object);
        if (loaded != null) NodeRuntime.get().accept(loaded);
    }

    private void parseDepot(Config config, List<Depot> items) throws Throwable {
        List<Config> configs = new ArrayList<>();
        for (Depot item : items) configs.add(Config.find(item, VOD));
        load(this.config = configs.get(0));
        Config.delete(config.getUrl());
    }

    private void parseConfig(Config config, JsonObject object) throws Throwable {
        initList(object);
        // P3 顺序：点播先落袋，直播后跑；P2 容错：直播段失败只跳过直播，
        // 不拖垮点播（主控裁决 2026-11-29：改变“配置加载失败即整体失败”的旧语义）
        initSite(config, object);
        initWall(config, object);
        try {
            initLive(config, object);
        } catch (Exception e) {
            // B1：超时先判——isCanceled 内部即“取消且非超时”才真（与 BaseConfig.isCanceled
            // 的 canceled && !timedOut 同谓词），SocketTimeoutException 走隔离分支不重抛
            // B2：catch 由 Throwable 收窄为 Exception，Error 不再被当成直播段失败吞掉
            if (isCanceled(e)) throw e;
            LiveConfig.get().getLives().clear();
            // B6：诊断行区分异常来源——spider 加载失败与其它失败（lives 解析等）各记一行，
            // 不再共用同一行文案掩盖来源
            if (isSpiderFailure(e)) Log.w(TAG, "muse_cfg_live_skip spider failed, live section skipped: " + e.getMessage());
            else Log.w(TAG, "muse_cfg_live_skip non-spider error, live section skipped: " + e.getMessage());
        }
        initParse(config, object);
        config.setLogo(Json.safeString(object, "logo"));
        config.setAssrt(Json.safeString(object, "assrt"));
        config.setNotice(Json.safeString(object, "notice"));
        config.setDanmaku(Json.safeString(object, "danmaku"));
        // P4 可见警告：点播 spider 跳过时，把警告并入 notice——completeLoad 的
        // Notify.show(notice) 会把它当成功 toast 打出来，用户看得见；不另起 toast 路径
        if (spiderSkipNotice != null) {
            String notice = config.getNotice();
            config.setNotice(spiderSkipNotice + (TextUtils.isEmpty(notice) ? "" : "\n" + notice));
            spiderSkipNotice = null;
        }
    }

    // spider 加载失败的判定：链上任一异常是 SpiderLoadException（initDex 失败），
    // 或任一异常文案带 loadJar 的 muse_jar_load 标记（http 下载分支的包装异常）
    private static boolean isSpiderFailure(Throwable e) {
        for (Throwable current = e; current != null; current = current.getCause()) {
            if (current instanceof SpiderLoadException) return true;
            String msg = current.getMessage();
            if (msg != null && msg.contains("muse_jar_load")) return true;
        }
        return false;
    }

    private void initList(JsonObject object) {
        setHeaders(Header.arrayFrom(fetchArray(object, "headers")));
        setProxy(Proxy.arrayFrom(fetchArray(object, "proxy")));
        setRules(Rule.arrayFrom(fetchArray(object, "rules")));
        setDoh(Doh.arrayFrom(fetchArray(object, "doh")));
        setFlags(Json.safeListString(object, "flags"));
        setHosts(Json.safeListString(object, "hosts"));
        setAds(Json.safeListString(object, "ads"));
    }

    private void initLive(Config config, JsonObject object) {
        if (Json.isEmpty(object, "lives")) return;
        Config temp = Config.find(config, LIVE).save();
        boolean sync = LiveConfig.get().needSync(config.getUrl());
        if (sync) LiveConfig.get().config(temp.update()).parse(object);
    }

    private void initWall(Config config, JsonObject object) {
        if (Json.isEmpty(object, "wallpaper")) return;
        this.wall = Json.safeString(object, "wallpaper");
        Config temp = Config.find(wall, config.getName(), WALL).save();
        boolean sync = WallConfig.get().needSync(wall);
        if (sync) WallConfig.get().config(temp.update());
    }

    private void initSite(Config config, JsonObject object) throws Throwable {
        String spider = Json.safeString(object, "spider");
        // P4：只包 parseJar 这一处，不包整个 initSite——站表解析错是另一类失败，仍应抛错；
        // setSites／setHome 语义一字未动
        try {
            BaseLoader.get().parseJar(spider, true);
        } catch (Exception e) {
            // B1／B2 与 P2 同口径：超时按普通失败隔离（isCanceled 内部已把超时排除在取消之外），
            // 真中断重抛；Error 不进 catch，不被吞掉
            if (isCanceled(e)) throw e;
            Log.w(TAG, "muse_cfg_vod_spider_skip spider=" + spider + " err=" + e.getMessage());
            spiderSkipNotice = "【点播】spider 加载失败已跳过，spider 地址不对：" + spider;
        }
        setSites(Json.safeListElement(object, "sites").stream().map(e -> Site.objectFrom(e, spider)).distinct().collect(Collectors.toCollection(ArrayList::new)));
        Map<String, Site> items = Site.findAll().stream().collect(Collectors.toMap(Site::getKey, Function.identity()));
        getSites().forEach(site -> site.sync(items.get(site.getKey())));
        setHome(config, getSites().isEmpty() ? new Site() : getSites().stream().filter(item -> item.getKey().equals(config.getHome())).findFirst().orElse(getSites().get(0)), false);
    }

    private void initParse(Config config, JsonObject object) {
        setParses(Json.safeListElement(object, "parses").stream().map(Parse::objectFrom).distinct().collect(Collectors.toCollection(ArrayList::new)));
        setParse(config, getParses().isEmpty() ? new Parse() : getParses().stream().filter(item -> item.getName().equals(config.getParse())).findFirst().orElse(getParses().get(0)), false);
    }

    public List<Site> getSites() {
        return sites == null ? Collections.emptyList() : sites;
    }

    private void setSites(List<Site> sites) {
        this.sites = sites;
    }

    public List<Parse> getParses() {
        return parses == null ? Collections.emptyList() : parses;
    }

    private void setParses(List<Parse> parses) {
        if (!parses.isEmpty()) parses.add(0, Parse.god());
        this.parses = parses;
    }

    public List<Doh> getDoh() {
        List<Doh> items = Doh.get(App.get());
        if (doh == null) return items;
        items.removeAll(doh);
        items.addAll(doh);
        return items;
    }

    private void setDoh(List<Doh> doh) {
        this.doh = doh;
    }

    public List<Rule> getRules() {
        return rules == null ? Collections.emptyList() : rules;
    }

    private void setRules(List<Rule> rules) {
        this.rules = rules;
        RuleConfig.get().invalidate();
    }

    public List<Parse> getParses(int type) {
        return getParses().stream().filter(item -> item.getType() == type).toList();
    }

    public List<Parse> getParses(int type, String flag) {
        List<Parse> items = getParses(type);
        List<Parse> filter = items.stream().filter(item -> item.getExt().getFlag().contains(flag)).toList();
        return filter.isEmpty() ? items : filter;
    }

    public List<String> getFlags() {
        return flags == null ? Collections.emptyList() : flags;
    }

    private void setFlags(List<String> flags) {
        this.flags = flags;
    }

    public List<String> getAds() {
        return ads == null ? Collections.emptyList() : ads;
    }

    private void setAds(List<String> ads) {
        this.ads = ads;
        RuleConfig.get().invalidate();
    }

    public Parse getParse() {
        return parse == null ? new Parse() : parse;
    }

    public void setParse(Parse parse) {
        setParse(getConfig(), parse, true);
    }

    public Site getHome() {
        return home == null ? new Site() : home;
    }

    public void setHome(Site site) {
        setHome(getConfig(), site, true);
        RefreshEvent.home();
    }

    public String getWall() {
        return TextUtils.isEmpty(wall) ? "" : wall;
    }

    public Parse getParse(String name) {
        return getParses().stream().filter(item -> item.getName().equals(name)).findFirst().orElse(new Parse());
    }

    public Site getSite(String key) {
        return getSites().stream().filter(item -> item.getKey().equals(key)).findFirst().orElse(new Site());
    }

    private void setParse(Config config, Parse parse, boolean save) {
        this.parse = parse;
        this.parse.setSelected(true);
        config.setParse(parse.getName());
        getParses().forEach(item -> item.setSelected(parse));
        if (save) config.save();
    }

    private void setHome(Config config, Site site, boolean save) {
        home = site;
        home.setSelected(true);
        config.setHome(home.getKey());
        if (save) config.save();
        getSites().forEach(item -> item.setSelected(home));
    }

    private static class Loader {
        static volatile VodConfig INSTANCE = new VodConfig();
    }
}
