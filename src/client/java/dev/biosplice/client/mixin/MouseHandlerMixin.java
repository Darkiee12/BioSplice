package dev.biosplice.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.client.BlueprintHologramRenderer;
import dev.biosplice.client.ClientCctvController;
import dev.biosplice.client.ClientEggState;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.domain.eggchamber.TransformationState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow
    @SuppressWarnings("NullAway")
    @Final
    private Minecraft minecraft;

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void biosplice$handleCameraZoomScroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (this.minecraft.gui.screen() != null || Math.abs(yOffset) < 0.001) {
            return;
        }
        if (ClientCctvController.isActive()) {
            ClientCctvController.adjustZoom((float) (yOffset * 0.35));
            ci.cancel();
            return;
        }
        if (this.minecraft.player != null
                && BlueprintHologramRenderer.isPlaced()
                && BlueprintHologramRenderer.isHoldingManual(this.minecraft.player)) {
            int step = yOffset > 0 ? 1 : -1;
            boolean altDown = InputConstants.isKeyDown(InputConstants.KEY_LALT)
                    || InputConstants.isKeyDown(InputConstants.KEY_RALT);
            boolean ctrlDown = InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                    || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
            if (altDown && BlueprintHologramRenderer.nudgeAlongLook(this.minecraft.player, step)) {
                ci.cancel();
                return;
            }
            if (ctrlDown && BlueprintHologramRenderer.cycleLayerScroll(step)) {
                ci.cancel();
                return;
            }
        }
        boolean eggDetached = ClientEggState.view() instanceof ClientEggState.EggView.Active eggActive
                && (!(eggActive.chamberState() instanceof TransformationState.Idle)
                || !this.minecraft.options.getCameraType().isFirstPerson());
        if ((ClientMorphState.isInsideChamber() && !this.minecraft.options.getCameraType().isFirstPerson())
                || eggDetached) {
            ClientCctvController.adjustSubjectZoom((float) (-yOffset * 0.25));
            ci.cancel();
        }
    }
}
