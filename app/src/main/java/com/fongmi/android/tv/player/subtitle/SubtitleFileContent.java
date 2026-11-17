package com.fongmi.android.tv.player.subtitle;

import android.net.Uri;
import android.util.Log;

import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.text.SubtitleContent;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.text.DefaultSubtitleContentLoader;
import androidx.media3.mpvplayer.MpvSubtitleContentLoader;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.player.exo.ExoUtil;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.UriUtil;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Set;

public final class SubtitleFileContent implements MpvSubtitleContentLoader {

    private static final String TAG = SubtitleFileContent.class.getSimpleName();
    private static final Set<String> SUPPORTED_SCHEMES = Set.of("file", "content", "http", "https");

    // Two-error fix #7：字幕 URL 的 scheme 校验（与 #3 同口径）。MpvPlayerEngine.addSubtitle
    // 在把字幕交给播放器之前也调这里，schemeless 的字幕直接跳过、不进 DefaultDataSource。
    public static boolean isSupportedScheme(String url) {
        return SUPPORTED_SCHEMES.contains(UriUtil.scheme(url));
    }

    @Override
    public SubtitleContent load(MediaItem item, Uri uri, Format format) throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        if (!SUPPORTED_SCHEMES.contains(UriUtil.scheme(uri))) {
            Log.w(TAG, "Two-error #7 skipping subtitle with unsupported scheme: " + uri);
            return SubtitleContent.UNSUPPORTED;
        }
        DataSource.Factory factory = new DefaultDataSource.Factory(App.get(), new OkHttpDataSource.Factory(OkHttp.player()).setDefaultRequestProperties(ExoUtil.extractHeaders(item)));
        // Two-error fix #7：字幕文件加载失败（ENOENT 等）只记日志、不抛错——字幕
        // 丢了不能变成全屏报错、中断播放。线程中断照常抛出，不吞。
        try {
            return new DefaultSubtitleContentLoader(factory).load(item, uri, format);
        } catch (InterruptedIOException e) {
            throw e;
        } catch (IOException e) {
            Log.w(TAG, "Two-error #7 subtitle load failed, skipping: " + uri, e);
            return SubtitleContent.UNSUPPORTED;
        }
    }
}
