package dev.biosplice.mixin;

import dev.biosplice.domain.trait.SpinePosture;
import dev.biosplice.domain.trait.SubjectAnchorMath;
import dev.biosplice.trait.TraitAttachments;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerHorizontalSpineMixin {
    @Unique
    private SpinePosture biosplice$lastPosture = SpinePosture.UPRIGHT;

    @Unique
    private boolean biosplice$lastInWater;

    @Unique
    private float biosplice$lastScale = 1.0f;

    @Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
    private void biosplice$horizontalSpineDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        Player self = (Player) (Object) this;
        if (PlayerShape.getCurrentShape(self) instanceof LivingEntity) {
            return;
        }
        SpinePosture posture = TraitAttachments.get(self).sculpt().posture();
        if (!posture.isHorizontalLike()) {
            return;
        }
        float scale = self.getScale();
        float safeScale = Math.max(0.25f, scale);
        if (posture == SpinePosture.LATERAL) {
            if (pose == Pose.STANDING || pose == Pose.CROUCHING) {
                float h = self.isInWater() ? 0.72f : 0.55f;
                float eye = SubjectAnchorMath.clampHorizontalEyeHeight(self.isInWater() ? 0.52f : 0.42f, scale);
                cir.setReturnValue(EntityDimensions.scalable(0.85f, h).withEyeHeight(eye / safeScale));
            }
            return;
        }
        if (pose == Pose.STANDING) {
            float eyeHeight = SubjectAnchorMath.clampHorizontalEyeHeight(0.82f, scale);
            cir.setReturnValue(EntityDimensions.scalable(0.88f, 1.02f).withEyeHeight(eyeHeight / safeScale));
        } else if (pose == Pose.CROUCHING) {
            float eyeHeight = SubjectAnchorMath.clampHorizontalEyeHeight(0.65f, scale);
            cir.setReturnValue(EntityDimensions.scalable(0.80f, 0.80f).withEyeHeight(eyeHeight / safeScale));
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void biosplice$syncHorizontalSpineDimensions(CallbackInfo ci) {
        Player self = (Player) (Object) this;
        SpinePosture posture = (PlayerShape.getCurrentShape(self) instanceof LivingEntity)
                ? SpinePosture.UPRIGHT
                : TraitAttachments.get(self).sculpt().posture();
        boolean inWater = self.isInWater();
        float scale = self.getScale();
        if (posture != this.biosplice$lastPosture
                || (posture == SpinePosture.LATERAL && inWater != this.biosplice$lastInWater)
                || Math.abs(scale - this.biosplice$lastScale) > 0.005f) {
            this.biosplice$lastPosture = posture;
            this.biosplice$lastInWater = inWater;
            this.biosplice$lastScale = scale;
            self.refreshDimensions();
        }
    }
}
