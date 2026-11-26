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
            default -> defaultError(e);
        };
    }

    // Two-error fix #2: default 分支原来只返回 "MPV Playback Error"，丢掉了
    // errorCode 与原始 message，截图里永远无详情、无法定位。二选一的结论：走
    // provider 这一条，不走 PlayerManager.onError 记日志那条——get() 拿到的是
    // 完整的 PlaybackException（errorCode＋message 都在），直接在这里带码；
    // 文案本身就是用户看到的报错，带码才有诊断价值。已处理的码分支一字不动。
    // "No media item"（#5 prepareCurrentItem，错码 1000）给专属第二行，不让
    // 它淹没在通用 default 文案里；有 message 时走 R3 格式、码由 MPV: 后的
    // message 自带 [mpv error N]；无 message 时仍带 (code=…)。
    // X-2 合并：R3 格式为主，保留 #2 两点。
    private String defaultError(PlaybackException e) {
        if ("No media item".equals(e.getMessage())) return "MPV Playback Error\nNo media item (code=" + e.errorCode + ")";
        String message = e.getMessage();
        if (message == null || message.isEmpty()) return "MPV Playback Error (code=" + e.errorCode + ")";
        return "MPV Playback Error\nMPV:" + truncate(message);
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
