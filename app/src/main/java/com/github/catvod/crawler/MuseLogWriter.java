package com.github.catvod.crawler;

import android.os.Handler;
import android.os.HandlerThread;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 5.8.15: 环形落盘精简版（照抄 BD MuseLogWriter，阈值以 BD tree_6340 smali 为准逐行核实）。
 *
 * 已核实阈值（BD smali 行号）：队列 2000（init :203）；刷盘——累计 500 行
 * 或距上次刷盘 5000ms（flushIfDue :84/:101）；写线程每次 take 1 行＋drainTo 99
 * 行（run :1143）；BufferedWriter 缓冲 8192（run :1195）；单文件超 2MB 轮转
 * （run :1210，0x200000）；读段窗口最近 30 分钟（readSegment :526，0x1b7740）；
 * 文件 muse_log_current.txt＋_1/_2/_3 四文件轮转（rotate :967）。
 *
 * 与 BD 的两处有意偏差（见 BUILD_5815）：
 * 1. 写盘线程与 flushNow() 共用 WRITE_LOCK——BD 原版两者可能同时写同一
 *    BufferedWriter（BD BUILD §7 O1 注记的 pre-existing 竞态），本版收掉。
 * 2. museKeepLine 除 BD 的 "[MM-dd ...]" 行首外，另认 logcat threadtime 行首
 *    "MM-dd HH:mm:ss.SSS"（LogSession.append 喂进来的就是此格式）；BD 的
 *    "[1.9." 旧版探针行过滤是 BD 专属，NBD 无此种行，不搬。
 */
public final class MuseLogWriter implements Runnable {

    private static final int QUEUE_CAPACITY = 2000;
    private static final int FLUSH_LINES = 500;
    private static final long FLUSH_INTERVAL_MS = 5000;
    private static final int DRAIN_BATCH = 99;
    private static final int WRITER_BUFFER = 8192;
    private static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    private static final long WINDOW_MS = 1_800_000;
    private static final int MAX_SEGMENT_LINES = 5000;
    private static final String TS_FORMAT = "MM-dd HH:mm:ss.SSS";

    private static final String CURRENT = "muse_log_current.txt";
    private static final String ROTATE_1 = "muse_log_1.txt";
    private static final String ROTATE_2 = "muse_log_2.txt";
    private static final String ROTATE_3 = "muse_log_3.txt";

    private static final Object WRITE_LOCK = new Object();

    private static File sDir;
    private static File sCurrent;
    private static ArrayBlockingQueue<String> sQueue;
    private static BufferedWriter sWriter;
    private static MuseLogWriter sInstance;
    private static boolean sStarted;
    private static boolean sFullExport;
    private static int sCount;
    private static int sOverflow;
    private static long sLastFlush;
    private static String sWindowCutoff;
    private static int sWindowDropped;
    private static boolean sWindowPrevDrop;
    private static String sFirstTs;
    private static String sLastTs;

    private MuseLogWriter() {
    }

    public static synchronized void init(File dir) {
        if (sStarted || dir == null) return;
        sDir = dir;
        sDir.mkdirs();
        sQueue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
        sInstance = new MuseLogWriter();
        sStarted = true;
        HandlerThread thread = new HandlerThread("MuseLogWriter");
        thread.start();
        new Handler(thread.getLooper()).post(sInstance);
    }

    /** 唯一接线点由 LogSession.append() 调用；只做内存入队，绝不做同步 IO。 */
    public static void offer(String line) {
        if (line == null || sQueue == null) return;
        if (!sQueue.offer(line)) sOverflow++;
    }

    public static int getOverflow() {
        return sOverflow;
    }

    public static boolean isFullExport() {
        return sFullExport;
    }

    /** 进程内静态，默认关，每次启动复位（BD MuseLogBoard 注释原话）。 */
    public static void setFullExport(boolean value) {
        sFullExport = value;
    }

    public static int getWindowDropped() {
        return sWindowDropped;
    }

    public static String getFirstTs() {
        return sFirstTs;
    }

    public static String getLastTs() {
        return sLastTs;
    }

    public static void flushIfDue() {
        if (sCount >= FLUSH_LINES) {
            flushNow();
            return;
        }
        if (System.currentTimeMillis() - sLastFlush >= FLUSH_INTERVAL_MS) flushNow();
    }

    public static void flushNow() {
        synchronized (WRITE_LOCK) {
            if (sWriter == null) return;
            try {
                if (sQueue != null) {
                    List<String> drained = new ArrayList<>();
                    sQueue.drainTo(drained, 99);
                    for (String line : drained) {
                        sWriter.write(line);
                        sWriter.write('\n');
                    }
                }
                sWriter.flush();
                sCount = 0;
                sLastFlush = System.currentTimeMillis();
            } catch (Exception ignored) {
            }
        }
    }

    public static void closeQuietly() {
        synchronized (WRITE_LOCK) {
            if (sWriter == null) return;
            try {
                sWriter.close();
            } catch (Exception ignored) {
            }
            sWriter = null;
        }
    }

    public static void rotate() {
        closeQuietly();
        if (sDir == null) return;
        new File(sDir, ROTATE_3).delete();
        new File(sDir, ROTATE_2).renameTo(new File(sDir, ROTATE_3));
        new File(sDir, ROTATE_1).renameTo(new File(sDir, ROTATE_2));
        new File(sDir, CURRENT).renameTo(new File(sDir, ROTATE_1));
        sCurrent = new File(sDir, CURRENT);
    }

    /** 最近 30 分钟落盘段（全量开关开时全放行）；返回段文本，行数上限 5000。
     * 5.8.18.4: 上限留给最新行——先按窗口全量过滤（旧→新，窗口守门语义不变），
     * 再只留最后 5000 行；旧行不再先占满上限（旧版按 ROTATE_3→CURRENT 顺序边读边截，
     * 旧行先占满 5000 行，最新行永远进不来）。 */
    public static String readSegment() {
        flushNow();
        sWindowCutoff = new SimpleDateFormat(TS_FORMAT, Locale.getDefault())
                .format(new Date(System.currentTimeMillis() - WINDOW_MS));
        sWindowDropped = 0;
        sWindowPrevDrop = false;
        sFirstTs = null;
        sLastTs = null;
        List<String> kept = new ArrayList<>();
        if (sDir != null) {
            readFile(new File(sDir, ROTATE_3), kept);
            readFile(new File(sDir, ROTATE_2), kept);
            readFile(new File(sDir, ROTATE_1), kept);
            readFile(new File(sDir, CURRENT), kept);
        }
        if (kept.size() > MAX_SEGMENT_LINES) {
            kept = new ArrayList<>(kept.subList(kept.size() - MAX_SEGMENT_LINES, kept.size()));
        }
        StringBuilder sb = new StringBuilder();
        sFirstTs = null;
        sLastTs = null;
        for (String line : kept) {
            sb.append(line).append('\n');
            noteLine(line);
        }
        return sb.toString();
    }

    private static void readFile(File file, List<String> kept) {
        if (!file.exists()) return;
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!museKeepLine(line)) continue;
                kept.add(line);
            }
        } catch (IOException ignored) {
        }
    }

    /** 窗口守门：全量全放行；窗口模式只留最近 30 分钟内的行；非时间戳行跟随上一行。 */
    static boolean museKeepLine(String line) {
        if (sFullExport) return true;
        if (line != null && line.length() >= 18) {
            String ts = timestampOf(line);
            if (ts != null) {
                if (sWindowCutoff != null && ts.compareTo(sWindowCutoff) < 0) {
                    sWindowDropped++;
                    sWindowPrevDrop = true;
                    return false;
                }
                sWindowPrevDrop = false;
                return true;
            }
        }
        return !sWindowPrevDrop;
    }

    /** 行首时间戳：BD 形 "[MM-dd HH:mm:ss.SSS]" 或 logcat threadtime 形 "MM-dd HH:mm:ss.SSS"（18 位）。
     * 5.8.18.4: threadtime 下标旧版全错（判 5=='-'、10==' '、13==':'，实际 5 是空格、10 是分钟个位、
     * 13 是秒个位），substring(0,19) 还多含一位空格，导致所有行都返回 null、窗口守门全死；
     * 现按 2=='-'、5==' '、8==':'、11==':'、14=='.' 判，取 substring(0,18)。BD 分支保持不动。 */
    private static String timestampOf(String line) {
        if (line.charAt(0) == '[' && line.length() >= 20 && Character.isDigit(line.charAt(1))) {
            return line.substring(1, 20);
        }
        if (line.length() >= 18 && Character.isDigit(line.charAt(0)) && line.charAt(2) == '-'
                && line.charAt(5) == ' ' && line.charAt(8) == ':' && line.charAt(11) == ':'
                && line.charAt(14) == '.') {
            return line.substring(0, 18);
        }
        return null;
    }

    private static void noteLine(String line) {
        if (line.length() < 18) return;
        String ts = timestampOf(line);
        if (ts == null) return;
        if (sFirstTs == null) sFirstTs = ts;
        sLastTs = ts;
    }

    /** 5.8.18.5: 行首时间戳公开读口（供 MuseLogExport 环过滤用）；空行／短行返回 null，不抛。 */
    public static String timestampOfLine(String line) {
        if (line == null || line.length() < 18) return null;
        return timestampOf(line);
    }

    /** 5.8.18.5: 导出时刻前 30 分钟的窗口 cutoff（与 readSegment 同口径，供内存环过滤用）。 */
    public static String windowCutoffNow() {
        return new SimpleDateFormat(TS_FORMAT, Locale.getDefault())
                .format(new Date(System.currentTimeMillis() - WINDOW_MS));
    }

    /**
     * 5.8.18.5: 无状态窗口过滤（供 MuseLogExport 内存环用，与 readSegment 落盘段同口径、
     * 同规则：带时间戳行早于 cutoff 即丢；无时间戳行跟随上一行）。
     * 就地过滤列表并返回丢弃行数；不碰 sWindow* 静态计数，落盘段的丢弃数不被环污染。
     */
    public static int filterWindowInPlace(List<String> lines, String cutoff) {
        boolean prevDrop = false;
        int dropped = 0;
        List<String> kept = new ArrayList<>();
        for (String line : lines) {
            String ts = timestampOfLine(line);
            if (ts != null) {
                if (cutoff != null && ts.compareTo(cutoff) < 0) {
                    dropped++;
                    prevDrop = true;
                    continue;
                }
                prevDrop = false;
                kept.add(line);
            } else if (!prevDrop) {
                kept.add(line);
            }
        }
        lines.clear();
        lines.addAll(kept);
        return dropped;
    }

    @Override
    public void run() {
        if (sDir == null) return;
        sCurrent = new File(sDir, CURRENT);
        sLastFlush = System.currentTimeMillis();
        sCount = 0;
        while (true) {
            try {
                if (sQueue == null) return;
                String first = sQueue.poll(FLUSH_INTERVAL_MS, TimeUnit.MILLISECONDS);
                if (first == null) {
                    // 5.8.18.5: 与行到来无关的定时刷盘——流静下来时 poll 超时即 flushNow()，
                    // 尾巴（不足 500 行）不再滞留 8KB 缓冲等下一批行；旧版堵在 take() 上永不看表，
                    // 24 行尾巴随旧进程一起丢（见 NBD_LOGFEED_AND_CONFIG_20261129 §1.3）。
                    flushNow();
                    continue;
                }
                List<String> batch = new ArrayList<>();
                batch.add(first);
                sQueue.drainTo(batch, DRAIN_BATCH);
                synchronized (WRITE_LOCK) {
                    if (sWriter != null && sCurrent != null && sCurrent.length() > MAX_FILE_BYTES) rotate();
                    if (sWriter == null) {
                        if (sCurrent == null) return;
                        sWriter = new BufferedWriter(new FileWriter(sCurrent, true), WRITER_BUFFER);
                    }
                    for (String line : batch) {
                        sWriter.write(line);
                        sWriter.write('\n');
                    }
                    sCount += batch.size();
                    if (sOverflow > 0) {
                        sWriter.write("logwriter overflow dropped " + sOverflow + '\n');
                        sOverflow = 0;
                    }
                }
                flushIfDue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ignored) {
            }
        }
    }
}
