package dev.biosplice.client.mixin;

import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.client.BlueprintHologramRenderer;
import dev.biosplice.client.ClientCctvController;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.network.UseMobAbilityPayload;
import dev.tocraft.walkers.ability.AbilityRegistry;
import dev.tocraft.walkers.api.PlayerAbilities;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow
    @SuppressWarnings("NullAway")
    public LocalPlayer player;

    @Shadow
    @Nullable
    public ClientLevel level;

    @Shadow
    @Nullable
    public HitResult hitResult;

    @Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
    private void biosplice$exitCctvOnPause(boolean pauseOnly, CallbackInfo ci) {
        if (ClientCctvController.isActive()) {
            ClientCctvController.exitFeed((Minecraft) (Object) this);
            ci.cancel();
        }
    }

    @Inject(method = "setScreenAndShow", at = @At("HEAD"))
    private void biosplice$exitCctvOnScreenOpen(Screen screen, CallbackInfo ci) {
        if (screen instanceof Screen && ClientCctvController.isActive()) {
            ClientCctvController.exitFeed((Minecraft) (Object) this);
        }
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void biosplice$handleManualLeftClick(CallbackInfoReturnable<Boolean> cir) {
        if (this.player != null && BlueprintHologramRenderer.handleManualLeftClick(this.player)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void biosplice$blockUseInCctv(CallbackInfo ci) {
        if (ClientCctvController.isActive()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("TAIL"))
    private void biosplice$triggerRightClickMobAbility(CallbackInfo ci) {
        if (this.player == null || this.player.isSpectator() || ClientMorphState.isInsideChamber() || ClientCctvController.isActive()) {
            return;
        }
        if (!this.player.getMainHandItem().isEmpty() || !this.player.getOffhandItem().isEmpty()) {
            return;
        }
        LivingEntity shape = PlayerShape.getCurrentShape(this.player);
        if (shape instanceof Bee
                && this.level instanceof Level
                && this.hitResult instanceof BlockHitResult bhr
                && this.level.getBlockState(bhr.getBlockPos()).getBlock() instanceof BeehiveBlock) {
            return;
        }
        if (shape instanceof LivingEntity && AbilityRegistry.has(shape) && PlayerAbilities.canUseAbility(this.player)) {
            ClientPlayNetworking.send(new UseMobAbilityPayload());
        } else if (dev.biosplice.client.trait.ClientTraitAbilityWheel.isUseSkillBoundToRightClick()) {
            dev.biosplice.client.trait.ClientTraitAbilityWheel.tryCastSelected((Minecraft) (Object) this);
        }
    }
}
