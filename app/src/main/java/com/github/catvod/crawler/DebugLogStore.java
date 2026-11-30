package com.github.catvod.crawler;

import android.content.Context;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedList;
import java.util.Locale;

/**
 * 5.8.15: NBD 日志中枢精简版（对标 BD DebugLogStore，只搬环＋版本串，不搬探针）。
 *
 * BD 全树埋点（add/d/e/muse* 遍布各链路）在 NBD 没有调用方，搬了也是死代码，
 * 故本版只留：4000 行／200 万字符内存环、BUILD_TAG 版本串、init 落盘目录。
 * 落盘的唯一写源是 LogSession.append() -> MuseLogWriter.offer()，见 MuseLogWriter。
 */
public final class DebugLogStore {

    /** 与版号同升；复核必查：成品 dex 里新串恰 1 次、旧串 0 次（63.35 教训）。 */
    public static final String BUILD_TAG = "5.8.18.11-diag-20261130";

    private static final int MAX_LINES = 4000;
    private static final int MAX_CHARS = 2_000_000;
    private static final SimpleDateFormat FORMAT = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault());

    private static final LinkedList<String> LOGS = new LinkedList<>();
    private static int totalChars;
    private static int droppedTotal;
    private static boolean enabled;
    private static boolean started;

    private DebugLogStore() {
    }

    public static synchronized void init(Context context) {
        if (started || context == null) return;
        started = true;
        try {
            File dir = new File(context.getFilesDir(), "muse_logs");
            MuseLogWriter.init(dir);
            enabled = true;
        } catch (Exception ignored) {
            enabled = false;
        }
    }

    public static synchronized void add(String tag, String msg) {
        if (!enabled) return;
        String line = "[" + FORMAT.format(new Date()) + "] " + tag + ": " + msg;
        LOGS.addLast(line);
        totalChars += line.length();
        while (LOGS.size() > MAX_LINES || totalChars > MAX_CHARS) {
            String removed = LOGS.removeFirst();
            totalChars -= removed.length();
            droppedTotal++;
        }
    }

    public static synchronized String getLogsText() {
        StringBuilder sb = new StringBuilder();
        sb.append("muse_overflow=").append(droppedTotal).append('\n');
        for (String line : LOGS) sb.append(line).append('\n');
        return sb.toString();
    }

    public static String getBuildTag() {
        return BUILD_TAG;
    }

    public static synchronized int getDroppedTotal() {
        return droppedTotal;
    }

    public static synchronized int size() {
        return LOGS.size();
    }

    public static synchronized void clear() {
        LOGS.clear();
        totalChars = 0;
    }

    public static synchronized boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        enabled = value;
    }
}
