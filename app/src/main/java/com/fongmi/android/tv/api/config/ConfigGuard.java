package com.fongmi.android.tv.api.config;

import android.text.TextUtils;
import android.util.Log;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.utils.Notify;

/**
 * ConfigGuard（改编移植，BD 63.31 guard v1 的 NBD 版）。
 * BD 原版接 MuseLastWords 心跳；NBD 无心跳、无 Muse 层，改接 mobile HomeActivity.onResume() 兜底。
 * 重载只走实例 load（VodConfig.get().init().load(Callback)），禁用静态 load(Config, Callback) 的 clear 先行版。
 * clear(boolean) 已改为保留 sites/home（BD muse-3745 等价物），故重载失败时上一份好站表仍在。
 */
public final class ConfigGuard {

    private static final String TAG = "muse_cfg_guard";
    private static final long RELOAD_MIN_INTERVAL_MS = 30_000;
    private static final long PENDING_TIMEOUT_MS = 20_000;

    private static long lastReloadMs;
    private static long pendingSinceMs;
    private static boolean pending;

    private ConfigGuard() {
    }

    public static boolean isReady() {
        return !VodConfig.get().getSites().isEmpty();
    }

    public static void reloadIfEmpty(String source) {
        if (isReady()) {
            Log.d(TAG, "ready sites=" + VodConfig.get().getSites().size() + " source=" + source);
            return;
        }
        long now = System.currentTimeMillis();
        if (pending && now - pendingSinceMs < PENDING_TIMEOUT_MS) {
            Log.d(TAG, "pending skip source=" + source);
            return;
        }
        if (now - lastReloadMs < RELOAD_MIN_INTERVAL_MS) {
            Log.d(TAG, "throttled skip source=" + source);
            return;
        }
        pending = true;
        pendingSinceMs = now;
        lastReloadMs = now;
        Log.d(TAG, "reload source=" + source);
        Notify.show(R.string.muse_config_auto_reloading);
        VodConfig.get().init().loadSource("guard:" + source).load(new ReloadCallback(source));
    }

    private static final class ReloadCallback extends Callback {

        private final String source;

        ReloadCallback(String source) {
            this.source = source;
        }

        @Override
        public void success() {
            pending = false;
            Log.d(TAG, "reload success sites=" + VodConfig.get().getSites().size() + " source=" + source);
        }

        @Override
        public void error(String msg) {
            pending = false;
            Log.e(TAG, "reload error source=" + source + " msg=" + msg);
            if (!TextUtils.isEmpty(msg)) Notify.show(msg);
        }
    }
}
