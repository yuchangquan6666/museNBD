package com.fongmi.android.tv.player.mpv;

import androidx.media3.common.PlaybackException;

public class MpvErrorMessageProvider {

    public String get(PlaybackException e) {
        return switch (e.errorCode) {
            case PlaybackException.ERROR_CODE_BAD_VALUE -> "MPV Bad Value";
            case PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK -> runtimeError(e);
            case PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> "MPV IO Error";
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "MPV Container Unsupported";
            case PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> "MPV Audio Init Failed";
            case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "MPV Decoder Init Failed";
            case PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED -> "MPV Decoder Query Failed";
            case PlaybackException.ERROR_CODE_DECODING_FAILED -> "MPV Decoding Failed";
            default -> "MPV Playback Error";
        };
    }

    // A5: 1004 分支追加诊断第二行。首行保留原样 "MPV Runtime Error"。
    // 详情在 cause 链里（外层 e.getMessage() 只是 "mpv initialization failed"），
    // 只取 e.getMessage() 等于没做诊断。
    private String runtimeError(PlaybackException e) {
        String detail = findInitDetail(e);
        if (detail != null) return "MPV Runtime Error\nA5:" + detail;
        String message = e.getMessage();
        if (message != null && (message.contains("mpv failed to load media") || message.contains("mpv playback failed"))) {
            return "MPV Runtime Error\nA5:ENDFILE:" + truncate(message);
        }
        return "MPV Runtime Error\nA5:INIT:(no detail)";
    }

    // 沿 cause 链找第一条含失败名的 message（设计 §4.2），返回已映射门标签的 "GATE<n>:<详情>"。
    // 链：PlaybackException("mpv initialization failed")
    //   -> cause IllegalStateException("mpv init failed: <LastResult problemLog>")
    //   -> cause PlaybackException("mpv init failed: <problemLog>")（createInitFailure 产物）。
    private String findInitDetail(PlaybackException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String m = t.getMessage();
            if (m == null) continue;
            if (m.contains("setProperty:") || m.contains("setOptionString:") || m.contains("observeProperty:") || m.equals("init failed") || m.contains("mpv init failed")) {
                String inner = stripInitPrefix(m);
                return mapGate(inner) + ":" + truncate(inner);
            }
        }
        return null;
    }

    // "mpv init failed: setProperty:vo failed (-5)" -> "setProperty:vo failed (-5)"；
    // "mpv init failed"（LastResult 为空）-> "init failed"（门 2，无名无码）。
    private String stripInitPrefix(String m) {
        if (m.equals("mpv init failed")) return "init failed";
        if (m.startsWith("mpv init failed: ")) return m.substring("mpv init failed: ".length());
        return m;
    }

    private String mapGate(String inner) {
        if (inner.startsWith("setOptionString:")) return "GATE1";
        if (inner.equals("init failed")) return "GATE2";
        if (inner.startsWith("observeProperty:")) return "GATE3";
        if (inner.startsWith("setProperty:")) return "GATE4";
        return "INIT";
    }

    // 诊断行每行 ≤ 60 字符：超长时掐头去尾留中间省略号，保留尾部（通常是 mpv 码，如 (-15)）。
    private String truncate(String s) {
        if (s.length() <= 60) return s;
        return s.substring(0, 44) + "..." + s.substring(s.length() - 13);
    }
}
