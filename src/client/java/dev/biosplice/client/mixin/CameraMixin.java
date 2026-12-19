package dev.biosplice.client.mixin;

import dev.biosplice.client.ClientMorphState;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private Entity entity;

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void biosplice$overrideChamberCamera(float partialTicks, CallbackInfo ci) {
        if (!ClientMorphState.isInsideChamber() || this.entity == null) {
            return;
        }
        CameraType type = this.minecraft.options.getCameraType();
        if (type.isFirstPerson()) {
            return;
        }
        this.detached = true;
        double cx = ClientMorphState.chamberX();
        double cy = this.entity.getY() + 1.08;
        double cz = ClientMorphState.chamberZ();
        if (cx == 0.0 && cz == 0.0) {
            cx = this.entity.getX();
            cz = this.entity.getZ();
        }
        float baseYaw = this.entity.getYRot();
        float t = ClientMorphState.elapsedTicks() + partialTicks;
        float orbit = type == CameraType.THIRD_PERSON_FRONT
                ? 0.0f
                : t * 0.55f;
        float viewYaw = baseYaw + orbit;
        double rad = Math.toRadians(viewYaw);
        double dist = 2.65 + Math.sin(t * 0.04) * 0.18;
        double camX = cx - Math.sin(rad) * dist;
        double camY = cy + 0.35 + Math.sin(t * 0.03) * 0.14;
        double camZ = cz + Math.cos(rad) * dist;

        float g = ClientMorphState.anatomyGrowthProgress();
        float shake = 0.0f;
        if (ClientMorphState.isTransforming()) {
            boolean milestone = (g > 0.22f && g < 0.28f) || (g > 0.47f && g < 0.53f) || (g > 0.72f && g < 0.78f);
            shake = milestone ? 0.055f : 0.012f;
        }
        if (shake > 0.0f) {
            camX += Math.sin(t * 3.7) * shake;
            camY += Math.cos(t * 4.3) * shake * 0.7;
        }

        double dx = cx - camX;
        double dy = (cy - 0.08) - camY;
        double dz = cz - camZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float lookYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float lookPitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));

        this.setPosition(camX, camY, camZ);
        this.setRotation(lookYaw, lookPitch);
    }
}
