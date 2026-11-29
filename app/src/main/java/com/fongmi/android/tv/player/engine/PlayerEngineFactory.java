package com.fongmi.android.tv.player.engine;

import static com.fongmi.android.tv.player.engine.PlayerEngine.Type.EXO;
import static com.fongmi.android.tv.player.engine.PlayerEngine.Type.MPV;

import android.util.Log;

import androidx.media3.common.Player;
import androidx.media3.exoplayer.hls.CmgConfiguration;
import androidx.media3.mpvplayer.media.MpvDrmSupport;

import com.fongmi.android.tv.player.exo.ExoPlayerEngine;
import com.fongmi.android.tv.player.media.MediaItemFactory;
import com.fongmi.android.tv.player.media.PlaySpec;
import com.fongmi.android.tv.player.mpv.MpvPlayerEngine;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.github.catvod.utils.UriUtil;

public final class PlayerEngineFactory {

    public static PlayerEngine create(Player.Listener listener) {
        return create(resolve(), listener);
    }

    public static PlayerEngine create(PlaySpec spec, Player.Listener listener) {
        return create(resolve(spec), listener);
    }

    public static PlayerEngine create(PlayerEngine.Type type, Player.Listener listener) {
        // 7001：resolve() 路的创建也会经过这里（先有 resolve 行）；只有手动切引擎
        // （PlayerManager 直调 EXO）才只有这一行、没有前面的 resolve 行。
        Log.i("TV-Playback", "muse7001 engine create type=" + type);
        return switch (type) {
            case EXO -> new ExoPlayerEngine(listener);
            case MPV -> new MpvPlayerEngine(listener);
        };
    }

    public static boolean matches(PlayerEngine engine, PlaySpec spec) {
        return engine != null && engine.getType() == resolve(spec) && !engine.needsRebuild();
    }

    public static boolean canPreload(PlaySpec spec) {
        return !isCmg(spec);
    }

    private static PlayerEngine.Type resolve(PlaySpec spec) {
        boolean exo = requiresExo(spec);
        PlayerEngine.Type type = exo ? EXO : resolve();
        Log.i("TV-Playback", "muse7001 engine resolve spec requiresExo=" + exo
                + " isCmg=" + isCmg(spec) + " smb=" + "smb".equals(UriUtil.scheme(spec.getUrl()))
                + " drm=" + (spec.getDrm() != null) + " type=" + type);
        return type;
    }

    private static PlayerEngine.Type resolve() {
        PlayerEngine.Type type = isMpvReady() ? MPV : EXO;
        Log.i("TV-Playback", "muse7001 engine resolve isMpv=" + PlayerSetting.isMpv()
                + " mpvAvailable=" + MpvPlayerEngine.isAvailable() + " type=" + type);
        return type;
    }

    static boolean requiresExo(PlaySpec spec) {
        return isCmg(spec) || "smb".equals(UriUtil.scheme(spec.getUrl())) || (spec.getDrm() != null && !MpvDrmSupport.supports(MediaItemFactory.from(spec)));
    }

    private static boolean isCmg(PlaySpec spec) {
        return CmgConfiguration.fromMediaUri(spec.getUri()) != null;
    }

    private static boolean isMpvReady() {
        return PlayerSetting.isMpv() && MpvPlayerEngine.isAvailable();
    }
}
