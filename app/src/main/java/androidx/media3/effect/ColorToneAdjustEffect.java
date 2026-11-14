// Source: rebuilt from the classes.jar bytecode of lib-media3-fork-effect-release.aar
// (deleted in A8 R1: its manifest namespace androidx.media3.effect clashed with
// stock media3-effect 1.11.0, CI run 43572567412). No upstream source exists for
// these classes in FongMi/media or FongMi/TV (see A8_DESIGN §7.3).
// Bytecode-level equivalence verified with javap -c: 5/5 IDENTICAL
// (see A8_DESIGN §7.4(ii)).

package androidx.media3.effect;

import androidx.media3.common.Effect;

public final class ColorToneAdjustEffect implements Effect {

    private VideoAdjustment adjustment;

    public ColorToneAdjustEffect() {
    }

    public void setAdjustment(VideoAdjustment adjustment) {
        this.adjustment = adjustment;
    }

    public VideoAdjustment getAdjustment() {
        return adjustment;
    }
}
