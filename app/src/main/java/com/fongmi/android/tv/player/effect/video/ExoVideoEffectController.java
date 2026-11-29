package com.fongmi.android.tv.player.effect.video;

import android.util.Log;

import androidx.media3.common.Effect;
import androidx.media3.common.VideoFrameProcessor;
import androidx.media3.effect.ColorToneAdjustEffect;
import androidx.media3.effect.DetailAdjustEffect;
import androidx.media3.effect.GlEffect;
import androidx.media3.exoplayer.ExoPlayer;

import com.fongmi.android.tv.setting.VideoSetting;

import java.util.List;

public final class ExoVideoEffectController {

    // 7001 自证与现有播放自证同口径：TAG 用 "TV-Playback"，行首统一前缀 muse7001。
    private static final String TAG = "TV-Playback";

    private final ColorToneAdjustEffect colorTone;
    private final DetailAdjustEffect detail;
    private final List<Effect> effects;
    private boolean configured;

    public ExoVideoEffectController() {
        this.colorTone = new ColorToneAdjustEffect();
        this.detail = new DetailAdjustEffect();
        this.effects = List.of(colorTone, detail);
    }

    public void apply(ExoPlayer player, VideoEffectProfile profile) {
        if (profile.isNoOp()) {
            clear(player);
            return;
        }
        colorTone.setProfile(profile);
        detail.setProfile(profile);
        Log.i(TAG, "muse7001 exo apply preset=" + VideoSetting.getPreset()
                + " isNoOp=" + profile.isNoOp()
                + " sat=" + profile.getSaturation() + " con=" + profile.getContrast()
                + " bri=" + profile.getBrightness() + " gamma=" + profile.getGamma()
                + " hue=" + profile.getHue() + " temp=" + profile.getTemperature()
                + " sharp=" + profile.getSharpness() + " shadow=" + profile.getShadowLift()
                + " effects=" + describeEffects());
        if (!(colorTone instanceof GlEffect) || !(detail instanceof GlEffect)) {
            Log.i(TAG, "muse7001 exo apply rejected: effect is not GlEffect, clear and continue without video effects");
            clear(player);
            return;
        }
        boolean applied;
        try {
            if (!configured) {
                player.setVideoEffects(effects);
                configured = true;
                applied = true;
            } else if (!player.getPlayWhenReady()) {
                player.setVideoEffects(VideoFrameProcessor.REDRAW);
                applied = true;
            } else {
                applied = false;
            }
            Log.i(TAG, "muse7001 exo apply setVideoEffects " + (applied ? "ok" : "skipped(playing)") + " configured=" + configured);
        } catch (IllegalArgumentException e) {
            Log.i(TAG, "muse7001 exo apply setVideoEffects failed: " + e.getClass().getName() + ": " + e.getMessage() + ", clear and continue without video effects");
            clear(player);
        }
    }

    public void clear(ExoPlayer player) {
        if (!configured) return;
        try {
            player.setVideoEffects(List.of());
        } catch (IllegalArgumentException e) {
            Log.i(TAG, "muse7001 exo clear setVideoEffects failed: " + e.getClass().getName() + ": " + e.getMessage());
        }
        configured = false;
        Log.i(TAG, "muse7001 exo clear video effects cleared");
    }

    private String describeEffects() {
        StringBuilder sb = new StringBuilder();
        for (Effect effect : effects) {
            if (sb.length() > 0) sb.append(',');
            sb.append(effect.getClass().getName()).append("(GlEffect=").append(effect instanceof GlEffect).append(')');
        }
        return sb.toString();
    }
}
