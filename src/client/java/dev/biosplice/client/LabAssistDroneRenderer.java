package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.drone.DroneGripAnimation;
import dev.biosplice.drone.DroneMissionState;
import dev.biosplice.drone.LabAssistDroneEntity;
import dev.biosplice.morph.RestraintRigKinematics;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

public final class LabAssistDroneRenderer extends EntityRenderer<LabAssistDroneEntity, LabAssistDroneRenderer.DroneRenderState> {
    private static final Identifier RIG_TEX = BioSpliceMorphLayer.RIG_TEX;
    private static final int[] SLOWNESS_PALETTE = new int[]{0xFF5B8DEF, 0xFF7DD3FC, 0xFF93C5FD};

    public LabAssistDroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.45f;
    }

    @Override
    public DroneRenderState createRenderState() {
        return new DroneRenderState();
    }

    @Override
    public void extractRenderState(LabAssistDroneEntity entity, DroneRenderState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.wireState = entity.syncedWireState();
        state.gripMode = entity.syncedGripMode();
        state.injectProgress = entity.syncedInjectProgress();
        state.vialArmProgress = entity.syncedVialArmProgress();
        state.ageTicks = entity.tickCount + partialTick;
        state.yawDeg = Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        int targetId = entity.syncedTargetEntityId();
        state.hasTarget = false;
        if (targetId >= 0 && entity.level() instanceof net.minecraft.world.level.Level lvl) {
            Entity target = lvl.getEntity(targetId);
            if (target instanceof Entity && target.isAlive()) {
                double ex = Mth.lerp(partialTick, entity.xo, entity.getX());
                double ey = Mth.lerp(partialTick, entity.yo, entity.getY());
                double ez = Mth.lerp(partialTick, entity.zo, entity.getZ());
                double tx = Mth.lerp(partialTick, target.xo, target.getX());
                double ty = Mth.lerp(partialTick, target.yo, target.getY());
                double tz = Mth.lerp(partialTick, target.zo, target.getZ());
                double eyeOffset = target.getEyeY() - target.getY();
                double anchorY = state.gripMode == DroneMissionState.GripMode.STASIS_HELMET
                        ? (ty + eyeOffset)
                        : (ty + target.getBbHeight() * 0.50);
                state.hasTarget = true;
                state.targetDx = (float) (tx - ex);
                state.targetDy = (float) (anchorY - ey);
                state.targetDz = (float) (tz - ez);
                state.targetHalfW = Math.max(0.24f, Math.min(0.46f, target.getBbWidth() * 0.48f));
                state.targetHeadHalfH = Math.max(0.20f, Math.min(0.36f, target.getBbHeight() * 0.16f));
            }
        }
    }

    @Override
    public void submit(DroneRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        super.submit(state, poseStack, collector, cameraState);
        poseStack.pushPose();
        float bob = (float) Math.sin(state.ageTicks * 0.16f) * 0.05f;
        poseStack.translate(0.0, 0.56 + bob, 0.0);

        poseStack.pushPose();
        ClientRenderMath.rotateYDeg(poseStack, -state.yawDeg);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            BioSpliceMorphLayer.drawBox(pose, vc, -0.42f, -0.15f, -0.44f, 0.42f, 0.15f, 0.44f, 0xFF1A2436);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.34f, 0.15f, -0.36f, 0.34f, 0.28f, 0.34f, 0xFF2B394F);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.22f, 0.28f, -0.22f, 0.22f, 0.33f, 0.22f, 0xFF0F172A);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.16f, 0.32f, -0.16f, 0.16f, 0.35f, 0.16f, 0xFF22D3EE);

            BioSpliceMorphLayer.drawBox(pose, vc, -0.48f, -0.11f, -0.30f, -0.42f, 0.11f, 0.30f, 0xFF334155);
            BioSpliceMorphLayer.drawBox(pose, vc, 0.42f, -0.11f, -0.30f, 0.48f, 0.11f, 0.30f, 0xFF334155);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.49f, 0.02f, -0.24f, -0.47f, 0.07f, 0.24f, 0xFFF59E0B);
            BioSpliceMorphLayer.drawBox(pose, vc, 0.47f, 0.02f, -0.24f, 0.49f, 0.07f, 0.24f, 0xFFF59E0B);

            int visorCol = switch (state.wireState) {
                case INJECTING -> 0xFF60A5FA;
                case CAPTURING, TRANSPORTING, RETRACTING -> 0xFFF59E0B;
                default -> 0xFF22D3EE;
            };
            BioSpliceMorphLayer.drawBox(pose, vc, -0.32f, -0.09f, -0.47f, 0.32f, 0.11f, -0.43f, 0xFF0B1220);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.28f, -0.04f, -0.485f, 0.28f, 0.06f, -0.455f, visorCol);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.22f, -0.02f, -0.495f, -0.08f, 0.04f, -0.475f, 0xFFA5F3FC);
            BioSpliceMorphLayer.drawBox(pose, vc, 0.08f, -0.02f, -0.495f, 0.22f, 0.04f, -0.475f, 0xFFA5F3FC);

            BioSpliceMorphLayer.drawBeam(pose, vc, -0.24f, 0.26f, 0.24f, -0.30f, 0.52f, 0.36f, 0.020f, 0xFF475569);
            BioSpliceMorphLayer.drawBeam(pose, vc, 0.24f, 0.26f, 0.24f, 0.30f, 0.52f, 0.36f, 0.020f, 0xFF475569);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.32f, 0.50f, 0.34f, -0.28f, 0.55f, 0.38f, visorCol);
            BioSpliceMorphLayer.drawBox(pose, vc, 0.28f, 0.50f, 0.34f, 0.32f, 0.55f, 0.38f, visorCol);

            BioSpliceMorphLayer.drawBox(pose, vc, -0.24f, -0.21f, -0.24f, 0.24f, -0.15f, 0.24f, 0xFF0F172A);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.16f, -0.23f, -0.16f, 0.16f, -0.19f, 0.16f, 0xFF0E7490);

            float spin = state.ageTicks * 0.55f;
            float pulse = 0.04f + 0.03f * (float) Math.sin(state.ageTicks * 0.45f);
            float[][] pods = {{-0.58f, -0.54f}, {0.58f, -0.54f}, {-0.58f, 0.54f}, {0.58f, 0.54f}};
            for (float[] p : pods) {
                BioSpliceMorphLayer.drawBeam(pose, vc, p[0] * 0.55f, 0.04f, p[1] * 0.55f, p[0], 0.10f, p[1], 0.055f, 0xFF334155);
                BioSpliceMorphLayer.drawBeam(pose, vc, p[0] * 0.55f, -0.06f, p[1] * 0.55f, p[0], 0.04f, p[1], 0.032f, 0xFF1E293B);
                BioSpliceMorphLayer.drawBox(pose, vc, p[0] - 0.15f, -0.05f, p[1] - 0.15f, p[0] + 0.15f, 0.13f, p[1] + 0.15f, 0xFF0F172A);
                BioSpliceMorphLayer.drawBox(pose, vc, p[0] - 0.16f, 0.02f, p[1] - 0.16f, p[0] + 0.16f, 0.07f, p[1] + 0.16f, 0xFF475569);
                float bx = (float) Math.cos(spin) * 0.12f;
                float bz = (float) Math.sin(spin) * 0.12f;
                BioSpliceMorphLayer.drawBeam(pose, vc, p[0] - bx, 0.14f, p[1] - bz, p[0] + bx, 0.14f, p[1] + bz, 0.020f, 0xFF94A3B8);
                BioSpliceMorphLayer.drawBeam(pose, vc, p[0] + bz, 0.14f, p[1] - bx, p[0] - bz, 0.14f, p[1] + bx, 0.020f, 0xFF94A3B8);
                BioSpliceMorphLayer.drawBox(pose, vc, p[0] - 0.09f, -0.10f - pulse, p[1] - 0.09f, p[0] + 0.09f, -0.04f, p[1] + 0.09f, 0xDD38BDF8);
                BioSpliceMorphLayer.drawBox(pose, vc, p[0] - 0.05f, -0.14f - pulse, p[1] - 0.05f, p[0] + 0.05f, -0.07f, p[1] + 0.05f, 0xFFA5F3FC);
            }

            if (state.vialArmProgress > 0.02f) {
                float reach = 0.62f * state.vialArmProgress;
                BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, -0.16f, -0.22f, 0.0f, -0.32f - reach * 0.4f, -0.22f - reach, 0.028f, 0xFF64748B);
                BioSpliceMorphLayer.drawBox(pose, vc, -0.06f, -0.38f - reach * 0.4f, -0.28f - reach, 0.06f, -0.22f - reach * 0.4f, -0.16f - reach, 0xDD4ADE80);
            }
        });
        poseStack.popPose();

        DroneGripAnimation.GripPose gripPose = DroneGripAnimation.evaluate(
                state.wireState,
                state.hasTarget,
                state.injectProgress,
                state.ageTicks
        );
        switch (gripPose) {
            case DroneGripAnimation.GripPose.Stowed() -> renderStowedUnderbelly(poseStack, collector);
            case DroneGripAnimation.GripPose.Deploying(float drop) ->
                    renderActiveGrip(state, poseStack, collector, bob, drop, false, false, 0.0f, 0.0f, 0.0f);
            case DroneGripAnimation.GripPose.Holding() ->
                    renderActiveGrip(state, poseStack, collector, bob, 1.0f, false, false, 0.0f, 0.0f, 0.0f);
            case DroneGripAnimation.GripPose.Injecting(float fill, float flowPhase, float crownGlow) ->
                    renderActiveGrip(state, poseStack, collector, bob, 1.0f, true, false, fill, flowPhase, crownGlow);
            case DroneGripAnimation.GripPose.Retracting(float drop) ->
                    renderActiveGrip(state, poseStack, collector, bob, drop, false, true, 0.0f, 0.0f, 0.0f);
        }
        poseStack.popPose();
    }

    private static void renderStowedUnderbelly(PoseStack poseStack, SubmitNodeCollector collector) {
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            BioSpliceMorphLayer.drawBox(pose, vc, -0.17f, -0.30f, -0.17f, 0.17f, -0.21f, 0.17f, 0xFF0F172A);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.14f, -0.35f, -0.14f, 0.14f, -0.28f, 0.14f, 0x8822D3EE);
        });
    }

    private static void renderActiveGrip(
            DroneRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            float bob,
            float drop,
            boolean injecting,
            boolean retracting,
            float helixFill,
            float flowPhase,
            float crownGlow
    ) {
        float fullTx = state.targetDx;
        float fullTy = state.targetDy - (0.56f + bob);
        float fullTz = state.targetDz;
        if (state.gripMode == DroneMissionState.GripMode.STASIS_HELMET) {
            float tx = fullTx * drop;
            float ty = -0.24f + (fullTy + 0.24f) * drop;
            float tz = fullTz * drop;
            float halfW = state.targetHalfW;
            float halfH = state.targetHeadHalfH;
            int pulseCycle = (int) (state.ageTicks / 16.0f);
            float hx = -tx;
            float topY = -(ty + halfH);
            float botY = -(ty - halfH);
            float hz = tz;

            poseStack.pushPose();
            poseStack.scale(-1.0f, -1.0f, 1.0f);
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                RestraintBoxRenderer.renderStasisHelmetAssembly(
                        pose,
                        vc,
                        0.20f,
                        hx,
                        topY,
                        botY,
                        hz,
                        halfW,
                        halfW,
                        Math.max(0.08f, drop),
                        injecting,
                        injecting,
                        flowPhase,
                        SLOWNESS_PALETTE,
                        pulseCycle,
                        injecting ? 1.0f : (retracting ? Math.max(0.0f, drop - 0.5f) : 0.0f),
                        retracting
                );
                if (injecting && helixFill > 0.01f) {
                    renderHelicalSlownessFlow(pose, vc, 0.20f, hx, topY, hz, halfW, helixFill, flowPhase, crownGlow);
                }
            });
            poseStack.popPose();
        } else {
            float r = state.targetHalfW;
            RestraintRigKinematics.BoxDimensions dims = new RestraintRigKinematics.BoxDimensions(r, state.targetHeadHalfH, r);
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                RestraintBoxRenderer.renderGrapplingHookAndCuff(
                        pose,
                        vc,
                        0.0f,
                        -0.20f,
                        0.0f,
                        fullTx,
                        fullTy,
                        fullTz,
                        dims,
                        Math.max(0.05f, drop),
                        drop,
                        1.0f - drop * 0.65f,
                        1.0f,
                        injecting ? 0xFF60A5FA : 0xFF22D3EE,
                        injecting
                );
                if (injecting && helixFill > 0.01f) {
                    renderLinearSlownessFlow(pose, vc, 0.0f, -0.20f, 0.0f, fullTx, fullTy, fullTz, helixFill, flowPhase);
                }
            });
        }
    }

    private static void renderHelicalSlownessFlow(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ceilingY,
            float hx,
            float topY,
            float hz,
            float halfW,
            float fillFront,
            float flowPhase,
            float crownGlow
    ) {
        float crownY = topY - 0.02f;
        float tetherTop = Math.min(ceilingY, topY - 0.18f);
        float j1x = hx * 0.35f;
        float j1y = tetherTop + (crownY - tetherTop) * 0.36f;
        float j1z = hz * 0.35f;
        float j2x = hx * 0.72f;
        float j2y = tetherTop + (crownY - tetherTop) * 0.72f;
        float j2z = hz * 0.72f;

        int steps = 28;
        float helixRadius = 0.078f;
        float prevX = 0.0f;
        float prevY = 0.0f;
        float prevZ = 0.0f;
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            if (t > fillFront + 0.04f) {
                break;
            }
            float[] spine = evalSpine(0.0f, tetherTop, 0.0f, j1x, j1y, j1z, j2x, j2y, j2z, hx, crownY, hz, t);
            float angle = t * (float) (Math.PI * 5.0);
            float curX = spine[0] + (float) Math.cos(angle) * helixRadius;
            float curY = spine[1];
            float curZ = spine[2] + (float) Math.sin(angle) * helixRadius;
            if (i > 0) {
                BioSpliceMorphLayer.drawBeam(pose, vc, prevX, prevY, prevZ, curX, curY, curZ, 0.022f, 0xCC5B8DEF);
                float nearestSlug = 1.0f;
                for (int slug = 0; slug < 4; slug++) {
                    float pos = (flowPhase + slug * 0.25f) % 1.0f;
                    float d = Math.abs(t - pos);
                    if (d < nearestSlug) {
                        nearestSlug = d;
                    }
                }
                if (nearestSlug < 0.075f) {
                    BioSpliceMorphLayer.drawBeam(pose, vc, prevX, prevY, prevZ, curX, curY, curZ, 0.035f, 0xEE7DD3FC);
                    if (nearestSlug < 0.038f) {
                        BioSpliceMorphLayer.drawBeam(pose, vc, prevX, prevY, prevZ, curX, curY, curZ, 0.026f, 0xFFBAE6FD);
                    }
                }
            }
            prevX = curX;
            prevY = curY;
            prevZ = curZ;
        }
        if (crownGlow > 0.05f) {
            int alpha = Math.min(235, Math.max(40, Math.round(crownGlow * 220.0f)));
            int glowCol = (alpha << 24) | 0x007DD3FC;
            float crownR = Math.max(0.07f, Math.min(0.13f, halfW * 0.42f));
            BioSpliceMorphLayer.drawBox(
                    pose, vc,
                    hx - crownR, topY - 0.072f, hz - crownR,
                    hx + crownR, topY - 0.020f, hz + crownR,
                    glowCol
            );
        }
    }

    private static void renderLinearSlownessFlow(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax, float ay, float az,
            float tx, float ty, float tz,
            float fillFront,
            float flowPhase
    ) {
        int steps = 16;
        float prevX = 0.0f;
        float prevY = 0.0f;
        float prevZ = 0.0f;
        for (int i = 0; i <= steps; i++) {
            float t = i / (float) steps;
            if (t > fillFront + 0.06f) {
                break;
            }
            float angle = t * (float) (Math.PI * 4.0);
            float rad = 0.048f;
            float curX = ax + (tx - ax) * t + (float) Math.cos(angle) * rad;
            float curY = ay + (ty - ay) * t;
            float curZ = az + (tz - az) * t + (float) Math.sin(angle) * rad;
            if (i > 0) {
                BioSpliceMorphLayer.drawBeam(pose, vc, prevX, prevY, prevZ, curX, curY, curZ, 0.020f, 0xCC5B8DEF);
                for (int slug = 0; slug < 3; slug++) {
                    float pos = (flowPhase + slug * 0.333f) % 1.0f;
                    if (Math.abs(t - pos) < 0.07f) {
                        BioSpliceMorphLayer.drawBeam(pose, vc, prevX, prevY, prevZ, curX, curY, curZ, 0.032f, 0xFFBAE6FD);
                    }
                }
            }
            prevX = curX;
            prevY = curY;
            prevZ = curZ;
        }
    }

    private static float[] evalSpine(
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float t
    ) {
        if (t < 0.333f) {
            float f = t / 0.333f;
            return new float[]{x0 + (x1 - x0) * f, y0 + (y1 - y0) * f, z0 + (z1 - z0) * f};
        }
        if (t < 0.666f) {
            float f = (t - 0.333f) / 0.333f;
            return new float[]{x1 + (x2 - x1) * f, y1 + (y2 - y1) * f, z1 + (z2 - z1) * f};
        }
        float f = (t - 0.666f) / 0.334f;
        return new float[]{x2 + (x3 - x2) * f, y2 + (y3 - y2) * f, z2 + (z3 - z2) * f};
    }

    public static final class DroneRenderState extends EntityRenderState {
        DroneMissionState.WireState wireState = DroneMissionState.WireState.IDLE;
        DroneMissionState.GripMode gripMode = DroneMissionState.GripMode.STASIS_HELMET;
        float injectProgress;
        float vialArmProgress;
        float ageTicks;
        float yawDeg;
        boolean hasTarget;
        float targetDx;
        float targetDy;
        float targetDz;
        float targetHalfW;
        float targetHeadHalfH;
    }
}
