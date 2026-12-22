package dev.biosplice.client.mixin;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.client.gui.screens.achievement.StatsScreen$MobsStatisticsList")
public abstract class MobsStatisticsListMixin {
    @ModifyArg(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/components/ObjectSelectionList;<init>(Lnet/minecraft/client/Minecraft;IIII)V"
            ),
            index = 4
    )
    private static int biosplice$expandMobRowHeight(int originalHeight) {
        return originalHeight + 9;
    }

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/stats/StatsCounter;getValue(Lnet/minecraft/stats/Stat;)I",
                    ordinal = 1
            )
    )
    private int biosplice$includeTransformedMobs(StatsCounter stats, Stat<?> stat) {
        int killedBy = stats.getValue(stat);
        if (killedBy > 0) {
            return killedBy;
        }
        if (stat.getValue() instanceof EntityType<?> entityType) {
            return stats.getValue(BioSpliceRegistries.ENTITY_TRANSFORMED.get(entityType));
        }
        return 0;
    }
}
