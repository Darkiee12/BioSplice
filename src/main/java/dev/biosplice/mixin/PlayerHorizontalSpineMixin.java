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
    private boolean biosplice$lastHorizontalSpine;

    @Unique
    private float biosplice$lastScale = 1.0f;

    @Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
    private void biosplice$horizontalSpineDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
        Player self = (Player) (Object) this;
        if (PlayerShape.getCurrentShape(self) instanceof LivingEntity) {
            return;
        }
        if (TraitAttachments.get(self).sculpt().posture() != SpinePosture.HORIZONTAL) {
            return;
        }
        float scale = self.getScale();
        float safeScale = Math.max(0.25f, scale);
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
        boolean horizontal = !(PlayerShape.getCurrentShape(self) instanceof LivingEntity)
                && TraitAttachments.get(self).sculpt().posture() == SpinePosture.HORIZONTAL;
        float scale = self.getScale();
        if (horizontal != this.biosplice$lastHorizontalSpine || Math.abs(scale - this.biosplice$lastScale) > 0.005f) {
            this.biosplice$lastHorizontalSpine = horizontal;
            this.biosplice$lastScale = scale;
            self.refreshDimensions();
        }
    }
}
