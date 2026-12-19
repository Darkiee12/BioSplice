package dev.biosplice.client.mixin;

import dev.biosplice.client.ClientCctvController;
import dev.biosplice.client.ClientMorphState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.TransformStage;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void biosplice$applyCctvZoom(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (ClientCctvController.isActive()) {
            float z = ClientCctvController.currentZoom();
            if (z > 1.001f) {
                cir.setReturnValue(Math.max(15.0f, cir.getReturnValue() / z));
            }
        }
    }

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void biosplice$overrideChamberCamera(float partialTicks, CallbackInfo ci) {
        if (ClientCctvController.isActive()) {
            this.detached = false;
            Vec3 lens = ClientCctvController.currentLensPos();
            this.setPosition(lens.x, lens.y, lens.z);
            this.setRotation(ClientCctvController.currentYaw(), ClientCctvController.currentPitch());
            return;
        }
        if (!ClientMorphState.isInsideChamber() || this.entity == null) {
            return;
        }
        CameraType type = this.minecraft.options.getCameraType();
        double helmetY = ClientMorphState.helmetY();
        double ceilingLimit = helmetY > 0.0 ? helmetY - 0.28 : Double.POSITIVE_INFINITY;
        if (type.isFirstPerson()) {
            if (helmetY > 0.0 && this.entity.getEyeY() > ceilingLimit) {
                this.setPosition(this.entity.getX(), ceilingLimit, this.entity.getZ());
            }
            return;
        }
        this.detached = true;
        double cx = ClientMorphState.chamberX();
        double cy = this.entity.getY() + Math.max(0.35, this.entity.getBbHeight() * 0.62);
        if (helmetY > 0.0) {
            cy = Math.min(cy, ceilingLimit);
        }
        double cz = ClientMorphState.chamberZ();
        if (cx == 0.0 && cz == 0.0) {
            cx = this.entity.getX();
            cz = this.entity.getZ();
        }
        float t = ClientMorphState.elapsedTicks() + partialTicks;
        float viewYaw = this.entity.getYRot() + (type == CameraType.THIRD_PERSON_FRONT ? 180.0f : 0.0f);
        float viewPitch = Math.max(-45.0f, Math.min(55.0f, this.entity.getXRot()));
        double yawRad = Math.toRadians(viewYaw);
        double pitchRad = Math.toRadians(viewPitch);
        double sizeScale = Math.max(0.42, Math.min(1.5, this.entity.getBbHeight() / 1.8));
        double dist = ClientCctvController.subjectZoom() * sizeScale;
        double horizDist = dist * Math.cos(pitchRad);
        double camX = cx + Math.sin(yawRad) * horizDist;
        double camY = cy + Math.sin(pitchRad) * dist;
        if (helmetY > 0.0) {
            camY = Math.min(camY, ceilingLimit);
        }
        double camZ = cz - Math.cos(yawRad) * horizDist;

        Vec3 targetVec = new Vec3(cx, cy, cz);
        Vec3 desiredVec = new Vec3(camX, camY, camZ);
        HitResult hit = this.entity.level().clip(new ClipContext(
                targetVec, desiredVec, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this.entity));
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 hitPos = hit.getLocation();
            Vec3 toCam = hitPos.subtract(targetVec);
            double hitLen = toCam.length();
            if (hitLen > 0.25) {
                Vec3 pulled = targetVec.add(toCam.scale((hitLen - 0.18) / hitLen));
                camX = pulled.x;
                camY = pulled.y;
                camZ = pulled.z;
            }
        }

        float shakeScale = BioSpliceConfig.get().cameraShakeIntensity / 100.0f;
        float shake = 0.0f;
        if (ClientMorphState.isTransforming() && shakeScale > 0.001f) {
            TransformStage stage = ClientMorphState.stage();
            float baseShake = switch (stage) {
                case SCALE -> 0.022f;
                case LIMBS -> 0.036f;
                case TORSO -> 0.048f;
                case HEAD -> 0.062f;
                default -> 0.018f;
            };
            float g = ClientMorphState.anatomyGrowthProgress();
            boolean surge = (g > 0.22f && g < 0.28f) || (g > 0.47f && g < 0.53f) || (g > 0.72f && g < 0.78f);
            shake = Math.min(0.14f, (surge ? baseShake * 1.45f : baseShake) * shakeScale);
        }
        if (shake > 0.0f) {
            double horizShake = (Math.sin(t * 4.7) + 0.5 * Math.sin(t * 9.3)) * shake;
            double vertShake = (Math.cos(t * 5.3) + 0.4 * Math.cos(t * 10.1)) * shake * 0.75;
            camX += Math.cos(yawRad) * horizShake;
            camZ += Math.sin(yawRad) * horizShake;
            camY += vertShake;
        }

        double dx = cx - camX;
        double dy = cy - camY;
        double dz = cz - camZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float lookYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float lookPitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));

        this.setPosition(camX, camY, camZ);
        this.setRotation(lookYaw, lookPitch);
    }
}
