// Port of BD's DetailAdjustShaderProgram (tree_6352
// smali_classes4/com/fongmi/android/tv/player/effect/video/DetailAdjustShaderProgram.smali,
// 134 lines), moved to package androidx.media3.effect. Fragment shader string
// copied verbatim from the smali const-string (line 45); bindUniforms() mirrors
// lines 58-61 (uSharpness / uThreshold / uShadowLift); configure() mirrors
// lines 52-53 (uTexelSize = (1/w, 1/h) first, then super.configure).

package androidx.media3.effect;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.Size;

import com.fongmi.android.tv.player.effect.video.VideoEffectProfile;

public final class DetailAdjustShaderProgram extends VideoAdjustShaderProgram {

    private final DetailAdjustEffect effect;

    public DetailAdjustShaderProgram(boolean useHdr, DetailAdjustEffect effect) throws VideoFrameProcessingException {
        super(useHdr, "precision highp float;\nuniform sampler2D uTexSampler;\nuniform vec2 uTexelSize;\nuniform float uSharpness;\nuniform float uThreshold;\nuniform float uShadowLift;\nvarying vec2 vTexSamplingCoord;\nconst vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);\nconst float SHADOW_START = 0.08;\nconst float SHADOW_END = 0.55;\nvoid main() {\n  vec4 center = texture2D(uTexSampler, vTexSamplingCoord);\n  vec3 color = center.rgb;\n  if (uSharpness > 0.0) {\n    vec3 left = texture2D(uTexSampler, vTexSamplingCoord + vec2(-uTexelSize.x, 0.0)).rgb;\n    vec3 right = texture2D(uTexSampler, vTexSamplingCoord + vec2(uTexelSize.x, 0.0)).rgb;\n    vec3 up = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, -uTexelSize.y)).rgb;\n    vec3 down = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, uTexelSize.y)).rgb;\n    vec3 edge = color * 4.0 - left - right - up - down;\n    float edgeStrength = max(max(abs(edge.r), abs(edge.g)), abs(edge.b));\n    float mask = smoothstep(uThreshold, uThreshold * 2.0 + 0.0001, edgeStrength);\n    color = clamp(color + edge * uSharpness * mask, 0.0, 1.0);\n  }\n  if (uShadowLift > 0.0) {\n    float luma = dot(color, LUMA);\n    float shadow = 1.0 - smoothstep(SHADOW_START, SHADOW_END, luma);\n    color = clamp(color + (1.0 - color) * uShadowLift * shadow, 0.0, 1.0);\n  }\n  gl_FragColor = vec4(color, center.a);\n}\n");
        this.effect = effect;
    }

    @Override
    protected void bindUniforms() {
        VideoEffectProfile profile = effect.getProfile();
        glProgram.setFloatUniform("uSharpness", profile.getSharpness());
        glProgram.setFloatUniform("uThreshold", profile.getThreshold());
        glProgram.setFloatUniform("uShadowLift", profile.getShadowLift());
    }

    @Override
    public Size configure(int inputWidth, int inputHeight) {
        glProgram.setFloatsUniform("uTexelSize", new float[]{1.0f / inputWidth, 1.0f / inputHeight});
        return super.configure(inputWidth, inputHeight);
    }
}
