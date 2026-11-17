package com.fongmi.android.tv.player.mpv;

import android.annotation.SuppressLint;
import android.util.Log;

import androidx.media3.mpvplayer.MpvConfigFileInspector;
import androidx.media3.mpvplayer.MpvPlayerConfig;

import com.github.catvod.utils.Path;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

// Two-error fix #8：MPV option 白名单。load 前校验的拦截点在 app 侧引擎层
//（MpvUtil.buildPlayer／buildConfig，MpvPlayerEngine 构造时调到），不进 AAR。
//
// 白名单＝从代码里枚举出的 app 实际设置的全部 option 名（逐一 grep 出处，
// 不得凭记忆编；分组后的出处见 ALLOWED 注释）：
//  ① 预初始化：MpvPlayerOptionDefaults（addAndroidDefaults／addConfigOptions／
//     addTlsCaFileFromAsset／addDiskCacheOptions）经 addPreInitStringOption／
//     addAppOwnedStringOption 设的全部名字；
//  ② 动态插值：patched MpvPlayerConfig.Builder.setMotionInterpolationFps
//    （AAR 字节码亲证 OPT_MOTION_INTERPOLATION／OPT_VIDEO_SYNC／
//     OPT_DISPLAY_FPS_OVERRIDE 三个常量）；
//  ③ 字幕：MpvSubtitleOptionDefaults（media 检出＋patched，含 sub-font／
//     sub-fonts-dir）经 addSubtitleStringOption／addSubtitleDoubleOption
//     设的全部名字；
//  ④ UI 托管：MpvUtil.getManagedOptionNames（）列出的全部名字（含在 AAR 里
//     没有 Builder 设置点、只在 mpv.conf 里可被用户覆盖的名字，如
//     sub-offset-y／secondary-sub-delay／slang／hwdec-software-fallback）；
//  ⑤ per-file（load 时 AAR 内 MpvOptions／MpvPlaybackProperties／
//     MpvSubtitleController／MpvEffectController／MpvSurfaceController／
//     MpvNetworkOptions 设的常量名：user-agent／demuxer-lavf-*／volume／
//     pause／speed／af-add 等——app 侧拦不住它们逐个传参，只能列进白名单备查，
//     见 checkBuiltConfig 的注释）。
//
// 规则：不在白名单的 option 不传给 mpv，记日志报具体 option 名，load 继续。
// 但有两点必须如实说明，不能硬写成“已拦截”：
//  ① app 侧能真正拦住的只有 buildConfig 造出来的那份配置——它是常量名，
//     正常情况下永远全在白名单里；checkBuiltConfig 是覆盖断言（tripwire），
//     一旦将来改代码加了个白名单外的名字，第一次建引擎就会在 logcat 里报出
//     具体名字，而不是等 mpv 以 -7 拒绝再显示无详情的 default 文案。
//  ② 用户手写的 mpv.conf 是 mpv 在 init 时直接读的（config=yes），app 侧
//     拦不住它进 mpv——要硬拦只能改写用户文件，会悄悄吃掉白名单之外的合法
//     mpv 选项（如 volume、sub-font-size），那是改用户配置，不做。
//     checkUserConfig 只做诊断：把白名单外的名字逐个记进 logcat（注明“原样
//     透传”），mpv 报 -7 时直接按名定位。这是 C3 诊断要的东西。
public final class MpvOptionWhitelist {

    private static final String TAG = MpvOptionWhitelist.class.getSimpleName();

    private static final Set<String> ALLOWED = Set.of(
            // ① 预初始化（MpvPlayerOptionDefaults）
            "config", "config-dir", "tls-ca-file",
            "cache", "cache-on-disk", "demuxer-cache-dir", "cache-secs",
            "vo", "force-window", "keepaspect", "gpu-shader-cache-dir",
            "ao", "hwdec", "hwdec-codecs", "ytdl", "profile",
            "gpu-api", "gpu-context",
            // ② 动态插值（patched MpvPlayerConfig.Builder.setMotionInterpolationFps）
            "motion-interpolation", "video-sync", "display-fps-override",
            // ③ 字幕（MpvSubtitleOptionDefaults；sub-font／sub-fonts-dir 见 patched）
            "embeddedfonts", "sub-ass-override", "secondary-sub-ass-override",
            "secondary-sub-pos", "secondary-sid",
            "sub-back-color", "sub-border-style", "sub-color",
            "sub-outline-color", "sub-outline-size", "sub-shadow-offset",
            "sub-pos", "sub-scale", "sub-scale-signs",
            "sub-font", "sub-fonts-dir", "sub-ass-style-overrides",
            "image-subs-brightness", "image-subs-override", "image-subs-color",
            // ④ UI 托管（MpvUtil.getManagedOptionNames；AAR 内无 Builder 设置点）
            "hwdec-software-fallback", "audio-spdif",
            "android-dolby-vision-output", "demuxer-dovi-profile7",
            "pause", "loop-file", "speed", "pitch",
            "audio-delay", "sub-delay", "secondary-sub-delay",
            "panscan", "video-scale-x", "video-scale-y", "slang",
            "brightness", "contrast", "saturation", "gamma", "hue", "sharpen",
            "sub-offset-y", "secondary-sub-offset-y", "secondary-sub-scale",
            // ⑤ per-file（AAR 内 load 时常量名）
            "user-agent", "demuxer-lavf-format", "demuxer-lavf-o-add",
            "volume", "af-add", "android-surface-size");

    private MpvOptionWhitelist() {
    }

    public static boolean isAllowed(String name) {
        if (name == null) return false;
        // mpv.conf 里 "no-<option>" 是否定式，去掉前缀再查。
        String key = name.startsWith("no-") ? name.substring("no-".length()) : name;
        return ALLOWED.contains(key);
    }

    // buildConfig 造出来的那份配置的覆盖断言：逐个核对 pre-init／app-owned／
    // 字幕三组名字（能从 built config 上枚举出来的全部）。per-file 名
    // （user-agent／demuxer-lavf-*／pause／speed 等）是 AAR 在 loadCurrent
    // 里按常量拼的，built config 上枚举不出来——它们已列进白名单备查，见上。
    // 有任何一个不在白名单只记日志、load 继续（非法 option 本来就会被 mpv
    // 以 -7 拒绝，拦截它不改变合法播放行为）。
    @SuppressLint("RestrictedApi")
    public static void checkBuiltConfig(MpvPlayerConfig config) {
        Set<String> names = new HashSet<>();
        config.applyPreInit((name, value) -> names.add(name));
        config.applyAppOwned((name, value) -> names.add(name));
        names.addAll(config.getSubtitleStringOptionNames());
        names.addAll(config.getSubtitleDoubleOptionNames());
        for (String name : names) {
            if (!isAllowed(name)) Log.w(TAG, "Two-error #8 built config option not in whitelist (load continues): " + name);
        }
    }

    // mpv.conf 的诊断：白名单外的名字逐个记日志（注明原样透传、未拦截），
    // mpv 报 -7 时按名定位。load 继续。
    public static void checkUserConfig(CharSequence content) {
        Set<String> names = new MpvConfigFileInspector(Path.mpv()).getEffectiveOptionNames(content);
        checkUserConfigNames(names);
    }

    static void checkUserConfigNames(Collection<String> names) {
        for (String name : names) {
            if (!isAllowed(name)) Log.w(TAG, "Two-error #8 mpv.conf option not in app whitelist, passed through to mpv as-is (suspect if mpv reports option error -7): " + name);
        }
    }
}
