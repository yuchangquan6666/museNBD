package com.muse.android.NBD.playback.vod;

import androidx.media3.common.MediaMetadata;

import com.muse.android.NBD.api.DanmakuApi;
import com.muse.android.NBD.api.config.VodConfig;
import com.muse.android.NBD.bean.Danmaku;
import com.muse.android.NBD.bean.Episode;
import com.muse.android.NBD.bean.History;
import com.muse.android.NBD.bean.Result;
import com.muse.android.NBD.player.media.MediaItemFactory;
import com.muse.android.NBD.setting.DanmakuSetting;

import java.util.function.Consumer;

public final class VodPlaybackMedia {

    public static MediaMetadata metadata(History history, Episode episode) {
        String title = history.getVodName();
        String name = episode.getName();
        if (name.equals(title)) name = "";
        return MediaItemFactory.buildMetadata(title, name, history.getVodPic());
    }

    public static void searchDanmaku(Result result, History history, Episode episode, Consumer<Danmaku> set, Consumer<Danmaku> add) {
        if (!DanmakuApi.canSearch()) return;
        if (VodConfig.get().getSite(result.getKey()).getDanmaku() == 0) return;
        DanmakuApi.search(history.getVodName(), episode.getName(), danmaku -> {
            if (DanmakuSetting.isSpiderFirst() && !result.getDanmaku().isEmpty()) add.accept(danmaku);
            else set.accept(danmaku);
        });
    }
}
