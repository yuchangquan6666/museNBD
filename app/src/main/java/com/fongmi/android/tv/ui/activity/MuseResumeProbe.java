package com.fongmi.android.tv.ui.activity;

import android.os.SystemClock;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.ui.PlayerView;

/**
 * vc590 切回黑探针（R2，只记数、不修、不改行为）。
 *
 * <p>诊断（DIAGNOSIS_VC589 §4）已把 EXO 大兔子切回黑收窄到“切回后视频输出重挂接”一步，
 * 三选一待探针定：(i) holder 回调未把重建的面交回播放器；(ii) 视频渲染器／解码器切后台
 * 后停发帧；(iii) exo_shutter 遮罩卡住。本探针在 resume 周期内记五组数：
 * <ol>
 *   <li>setPlayer 调用点（fork-ui AAR 内的 setVideoSurfaceView 本体无法从宿主插桩，
 *       以 setPlayer 调用＋随后 holder 事件＋面有效性作为可观测代理）；</li>
 *   <li>SurfaceHolder surfaceCreated／surfaceDestroyed（含面是否有效）；</li>
 *   <li>视频渲染器状态（ExoPlayer 各渲染器 getState，视频路 DISABLED／ENABLED／STARTED）；</li>
 *   <li>首帧到达（Player.Listener.onRenderedFirstFrame，记 resume 后耗时）；</li>
 *   <li>shutter 可见性（resume／attach／+500ms／+2000ms 四个时刻）。</li>
 * </ol>
 * <p>输出：{@code Log.i("TV-Playback", "museResumeProbe ...")}，无条件写（不依赖调试日志
 * 开关，量小、每周期约 10 行内）。终局修法等探针结果，不得凭猜施工。
 */
public final class MuseResumeProbe {

    private static final String TAG = "TV-Playback";
    private static final String PREFIX = "museResumeProbe";

    private final PlayerView playerView;
    private long resumeAtMs = -1;
    private int generation;
    private View hookedSurface;
    private Player attachedPlayer;
    private Player.Listener firstFrameListener;

    private final SurfaceHolder.Callback holderCallback = new SurfaceHolder.Callback() {
        @Override
        public void surfaceCreated(@NonNull SurfaceHolder holder) {
            log("surfaceCreated valid=" + holder.getSurface().isValid());
        }

        @Override
        public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
            log("surfaceChanged valid=" + holder.getSurface().isValid() + " size=" + width + "x" + height);
        }

        @Override
        public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
            log("surfaceDestroyed");
        }
    };

    public MuseResumeProbe(PlayerView playerView) {
        this.playerView = playerView;
    }

    /** onResume 入口：记周期起点（引擎名由调用方传入，MPV／EXO 共用同一探针）。 */
    public void markResume(String engine) {
        generation++;
        resumeAtMs = SystemClock.elapsedRealtime();
        log("resume engine=" + engine);
    }

    /** configurePlayerView 时挂一次 holder 回调；面视图换实例时重挂。 */
    public void hookSurface() {
        View surface = playerView.getVideoSurfaceView();
        if (!(surface instanceof SurfaceView surfaceView) || surface == hookedSurface) return;
        if (hookedSurface instanceof SurfaceView oldView) oldView.getHolder().removeCallback(holderCallback);
        hookedSurface = surface;
        surfaceView.getHolder().addCallback(holderCallback);
        log("hookSurface view=SurfaceView valid=" + surfaceView.getHolder().getSurface().isValid());
    }

    /** syncPlayerView 的 setPlayer 之后调：记挂接调用点＋首帧监听＋延时快照。 */
    public void onAttach(@NonNull Player player, String engine) {
        if (resumeAtMs < 0) {
            generation++;
            resumeAtMs = SystemClock.elapsedRealtime();
        }
        detachFirstFrameListener();
        attachedPlayer = player;
        firstFrameListener = new Player.Listener() {
            @Override
            public void onRenderedFirstFrame() {
                log("firstFrame");
            }
        };
        player.addListener(firstFrameListener);
        log("attach engine=" + engine + " " + describe(player));
        scheduleSnapshot(500);
        scheduleSnapshot(2000);
    }

    /** detachPlayerView 时调：摘监听、作废未跑的延时快照。 */
    public void onDetach() {
        generation++;
        detachFirstFrameListener();
        attachedPlayer = null;
        log("detach");
    }

    private void detachFirstFrameListener() {
        if (attachedPlayer != null && firstFrameListener != null) attachedPlayer.removeListener(firstFrameListener);
        firstFrameListener = null;
    }

    private void scheduleSnapshot(long delayMs) {
        int seen = generation;
        playerView.postDelayed(() -> {
            if (seen != generation || attachedPlayer == null) return;
            log("snapshot +" + delayMs + "ms " + describe(attachedPlayer));
        }, delayMs);
    }

    private String describe(Player player) {
        StringBuilder sb = new StringBuilder();
        sb.append("state=").append(player.getPlaybackState());
        sb.append(" playing=").append(player.isPlaying());
        sb.append(" playWhenReady=").append(player.getPlayWhenReady());
        sb.append(" posMs=").append(player.getCurrentPosition());
        sb.append(" videoSize=").append(player.getVideoSize().width).append('x').append(player.getVideoSize().height);
        sb.append(" surface=").append(describeSurface());
        sb.append(" shutter=").append(describeShutter());
        String renderers = describeRenderers(player);
        if (renderers != null) sb.append(' ').append(renderers);
        return sb.toString();
    }

    private String describeSurface() {
        View surface = playerView.getVideoSurfaceView();
        if (surface instanceof SurfaceView surfaceView) return "SurfaceView valid=" + surfaceView.getHolder().getSurface().isValid();
        if (surface instanceof TextureView textureView) return "TextureView available=" + textureView.isAvailable();
        return surface == null ? "null" : surface.getClass().getSimpleName();
    }

    private String describeShutter() {
        View shutter = playerView.findViewById(androidx.media3.ui.R.id.exo_shutter);
        if (shutter == null) return "null";
        return switch (shutter.getVisibility()) {
            case View.VISIBLE -> "VISIBLE";
            case View.INVISIBLE -> "INVISIBLE";
            case View.GONE -> "GONE";
            default -> "visibility=" + shutter.getVisibility();
        };
    }

    @Nullable
    private String describeRenderers(Player player) {
        if (!(player instanceof ExoPlayer exoPlayer)) return null;
        StringBuilder sb = new StringBuilder("renderers=[");
        for (int i = 0; i < exoPlayer.getRendererCount(); i++) {
            Renderer renderer = exoPlayer.getRenderer(i);
            if (exoPlayer.getRendererType(i) != C.TRACK_TYPE_VIDEO && exoPlayer.getRendererType(i) != C.TRACK_TYPE_AUDIO) continue;
            if (sb.length() > "renderers=[".length()) sb.append(',');
            sb.append(exoPlayer.getRendererType(i) == C.TRACK_TYPE_VIDEO ? "video:" : "audio:");
            sb.append(switch (renderer.getState()) {
                case Renderer.STATE_DISABLED -> "DISABLED";
                case Renderer.STATE_ENABLED -> "ENABLED";
                case Renderer.STATE_STARTED -> "STARTED";
                default -> "state=" + renderer.getState();
            });
        }
        return sb.append(']').toString();
    }

    private void log(String event) {
        long elapsed = resumeAtMs < 0 ? -1 : SystemClock.elapsedRealtime() - resumeAtMs;
        Log.i(TAG, PREFIX + " gen=" + generation + " +" + elapsed + "ms " + event);
    }
}
