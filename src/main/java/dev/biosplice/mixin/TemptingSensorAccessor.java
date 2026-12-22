package dev.biosplice.mixin;

import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.sensing.TemptingSensor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.BiPredicate;

@Mixin(TemptingSensor.class)
public interface TemptingSensorAccessor {
    @Accessor("temptations")
    BiPredicate<PathfinderMob, ItemStack> biosplice$getTemptations();
}
