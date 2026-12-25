package dev.biosplice.client;

import net.minecraft.client.multiplayer.ClientLevel;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.MorphTopology;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.TopologyMorphPolicy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import virtuoel.pehkui.api.ScaleTypes;

import java.util.Locale;

public final class MobMorphRigLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
    private static final java.util.Map<Integer, Long> LAST_PLAYER_RIG_RENDER_MS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void markPlayerRigRendered(int entityId) {
        LAST_PLAYER_RIG_RENDER_MS.put(entityId, System.currentTimeMillis());
    }

    public static boolean wasPlayerRigRenderedRecently(int entityId, long windowMs) {
        return LAST_PLAYER_RIG_RENDER_MS.get(entityId) instanceof Long last
                && (System.currentTimeMillis() - last) < windowMs;
    }

    public static void reset() {
        LAST_PLAYER_RIG_RENDER_MS.clear();
    }

    public MobMorphRigLayer(RenderLayerParent<S, M> parent) {
        super(parent);
    }

    @Override
    public void submit(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            S state,
            float yRot,
            float xRot
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel)) {
            return;
        }
        final net.minecraft.world.entity.LivingEntity subjectEntity;
        final net.minecraft.world.entity.LivingEntity renderedShape;
        MorphPhase phase = MorphPhase.IDLE;
        float helmetP = 0.0f;
        float wristP = 0.0f;
        float ankleP = 0.0f;
        int ticks = 0;
        double helmetWorldY = 0.0;
        boolean restrained = false;
        ClientMobTextureCache.TextureLookup liveMobTex = ClientMobTextureCache.TextureLookup.Unavailable.INSTANCE;
        float dissolveP = 0.0f;
        float limbsP = 0.0f;
        float torsoP = 0.0f;
        float headP = 0.0f;
        float spineP = 0.0f;
        String targetMobId = "";
        boolean targetBaby = false;
        String targetVariant = "";
        boolean targetIsQuad = false;
        boolean targetIsLimbless = false;
        float stabilizeP = 0.0f;
        dev.biosplice.morph.BodySwapPlan swapPlan = dev.biosplice.morph.BodySwapPlan.INTACT;
        TopologyMorphPolicy morphPolicy = TopologyMorphPolicy.DEFAULT;
        boolean matchedLocalOrRemotePlayer = false;
        RestraintRigKinematics.ArmRigState rigState = RestraintRigKinematics.ArmRigState.IDLE;

        if (ClientMorphState.matchAnyPlayerShapeForRenderState(state, mc) instanceof ClientMorphState.PlayerShapeLookup.Found(var matchedOwner, var matchedShape)
                && ClientMorphState.pushRenderSubject(matchedOwner.getId())) {
            try {
                matchedLocalOrRemotePlayer = true;
                subjectEntity = matchedOwner;
                renderedShape = matchedShape;
                markPlayerRigRendered(matchedOwner.getId());
                phase = ClientMorphState.phase();
                swapPlan = ClientMorphState.bodySwapPlan();
                morphPolicy = ClientMorphState.targetMorphPolicy();
                targetIsLimbless = swapPlan.anatomy().isLimbless();
                targetMobId = ClientMorphState.mobId();
                stabilizeP = ClientMorphState.stabilizeProgress();
                helmetP = morphPolicy.resolveHelmetExtend(ClientMorphState.helmetProgress(), swapPlan);
                wristP = RestraintRigKinematics.resolveLimbArmExtend(ClientMorphState.wristRestraintProgress(), swapPlan.arms());
                ankleP = RestraintRigKinematics.resolveLimbArmExtend(ClientMorphState.ankleRestraintProgress(), swapPlan.legs());
                ticks = ClientMorphState.elapsedTicks();
                helmetWorldY = ClientMorphState.helmetY();
                restrained = ClientMorphState.isRestrained();
                liveMobTex = ClientMorphState.dissolveTexture(matchedOwner);
                dissolveP = ClientMorphState.dissolveProgress();
                limbsP = ClientMorphState.limbsProgress();
                torsoP = ClientMorphState.torsoProgress();
                headP = ClientMorphState.headProgress();
                spineP = ClientMorphState.spineTiltProgress();
                targetBaby = ClientMorphState.targetBaby();
                targetVariant = ClientMorphState.targetVariant();
                targetIsQuad = ClientMorphState.isQuadrupedTarget();
                rigState = ClientMorphState.rigState();
            } finally {
                ClientMorphState.popRenderSubject();
            }
        } else if (ClientMorphState.findMobMorphForRenderState(state, mc) instanceof ClientMorphState.MobMorphLookup.Found(var mobEntity, var vis)) {
            subjectEntity = mobEntity;
            renderedShape = mobEntity;
            phase = vis.phase();
            helmetP = vis.helmetProgress();
            wristP = vis.wristRestraintProgress();
            ankleP = vis.ankleRestraintProgress();
            ticks = vis.elapsedTicks();
            helmetWorldY = vis.helmetY();
            restrained = vis.isRestrained();
            liveMobTex = vis.dissolveTexture();
            dissolveP = vis.dissolveProgress();
            limbsP = vis.limbsProgress();
            torsoP = vis.torsoProgress();
            headP = vis.headProgress();
            spineP = vis.spineTiltProgress();
            targetMobId = vis.targetMobId();
            targetBaby = vis.targetBaby();
            targetVariant = vis.targetVariant();
            swapPlan = ClientMorphState.mobBodySwapPlan(vis);
            targetIsQuad = ClientMorphState.isQuadrupedMobId(vis.targetMobId(), vis.targetBaby(), vis.targetVariant());
            String mobTargetPath = vis.targetMobId().contains(":")
                    ? vis.targetMobId().substring(vis.targetMobId().indexOf(':') + 1)
                    : vis.targetMobId();
            targetIsLimbless = MorphProportionMath.isLimblessSpecies(mobTargetPath);
            stabilizeP = vis.stabilizeProgress();
            if (targetIsLimbless) {
                dev.biosplice.morph.BodySwapPlan.LimbState mobLimbState = limbsP >= 0.98f
                        ? dev.biosplice.morph.BodySwapPlan.LimbState.ABSORBED
                        : (limbsP > dev.biosplice.morph.BodySwapPlan.ABSORB_START_THRESHOLD
                        ? new dev.biosplice.morph.BodySwapPlan.LimbState.Absorbing(
                                dev.biosplice.type.UnitInterval.ofClamped(MorphProportionMath.limbAbsorbVisibleFrac(limbsP)),
                                dev.biosplice.type.UnitInterval.ofClamped(MorphProportionMath.limbAbsorbCuffRetract(limbsP)))
                        : dev.biosplice.morph.BodySwapPlan.LimbState.PLAYER_INTACT);
                wristP = RestraintRigKinematics.resolveLimbArmExtend(wristP, mobLimbState);
                ankleP = RestraintRigKinematics.resolveLimbArmExtend(ankleP, mobLimbState);
            }
            rigState = vis.rigState();
        } else {
            return;
        }

        MorphProportionMath.TargetProportions mobSwapTargetProps = !targetMobId.isEmpty()
                ? ClientMobModelMorpher.getProportions(targetMobId, targetBaby, targetVariant)
                : MorphProportionMath.TargetProportions.IDENTITY;
        boolean progressiveMobSwapActive = !matchedLocalOrRemotePlayer
                && mobSwapTargetProps.valid()
                && (phase == MorphPhase.PARTIAL_MORPH || phase == MorphPhase.NEURAL_LOCK);

        MobArchetype srcArchetypeForTilt = MobCompatRegistry.inferArchetype(renderedShape);
        String srcIdForTilt = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(renderedShape.getType()).toString();
        boolean sourceIsQuadForTilt = srcArchetypeForTilt == MobArchetype.QUADRUPED
                || srcArchetypeForTilt == MobArchetype.AQUATIC
                || ClientMorphState.isQuadrupedMobId(srcIdForTilt, false, "");

        if (progressiveMobSwapActive) {
            boolean undoSpineTilt = spineP > 0.02f && sourceIsQuadForTilt != targetIsQuad;
            poseStack.pushPose();
            if (undoSpineTilt) {
                poseStack.translate(0.0, 1.501, 0.0);
                poseStack.scale(-1.0f, -1.0f, 1.0f);
                if (sourceIsQuadForTilt) {
                    float pivotY = Math.max(0.28f, state.boundingBoxHeight * 0.55f);
                    poseStack.translate(0.0, pivotY, 0.0);
                    ClientRenderMath.rotateXDeg(poseStack, -74.0f * spineP);
                    poseStack.translate(0.0, -(pivotY + 0.16 * spineP), 0.0);
                } else {
                    float pivotY = Math.max(0.45f, state.boundingBoxHeight * 0.45f);
                    poseStack.translate(0.0, pivotY * (1.0f - 0.20f * spineP), 0.0);
                    ClientRenderMath.rotateXDeg(poseStack, 74.0f * spineP);
                    poseStack.translate(0.0, -pivotY, 0.0);
                }
                poseStack.scale(-1.0f, -1.0f, 1.0f);
                poseStack.translate(0.0, -1.501, 0.0);
            }
            ClientMobModelMorpher.submitSwappedMobParts(
                    collector,
                    poseStack,
                    packedLight,
                    targetMobId,
                    targetBaby,
                    targetVariant,
                    targetBaby ? 1.0f : 0.0f,
                    swapPlan,
                    torsoP,
                    1.0f
            );
            poseStack.popPose();
        }

        if (phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH || phase == MorphPhase.NEURAL_LOCK) {
            boolean usedDirectionalSpread = false;
            if (!matchedLocalOrRemotePlayer && getParentModel() instanceof net.minecraft.client.model.HumanoidModel<?> hm) {
                if (ClientMobTextureCache.resolveFilledMobPixels(targetMobId, targetBaby, targetVariant, "") instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels)) {
                    int[] liquidPalette = ClientMobTextureCache.resolveTargetPalette(targetMobId, targetBaby, targetVariant, "");
                    int frontierArgb = liquidPalette.length > 0 ? liquidPalette[0] : 0xFF22D3EE;
                    String targetKey = targetMobId + "|" + targetBaby + "|" + targetVariant + "|mob";
                    dev.biosplice.morph.DirectionalSkinMath.TorsoSpreadOrigin torsoOrigin = targetIsLimbless
                            ? dev.biosplice.morph.DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE
                            : dev.biosplice.morph.DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS;
                    float skinPulsePos = (ticks % 20) / 20.0f;
                    dev.biosplice.morph.PodTransformationFxPlan.PulseArrivalSample skinPulse =
                            dev.biosplice.morph.PodTransformationFxPlan.evaluatePulseArrival(
                                    skinPulsePos,
                                    1.0f,
                                    phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH
                            );
                    float kickedLimbsP = limbsP > 0.005f ? Math.min(1.0f, limbsP + skinPulse.skinWaveKick()) : limbsP;
                    float kickedTorsoP = torsoP > 0.005f ? Math.min(1.0f, torsoP + skinPulse.skinWaveKick()) : torsoP;
                    float kickedHeadP = headP > 0.005f ? Math.min(1.0f, headP + skinPulse.skinWaveKick()) : headP;
                    if (DirectionalMorphSkinCache.getOverlayTexture(
                            subjectEntity.getUUID(),
                            targetKey,
                            targetPixels,
                            frontierArgb,
                            kickedLimbsP,
                            kickedTorsoP,
                            kickedHeadP,
                            torsoOrigin,
                            dev.biosplice.morph.DirectionalSkinMath.HeadSpreadOrigin.NECK_UP
                    ) instanceof DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier directionalTex)) {
                        usedDirectionalSpread = true;
                        if (limbsP > 0.005f) {
                            if (!swapPlan.hidePlayerArms()) {
                                BioSpliceMorphLayer.submitDirectionalPart(collector, poseStack, directionalTex, packedLight, hm.leftArm, 1.06f, 0.0625f, 0.3125f);
                                BioSpliceMorphLayer.submitDirectionalPart(collector, poseStack, directionalTex, packedLight, hm.rightArm, 1.06f, -0.0625f, 0.3125f);
                            }
                            if (!swapPlan.hidePlayerLegs()) {
                                BioSpliceMorphLayer.submitDirectionalPart(collector, poseStack, directionalTex, packedLight, hm.leftLeg, 1.06f, 0.0f, 0.375f);
                                BioSpliceMorphLayer.submitDirectionalPart(collector, poseStack, directionalTex, packedLight, hm.rightLeg, 1.06f, 0.0f, 0.375f);
                            }
                        }
                        if (torsoP > 0.005f && !swapPlan.hidePlayerTorso()) {
                            BioSpliceMorphLayer.submitDirectionalPart(collector, poseStack, directionalTex, packedLight, hm.body, 1.06f, 0.0f, 0.375f);
                        }
                        if (headP > 0.005f && !swapPlan.hidePlayerHead()) {
                            BioSpliceMorphLayer.submitDirectionalPart(collector, poseStack, directionalTex, packedLight, hm.head, 1.06f, 0.0f, -0.25f);
                        }
                    }
                }
            }
            if (!usedDirectionalSpread) {
                float overlayScale = progressiveMobSwapActive
                        ? Math.max(0.0f, 1.0f - Math.max(swapPlan.targetLimbsSwapFactor(), Math.max(swapPlan.torso().targetSwapFactor(), swapPlan.head().targetSwapFactor())))
                        : 1.0f;
                float effectiveDissolve = dissolveP * overlayScale;
                if (liveMobTex instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier resolvedTex) && effectiveDissolve > 0.02f) {
                    boolean opaque = effectiveDissolve >= 0.94f;
                    int alpha = opaque ? 255 : Math.max(32, Math.min(245, Math.round(effectiveDissolve * 245.0f)));
                    int tint = (alpha << 24) | 0xFFFFFF;
                    poseStack.pushPose();
                    float midY = 1.50f - Math.max(0.45f, state.boundingBoxHeight) * 0.5f;
                    poseStack.translate(0.0f, midY, 0.0f);
                    poseStack.scale(1.045f, 1.045f, 1.045f);
                    poseStack.translate(0.0f, -midY, 0.0f);
                    collector.submitModel(
                            getParentModel(),
                            state,
                            poseStack,
                            opaque ? RenderTypes.entitySolidZOffsetForward(resolvedTex) : RenderTypes.entityTranslucent(resolvedTex),
                            packedLight,
                            OverlayTexture.NO_OVERLAY,
                            tint,
                            null,
                            0
                    );
                    poseStack.popPose();
                }
            }
        }

        boolean injecting = phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH;
        float pulsePos = (ticks % 20) / 20.0f;

        float bbH = Math.max(0.45f, Math.min(3.2f, state.boundingBoxHeight));
        float bbW = Math.max(0.35f, Math.min(1.6f, state.boundingBoxWidth));

        float[] headBounds = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        float[] bodyBounds = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        float[] anyBounds = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        float[] tailBounds = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        float[] headAppBounds = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        float[][] limbBounds = new float[4][6];
        for (int i = 0; i < 4; i++) {
            limbBounds[i][0] = Float.POSITIVE_INFINITY;
            limbBounds[i][1] = Float.POSITIVE_INFINITY;
            limbBounds[i][2] = Float.POSITIVE_INFINITY;
            limbBounds[i][3] = Float.NEGATIVE_INFINITY;
            limbBounds[i][4] = Float.NEGATIVE_INFINITY;
            limbBounds[i][5] = Float.NEGATIVE_INFINITY;
        }
        float[][] centerPairBounds = new float[2][6];
        for (int i = 0; i < 2; i++) {
            centerPairBounds[i][0] = Float.POSITIVE_INFINITY;
            centerPairBounds[i][1] = Float.POSITIVE_INFINITY;
            centerPairBounds[i][2] = Float.POSITIVE_INFINITY;
            centerPairBounds[i][3] = Float.NEGATIVE_INFINITY;
            centerPairBounds[i][4] = Float.NEGATIVE_INFINITY;
            centerPairBounds[i][5] = Float.NEGATIVE_INFINITY;
        }
        boolean[] foundHead = {false};
        boolean[] foundBody = {false};
        boolean[] foundAny = {false};
        boolean[] foundTail = {false};
        boolean[] foundHeadApp = {false};
        boolean[] foundLimb = {false, false, false, false};
        boolean[] foundCenterPair = {false, false};

        getParentModel().root().visit(new PoseStack(), (pose, path, index, cube) -> {
            String low = path.toLowerCase(Locale.ROOT);
            MorphProportionMath.PartRegion region = MorphProportionMath.classifyPartPath(low);
            boolean isHead = low.contains("head")
                    && !low.contains("ear")
                    && !low.contains("horn")
                    && !low.contains("mane")
                    && !low.contains("hat");
            boolean isTail = region == MorphProportionMath.PartRegion.TAIL;
            boolean isHeadApp = region == MorphProportionMath.PartRegion.HEAD_APPENDAGE;
            boolean isCoreBodyCube = MorphProportionMath.isCoreAnatomyPart(low, region);
            RestraintRigKinematics.LimbSlotMatch limbSlotMatch = RestraintRigKinematics.classifyRigLimbSlot(low, region);
            Matrix4f mat = pose.pose();
            float[] xs = {cube.minX / 16.0f, cube.maxX / 16.0f};
            float[] ys = {cube.minY / 16.0f, cube.maxY / 16.0f};
            float[] zs = {cube.minZ / 16.0f, cube.maxZ / 16.0f};
            Vector4f v = new Vector4f();
            for (float cx : xs) {
                for (float cy : ys) {
                    for (float cz : zs) {
                        v.set(cx, cy, cz, 1.0f).mul(mat);
                        foundAny[0] = true;
                        if (v.x < anyBounds[0]) anyBounds[0] = v.x;
                        if (v.y < anyBounds[1]) anyBounds[1] = v.y;
                        if (v.z < anyBounds[2]) anyBounds[2] = v.z;
                        if (v.x > anyBounds[3]) anyBounds[3] = v.x;
                        if (v.y > anyBounds[4]) anyBounds[4] = v.y;
                        if (v.z > anyBounds[5]) anyBounds[5] = v.z;
                        if (isCoreBodyCube) {
                            foundBody[0] = true;
                            if (v.x < bodyBounds[0]) bodyBounds[0] = v.x;
                            if (v.y < bodyBounds[1]) bodyBounds[1] = v.y;
                            if (v.z < bodyBounds[2]) bodyBounds[2] = v.z;
                            if (v.x > bodyBounds[3]) bodyBounds[3] = v.x;
                            if (v.y > bodyBounds[4]) bodyBounds[4] = v.y;
                            if (v.z > bodyBounds[5]) bodyBounds[5] = v.z;
                        }
                        if (isHead) {
                            foundHead[0] = true;
                            if (v.x < headBounds[0]) headBounds[0] = v.x;
                            if (v.y < headBounds[1]) headBounds[1] = v.y;
                            if (v.z < headBounds[2]) headBounds[2] = v.z;
                            if (v.x > headBounds[3]) headBounds[3] = v.x;
                            if (v.y > headBounds[4]) headBounds[4] = v.y;
                            if (v.z > headBounds[5]) headBounds[5] = v.z;
                        }
                        if (isTail) {
                            foundTail[0] = true;
                            if (v.x < tailBounds[0]) tailBounds[0] = v.x;
                            if (v.y < tailBounds[1]) tailBounds[1] = v.y;
                            if (v.z < tailBounds[2]) tailBounds[2] = v.z;
                            if (v.x > tailBounds[3]) tailBounds[3] = v.x;
                            if (v.y > tailBounds[4]) tailBounds[4] = v.y;
                            if (v.z > tailBounds[5]) tailBounds[5] = v.z;
                        }
                        if (isHeadApp) {
                            foundHeadApp[0] = true;
                            if (v.x < headAppBounds[0]) headAppBounds[0] = v.x;
                            if (v.y < headAppBounds[1]) headAppBounds[1] = v.y;
                            if (v.z < headAppBounds[2]) headAppBounds[2] = v.z;
                            if (v.x > headAppBounds[3]) headAppBounds[3] = v.x;
                            if (v.y > headAppBounds[4]) headAppBounds[4] = v.y;
                            if (v.z > headAppBounds[5]) headAppBounds[5] = v.z;
                        }
                        if (limbSlotMatch instanceof RestraintRigKinematics.LimbSlotMatch.Of(var limbSlot)) {
                            switch (limbSlot) {
                                case FRONT_LEFT -> expandBounds(limbBounds[0], foundLimb, 0, v);
                                case FRONT_RIGHT -> expandBounds(limbBounds[1], foundLimb, 1, v);
                                case HIND_LEFT -> expandBounds(limbBounds[2], foundLimb, 2, v);
                                case HIND_RIGHT -> expandBounds(limbBounds[3], foundLimb, 3, v);
                                case CENTER_FRONT_PAIR -> expandBounds(centerPairBounds[0], foundCenterPair, 0, v);
                                case CENTER_HIND_PAIR -> expandBounds(centerPairBounds[1], foundCenterPair, 1, v);
                            }
                        }
                    }
                }
            }
        });
        if (!foundBody[0] && foundAny[0]) {
            System.arraycopy(anyBounds, 0, bodyBounds, 0, 6);
            foundBody[0] = true;
        }
        if (!foundLimb[0] && !foundLimb[1] && foundCenterPair[0]) {
            splitCenterPairBounds(centerPairBounds[0], limbBounds[0], limbBounds[1], foundLimb, 0, 1);
        }
        if (!foundLimb[2] && !foundLimb[3] && foundCenterPair[1]) {
            splitCenterPairBounds(centerPairBounds[1], limbBounds[2], limbBounds[3], foundLimb, 2, 3);
        }

        float pehkuiH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(subjectEntity).getScale());
        float pehkuiW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(subjectEntity).getScale());

        float bodyWidth = foundBody[0] ? Math.max(0.20f, bodyBounds[3] - bodyBounds[0]) : bbW;
        float bodyHeight = foundBody[0] ? Math.max(0.20f, bodyBounds[4] - bodyBounds[1]) : bbH;
        float bodyDepth = foundBody[0] ? Math.max(0.20f, bodyBounds[5] - bodyBounds[2]) : bbW;

        boolean wholeBodyHead = !foundHead[0];
        if (foundHead[0] && foundBody[0]) {
            float rawHeadW = headBounds[3] - headBounds[0];
            float rawHeadH = headBounds[4] - headBounds[1];
            float rawHeadD = headBounds[5] - headBounds[2];
            if ((rawHeadW >= bodyWidth * 0.85f && rawHeadD >= bodyDepth * 0.78f)
                    || (rawHeadH >= bodyHeight * 0.72f && rawHeadD >= bodyDepth * 0.70f)) {
                wholeBodyHead = true;
            }
        }

        float headX = 0.0f;
        float headZ = 0.0f;
        float headHalfX = Math.max(0.20f, Math.min(0.36f, bbW * 0.48f));
        float headHalfZ = headHalfX;
        float headTopY = 1.50f - bbH - 0.04f;
        float headH = Math.max(0.26f, Math.min(0.52f, bbH * 0.42f));
        if (!wholeBodyHead) {
            headX = (headBounds[0] + headBounds[3]) * 0.5f;
            headZ = (headBounds[2] + headBounds[5]) * 0.5f;
            headHalfX = Math.max(0.12f, (headBounds[3] - headBounds[0]) * 0.5f + 0.022f);
            headHalfZ = Math.max(0.12f, (headBounds[5] - headBounds[2]) * 0.5f + 0.022f);
            headTopY = headBounds[1] - 0.02f;
            headH = Math.max(0.18f, Math.min((headBounds[4] - headBounds[1]) + 0.035f, bodyHeight * 0.58f));
        } else if (foundBody[0]) {
            headX = (bodyBounds[0] + bodyBounds[3]) * 0.5f;
            headZ = bodyBounds[2] + Math.min(bodyDepth * 0.28f, 0.22f);
            headHalfX = Math.max(0.11f, Math.min(0.24f, bodyWidth * 0.36f));
            headHalfZ = Math.max(0.11f, Math.min(0.22f, bodyDepth * 0.30f));
            headH = Math.max(0.16f, Math.min(0.28f, bodyHeight * 0.44f));
            headTopY = bodyBounds[1] - 0.03f;
        }
        headHalfX = Math.min(headHalfX, 0.38f / pehkuiW);
        headHalfZ = Math.min(headHalfZ, 0.38f / pehkuiW);
        headH = Math.min(headH, 0.56f / pehkuiH);

        float halfW = foundBody[0]
                ? Math.max(0.16f, (bodyBounds[3] - bodyBounds[0]) * 0.5f + 0.04f)
                : Math.max(0.24f, bbW * 0.56f);
        float upperArmY = foundBody[0]
                ? bodyBounds[1] + (bodyBounds[4] - bodyBounds[1]) * 0.36f
                : 1.50f - bbH * 0.56f;
        float lowerArmY = foundBody[0]
                ? bodyBounds[1] + (bodyBounds[4] - bodyBounds[1]) * 0.78f
                : 1.50f - bbH * 0.18f;
        float bodyCenterZ = foundBody[0] ? (bodyBounds[2] + bodyBounds[5]) * 0.5f : 0.0f;
        MobArchetype arch = MobCompatRegistry.inferArchetype(renderedShape);
        boolean quadruped = arch == MobArchetype.QUADRUPED || (foundBody[0] && bodyDepth > bodyHeight * 0.90f);
        float standBlend = (quadruped && !targetIsQuad) ? spineP : 0.0f;
        boolean sourceLimbless = !foundLimb[0] && !foundLimb[1] && !foundLimb[2] && !foundLimb[3];
        MorphProportionMath.TargetProportions targetProps = (phase == MorphPhase.PARTIAL_MORPH || phase == MorphPhase.NEURAL_LOCK)
                ? ClientMobModelMorpher.getProportions(targetMobId, targetBaby, targetVariant)
                : MorphProportionMath.TargetProportions.IDENTITY;
        boolean targetIsHuman = targetMobId.endsWith(":human");
        boolean buddingLimbs = sourceLimbless && (targetProps.hasSwappableLimbs() || targetIsHuman) && limbsP > 0.06f;
        float budFrac = buddingLimbs ? MorphProportionMath.limbBudVisibleFrac(limbsP) : 0.0f;
        float bodyBottom = foundBody[0] ? bodyBounds[4] : 1.50f;
        if (buddingLimbs && targetProps.hasSwappableLimbs()) {
            ClientMobModelMorpher.submitBuddingMobLimbs(
                    collector,
                    poseStack,
                    packedLight,
                    targetMobId,
                    targetBaby,
                    targetVariant,
                    limbsP,
                    bodyHeight,
                    bodyBottom
            );
        }
        boolean morphingActive = phase == MorphPhase.PARTIAL_MORPH || phase == MorphPhase.NEURAL_LOCK;
        if (morphingActive && !foundTail[0] && targetProps.hasTailParts() && torsoP > 0.30f) {
            ClientMobModelMorpher.submitBuddingMobTail(
                    collector,
                    poseStack,
                    packedLight,
                    targetMobId,
                    targetBaby,
                    targetVariant,
                    torsoP,
                    bodyHeight,
                    bodyBottom
            );
        }
        boolean absorbingTail = morphingActive && foundTail[0] && !targetProps.hasTailParts() && torsoP > 0.12f;
        float tailAbsorbVis = absorbingTail ? MorphProportionMath.tailAbsorbVisibleFrac(torsoP) : 1.0f;
        if (morphingActive && !foundHeadApp[0] && targetProps.hasHeadAppendages() && headP > 0.25f) {
            ClientMobModelMorpher.submitBuddingMobHeadAppendages(
                    collector,
                    poseStack,
                    packedLight,
                    targetMobId,
                    targetBaby,
                    targetVariant,
                    headP,
                    bodyHeight,
                    bodyBottom
            );
        }
        boolean absorbingHeadApp = morphingActive && foundHeadApp[0] && !targetProps.hasHeadAppendages() && headP > 0.12f;
        float headAppAbsorbVis = absorbingHeadApp ? MorphProportionMath.headAppendageAbsorbVisibleFrac(headP) : 1.0f;
        float quadLegY = foundBody[0]
                ? bodyBounds[1] + bodyHeight * 0.80f
                : 1.50f - bbH * 0.22f;
        float quadFrontZ = foundBody[0]
                ? bodyBounds[2] + bodyDepth * 0.24f
                : -bbW * 0.35f;
        float quadBackZ = foundBody[0]
                ? bodyBounds[2] + bodyDepth * 0.78f
                : bbW * 0.35f;
        float quadHalfW = foundBody[0]
                ? Math.max(0.14f, (bodyBounds[3] - bodyBounds[0]) * 0.42f)
                : Math.max(0.18f, bbW * 0.42f);

        float relHelmet = helmetWorldY > 0.0
                ? (float) (helmetWorldY - subjectEntity.getY())
                : 2.6f;
        float ceilingY = Math.min(headTopY - 0.35f, 1.501f - (Math.max(1.2f, Math.min(6.5f, relHelmet)) + 0.35f) / pehkuiH);
        final float finalHeadX = headX;
        final float finalHeadZ = headZ;
        final float finalHeadHalfX = headHalfX;
        final float finalHeadHalfZ = headHalfZ;
        final float finalHeadTopY = headTopY;
        final float finalHeadH = headH;
        final float finalHalfW = halfW;
        final float finalUpperY = upperArmY;
        final float finalLowerY = lowerArmY;
        final float finalBodyZ = bodyCenterZ;
        final boolean finalQuadruped = quadruped;
        final float finalStandBlend = standBlend;
        final float finalQuadLegY = quadLegY;
        final float finalQuadFrontZ = quadFrontZ;
        final float finalQuadBackZ = quadBackZ;
        final float finalQuadHalfW = quadHalfW;
        final float finalBudFrac = budFrac;
        final boolean finalAbsorbingTail = absorbingTail;
        final float finalTailAbsorbVis = tailAbsorbVis;
        final float[] emptyBounds = new float[0];
        final float[] finalTailBounds = foundTail[0] ? tailBounds : emptyBounds;
        final boolean finalAbsorbingHeadApp = absorbingHeadApp;
        final float finalHeadAppAbsorbVis = headAppAbsorbVis;
        final float[] finalHeadAppBounds = foundHeadApp[0] ? headAppBounds : emptyBounds;
        float[] flAnchor = foundLimb[0] ? limbAnchorFromBounds(limbBounds[0], pehkuiW) : emptyBounds;
        float[] frAnchor = foundLimb[1] ? limbAnchorFromBounds(limbBounds[1], pehkuiW) : emptyBounds;
        float[] blAnchor = foundLimb[2] ? limbAnchorFromBounds(limbBounds[2], pehkuiW) : emptyBounds;
        float[] brAnchor = foundLimb[3] ? limbAnchorFromBounds(limbBounds[3], pehkuiW) : emptyBounds;
        final float[] finalFl = flAnchor;
        final float[] finalFr = frAnchor;
        final float[] finalBl = blAnchor;
        final float[] finalBr = brAnchor;
        final float finalScanTop = foundBody[0] ? bodyBounds[1] : (1.50f - bbH);
        final float finalScanSpan = Math.max(0.45f, bodyHeight);
        final int finalTicks = ticks;
        final net.minecraft.world.entity.LivingEntity finalSubject = subjectEntity;
        final boolean finalRestrained = restrained;
        final MorphPhase finalPhase = phase;
        final float finalHelmetP = helmetP;
        final float finalWristP = wristP;
        final float finalAnkleP = ankleP;
        final RestraintRigKinematics.ArmRigState finalRig = rigState;

        final boolean finalTargetLimbless = targetIsLimbless;
        final float finalLimbsP = limbsP;
        final float finalStabilizeP = stabilizeP;
        String resolvedTargetPath = targetMobId.contains(":")
                ? targetMobId.substring(targetMobId.indexOf(':') + 1)
                : targetMobId;
        TopologyMorphPolicy activePolicy = matchedLocalOrRemotePlayer
                ? morphPolicy
                : TopologyMorphPolicy.derive(MorphTopology.classify(
                        resolvedTargetPath, targetProps, targetIsQuad, targetIsLimbless, MorphProportionMath.isFusedBodySpecies(resolvedTargetPath)
                ));
        final RestraintRigKinematics.CuffAxis finalTorsoCuffAxis = activePolicy.resolveTorsoCuffAxis(finalQuadruped, 1.0f);
        final float finalBodyCenterX = foundBody[0] ? (bodyBounds[0] + bodyBounds[3]) * 0.5f : 0.0f;
        final float finalBodyCenterY = foundBody[0] ? (bodyBounds[1] + bodyBounds[4]) * 0.5f : (1.50f - bbH * 0.5f);
        final float finalBodyHalfX = Math.max(0.055f, Math.min(0.46f, bodyWidth * 0.5f + 0.025f));
        final float finalBodyHalfY = Math.max(0.042f, Math.min(0.26f, bodyHeight * 0.30f + 0.015f));
        final float finalBodyHalfZ = Math.max(0.050f, Math.min(0.42f, bodyDepth * 0.5f + 0.025f));
        final int[] finalLiquidPalette = ClientMobTextureCache.resolveTargetPalette(targetMobId, targetBaby, targetVariant, "");
        final int finalPulseCycle = ticks / 20;
        final boolean finalPulsesEnabled = dev.biosplice.config.BioSpliceConfig.get().enableLiquidPulses;

        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(BioSpliceMorphLayer.RIG_TEX), (pose, vc) -> {
            if (finalRig.preScanProgress() > 0.005f && finalRig.preScanProgress() < 0.995f) {
                float scanHalf = Math.max(1.35f, finalHalfW + 0.95f);
                RestraintBoxRenderer.renderFullRoomBlueScan(
                        pose, vc, 0.0f, finalScanTop - 0.15f, finalScanTop + finalScanSpan + 0.15f, 0.0f, scanHalf, scanHalf, finalRig.preScanProgress(), -1.0f);
            } else if (finalPhase == MorphPhase.PARTIAL_MORPH) {
                float scanY = finalScanTop + (float) (Math.sin(finalTicks * 0.08) * 0.5 + 0.5) * finalScanSpan;
                float ringR = Math.max(0.42f, finalHalfW + 0.22f);
                BioSpliceMorphLayer.drawBox(pose, vc, -ringR, scanY, -ringR, ringR, scanY + 0.03f, -ringR + 0.04f, 0xCC22D3EE);
                BioSpliceMorphLayer.drawBox(pose, vc, -ringR, scanY, ringR - 0.04f, ringR, scanY + 0.03f, ringR, 0xCC22D3EE);
                BioSpliceMorphLayer.drawBox(pose, vc, -ringR, scanY, -ringR + 0.04f, -ringR + 0.04f, scanY + 0.03f, ringR - 0.04f, 0xCC22D3EE);
                BioSpliceMorphLayer.drawBox(pose, vc, ringR - 0.04f, scanY, -ringR + 0.04f, ringR, scanY + 0.03f, ringR - 0.04f, 0xCC22D3EE);
            }

            if (finalAbsorbingTail && finalTailBounds.length > 0 && finalTailAbsorbVis < 0.99f) {
                float tx0 = finalTailBounds[0] - 0.015f;
                float ty0 = finalTailBounds[1] - 0.015f;
                float tz0 = finalTailBounds[2] - 0.015f;
                float tx1 = finalTailBounds[3] + 0.015f;
                float ty1 = finalTailBounds[4] + 0.015f;
                float tz1 = finalTailBounds[5] + 0.015f;
                MorphProportionMath.ClipAxis tailAxis = MorphProportionMath.pickTailClipAxis(ty1 - ty0, tz1 - tz0);
                if (tailAxis == MorphProportionMath.ClipAxis.Z) {
                    float cutZ = tz0 + (tz1 - tz0) * finalTailAbsorbVis;
                    if (finalTailAbsorbVis > 0.02f) {
                        BioSpliceMorphLayer.drawBox(pose, vc, tx0, ty0, cutZ - 0.015f, tx1, ty1, cutZ + 0.015f, 0xDD22D3EE);
                    }
                    BioSpliceMorphLayer.drawBox(pose, vc, tx0, ty0, cutZ, tx1, ty1, tz1, 0x5522D3EE);
                } else {
                    float cutY = ty0 + (ty1 - ty0) * finalTailAbsorbVis;
                    if (finalTailAbsorbVis > 0.02f) {
                        BioSpliceMorphLayer.drawBox(pose, vc, tx0, cutY - 0.015f, tz0, tx1, cutY + 0.015f, tz1, 0xDD22D3EE);
                    }
                    BioSpliceMorphLayer.drawBox(pose, vc, tx0, cutY, tz0, tx1, ty1, tz1, 0x5522D3EE);
                }
            }

            if (finalAbsorbingHeadApp && finalHeadAppBounds.length > 0 && finalHeadAppAbsorbVis < 0.99f) {
                float hx0 = finalHeadAppBounds[0] - 0.015f;
                float hy0 = finalHeadAppBounds[1] - 0.015f;
                float hz0 = finalHeadAppBounds[2] - 0.015f;
                float hx1 = finalHeadAppBounds[3] + 0.015f;
                float hy1 = finalHeadAppBounds[4] + 0.015f;
                float hz1 = finalHeadAppBounds[5] + 0.015f;
                float cutY = hy1 - (hy1 - hy0) * finalHeadAppAbsorbVis;
                if (finalHeadAppAbsorbVis > 0.02f) {
                    BioSpliceMorphLayer.drawBox(pose, vc, hx0, cutY - 0.015f, hz0, hx1, cutY + 0.015f, hz1, 0xDD22D3EE);
                }
                BioSpliceMorphLayer.drawBox(pose, vc, hx0, hy0, hz0, hx1, cutY, hz1, 0x5522D3EE);
            }

            if (!finalRestrained && finalPhase != MorphPhase.STABILIZING) {
                return;
            }

            if (finalHelmetP > 0.01f) {
                float dropSpan = Math.max(0.85f, finalHeadTopY - ceilingY);
                float dropOffset = (1.0f - finalHelmetP) * dropSpan;
                float top = finalHeadTopY - dropOffset;
                float bot = top + finalHeadH;
                RestraintBoxRenderer.renderStasisHelmetAssembly(
                        pose, vc, ceilingY, finalHeadX, top, bot, finalHeadZ,
                        finalHeadHalfX, finalHeadHalfZ, finalHelmetP,
                        injecting, finalPulsesEnabled, pulsePos, finalLiquidPalette, finalPulseCycle,
                        finalRig.pinDepth(), finalRig.retracting()
                );
            }

            boolean[] usedAnchors = new boolean[0];
            if (finalWristP > 0.05f || finalAnkleP > 0.05f) {
                java.util.List<BioSpliceMorphLayer.LimbRigTarget> activeTargets = new java.util.ArrayList<>();
                if (finalQuadruped) {
                    float s = finalStandBlend;
                    RestraintRigKinematics.CuffOrientation frontOrient = RestraintRigKinematics.CuffOrientation.VERTICAL_Y
                            .lerpTo(RestraintRigKinematics.CuffOrientation.HORIZONTAL_X, s);
                    if (finalWristP > 0.05f) {
                        if (finalFl.length > 0 && finalFr.length > 0) {
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalFr[0], finalFr[1], finalFr[2], finalWristP, finalFr[3], frontOrient));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalFl[0], finalFl[1], finalFl[2], finalWristP, finalFl[3], frontOrient));
                        } else {
                            float frontW = finalQuadHalfW + (finalHalfW - finalQuadHalfW) * s + 0.22f * finalBudFrac;
                            float frontY = finalQuadLegY + (finalUpperY - finalQuadLegY) * s + 0.14f * finalBudFrac;
                            float frontZ = finalQuadFrontZ + (finalBodyZ - finalQuadFrontZ) * s;
                            float c = Math.max(0.065f, Math.min(0.48f, finalQuadHalfW * 0.42f));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(-frontW, frontY, frontZ, finalWristP, c, frontOrient));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(frontW, frontY, frontZ, finalWristP, c, frontOrient));
                        }
                    }
                    if (finalAnkleP > 0.05f) {
                        if (finalBl.length > 0 && finalBr.length > 0) {
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalBr[0], finalBr[1], finalBr[2], finalAnkleP, finalBr[3], RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalBl[0], finalBl[1], finalBl[2], finalAnkleP, finalBl[3], RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                        } else {
                            float backW = finalQuadHalfW + (finalHalfW * 0.85f - finalQuadHalfW) * s + 0.22f * finalBudFrac;
                            float backY = finalQuadLegY + (finalLowerY - finalQuadLegY) * s + 0.14f * finalBudFrac;
                            float backZ = finalQuadBackZ + (finalBodyZ - finalQuadBackZ) * s;
                            float c = Math.max(0.065f, Math.min(0.48f, finalQuadHalfW * 0.42f));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(-backW, backY, backZ, finalAnkleP, c, RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(backW, backY, backZ, finalAnkleP, c, RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                        }
                    }
                } else {
                    if (finalWristP > 0.05f) {
                        if (finalFl.length > 0 && finalFr.length > 0) {
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalFr[0], finalFr[1], finalFr[2], finalWristP, finalFr[3], RestraintRigKinematics.CuffOrientation.HORIZONTAL_X));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalFl[0], finalFl[1], finalFl[2], finalWristP, finalFl[3], RestraintRigKinematics.CuffOrientation.HORIZONTAL_X));
                        } else {
                            float c = Math.max(0.08f, Math.min(0.48f, finalHalfW * 0.36f));
                            float budW = finalHalfW + 0.24f * finalBudFrac;
                            float budY = finalUpperY + 0.12f * finalBudFrac;
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(-budW, budY, finalBodyZ, finalWristP, c, RestraintRigKinematics.CuffOrientation.HORIZONTAL_X));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(budW, budY, finalBodyZ, finalWristP, c, RestraintRigKinematics.CuffOrientation.HORIZONTAL_X));
                        }
                    }
                    if (finalAnkleP > 0.05f) {
                        if (finalBl.length > 0 && finalBr.length > 0) {
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalBr[0], finalBr[1], finalBr[2], finalAnkleP, finalBr[3], RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(finalBl[0], finalBl[1], finalBl[2], finalAnkleP, finalBl[3], RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                        } else {
                            float c = Math.max(0.08f, Math.min(0.48f, finalHalfW * 0.36f));
                            float budW = finalHalfW * 0.85f + 0.20f * finalBudFrac;
                            float budY = finalLowerY + 0.16f * finalBudFrac;
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(-budW, budY, finalBodyZ, finalAnkleP, c, RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                            activeTargets.add(new BioSpliceMorphLayer.LimbRigTarget(budW, budY, finalBodyZ, finalAnkleP, c, RestraintRigKinematics.CuffOrientation.VERTICAL_Y));
                        }
                    }
                }
                float armP = Math.max(finalWristP, finalAnkleP);
                usedAnchors = BioSpliceMorphLayer.renderConnectedArmTargets(mc, finalSubject, state.bodyRot, activeTargets, armP, injecting && finalPulsesEnabled, pulsePos, 1.0f, finalLiquidPalette, finalPulseCycle, finalRig, pose, vc);
            }

            if (finalTargetLimbless) {
                RestraintRigKinematics.ArmRigState coreRig = RestraintRigKinematics.evaluateLimblessCoreRig(
                        true, finalLimbsP, finalPhase, finalStabilizeP
                );
                if (!(coreRig.phase() instanceof RestraintRigKinematics.RigPhase.Stowed)) {
                    BioSpliceMorphLayer.renderLimblessTorsoConnectedArm(
                            mc,
                            finalSubject,
                            state.bodyRot,
                            new float[]{finalBodyCenterX, finalBodyCenterY, finalBodyZ},
                            new RestraintRigKinematics.BoxDimensions(finalBodyHalfX, finalBodyHalfY, finalBodyHalfZ),
                            usedAnchors,
                            coreRig,
                            injecting && finalPulsesEnabled,
                            pulsePos,
                            1.0f,
                            finalLiquidPalette,
                            finalPulseCycle,
                            pose,
                            vc,
                            finalTorsoCuffAxis
                    );
                }
            }
        });
    }

    private static void expandBounds(float[] dst, boolean[] found, int idx, Vector4f v) {
        found[idx] = true;
        if (v.x < dst[0]) dst[0] = v.x;
        if (v.y < dst[1]) dst[1] = v.y;
        if (v.z < dst[2]) dst[2] = v.z;
        if (v.x > dst[3]) dst[3] = v.x;
        if (v.y > dst[4]) dst[4] = v.y;
        if (v.z > dst[5]) dst[5] = v.z;
    }

    private static void splitCenterPairBounds(float[] src, float[] leftDst, float[] rightDst, boolean[] found, int leftIdx, int rightIdx) {
        if (src[0] >= -0.04f || src[3] <= 0.04f) {
            return;
        }
        float slice = Math.max(0.03f, (src[3] - src[0]) * 0.30f);
        rightDst[0] = src[0];
        rightDst[1] = src[1];
        rightDst[2] = src[2];
        rightDst[3] = Math.min(-0.01f, src[0] + slice);
        rightDst[4] = src[4];
        rightDst[5] = src[5];
        leftDst[0] = Math.max(0.01f, src[3] - slice);
        leftDst[1] = src[1];
        leftDst[2] = src[2];
        leftDst[3] = src[3];
        leftDst[4] = src[4];
        leftDst[5] = src[5];
        found[leftIdx] = true;
        found[rightIdx] = true;
    }

    private static float[] limbAnchorFromBounds(float[] b, float pehkuiW) {
        float cx = (b[0] + b[3]) * 0.5f;
        float cy = b[1] + (b[4] - b[1]) * 0.68f;
        float cz = (b[2] + b[5]) * 0.5f;
        float dx = Math.max(0.01f, b[3] - b[0]);
        float dy = Math.max(0.01f, b[4] - b[1]);
        float dz = Math.max(0.01f, b[5] - b[2]);
        float minXZ = Math.min(dx, dz);
        float maxXZ = Math.max(dx, dz);
        float limbThick = minXZ > 0.03f
                ? Math.min(maxXZ, minXZ * 1.25f)
                : Math.min(maxXZ, Math.max(dy * 0.75f, 0.06f));
        float cuffHalf = Math.max(0.040f, Math.min(0.26f, limbThick * 0.54f + 0.012f));
        return new float[]{cx, cy, cz, cuffHalf};
    }
}
