package dev.biosplice.client.trait;

import dev.biosplice.domain.trait.SpinePosture;
import dev.biosplice.domain.trait.SubjectAnchorMath;
import dev.biosplice.trait.TraitAttachments;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class SubjectAnchorResolver {
    private SubjectAnchorResolver() {}

    public static float resolveQuadProgress(Player subject, float baySpineTilt) {
        if (baySpineTilt >= 0.0f) {
            return baySpineTilt;
        }
        return TraitAttachments.get(subject).sculpt().posture() == SpinePosture.HORIZONTAL ? 1.0f : 0.0f;
    }

    public static SubjectAnchorMath.HeadAnchor resolveHeadAnchor(Player subject, float quadProgress) {
        return SubjectAnchorMath.resolveHeadAnchor(quadProgress, subject.getScale());
    }

    public static SubjectAnchorMath.LimbAnchors resolveLimbAnchors(Player subject, float quadProgress, float armProgress) {
        return SubjectAnchorMath.resolveLimbAnchors(quadProgress, armProgress);
    }
}
