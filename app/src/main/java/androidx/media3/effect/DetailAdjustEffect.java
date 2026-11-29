// Port of BD's DetailAdjustEffect (tree_6352
// smali_classes4/com/fongmi/android/tv/player/effect/video/DetailAdjustEffect.smali,
// 106 lines), moved to package androidx.media3.effect so it implements the real
// androidx.media3.effect.GlEffect. The NBD shadow class only implemented bare
// androidx.media3.common.Effect, which DefaultVideoFrameProcessor rejects with
// IllegalArgumentException (error 7001).
// Visibility note: setProfile() is public here (BD: package-private, same package
// as its caller; NBD's caller ExoVideoEffectController lives in another package);
// isDetailNoOp() was made public on VideoEffectProfile for the same reason.

package androidx.media3.effect;

import android.content.Context;

import androidx.media3.common.VideoFrameProcessingException;

import com.fongmi.android.tv.player.effect.video.VideoEffectProfile;

public final class DetailAdjustEffect implements GlEffect {

    private volatile VideoEffectProfile profile;

    public DetailAdjustEffect() {
        setProfile(VideoEffectProfile.off());
    }

    VideoEffectProfile getProfile() {
        return profile;
    }

    @Override
    public boolean isNoOp(int inputWidth, int inputHeight) {
        return profile.isDetailNoOp();
    }

    public void setProfile(VideoEffectProfile profile) {
        this.profile = profile;
    }

    @Override
    public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr) throws VideoFrameProcessingException {
        return new DetailAdjustShaderProgram(useHdr, this);
    }
}
