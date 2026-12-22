package dev.biosplice.mixin;

import com.google.common.collect.ImmutableList;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityPassengerMixin {
    @Shadow
    @SuppressWarnings("NullAway")
    private ImmutableList<Entity> passengers;

    @Shadow
    protected abstract Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale);

    @Inject(method = "getPassengerAttachmentPoint", at = @At("HEAD"), cancellable = true)
    private void biosplice$delegateMorphedPassengerSeat(
            Entity passenger,
            EntityDimensions dimensions,
            float scale,
            CallbackInfoReturnable<Vec3> cir
    ) {
        if (!((Object) this instanceof Player player)) {
            return;
        }
        LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (!(shape instanceof LivingEntity)) {
            return;
        }
        EntityPassengerMixin shapeAccess = (EntityPassengerMixin) (Object) shape;
        ImmutableList<Entity> previousPassengers = shapeAccess.passengers;
        float prevBodyRot = shape.yBodyRot;
        float prevYRot = shape.getYRot();
        try {
            shape.yBodyRot = player.yBodyRot;
            shape.setYRot(player.getYRot());
            shapeAccess.passengers = ImmutableList.copyOf(player.getPassengers());
            Vec3 delegated = shapeAccess.getPassengerAttachmentPoint(passenger, shape.getDimensions(player.getPose()), scale);
            cir.setReturnValue(delegated);
        } finally {
            shapeAccess.passengers = previousPassengers;
            shape.yBodyRot = prevBodyRot;
            shape.setYRot(prevYRot);
        }
    }
}
