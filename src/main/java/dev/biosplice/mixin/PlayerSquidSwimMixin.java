package dev.biosplice.mixin;

import dev.biosplice.morph.SquidSwimPhysics;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerSquidSwimMixin {

    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void biosplice$squidWaterPhysics(Vec3 travelVector, CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (!self.isInWater() || self.getAbilities().flying || self.isPassenger() || self.isSpectator()) {
            return;
        }
        if (!(PlayerShape.getCurrentShape(self) instanceof LivingEntity shape) || !SquidSwimPhysics.isSquidShape(shape)) {
            return;
        }
        Vec3 next = SquidSwimPhysics.computeWaterVelocity(
                self.getDeltaMovement(),
                self.getLookAngle(),
                (float) travelVector.z,
                (float) travelVector.x,
                ((LivingEntityAccessor) self).biosplice$isJumping(),
                self.isShiftKeyDown(),
                self.isSprinting()
        );
        self.setDeltaMovement(next);
        self.fallDistance = 0.0f;
        self.move(MoverType.SELF, next);
        self.calculateEntityAnimation(false);
        ci.cancel();
    }
}
