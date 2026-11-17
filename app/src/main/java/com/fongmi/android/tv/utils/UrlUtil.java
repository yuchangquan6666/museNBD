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
            case "file" -> Server.get().getAddress("/file/") + Uri.encode(url.substring((prefix).length()), "/");
            default -> url;
        };
    }

    public static String fixHeader(String key) {
        if (HttpHeaders.USER_AGENT.equalsIgnoreCase(key) || "ua".equalsIgnoreCase(key)) return HttpHeaders.USER_AGENT;
        if (HttpHeaders.REFERER.equalsIgnoreCase(key)) return HttpHeaders.REFERER;
        if (HttpHeaders.COOKIE.equalsIgnoreCase(key)) return HttpHeaders.COOKIE;
        return key;
    }
}
