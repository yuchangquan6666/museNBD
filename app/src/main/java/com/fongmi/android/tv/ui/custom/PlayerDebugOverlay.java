package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.LinearLayoutCompat;

import com.fongmi.android.tv.player.PlayerDebugSnapshot;

import java.util.ArrayDeque;

import is.xyz.mpv.MPVLib;

/**
 * NBD 播放器调试浮层（自有 host 侧 HUD，与内置 PlayerDebugView 并存，不替代、不复用、不动它）。
 *
 * 只显示，不插手播放：本 View 及全部子 View 均 clickable=false／focusable=false，不拦截
 * 播放手势（点按仍透传给 mBinding.video 的触摸处理；日志区纵向拖动用于滚读日志，是浮层
 * 自身的滚动交互，不属于播放手势）。刷新由 VideoActivity 的 Clock 每 1 秒驱动，不另起
 * 线程、不建后台服务。
 *
 * 日志滚动区：内存环形缓冲 N=50 行，可见窗口约 12 行、可滚动。供数优先级 ① mpv 日志行
 * （MPVLib.addLogObserver）＞ ② 应用内事件行（浮层开关／新报错等，">>> " 前缀）。
 * 选 ① 的依据（AAR 字节码亲证）：LOG_OBSERVERS 是 CopyOnWriteArrayList，add／remove
 * 线程安全；MpvPlayer 自身也用同一机制注册 logObserverForwarder，多观察者是设计用法；
 * 但 MPVLib.logMessage 分发无 try/catch——本观察者体内全程 try/catch、只做同步入队，
 * 永不抛异常、不碰 View（回调在 mpv 原生日志线程，不在 UI 线程）。随浮层显示注册、
 * 隐藏／销毁时注销，不留静态引用。只收级别 <= 40（FATAL/ERROR/WARN/INFO）的行。
 */
public class PlayerDebugOverlay extends LinearLayoutCompat {

    private static final int MAX_LOG_LINES = 50;
    private static final int MAX_LOG_LINE_CHARS = 200;
    private static final int MAX_LOG_LEVEL = 40;
    private static final int VISIBLE_LOG_LINES = 12;

    private final TextView infoView;
    private final TextView errorView;
    private final TextView logView;
    private final ScrollView logScroll;
    private final ArrayDeque<String> logRing = new ArrayDeque<>();
    private final MPVLib.LogObserver mpvLogObserver = this::onMpvLog;
    private boolean mpvLogging;
    private String lastErrorText = "";
    private String lastLogText = "";

    public PlayerDebugOverlay(@NonNull Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(0xCC000000);
        int padding = dp(8);
        setPadding(padding, padding, padding, padding);
        setClickable(false);
        setFocusable(false);
        setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        infoView = createText(context, Color.WHITE);
        addView(infoView);

        errorView = createText(context, 0xFFFF8080);
        addView(errorView);

        logView = createText(context, 0xFFB0B0B0);
        logScroll = new ScrollView(context);
        logScroll.setClickable(false);
        logScroll.setFocusable(false);
        logScroll.setVerticalScrollBarEnabled(true);
        logScroll.addView(logView);
        int linePx = (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics());
        logScroll.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, linePx * VISIBLE_LOG_LINES));
        addView(logScroll);
    }

    private TextView createText(@NonNull Context context, int textColor) {
        TextView view = new TextView(context);
        view.setTextColor(textColor);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        view.setTypeface(Typeface.MONOSPACE);
        view.setClickable(false);
        view.setFocusable(false);
        view.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return view;
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    /** 每秒刷新一次（UI 线程调用）：更新信息区／报错行／日志区。 */
    public void refresh(@NonNull PlayerDebugSnapshot snapshot) {
        infoView.setText(buildInfo(snapshot));
        String error = snapshot.hasError ? snapshot.lastError : "（无）";
        if (!error.equals(lastErrorText)) {
            if (snapshot.hasError) addEventRow("报错：" + error);
            lastErrorText = error;
        }
        errorView.setText("报错：" + error);
        renderLog();
    }

    private String buildInfo(@NonNull PlayerDebugSnapshot snapshot) {
        StringBuilder info = new StringBuilder();
        info.append("标题：").append(snapshot.title).append('\n');
        info.append("引擎：").append(snapshot.engine).append("　URL：").append(snapshot.url).append('\n');
        info.append("视频编码：").append(snapshot.videoCodec).append("　音频编码：").append(snapshot.audioCodec).append('\n');
        info.append("硬解(请求/实际)：").append(snapshot.decoder).append(snapshot.decoderHardware ? "（硬解）" : "（软解）").append('\n');
        info.append("输出：").append(snapshot.output).append("　音频输出：").append(snapshot.audioOutput).append('\n');
        info.append("源尺寸：").append(snapshot.size).append("　像素格式：").append(snapshot.pixelFormat).append('\n');
        info.append("帧率：").append(snapshot.frameRate).append("　解码丢帧：").append(snapshot.dropCount).append("　音画差：").append(snapshot.avsync).append('\n');
        info.append("进度：").append(snapshot.progress).append("　速度：").append(snapshot.speed).append('\n');
        info.append("缓存余量：").append(snapshot.cache).append("　网速：").append(snapshot.netSpeed).append('\n');
        info.append("音频：").append(snapshot.audioInfo).append("　延迟：").append(snapshot.audioDelay).append('\n');
        info.append("状态：").append(snapshot.state);
        return info.toString();
    }

    /** 应用内事件行（浮层开关／新报错等），">>> " 前缀；UI 线程调用。 */
    public void addEventRow(@NonNull String row) {
        String line = ">>> " + row;
        if (line.length() > MAX_LOG_LINE_CHARS) line = line.substring(0, MAX_LOG_LINE_CHARS);
        synchronized (logRing) {
            logRing.addLast(line);
            while (logRing.size() > MAX_LOG_LINES) logRing.removeFirst();
        }
        renderLog();
    }

    /**
     * 开／关 mpv 日志观察者。注册与注销成对出现（显示时注册、隐藏／销毁时注销），
     * 不向 MPVLib 静态列表留引用。非 MPV 引擎时传 false。
     */
    public void setMpvLogging(boolean active) {
        if (active == mpvLogging) return;
        mpvLogging = active;
        try {
            if (active) MPVLib.addLogObserver(mpvLogObserver);
            else MPVLib.removeLogObserver(mpvLogObserver);
        } catch (Throwable ignored) {
            mpvLogging = false;
        }
    }

    /** 销毁：注销观察者并从父 View 摘除。 */
    public void release() {
        setMpvLogging(false);
        if (getParent() instanceof ViewGroup parent) parent.removeView(this);
    }

    // mpv 原生日志线程回调：只做同步入队，不碰 View、不抛异常。
    private void onMpvLog(String prefix, int level, String text) {
        try {
            if (level > MAX_LOG_LEVEL || text == null) return;
            String line = "[" + prefix + "] " + text.trim();
            if (line.length() > MAX_LOG_LINE_CHARS) line = line.substring(0, MAX_LOG_LINE_CHARS);
            synchronized (logRing) {
                logRing.addLast(line);
                while (logRing.size() > MAX_LOG_LINES) logRing.removeFirst();
            }
        } catch (Throwable ignored) {
            // MPVLib.logMessage 分发无 try/catch：观察者抛错会中断后续观察者，故此处永不外抛。
        }
    }

    private void renderLog() {
        String text;
        synchronized (logRing) {
            StringBuilder builder = new StringBuilder();
            for (String line : logRing) builder.append(line).append('\n');
            text = builder.toString();
        }
        if (text.equals(lastLogText)) return;
        lastLogText = text;
        logView.setText(text);
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }
}
