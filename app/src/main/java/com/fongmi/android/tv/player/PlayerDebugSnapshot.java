package com.fongmi.android.tv.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import com.fongmi.android.tv.setting.PlayerSetting;
import com.fongmi.android.tv.utils.Traffic;
import com.fongmi.android.tv.utils.Util;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Locale;

/**
 * NBD 播放器调试浮层取数快照（只读显示，不碰播放逻辑）。
 *
 * 取数口径（TASKLIST §2／SURVEY §8）：
 * 标题／URL／引擎／进度／时长／速度走 PlayerManager 共用接口；缓冲走新增的
 * PlayerManager 缓冲透传；网速走 Traffic.getSpeed()（UID 级）；MPV 属性走
 * PlayerManager.getMpvProperty* 透传；最近一条报错原文取 PlaybackLog.getLastError()，
 * 无报错时 EXO 侧再补 ExoPlaybackLog.snapshot().lastError。
 *
 * MPV 属性名核名结果（mpv.io/manual/stable，2026-11-17 核）：
 * 已核实可用——container-fps（fps 已更名为 container-fps，旧名不用）、current-vo、
 * time-pos／duration（存在，但浮层优先用共用接口，不直接读）、demuxer-cache-duration、
 * demuxer-cache-time、cache-speed、avsync、estimated-vf-fps（container-fps 取不到时的回退）。
 * 手册无——cache（裸名无条目）、cache-used（全手册 0 命中，已移除，不用）。
 * 仅选项值——vo（--vo 的请求值，非当前值；输出以 current-vo 为准）、speed（--speed，
 * 浮层优先用 PlayerManager.getSpeed()，不直接读）。
 * 取不到一律显示“—”，不编数。getProperty* 返 null 即“—”（AAR 已证实永不抛异常）。
 */
public class PlayerDebugSnapshot {

    public static final String DASH = "—";

    public boolean isMpv;
    public String title = DASH;
    public String url = DASH;
    public String engine = DASH;
    public String progress = DASH;
    public String speed = DASH;
    public String buffered = DASH;
    public String netSpeed = DASH;
    public String videoCodec = DASH;
    public String audioCodec = DASH;
    public String decoder = DASH;
    public boolean decoderHardware;
    public String output = DASH;
    public String audioOutput = DASH;
    public String size = DASH;
    public String pixelFormat = DASH;
    public String frameRate = DASH;
    public String cache = DASH;
    public String audioInfo = DASH;
    public String audioDelay = DASH;
    public String avsync = DASH;
    public String dropCount = DASH;
    public String state = DASH;
    public String lastError = "（无）";
    public boolean hasError;

    private PlayerDebugSnapshot() {
    }

    @NonNull
    public static PlayerDebugSnapshot capture(@Nullable PlayerManager manager) {
        PlayerDebugSnapshot snap = new PlayerDebugSnapshot();
        if (manager == null) return snap;
        try {
            snap.isMpv = manager.getEngine() == PlayerSetting.ENGINE_MPV;
            snap.engine = snap.isMpv ? "MPV" : "EXO";
        } catch (Exception ignored) {
            return snap;
        }
        try {
            String title = manager.getMediaTitle();
            if (title != null && !title.isEmpty()) snap.title = title;
        } catch (Exception ignored) {
        }
        try {
            String url = manager.getUrl();
            if (url != null && !url.isEmpty()) snap.url = url.length() > 100 ? url.substring(0, 100) + "…" : url;
        } catch (Exception ignored) {
        }
        try {
            long position = manager.getPosition();
            long duration = manager.getDuration();
            if (position >= 0 && duration != C.TIME_UNSET && duration > 0) {
                snap.progress = Util.timeMs(position) + " / " + Util.timeMs(duration);
            } else if (position >= 0) {
                snap.progress = Util.timeMs(position) + " / " + DASH;
            }
        } catch (Exception ignored) {
        }
        try {
            snap.speed = String.format(Locale.US, "%.2fx", manager.getSpeed());
        } catch (Exception ignored) {
        }
        try {
            long totalBuffered = manager.getTotalBufferedDuration();
            if (totalBuffered != C.TIME_UNSET && totalBuffered >= 0) {
                snap.buffered = String.format(Locale.US, "%.1fs", totalBuffered / 1000.0);
            }
        } catch (Exception ignored) {
        }
        try {
            snap.netSpeed = Traffic.getSpeed();
        } catch (Exception ignored) {
        }
        if (snap.isMpv) captureMpv(manager, snap);
        else captureExo(manager, snap);
        captureLastError(manager, snap);
        return snap;
    }

    private static void captureMpv(@NonNull PlayerManager manager, @NonNull PlayerDebugSnapshot snap) {
        try {
            snap.videoCodec = dash(manager.getMpvPropertyString("video-codec"));
        } catch (Exception ignored) {
        }
        try {
            snap.audioCodec = dash(manager.getMpvPropertyString("audio-codec"));
        } catch (Exception ignored) {
        }
        try {
            String req = manager.getMpvPropertyString("hwdec");
            String actual = manager.getMpvPropertyString("hwdec-current");
            snap.decoderHardware = actual != null && actual.startsWith("mediacodec");
            snap.decoder = dash(req) + "/" + dash(actual);
        } catch (Exception ignored) {
        }
        try {
            snap.output = dash(manager.getMpvPropertyString("current-vo"));
        } catch (Exception ignored) {
        }
        try {
            snap.audioOutput = dash(manager.getMpvPropertyString("current-ao"));
        } catch (Exception ignored) {
        }
        try {
            Integer width = manager.getMpvPropertyInt("width");
            Integer height = manager.getMpvPropertyInt("height");
            if (width == null) width = manager.getMpvPropertyInt("dwidth");
            if (height == null) height = manager.getMpvPropertyInt("dheight");
            if (width != null && height != null) snap.size = width + "x" + height;
        } catch (Exception ignored) {
        }
        try {
            snap.pixelFormat = dash(manager.getMpvPropertyString("video-params/pixelformat"));
        } catch (Exception ignored) {
        }
        try {
            // 帧率：container-fps 为手册现名（fps 已更名）；取不到时回退实测值 estimated-vf-fps。
            // 手册警告 container-fps 可能不准，显示值以真机为准，不另加工。
            Double fps = manager.getMpvPropertyDouble("container-fps");
            if (fps == null) fps = manager.getMpvPropertyDouble("estimated-vf-fps");
            if (fps != null) snap.frameRate = String.format(Locale.US, "%.1f", fps);
        } catch (Exception ignored) {
        }
        try {
            Double cache = manager.getMpvPropertyDouble("demuxer-cache-duration");
            if (cache != null) snap.cache = String.format(Locale.US, "%.1fs", cache);
        } catch (Exception ignored) {
        }
        try {
            String format = manager.getMpvPropertyString("audio-out-params/format");
            Integer sampleRate = manager.getMpvPropertyInt("audio-out-params/samplerate");
            Integer channels = manager.getMpvPropertyInt("audio-out-params/channel-count");
            StringBuilder audio = new StringBuilder();
            if (format != null) audio.append(format);
            if (sampleRate != null) audio.append(audio.length() == 0 ? "" : " ").append(sampleRate).append("Hz");
            if (channels != null) audio.append(audio.length() == 0 ? "" : " ").append(channels).append("ch");
            if (audio.length() > 0) snap.audioInfo = audio.toString();
        } catch (Exception ignored) {
        }
        try {
            Double delay = manager.getMpvPropertyDouble("audio-delay");
            if (delay != null) snap.audioDelay = String.format(Locale.US, "%.3fs", delay);
        } catch (Exception ignored) {
        }
        try {
            Double sync = manager.getMpvPropertyDouble("avsync");
            if (sync != null) snap.avsync = String.format(Locale.US, "%.3f", sync);
        } catch (Exception ignored) {
        }
        try {
            Integer drops = manager.getMpvPropertyInt("decoder-frame-drop-count");
            if (drops != null) snap.dropCount = String.valueOf(drops);
        } catch (Exception ignored) {
        }
        try {
            Boolean pause = manager.getMpvPropertyBoolean("pause");
            Boolean mute = manager.getMpvPropertyBoolean("mute");
            Double volume = manager.getMpvPropertyDouble("volume");
            StringBuilder state = new StringBuilder();
            if (pause != null) state.append(pause ? "已暂停" : "播放中");
            if (mute != null && mute) state.append(state.length() == 0 ? "静音" : " · 静音");
            if (volume != null) state.append(state.length() == 0 ? "" : " · ").append("音量 ").append(String.format(Locale.US, "%.0f", volume));
            if (state.length() > 0) snap.state = state.toString();
        } catch (Exception ignored) {
        }
    }

    private static void captureExo(@NonNull PlayerManager manager, @NonNull PlayerDebugSnapshot snap) {
        Player player = null;
        try {
            player = manager.getPlayer();
        } catch (Exception ignored) {
        }
        // 视频 Format：API 在位、树内视频一路调用未证实（音频一路有调用），取不到即“—”。
        try {
            if (player instanceof ExoPlayer exo) {
                Format video = exo.getVideoFormat();
                if (video != null) {
                    snap.videoCodec = dash(video.sampleMimeType) + (video.codecs == null ? "" : " (" + video.codecs + ")");
                    if (video.frameRate != Format.NO_VALUE) snap.frameRate = String.format(Locale.US, "%.1f", video.frameRate);
                }
                Format audio = exo.getAudioFormat();
                if (audio != null) {
                    snap.audioCodec = dash(audio.sampleMimeType) + (audio.codecs == null ? "" : " (" + audio.codecs + ")");
                    StringBuilder info = new StringBuilder();
                    if (audio.channelCount != Format.NO_VALUE) info.append(audio.channelCount).append("ch");
                    if (audio.sampleRate != Format.NO_VALUE) info.append(info.length() == 0 ? "" : " ").append(audio.sampleRate).append("Hz");
                    if (info.length() > 0) snap.audioInfo = info.toString();
                }
            }
        } catch (Exception ignored) {
        }
        try {
            int width = manager.getVideoWidth();
            int height = manager.getVideoHeight();
            if (width > 0 && height > 0) snap.size = width + "x" + height;
        } catch (Exception ignored) {
        }
        try {
            JsonObject log = manager.getPlaybackLog();
            if (log != null) {
                snap.decoder = firstName(log, "videoDecoders");
                snap.audioOutput = firstAudioOutput(log);
                if (!snap.audioInfo.equals(DASH) && log.has("audioDecoders")) {
                    String audioDecoder = firstName(log, "audioDecoders");
                    if (!audioDecoder.equals(DASH)) snap.audioInfo = snap.audioInfo + " · " + audioDecoder;
                } else if (snap.audioInfo.equals(DASH)) {
                    snap.audioInfo = firstName(log, "audioDecoders");
                }
            }
        } catch (Exception ignored) {
        }
        try {
            snap.state = manager.isPlaying() ? "播放中" : "已暂停";
        } catch (Exception ignored) {
        }
    }

    private static void captureLastError(@NonNull PlayerManager manager, @NonNull PlayerDebugSnapshot snap) {
        // 首选 PlaybackLog.getLastError()（MPV／EXO 共用槽，errorCodeName＋causes 原文）。
        // 注意 recordDiagnostic 会把诊断 JSON 并入同一槽：无 errorCodeName 即无报错，不当报错显示。
        try {
            JsonObject error = PlaybackLog.getLastError();
            if (error != null && error.has("errorCodeName")) {
                String text = formatLastError(error);
                if (text != null) {
                    snap.hasError = true;
                    snap.lastError = text;
                    return;
                }
            }
        } catch (Exception ignored) {
        }
        // EXO 补充源：ExoPlaybackLog.snapshot().lastError（经 PlayerManager.getPlaybackLog()）。
        try {
            JsonObject log = manager.getPlaybackLog();
            if (log != null && log.has("lastError")) {
                JsonObject error = log.getAsJsonObject("lastError");
                String text = formatLastError(error);
                if (text != null) {
                    snap.hasError = true;
                    snap.lastError = text;
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Nullable
    private static String formatLastError(@NonNull JsonObject error) {
        StringBuilder text = new StringBuilder();
        try {
            if (error.has("errorCodeName")) text.append(error.get("errorCodeName").getAsString());
        } catch (Exception ignored) {
        }
        try {
            JsonArray causes = error.getAsJsonArray("causes");
            if (causes != null) {
                for (JsonElement element : causes) {
                    if (!element.isJsonObject()) continue;
                    JsonObject cause = element.getAsJsonObject();
                    String type = cause.has("type") ? cause.get("type").getAsString() : cause.has("class") ? cause.get("class").getAsString() : null;
                    String message = cause.has("message") ? cause.get("message").getAsString() : null;
                    if (type == null && message == null) continue;
                    if (text.length() > 0) text.append(": ");
                    if (type != null) text.append(shortName(type));
                    if (message != null) text.append(type == null ? "" : ": ").append(firstLine(message));
                }
            }
        } catch (Exception ignored) {
        }
        if (text.length() == 0) return null;
        String result = text.toString();
        return result.length() > 600 ? result.substring(0, 600) + "…" : result;
    }

    private static String firstName(@NonNull JsonObject log, @NonNull String key) {
        try {
            JsonArray array = log.getAsJsonArray(key);
            if (array != null && array.size() > 0) {
                JsonObject entry = array.get(0).getAsJsonObject();
                if (entry.has("name")) return entry.get("name").getAsString();
            }
        } catch (Exception ignored) {
        }
        return DASH;
    }

    private static String firstAudioOutput(@NonNull JsonObject log) {
        try {
            JsonArray array = log.getAsJsonArray("audioOutputs");
            if (array != null && array.size() > 0) {
                JsonObject entry = array.get(0).getAsJsonObject();
                StringBuilder output = new StringBuilder();
                if (entry.has("encodingName")) output.append(entry.get("encodingName").getAsString());
                if (entry.has("sampleRate")) output.append(output.length() == 0 ? "" : " ").append(entry.get("sampleRate").getAsInt()).append("Hz");
                if (entry.has("channelConfig")) output.append(output.length() == 0 ? "" : " ").append("ch").append(entry.get("channelConfig").getAsInt());
                if (output.length() > 0) return output.toString();
            }
        } catch (Exception ignored) {
        }
        return DASH;
    }

    private static String dash(@Nullable String value) {
        return value == null || value.isEmpty() ? DASH : value;
    }

    private static String shortName(@NonNull String className) {
        int dot = className.lastIndexOf('.');
        return dot >= 0 ? className.substring(dot + 1) : className;
    }

    private static String firstLine(@NonNull String text) {
        int end = text.indexOf('\n');
        String line = end >= 0 ? text.substring(0, end) : text;
        return line.length() > 200 ? line.substring(0, 200) + "…" : line;
    }
}
