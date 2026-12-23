package dev.biosplice.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.gui.screens.achievement.StatsScreen$MobsStatisticsList$MobRow")
public abstract class MobsStatisticsListMobRowMixin extends ObjectSelectionList.Entry<MobsStatisticsListMobRowMixin> {
    @Unique
    private Component biosplice$transformed = Component.empty();

    @Unique
    private boolean biosplice$hasTransformed;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void biosplice$captureTransformStat(CallbackInfo ci, @Local(argsOnly = true) EntityType<?> entityType) {
        int count = 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof StatsScreenAccessor accessor) {
            count = accessor.biosplice$getStats().getValue(BioSpliceRegistries.ENTITY_TRANSFORMED.get(entityType));
        } else if (mc.player instanceof LocalPlayer lp) {
            count = lp.getStats().getValue(BioSpliceRegistries.ENTITY_TRANSFORMED.get(entityType));
        }
        Component mobDescription = entityType.getDescription();
        this.biosplice$hasTransformed = count > 0;
        this.biosplice$transformed = count > 0
                ? Component.translatable("stat_type.biosplice.transformed_into", mobDescription, count)
                : Component.translatable("stat_type.biosplice.transformed_into.none", mobDescription);
    }

    @Inject(method = "extractContent", at = @At("TAIL"))
    private void biosplice$renderTransformStat(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a, CallbackInfo ci) {
        int color = this.biosplice$hasTransformed ? 0xFF67E8F9 : 0xFF808080;
        graphics.text(
                Minecraft.getInstance().font,
                this.biosplice$transformed,
                this.getContentX() + 12,
                this.getContentY() + 1 + 9 * 3,
                color
        );
    }
}
