package dev.biosplice.mixin;

import dev.biosplice.morph.BeeNestShelterHandler;
import dev.biosplice.morph.BeeNestShelterState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.NullMarked;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@NullMarked
@Mixin(BeehiveBlockEntity.class)
public abstract class BeehiveBlockEntityMixin {
    @Shadow
    public abstract int getOccupantCount();

    @Shadow
    public abstract boolean isFull();

    @Inject(method = "isFull", at = @At("RETURN"), cancellable = true)
    private void biosplice$includeShelteredPlayersInFullCheck(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue()) {
            return;
        }
        BlockEntity self = (BlockEntity) (Object) this;
        if (!(self.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        int sheltered = BeeNestShelterHandler.countShelteredInHive(serverLevel.dimension(), self.getBlockPos());
        if (BeeNestShelterState.HiveOccupancy.of(this.getOccupantCount(), sheltered).isFull()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "addOccupant", at = @At("HEAD"), cancellable = true)
    private void biosplice$preventOverfillWhenPlayersSheltered(Bee bee, CallbackInfo ci) {
        if (this.isFull()) {
            ci.cancel();
        }
    }
}
