package com.fongmi.android.tv.player.mpv;

import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.DecoderMode;
import androidx.media3.common.DiscMenuController;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.text.SubtitleContent;
import androidx.media3.common.text.SubtitleOffsets;
import androidx.media3.common.text.SubtitleSelectionState;
import androidx.media3.mpvplayer.MpvDecoderMode;
import androidx.media3.mpvplayer.MpvPlayer;
import androidx.media3.ui.PlayerView;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Sub;
import com.fongmi.android.tv.player.effect.PlayerEffect;
import com.fongmi.android.tv.player.engine.PlayerEngine;
import com.fongmi.android.tv.player.exo.ExoMediaSourceFactory;
import com.fongmi.android.tv.player.media.ConcatenatingUrl;
import com.fongmi.android.tv.player.media.MediaItemFactory;
import com.fongmi.android.tv.player.media.PlaySpec;
import com.fongmi.android.tv.player.subtitle.SubtitleFileContent;
import com.fongmi.android.tv.server.LogSession;
import com.fongmi.android.tv.setting.SubtitleSetting;

import org.json.JSONException;

import java.lang.ref.WeakReference;
import java.util.List;

public class MpvPlayerEngine implements PlayerEngine, Player.Listener {

    private static final String TAG = MpvPlayerEngine.class.getSimpleName();
    private final MpvErrorMessageProvider provider;
    private final MpvPlayerEffect effect;
    private final MpvScriptSession scripts;
    private final MpvPlayer player;
    private final Runnable updateLog = this::updateLogLevel;
    private final Runnable logListener = () -> App.post(updateLog);
    // N3: probe surface handle. Weak so a detached Activity view is never
    // retained by the service-owned engine; cleared on release.
    private WeakReference<PlayerView> playerViewRef;

    public MpvPlayerEngine(Player.Listener listener) {
        List<MpvScripts.Item> scriptItems = MpvUtil.readScripts();
        this.player = MpvUtil.buildPlayer(listener);
        this.scripts = new MpvScriptSession(player, scriptItems);
        this.provider = new MpvErrorMessageProvider();
        this.effect = new MpvPlayerEffect(player);
        this.player.setAudioOutputListener(effect::applyAudioEffect);
        this.player.addListener(this);
        applySecondarySubtitleMode(SubtitleSetting.getSecondaryMode());
        LogSession.get().addListener(logListener);
        updateLogLevel();
    }

    private void updateLogLevel() {
        player.setVerboseLoggingEnabled(LogSession.get().isRunning());
    }

    public static boolean isAvailable() {
        return MpvUtil.isAvailable();
    }

    @Override
    public Type getType() {
        return Type.MPV;
    }

    @Override
    public Player getPlayer() {
        return player;
    }

    @Override
    public DiscMenuController getDiscMenuController() {
        return player;
    }

    @Override
    public int getAudioChannelCount() {
        return player.getAudioChannelCount();
    }

    @Override
    public PlayerEffect getEffect() {
        return effect;
    }

    @Override
    public void release() {
        LogSession.get().removeListener(logListener);
        App.removeCallbacks(updateLog);
        playerViewRef = null;
        scripts.release();
        player.removeListener(this);
        player.setAudioOutputListener(null);
        player.release();
    }

    @Override
    public void bindPlayerView(PlayerView playerView) {
        playerViewRef = playerView == null ? null : new WeakReference<>(playerView);
    }

    // N3: the probe's render surface (View per P1: SurfaceView or
    // TextureView, null when detached). Never a strong reference.
    @Nullable
    public View getVideoSurfaceView() {
        PlayerView playerView = playerViewRef == null ? null : playerViewRef.get();
        return playerView == null ? null : playerView.getVideoSurfaceView();
    }

    @Override
    public void applySubtitleStyle() {
        MpvUtil.applySubtitleStyle(player);
    }

    public boolean runScript(MpvScripts.Item item) {
        return scripts.run(item);
    }

    public MpvScriptSession.Status getScriptStatus(String id) {
        return scripts.status(id);
    }

    public List<String> getScriptBindings() throws JSONException {
        return scripts.bindings();
    }

    public void reloadScripts(boolean reloadStartupScripts, String reloadButtonId) {
        scripts.reload(MpvUtil.readScripts(), reloadStartupScripts, reloadButtonId);
    }

    @Override
    public SubtitleSelectionState getSubtitleSelectionState() {
        return player.getSubtitleSelectionState();
    }

    @Override
    public SubtitleContent getSubtitleContent(TrackSelectionOverride selection) {
        return player.getSubtitleContentForSelection(selection);
    }

    @Override
    public SubtitleOffsets getSubtitleOffsets() {
        return player.getSubtitleOffsets();
    }

    @Override
    public void setSubtitleOffsets(SubtitleOffsets offsets) {
        player.setSubtitleOffsets(offsets);
    }

    @Override
    public boolean supportsSubtitleOffsets() {
        return true;
    }

    @Override
    public void setSubtitleContentEnabled(boolean enabled) {
        player.setSubtitleContentEnabled(enabled);
    }

    @Override
    public boolean supportsSubtitleTranscript() {
        return true;
    }

    @Override
    public boolean canRetrySubtitleContent(Format format) {
        return player.canRetrySubtitleContent(format);
    }

    @Override
    public void retrySubtitleContent(Format format) {
        player.retrySubtitleContent(format);
    }

    @Override
    public void setSecondarySubtitleSelection(@Nullable TrackSelectionOverride selection) {
        int mode = SubtitleSetting.getSecondaryMode();
        applySecondarySubtitleMode(mode);
        if (mode != SubtitleSetting.SECONDARY_MODE_DEFAULT) player.setSecondaryTextTrackSelectionOverride(selection);
    }

    @Override
    public void restoreSecondarySubtitleSelection(@Nullable TrackSelectionOverride selection) {
        player.setSecondaryTextTrackAutoSelectionEnabled(false);
        player.setSecondaryTextTrackSelectionOverride(selection);
    }

    @Override
    public void prepareForNewMedia() {
        applySecondarySubtitleMode(SubtitleSetting.getSecondaryMode());
    }

    @Override
    public boolean addSubtitle(Sub sub) {
        if (sub == null || sub.isEmpty() || player.getCurrentMediaItem() == null) return false;
        // Two-error fix #7：字幕 URL 进播放器前做与 #3 同口径的 scheme 校验，
        // schemeless 的字幕直接跳过（记日志、不加、不报错、不中断播放）。
        if (!SubtitleFileContent.isSupportedScheme(sub.getUrl())) {
            Log.w(TAG, "Two-error #7 skipping subtitle with unsupported scheme: " + sub.getUrl());
            return false;
        }
        if (player.getPlaybackState() == Player.STATE_IDLE || player.getPlaybackState() == Player.STATE_ENDED) return false;
        return player.addSubtitle(MediaItemFactory.buildSubConfig(sub));
    }

    @Override
    public List<DecoderMode> getSupportedDecoderModes(@C.TrackType int trackType) {
        return trackType == C.TRACK_TYPE_VIDEO ? List.of(DecoderMode.AUTO, DecoderMode.HARDWARE, DecoderMode.FFMPEG) : List.of();
    }

    @Override
    @Nullable
    public DecoderMode getDecoderMode(@C.TrackType int trackType) {
        if (trackType != C.TRACK_TYPE_VIDEO) return null;
        return player.getVideoDecoderMode().toCommonDecoderMode();
    }

    @Override
    public void setDecoderMode(@C.TrackType int trackType, DecoderMode mode) {
        if (!getSupportedDecoderModes(trackType).contains(mode)) return;
        player.setVideoDecoderMode(MpvDecoderMode.fromCommonDecoderMode(mode));
    }

    // P4 (N5): property delegates, one layer over MpvPlayer's public
    // getProperty* accessors; no (MpvPlayer) cast leaks into PlayerManager.
    @Nullable
    public String getPropertyString(String property) {
        return player.getPropertyString(property);
    }

    @Nullable
    public Integer getPropertyInt(String property) {
        return player.getPropertyInt(property);
    }

    @Nullable
    public Double getPropertyDouble(String property) {
        return player.getPropertyDouble(property);
    }

    @Nullable
    public Boolean getPropertyBoolean(String property) {
        return player.getPropertyBoolean(property);
    }

    @Override
    public void onTracksChanged(@NonNull Tracks tracks) {
        effect.applyVideoEffect();
    }

    @Override
    public boolean setMediaItem(PlaySpec spec, long startPositionMs) {
        effect.applyVideoEffect();
        effect.clearAudioEffect();
        // Two-error fix #5: 切源先清掉旧 playlist（playlist.set(empty)，
        // currentIndex 回 INDEX_UNSET），再 set 新 item，消灭 prepareCurrentItem
        // 撞上“旧 current 残留”的窗口。clear 本身也会停掉当前 mpv 文件，但
        // setMediaItem 随后同样会停——正常播放语义不变。空 playlist 时 clear
        // 是 no-op（SimpleBasePlayer.removeMediaItems 在 playlistSize==0 时
        // 直接返回），命令不可用时也跳过；首播 idle 态同样安全。
        if (player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) player.clearMediaItems();
        player.setDiscDataSourceFactory(ExoMediaSourceFactory.createDataSourceFactory(spec.getHeaders(), spec.getAuth()));
        MediaItem item = MediaItemFactory.from(spec);
        String url = item.localConfiguration.uri.toString();
        if (ConcatenatingUrl.matches(url)) item = item.buildUpon().setUri(ConcatenatingUrl.toEdl(url)).build();
        player.setMediaItem(item, startPositionMs);
        return true;
    }

    @Override
    public void stop() {
        player.stop();
    }

    @Override
    public String getErrorMessage(PlaybackException e) {
        return provider.get(e);
    }

    @Override
    public ErrorAction handleError(PlaybackException e) {
        return ErrorAction.FATAL;
    }

    private void applySecondarySubtitleMode(int mode) {
        if (mode == SubtitleSetting.SECONDARY_MODE_DEFAULT) player.resetSecondaryTextTrackSelection();
        else player.setSecondaryTextTrackAutoSelectionEnabled(mode == SubtitleSetting.SECONDARY_MODE_AUTO);
    }
}
