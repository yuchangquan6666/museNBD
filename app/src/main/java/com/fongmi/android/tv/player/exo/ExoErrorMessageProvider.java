package com.fongmi.android.tv.player.exo;

import androidx.media3.common.PlaybackException;
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException;

import com.github.catvod.Proxy;

import java.nio.charset.StandardCharsets;

public class ExoErrorMessageProvider {

    public String get(PlaybackException e) {
        return switch (e.errorCode) {
            case PlaybackException.ERROR_CODE_TIMEOUT -> "Timeout";
            case PlaybackException.ERROR_CODE_UNSPECIFIED -> "Unspecified: " + causeChain(e) + "\n" + stackFrames(e);
            case PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK -> "Failed Runtime Check: " + causeChain(e) + "\n" + stackFrames(e);
            case PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> "IO Unspecified";
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> httpError(e);
            case PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> "Invalid HTTP Content Type";
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Network Connection Failed";
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Network Connection Timeout";
            case PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> "Read Position Out Of Range";
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "Manifest Malformed";
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "Container Malformed";
            case PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "Manifest Unsupported";
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED -> "Container Unsupported";
            case PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "Decoder Init Failed";
            case PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED -> "Decoder Query Failed";
            case PlaybackException.ERROR_CODE_DECODING_FAILED -> "Decoding Failed";
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Decoding Format Unsupported";
            case PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED -> "Decoding Resources Reclaimed";
            case PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "Decoding Format Exceeds Capabilities";
            case PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> "Audio Track Init Failed";
            case PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> "Audio Track Write Failed";
            case PlaybackException.ERROR_CODE_DRM_UNSPECIFIED -> "DRM Unspecified";
            case PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR -> "DRM System Error";
            case PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR -> "DRM Content Error";
            case PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED -> "DRM Device Revoked";
            case PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED -> "DRM License Expired";
            case PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED -> "DRM Provisioning Failed";
            case PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION -> "DRM Disallowed Operation";
            case PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED -> "DRM License Acquisition Failed";
            default -> e.getErrorCodeName() + ": " + causeChain(e) + "\n" + stackFrames(e);
        };
    }

    // A10 诊断：把 Failed Runtime Check 的底层 cause 链拼进显示文案（类名 + message），
    // 截图即可看到真正的异常；只改文案，不改播放逻辑。
    // A14：UNSPECIFIED 与 default 两支同样拼 causeChain（A12 验单三条标准片全报
    // ERROR_CODE_UNSPECIFIED，只返字面量 "Unspecified" 拿不到底层错）。
    private static String causeChain(PlaybackException e) {
        StringBuilder chain = new StringBuilder();
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (chain.length() > 0) chain.append(" <- ");
            chain.append(cause.getClass().getSimpleName());
            String message = cause.getMessage();
            if (message != null && !message.isEmpty()) {
                String text = message.replaceAll("\\s+", " ").trim();
                chain.append(": ").append(text, 0, Math.min(text.length(), 200));
            }
            if (chain.length() >= 600) break;
        }
        return chain.length() == 0 ? "no cause" : chain.toString();
    }

    // A15 堆栈诊断：取底层 cause（NPE）的堆栈前 5 帧，短格式，每帧一行；无 cause 或无堆栈时返标记，不抛错。
    private static String stackFrames(PlaybackException e) {
        Throwable cause = e.getCause();
        if (cause == null) return "no cause";
        StackTraceElement[] frames = cause.getStackTrace();
        if (frames == null || frames.length == 0) return "no stack";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(frames.length, 5); i++) {
            if (i > 0) sb.append('\n');
            String cls = frames[i].getClassName();
            sb.append(cls.substring(cls.lastIndexOf('.') + 1))  // 短类名
              .append('.').append(frames[i].getMethodName())
              .append(':').append(frames[i].getLineNumber());
        }
        return sb.toString();
    }

    private String httpError(PlaybackException e) {
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (!(cause instanceof InvalidResponseCodeException error)) continue;
            String message = "HTTP " + error.responseCode;
            String detail = proxyMessage(error);
            return detail.isEmpty() ? message : message + ": " + detail;
        }
        return "Bad HTTP Status";
    }

    private String proxyMessage(InvalidResponseCodeException error) {
        if (!error.dataSpec.uri.toString().startsWith(Proxy.getUrl(true) + "?")) return "";
        boolean marked = error.headerFields.entrySet().stream().anyMatch(entry -> "X-TV-Proxy-Error".equalsIgnoreCase(entry.getKey()) && entry.getValue().contains("1"));
        boolean plain = error.headerFields.entrySet().stream().anyMatch(entry -> "Content-Type".equalsIgnoreCase(entry.getKey()) && entry.getValue().stream().anyMatch(value -> "text/plain".equalsIgnoreCase(value.split(";", 2)[0].trim())));
        if (!marked || !plain) return "";
        String message = new String(error.responseBody, 0, Math.min(error.responseBody.length, 1024), StandardCharsets.UTF_8).replaceAll("https?://\\S+", "[URL]").replaceAll("\\s+", " ").trim();
        return message.substring(0, Math.min(message.length(), 240));
    }
}
