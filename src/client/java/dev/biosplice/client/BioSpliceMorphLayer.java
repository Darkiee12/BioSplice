package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.biosplice.block.RestraintArmBlock;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.CubeMobKind;
import dev.biosplice.morph.CubeMorphGeometry;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.TargetPaletteExtractor;
import dev.biosplice.morph.TopologyMorphPolicy;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import virtuoel.pehkui.api.ScaleTypes;

import java.util.ArrayList;
import java.util.List;

public final class BioSpliceMorphLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public BioSpliceMorphLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            AvatarRenderState state,
            float yRot,
            float xRot
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || state.id < 0 || !ClientMorphState.pushRenderSubject(state.id)) {
            return;
        }
        try {
            if (!ClientMorphState.isInsideChamber()) {
                return;
            }
            Entity rawSubject = mc.level.getEntity(state.id);
            Player subjectPlayer = rawSubject instanceof Player p ? p : (state.id == mc.player.getId() ? mc.player : null);
            if (subjectPlayer == null) {
                return;
            }
            MobMorphRigLayer.markPlayerRigRendered(subjectPlayer.getId());

            int[] liquidPalette = ClientMobTextureCache.resolveTargetPalette(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant(),
                    ClientMorphState.targetSkinUuid()
            );
            boolean pulsesEnabled = BioSpliceConfig.get().enableLiquidPulses;

            BodySwapPlan swapPlan = ClientMorphState.bodySwapPlan();
            float limbsPNow = ClientMorphState.limbsProgress();
            boolean wipingArms = swapPlan.arms().isAbsorbing();
            boolean wipingLegs = swapPlan.legs().isAbsorbing();
            float armCuffRetract = swapPlan.arms().cuffRetractFactor();
            float legCuffRetract = swapPlan.legs().cuffRetractFactor();

            if (ClientMorphState.isTransforming()) {
                PlayerModel pm = getParentModel();
                float limbsP = limbsPNow;
                float torsoP = ClientMorphState.torsoProgress();
                float headP = ClientMorphState.headProgress();
                int[] targetPixels = ClientMobTextureCache.resolveFilledMobPixels(
                        ClientMorphState.mobId(),
                        ClientMorphState.targetBaby(),
                        ClientMorphState.targetVariant(),
                        ClientMorphState.targetSkinUuid()
                );
                String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
                DirectionalSkinMath.TorsoSpreadOrigin torsoOrigin = swapPlan.anatomy().isLimbless()
                        ? DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE
                        : DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS;
                DirectionalSkinMath.HeadSpreadOrigin headOrigin = swapPlan.isFusedBody()
                        ? DirectionalSkinMath.HeadSpreadOrigin.CROWN_DOWN
                        : DirectionalSkinMath.HeadSpreadOrigin.NECK_UP;
                float headSkinP = swapPlan.isFusedBody()
                        ? MorphProportionMath.fusedHeadSkinSpreadProgress(headP)
                        : headP;
                boolean wipingHead = swapPlan.head() instanceof BodySwapPlan.RegionState.MergingIntoCore;
                Identifier directionalTex = targetPixels != null
                        ? DirectionalMorphSkinCache.getOverlayTexture(subjectPlayer.getUUID(), targetKey, targetPixels, liquidPalette[0], limbsP, torsoP, headSkinP, torsoOrigin, headOrigin)
                        : null;
                if (directionalTex != null) {
                    if (limbsP > 0.005f) {
                        if (!wipingArms) {
                            submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.leftArm, 1.06f, 0.0625f, 0.3125f);
                            submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.rightArm, 1.06f, -0.0625f, 0.3125f);
                        }
                        if (!wipingLegs) {
                            submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.leftLeg, 1.06f, 0.0f, 0.375f);
                            submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.rightLeg, 1.06f, 0.0f, 0.375f);
                        }
                    }
                    if (torsoP > 0.005f) {
                        submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.body, 1.06f, 0.0f, 0.375f);
                    }
                    if (headSkinP > 0.005f && !wipingHead && !swapPlan.hidePlayerHead()) {
                        submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.head, 1.06f, 0.0f, -0.25f);
                    }
                } else {
                    Identifier liveMobTex = ClientMorphState.resolveTargetSkinTexture();
                    if (liveMobTex != null) {
                        if (!wipingArms) {
                            submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.leftArm, limbsP, 1.06f, 0.0625f, 0.3125f);
                            submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.rightArm, limbsP, 1.06f, -0.0625f, 0.3125f);
                        }
                        if (!wipingLegs) {
                            submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.leftLeg, limbsP, 1.06f, 0.0f, 0.375f);
                            submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.rightLeg, limbsP, 1.06f, 0.0f, 0.375f);
                        }
                        submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.body, torsoP, 1.06f, 0.0f, 0.375f);
                        if (!wipingHead && !swapPlan.hidePlayerHead()) {
                            submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.head, headSkinP, 1.06f, 0.0f, -0.25f);
                        }
                    }
                }
                if ((wipingArms || wipingLegs || wipingHead) && state.skin != null && state.skin.body() != null) {
                    Identifier playerSkinTex = state.skin.body().texturePath();
                    if (swapPlan.arms() instanceof BodySwapPlan.LimbState.Absorbing armAbsorb && armAbsorb.visibleFraction().value() > 0.01f) {
                        float armVis = armAbsorb.visibleFraction().value();
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, directionalTex, packedLight, pm.leftArm, pm.leftSleeve, state.showLeftSleeve, armVis, liquidPalette[0]);
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, directionalTex, packedLight, pm.rightArm, pm.rightSleeve, state.showRightSleeve, armVis, liquidPalette[0]);
                    }
                    if (swapPlan.legs() instanceof BodySwapPlan.LimbState.Absorbing legAbsorb && legAbsorb.visibleFraction().value() > 0.01f) {
                        float legVis = legAbsorb.visibleFraction().value();
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, directionalTex, packedLight, pm.leftLeg, pm.leftPants, state.showLeftPants, legVis, liquidPalette[0]);
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, directionalTex, packedLight, pm.rightLeg, pm.rightPants, state.showRightPants, legVis, liquidPalette[0]);
                    }
                    if (swapPlan.head() instanceof BodySwapPlan.RegionState.MergingIntoCore(dev.biosplice.type.UnitInterval headVisible)
                            && headVisible.value() > 0.01f) {
                        ClientMobModelMorpher.submitWipedPlayerHead(collector, poseStack, playerSkinTex, directionalTex, packedLight, pm.head, pm.hat, state.showHat, headVisible.value(), liquidPalette[0]);
                    }
                }
            }

            MorphPhase curPhase = ClientMorphState.phase();
            boolean curRestrained = ClientMorphState.isRestrained();
            boolean curTargetBaby = ClientMorphState.targetBaby();
            boolean curQuadruped = swapPlan.anatomy().isQuadruped();
            double curHelmetY = ClientMorphState.helmetY();
            float anatomy = ClientMorphState.anatomyGrowthProgress();
            float spineP = ClientMorphState.spineTiltProgress();
            float babyP = ClientMorphState.babyScaleProgress();
            float helmetP = ClientMorphState.helmetProgress();
            float wristP = RestraintRigKinematics.resolveLimbArmExtend(ClientMorphState.wristRestraintProgress(), swapPlan.arms());
            float ankleP = RestraintRigKinematics.resolveLimbArmExtend(ClientMorphState.ankleRestraintProgress(), swapPlan.legs());
            int ticks = ClientMorphState.elapsedTicks();
            boolean injecting = curPhase == MorphPhase.INJECTING
                    || curPhase == MorphPhase.PARTIAL_MORPH;
            float pulsePos = (ticks % 20) / 20.0f;
            String mob = ClientMorphState.mobPath();
            float torsoPNow = ClientMorphState.torsoProgress();
            float headPNow = ClientMorphState.headProgress();
            TopologyMorphPolicy morphPolicy = ClientMorphState.targetMorphPolicy();
            boolean slimeMob = morphPolicy.topology().isProceduralCube();
            CubeMorphGeometry.CubeBodyPose cubePose = (slimeMob && ClientMorphState.isTransforming())
                    ? CubeMorphGeometry.evaluate(torsoPNow, headPNow, ticks)
                    : CubeMorphGeometry.CubeBodyPose.HIDDEN;

            MorphProportionMath.TargetProportions targetProps = ClientMorphState.isTransforming()
                    ? ClientMobModelMorpher.getProportions(ClientMorphState.mobId(), curTargetBaby, ClientMorphState.targetVariant())
                    : MorphProportionMath.TargetProportions.IDENTITY;
            boolean hasRealSwappableModel = targetProps.valid();
            if (anatomy > 0.02f && !hasRealSwappableModel) {
                collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                        renderTargetAnatomy(pose, vc, mob, anatomy, torsoPNow, headPNow, ticks));
            }

            boolean hasBabyScale = curTargetBaby && babyP > 0.02f;
            boolean hasSpineTilt = curQuadruped && spineP > 0.02f;
            Matrix4f modelToUpright = ClientMobModelMorpher.buildModelToUprightMatrix(hasSpineTilt, spineP, hasBabyScale, babyP);
            PlayerModel pm = getParentModel();
            float wristAnchorY = wipingArms ? MorphProportionMath.slideLimbAnchorY(0.06f, 0.56f, swapPlan.arms().absorbVisibleFraction()) : 0.56f;
            float ankleAnchorY = wipingLegs ? MorphProportionMath.slideLimbAnchorY(0.06f, 0.68f, swapPlan.legs().absorbVisibleFraction()) : 0.68f;
            float[] headPos = transformModelPartPoint(pm.head, 0.0f, -0.25f, 0.0f, modelToUpright);
            float[] leftWristPos = transformModelPartPoint(pm.leftArm, 0.0625f, wristAnchorY, 0.0f, modelToUpright);
            float[] rightWristPos = transformModelPartPoint(pm.rightArm, -0.0625f, wristAnchorY, 0.0f, modelToUpright);
            float[] leftAnklePos = transformModelPartPoint(pm.leftLeg, 0.0f, ankleAnchorY, 0.0f, modelToUpright);
            float[] rightAnklePos = transformModelPartPoint(pm.rightLeg, 0.0f, ankleAnchorY, 0.0f, modelToUpright);
            float babyCuffScale = curTargetBaby ? (1.0f - 0.50f * babyP) : 1.0f;
            float armNormScale = Math.max(0.18f, Math.min(1.65f, (Math.abs(pm.rightArm.xScale) + Math.abs(pm.rightArm.zScale)) * 0.5f)) * babyCuffScale;
            float legNormScale = Math.max(0.18f, Math.min(1.65f, (Math.abs(pm.rightLeg.xScale) + Math.abs(pm.rightLeg.zScale)) * 0.5f)) * babyCuffScale;
            float torsoNormP = ClientMorphState.torsoProgress();
            float armInwardBlend = 1.0f - Math.max(0.0f, 1.0f - Math.min(1.0f, armNormScale)) * 0.45f * torsoNormP;
            leftWristPos[0] *= armInwardBlend;
            rightWristPos[0] *= armInwardBlend;
            float armAbsorbShrink = wipingArms ? (0.72f + 0.28f * swapPlan.arms().absorbVisibleFraction()) : 1.0f;
            float legAbsorbShrink = wipingLegs ? (0.72f + 0.28f * swapPlan.legs().absorbVisibleFraction()) : 1.0f;
            float wristCuffHalf = Math.max(0.024f, Math.min(0.26f, 0.150f * armNormScale * armAbsorbShrink));
            float ankleCuffHalf = Math.max(0.024f, Math.min(0.24f, 0.122f * legNormScale * legAbsorbShrink));
            boolean defaultWristVertical = (!curQuadruped || spineP < 0.45f);
            dev.biosplice.morph.RestraintAnchorMapper.AnchorSet playerAnchors = new dev.biosplice.morph.RestraintAnchorMapper.AnchorSet(
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(rightWristPos[0], rightWristPos[1], rightWristPos[2], wristCuffHalf, defaultWristVertical),
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(leftWristPos[0], leftWristPos[1], leftWristPos[2], wristCuffHalf, defaultWristVertical),
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(rightAnklePos[0], rightAnklePos[1], rightAnklePos[2], ankleCuffHalf, false),
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(leftAnklePos[0], leftAnklePos[1], leftAnklePos[2], ankleCuffHalf, false)
            );
            dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout targetLimbLayout = ClientMorphState.isTransforming()
                    ? ClientMobModelMorpher.getTargetLimbLayout(ClientMorphState.mobId(), curTargetBaby, ClientMorphState.targetVariant(), babyP)
                    : dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.EMPTY;
            dev.biosplice.morph.RestraintAnchorMapper.AnchorSet resolvedAnchors = dev.biosplice.morph.RestraintAnchorMapper.resolveFor(
                    mob, playerAnchors, targetLimbLayout, swapPlan
            );
            RestraintRigKinematics.CuffAxis torsoCuffAxis = morphPolicy.resolveTorsoCuffAxis(hasSpineTilt, spineP);
            float[] torsoCenterPos;
            RestraintRigKinematics.BoxDimensions torsoCoreDims;
            if (cubePose instanceof CubeMorphGeometry.CubeBodyPose.Forming cube) {
                torsoCenterPos = new float[]{0.0f, cube.uprightCenterY(babyCuffScale), 0.0f};
                torsoCoreDims = RestraintRigKinematics.computeCubeCoreCuffDimensions(cube, babyCuffScale);
            } else {
                torsoCenterPos = transformModelPartPoint(pm.body, 0.0f, 0.375f, 0.0f, modelToUpright);
                torsoCoreDims = RestraintRigKinematics.computeLimblessTorsoCuffDimensions(
                        pm.body.xScale, pm.body.yScale, pm.body.zScale, babyCuffScale, torsoCuffAxis
                );
            }
            float headPartScale = Math.max(0.45f, Math.min(1.35f, (Math.abs(pm.head.xScale) + Math.abs(pm.head.yScale) + Math.abs(pm.head.zScale)) / 3.0f));

            poseStack.pushPose();
            if (hasSpineTilt || hasBabyScale) {
                poseStack.translate(0.0, 1.501, 0.0);
                poseStack.scale(1.0f / 0.9375f, 1.0f / 0.9375f, 1.0f / 0.9375f);
                poseStack.scale(-1.0f, -1.0f, 1.0f);
                if (hasSpineTilt) {
                    poseStack.translate(0.0, 0.58 * spineP, 0.0);
                    poseStack.mulPose(new Matrix4f().rotate(Axis.XP.rotationDegrees(76.0f * spineP)));
                    poseStack.translate(0.0, -0.72 * spineP, 0.0);
                }
                if (hasBabyScale) {
                    float inv = 1.0f / Math.max(0.25f, 1.0f - 0.50f * babyP);
                    poseStack.scale(inv, inv, inv);
                }
                poseStack.scale(-1.0f, -1.0f, 1.0f);
                poseStack.scale(0.9375f, 0.9375f, 0.9375f);
                poseStack.translate(0.0, -1.501, 0.0);
            }

            if (ClientMorphState.isTransforming()) {
                ClientMobModelMorpher.submitSwappedMobParts(
                        collector,
                        poseStack,
                        packedLight,
                        ClientMorphState.mobId(),
                        curTargetBaby,
                        ClientMorphState.targetVariant(),
                        babyP,
                        swapPlan,
                        ClientMorphState.torsoProgress()
                );
            }

            RestraintRigKinematics.ArmRigState rig = ClientMorphState.rigState();
            float bodyRot = state.bodyRot;
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                if (rig.preScanProgress() > 0.005f && rig.preScanProgress() < 0.995f) {
                    RestraintBoxRenderer.renderFullRoomBlueScan(pose, vc, 0.0f, -0.78f, 1.52f, 0.0f, 1.65f, 1.65f, rig.preScanProgress(), -1.0f);
                } else if (curPhase == MorphPhase.PARTIAL_MORPH) {
                    float scanY = -0.50f + (float) (Math.sin(ticks * 0.08) * 0.5 + 0.5) * 1.95f;
                    drawBox(pose, vc, -0.58f, scanY, -0.58f, 0.58f, scanY + 0.03f, -0.53f, 0xCC22D3EE);
                    drawBox(pose, vc, -0.58f, scanY, 0.53f, 0.58f, scanY + 0.03f, 0.58f, 0xCC22D3EE);
                    drawBox(pose, vc, -0.58f, scanY, -0.53f, -0.53f, scanY + 0.03f, 0.53f, 0xCC22D3EE);
                    drawBox(pose, vc, 0.53f, scanY, -0.53f, 0.58f, scanY + 0.03f, 0.53f, 0xCC22D3EE);
                }

                if (!curRestrained && curPhase != MorphPhase.STABILIZING) {
                    return;
                }

                float babyScale = curTargetBaby ? (1.0f - 0.50f * babyP) : 1.0f;
                float effectiveHelmetP = morphPolicy.resolveHelmetExtend(helmetP, swapPlan);
                if (effectiveHelmetP > 0.01f) {
                    float pehkuiH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(subjectPlayer).getScale());
                    float relHelmet = curHelmetY > 0.0
                            ? (float) (curHelmetY - subjectPlayer.getY())
                            : 2.8f;
                    float ceilingY = Math.min(-0.95f, 1.501f - (Math.max(1.2f, Math.min(6.5f, relHelmet)) + 0.35f) / (pehkuiH * 0.9375f));
                    float effHeadScale = headPartScale * babyScale;
                    float hx = headPos[0];
                    float hy = headPos[1];
                    float hz = headPos[2];
                    float halfW = Math.max(0.09f, 0.30f * effHeadScale);
                    float halfH = Math.max(0.09f, 0.28f * effHeadScale);
                    float dropSpan = Math.max(0.75f, (hy - halfH) - ceilingY);
                    float dropOffset = (1.0f - effectiveHelmetP) * dropSpan;
                    float topY = hy - halfH - dropOffset;
                    float botY = hy + halfH - dropOffset;
                    if (slimeMob) {
                        CubeMorphGeometry.HelmetBox hb = CubeMorphGeometry.resolveHelmetBox(
                                hx, hy, hz, halfW, halfH, dropOffset, cubePose, headPNow, babyScale
                        );
                        hx = hb.hx();
                        hz = hb.hz();
                        halfW = hb.halfW();
                        topY = hb.topY();
                        botY = hb.botY();
                    }
                    RestraintBoxRenderer.renderStasisHelmetAssembly(
                            pose, vc, ceilingY, hx, topY, botY, hz, halfW, halfW,
                            effectiveHelmetP, injecting, pulsesEnabled, pulsePos, liquidPalette, ticks / 20,
                            rig.pinDepth(), rig.retracting()
                    );
                }

                boolean[] usedAnchors = null;
                if (wristP > 0.05f || ankleP > 0.05f) {
                    List<float[]> activeTargets = new ArrayList<>();
                    if (wristP > 0.05f) {
                        var ru = resolvedAnchors.rightUpper();
                        var lu = resolvedAnchors.leftUpper();
                        activeTargets.add(new float[]{ru.x(), ru.y(), ru.z(), wristP, ru.verticalCuff() ? 1.0f : 0.0f, ru.cuffHalf()});
                        activeTargets.add(new float[]{lu.x(), lu.y(), lu.z(), wristP, lu.verticalCuff() ? 1.0f : 0.0f, lu.cuffHalf()});
                    }
                    if (ankleP > 0.05f) {
                        var rl = resolvedAnchors.rightLower();
                        var ll = resolvedAnchors.leftLower();
                        activeTargets.add(new float[]{rl.x(), rl.y(), rl.z(), ankleP, rl.verticalCuff() ? 1.0f : 0.0f, rl.cuffHalf()});
                        activeTargets.add(new float[]{ll.x(), ll.y(), ll.z(), ankleP, ll.verticalCuff() ? 1.0f : 0.0f, ll.cuffHalf()});
                    }
                    float armP = Math.max(wristP, ankleP);
                    usedAnchors = renderConnectedArms(mc, subjectPlayer, bodyRot, activeTargets.toArray(new float[0][]), armP, injecting && pulsesEnabled, pulsePos, 0.9375f, liquidPalette, ticks / 20, rig, pose, vc);
                }

                if (swapPlan.anatomy().isLimbless()) {
                    RestraintRigKinematics.ArmRigState coreRig = RestraintRigKinematics.evaluateLimblessCoreRig(
                            true, limbsPNow, curPhase, ClientMorphState.stabilizeProgress()
                    );
                    if (!(coreRig.phase() instanceof RestraintRigKinematics.RigPhase.Stowed)) {
                        renderLimblessTorsoConnectedArm(
                                mc, subjectPlayer, bodyRot, torsoCenterPos, torsoCoreDims, usedAnchors,
                                coreRig, injecting && pulsesEnabled, pulsePos, 0.9375f,
                                liquidPalette, ticks / 20, pose, vc, torsoCuffAxis
                        );
                    }
                }
            });
            poseStack.popPose();
        } finally {
            ClientMorphState.popRenderSubject();
        }
    }

    private static float[] transformModelPartPoint(
            net.minecraft.client.model.geom.ModelPart part,
            float lx,
            float ly,
            float lz,
            Matrix4f modelToUpright
    ) {
        PoseStack tmp = new PoseStack();
        part.translateAndRotate(tmp);
        Vector4f p = new Vector4f(lx, ly, lz, 1.0f);
        tmp.last().pose().transform(p);
        modelToUpright.transform(p);
        return new float[]{p.x, p.y, p.z};
    }

    private static void submitDirectionalPart(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier tex,
            int packedLight,
            net.minecraft.client.model.geom.ModelPart part,
            float inflate,
            float centerOffsetX,
            float centerOffsetY
    ) {
        if (!part.visible) {
            return;
        }
        Vector3f localCenter = new Vector3f(centerOffsetX * part.xScale, centerOffsetY * part.yScale, 0.0f);
        localCenter.rotate(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot));
        float cx = part.x / 16.0f + localCenter.x;
        float cy = part.y / 16.0f + localCenter.y;
        float cz = part.z / 16.0f + localCenter.z;
        poseStack.pushPose();
        poseStack.translate(cx, cy, cz);
        poseStack.scale(inflate, inflate, inflate);
        poseStack.translate(-cx, -cy, -cz);
        collector.submitModelPart(
                part,
                poseStack,
                RenderTypes.entityCutout(tex),
                packedLight,
                OverlayTexture.NO_OVERLAY,
                null,
                0xFFFFFFFF
        );
        poseStack.popPose();
    }

    private static void submitWavePart(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier tex,
            int packedLight,
            net.minecraft.client.model.geom.ModelPart part,
            float frac,
            float inflate,
            float centerOffsetX,
            float centerOffsetY
    ) {
        if (!part.visible || frac <= 0.02f) {
            return;
        }
        boolean opaque = frac >= 0.96f;
        int alpha = opaque ? 255 : Math.max(28, Math.min(255, Math.round(frac * 255.0f)));
        int tint = (alpha << 24) | 0xFFFFFF;
        Vector3f localCenter = new Vector3f(centerOffsetX * part.xScale, centerOffsetY * part.yScale, 0.0f);
        localCenter.rotate(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot));
        float cx = part.x / 16.0f + localCenter.x;
        float cy = part.y / 16.0f + localCenter.y;
        float cz = part.z / 16.0f + localCenter.z;
        float sx = Math.max(inflate, 1.0f + 0.045f / Math.max(0.25f, Math.abs(part.xScale)));
        float sy = Math.min(inflate, 1.06f);
        float sz = Math.max(inflate, 1.0f + 0.045f / Math.max(0.25f, Math.abs(part.zScale)));
        poseStack.pushPose();
        poseStack.translate(cx, cy, cz);
        poseStack.scale(sx, sy, sz);
        poseStack.translate(-cx, -cy, -cz);
        collector.submitModelPart(
                part,
                poseStack,
                opaque ? RenderTypes.entityCutout(tex) : RenderTypes.entityTranslucentEmissive(tex),
                packedLight,
                OverlayTexture.NO_OVERLAY,
                null,
                tint
        );
        poseStack.popPose();
    }

    private static float stageCurve(float g, float start, float end) {
        if (g <= start) return 0.0f;
        if (g >= end) return 1.0f;
        return (g - start) / Math.max(0.01f, end - start);
    }

    private static void drawSegmentedTail(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float tailG,
            int ticks,
            int segments,
            float segLen,
            float halfW,
            float startY,
            float startZ,
            float droopPerSeg,
            int baseColor,
            int tipColor
    ) {
        if (tailG <= 0.02f) {
            return;
        }
        float curX = 0.0f;
        float curY = startY;
        float curZ = startZ;
        int visibleSegs = Math.max(1, (int) Math.ceil(segments * tailG));
        for (int i = 0; i < visibleSegs; i++) {
            float segFrac = Math.min(1.0f, (tailG * segments) - i);
            float len = segLen * segFrac;
            float wave = (float) Math.sin(ticks * 0.28f - i * 0.65f) * (0.045f + i * 0.018f) * tailG;
            float nextX = curX + wave;
            float nextY = curY + droopPerSeg * segFrac;
            float nextZ = curZ + len;
            float taper = halfW * (1.0f - (i / (float) (segments + 2)) * 0.45f);
            int col = (i >= segments - 2) ? tipColor : baseColor;
            drawBox(
                    pose, vc,
                    Math.min(curX, nextX) - taper,
                    Math.min(curY, nextY) - taper,
                    curZ,
                    Math.max(curX, nextX) + taper,
                    Math.max(curY, nextY) + taper,
                    nextZ,
                    col
            );
            curX = nextX;
            curY = nextY;
            curZ = nextZ;
        }
    }

    static void renderTargetAnatomy(PoseStack.Pose pose, VertexConsumer vc, String mob, float g, float torsoP, float headP, int ticks) {
        float headG = stageCurve(g, 0.00f, 0.40f);
        float bodyG = stageCurve(g, 0.22f, 0.72f);
        float tailG = stageCurve(g, 0.40f, 1.00f);
        switch (mob) {
            case "parrot" -> {
                float beakLen = 0.26f * headG;
                drawBox(pose, vc, -0.07f, -0.26f, -0.26f - beakLen, 0.07f, -0.15f, -0.25f, 0xFF1F2937);
                drawBox(pose, vc, -0.05f, -0.17f, -0.26f - beakLen * 0.9f, 0.05f, -0.09f, -0.26f - beakLen * 0.4f, 0xFF374151);
                drawBox(pose, vc, -0.03f, -0.52f - 0.22f * headG, -0.14f, 0.03f, -0.48f, 0.16f, 0xFFEF4444);
                float wingSpan = 0.65f * bodyG;
                float flap = (float) Math.sin(ticks * 0.45f) * 0.12f * bodyG;
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.28f - wingSpan, 0.08f + flap, 0.06f, -0.24f, 0.56f + flap, 0.16f, 0xFF2563EB);
                    drawBox(pose, vc, 0.24f, 0.08f + flap, 0.06f, 0.28f + wingSpan, 0.56f + flap, 0.16f, 0xFF2563EB);
                }
                drawSegmentedTail(pose, vc, tailG, ticks, 5, 0.13f, 0.08f, 0.56f, 0.14f, 0.03f, 0xFFFACC15, 0xFFEF4444);
            }
            case "chicken" -> {
                float beakLen = 0.22f * headG;
                drawBox(pose, vc, -0.08f, -0.24f, -0.25f - beakLen, 0.08f, -0.15f, -0.25f, 0xFFF59E0B);
                drawBox(pose, vc, -0.04f, -0.15f, -0.25f - beakLen * 0.6f, 0.04f, -0.05f, -0.25f, 0xFFDC2626);
                drawBox(pose, vc, -0.03f, -0.50f - 0.18f * headG, -0.10f, 0.03f, -0.48f, 0.12f, 0xFFDC2626);
                float wingSpan = 0.48f * bodyG;
                float flap = (float) Math.sin(ticks * 0.55f) * 0.10f * bodyG;
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.28f - wingSpan, 0.12f + flap, -0.06f, -0.24f, 0.52f + flap, 0.14f, 0xFFF8FAFC);
                    drawBox(pose, vc, 0.24f, 0.12f + flap, -0.06f, 0.28f + wingSpan, 0.52f + flap, 0.14f, 0xFFF8FAFC);
                }
            }
            case "spider", "cave_spider" -> {
                float legLen = 0.85f * bodyG;
                if (bodyG > 0.02f) {
                    for (int i = 0; i < 4; i++) {
                        float yBase = 0.18f + i * 0.17f;
                        float swing = (float) Math.sin(ticks * 0.35f + i * 1.1f) * 0.07f * bodyG;
                        drawBox(pose, vc, -0.24f - legLen, yBase + swing, -0.04f, -0.20f, yBase + 0.08f + swing, 0.04f, 0xFF1F1A24);
                        drawBox(pose, vc, 0.20f, yBase - swing, -0.04f, 0.24f + legLen, yBase + 0.08f - swing, 0.04f, 0xFF1F1A24);
                    }
                }
                if (headG > 0.05f) {
                    drawBox(pose, vc, -0.20f, -0.32f, -0.27f, -0.12f, -0.24f, -0.25f, 0xFFFF1E1E);
                    drawBox(pose, vc, 0.12f, -0.32f, -0.27f, 0.20f, -0.24f, -0.25f, 0xFFFF1E1E);
                    drawBox(pose, vc, -0.10f, -0.38f, -0.27f, -0.04f, -0.32f, -0.25f, 0xFFFF1E1E);
                    drawBox(pose, vc, 0.04f, -0.38f, -0.27f, 0.10f, -0.32f, -0.25f, 0xFFFF1E1E);
                }
            }
            case "wolf", "fox", "cat" -> {
                int fur = "fox".equals(mob) ? 0xFFEA580C : ("cat".equals(mob) ? 0xFFF59E0B : 0xFFD4D4D8);
                int tip = "wolf".equals(mob) ? 0xFF94A3B8 : 0xFFF8FAFC;
                drawBox(pose, vc, -0.09f, -0.24f, -0.25f - 0.26f * headG, 0.09f, -0.10f, -0.25f, fur);
                drawBox(pose, vc, -0.22f, -0.50f - 0.16f * headG, -0.06f, -0.10f, -0.48f, 0.06f, fur);
                drawBox(pose, vc, 0.10f, -0.50f - 0.16f * headG, -0.06f, 0.22f, -0.48f, 0.06f, fur);
                drawSegmentedTail(pose, vc, tailG, ticks, 6, 0.12f, 0.065f, 0.58f, 0.14f, 0.02f, fur, tip);
            }
            case "dolphin" -> {
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.05f, 0.05f, 0.14f, 0.05f, 0.42f, 0.14f + 0.42f * bodyG, 0xFF7FA6C4);
                    drawBox(pose, vc, -0.24f - 0.38f * bodyG, 0.26f, -0.04f, -0.22f, 0.40f, 0.12f, 0xFF7FA6C4);
                    drawBox(pose, vc, 0.22f, 0.26f, -0.04f, 0.24f + 0.38f * bodyG, 0.40f, 0.12f, 0xFF7FA6C4);
                }
                drawBox(pose, vc, -0.07f, -0.24f, -0.25f - 0.30f * headG, 0.07f, -0.14f, -0.25f, 0xFF93B8D4);
                drawSegmentedTail(pose, vc, tailG, ticks, 5, 0.14f, 0.08f, 0.92f, 0.12f, 0.06f, 0xFF7FA6C4, 0xFF6B93B2);
                if (tailG > 0.4f) {
                    float fluke = (tailG - 0.4f) / 0.6f;
                    drawBox(pose, vc, -0.36f * fluke, 1.24f, 0.58f, 0.36f * fluke, 1.34f, 0.82f, 0xFF6B93B2);
                }
            }
            case "salmon" -> {
                drawBox(pose, vc, -0.06f, -0.24f, -0.25f - 0.22f * headG, 0.06f, -0.14f, -0.25f, 0xFF5A6B47);
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.03f, 0.06f, 0.14f, 0.03f, 0.44f, 0.14f + 0.28f * bodyG, 0xFF6B7B52);
                    drawBox(pose, vc, -0.20f - 0.26f * bodyG, 0.28f, -0.02f, -0.18f, 0.38f, 0.10f, 0xFFD96B52);
                    drawBox(pose, vc, 0.18f, 0.28f, -0.02f, 0.20f + 0.26f * bodyG, 0.38f, 0.10f, 0xFFD96B52);
                }
                drawSegmentedTail(pose, vc, tailG, ticks, 5, 0.13f, 0.065f, 0.90f, 0.10f, 0.05f, 0xFFB8473C, 0xFF5A6B47);
                if (tailG > 0.35f) {
                    float fin = (tailG - 0.35f) / 0.65f;
                    float sway = (float) Math.sin(ticks * 0.42f) * 0.14f * fin;
                    drawBox(pose, vc, sway - 0.04f, 1.08f - 0.22f * fin, 0.62f, sway + 0.04f, 1.38f + 0.16f * fin, 0.86f, 0xFF5A6B47);
                }
            }
            case "enderman" -> {
                float stretch = 0.55f * bodyG;
                drawBox(pose, vc, -0.22f, -0.30f, -0.27f, -0.07f, -0.23f, -0.25f, 0xFFD946EF);
                drawBox(pose, vc, 0.07f, -0.30f, -0.27f, 0.22f, -0.23f, -0.25f, 0xFFD946EF);
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.92f - stretch, 0.12f, -0.06f, -0.78f, 0.24f, 0.06f, 0xFF111118);
                    drawBox(pose, vc, 0.78f, 0.12f, -0.06f, 0.92f + stretch, 0.24f, 0.06f, 0xFF111118);
                    drawBox(pose, vc, -0.22f, 1.38f, -0.06f, -0.10f, 1.40f + stretch, 0.06f, 0xFF111118);
                    drawBox(pose, vc, 0.10f, 1.38f, -0.06f, 0.22f, 1.40f + stretch, 0.06f, 0xFF111118);
                }
            }
            case "horse", "donkey", "camel" -> {
                int coat = "camel".equals(mob) ? 0xFFD97706 : ("donkey".equals(mob) ? 0xFF78716C : 0xFF92400E);
                int mane = "camel".equals(mob) ? 0xFFB45309 : 0xFF292524;
                drawBox(pose, vc, -0.11f, -0.26f, -0.25f - 0.34f * headG, 0.11f, -0.06f, -0.25f, coat);
                float earH = "donkey".equals(mob) ? 0.28f * headG : 0.18f * headG;
                drawBox(pose, vc, -0.20f, -0.50f - earH, -0.05f, -0.10f, -0.48f, 0.05f, coat);
                drawBox(pose, vc, 0.10f, -0.50f - earH, -0.05f, 0.20f, -0.48f, 0.05f, coat);
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.05f, -0.46f, 0.14f, 0.05f, 0.28f, 0.16f + 0.12f * bodyG, mane);
                    if ("camel".equals(mob)) {
                        drawBox(pose, vc, -0.16f, 0.04f, 0.14f, 0.16f, 0.44f, 0.14f + 0.28f * bodyG, coat);
                    }
                }
                drawSegmentedTail(pose, vc, tailG, ticks, 6, 0.14f, 0.065f, 0.56f, 0.15f, 0.08f, mane, mane);
            }
            case "cow" -> {
                drawBox(pose, vc, -0.12f, -0.24f, -0.25f - 0.22f * headG, 0.12f, -0.08f, -0.25f, 0xFF9CA3AF);
                drawBox(pose, vc, -0.24f, -0.52f - 0.18f * headG, -0.08f, -0.16f, -0.46f, 0.00f, 0xFFE5E7EB);
                drawBox(pose, vc, 0.16f, -0.52f - 0.18f * headG, -0.08f, 0.24f, -0.46f, 0.00f, 0xFFE5E7EB);
                drawSegmentedTail(pose, vc, tailG, ticks, 5, 0.13f, 0.05f, 0.58f, 0.15f, 0.07f, 0xFF57534E, 0xFF292524);
            }
            case "bat" -> {
                drawBox(pose, vc, -0.22f, -0.50f - 0.20f * headG, -0.04f, -0.10f, -0.46f, 0.04f, 0xFF3F3F46);
                drawBox(pose, vc, 0.10f, -0.50f - 0.20f * headG, -0.04f, 0.22f, -0.46f, 0.04f, 0xFF3F3F46);
                float wingSpan = 0.72f * bodyG;
                float flap = (float) Math.sin(ticks * 0.65f) * 0.16f * bodyG;
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.26f - wingSpan, 0.06f + flap, 0.06f, -0.22f, 0.54f + flap, 0.12f, 0xFF27272A);
                    drawBox(pose, vc, 0.22f, 0.06f + flap, 0.06f, 0.26f + wingSpan, 0.54f + flap, 0.12f, 0xFF27272A);
                }
            }
            case "allay" -> {
                float wingSpan = 0.56f * bodyG;
                float flutter = (float) Math.sin(ticks * 0.75f) * 0.12f * bodyG;
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.24f - wingSpan, 0.06f + flutter, 0.10f, -0.18f, 0.48f + flutter, 0.14f, 0xCC38BDF8);
                    drawBox(pose, vc, 0.18f, 0.06f + flutter, 0.10f, 0.24f + wingSpan, 0.48f + flutter, 0.14f, 0xCC38BDF8);
                }
                drawBox(pose, vc, -0.22f, -0.56f - 0.10f * headG, -0.22f, 0.22f, -0.52f - 0.10f * headG, 0.22f, 0xAA7DD3FC);
            }
            case "slime", "magma_cube", "sulfur_cube" -> CubeMobKind.fromMobPath(mob).ifPresent(kind -> {
                switch (CubeMorphGeometry.evaluate(torsoP, headP, ticks)) {
                    case CubeMorphGeometry.CubeBodyPose.Hidden _ -> {}
                    case CubeMorphGeometry.CubeBodyPose.Forming cube -> {
                        float halfX = cube.halfX();
                        float halfZ = cube.halfZ();
                        float topY = cube.topY();
                        float bottomY = cube.bottomY();
                        float coreInset = Math.min(0.11f, Math.min(Math.min(halfX, halfZ), (bottomY - topY) * 0.5f) * 0.28f);
                        if (cube.coreAlpha() > 0.02f) {
                            int coreCol = CubeMorphGeometry.scaleColorAlpha(kind.coreColor(), cube.coreAlpha());
                            drawBox(pose, vc, -halfX + coreInset, topY + coreInset, -halfZ + coreInset, halfX - coreInset, bottomY - coreInset, halfZ - coreInset, coreCol);
                        }
                        if (cube.faceAlpha() > 0.02f) {
                            int eyeCol = CubeMorphGeometry.scaleColorAlpha(kind.eyeColor(), cube.faceAlpha());
                            float faceScale = halfX / CubeMorphGeometry.FINAL_CUBE_HALF;
                            float eyeY0 = topY + (bottomY - topY) * 0.30f;
                            float eyeY1 = eyeY0 + 0.12f * faceScale;
                            float eyeZ0 = -halfZ + coreInset - 0.02f;
                            float eyeZ1 = -halfZ + coreInset + 0.01f;
                            drawBox(pose, vc, -0.20f * faceScale, eyeY0, eyeZ0, -0.08f * faceScale, eyeY1, eyeZ1, eyeCol);
                            drawBox(pose, vc, 0.08f * faceScale, eyeY0, eyeZ0, 0.20f * faceScale, eyeY1, eyeZ1, eyeCol);
                            drawBox(pose, vc, -0.05f * faceScale, eyeY1 + 0.07f * faceScale, eyeZ0, 0.05f * faceScale, eyeY1 + 0.14f * faceScale, eyeZ1, eyeCol);
                        }
                        if (cube.gelAlpha() > 0.02f) {
                            int outerCol = CubeMorphGeometry.scaleColorAlpha(kind.outerColor(), cube.gelAlpha());
                            drawBox(pose, vc, -halfX - cube.horizSquish(), topY, -halfZ - cube.horizSquish(), halfX + cube.horizSquish(), bottomY, halfZ + cube.horizSquish(), outerCol);
                        }
                    }
                }
            });
            case "frog" -> {
                String fv = ClientMorphState.targetVariant();
                int eyeColor = "cold".equals(fv) ? 0xFFBEF264 : ("warm".equals(fv) ? 0xFFFDE047 : 0xFFFACC15);
                int footColor = "cold".equals(fv) ? 0xFF4D8B31 : ("warm".equals(fv) ? 0xFFE7DFD3 : 0xFFD97706);
                drawBox(pose, vc, -0.24f, -0.52f - 0.14f * headG, -0.20f, -0.10f, -0.44f, -0.04f, eyeColor);
                drawBox(pose, vc, 0.10f, -0.52f - 0.14f * headG, -0.20f, 0.24f, -0.44f, -0.04f, eyeColor);
                drawBox(pose, vc, -0.22f, -0.50f - 0.14f * headG, -0.21f, -0.14f, -0.46f, -0.19f, 0xFF111827);
                drawBox(pose, vc, 0.14f, -0.50f - 0.14f * headG, -0.21f, 0.22f, -0.46f, -0.19f, 0xFF111827);
                if (bodyG > 0.02f) {
                    drawBox(pose, vc, -0.34f * bodyG, 1.32f, -0.26f * bodyG, -0.12f, 1.44f, 0.12f, footColor);
                    drawBox(pose, vc, 0.12f, 1.32f, -0.26f * bodyG, 0.34f * bodyG, 1.44f, 0.12f, footColor);
                }
            }
            default -> {}
        }
    }

    private record CachedArmAnchor(double x, double y, double z, Direction facing) {}

    private static net.minecraft.world.level.Level cachedArmScanLevel;
    private static BlockPos cachedArmScanCenter;
    private static long cachedArmScanTick = Long.MIN_VALUE;
    private static List<CachedArmAnchor> cachedArmAnchors = List.of();

    public static void resetCaches() {
        cachedArmScanLevel = null;
        cachedArmScanCenter = null;
        cachedArmScanTick = Long.MIN_VALUE;
        cachedArmAnchors = List.of();
    }

    private static List<CachedArmAnchor> getCachedArmAnchors(net.minecraft.world.level.Level level, BlockPos center) {
        long gameTime = level.getGameTime();
        if (level == cachedArmScanLevel
                && cachedArmScanCenter != null
                && center.distManhattan(cachedArmScanCenter) <= 2
                && gameTime >= cachedArmScanTick
                && (gameTime - cachedArmScanTick) < 20L) {
            return cachedArmAnchors;
        }
        List<CachedArmAnchor> found = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        for (int dx = -10; dx <= 10; dx++) {
            for (int dy = -3; dy <= 8; dy++) {
                for (int dz = -10; dz <= 10; dz++) {
                    cursor.set(cx + dx, cy + dy, cz + dz);
                    BlockState st = level.getBlockState(cursor);
                    if (!(st.getBlock() instanceof RestraintArmBlock)) {
                        continue;
                    }
                    Direction facing = st.hasProperty(RestraintArmBlock.FACING)
                            ? st.getValue(RestraintArmBlock.FACING)
                            : Direction.NORTH;
                    found.add(new CachedArmAnchor(
                            cursor.getX() + 0.5 + facing.getStepX() * 0.505,
                            cursor.getY() + 0.5 + facing.getStepY() * 0.505,
                            cursor.getZ() + 0.5 + facing.getStepZ() * 0.505,
                            facing
                    ));
                }
            }
        }
        cachedArmScanLevel = level;
        cachedArmScanCenter = center.immutable();
        cachedArmScanTick = gameTime;
        cachedArmAnchors = List.copyOf(found);
        return cachedArmAnchors;
    }

    static void renderConnectedArms(
            Minecraft mc,
            float bodyRot,
            float[][] targets,
            float restraintP,
            boolean injecting,
            float pulsePos,
            PoseStack.Pose pose,
            VertexConsumer vc
    ) {
        renderConnectedArms(mc, bodyRot, targets, restraintP, injecting, pulsePos, 1.0f, pose, vc);
    }

    static void renderConnectedArms(
            Minecraft mc,
            float bodyRot,
            float[][] targets,
            float restraintP,
            boolean injecting,
            float pulsePos,
            float modelScale,
            PoseStack.Pose pose,
            VertexConsumer vc
    ) {
        renderConnectedArms(mc, mc.player, bodyRot, targets, restraintP, injecting, pulsePos, modelScale, pose, vc);
    }

    static void renderConnectedArms(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            float[][] targets,
            float restraintP,
            boolean injecting,
            float pulsePos,
            float modelScale,
            PoseStack.Pose pose,
            VertexConsumer vc
    ) {
        renderConnectedArms(mc, subject, bodyRot, targets, restraintP, injecting, pulsePos, modelScale, ClientMorphState.rigState(), pose, vc);
    }

    static void renderConnectedArms(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            float[][] targets,
            float restraintP,
            boolean injecting,
            float pulsePos,
            float modelScale,
            RestraintRigKinematics.ArmRigState rigState,
            PoseStack.Pose pose,
            VertexConsumer vc
    ) {
        int[] palette = new int[]{TargetPaletteExtractor.FALLBACK_COLOR};
        int cycle = subject != null ? (subject.tickCount / 20) : 0;
        renderConnectedArms(mc, subject, bodyRot, targets, restraintP, injecting && BioSpliceConfig.get().enableLiquidPulses, pulsePos, modelScale, palette, cycle, rigState, pose, vc);
    }

    static boolean[] renderConnectedArms(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            float[][] targets,
            float restraintP,
            boolean injecting,
            float pulsePos,
            float modelScale,
            int[] liquidPalette,
            int pulseCycle,
            RestraintRigKinematics.ArmRigState rigState,
            PoseStack.Pose pose,
            VertexConsumer vc
    ) {
        if (mc.level == null || subject == null) {
            return null;
        }
        RestraintRigKinematics.ArmRigState resolvedRig = rigState != null ? rigState : RestraintRigKinematics.ArmRigState.IDLE;
        List<float[]> armAnchors = computeLocalArmAnchors(mc, subject, bodyRot, modelScale);
        if (armAnchors.isEmpty()) {
            return null;
        }

        float pehkuiW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(subject).getScale()) * modelScale;
        float pehkuiH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(subject).getScale()) * modelScale;
        boolean isPlayerSubject = subject instanceof net.minecraft.world.entity.player.Player;
        boolean slimArm = isPlayerSubject
                && mc.getConnection() != null
                && mc.getConnection().getPlayerInfo(subject.getUUID()) != null
                && mc.getConnection().getPlayerInfo(subject.getUUID()).getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
        boolean quad = !isPlayerSubject && ClientMorphState.isQuadrupedMobId(
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(subject.getType()).toString(), false, "");
        boolean limbless = !isPlayerSubject && !quad && (subject.getBbWidth() >= subject.getBbHeight() * 0.72f);
        RestraintRigKinematics.ClampArchetype archetype = RestraintRigKinematics.classifyArchetype(isPlayerSubject, quad, limbless);
        float unscaledW = isPlayerSubject ? 0.6f : (subject.getBbWidth() / Math.max(0.15f, pehkuiW));
        float unscaledH = isPlayerSubject ? 1.8f : (subject.getBbHeight() / Math.max(0.15f, pehkuiH));
        RestraintRigKinematics.BoxDimensions baseBoxDims = RestraintRigKinematics.computeBoxDimensions(
                archetype, unscaledW, unscaledH, slimArm);

        boolean[] usedAnchor = new boolean[armAnchors.size()];
        for (float[] target : targets) {
            int bestIdx = pickClosestAnchorIndex(armAnchors, usedAnchor, target[0], target[1], target[2], false);
            if (bestIdx < 0) {
                break;
            }
            usedAnchor[bestIdx] = true;
            float limbP = target.length > 3 ? target[3] : restraintP;
            boolean isHorizontalLimb = target.length <= 4 || target[4] >= 0.5f;
            RestraintRigKinematics.BoxDimensions boxDims = baseBoxDims;
            if (target.length > 5 && target[5] > 0.01f) {
                float radialHalf = Math.max(0.022f, Math.min(0.26f, target[5]));
                float axialHalf = Math.max(0.018f, Math.min(0.18f, radialHalf * 0.68f));
                boxDims = isHorizontalLimb
                        ? new RestraintRigKinematics.BoxDimensions(axialHalf, radialHalf, radialHalf)
                        : new RestraintRigKinematics.BoxDimensions(radialHalf, axialHalf, radialHalf);
            } else if (archetype == RestraintRigKinematics.ClampArchetype.HUMANOID_ARM && !isHorizontalLimb) {
                boxDims = RestraintRigKinematics.computeHumanoidLegCuffDimensions(unscaledW, unscaledH);
            }
            float boxLatch = limbP >= 0.99f ? resolvedRig.boxLatch() : Math.max(0.0f, Math.min(1.0f, (limbP - 0.80f) / 0.20f));
            renderSingleConnectedArm(
                    armAnchors.get(bestIdx),
                    target[0], target[1], target[2],
                    limbP, boxLatch, boxDims, isHorizontalLimb,
                    resolvedRig, injecting, pulsePos, liquidPalette, pulseCycle + bestIdx,
                    pose, vc, RestraintRigKinematics.CuffAxis.VERTICAL_Y
            );
        }
        return usedAnchor;
    }

    static void renderLimblessTorsoConnectedArm(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            float[] torsoCenterPos,
            RestraintRigKinematics.BoxDimensions torsoCoreDims,
            boolean[] usedAnchors,
            RestraintRigKinematics.ArmRigState coreRig,
            boolean injecting,
            float pulsePos,
            float modelScale,
            int[] liquidPalette,
            int pulseCycle,
            PoseStack.Pose pose,
            VertexConsumer vc
    ) {
        renderLimblessTorsoConnectedArm(
                mc, subject, bodyRot, torsoCenterPos, torsoCoreDims, usedAnchors,
                coreRig, injecting, pulsePos, modelScale,
                liquidPalette, pulseCycle, pose, vc, RestraintRigKinematics.CuffAxis.VERTICAL_Y
        );
    }

    static void renderLimblessTorsoConnectedArm(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            float[] torsoCenterPos,
            RestraintRigKinematics.BoxDimensions torsoCoreDims,
            boolean[] usedAnchors,
            RestraintRigKinematics.ArmRigState coreRig,
            boolean injecting,
            float pulsePos,
            float modelScale,
            int[] liquidPalette,
            int pulseCycle,
            PoseStack.Pose pose,
            VertexConsumer vc,
            RestraintRigKinematics.CuffAxis cuffAxis
    ) {
        if (mc.level == null || subject == null || torsoCenterPos == null || coreRig == null) {
            return;
        }
        List<float[]> armAnchors = computeLocalArmAnchors(mc, subject, bodyRot, modelScale);
        if (armAnchors.isEmpty()) {
            return;
        }
        boolean[] mask = (usedAnchors != null && usedAnchors.length == armAnchors.size()) ? usedAnchors : null;
        int bestIdx = pickClosestAnchorIndex(armAnchors, mask, torsoCenterPos[0], torsoCenterPos[1], torsoCenterPos[2], true);
        if (bestIdx < 0) {
            return;
        }
        float extend = Math.max(0.0f, coreRig.boxExtend());
        RestraintRigKinematics.CuffAxis resolvedAxis = cuffAxis != null ? cuffAxis : RestraintRigKinematics.CuffAxis.VERTICAL_Y;
        renderSingleConnectedArm(
                armAnchors.get(bestIdx),
                torsoCenterPos[0], torsoCenterPos[1], torsoCenterPos[2],
                extend, coreRig.boxLatch(), torsoCoreDims, resolvedAxis == RestraintRigKinematics.CuffAxis.HORIZONTAL_Z,
                coreRig, injecting, pulsePos, liquidPalette, pulseCycle + bestIdx + 3,
                pose, vc, resolvedAxis
        );
    }

    private static List<float[]> computeLocalArmAnchors(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            float modelScale
    ) {
        double px = subject.getX();
        double py = subject.getY();
        double pz = subject.getZ();
        float pehkuiW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(subject).getScale()) * modelScale;
        float pehkuiH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(subject).getScale()) * modelScale;
        double rad = Math.toRadians(bodyRot);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);

        List<CachedArmAnchor> cached = getCachedArmAnchors(mc.level, subject.blockPosition());
        if (cached.isEmpty()) {
            return List.of();
        }
        List<float[]> armAnchors = new ArrayList<>(cached.size());
        for (CachedArmAnchor anchor : cached) {
            float wx = (float) (anchor.x() - px);
            float wy = (float) (anchor.y() - py);
            float wz = (float) (anchor.z() - pz);
            float lx = (wx * cos + wz * sin) / pehkuiW;
            float ly = 1.501f - (wy / pehkuiH);
            float lz = (wx * sin - wz * cos) / pehkuiW;
            float fnx = anchor.facing().getStepX();
            float fnz = anchor.facing().getStepZ();
            float lfx = fnx * cos + fnz * sin;
            float lfz = fnx * sin - fnz * cos;
            armAnchors.add(new float[]{lx, ly, lz, lfx, 0.0f, lfz});
        }
        return armAnchors;
    }

    private static int pickClosestAnchorIndex(
            List<float[]> armAnchors,
            boolean[] usedAnchor,
            float targetX,
            float targetY,
            float targetZ,
            boolean allowFallbackReuse
    ) {
        int bestIdx = -1;
        float bestDistSq = Float.MAX_VALUE;
        for (int i = 0; i < armAnchors.size(); i++) {
            if (usedAnchor != null && usedAnchor[i]) {
                continue;
            }
            float[] a = armAnchors.get(i);
            float ddx = a[0] - targetX;
            float ddy = (a[1] - targetY) * 1.4f;
            float ddz = a[2] - targetZ;
            float d2 = ddx * ddx + ddy * ddy + ddz * ddz;
            if (d2 < bestDistSq) {
                bestDistSq = d2;
                bestIdx = i;
            }
        }
        if (bestIdx < 0 && allowFallbackReuse) {
            for (int i = 0; i < armAnchors.size(); i++) {
                float[] a = armAnchors.get(i);
                float ddx = a[0] - targetX;
                float ddy = (a[1] - targetY) * 1.4f;
                float ddz = a[2] - targetZ;
                float d2 = ddx * ddx + ddy * ddy + ddz * ddz;
                if (d2 < bestDistSq) {
                    bestDistSq = d2;
                    bestIdx = i;
                }
            }
        }
        return bestIdx;
    }

    private static void renderSingleConnectedArm(
            float[] a,
            float goalX,
            float goalY,
            float goalZ,
            float limbP,
            float boxLatch,
            RestraintRigKinematics.BoxDimensions boxDims,
            boolean isHorizontalLimb,
            RestraintRigKinematics.ArmRigState resolvedRig,
            boolean injecting,
            float pulsePos,
            int[] liquidPalette,
            int paletteIndex,
            PoseStack.Pose pose,
            VertexConsumer vc,
            RestraintRigKinematics.CuffAxis cuffAxis
    ) {
        float tx = a[0] + (goalX - a[0]) * limbP;
        float ty = a[1] + (goalY - a[1]) * limbP;
        float tz = a[2] + (goalZ - a[2]) * limbP;
        float bend = (goalY > 0.7f ? 0.16f : -0.14f) * (0.35f + 0.65f * limbP);
        float j1x = a[0] + (tx - a[0]) * 0.35f;
        float j1y = a[1] + (ty - a[1]) * 0.35f + bend;
        float j1z = a[2] + (tz - a[2]) * 0.35f;
        float j2x = a[0] + (tx - a[0]) * 0.70f;
        float j2y = a[1] + (ty - a[1]) * 0.70f + bend * 0.55f;
        float j2z = a[2] + (tz - a[2]) * 0.70f;

        int primaryFluid = TargetPaletteExtractor.colorAt(liquidPalette, paletteIndex);
        if (a.length >= 6) {
            RestraintBoxRenderer.renderWallAperture(
                    pose, vc, a[0], a[1], a[2], a[3], a[4], a[5],
                    resolvedRig.apertureOpen(), primaryFluid, injecting && limbP > 0.45f, -1.0f
            );
        } else {
            RestraintBoxRenderer.renderWallAperture(
                    pose, vc, a[0], a[1], a[2], goalX, goalY, goalZ,
                    resolvedRig.apertureOpen(), primaryFluid, injecting && limbP > 0.45f
            );
        }
        if (limbP > 0.02f) {
            drawBeam(pose, vc, a[0], a[1], a[2], j1x, j1y, j1z, 0.062f, 0xFF334155);
            drawBeam(pose, vc, j1x, j1y, j1z, j2x, j2y, j2z, 0.048f, 0xFF283548);
            drawBeam(pose, vc, j2x, j2y, j2z, tx, ty, tz, 0.036f, 0xFF1E293B);

            drawBox(pose, vc, j1x - 0.075f, j1y - 0.075f, j1z - 0.075f, j1x + 0.075f, j1y + 0.075f, j1z + 0.075f, 0xFF475569);
            drawBox(pose, vc, j2x - 0.065f, j2y - 0.065f, j2z - 0.065f, j2x + 0.065f, j2y + 0.065f, j2z + 0.065f, 0xFF475569);
        }

        RestraintBoxRenderer.renderGrapplingHookAndCuff(
                pose, vc, a[0], a[1], a[2], tx, ty, tz, boxDims, limbP, boxLatch,
                resolvedRig.hookSpread(), -1.0f, primaryFluid, injecting && limbP > 0.65f, cuffAxis);

        float tubeSlide = resolvedRig.tubeSlide();
        float pinDepth = resolvedRig.pinDepth();
        if (limbP > 0.85f && (tubeSlide > 0.01f || pinDepth > 0.01f)) {
            float inwardX = Math.abs(goalX) > 0.01f
                    ? -Math.signum(goalX)
                    : (Math.abs(tx - a[0]) > 0.01f ? Math.signum(tx - a[0]) : 0.0f);
            RestraintBoxRenderer.renderParallelInjectorTubeAndPin(
                    pose, vc,
                    a[0], a[1], a[2],
                    j1x, j1y, j1z,
                    j2x, j2y, j2z,
                    tx, ty, tz,
                    tubeSlide, pinDepth, boxDims.halfX(), boxDims.halfY(), -1.0f, primaryFluid,
                    injecting && limbP > 0.65f, pulsePos, liquidPalette, paletteIndex,
                    inwardX, isHorizontalLimb, resolvedRig.retracting());
        }
    }

    static void drawBeam(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float radius,
            int argb
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-4f) {
            return;
        }
        float ux = dx / len;
        float uy = dy / len;
        float uz = dz / len;
        float rx = Math.abs(uy) < 0.9f ? 0.0f : 1.0f;
        float ry = Math.abs(uy) < 0.9f ? 1.0f : 0.0f;
        float rz = 0.0f;

        float vx = uy * rz - uz * ry;
        float vy = uz * rx - ux * rz;
        float vz = ux * ry - uy * rx;
        float vLen = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (vLen < 1e-4f) {
            return;
        }
        vx = (vx / vLen) * radius;
        vy = (vy / vLen) * radius;
        vz = (vz / vLen) * radius;

        float wx = (vy * uz - vz * uy);
        float wy = (vz * ux - vx * uz);
        float wz = (vx * uy - vy * ux);

        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        float a0x = x0 - vx - wx, a0y = y0 - vy - wy, a0z = z0 - vz - wz;
        float a1x = x0 + vx - wx, a1y = y0 + vy - wy, a1z = z0 + vz - wz;
        float a2x = x0 + vx + wx, a2y = y0 + vy + wy, a2z = z0 + vz + wz;
        float a3x = x0 - vx + wx, a3y = y0 - vy + wy, a3z = z0 - vz + wz;

        float b0x = x1 - vx - wx, b0y = y1 - vy - wy, b0z = z1 - vz - wz;
        float b1x = x1 + vx - wx, b1y = y1 + vy - wy, b1z = z1 + vz - wz;
        float b2x = x1 + vx + wx, b2y = y1 + vy + wy, b2z = z1 + vz + wz;
        float b3x = x1 - vx + wx, b3y = y1 - vy + wy, b3z = z1 - vz + wz;

        quad(pose, vc, a0x, a0y, a0z, a1x, a1y, a1z, b1x, b1y, b1z, b0x, b0y, b0z, r, g, b, a, 0, -1, 0);
        quad(pose, vc, a1x, a1y, a1z, a2x, a2y, a2z, b2x, b2y, b2z, b1x, b1y, b1z, r, g, b, a, 1, 0, 0);
        quad(pose, vc, a2x, a2y, a2z, a3x, a3y, a3z, b3x, b3y, b3z, b2x, b2y, b2z, r, g, b, a, 0, 1, 0);
        quad(pose, vc, a3x, a3y, a3z, a0x, a0y, a0z, b0x, b0y, b0z, b3x, b3y, b3z, r, g, b, a, -1, 0, 0);
        quad(pose, vc, b0x, b0y, b0z, b1x, b1y, b1z, b2x, b2y, b2z, b3x, b3y, b3z, r, g, b, a, ux, uy, uz);
        quad(pose, vc, a3x, a3y, a3z, a2x, a2y, a2z, a1x, a1y, a1z, a0x, a0y, a0z, r, g, b, a, -ux, -uy, -uz);
    }

    static void drawBox(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a, 0, 0, 1);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a, 0, 0, -1);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a, -1, 0, 0);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a, 1, 0, 0);
        quad(pose, vc, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b, a, 0, 1, 0);
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a, 0, -1, 0);
    }

    private static void quad(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            float nx, float ny, float nz
    ) {
        int light = 0xF000F0;
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
