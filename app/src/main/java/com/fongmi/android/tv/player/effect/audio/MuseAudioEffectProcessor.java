package com.fongmi.android.tv.player.effect.audio;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioEffectParameters;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;

/**
 * 自家 EXO 音频处理器，替代 fork AAR 里的
 * {@code androidx.media3.common.audio.AudioEffectProcessor}。
 *
 * <p>fork 的那个类直接 implements AudioProcessor，两个 flush() 重载都没实现，
 * 进 DefaultAudioSink 音频链首个 buffer 即抛
 * IllegalStateException("AudioProcessor must implement at least one #flush() overload.")。
 * 本类继承 BaseAudioProcessor，不声明任何 flush()，直接继承基类的两个 final
 * flush() 重载，永不落入接口默认抛错（muse-build 同款写法）。
 *
 * <p>本类只做直通外壳，不做 DSP：真均衡器在会话级 AudioEqualizerController
 * （ExoAudioEffectController 持有的那个），setParameters() 只存参，
 * 不在这里算均衡。软件均衡（SDK &lt; P 的老路）同样走会话级，不进本类。
 */
public final class MuseAudioEffectProcessor extends BaseAudioProcessor {

    private AudioEffectParameters parameters = AudioEffectParameters.DEFAULT;
    private boolean softwareEqualizer;

    /** 与 fork AudioEffectProcessor 同签名，供 ExoAudioEffectController 调用。 */
    public void setParameters(AudioEffectParameters config, boolean softwareEqualizer) {
        this.parameters = config == null ? AudioEffectParameters.DEFAULT : config;
        this.softwareEqualizer = softwareEqualizer;
    }

    /** 与 fork AudioEffectProcessor 同签名，供 ExoAudioEffectController 调用。 */
    public void resetParameters() {
        this.parameters = AudioEffectParameters.DEFAULT;
        this.softwareEqualizer = false;
    }

    public AudioEffectParameters getParameters() {
        return parameters;
    }

    @NonNull
    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat) {
        boolean supported = inputAudioFormat.channelCount > 0
                && (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT
                || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT);
        if (!supported) return AudioFormat.NOT_SET;
        return inputAudioFormat;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        if (!inputBuffer.hasRemaining()) return;
        int remaining = inputBuffer.remaining();
        ByteBuffer outputBuffer = replaceOutputBuffer(remaining);
        outputBuffer.put(inputBuffer);
        outputBuffer.flip();
    }

    @Override
    protected void onFlush(@NonNull StreamMetadata streamMetadata) {
        // 无内部状态，无事可做。flush() 本身由基类 final 实现提供。
    }

    @Override
    protected void onReset() {
        // 无内部状态，无事可做。
    }
}
