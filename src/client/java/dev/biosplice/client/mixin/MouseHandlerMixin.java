package dev.biosplice.client.mixin;

import org.jspecify.annotations.Nullable;
import dev.biosplice.client.ClientCctvController;
import dev.biosplice.client.ClientMorphState;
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
        if (ClientMorphState.isInsideChamber() && !this.minecraft.options.getCameraType().isFirstPerson()) {
            ClientCctvController.adjustSubjectZoom((float) (-yOffset * 0.25));
            ci.cancel();
        }
    }
}
