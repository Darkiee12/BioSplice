package dev.biosplice.client.mixin;

import org.jspecify.annotations.Nullable;
import dev.biosplice.client.ClientCctvController;
import dev.biosplice.client.ClientEggState;
import dev.biosplice.client.ClientMobModelMorpher;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.domain.eggchamber.EggChamberRenderMath;
import dev.biosplice.domain.eggchamber.TransformationState;
import dev.biosplice.morph.EggStageVisualMath;
import java.util.Optional;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.PodCameraCinematics;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    @SuppressWarnings("NullAway")
    @Final
    private Minecraft minecraft;

    @Shadow
    @SuppressWarnings("NullAway")
    private Entity entity;

    @Shadow
    @SuppressWarnings("NullAway")
    private boolean detached;

    @Shadow
    @SuppressWarnings("NullAway")
    @Final
    private Quaternionf rotation;

    @Shadow
    @SuppressWarnings("NullAway")
    private Vec3 position;

    @Shadow
    @SuppressWarnings("NullAway")
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    @SuppressWarnings("NullAway")
    protected abstract void setPosition(double x, double y, double z);

    @Unique
    private static PodCameraCinematics.CameraSample biosplice$sampleTransformCamera(float partialTicks) {
        BioSpliceConfig cfg = BioSpliceConfig.get();
        float targetRatio = 1.0f;
        String mobIdStr = ClientMorphState.mobId();
        if (!mobIdStr.isEmpty()) {
            Identifier id = Identifier.tryParse(mobIdStr);
            if (id instanceof Identifier) {
                targetRatio = MobCompatRegistry.resolveTargetScale(id) * (ClientMorphState.targetBaby() ? 0.58f : 1.0f);
                var props = ClientMobModelMorpher.getProportions(mobIdStr, ClientMorphState.targetBaby(), ClientMorphState.targetVariant());
                if (props.valid() && !ClientMorphState.targetTopology().isProceduralCube()) {
                    targetRatio *= props.visualHitboxRatio();
                }
            }
        }
        return PodCameraCinematics.evaluateTransformCamera(
                ClientMorphState.phase(),
                ClientMorphState.stage(),
                ClientMorphState.scaleProgress(),
                ClientMorphState.spineTiltProgress(),
                ClientMorphState.helmetProgress(),
                ClientMorphState.anatomyGrowthProgress(),
                targetRatio,
                ClientMorphState.isQuadrupedTarget(),
                ClientMorphState.elapsedTicks() + partialTicks,
                cfg.cameraShakeIntensity / 100.0f,
                cfg.preset == BioSpliceConfig.Preset.COMFORT
        );
    }

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void biosplice$applyCctvZoom(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (ClientCctvController.isActive()) {
            float z = ClientCctvController.currentZoom();
            if (z > 1.001f) {
                cir.setReturnValue(Math.max(15.0f, cir.getReturnValue() / z));
            }
            return;
        }
        if (ClientMorphState.isInsideChamber()) {
            PodCameraCinematics.CameraSample sample = biosplice$sampleTransformCamera(partialTicks);
            if (Math.abs(sample.fovOffsetDeg()) > 0.001f) {
                cir.setReturnValue(Math.max(30.0f, Math.min(125.0f, cir.getReturnValue() + sample.fovOffsetDeg())));
            }
            return;
        }
        BioSpliceConfig cfg = BioSpliceConfig.get();
        float settleOffset = ClientMorphState.acclimationState().cameraSettleOffsetFov(
                partialTicks,
                cfg.cameraShakeIntensity / 100.0f,
                cfg.enableAcclimationEffect && cfg.preset != BioSpliceConfig.Preset.COMFORT
        );
        if (settleOffset > 0.001f) {
            cir.setReturnValue(cir.getReturnValue() + settleOffset);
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
        if (this.entity != null && ClientEggState.view() instanceof ClientEggState.EggView.Active eggActive) {
            biosplice$applyEggCamera(eggActive, partialTicks);
            return;
        }
        if (!ClientMorphState.isInsideChamber() || this.entity == null) {
            if (this.entity != null && this.minecraft.options.getCameraType().isFirstPerson()) {
                dev.biosplice.client.trait.HeadShakeController.ShakeOffsets traitShake =
                        dev.biosplice.client.trait.HeadShakeController.sampleFirstPersonDegrees(
                                this.entity.level(), this.entity.getUUID(), partialTicks
                        );
                if (!traitShake.isZero()) {
                    this.rotation.rotateY((float) Math.toRadians(traitShake.yaw()));
                    this.rotation.rotateX((float) Math.toRadians(traitShake.pitch()));
                    this.rotation.rotateZ((float) Math.toRadians(traitShake.roll()));
                }
            }
            BioSpliceConfig cfg = BioSpliceConfig.get();
            float rollDeg = ClientMorphState.acclimationState().headTiltRollDeg(
                    partialTicks,
                    cfg.cameraShakeIntensity / 100.0f,
                    cfg.enableAcclimationEffect && cfg.preset != BioSpliceConfig.Preset.COMFORT
            );
            if (Math.abs(rollDeg) > 0.001f) {
                this.rotation.rotateZ((float) Math.toRadians(rollDeg));
            }
            return;
        }
        CameraType type = this.minecraft.options.getCameraType();
        double helmetY = ClientMorphState.helmetY();
        double ceilingLimit = helmetY > 0.0 ? helmetY - 0.28 : Double.POSITIVE_INFINITY;
        PodCameraCinematics.CameraSample camSample = biosplice$sampleTransformCamera(partialTicks);
        if (type.isFirstPerson()) {
            double camX = this.position.x + camSample.wobbleX();
            double camY = this.position.y + camSample.eyeHeightOffsetBlocks() + camSample.wobbleY();
            double camZ = this.position.z + camSample.wobbleZ();
            if (helmetY > 0.0 && camY > ceilingLimit) {
                camY = ceilingLimit;
            }
            double floorLimit = this.entity.getY() + 0.22;
            if (camY < floorLimit) {
                camY = floorLimit;
            }
            this.setPosition(camX, camY, camZ);
            if (Math.abs(camSample.dutchRollDeg()) > 0.001f) {
                this.rotation.rotateZ((float) Math.toRadians(camSample.dutchRollDeg()));
            }
            return;
        }
        this.detached = true;
        double cx = ClientMorphState.chamberX();
        double visualHeight = this.entity.getBbHeight();
        if (helmetY > 0.0) {
            visualHeight = Math.min(visualHeight, Math.max(0.55, helmetY - this.entity.getY()));
        }
        double cy = this.entity.getY() + Math.max(0.35, visualHeight * 0.65);
        double cz = ClientMorphState.chamberZ();
        if (cx == 0.0 && cz == 0.0) {
            cx = this.entity.getX();
            cz = this.entity.getZ();
        }
        float viewYaw = this.entity.getYRot() + (type == CameraType.THIRD_PERSON_FRONT ? 180.0f : 0.0f);
        float viewPitch = Math.max(-45.0f, Math.min(65.0f, this.entity.getXRot()));
        double yawRad = Math.toRadians(viewYaw);
        double pitchRad = Math.toRadians(viewPitch);
        double sizeScale = Math.max(0.48, Math.min(1.5, visualHeight / 1.8));
        double dist = ClientCctvController.subjectZoom() * sizeScale;
        double horizDist = dist * Math.cos(pitchRad);
        double camX = cx + Math.sin(yawRad) * horizDist;
        double camY = cy + Math.sin(pitchRad) * dist;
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

        if (!camSample.isNeutral()) {
            camX += Math.cos(yawRad) * camSample.wobbleX() - Math.sin(yawRad) * camSample.wobbleZ();
            camZ += Math.sin(yawRad) * camSample.wobbleX() + Math.cos(yawRad) * camSample.wobbleZ();
            camY += camSample.wobbleY();
        }

        double dx = cx - camX;
        double dy = cy - camY;
        double dz = cz - camZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float lookYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float lookPitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));

        this.setPosition(camX, camY, camZ);
        this.setRotation(lookYaw, lookPitch);
        if (Math.abs(camSample.dutchRollDeg()) > 0.001f) {
            this.rotation.rotateZ((float) Math.toRadians(camSample.dutchRollDeg() * 0.55f));
        }
    }

    @Unique
    private void biosplice$applyEggCamera(ClientEggState.EggView.Active active, float partialTicks) {
        if (!(active.chamberState() instanceof TransformationState.Idle)) {
            biosplice$applyChamberEngineCamera(active, active.chamberState());
            return;
        }
        BioSpliceConfig cfg = BioSpliceConfig.get();
        float shakeScale = cfg.preset == BioSpliceConfig.Preset.COMFORT
                ? 0.25f
                : Math.max(0.0f, Math.min(1.0f, cfg.cameraShakeIntensity / 100.0f));
        boolean itemized = active.phase() == EggStageVisualMath.EggVisualPhase.ITEMIZED;
        double sx = itemized ? this.entity.getX() : active.subjectPos().getX() + 0.5;
        double sy = itemized ? this.entity.getY() : active.subjectPos().getY();
        double sz = itemized ? this.entity.getZ() : active.subjectPos().getZ() + 0.5;
        double ex = itemized ? this.entity.getX() : active.eggPos().getX() + 0.5;
        double ey = itemized ? this.entity.getY() : active.eggPos().getY();
        double ez = itemized ? this.entity.getZ() : active.eggPos().getZ() + 0.5;
        double helmetY = active.hasHelmet() ? active.helmetPos().getY() : sy + 2.4;

        EggStageVisualMath.CameraFraming framing = EggStageVisualMath.evaluateCamera(
                active.phase(),
                active.phaseProgress(partialTicks),
                ClientEggState.exertionImpulse(partialTicks),
                ClientEggState.timeTicks(partialTicks),
                active.overheated(),
                active.crackStage(),
                shakeScale
        );

        CameraType type = this.minecraft.options.getCameraType();
        if (type.isFirstPerson()) {
            this.detached = false;
            boolean atSubject = active.phase() == EggStageVisualMath.EggVisualPhase.SEALING
                    || active.phase() == EggStageVisualMath.EggVisualPhase.LIQUEFYING;
            double cx = atSubject ? sx : ex;
            double baseY = atSubject ? sy : ey;
            double cz = atSubject ? sz : ez;
            double camX = cx + framing.joltOffsetX();
            double camY = baseY + framing.firstPersonEyeY() + framing.joltOffsetY();
            double camZ = cz + framing.joltOffsetZ();
            this.setPosition(camX, camY, camZ);
            if (Math.abs(framing.joltPitchDeg()) > 0.001f) {
                this.rotation.rotateX((float) Math.toRadians(framing.joltPitchDeg()));
            }
            if (Math.abs(framing.joltRollDeg()) > 0.001f) {
                this.rotation.rotateZ((float) Math.toRadians(framing.joltRollDeg()));
            }
            return;
        }

        EggStageVisualMath.CinematicShot shot = EggStageVisualMath.evaluateCinematicShot(
                active.phase(),
                active.phaseProgress(partialTicks),
                ClientEggState.exertionImpulse(partialTicks),
                ClientEggState.timeTicks(partialTicks),
                active.overheated(),
                active.crackStage(),
                shakeScale,
                sx,
                sy,
                sz,
                helmetY,
                ex,
                ey,
                ez
        );

        this.detached = true;
        double cx = shot.targetX();
        double targetY = shot.targetY();
        double cz = shot.targetZ();
        float viewYaw = this.entity.getYRot() + (type == CameraType.THIRD_PERSON_FRONT ? 180.0f : 0.0f);
        float viewPitch = Math.max(-24.0f, Math.min(58.0f, this.entity.getXRot()));
        if (active.phase().isTransforming() && Math.abs(this.entity.getXRot()) > 45.0f) {
            viewPitch = 18.0f;
        }
        double yawRad = Math.toRadians(viewYaw);
        double pitchRad = Math.toRadians(viewPitch);
        double zoomScale = ClientCctvController.subjectZoom() / 2.5;
        double dist = Math.max(1.15, Math.min(6.0, shot.distance() * zoomScale));
        double horizDist = dist * Math.cos(pitchRad);
        double camX = cx + Math.sin(yawRad) * horizDist;
        double camY = targetY + Math.sin(pitchRad) * dist;
        double camZ = cz - Math.cos(yawRad) * horizDist;

        Vec3 targetVec = new Vec3(cx, targetY, cz);
        Vec3 desiredVec = new Vec3(camX, camY, camZ);
        HitResult hit = this.entity.level().clip(new ClipContext(
                targetVec, desiredVec, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this.entity));
        if (hit.getType() != HitResult.Type.MISS) {
            Vec3 hitPos = hit.getLocation();
            Vec3 toCam = hitPos.subtract(targetVec);
            double hitLen = toCam.length();
            if (hitLen > 0.35) {
                Vec3 pulled = targetVec.add(toCam.scale((hitLen - 0.22) / hitLen));
                camX = pulled.x;
                camY = pulled.y;
                camZ = pulled.z;
            }
        }

        camX += Math.cos(yawRad) * shot.joltOffsetX() - Math.sin(yawRad) * shot.joltOffsetZ();
        camZ += Math.sin(yawRad) * shot.joltOffsetX() + Math.cos(yawRad) * shot.joltOffsetZ();
        camY += shot.joltOffsetY();

        double dx = cx - camX;
        double dy = targetY - camY;
        double dz = cz - camZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float lookYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float lookPitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));

        this.setPosition(camX, camY, camZ);
        this.setRotation(lookYaw, lookPitch);
        if (Math.abs(shot.joltRollDeg()) > 0.001f) {
            this.rotation.rotateZ((float) Math.toRadians(shot.joltRollDeg() * 0.65f));
        }
    }

    @Unique
    private void biosplice$applyChamberEngineCamera(
            ClientEggState.EggView.Active active,
            TransformationState state
    ) {
        float rawBlend = ClientEggState.activeCameraBlend();
        float blend = EggChamberRenderMath.smoothstep(rawBlend);
        if (blend <= 0.001f) {
            return;
        }
        this.detached = true;
        double sx = active.subjectPos().getX() + 0.5;
        double sy = active.subjectPos().getY() + 1.15;
        double sz = active.subjectPos().getZ() + 0.5;
        double ex = active.eggPos().getX() + 0.5;
        double ey = active.eggPos().getY() + 0.55;
        double ez = active.eggPos().getZ() + 0.5;

        double sepX = ex - sx;
        double sepZ = ez - sz;
        double sepLen = Math.sqrt(sepX * sepX + sepZ * sepZ);
        double sideX = sepLen > 0.05 ? -sepZ / sepLen : 0.707;
        double sideZ = sepLen > 0.05 ? sepX / sepLen : 0.707;
        double zoomRatio = ClientCctvController.subjectZoom() / 2.5;
        boolean focusTube = state instanceof TransformationState.SubmergeAndPartialMorph
                || state instanceof TransformationState.Dissolve;

        double targetX = focusTube ? sx : (sx + ex) * 0.5;
        double targetY = focusTube ? active.subjectPos().getY() + 0.92 : (sy + ey) * 0.5 + 0.25;
        double targetZ = focusTube ? sz : (sz + ez) * 0.5;
        double baseDist = focusTube ? 2.15 : Math.max(2.75, sepLen * 1.25 + 1.85);
        double dist = Math.max(1.15, Math.min(6.5, baseDist * zoomRatio));
        double heightOffset = (focusTube ? 0.35 : 0.75) * zoomRatio;

        EggChamberRenderMath.Vec3d target = new EggChamberRenderMath.Vec3d(targetX, targetY, targetZ);
        EggChamberRenderMath.Vec3d idealCam = new EggChamberRenderMath.Vec3d(
                targetX + sideX * dist,
                targetY + heightOffset,
                targetZ + sideZ * dist
        );
        Vec3 targetVec = new Vec3(target.x(), target.y(), target.z());
        Vec3 desiredVec = new Vec3(idealCam.x(), idealCam.y(), idealCam.z());
        HitResult hit = this.entity.level().clip(new ClipContext(
                targetVec, desiredVec, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this.entity
        ));
        Optional<EggChamberRenderMath.Vec3d> wallHit = hit.getType() != HitResult.Type.MISS
                ? Optional.of(new EggChamberRenderMath.Vec3d(hit.getLocation().x, hit.getLocation().y, hit.getLocation().z))
                : Optional.empty();
        EggChamberRenderMath.Vec3d safeCam = EggChamberRenderMath.clampCameraPoint(target, idealCam, wallHit, 0.22, 0.55);

        EggChamberRenderMath.Vec3d fpOrigin = new EggChamberRenderMath.Vec3d(this.position.x, this.position.y, this.position.z);
        EggChamberRenderMath.Vec3d finalCam = fpOrigin.lerp(safeCam, blend);

        double dx = target.x() - finalCam.x();
        double dy = target.y() - finalCam.y();
        double dz = target.z() - finalCam.z();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float lookYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float lookPitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));

        this.setPosition(finalCam.x(), finalCam.y(), finalCam.z());
        this.setRotation(lookYaw, lookPitch);
    }
}
