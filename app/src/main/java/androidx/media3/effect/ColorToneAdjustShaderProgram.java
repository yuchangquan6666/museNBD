// Port of BD's ColorToneAdjustShaderProgram (tree_6352
// smali_classes4/com/fongmi/android/tv/player/effect/video/ColorToneAdjustShaderProgram.smali,
// 84 lines), moved to package androidx.media3.effect. Fragment shader string
// copied verbatim from the smali const-string (line 37); bindUniforms() mirrors
// lines 43-46 (uColorMatrix / uGamma / uHue).

package androidx.media3.effect;

import androidx.media3.common.VideoFrameProcessingException;

public final class ColorToneAdjustShaderProgram extends VideoAdjustShaderProgram {

    private final ColorToneAdjustEffect effect;

    public ColorToneAdjustShaderProgram(boolean useHdr, ColorToneAdjustEffect effect) throws VideoFrameProcessingException {
        super(useHdr, "precision highp float;\nuniform sampler2D uTexSampler;\nuniform mat4 uColorMatrix;\nuniform float uGamma;\nuniform float uHue;\nvarying vec2 vTexSamplingCoord;\nvec3 rotateHue(vec3 color, float hue) {\n  float angle = radians(hue);\n  float s = sin(angle);\n  float c = cos(angle);\n  float y = dot(color, vec3(0.299, 0.587, 0.114));\n  float i = dot(color, vec3(0.596, -0.274, -0.322));\n  float q = dot(color, vec3(0.211, -0.523, 0.312));\n  float ii = i * c - q * s;\n  float qq = i * s + q * c;\n  return clamp(vec3(y + 0.956 * ii + 0.621 * qq, y - 0.272 * ii - 0.647 * qq, y - 1.106 * ii + 1.703 * qq), 0.0, 1.0);\n}\nvoid main() {\n  vec4 sample = texture2D(uTexSampler, vTexSamplingCoord);\n  vec3 color = clamp((uColorMatrix * vec4(sample.rgb, 1.0)).rgb, 0.0, 1.0);\n  if (abs(uGamma - 1.0) > 0.0001) color = pow(color, vec3(1.0 / max(uGamma, 0.0001)));\n  if (abs(uHue) > 0.0001) color = rotateHue(color, uHue);\n  gl_FragColor = vec4(color, sample.a);\n}\n");
        this.effect = effect;
    }

    @Override
    protected void bindUniforms() {
        ColorToneAdjustEffect.Parameters parameters = effect.getParameters();
        glProgram.setFloatsUniform("uColorMatrix", parameters.colorMatrix);
        glProgram.setFloatUniform("uGamma", parameters.gamma);
        glProgram.setFloatUniform("uHue", parameters.hue);
    }
}
