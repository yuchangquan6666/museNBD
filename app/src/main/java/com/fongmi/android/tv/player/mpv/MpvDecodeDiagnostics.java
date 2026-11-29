package com.fongmi.android.tv.player.mpv;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.DecoderMode;
import androidx.media3.mpvplayer.diagnosis.MpvDecodeMemory;

import com.fongmi.android.tv.setting.DecodeSetting;
import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.setting.VideoSetting;
import com.google.gson.JsonObject;

import is.xyz.mpv.MPVLib;

import java.util.Locale;

/**
 * App-layer decode diagnostics (P4 N5 / N8, step 5-2).
 * Pure static helpers, no instance, no state, holds no MpvPlayer
 * reference; callers pass the MpvPlayerEngine in. Lives in the host
 * dex, not in the AAR, so it costs no AAR class/method count.
 */
public final class MpvDecodeDiagnostics {

    private MpvDecodeDiagnostics() {
    }

    // P4: hwdec-current starts with "mediacodec" (opponent bridge :2353).
    public static boolean isHardwareDecoder(MpvPlayerEngine engine) {
        if (engine == null) return false;
        try {
            String current = engine.getPropertyString("hwdec-current");
            if (current == null) return false;
            return current.trim().toLowerCase(Locale.ROOT).startsWith("mediacodec");
        } catch (RuntimeException e) {
            return false;
        }
    }

    // P4: decoder:profile:WxH (opponent bridge :1294-1428).
    public static String currentDecodeProfile(MpvPlayerEngine engine) {
        if (engine == null) return "";
        try {
            String decoder = engine.getPropertyString("video-codec");
            String pixelFormat = engine.getPropertyString("video-params/pixelformat");
            Integer width = engine.getPropertyInt("width");
            Integer height = engine.getPropertyInt("height");
            if (width == null || width < 1 || height == null || height < 1) {
                width = engine.getPropertyInt("dwidth");
                height = engine.getPropertyInt("dheight");
            }
            if (decoder == null || pixelFormat == null || width == null || height == null) return "";
            return MpvDecodeMemory.profile(decoder, pixelFormat, width, height);
        } catch (RuntimeException e) {
            return "";
        }
    }

    // N8: diagnostic JSON assembly (opponent updateDiagnostic / putMediaCodecLayout).
    // Keys match the opponent's; long[15] mapping and flags bits are P6 §3.4/§3.5.
    // Written to PlaybackLog.lastError by the call sites (log only, no UI).
    public static JsonObject buildDiagnostic(MpvPlayerEngine engine, @Nullable String surface, boolean outputReady, @Nullable String errorKind, @Nullable Integer errorCode) {
        JsonObject body = new JsonObject();
        body.addProperty("engine", "mpv");
        body.addProperty("video_enabled", VideoSetting.isEnabled());
        body.addProperty("video_preset", VideoSetting.getPreset());
        if (surface != null) body.addProperty("surface", surface);
        body.addProperty("output_ready", outputReady);
        DecoderMode mode = DecodeSetting.getDecoderMode(PlayerSetting.ENGINE_MPV, C.TRACK_TYPE_VIDEO);
        body.addProperty("mode", mode.name());
        if (engine == null) return body;
        putString(body, "hwdec", engine.getPropertyString("hwdec"));
        putMediaCodecLayout(body);
        putString(body, "audio_output", engine.getPropertyString("current-ao"));
        putString(body, "audio_codec", engine.getPropertyString("audio-codec"));
        putString(body, "audio_format", engine.getPropertyString("audio-out-params/format"));
        putInt(body, "audio_rate", engine.getPropertyInt("audio-out-params/samplerate"));
        putInt(body, "audio_channels", engine.getPropertyInt("audio-out-params/channel-count"));
        putDouble(body, "audio_delay", engine.getPropertyDouble("audio-delay"));
        putBoolean(body, "mute", engine.getPropertyBoolean("mute"));
        putBoolean(body, "pause", engine.getPropertyBoolean("pause"));
        putDouble(body, "volume", engine.getPropertyDouble("volume"));
        if (errorKind != null) body.addProperty("error_kind", errorKind);
        if (errorCode != null) body.addProperty("error_code", errorCode);
        return body;
    }

    private static void putMediaCodecLayout(JsonObject body) {
        String decoder = null;
        try {
            decoder = MPVLib.getMediaCodecDecoderName();
        } catch (RuntimeException ignored) {
        }
        if (decoder != null && decoder.matches("[A-Za-z0-9._-]{1,96}")) body.addProperty("mediacodec_decoder", decoder);
        long[] layout = null;
        try {
            layout = MPVLib.getMediaCodecLayout();
        } catch (RuntimeException ignored) {
        }
        if (layout == null || layout.length != 15) return;
        long flags = layout[0];
        body.addProperty("mediacodec_format_seen", (flags & 0x001) != 0);
        body.addProperty("mediacodec_width_reported", (flags & 0x002) != 0);
        body.addProperty("mediacodec_height_reported", (flags & 0x004) != 0);
        body.addProperty("mediacodec_stride_reported", (flags & 0x008) != 0);
        body.addProperty("mediacodec_slice_height_reported", (flags & 0x010) != 0);
        body.addProperty("mediacodec_color_format_reported", (flags & 0x020) != 0);
        body.addProperty("mediacodec_crop_available", (flags & 0x040) != 0);
        body.addProperty("mediacodec_decoder_known", (flags & 0x080) != 0);
        body.addProperty("mediacodec_stride_fallback_available", (flags & 0x100) != 0);
        body.addProperty("mediacodec_slice_height_fallback_available", (flags & 0x200) != 0);
        body.addProperty("mediacodec_stride_overridden", (flags & 0x400) != 0);
        body.addProperty("mediacodec_slice_height_overridden", (flags & 0x800) != 0);
        if ((flags & 0x002) != 0) body.addProperty("mediacodec_width", layout[1]);
        if ((flags & 0x004) != 0) body.addProperty("mediacodec_height", layout[2]);
        if ((flags & 0x008) != 0) body.addProperty("mediacodec_stride", layout[3]);
        if ((flags & 0x010) != 0) body.addProperty("mediacodec_slice_height", layout[4]);
        if ((flags & 0x020) != 0) body.addProperty("mediacodec_color_format", layout[5]);
        body.addProperty("mediacodec_decoder_family", layout[6]);
        if ((flags & 0x040) != 0) {
            body.addProperty("mediacodec_crop_top", layout[7]);
            body.addProperty("mediacodec_crop_bottom", layout[8]);
            body.addProperty("mediacodec_crop_left", layout[9]);
            body.addProperty("mediacodec_crop_right", layout[10]);
            body.addProperty("mediacodec_display_width", layout[11]);
            body.addProperty("mediacodec_display_height", layout[12]);
        }
        if ((flags & 0x100) != 0) body.addProperty("mediacodec_stride_ffmpeg_fallback", layout[13]);
        if ((flags & 0x200) != 0) body.addProperty("mediacodec_slice_height_ffmpeg_fallback", layout[14]);
    }

    private static void putString(JsonObject body, String key, String value) {
        if (value != null) body.addProperty(key, value);
    }

    private static void putInt(JsonObject body, String key, Integer value) {
        if (value != null) body.addProperty(key, value);
    }

    private static void putDouble(JsonObject body, String key, Double value) {
        if (value != null) body.addProperty(key, value);
    }

    private static void putBoolean(JsonObject body, String key, Boolean value) {
        if (value != null) body.addProperty(key, value);
    }
}
