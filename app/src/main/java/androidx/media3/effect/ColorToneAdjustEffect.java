// Port of BD's ColorToneAdjustEffect (tree_6352
// smali_classes4/com/fongmi/android/tv/player/effect/video/ColorToneAdjustEffect.smali,
// 287 lines), moved to package androidx.media3.effect so it implements the real
// androidx.media3.effect.GlEffect. The NBD shadow class only implemented bare
// androidx.media3.common.Effect, which DefaultVideoFrameProcessor rejects with
// IllegalArgumentException (error 7001).
// Method signatures, field semantics, color-matrix math and shader strings are
// copied from the BD smali; the only adaptations forced by the package move are
// visibility: setProfile() is public here (BD: package-private, same package as
// its caller; NBD's caller ExoVideoEffectController lives in another package),
// and profile fields are read through VideoEffectProfile's public getters
// (redGain()/blueGain()/isColorNoOp()/isToneNoOp() made public, see that file).

package androidx.media3.effect;

import android.content.Context;

import androidx.media3.common.VideoFrameProcessingException;

import com.fongmi.android.tv.player.effect.video.VideoEffectProfile;

public final class ColorToneAdjustEffect implements GlEffect {

    private volatile Parameters parameters;

    public ColorToneAdjustEffect() {
        setProfile(VideoEffectProfile.off());
    }

    private static float[] createColorMatrix(VideoEffectProfile profile) {
        float saturation = profile.getSaturation();
        float contrast = profile.getContrast();
        float brightness = profile.getBrightness();
        float redGain = profile.redGain();
        float blueGain = profile.blueGain();
        float oneMinusSaturation = 1.0f - saturation;
        float adjustedBrightness = brightness + (1.0f - contrast) * 0.5f;
        float r0 = (0.2126f * oneMinusSaturation + saturation) * contrast * redGain;
        float g0 = 0.2126f * oneMinusSaturation * contrast;
        float b0 = 0.2126f * oneMinusSaturation * contrast * blueGain;
        float r1 = 0.7152f * oneMinusSaturation * contrast * redGain;
        float g1 = (0.7152f * oneMinusSaturation + saturation) * contrast;
        float b1 = 0.7152f * oneMinusSaturation * contrast * blueGain;
        float r2 = 0.0722f * oneMinusSaturation * contrast * redGain;
        float g2 = 0.0722f * oneMinusSaturation * contrast;
        float b2 = (0.0722f * oneMinusSaturation + saturation) * contrast * blueGain;
        return new float[]{
                r0, g0, b0, 0.0f,
                r1, g1, b1, 0.0f,
                r2, g2, b2, 0.0f,
                redGain * adjustedBrightness, adjustedBrightness, blueGain * adjustedBrightness, 1.0f
        };
    }

    Parameters getParameters() {
        return parameters;
    }

    @Override
    public boolean isNoOp(int inputWidth, int inputHeight) {
        return parameters.noOp;
    }

    public void setProfile(VideoEffectProfile profile) {
        parameters = new Parameters(profile, createColorMatrix(profile));
    }

    @Override
    public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr) throws VideoFrameProcessingException {
        return new ColorToneAdjustShaderProgram(useHdr, this);
    }

    static final class Parameters {
        final float[] colorMatrix;
        final float gamma;
        final float hue;
        final boolean noOp;

        Parameters(VideoEffectProfile profile, float[] colorMatrix) {
            this.colorMatrix = colorMatrix;
            this.gamma = profile.getGamma();
            this.hue = profile.getHue();
            this.noOp = profile.isColorNoOp() && profile.isToneNoOp();
        }
    }
}
