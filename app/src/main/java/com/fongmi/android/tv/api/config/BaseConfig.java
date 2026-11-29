package com.fongmi.android.tv.api.config;

import android.text.TextUtils;
import android.util.Log;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.event.ConfigEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.UrlUtil;
import com.github.catvod.bean.Header;
import com.github.catvod.bean.Proxy;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Crypto;
import com.github.catvod.utils.Json;
import com.github.catvod.utils.Task;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InterruptedIOException;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

abstract class BaseConfig {

    public static final int VOD = 0;
    public static final int LIVE = 1;
    public static final int WALL = 2;

    private final AtomicInteger taskId = new AtomicInteger(0);
    private final Object loadLock = new Object();

    protected boolean sync;
    protected volatile Config config;
    private volatile Future<?> future;

    // 本次加载的来源（reselect／guard:xxx／initConfig／sync／keep／receive），只作诊断日志用；
    // 调用方在提交前通过 loadSource() 设定，不设定即 unknown
    protected volatile String loadSource = "unknown";

    public BaseConfig loadSource(String source) {
        if (!TextUtils.isEmpty(source)) loadSource = source;
        return this;
    }

    int currentTaskId() {
        return taskId.get();
    }

    // 日志用 URL 摘要：只记文件名尾段＋md5 前 8 位，不记全路径
    static String urlSummary(String url) {
        if (TextUtils.isEmpty(url)) return "empty";
        String stripped = url.contains("://") ? url.substring(url.indexOf("://") + 3) : url;
        int slash = stripped.lastIndexOf('/');
        String tail = slash >= 0 && slash + 1 < stripped.length() ? stripped.substring(slash + 1) : stripped;
        if (tail.length() > 48) tail = tail.substring(tail.length() - 48);
        String md5 = Crypto.md5(url);
        return tail + "#" + (md5.length() >= 8 ? md5.substring(0, 8) : md5);
    }

    protected abstract String getTag();

    protected abstract Config defaultConfig();

    protected abstract void load(Config config) throws Throwable;

    protected abstract boolean isLoaded();

    protected void cancelLoad() {
    }

    public synchronized void ensureLoaded() {
        try {
            if (isLoaded()) return;
            if (config == null) config = defaultConfig();
            Server.get().start();
            load(config);
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    protected void postEvent() {
        ConfigEvent.common();
    }

    public boolean needSync(String url) {
        Config selected = getConfig();
        return sync || selected.isEmpty() || url.equals(selected.getUrl());
    }

    public Config getConfig() {
        return config == null ? defaultConfig() : config;
    }

    protected void setHeaders(List<Header> headers) {
        OkHttp.responseInterceptor().addAll(headers);
    }

    protected void setProxy(List<Proxy> proxy) {
        OkHttp.selector().addAll(proxy);
    }

    protected void setHosts(List<String> hosts) {
        OkHttp.dns().addAll(hosts);
    }

    public void load(Callback callback) {
        synchronized (loadLock) {
            int id = taskId.incrementAndGet();
            if (future != null && !future.isDone()) {
                cancelLoad();
                future.cancel(true);
            }
            // 钉死竞态：先把字段抄到局部变量再提交，任务执行时不再读 this.config；
            // 否则提交与执行之间任何一路 init() 都会改写字段，让任务加载成另一条配置
            Config snapshot = config;
            future = Task.submit(() -> loadConfig(id, snapshot, callback));
        }
        callback.start();
    }

    public void cancel() {
        synchronized (loadLock) {
            taskId.incrementAndGet();
            cancelLoad();
            OkHttp.cancel(getTag());
            if (future != null && !future.isDone()) future.cancel(true);
        }
    }

    protected void loadConfig(int id, Config config, Callback callback) {
        Log.d(getTag(), "muse_cfg_load taskId=" + id + " source=" + loadSource + " url=" + urlSummary(config == null ? null : config.getUrl()));
        try {
            Server.get().start();
            OkHttp.cancel(getTag());
            load(config);
            if (taskId.get() != id) return;
            completeLoad(id, config, callback);
        } catch (Throwable e) {
            if (isCanceled(e)) return;
            e.printStackTrace();
            if (taskId.get() != id) return;
            // 空 url 也不再回空 msg：空 msg 会让 ConfigGuard／HomeActivity 的 toast 被抑制，
            // 失败在用户侧彻底静默（只剩 logcat 能看到）
            String msg = Notify.getError(R.string.error_config_get, e);
            // 报错指明边：前缀加在整条最前面，原 toast 文案一字不动；config 为 null 或 type 未知时不加前缀
            if (config != null) {
                String prefix = switch (config.getType()) {
                    case 0 -> "【点播】";
                    case 1 -> "【直播】";
                    case 2 -> "【壁纸】";
                    default -> null;
                };
                if (prefix != null) msg = prefix + msg;
            }
            String finalMsg = msg;
            App.post(() -> {
                if (taskId.get() == id) callback.error(finalMsg);
            });
        }
        if (taskId.get() == id) postEvent();
    }

    private void completeLoad(int id, Config config, Callback callback) {
        if (config.equals(this.config)) config.update();
        String notice = config.getNotice();
        App.post(() -> {
            if (taskId.get() != id) return;
            Notify.show(notice);
            callback.success();
        });
    }

    protected boolean isCanceled(Throwable e) {
        if (Thread.currentThread().isInterrupted()) return true;
        boolean canceled = false;
        boolean timedOut = false;
        for (Throwable current = e; current != null; current = current.getCause()) {
            if (current instanceof InterruptedException || current instanceof CancellationException) return true;
            canceled |= current instanceof InterruptedIOException || "Canceled".equals(current.getMessage());
            timedOut |= current instanceof SocketTimeoutException;
        }
        return canceled && !timedOut;
    }

    protected JsonArray fetchArray(JsonObject object, String key) {
        if (!object.has(key)) return new JsonArray();
        JsonElement element = object.get(key);
        if (element.isJsonObject()) return new JsonArray();
        if (element.isJsonPrimitive()) element = fetch(element.getAsString());
        JsonArray result = new JsonArray();
        for (JsonElement item : element.getAsJsonArray()) {
            if (item.isJsonPrimitive()) result.addAll(fetch(item.getAsString()));
            else if (item.isJsonObject()) result.add(item);
        }
        return result;
    }

    private JsonArray fetch(String url) {
        try {
            JsonElement parsed = Json.parse(OkHttp.string(UrlUtil.convert(url)));
            return parsed.isJsonArray() ? parsed.getAsJsonArray() : new JsonArray();
        } catch (Exception e) {
            return new JsonArray();
        }
    }
}
