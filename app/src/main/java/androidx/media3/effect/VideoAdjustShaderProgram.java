// Port of BD's VideoAdjustShaderProgram (tree_6352
// smali_classes4/com/fongmi/android/tv/player/effect/video/VideoAdjustShaderProgram.smali,
// 208 lines), moved to package androidx.media3.effect. This is the 5th class:
// both ShaderPrograms extend it and it does not exist in the NBD tree, so it
// must be ported together with them or nothing compiles. Vertex shader string
// copied verbatim from the smali const-string (line 29); useHdr=true throws
// VideoFrameProcessingException("Video adjustment does not support HDR").

package androidx.media3.effect;

import android.opengl.GLES20;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;

public abstract class VideoAdjustShaderProgram extends BaseGlShaderProgram {

    protected final GlProgram glProgram;

    VideoAdjustShaderProgram(boolean useHdr, String fragmentShader) throws VideoFrameProcessingException {
        super(false, 1);
        if (useHdr) {
            throw new VideoFrameProcessingException("Video adjustment does not support HDR");
        }
        try {
            glProgram = new GlProgram("attribute vec4 aFramePosition;\nvarying vec2 vTexSamplingCoord;\nvoid main() {\n  gl_Position = aFramePosition;\n  vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5;\n}\n", fragmentShader);
            glProgram.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), 4);
        } catch (GlUtil.GlException e) {
            throw new VideoFrameProcessingException(e);
        }
    }

    protected abstract void bindUniforms();

    @Override
    public Size configure(int inputWidth, int inputHeight) {
        return new Size(inputWidth, inputHeight);
    }

    @Override
    public void drawFrame(int inputTexId, long presentationTimeUs) throws VideoFrameProcessingException {
        try {
            glProgram.use();
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0);
            bindUniforms();
            glProgram.bindAttributesAndUniforms();
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        } catch (GlUtil.GlException e) {
            throw new VideoFrameProcessingException(e, presentationTimeUs);
        }
    }

    @Override
    public void release() throws VideoFrameProcessingException {
        super.release();
        try {
            glProgram.delete();
        } catch (GlUtil.GlException e) {
            throw new VideoFrameProcessingException(e);
        }
    }
}
