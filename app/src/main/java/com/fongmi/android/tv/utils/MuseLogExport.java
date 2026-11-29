package com.fongmi.android.tv.utils;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.player.PlaybackLog;
import com.fongmi.android.tv.player.PlayerDebugSnapshot;
import com.fongmi.android.tv.player.PlayerManager;
import com.fongmi.android.tv.server.LogSession;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.service.PlaybackService;
import com.github.catvod.crawler.DebugLogStore;
import com.github.catvod.crawler.MuseLogWriter;
import com.github.catvod.utils.Task;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 5.8.15: 日志导出组装＋分享器（新增）。
 *
 * 一份 MuseNBD_log_<时间>.txt，三段拼：头（BUILD_TAG＋版本／设备）＋诊断段
 * （PlaybackLog＋PlayerDebugSnapshot 现成 JSON）＋日志段（落盘最近 30 分钟＋
 * LogSession 内存环补位）。全部过脱敏正则。
 *
 * 脱敏照抄 BD MuseErrorLog 的 5 条正则与替换串（URLQ 先过、留 host 去 path；
 * 其余 4 条值部替为 $1***）。不抄 scrub() 末尾的换行→空格——导出是多行文本。
 *
 * 红线：
 * - 只读 PlaybackLog.getLastError()（深拷贝不清空），绝不调 ExoPlaybackLog.snapshot()
 *  （读后清空 lastError，会与 /log/info 抢读互清）。
 * - 导出绝不停用户正在用的 LAN 会话：会话已在跑时只读不 stop；未跑时不再临时
 *   start()（5.8.18.5：直接读一次 logcat，不建会话），读完不碰他人会话。
 */
public final class MuseLogExport {

    private static final Pattern URLQ = Pattern.compile("(?i)https?://([^/\\s\"]+)(/[^\\s\"?]*)?");
    private static final Pattern SENS = Pattern.compile("(?i)([?&](?:token|key|auth|sign)=)[^&\\s\"\\']*");
    private static final Pattern SENS2 = Pattern.compile("(?i)((?:access[_-]?token|refresh[_-]?token|api[_-]?key|token|auth|password|passwd|secret)[=:][\"']?)[^&\\s\"\\\\',;]*");
    private static final Pattern SENS3 = Pattern.compile("(?i)((?:Cookie|Authorization):\\s*)[^\\r\\n]*");
    private static final Pattern SENS4 = Pattern.compile("(?i)((\"(?:access[_-]?token|refresh[_-]?token|api[_-]?key|password|passwd|secret|token|key|auth|sign)\"\\s*:\\s*\"))[^\"]*");

    /** 5.8.18.5: 直接读 logcat 一次的上限（-t 500 只 dump 即退；超时未退则取已读到的行返回）。 */
    private static final long DIRECT_LOGCAT_TIMEOUT_MS = 5000;

    /** 5.8.18.5: 环诊断快照（logSection 内写、buildExportText 头内读；导出头自带 S2 判别式）。 */
    private static boolean sRingSessionRunning;
    private static String sRingError = "";
    private static int sRingRawLines;
    private static boolean sRingSawMain;
    private static int sRingWindowDropped;

    private MuseLogExport() {
    }

    public static String ts() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
    }

    public static String desensitize(String text) {
        if (text == null) return "";
        String out = URLQ.matcher(text).replaceAll("$1");
        out = SENS.matcher(out).replaceAll("$1***");
        out = SENS2.matcher(out).replaceAll("$1***");
        out = SENS3.matcher(out).replaceAll("$1***");
        out = SENS4.matcher(out).replaceAll("$1***");
        return out;
    }

    /** 后台线程组装＋写盘，主线程弹分享面板；失败只 toast，不抛。 */
    public static void exportAndShare(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        Task.execute(() -> {
            try {
                File file = new File(App.get().getCacheDir(), "MuseNBD_log_" + ts() + ".txt");
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(buildExportText().getBytes(StandardCharsets.UTF_8));
                }
                Uri uri = FileUtil.getShareUri(file);
                App.post(() -> share(activity, uri));
            } catch (Exception e) {
                App.post(() -> Notify.show(R.string.log_export_fail));
            }
        });
    }

    private static void share(Activity activity, Uri uri) {
        try {
            if (activity.isFinishing()) return;
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, "MuseNBD 日志");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(getChooser(intent));
            Notify.show(R.string.log_export_ready);
        } catch (Exception e) {
            Notify.show(R.string.log_export_fail);
        }
    }

    /** 照抄 PlaybackIntent.getChooser：chooser 里排除自身包。 */
    private static Intent getChooser(Intent intent) {
        List<ComponentName> components = new ArrayList<>();
        for (ResolveInfo info : App.get().getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(App.get().getPackageName())) components.add(new ComponentName(pkg, info.activityInfo.name));
        }
        return Intent.createChooser(intent, App.get().getString(R.string.log_share))
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, components.toArray(new ComponentName[0]));
    }

    static String buildExportText() {
        // 5.8.18.5: 日志段先跑——环诊断快照（会话是否在跑／getError／回放原始行数／
        // 是否见过 beginning of main／环窗口外丢弃数）由 logSection 写好，头里才能印出来。
        String log = logSection();
        StringBuilder sb = new StringBuilder();
        sb.append("MuseNBD 日志 ").append(DebugLogStore.getBuildTag()).append('\n');
        sb.append("导出时间：").append(ts()).append('\n');
        sb.append("版本：").append(BuildConfig.VERSION_NAME).append(" (vc ").append(BuildConfig.VERSION_CODE).append(')').append('\n');
        sb.append("设备：").append(Util.getDeviceName()).append('\n');
        sb.append("系统：Android ").append(Build.VERSION.RELEASE).append(" (sdk ").append(Build.VERSION.SDK_INT).append(')').append('\n');
        sb.append("ABI：").append(String.join(", ", Build.SUPPORTED_ABIS)).append('\n');
        sb.append("包名：").append(App.get().getPackageName()).append('\n');
        // 5.8.18.5: 导出自带喂入诊断（S2 判别式，四项齐了不用再猜：会话是否在跑、getError()、
        // 回放前环的原始行数、环里是否出现过 "--------- beginning of main"、环窗口外丢弃数）。
        sb.append("日志喂入诊断：LogSession在跑=").append(sRingSessionRunning ? "是" : "否")
                .append(" getError=").append(sRingError.isEmpty() ? "（无）" : sRingError)
                .append(" 环回放原始=").append(sRingRawLines).append("行")
                .append(" 含beginning of main=").append(sRingSawMain ? "是" : "否")
                .append(" 环窗口外丢弃=").append(sRingWindowDropped).append("行\n");
        sb.append("\n== 诊断 ==\n");
        sb.append(diagnosticSection());
        sb.append("\n== 日志（最近 30 分钟） ==\n");
        sb.append(log);
        return desensitize(sb.toString());
    }

    private static String diagnosticSection() {
        StringBuilder sb = new StringBuilder();
        PlayerManager manager = currentPlayer();
        try {
            JsonObject playbackLog = PlaybackLog.capture(manager);
            sb.append("playbackLog=").append(playbackLog == null ? "（无）" : playbackLog.toString()).append('\n');
        } catch (Exception e) {
            sb.append("playbackLog=（采集失败：").append(e.getMessage()).append("）\n");
        }
        try {
            JsonObject lastError = PlaybackLog.getLastError();
            sb.append("lastPlaybackError=").append(lastError == null ? "（无）" : lastError.toString()).append('\n');
        } catch (Exception e) {
            sb.append("lastPlaybackError=（采集失败：").append(e.getMessage()).append("）\n");
        }
        try {
            PlayerDebugSnapshot snap = PlayerDebugSnapshot.capture(manager);
            sb.append("snapshot: engine=").append(snap.engine)
                    .append(" title=").append(snap.title)
                    .append(" url=").append(snap.url)
                    .append(" progress=").append(snap.progress)
                    .append(" speed=").append(snap.speed)
                    .append(" buffered=").append(snap.buffered)
                    .append(" netSpeed=").append(snap.netSpeed)
                    .append(" decoder=").append(snap.decoder)
                    .append(" output=").append(snap.output)
                    .append(" size=").append(snap.size)
                    .append(" frameRate=").append(snap.frameRate)
                    .append(" cache=").append(snap.cache)
                    .append(" avsync=").append(snap.avsync)
                    .append(" dropCount=").append(snap.dropCount)
                    .append(" state=").append(snap.state)
                    .append(" lastError=").append(snap.lastError).append('\n');
        } catch (Exception e) {
            sb.append("snapshot=（采集失败：").append(e.getMessage()).append("）\n");
        }
        return sb.toString();
    }

    private static PlayerManager currentPlayer() {
        try {
            PlaybackService service = Server.get().getService();
            return service == null ? null : service.player();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String logSection() {
        StringBuilder sb = new StringBuilder();
        String disk = "";
        try {
            disk = MuseLogWriter.readSegment();
        } catch (Exception ignored) {
        }
        int diskLines = disk.isEmpty() ? 0 : disk.split("\n").length;
        sb.append("落盘段：").append(diskLines).append(" 行");
        if (diskLines > 0) sb.append("（").append(MuseLogWriter.getFirstTs()).append(" ～ ").append(MuseLogWriter.getLastTs()).append("）");
        sb.append("，窗口外丢弃 ").append(MuseLogWriter.getWindowDropped()).append(" 行，队列溢出 ").append(MuseLogWriter.getOverflow()).append(" 行\n");
        sb.append(disk);
        List<String> ring = readRingLines();
        // 5.8.18.5: 环诊断快照（回放前原始行数、是否见过 beginning of main）＋窗口过滤
        // （与落盘段同口径：导出时刻前 30 分钟，MuseLogWriter.filterWindowInPlace）。
        sRingRawLines = ring.size();
        sRingSawMain = false;
        for (String line : ring) {
            if (line.contains("--------- beginning of main")) {
                sRingSawMain = true;
                break;
            }
        }
        sRingWindowDropped = MuseLogWriter.filterWindowInPlace(ring, MuseLogWriter.windowCutoffNow());
        Set<String> diskSet = new HashSet<>();
        if (!disk.isEmpty()) for (String line : disk.split("\n")) diskSet.add(line);
        int added = 0;
        StringBuilder ringSb = new StringBuilder();
        for (String line : ring) {
            if (diskSet.contains(line)) continue;
            ringSb.append(line).append('\n');
            added++;
        }
        sb.append("内存环补位：").append(added).append(" 行（已去重落盘段重叠行，窗口外丢弃 ").append(sRingWindowDropped).append(" 行）\n");
        sb.append(ringSb);
        if (diskLines == 0 && added == 0) sb.append("（暂无日志：落盘只在 LAN 日志会话期间写入；导出直接读 logcat，未带回任何行）\n");
        return sb.toString();
    }

    /**
     * 读 LogSession 内存环；会话在跑只读不 stop，未跑则直接读一次 logcat（不启动会话）。
     * 5.8.18.5: 导出不再依赖会话——旧版未跑时临时 start()，回放只来自临时会话且读完即停，
     * 自 09:25:25 之后再没喂过盘；现直接读 logcat，LAN /log 会话本身的行为一字不动。
     */
    private static List<String> readRingLines() {
        try {
            LogSession session = LogSession.get();
            sRingSessionRunning = session.isRunning();
            sRingError = session.getError();
            if (sRingSessionRunning) return readSessionRing(session);
            return readLogcatOnce();
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    /** 会话在跑：只读不 stop（旧 readRingLines 的会话分支，原样保留）。 */
    private static List<String> readSessionRing(LogSession session) {
        List<String> lines = new ArrayList<>();
        String code = "";
        try {
            code = session.getCode();
            if (code.isEmpty()) return lines;
            String cursor = null;
            while (true) {
                LogSession.Snapshot snap = session.read(code, cursor);
                for (LogSession.Line line : snap.lines()) lines.add(line.text());
                if (!snap.backlog()) break;
                cursor = String.valueOf(snap.next());
            }
        } catch (Exception ignored) {
        }
        return lines;
    }

    /**
     * 5.8.18.5: 无会话时导出直接读一次 logcat（-t 500 只 dump 即退，不跟随、不建会话；
     * 500 与 LogSession.INITIAL_TAIL_LINES 同值）。
     * 读线程加 5 秒 join 上限：logcat 正常数百毫秒即退；超时则取已读到的行返回，
     * 读线程置 daemon 不卡导出。读到的每行都 offer 进 MuseLogWriter
     * （保持旧临时会话“导出喂落盘”的副作用）。
     */
    private static List<String> readLogcatOnce() {
        List<String> lines = Collections.synchronizedList(new ArrayList<>());
        Thread reader = new Thread(() -> {
            Process process = null;
            try {
                process = new ProcessBuilder("/system/bin/logcat", "-b", "main", "-b", "system", "-b", "crash",
                        "-v", "threadtime", "-t", "500", "*:V")
                        .redirectErrorStream(true).start();
                try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = in.readLine()) != null) {
                        lines.add(line);
                        MuseLogWriter.offer(line);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (process != null) process.destroy();
            }
        }, "MuseLogcatOnce");
        reader.setDaemon(true);
        reader.start();
        try {
            reader.join(DIRECT_LOGCAT_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new ArrayList<>(lines);
    }
}
