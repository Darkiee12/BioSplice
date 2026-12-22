package dev.biosplice.mixin;

import dev.biosplice.morph.ArmorStandMorphHandler;
import dev.biosplice.morph.BucketedPlayerHandler;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LevelEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(DispenserBlock.class)
public abstract class DispenserArmorStandMixin {
    private static final DispenseItemBehavior PLAYER_ARMOR_STAND_DISPENSE = new DefaultDispenseItemBehavior() {
        @Override
        protected ItemStack execute(BlockSource source, ItemStack stack) {
            Direction facing = source.state().getValue(DispenserBlock.FACING);
            BlockPos targetPos = source.pos().relative(facing);
            if (ArmorStandMorphHandler.tryDispenseArmorStandPlayer(source.level(), targetPos, facing, stack)) {
                return stack;
            }
            source.level().levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, source.pos(), 0);
            return stack;
        }
    };

    private static final DispenseItemBehavior BUCKETED_PLAYER_DISPENSE = new DefaultDispenseItemBehavior() {
        @Override
        protected ItemStack execute(BlockSource source, ItemStack stack) {
            Direction facing = source.state().getValue(DispenserBlock.FACING);
            BlockPos targetPos = source.pos().relative(facing);
            ItemStack result = BucketedPlayerHandler.tryDispenseBucketedPlayer(source.level(), targetPos, facing, stack);
            if (result != stack) {
                return result;
            }
            source.level().levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, source.pos(), 0);
            return stack;
        }
    };

    @Inject(method = "getDispenseMethod", at = @At("HEAD"), cancellable = true)
    private void biosplice$dispenseItemizedArmorStandPlayer(
            Level level,
            ItemStack stack,
            CallbackInfoReturnable<DispenseItemBehavior> cir
    ) {
        if (stack.is(Items.ARMOR_STAND) && stack.has(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT)) {
            cir.setReturnValue(PLAYER_ARMOR_STAND_DISPENSE);
        } else if (stack.has(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT)) {
            cir.setReturnValue(BUCKETED_PLAYER_DISPENSE);
        }
    }
}
