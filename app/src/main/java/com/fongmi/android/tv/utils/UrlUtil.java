package com.fongmi.android.tv.utils;

import android.net.Uri;

import com.fongmi.android.tv.server.Server;
import com.github.catvod.utils.UriUtil;
import com.google.common.net.HttpHeaders;

public class UrlUtil {

    private static final String WEBVIEW_PREFIX = "webview://";

    public static boolean isWebView(String url) {
        return url != null && url.regionMatches(true, 0, WEBVIEW_PREFIX, 0, WEBVIEW_PREFIX.length());
    }

    public static String unwrapWebView(String url) {
        return isWebView(url) ? url.substring(WEBVIEW_PREFIX.length()) : "";
    }

    // Two-error fix #6: 直接返回原 file:// 绝对路径，删掉相对化改写。旧写法
    // 把 app 根目录下的绝对路径改成 "file://" + 相对路径，DefaultDataSource
    // 会把 authority 段当主机名、按相对路径开，FileDataSource 必 ENOENT——
    // 正是 23:19 FILE_NOT_FOUND 的裸名形态。全树唯一调用方是
    // ExternalPlayback.startFile（直播 .m3u 经 FileChooser.getFileUri 取到
    // 的 file:// Uri），它要的就是一个能直接播的绝对 URL，无任何调用方依赖
    // 相对化行为（grep toLocalUrl 全树仅定义＋这一处）。
    public static String toLocalUrl(Uri uri) {
        return uri.toString();
    }

    public static String convert(String url) {
        String scheme = UriUtil.scheme(url);
        String prefix = scheme + "://";
        return switch (scheme) {
            case "assets" -> url.replace(prefix, Server.get().getAddress("/"));
            case "proxy" -> url.replace(prefix, Server.get().getAddress("/proxy?"));
            case "file" -> Server.get().getAddress("/file/") + encodeFilePath(url.substring((prefix).length()));
            default -> url;
        };
    }

    // 5.8.18.7: file:// 中文路径双重编码修法（5.8.18.6 返工）。存量地址已是 %E5%8F%8C%E6%8B%BC 形，
    // 旧写法直接 Uri.encode 会把 % 再编成 %25，Nano 只解一次，到 Local.getFile
    // 的路径里目录名成字面 "%E5%8F%8C%E6%8B%BC" → 404。先 Uri.decode 归一成
    // 明文再 Uri.encode，单次编码；已编码形与未编码原始中文形同归一结果；
    // 纯 ASCII 地址 decode/encode 均为恒等，与旧版输出一字同。
    // 哨兵回退（真实生效，不靠 decode 抛错）：Uri.decode = UriCodec.decode(...,
    // throwOnFailure=false)，非法 % 序列永不抛错，而是写 U+FFFD 并把 % 连同后
    // 2 字符整个吞掉；合法 %XX 拼不出合法 UTF-8（如字面 %E5）同样解出 U+FFFD。
    // 故 decode 后若出现原串没有的 U+FFFD，即按原串直接 Uri.encode（旧行为），
    // 裸 % 文件名（100%ZZ、50%OFF.json 等）与旧逻辑输出一字同，不崩、不丢字符。
    private static String encodeFilePath(String path) {
        String decoded = Uri.decode(path);
        if (decoded.indexOf('\uFFFD') != -1 && path.indexOf('\uFFFD') == -1) {
            return Uri.encode(path, "/");
        }
        return Uri.encode(decoded, "/");
    }

    public static String fixHeader(String key) {
        if (HttpHeaders.USER_AGENT.equalsIgnoreCase(key) || "ua".equalsIgnoreCase(key)) return HttpHeaders.USER_AGENT;
        if (HttpHeaders.REFERER.equalsIgnoreCase(key)) return HttpHeaders.REFERER;
        if (HttpHeaders.COOKIE.equalsIgnoreCase(key)) return HttpHeaders.COOKIE;
        return key;
    }
}
