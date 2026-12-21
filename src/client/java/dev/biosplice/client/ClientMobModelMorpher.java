package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.biosplice.client.compat.CobblemonModelExtractor;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.CubeMobKind;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.type.RenderOpacity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class ClientMobModelMorpher {
    private static final Map<String, MorphProportionMath.TargetProportions> PROPORTION_CACHE = new HashMap<>();
    private static final Map<String, dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout> LIMB_LAYOUT_CACHE = new HashMap<>();
    private static final Map<String, MorphProportionMath.PartRegion> PART_REGION_CACHE = new HashMap<>();

    private ClientMobModelMorpher() {}

    public static void reset() {
        PROPORTION_CACHE.clear();
        LIMB_LAYOUT_CACHE.clear();
        PART_REGION_CACHE.clear();
    }

    private static MorphProportionMath.PartRegion cachedRegion(String partPath) {
        String key = partPath == null ? "" : partPath;
        return PART_REGION_CACHE.computeIfAbsent(key, MorphProportionMath::classifyPartPath);
    }

    public static MorphProportionMath.TargetProportions getProportions(String mobIdStr, boolean isBaby, String variant) {
        if (mobIdStr == null || mobIdStr.isEmpty()) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        String path = mobId.getPath();
        if (CubeMobKind.isCubeMob(path)) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        String normVar = variant == null ? "" : variant;
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + normVar;
        MorphProportionMath.TargetProportions cached = PROPORTION_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        MorphProportionMath.TargetProportions measured = inspectMobModel(key, mobId, isBaby, normVar);
        PROPORTION_CACHE.put(key, measured);
        return measured;
    }

    public static dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout getTargetLimbLayout(
            String mobIdStr,
            boolean isBaby,
            String variant,
            float babyScaleProgress
    ) {
        MorphProportionMath.TargetProportions props = getProportions(mobIdStr, isBaby, variant);
        if (!props.valid()) {
            return dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.EMPTY;
        }
        String normVar = variant == null ? "" : variant;
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + normVar;
        dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout raw = LIMB_LAYOUT_CACHE.getOrDefault(
                key,
                dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.EMPTY
        );
        if (!raw.valid()) {
            return dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.EMPTY;
        }
        float babyMul = (isBaby && babyScaleProgress > 0.02f) ? Math.max(0.25f, 1.0f - 0.50f * babyScaleProgress) : 1.0f;
        return raw.scaledToUpright(props.modelBottomY(), MorphProportionMath.resolveNormalization(props, babyMul));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private sealed interface ResolvedMobModel permits ResolvedMobModel.Vanilla, ResolvedMobModel.Cobblemon {
        record Vanilla(LivingEntityRenderer renderer, EntityModel model, LivingEntityRenderState state) implements ResolvedMobModel {}
        record Cobblemon(CobblemonModelExtractor.PosedCobblemonModel model) implements ResolvedMobModel {}

        default ModelPart resetAndPose() {
            return switch (this) {
                case Vanilla(LivingEntityRenderer r, EntityModel m, LivingEntityRenderState s) -> {
                    m.resetPose();
                    m.setupAnim(s);
                    yield m.root();
                }
                case Cobblemon(CobblemonModelExtractor.PosedCobblemonModel cm) -> cm.resetAndPose();
            };
        }

        default float measureRendererScale(LivingEntity living) {
            return switch (this) {
                case Vanilla(LivingEntityRenderer r, EntityModel m, LivingEntityRenderState s) -> {
                    float rScale = 1.0f;
                    try {
                        PoseStack scaleStack = new PoseStack();
                        ((dev.biosplice.client.mixin.LivingEntityRendererAccessor) r).biosplice$invokeScale(s, scaleStack);
                        Vector3f sc = scaleStack.last().pose().getScale(new Vector3f());
                        if (Float.isFinite(sc.y) && sc.y > 0.05f) {
                            rScale = sc.y;
                        }
                    } catch (Throwable ignored) {
                    }
                    float entityScale = (living != null && Float.isFinite(living.getScale()) && living.getScale() > 0.05f)
                            ? living.getScale()
                            : 1.0f;
                    yield rScale * entityScale;
                }
                case Cobblemon _ -> Float.NaN;
            };
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ResolvedMobModel resolveMobModel(LivingEntity living) {
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            if (renderer instanceof LivingEntityRenderer livingRenderer) {
                EntityRenderState state = dispatcher.extractEntity(living, 0.0f);
                if (!(state instanceof LivingEntityRenderState livingState)) {
                    return null;
                }
                EntityModel model = livingRenderer.getModel();
                if (model == null || model.root() == null) {
                    return null;
                }
                return new ResolvedMobModel.Vanilla(livingRenderer, model, livingState);
            }
            return CobblemonModelExtractor.extract(renderer, living)
                    .map(ResolvedMobModel.Cobblemon::new)
                    .orElse(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static MorphProportionMath.TargetProportions inspectMobModel(String cacheKey, Identifier mobId, boolean isBaby, String variant) {
        LivingEntity living = ClientMobTextureCache.getPreviewEntity(mobId, isBaby, variant);
        if (living == null) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        try {
            ResolvedMobModel resolved = resolveMobModel(living);
            if (resolved == null) {
                return MorphProportionMath.TargetProportions.IDENTITY;
            }
            ModelPart root = resolved.resetAndPose();
            if (root == null) {
                return MorphProportionMath.TargetProportions.IDENTITY;
            }

            final MorphProportionMath.PartBounds[] whole = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] coreWhole = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] head = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] skull = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] headAppendages = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] torso = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] coreTorso = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] tail = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] wings = {MorphProportionMath.PartBounds.EMPTY};
            final Map<String, MorphProportionMath.PartBounds> armParts = new HashMap<>();
            final Map<String, MorphProportionMath.PartBounds> legParts = new HashMap<>();
            final Map<String, float[]> headSkullByPath = new HashMap<>();
            final java.util.List<Object[]> headCubes = new java.util.ArrayList<>();

            PoseStack measureStack = new PoseStack();
            root.visit(measureStack, (pose, partPath, idx, cube) -> {
                MorphProportionMath.PartBounds cb = transformCubeBounds(pose.pose(), cube);
                if (!cb.isValid()) {
                    return;
                }
                whole[0] = whole[0].union(cb);
                MorphProportionMath.PartRegion region = cachedRegion(partPath);
                boolean isCore = MorphProportionMath.isCoreAnatomyPart(partPath, region);
                if (isCore) {
                    coreWhole[0] = coreWhole[0].union(cb);
                }
                switch (region) {
                    case HEAD -> {
                        head[0] = head[0].union(cb);
                        if (!MorphProportionMath.isNeckPartPath(partPath)) {
                            skull[0] = skull[0].union(cb);
                        }
                        recordLargestCube(headSkullByPath, partPath, cube);
                        headCubes.add(new Object[]{partPath, cube, cb});
                    }
                    case HEAD_APPENDAGE -> headAppendages[0] = headAppendages[0].union(cb);
                    case TORSO -> {
                        torso[0] = torso[0].union(cb);
                        if (isCore) {
                            coreTorso[0] = coreTorso[0].union(cb);
                        }
                    }
                    case TAIL -> tail[0] = tail[0].union(cb);
                    case WINGS -> wings[0] = wings[0].union(cb);
                    case ARMS_WINGS -> armParts.merge(topPartBucket(partPath), cb, MorphProportionMath.PartBounds::union);
                    case LEGS -> legParts.merge(topPartBucket(partPath), cb, MorphProportionMath.PartBounds::union);
                    default -> {}
                }
            });
            for (Object[] entry : headCubes) {
                String p = (String) entry[0];
                ModelPart.Cube c = (ModelPart.Cube) entry[1];
                MorphProportionMath.PartBounds cb = (MorphProportionMath.PartBounds) entry[2];
                float[] headSkull = headSkullByPath.get(p);
                if (headSkull != null && MorphProportionMath.detectBakedHeadAppendageDirection(
                        c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ,
                        headSkull[1], headSkull[2], headSkull[3], headSkull[4], headSkull[5], headSkull[6]
                ) != null) {
                    headAppendages[0] = headAppendages[0].union(cb);
                }
            }

            MorphProportionMath.PartBounds repHead = skull[0].isValid() ? skull[0] : head[0];
            MorphProportionMath.PartBounds repArm = pickLargestPart(armParts);
            MorphProportionMath.PartBounds repLeg = pickLargestPart(legParts);
            dev.biosplice.morph.ArmPoseArchetype armPose = dev.biosplice.morph.ArmPoseArchetype.classify(armParts);
            LIMB_LAYOUT_CACHE.put(cacheKey, dev.biosplice.morph.RestraintAnchorMapper.measureFromParts(armParts, legParts, armPose));
            boolean hasExplicitMiddleLeg = legParts.keySet().stream().anyMatch(dev.biosplice.morph.ExtraLimbGrowthPlan::isExplicitMiddleLeg);
            int effectiveLegCount = hasExplicitMiddleLeg ? Math.max(legParts.size(), 6) : legParts.size();
            MorphProportionMath.TargetProportions baseProps = MorphProportionMath.computeProportions(
                    whole[0], repHead, torso[0], repArm, repLeg, tail[0], headAppendages[0], wings[0], effectiveLegCount,
                    coreWhole[0], coreTorso[0]
            ).withArmPoseArchetype(armPose);
            float rendererScale = resolved.measureRendererScale(living);
            if (baseProps.valid() && Float.isFinite(rendererScale) && !CubeMobKind.isCubeMob(mobId.getPath())) {
                float refH = MorphProportionMath.isUpperBodyOnlyModel(
                        baseProps.hasTorsoParts(), baseProps.hasArmOrWingParts(), baseProps.hasLegParts()
                ) ? MorphProportionMath.PLAYER_UPPER_BODY_HEIGHT : MorphProportionMath.PLAYER_HEIGHT;
                float ratio = MorphProportionMath.computeVisualHitboxRatio(
                        baseProps.modelHeight() * rendererScale, living.getBbHeight(), refH
                );
                return baseProps.withVisualHitboxRatio(ratio);
            }
            return baseProps;
        } catch (Throwable ex) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
    }

    public static Matrix4f buildModelToUprightMatrix(boolean hasSpineTilt, float spineP, boolean hasBabyScale, float babyP) {
        float avatarScale = hasBabyScale ? (1.0f - 0.50f * babyP) : 1.0f;
        return buildModelToUprightMatrix(hasSpineTilt, spineP, avatarScale);
    }

    public static Matrix4f buildModelToUprightMatrix(boolean hasSpineTilt, float spineP, float avatarScale) {
        Matrix4f modelToUpright = new Matrix4f();
        boolean hasAvatarScale = Float.isFinite(avatarScale) && Math.abs(avatarScale - 1.0f) > 0.005f;
        if (hasSpineTilt || hasAvatarScale) {
            modelToUpright.translate(0.0f, 1.501f, 0.0f);
            modelToUpright.scale(1.0f / 0.9375f, 1.0f / 0.9375f, 1.0f / 0.9375f);
            modelToUpright.scale(-1.0f, -1.0f, 1.0f);
            if (hasAvatarScale) {
                float safeScale = Math.max(0.20f, Math.min(2.50f, avatarScale));
                modelToUpright.scale(safeScale, safeScale, safeScale);
            }
            if (hasSpineTilt) {
                modelToUpright.translate(0.0f, 0.72f * spineP, 0.0f);
                modelToUpright.rotate(Axis.XP.rotationDegrees(-76.0f * spineP));
                modelToUpright.translate(0.0f, -0.58f * spineP, 0.0f);
            }
            modelToUpright.scale(-1.0f, -1.0f, 1.0f);
            modelToUpright.scale(0.9375f, 0.9375f, 0.9375f);
            modelToUpright.translate(0.0f, -1.501f, 0.0f);
        }
        return modelToUpright;
    }

    public static float[] targetHeadCenterUpright(MorphProportionMath.TargetProportions props, boolean isBaby, float babyScaleProgress) {
        return targetHeadCenterUpright(props, isBaby, babyScaleProgress, 1.0f);
    }

    public static float[] targetHeadCenterUpright(
            MorphProportionMath.TargetProportions props,
            boolean isBaby,
            float babyScaleProgress,
            float visualFitScale
    ) {
        float babyMul = (isBaby && babyScaleProgress > 0.02f) ? Math.max(0.25f, 1.0f - 0.50f * babyScaleProgress) : 1.0f;
        MorphProportionMath.ModelNormalization norm = MorphProportionMath.resolveNormalization(props, babyMul);
        float safeVisualFit = Float.isFinite(visualFitScale) ? Math.max(0.25f, Math.min(2.5f, visualFitScale)) : 1.0f;
        float effectiveNormScale = norm.normScale() * safeVisualFit;
        float effectiveAnchorBottomY = MorphProportionMath.PLAYER_FLOOR_Y
                - (MorphProportionMath.PLAYER_FLOOR_Y - norm.anchorBottomY()) * safeVisualFit;
        float ux = props.headCenterX() * effectiveNormScale;
        float uy = effectiveAnchorBottomY + (props.headCenterY() - props.modelBottomY()) * effectiveNormScale;
        float uz = props.headCenterZ() * effectiveNormScale;
        return new float[]{ux, uy, uz};
    }

    public static float[] targetTorsoCenterUpright(MorphProportionMath.TargetProportions props, boolean isBaby, float babyScaleProgress) {
        return targetTorsoCenterUpright(props, isBaby, babyScaleProgress, 1.0f);
    }

    public static float[] targetTorsoCenterUpright(
            MorphProportionMath.TargetProportions props,
            boolean isBaby,
            float babyScaleProgress,
            float visualFitScale
    ) {
        float babyMul = (isBaby && babyScaleProgress > 0.02f) ? Math.max(0.25f, 1.0f - 0.50f * babyScaleProgress) : 1.0f;
        MorphProportionMath.ModelNormalization norm = MorphProportionMath.resolveNormalization(props, babyMul);
        float safeVisualFit = Float.isFinite(visualFitScale) ? Math.max(0.25f, Math.min(2.5f, visualFitScale)) : 1.0f;
        float effectiveNormScale = norm.normScale() * safeVisualFit;
        float effectiveAnchorBottomY = MorphProportionMath.PLAYER_FLOOR_Y
                - (MorphProportionMath.PLAYER_FLOOR_Y - norm.anchorBottomY()) * safeVisualFit;
        float ux = props.torsoCenterX() * effectiveNormScale;
        float uy = effectiveAnchorBottomY + (props.torsoCenterY() - props.modelBottomY()) * effectiveNormScale;
        float uz = props.torsoCenterZ() * effectiveNormScale;
        return new float[]{ux, uy, uz};
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void submitSwappedMobParts(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            int packedLight,
            String mobIdStr,
            boolean isBaby,
            String variant,
            float babyScaleProgress,
            BodySwapPlan swapPlan
    ) {
        submitSwappedMobParts(collector, poseStack, packedLight, mobIdStr, isBaby, variant, babyScaleProgress, swapPlan, 0.0f);
    }

    public static void submitSwappedMobParts(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            int packedLight,
            String mobIdStr,
            boolean isBaby,
            String variant,
            float babyScaleProgress,
            BodySwapPlan swapPlan,
            float torsoProgress
    ) {
        submitSwappedMobParts(collector, poseStack, packedLight, mobIdStr, isBaby, variant, babyScaleProgress, swapPlan, torsoProgress, 1.0f);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void submitSwappedMobParts(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            int packedLight,
            String mobIdStr,
            boolean isBaby,
            String variant,
            float babyScaleProgress,
            BodySwapPlan swapPlan,
            float torsoProgress,
            float visualFitScale
    ) {
        if (swapPlan == null) {
            return;
        }
        MorphProportionMath.TargetProportions props = getProportions(mobIdStr, isBaby, variant);
        if (!props.valid()) {
            return;
        }
        boolean orbitingOnly = props.isOrbitingOnlyTorso();
        boolean horizontalTorso = props.horizontalTorso() || props.quadrupedModel();
        float blendStart = horizontalTorso
                ? MorphProportionMath.HORIZONTAL_TORSO_BLEND_START
                : MorphProportionMath.VERTICAL_TORSO_BLEND_START;
        boolean torsoSmoothEligible = !orbitingOnly && torsoProgress > blendStart && swapPlan.allowsPreHeadTorsoBlend();
        if (!swapPlan.hasAnyTargetSwap() && !torsoSmoothEligible) {
            return;
        }
        float limbsSwap = swapPlan.targetLimbsSwapFactor();
        float torsoSwap = swapPlan.torso().targetSwapFactor();
        float headSwap = swapPlan.head().targetSwapFactor();
        float wingGrowth = swapPlan.wingGrowth().value();
        float tailGrowth = swapPlan.tailGrowth().value();
        float headAppendageGrowth = swapPlan.headAppendageGrowth().value();
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return;
        }
        Identifier mobTex = ClientMobTextureCache.resolveMobTexture(mobIdStr, isBaby, variant);
        if (mobTex == null) {
            return;
        }
        LivingEntity living = ClientMobTextureCache.getPreviewEntity(mobId, isBaby, variant);
        if (living == null) {
            return;
        }
        ResolvedMobModel resolvedModel = resolveMobModel(living);
        if (resolvedModel == null) {
            return;
        }

        float babyMul = (isBaby && babyScaleProgress > 0.02f) ? Math.max(0.25f, 1.0f - 0.50f * babyScaleProgress) : 1.0f;
        MorphProportionMath.ModelNormalization norm = MorphProportionMath.resolveNormalization(props, babyMul);
        float normScale = norm.normScale();
        float bottomY = props.modelBottomY();

        float limbsAlpha = MorphProportionMath.swapVisualAlpha(limbsSwap);
        float orbitRodProgress = orbitingOnly
                ? (swapPlan.torso() instanceof BodySwapPlan.RegionState.DissolvingToOrbit(_, dev.biosplice.type.UnitInterval orbitP, _)
                        ? orbitP.value()
                        : (swapPlan.torso() instanceof BodySwapPlan.RegionState.Replaced ? 1.0f : 0.0f))
                : 0.0f;
        dev.biosplice.morph.TorsoEnvelopePlan.InfusionPhase torsoInfusionPhase =
                dev.biosplice.morph.TorsoEnvelopePlan.evaluate(
                        torsoProgress,
                        props.hasSwappableTorso(),
                        props.hasCoreTorso(),
                        torsoSmoothEligible
                );
        float smoothTorsoBlend = torsoSmoothEligible ? torsoInfusionPhase.mobTorsoAlpha() : 0.0f;
        float torsoAlpha = orbitingOnly
                ? (orbitRodProgress > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f)
                : Math.max(MorphProportionMath.swapVisualAlpha(torsoSwap), smoothTorsoBlend);
        float torsoScale = (!orbitingOnly && torsoSmoothEligible && props.hasSwappableTorso() && torsoSwap < 0.99f)
                ? torsoInfusionPhase.mobTorsoShellScale()
                : 1.0f;
        float headAlpha = MorphProportionMath.swapVisualAlpha(headSwap);
        float wingAlpha = wingGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        float tailAlpha = tailGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        float headAppAlpha = headAppendageGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        int totalLegCount = props.legPartCount();
        dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage extraLimbStage = swapPlan.extraLimbGrowthStage(props.hasExtraLimbs());
        Identifier bfsWingTex = (wingGrowth > RenderOpacity.HIDDEN_THRESHOLD && wingGrowth < 0.995f)
                ? resolveBfsWingTexture(mobTex, mobIdStr + "|" + isBaby + "|" + variant, resolvedModel, wingGrowth)
                : null;
        Identifier bfsExtraLimbTex = (extraLimbStage instanceof dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.GrowingBfs(dev.biosplice.type.UnitInterval extraP))
                ? resolveBfsExtraLimbTexture(mobTex, mobIdStr + "|" + isBaby + "|" + variant, resolvedModel, totalLegCount, extraP.value())
                : null;
        boolean skipWingsInBasePass = bfsWingTex != null;
        boolean skipSupernumeraryInBasePass = bfsExtraLimbTex != null;
        float extraLimbAlpha = switch (extraLimbStage) {
            case dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.Hidden _ -> 0.0f;
            case dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.GrowingBfs _ -> skipSupernumeraryInBasePass ? 0.0f : 1.0f;
            case dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.Complete _ -> props.hasExtraLimbs() ? 1.0f : 0.0f;
        };
        RenderOpacity.DrawBucket limbsBucket = RenderOpacity.DrawBucket.classify(limbsAlpha);
        RenderOpacity.DrawBucket torsoBucket = RenderOpacity.DrawBucket.classify(torsoAlpha);
        RenderOpacity.DrawBucket headBucket = RenderOpacity.DrawBucket.classify(headAlpha);
        RenderOpacity.DrawBucket wingBucket = RenderOpacity.DrawBucket.classify(skipWingsInBasePass ? 0.0f : wingAlpha);
        RenderOpacity.DrawBucket tailBucket = RenderOpacity.DrawBucket.classify(tailAlpha);
        RenderOpacity.DrawBucket headAppBucket = RenderOpacity.DrawBucket.classify(headAppAlpha);
        RenderOpacity.DrawBucket extraLimbBucket = RenderOpacity.DrawBucket.classify(extraLimbAlpha);
        boolean hasCutout = limbsBucket == RenderOpacity.DrawBucket.CUTOUT
                || torsoBucket == RenderOpacity.DrawBucket.CUTOUT
                || headBucket == RenderOpacity.DrawBucket.CUTOUT
                || wingBucket == RenderOpacity.DrawBucket.CUTOUT
                || tailBucket == RenderOpacity.DrawBucket.CUTOUT
                || headAppBucket == RenderOpacity.DrawBucket.CUTOUT
                || extraLimbBucket == RenderOpacity.DrawBucket.CUTOUT;
        boolean hasTranslucent = limbsBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || torsoBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || headBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || wingBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || tailBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || headAppBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || extraLimbBucket == RenderOpacity.DrawBucket.TRANSLUCENT;

        float safeVisualFit = Float.isFinite(visualFitScale) ? Math.max(0.25f, Math.min(2.5f, visualFitScale)) : 1.0f;
        float effectiveNormScale = normScale * safeVisualFit;
        float effectiveAnchorBottomY = MorphProportionMath.PLAYER_FLOOR_Y
                - (MorphProportionMath.PLAYER_FLOOR_Y - norm.anchorBottomY()) * safeVisualFit;

        poseStack.pushPose();
        poseStack.translate(0.0f, effectiveAnchorBottomY, 0.0f);
        poseStack.scale(effectiveNormScale, effectiveNormScale, effectiveNormScale);
        poseStack.translate(0.0f, -bottomY, 0.0f);

        if (hasCutout) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(mobTex), (basePose, vc) ->
                    emitSwappedMobPass(basePose, vc, resolvedModel, packedLight, limbsSwap, limbsAlpha, totalLegCount, extraLimbStage, skipSupernumeraryInBasePass, torsoAlpha, torsoScale, orbitingOnly, orbitRodProgress, torsoProgress, headAlpha, skipWingsInBasePass ? 0.0f : wingGrowth, skipWingsInBasePass ? 0.0f : wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.CUTOUT));
        }
        if (hasTranslucent) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(mobTex), (basePose, vc) ->
                    emitSwappedMobPass(basePose, vc, resolvedModel, packedLight, limbsSwap, limbsAlpha, totalLegCount, extraLimbStage, skipSupernumeraryInBasePass, torsoAlpha, torsoScale, orbitingOnly, orbitRodProgress, torsoProgress, headAlpha, skipWingsInBasePass ? 0.0f : wingGrowth, skipWingsInBasePass ? 0.0f : wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.TRANSLUCENT));
        }
        if (bfsWingTex != null) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(bfsWingTex), (basePose, vc) ->
                    emitBfsWingPass(basePose, vc, resolvedModel, packedLight, torsoScale));
        }
        if (bfsExtraLimbTex != null) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(bfsExtraLimbTex), (basePose, vc) ->
                    emitBfsExtraLimbPass(basePose, vc, resolvedModel, packedLight, torsoScale, totalLegCount));
        }

        poseStack.popPose();
    }

    private static Identifier resolveBfsWingTexture(
            Identifier mobTex,
            String cacheKey,
            ResolvedMobModel resolvedModel,
            float wingGrowth
    ) {
        ModelPart root = resolvedModel.resetAndPose();
        if (root == null) {
            return null;
        }
        Map<String, float[]> wingSegmentWindows = collectWingSegmentWindows(root);
        java.util.List<BfsFeatureTextureCache.WingPolygonInput> inputs = new java.util.ArrayList<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) != MorphProportionMath.PartRegion.WINGS) {
                return;
            }
            MorphProportionMath.ClipDirection dir = MorphProportionMath.pickWingClipDirection(
                    partPath,
                    cube.maxX - cube.minX,
                    cube.maxY - cube.minY,
                    cube.maxZ - cube.minZ,
                    (cube.minX + cube.maxX) * 0.5f
            );
            float[] window = wingSegmentWindows.get(partPath);
            float winStart = 0.0f;
            float winEnd = 1.0f;
            if (window != null && window.length >= 3 && window[2] > 1e-4f) {
                winStart = Math.max(0.0f, Math.min(1.0f, window[0] / window[2]));
                winEnd = Math.max(winStart, Math.min(1.0f, window[1] / window[2]));
            }
            for (ModelPart.Polygon poly : cube.polygons) {
                inputs.add(new BfsFeatureTextureCache.WingPolygonInput(poly, dir, winStart, winEnd));
            }
        });
        if (inputs.isEmpty()) {
            return null;
        }
        return BfsFeatureTextureCache.getMaskedTexture(mobTex, cacheKey + "|wings", inputs, wingGrowth);
    }

    private static void emitBfsWingPass(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ResolvedMobModel resolvedModel,
            int packedLight,
            float torsoScale
    ) {
        try {
            ModelPart root = resolvedModel.resetAndPose();
            if (root == null) {
                return;
            }
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            Vector4f torsoPivotWorld = null;
            if (torsoScale < 0.999f) {
                float[] pivotModel = computeTorsoPivotModelSpace(root);
                if (pivotModel != null) {
                    torsoPivotWorld = new Vector4f(pivotModel[0], pivotModel[1], pivotModel[2], 1.0f).mul(basePose.pose());
                }
            }
            final Vector4f wingPivotWorld = torsoPivotWorld;
            root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                if (cachedRegion(partPath) != MorphProportionMath.PartRegion.WINGS) {
                    return;
                }
                PoseStack.Pose effectivePose = (torsoScale < 0.999f && wingPivotWorld != null)
                        ? scalePoseAroundWorldPivot(partPose, wingPivotWorld, torsoScale)
                        : partPose;
                cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            });
        } catch (Throwable ignored) {
        }
    }

    private static Identifier resolveBfsExtraLimbTexture(
            Identifier mobTex,
            String cacheKey,
            ResolvedMobModel resolvedModel,
            int totalLegCount,
            float extraLimbGrowth
    ) {
        ModelPart root = resolvedModel.resetAndPose();
        if (root == null) {
            return null;
        }
        java.util.List<BfsFeatureTextureCache.WingPolygonInput> inputs = new java.util.ArrayList<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) != MorphProportionMath.PartRegion.LEGS) {
                return;
            }
            if (!(dev.biosplice.morph.ExtraLimbGrowthPlan.classifyLegPart(partPath, totalLegCount) instanceof dev.biosplice.morph.ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb superLimb)) {
                return;
            }
            MorphProportionMath.ClipDirection dir = dev.biosplice.morph.ExtraLimbGrowthPlan.pickOutwardLegDirection(
                    partPath,
                    cube.minX, cube.minY, cube.minZ,
                    cube.maxX, cube.maxY, cube.maxZ
            );
            dev.biosplice.morph.ExtraLimbGrowthPlan.PairWindow window = superLimb.window();
            for (ModelPart.Polygon poly : cube.polygons) {
                inputs.add(new BfsFeatureTextureCache.WingPolygonInput(poly, dir, window.start(), window.end()));
            }
        });
        if (inputs.isEmpty()) {
            return null;
        }
        return BfsFeatureTextureCache.getMaskedTexture(mobTex, cacheKey + "|extra_limbs", inputs, extraLimbGrowth);
    }

    private static void emitBfsExtraLimbPass(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ResolvedMobModel resolvedModel,
            int packedLight,
            float torsoScale,
            int totalLegCount
    ) {
        try {
            ModelPart root = resolvedModel.resetAndPose();
            if (root == null) {
                return;
            }
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            Vector4f torsoPivotWorld = null;
            if (torsoScale < 0.999f) {
                float[] pivotModel = computeTorsoPivotModelSpace(root);
                if (pivotModel != null) {
                    torsoPivotWorld = new Vector4f(pivotModel[0], pivotModel[1], pivotModel[2], 1.0f).mul(basePose.pose());
                }
            }
            final Vector4f legPivotWorld = torsoPivotWorld;
            root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                if (cachedRegion(partPath) != MorphProportionMath.PartRegion.LEGS) {
                    return;
                }
                if (!(dev.biosplice.morph.ExtraLimbGrowthPlan.classifyLegPart(partPath, totalLegCount) instanceof dev.biosplice.morph.ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb)) {
                    return;
                }
                PoseStack.Pose effectivePose = (torsoScale < 0.999f && legPivotWorld != null)
                        ? scalePoseAroundWorldPivot(partPose, legPivotWorld, torsoScale)
                        : partPose;
                cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            });
        } catch (Throwable ignored) {
        }
    }

    private static void emitSwappedMobPass(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ResolvedMobModel resolvedModel,
            int packedLight,
            float limbsSwap,
            float limbsAlpha,
            int totalLegCount,
            dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage extraLimbStage,
            boolean skipSupernumeraryInBasePass,
            float torsoAlpha,
            float torsoScale,
            boolean orbitingOnly,
            float orbitRodProgress,
            float torsoProgress,
            float headAlpha,
            float wingGrowth,
            float wingAlpha,
            float tailGrowth,
            float tailAlpha,
            float headAppendageGrowth,
            float headAppAlpha,
            RenderOpacity.DrawBucket pass
    ) {
        try {
            ModelPart root = resolvedModel.resetAndPose();
            if (root == null) {
                return;
            }
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            Map<String, float[]> skullByPath = collectHeadSkullBounds(root);
            Map<String, float[]> wingSegmentWindows = (wingGrowth > RenderOpacity.HIDDEN_THRESHOLD
                    && wingGrowth < 0.995f
                    && RenderOpacity.DrawBucket.classify(wingAlpha) == pass)
                    ? collectWingSegmentWindows(root)
                    : Map.of();
            Map<String, MorphProportionMath.ChainSegmentWindow> tailSegmentWindows = (tailGrowth > RenderOpacity.HIDDEN_THRESHOLD
                    && tailGrowth < 0.995f
                    && RenderOpacity.DrawBucket.classify(tailAlpha) == pass)
                    ? collectTailSegmentWindows(root)
                    : Map.of();
            OrbitingRodLayout rodLayout = (orbitingOnly
                    && orbitRodProgress > RenderOpacity.HIDDEN_THRESHOLD
                    && orbitRodProgress < 0.995f
                    && pass == RenderOpacity.DrawBucket.CUTOUT)
                    ? collectOrbitingRodLayout(root)
                    : null;
            boolean headAppendagesActive = headAppendageGrowth > RenderOpacity.HIDDEN_THRESHOLD
                    && RenderOpacity.DrawBucket.classify(headAppAlpha) == pass;
            float[] headCenterModel = headAppendagesActive ? computeHeadCenterModelSpace(root) : null;
            Map<String, MorphProportionMath.ChainSegmentWindow> headAppSegmentWindows = (headAppendagesActive && headAppendageGrowth < 0.995f)
                    ? collectHeadAppendageSegmentWindows(root, headCenterModel)
                    : Map.of();
            Matrix4f basePoseInv = ((rodLayout != null || headCenterModel != null) && Math.abs(basePose.pose().determinant()) > 1e-8f)
                    ? new Matrix4f(basePose.pose()).invert()
                    : null;
            Vector4f neckPivotWorld;
            if (headAppendagesActive && headAppendageGrowth < 0.995f) {
                float[] neckModelPivot = computeNeckPivotModelSpace(root);
                neckPivotWorld = neckModelPivot != null
                        ? new Vector4f(neckModelPivot[0], neckModelPivot[1], neckModelPivot[2], 1.0f).mul(basePose.pose())
                        : null;
            } else {
                neckPivotWorld = null;
            }
            Vector4f torsoPivotWorld;
            if (torsoScale < 0.999f) {
                float[] modelPivot = computeTorsoPivotModelSpace(root);
                if (modelPivot != null) {
                    torsoPivotWorld = new Vector4f(modelPivot[0], modelPivot[1], modelPivot[2], 1.0f).mul(basePose.pose());
                } else {
                    torsoPivotWorld = null;
                }
            } else {
                torsoPivotWorld = null;
            }
            root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                MorphProportionMath.PartRegion region = cachedRegion(partPath);
                PoseStack.Pose effectivePose = (torsoPivotWorld != null && MorphProportionMath.couplesWithTorsoScale(region))
                        ? scalePoseAroundWorldPivot(partPose, torsoPivotWorld, torsoScale)
                        : partPose;
                if (region == MorphProportionMath.PartRegion.TORSO
                        && orbitingOnly
                        && orbitRodProgress < 0.995f
                        && MorphProportionMath.isOrbitingRodPath(partPath)) {
                    if (pass != RenderOpacity.DrawBucket.CUTOUT || rodLayout == null || basePoseInv == null) {
                        return;
                    }
                    float ringNormY = rodLayout.normalizedHeightFor(partPath);
                    float rodGrowth = MorphProportionMath.orbitingRodGrowth(torsoProgress, ringNormY);
                    if (rodGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                        return;
                    }
                    float radialScale = MorphProportionMath.orbitingRodRadialScale(rodGrowth);
                    Matrix4f radialMat = new Matrix4f(basePose.pose())
                            .translate(rodLayout.axisX(), 0.0f, rodLayout.axisZ())
                            .scale(radialScale, 1.0f, radialScale)
                            .translate(-rodLayout.axisX(), 0.0f, -rodLayout.axisZ())
                            .mul(basePoseInv)
                            .mul(partPose.pose());
                    PoseStack rodPose = new PoseStack();
                    rodPose.last().pose().set(radialMat);
                    rodPose.last().normal().set(partPose.normal());
                    compileClippedCube(rodPose.last(), vc, cube, rodGrowth, MorphProportionMath.ClipDirection.POS_Y, packedLight, 0xFFFFFFFF);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.WINGS) {
                    if (wingGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(wingAlpha) != pass) {
                        return;
                    }
                    float[] window = wingSegmentWindows.get(partPath);
                    float segGrowth = window != null
                            ? MorphProportionMath.wingSegmentGrowth(wingGrowth, window[0], window[1], window[2])
                            : wingGrowth;
                    if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(wingAlpha * 255.0f)));
                    int color = (a << 24) | 0xFFFFFF;
                    MorphProportionMath.ClipDirection dir = MorphProportionMath.pickWingClipDirection(
                            partPath,
                            cube.maxX - cube.minX,
                            cube.maxY - cube.minY,
                            cube.maxZ - cube.minZ,
                            (cube.minX + cube.maxX) * 0.5f
                    );
                    compileClippedCube(effectivePose, vc, cube, segGrowth, dir, packedLight, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.TAIL) {
                    if (tailGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(tailAlpha) != pass) {
                        return;
                    }
                    MorphProportionMath.ChainSegmentWindow window = tailSegmentWindows.get(partPath);
                    float segGrowth = window != null ? window.segmentGrowth(tailGrowth) : tailGrowth;
                    if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(tailAlpha * 255.0f)));
                    int color = (a << 24) | 0xFFFFFF;
                    MorphProportionMath.ClipDirection dir = MorphProportionMath.pickTailClipDirection(
                            cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ
                    );
                    compileClippedCube(effectivePose, vc, cube, segGrowth, dir, packedLight, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
                    if (headAppendageGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(headAppAlpha) != pass) {
                        return;
                    }
                    MorphProportionMath.ChainSegmentWindow window = headAppSegmentWindows.get(partPath);
                    float segGrowth = window != null ? window.segmentGrowth(headAppendageGrowth) : headAppendageGrowth;
                    if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(headAppAlpha * 255.0f)));
                    int color = (a << 24) | 0xFFFFFF;
                    MorphProportionMath.ClipDirection dir = resolveHeadAppendageDirection(
                            basePoseInv, partPose, partPath, cube, headCenterModel
                    );
                    compileClippedCube(partPose, vc, cube, segGrowth, dir, packedLight, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.HEAD && MorphProportionMath.isNeckCollarPath(partPath)) {
                    if (headAppendageGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(headAppAlpha) != pass) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(headAppAlpha * 255.0f)));
                    int color = (a << 24) | 0xFFFFFF;
                    float collarScale = MorphProportionMath.neckCollarScale(headAppendageGrowth);
                    PoseStack.Pose collarPose = (neckPivotWorld != null && collarScale < 0.999f)
                            ? scalePoseAroundWorldPivot(effectivePose, neckPivotWorld, collarScale)
                            : effectivePose;
                    cube.compile(collarPose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.HEAD) {
                    float[] skull = skullByPath.get(partPath);
                    if (skull != null) {
                        MorphProportionMath.ClipDirection bakedDir = MorphProportionMath.detectBakedHeadAppendageDirection(
                                cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ,
                                skull[1], skull[2], skull[3], skull[4], skull[5], skull[6]
                        );
                        if (bakedDir != null) {
                            if (headAppendageGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(headAppAlpha) != pass) {
                                return;
                            }
                            int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(headAppAlpha * 255.0f)));
                            int color = (a << 24) | 0xFFFFFF;
                            compileClippedCube(partPose, vc, cube, headAppendageGrowth, bakedDir, packedLight, color);
                            return;
                        }
                    }
                }
                if (region == MorphProportionMath.PartRegion.LEGS) {
                    dev.biosplice.morph.ExtraLimbGrowthPlan.LimbSlotRole slotRole =
                            dev.biosplice.morph.ExtraLimbGrowthPlan.classifyLegPart(partPath, totalLegCount);
                    switch (slotRole) {
                        case dev.biosplice.morph.ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb superLimb -> {
                            switch (extraLimbStage) {
                                case dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.Hidden _ -> {
                                    return;
                                }
                                case dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.GrowingBfs(dev.biosplice.type.UnitInterval progress) -> {
                                    if (skipSupernumeraryInBasePass || pass != RenderOpacity.DrawBucket.CUTOUT) {
                                        return;
                                    }
                                    float localP = superLimb.window().localProgress(progress.value());
                                    if (localP <= RenderOpacity.HIDDEN_THRESHOLD) {
                                        return;
                                    }
                                    MorphProportionMath.ClipDirection dir = dev.biosplice.morph.ExtraLimbGrowthPlan.pickOutwardLegDirection(
                                            partPath, cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ
                                    );
                                    compileClippedCube(effectivePose, vc, cube, localP, dir, packedLight, 0xFFFFFFFF);
                                    return;
                                }
                                case dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.Complete _ -> {
                                    if (pass != RenderOpacity.DrawBucket.CUTOUT) {
                                        return;
                                    }
                                    cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
                                    return;
                                }
                            }
                        }
                        case dev.biosplice.morph.ExtraLimbGrowthPlan.LimbSlotRole.PrimaryLimb _ -> {
                            if (RenderOpacity.DrawBucket.classify(limbsAlpha) != pass) {
                                return;
                            }
                            int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(12, Math.min(254, Math.round(limbsAlpha * 255.0f)));
                            int color = (a << 24) | 0xFFFFFF;
                            dev.biosplice.morph.ExtraLimbGrowthPlan.PrimaryLimbReveal reveal =
                                    dev.biosplice.morph.ExtraLimbGrowthPlan.evaluatePrimaryLimbReveal(
                                            partPath, totalLegCount, limbsSwap,
                                            cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ
                                    );
                            switch (reveal) {
                                case dev.biosplice.morph.ExtraLimbGrowthPlan.PrimaryLimbReveal.NormalSwap _ ->
                                        cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
                                case dev.biosplice.morph.ExtraLimbGrowthPlan.PrimaryLimbReveal.OutwardClip(dev.biosplice.type.UnitInterval clipP, MorphProportionMath.ClipDirection dir) ->
                                        compileClippedCube(effectivePose, vc, cube, clipP.value(), dir, packedLight, color);
                            }
                            return;
                        }
                    }
                }
                float alpha = switch (region) {
                    case ARMS_WINGS, LEGS -> limbsAlpha;
                    case TORSO, OTHER -> torsoAlpha;
                    case HEAD -> headAlpha;
                    default -> 0.0f;
                };
                if (RenderOpacity.DrawBucket.classify(alpha) != pass) {
                    return;
                }
                int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(12, Math.min(254, Math.round(alpha * 255.0f)));
                int color = (a << 24) | 0xFFFFFF;
                cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
            });
        } catch (Throwable ignored) {
        }
    }

    private static float[] computeTorsoPivotModelSpace(ModelPart root) {
        final MorphProportionMath.PartBounds[] coreTorsoBounds = {MorphProportionMath.PartBounds.EMPTY};
        final MorphProportionMath.PartBounds[] torsoBounds = {MorphProportionMath.PartBounds.EMPTY};
        final MorphProportionMath.PartBounds[] wholeBounds = {MorphProportionMath.PartBounds.EMPTY};
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            MorphProportionMath.PartBounds cb = transformCubeBounds(pose.pose(), cube);
            if (!cb.isValid()) {
                return;
            }
            wholeBounds[0] = wholeBounds[0].union(cb);
            MorphProportionMath.PartRegion region = cachedRegion(partPath);
            if (region == MorphProportionMath.PartRegion.TORSO || region == MorphProportionMath.PartRegion.OTHER) {
                torsoBounds[0] = torsoBounds[0].union(cb);
                if (MorphProportionMath.isCoreAnatomyPart(partPath, region)) {
                    coreTorsoBounds[0] = coreTorsoBounds[0].union(cb);
                }
            }
        });
        MorphProportionMath.PartBounds chosen = coreTorsoBounds[0].isValid()
                ? coreTorsoBounds[0]
                : (torsoBounds[0].isValid() ? torsoBounds[0] : wholeBounds[0]);
        if (!chosen.isValid()) {
            return null;
        }
        return new float[]{chosen.centerX(), chosen.centerY(), chosen.centerZ()};
    }

    private static float[] computeHeadCenterModelSpace(ModelPart root) {
        final MorphProportionMath.PartBounds[] headBounds = {MorphProportionMath.PartBounds.EMPTY};
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) != MorphProportionMath.PartRegion.HEAD) {
                return;
            }
            if (MorphProportionMath.isNeckCollarPath(partPath)) {
                return;
            }
            MorphProportionMath.PartBounds cb = transformCubeBounds(pose.pose(), cube);
            if (cb.isValid()) {
                headBounds[0] = headBounds[0].union(cb);
            }
        });
        if (!headBounds[0].isValid()) {
            return null;
        }
        return new float[]{headBounds[0].centerX(), headBounds[0].centerY(), headBounds[0].centerZ()};
    }

    private static float[] computeNeckPivotModelSpace(ModelPart root) {
        final MorphProportionMath.PartBounds[] neckBounds = {MorphProportionMath.PartBounds.EMPTY};
        final MorphProportionMath.PartBounds[] collarBounds = {MorphProportionMath.PartBounds.EMPTY};
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            MorphProportionMath.PartBounds cb = transformCubeBounds(pose.pose(), cube);
            if (!cb.isValid()) {
                return;
            }
            if (MorphProportionMath.isNeckCollarPath(partPath)) {
                collarBounds[0] = collarBounds[0].union(cb);
                return;
            }
            if (isNeckBonePath(partPath)) {
                neckBounds[0] = neckBounds[0].union(cb);
            }
        });
        MorphProportionMath.PartBounds chosen = neckBounds[0].isValid() ? neckBounds[0] : collarBounds[0];
        if (!chosen.isValid()) {
            return null;
        }
        return new float[]{chosen.centerX(), chosen.centerY(), chosen.centerZ()};
    }

    private static boolean isNeckBonePath(String partPath) {
        if (partPath == null || partPath.isBlank()) {
            return false;
        }
        String low = partPath.toLowerCase(java.util.Locale.ROOT);
        int start = 0;
        int len = low.length();
        while (start < len) {
            int slash = low.indexOf('/', start);
            int end = slash < 0 ? len : slash;
            if (end > start) {
                String seg = low.substring(start, end);
                if (seg.equals("neck") || seg.startsWith("neck_")) {
                    return true;
                }
            }
            if (slash < 0) {
                break;
            }
            start = slash + 1;
        }
        return false;
    }

    private static Map<String, MorphProportionMath.ChainSegmentWindow> collectHeadAppendageSegmentWindows(
            ModelPart root,
            float[] headCenterModel
    ) {
        if (headCenterModel == null) {
            return Map.of();
        }
        Map<String, float[]> partBoundsByPath = new LinkedHashMap<>();
        Map<String, float[]> chainBoundsByRoot = new HashMap<>();
        Map<String, String> chainRootByPath = new HashMap<>();
        Vector4f corner = new Vector4f();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) != MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
                return;
            }
            String chainRoot = MorphProportionMath.headAppendageChainRootPath(partPath);
            float[] xs = {cube.minX / 16.0f, cube.maxX / 16.0f};
            float[] ys = {cube.minY / 16.0f, cube.maxY / 16.0f};
            float[] zs = {cube.minZ / 16.0f, cube.maxZ / 16.0f};
            float minDist = Float.POSITIVE_INFINITY;
            float maxDist = Float.NEGATIVE_INFINITY;
            for (float x : xs) {
                for (float y : ys) {
                    for (float z : zs) {
                        corner.set(x, y, z, 1.0f);
                        pose.pose().transform(corner);
                        float dx = corner.x - headCenterModel[0];
                        float dy = corner.y - headCenterModel[1];
                        float dz = corner.z - headCenterModel[2];
                        float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (dist < minDist) {
                            minDist = dist;
                        }
                        if (dist > maxDist) {
                            maxDist = dist;
                        }
                    }
                }
            }
            if (!Float.isFinite(minDist) || !Float.isFinite(maxDist)) {
                return;
            }
            float[] partSeg = partBoundsByPath.get(partPath);
            if (partSeg == null) {
                partBoundsByPath.put(partPath, new float[]{minDist, maxDist});
            } else {
                partSeg[0] = Math.min(partSeg[0], minDist);
                partSeg[1] = Math.max(partSeg[1], maxDist);
            }
            float[] chainSeg = chainBoundsByRoot.get(chainRoot);
            if (chainSeg == null) {
                chainBoundsByRoot.put(chainRoot, new float[]{minDist, maxDist});
            } else {
                chainSeg[0] = Math.min(chainSeg[0], minDist);
                chainSeg[1] = Math.max(chainSeg[1], maxDist);
            }
            chainRootByPath.putIfAbsent(partPath, chainRoot);
        });
        Map<String, MorphProportionMath.ChainSegmentWindow> windows = new HashMap<>();
        for (var entry : partBoundsByPath.entrySet()) {
            String path = entry.getKey();
            float[] seg = entry.getValue();
            float[] chain = chainBoundsByRoot.get(chainRootByPath.get(path));
            if (chain != null) {
                windows.put(path, MorphProportionMath.ChainSegmentWindow.fromArcBounds(seg[0], seg[1], chain[0], chain[1]));
            }
        }
        return windows;
    }

    private static MorphProportionMath.ClipDirection resolveHeadAppendageDirection(
            Matrix4f basePoseInv,
            PoseStack.Pose partPose,
            String partPath,
            ModelPart.Cube cube,
            float[] headCenterModel
    ) {
        if (basePoseInv != null && headCenterModel != null) {
            Matrix4f modelMat = new Matrix4f(basePoseInv).mul(partPose.pose());
            Vector3f cubeCenter = modelMat.transformPosition(
                    (cube.minX + cube.maxX) * 0.5f / 16.0f,
                    (cube.minY + cube.maxY) * 0.5f / 16.0f,
                    (cube.minZ + cube.maxZ) * 0.5f / 16.0f,
                    new Vector3f()
            );
            Vector3f outModel = cubeCenter.sub(headCenterModel[0], headCenterModel[1], headCenterModel[2]);
            Vector3f axX = new Vector3f(modelMat.m00(), modelMat.m01(), modelMat.m02());
            Vector3f axY = new Vector3f(modelMat.m10(), modelMat.m11(), modelMat.m12());
            Vector3f axZ = new Vector3f(modelMat.m20(), modelMat.m21(), modelMat.m22());
            if (axX.lengthSquared() > 1e-8f) {
                axX.normalize();
            }
            if (axY.lengthSquared() > 1e-8f) {
                axY.normalize();
            }
            if (axZ.lengthSquared() > 1e-8f) {
                axZ.normalize();
            }
            MorphProportionMath.ClipDirection geomDir = MorphProportionMath.pickLocalOutwardDirection(
                    outModel.dot(axX),
                    outModel.dot(axY),
                    outModel.dot(axZ),
                    cube.maxX - cube.minX,
                    cube.maxY - cube.minY,
                    cube.maxZ - cube.minZ
            );
            if (geomDir != null) {
                return geomDir;
            }
        }
        return MorphProportionMath.pickHeadAppendageDirection(
                partPath,
                cube.maxX - cube.minX,
                cube.maxY - cube.minY,
                cube.maxZ - cube.minZ,
                (cube.minX + cube.maxX) * 0.5f
        );
    }

    private static PoseStack.Pose scalePoseAroundWorldPivot(PoseStack.Pose partPose, Vector4f pivotWorld, float torsoScale) {
        PoseStack scaled = new PoseStack();
        Matrix4f pivotMat = new Matrix4f()
                .translate(pivotWorld.x, pivotWorld.y, pivotWorld.z)
                .scale(torsoScale, torsoScale, torsoScale)
                .translate(-pivotWorld.x, -pivotWorld.y, -pivotWorld.z)
                .mul(partPose.pose());
        scaled.last().pose().set(pivotMat);
        scaled.last().normal().set(partPose.normal());
        return scaled.last();
    }

    public static void submitWipedPlayerLimb(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            int packedLight,
            ModelPart limbPart,
            ModelPart outerPart,
            boolean showOuter,
            float visibleFrac,
            int frontierArgb
    ) {
        submitWipedPlayerLimb(collector, poseStack, skinTex, null, packedLight, limbPart, outerPart, showOuter, visibleFrac, frontierArgb);
    }

    public static void submitWipedPlayerLimb(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            Identifier overlayTex,
            int packedLight,
            ModelPart limbPart,
            ModelPart outerPart,
            boolean showOuter,
            float visibleFrac,
            int frontierArgb
    ) {
        submitWipedPlayerPart(collector, poseStack, skinTex, overlayTex, packedLight, limbPart, outerPart, showOuter,
                visibleFrac, frontierArgb, MorphProportionMath.ClipDirection.POS_Y);
    }

    public static void submitWipedPlayerTorso(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            Identifier overlayTex,
            int packedLight,
            ModelPart bodyPart,
            ModelPart jacketPart,
            boolean showJacket,
            float visibleFrac,
            int frontierArgb
    ) {
        submitWipedPlayerPart(collector, poseStack, skinTex, overlayTex, packedLight, bodyPart, jacketPart, showJacket,
                visibleFrac, frontierArgb, MorphProportionMath.ClipDirection.POS_Y);
    }

    public static void submitWipedPlayerHead(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            Identifier overlayTex,
            int packedLight,
            ModelPart headPart,
            ModelPart hatPart,
            boolean showHat,
            float visibleFrac,
            int frontierArgb
    ) {
        submitWipedPlayerHead(collector, poseStack, skinTex, overlayTex, packedLight, headPart, hatPart, showHat,
                visibleFrac, frontierArgb, MorphProportionMath.ClipDirection.NEG_Y);
    }

    public static void submitWipedPlayerHead(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            Identifier overlayTex,
            int packedLight,
            ModelPart headPart,
            ModelPart hatPart,
            boolean showHat,
            float visibleFrac,
            int frontierArgb,
            MorphProportionMath.ClipDirection keepDir
    ) {
        submitWipedPlayerPart(collector, poseStack, skinTex, overlayTex, packedLight, headPart, hatPart, showHat,
                visibleFrac, frontierArgb, keepDir == null ? MorphProportionMath.ClipDirection.NEG_Y : keepDir);
    }

    private static void submitWipedPlayerPart(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            Identifier overlayTex,
            int packedLight,
            ModelPart corePart,
            ModelPart outerPart,
            boolean showOuter,
            float visibleFrac,
            int frontierArgb,
            MorphProportionMath.ClipDirection keepDir
    ) {
        if (skinTex == null || corePart == null || visibleFrac <= 0.01f) {
            return;
        }
        float clamped = Math.max(0.0f, Math.min(1.0f, visibleFrac));
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (basePose, vc) -> {
            try {
                emitClippedLayeredPart(basePose, vc, corePart, outerPart, showOuter, clamped, keepDir, packedLight, 0xFFFFFFFF);
            } catch (Throwable ignored) {
            }
        });
        if (overlayTex != null) {
            poseStack.pushPose();
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(overlayTex), (basePose, vc) -> {
                try {
                    PoseStack inflated = new PoseStack();
                    inflated.last().pose().set(basePose.pose());
                    inflated.last().normal().set(basePose.normal());
                    float cx = corePart.x / 16.0f;
                    float cy = corePart.y / 16.0f;
                    float cz = corePart.z / 16.0f;
                    inflated.translate(cx, cy, cz);
                    inflated.scale(1.05f, 1.05f, 1.05f);
                    inflated.translate(-cx, -cy, -cz);
                    emitClippedModelPart(inflated.last(), vc, corePart, clamped, keepDir, packedLight, 0xFFFFFFFF);
                } catch (Throwable ignored) {
                }
            });
            poseStack.popPose();
        }
        if (clamped < 0.98f && clamped > 0.03f) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(BioSpliceMorphLayer.RIG_TEX), (basePose, vc) -> {
                try {
                    PoseStack ringStack = new PoseStack();
                    ringStack.last().pose().set(basePose.pose());
                    ringStack.last().normal().set(basePose.normal());
                    corePart.translateAndRotate(ringStack);
                    float[] bounds = measureLocalCubeBounds(corePart);
                    if (bounds != null) {
                        float x0 = bounds[0] / 16.0f - 0.014f;
                        float x1 = bounds[3] / 16.0f + 0.014f;
                        float y0 = bounds[1] / 16.0f - 0.014f;
                        float y1 = bounds[4] / 16.0f + 0.014f;
                        float z0 = bounds[2] / 16.0f - 0.014f;
                        float z1 = bounds[5] / 16.0f + 0.014f;
                        int seamColor = (0xDD << 24) | (frontierArgb & 0x00FFFFFF);
                        switch (keepDir.axis()) {
                            case X -> {
                                float span = bounds[3] - bounds[0];
                                float cutX = (keepDir.fromMax()
                                        ? bounds[3] - span * clamped
                                        : bounds[0] + span * clamped) / 16.0f;
                                BioSpliceMorphLayer.drawBox(ringStack.last(), vc, cutX - 0.015f, y0, z0, cutX + 0.015f, y1, z1, seamColor);
                            }
                            case Y -> {
                                float span = bounds[4] - bounds[1];
                                float cutY = (keepDir.fromMax()
                                        ? bounds[4] - span * clamped
                                        : bounds[1] + span * clamped) / 16.0f;
                                BioSpliceMorphLayer.drawBox(ringStack.last(), vc, x0, cutY - 0.015f, z0, x1, cutY + 0.015f, z1, seamColor);
                            }
                            case Z -> {
                                float span = bounds[5] - bounds[2];
                                float cutZ = (keepDir.fromMax()
                                        ? bounds[5] - span * clamped
                                        : bounds[2] + span * clamped) / 16.0f;
                                BioSpliceMorphLayer.drawBox(ringStack.last(), vc, x0, y0, cutZ - 0.015f, x1, y1, cutZ + 0.015f, seamColor);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            });
        }
    }

    private enum BudTarget {
        LIMBS,
        TAIL,
        HEAD_APPENDAGES
    }

    public static void submitBuddingMobLimbs(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            int packedLight,
            String mobIdStr,
            boolean isBaby,
            String variant,
            float limbsProgress,
            float bodyHeight,
            float bodyBottomY
    ) {
        float budFrac = MorphProportionMath.limbBudVisibleFrac(limbsProgress);
        if (budFrac <= 0.02f) {
            return;
        }
        MorphProportionMath.TargetProportions props = getProportions(mobIdStr, isBaby, variant);
        if (!props.valid() || !props.hasSwappableLimbs()) {
            return;
        }
        submitBuddingMobRegions(collector, poseStack, packedLight, mobIdStr, isBaby, variant, props, budFrac, bodyHeight, bodyBottomY, BudTarget.LIMBS);
    }

    public static void submitBuddingMobTail(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            int packedLight,
            String mobIdStr,
            boolean isBaby,
            String variant,
            float torsoProgress,
            float bodyHeight,
            float bodyBottomY
    ) {
        float tailFrac = MorphProportionMath.tailGrowthVisibleFrac(torsoProgress);
        if (tailFrac <= 0.02f) {
            return;
        }
        MorphProportionMath.TargetProportions props = getProportions(mobIdStr, isBaby, variant);
        if (!props.valid() || !props.hasTailParts()) {
            return;
        }
        submitBuddingMobRegions(collector, poseStack, packedLight, mobIdStr, isBaby, variant, props, tailFrac, bodyHeight, bodyBottomY, BudTarget.TAIL);
    }

    public static void submitBuddingMobHeadAppendages(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            int packedLight,
            String mobIdStr,
            boolean isBaby,
            String variant,
            float headProgress,
            float bodyHeight,
            float bodyBottomY
    ) {
        float appFrac = MorphProportionMath.headAppendageGrowthVisibleFrac(headProgress);
        if (appFrac <= 0.02f) {
            return;
        }
        MorphProportionMath.TargetProportions props = getProportions(mobIdStr, isBaby, variant);
        if (!props.valid() || !props.hasHeadAppendages()) {
            return;
        }
        submitBuddingMobRegions(collector, poseStack, packedLight, mobIdStr, isBaby, variant, props, appFrac, bodyHeight, bodyBottomY, BudTarget.HEAD_APPENDAGES);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void submitBuddingMobRegions(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            int packedLight,
            String mobIdStr,
            boolean isBaby,
            String variant,
            MorphProportionMath.TargetProportions props,
            float visibleFrac,
            float bodyHeight,
            float bodyBottomY,
            BudTarget target
    ) {
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return;
        }
        Identifier mobTex = ClientMobTextureCache.resolveMobTexture(mobIdStr, isBaby, variant);
        if (mobTex == null) {
            return;
        }
        LivingEntity living = ClientMobTextureCache.getPreviewEntity(mobId, isBaby, variant);
        if (living == null) {
            return;
        }
        ResolvedMobModel resolvedModel = resolveMobModel(living);
        if (resolvedModel == null) {
            return;
        }

        float normScale = Math.max(0.35f, Math.min(3.5f, Math.max(0.35f, bodyHeight) / Math.max(0.15f, props.modelHeight())));
        float bottomY = props.modelBottomY();

        poseStack.pushPose();
        poseStack.translate(0.0f, bodyBottomY, 0.0f);
        poseStack.scale(normScale, normScale, normScale);
        poseStack.translate(0.0f, -bottomY, 0.0f);

        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(mobTex), (basePose, vc) -> {
            try {
                ModelPart root = resolvedModel.resetAndPose();
                if (root == null) {
                    return;
                }
                PoseStack visitStack = new PoseStack();
                visitStack.last().pose().set(basePose.pose());
                visitStack.last().normal().set(basePose.normal());
                Map<String, float[]> skullByPath = target == BudTarget.HEAD_APPENDAGES ? collectHeadSkullBounds(root) : Map.of();
                float[] headCenterModel = target == BudTarget.HEAD_APPENDAGES ? computeHeadCenterModelSpace(root) : null;
                Map<String, MorphProportionMath.ChainSegmentWindow> headAppSegmentWindows = (target == BudTarget.HEAD_APPENDAGES && visibleFrac < 0.995f)
                        ? collectHeadAppendageSegmentWindows(root, headCenterModel)
                        : Map.of();
                Matrix4f basePoseInv = (headCenterModel != null && Math.abs(basePose.pose().determinant()) > 1e-8f)
                        ? new Matrix4f(basePose.pose()).invert()
                        : null;
                Vector4f neckPivotWorld;
                if (target == BudTarget.HEAD_APPENDAGES && visibleFrac < 0.995f) {
                    float[] neckModelPivot = computeNeckPivotModelSpace(root);
                    neckPivotWorld = neckModelPivot != null
                            ? new Vector4f(neckModelPivot[0], neckModelPivot[1], neckModelPivot[2], 1.0f).mul(basePose.pose())
                            : null;
                } else {
                    neckPivotWorld = null;
                }
                Map<String, MorphProportionMath.ChainSegmentWindow> tailSegmentWindows = (target == BudTarget.TAIL && visibleFrac < 0.995f)
                        ? collectTailSegmentWindows(root)
                        : Map.of();
                int color = 0xFFFFFFFF;
                root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                    MorphProportionMath.PartRegion region = cachedRegion(partPath);
                    if (target == BudTarget.TAIL) {
                        if (region != MorphProportionMath.PartRegion.TAIL) {
                            return;
                        }
                        MorphProportionMath.ChainSegmentWindow window = tailSegmentWindows.get(partPath);
                        float segGrowth = window != null ? window.segmentGrowth(visibleFrac) : visibleFrac;
                        if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                            return;
                        }
                        MorphProportionMath.ClipDirection dir = MorphProportionMath.pickTailClipDirection(
                                cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ
                        );
                        compileClippedCube(partPose, vc, cube, segGrowth, dir, packedLight, color);
                        return;
                    }
                    if (target == BudTarget.HEAD_APPENDAGES) {
                        if (region == MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
                            MorphProportionMath.ChainSegmentWindow window = headAppSegmentWindows.get(partPath);
                            float segGrowth = window != null ? window.segmentGrowth(visibleFrac) : visibleFrac;
                            if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                                return;
                            }
                            MorphProportionMath.ClipDirection dir = resolveHeadAppendageDirection(
                                    basePoseInv, partPose, partPath, cube, headCenterModel
                            );
                            compileClippedCube(partPose, vc, cube, segGrowth, dir, packedLight, color);
                            return;
                        }
                        if (region == MorphProportionMath.PartRegion.HEAD && MorphProportionMath.isNeckCollarPath(partPath)) {
                            float collarScale = MorphProportionMath.neckCollarScale(visibleFrac);
                            PoseStack.Pose collarPose = (neckPivotWorld != null && collarScale < 0.999f)
                                    ? scalePoseAroundWorldPivot(partPose, neckPivotWorld, collarScale)
                                    : partPose;
                            cube.compile(collarPose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
                            return;
                        }
                        if (region == MorphProportionMath.PartRegion.HEAD) {
                            float[] skull = skullByPath.get(partPath);
                            if (skull != null) {
                                MorphProportionMath.ClipDirection bakedDir = MorphProportionMath.detectBakedHeadAppendageDirection(
                                        cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ,
                                        skull[1], skull[2], skull[3], skull[4], skull[5], skull[6]
                                );
                                if (bakedDir != null) {
                                    compileClippedCube(partPose, vc, cube, visibleFrac, bakedDir, packedLight, color);
                                }
                            }
                        }
                        return;
                    }
                    if (region != MorphProportionMath.PartRegion.ARMS_WINGS && region != MorphProportionMath.PartRegion.LEGS) {
                        return;
                    }
                    compileClippedCube(partPose, vc, cube, visibleFrac, MorphProportionMath.ClipDirection.POS_Y, packedLight, color);
                });
            } catch (Throwable ignored) {
            }
        });

        poseStack.popPose();
    }

    private static Map<String, float[]> collectHeadSkullBounds(ModelPart root) {
        Map<String, float[]> skullByPath = new HashMap<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) == MorphProportionMath.PartRegion.HEAD) {
                recordLargestCube(skullByPath, partPath, cube);
            }
        });
        return skullByPath;
    }

    private record OrbitingRodLayout(
            float axisX,
            float axisZ,
            float minRodY,
            float maxRodY,
            Map<String, MorphProportionMath.PartBounds> rodBoundsByPath
    ) {
        float normalizedHeightFor(String partPath) {
            MorphProportionMath.PartBounds seg = rodBoundsByPath.get(partPath);
            float span = maxRodY - minRodY;
            if (seg == null || !seg.isValid() || span <= 1e-4f) {
                return 0.0f;
            }
            return Math.max(0.0f, Math.min(1.0f, (seg.centerY() - minRodY) / span));
        }
    }

    private static OrbitingRodLayout collectOrbitingRodLayout(ModelPart root) {
        MorphProportionMath.PartBounds[] headBounds = {MorphProportionMath.PartBounds.EMPTY};
        MorphProportionMath.PartBounds[] allRodsBounds = {MorphProportionMath.PartBounds.EMPTY};
        Map<String, MorphProportionMath.PartBounds> rodBoundsByPath = new HashMap<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            MorphProportionMath.PartBounds cb = transformCubeBounds(pose.pose(), cube);
            if (!cb.isValid()) {
                return;
            }
            MorphProportionMath.PartRegion region = cachedRegion(partPath);
            if (region == MorphProportionMath.PartRegion.HEAD) {
                headBounds[0] = headBounds[0].union(cb);
            } else if (region == MorphProportionMath.PartRegion.TORSO && MorphProportionMath.isOrbitingRodPath(partPath)) {
                allRodsBounds[0] = allRodsBounds[0].union(cb);
                rodBoundsByPath.merge(partPath, cb, MorphProportionMath.PartBounds::union);
            }
        });
        float axisX = headBounds[0].isValid() ? headBounds[0].centerX() : (allRodsBounds[0].isValid() ? allRodsBounds[0].centerX() : 0.0f);
        float axisZ = headBounds[0].isValid() ? headBounds[0].centerZ() : (allRodsBounds[0].isValid() ? allRodsBounds[0].centerZ() : 0.0f);
        float minRodY = allRodsBounds[0].isValid() ? allRodsBounds[0].minY() : 0.0f;
        float maxRodY = allRodsBounds[0].isValid() ? allRodsBounds[0].maxY() : 0.0f;
        return new OrbitingRodLayout(axisX, axisZ, minRodY, maxRodY, rodBoundsByPath);
    }

    private static final class TailBoneAnchor {
        final Vector3f pivot;
        final float pivotArc;
        Vector3f worldDir;
        float weight;

        TailBoneAnchor(Vector3f pivot, float pivotArc, Vector3f worldDir, float weight) {
            this.pivot = pivot;
            this.pivotArc = pivotArc;
            this.worldDir = worldDir;
            this.weight = weight;
        }
    }

    private static Map<String, MorphProportionMath.ChainSegmentWindow> collectTailSegmentWindows(ModelPart root) {
        Map<String, TailBoneAnchor> boneAnchors = new HashMap<>();
        Map<String, float[]> partBoundsByPath = new LinkedHashMap<>();
        Map<String, float[]> chainBoundsByRoot = new HashMap<>();
        Map<String, String> chainRootByPath = new HashMap<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) != MorphProportionMath.PartRegion.TAIL) {
                return;
            }
            String chainRoot = MorphProportionMath.tailChainRootPath(partPath);
            MorphProportionMath.ClipDirection dir = MorphProportionMath.pickTailClipDirection(
                    cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ
            );
            Vector3f bonePivot = pose.pose().transformPosition(new Vector3f(0.0f, 0.0f, 0.0f));
            Vector3f worldDir = pose.pose().transformDirection(clipDirectionUnitVector(dir));
            if (worldDir.lengthSquared() > 1e-6f) {
                worldDir.normalize();
            }
            float sx = Math.max(0.0f, cube.maxX - cube.minX);
            float sy = Math.max(0.0f, cube.maxY - cube.minY);
            float sz = Math.max(0.0f, cube.maxZ - cube.minZ);
            float vol = sx * sy * sz;
            float weight = vol > 1e-4f ? vol : (sx * sy + sy * sz + sz * sx);
            TailBoneAnchor anchor = boneAnchors.get(partPath);
            if (anchor == null) {
                TailBoneAnchor parent = findNearestTailAncestor(boneAnchors, partPath, chainRoot);
                float pivotArc = parent != null
                        ? parent.pivotArc + new Vector3f(bonePivot).sub(parent.pivot).dot(parent.worldDir)
                        : 0.0f;
                anchor = new TailBoneAnchor(bonePivot, pivotArc, worldDir, weight);
                boneAnchors.put(partPath, anchor);
            } else if (weight > anchor.weight) {
                anchor.worldDir = worldDir;
                anchor.weight = weight;
            }
            float cMin = axisMin(cube, dir.axis()) / 16.0f;
            float cMax = axisMax(cube, dir.axis()) / 16.0f;
            float cubeStart = dir.fromMax() ? (anchor.pivotArc - cMax) : (anchor.pivotArc + cMin);
            float cubeEnd = dir.fromMax() ? (anchor.pivotArc - cMin) : (anchor.pivotArc + cMax);
            float[] partSeg = partBoundsByPath.get(partPath);
            if (partSeg == null) {
                partBoundsByPath.put(partPath, new float[]{cubeStart, cubeEnd});
            } else {
                partSeg[0] = Math.min(partSeg[0], cubeStart);
                partSeg[1] = Math.max(partSeg[1], cubeEnd);
            }
            float[] chainSeg = chainBoundsByRoot.get(chainRoot);
            if (chainSeg == null) {
                chainBoundsByRoot.put(chainRoot, new float[]{cubeStart, cubeEnd});
            } else {
                chainSeg[0] = Math.min(chainSeg[0], cubeStart);
                chainSeg[1] = Math.max(chainSeg[1], cubeEnd);
            }
            chainRootByPath.putIfAbsent(partPath, chainRoot);
        });
        Map<String, MorphProportionMath.ChainSegmentWindow> windows = new HashMap<>();
        for (var entry : partBoundsByPath.entrySet()) {
            String path = entry.getKey();
            float[] seg = entry.getValue();
            float[] chain = chainBoundsByRoot.get(chainRootByPath.get(path));
            if (chain != null) {
                windows.put(path, MorphProportionMath.ChainSegmentWindow.fromArcBounds(seg[0], seg[1], chain[0], chain[1]));
            }
        }
        return windows;
    }

    private static TailBoneAnchor findNearestTailAncestor(
            Map<String, TailBoneAnchor> anchors,
            String partPath,
            String chainRoot
    ) {
        String candidate = partPath;
        while (candidate.length() > chainRoot.length()) {
            int slash = candidate.lastIndexOf('/');
            if (slash < 0) {
                break;
            }
            candidate = candidate.substring(0, slash);
            TailBoneAnchor found = anchors.get(candidate);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Vector3f clipDirectionUnitVector(MorphProportionMath.ClipDirection dir) {
        return switch (dir) {
            case POS_X -> new Vector3f(1.0f, 0.0f, 0.0f);
            case NEG_X -> new Vector3f(-1.0f, 0.0f, 0.0f);
            case POS_Y -> new Vector3f(0.0f, 1.0f, 0.0f);
            case NEG_Y -> new Vector3f(0.0f, -1.0f, 0.0f);
            case POS_Z -> new Vector3f(0.0f, 0.0f, 1.0f);
            case NEG_Z -> new Vector3f(0.0f, 0.0f, -1.0f);
        };
    }

    private static float axisMin(ModelPart.Cube cube, MorphProportionMath.ClipAxis axis) {
        return switch (axis) {
            case X -> cube.minX;
            case Y -> cube.minY;
            case Z -> cube.minZ;
        };
    }

    private static float axisMax(ModelPart.Cube cube, MorphProportionMath.ClipAxis axis) {
        return switch (axis) {
            case X -> cube.maxX;
            case Y -> cube.maxY;
            case Z -> cube.maxZ;
        };
    }

    private static Map<String, float[]> collectWingSegmentWindows(ModelPart root) {
        Map<String, Map<String, Float>> chains = new HashMap<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) != MorphProportionMath.PartRegion.WINGS) {
                return;
            }
            float spanX = Math.abs(cube.maxX - cube.minX);
            float spanY = Math.abs(cube.maxY - cube.minY);
            float spanZ = Math.abs(cube.maxZ - cube.minZ);
            MorphProportionMath.ClipDirection dir = MorphProportionMath.pickWingClipDirection(
                    partPath, spanX, spanY, spanZ, (cube.minX + cube.maxX) * 0.5f
            );
            float span = switch (dir.axis()) {
                case X -> spanX;
                case Y -> spanY;
                case Z -> spanZ;
            };
            String chainRoot = MorphProportionMath.wingChainRootPath(partPath);
            chains.computeIfAbsent(chainRoot, k -> new LinkedHashMap<>())
                    .merge(partPath, span, Math::max);
        });
        Map<String, float[]> windows = new HashMap<>();
        for (Map<String, Float> chain : chains.values()) {
            float total = 0.0f;
            for (float s : chain.values()) {
                total += s;
            }
            float offset = 0.0f;
            for (var entry : chain.entrySet()) {
                float span = entry.getValue();
                windows.put(entry.getKey(), new float[]{offset, span, total});
                offset += span;
            }
        }
        return windows;
    }

    private static void recordLargestCube(Map<String, float[]> skullByPath, String partPath, ModelPart.Cube cube) {
        float vol = Math.max(0.0f, cube.maxX - cube.minX)
                * Math.max(0.0f, cube.maxY - cube.minY)
                * Math.max(0.0f, cube.maxZ - cube.minZ);
        float[] cur = skullByPath.get(partPath);
        if (cur == null || vol > cur[0]) {
            skullByPath.put(partPath, new float[]{vol, cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ});
        }
    }

    private static void emitClippedModelPart(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ModelPart part,
            float visibleFrac,
            MorphProportionMath.ClipDirection keepDir,
            int packedLight,
            int color
    ) {
        boolean prevVis = part.visible;
        part.visible = true;
        try {
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            part.visit(visitStack, (partPose, path, idx, cube) -> {
                if (path != null && !path.isEmpty()) {
                    return;
                }
                compileClippedCube(partPose, vc, cube, visibleFrac, keepDir, packedLight, color);
            });
        } finally {
            part.visible = prevVis;
        }
    }

    private static void emitClippedLayeredPart(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ModelPart corePart,
            ModelPart outerPart,
            boolean showOuter,
            float visibleFrac,
            MorphProportionMath.ClipDirection keepDir,
            int packedLight,
            int color
    ) {
        boolean includeOuter = showOuter && outerPart != null && outerPart != corePart;
        boolean outerIsDescendant = includeOuter && isStrictDescendant(corePart, outerPart);
        if (!outerIsDescendant) {
            emitClippedModelPart(basePose, vc, corePart, visibleFrac, keepDir, packedLight, color);
            if (includeOuter) {
                emitClippedModelPart(basePose, vc, outerPart, visibleFrac, keepDir, packedLight, color);
            }
            return;
        }
        Set<ModelPart.Cube> outerCubes = collectOwnCubes(outerPart);
        boolean prevVis = corePart.visible;
        corePart.visible = true;
        try {
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            corePart.visit(visitStack, (partPose, path, idx, cube) -> {
                boolean own = path == null || path.isEmpty();
                if (own || outerCubes.contains(cube)) {
                    compileClippedCube(partPose, vc, cube, visibleFrac, keepDir, packedLight, color);
                }
            });
        } finally {
            corePart.visible = prevVis;
        }
    }

    private static boolean isStrictDescendant(ModelPart ancestor, ModelPart candidate) {
        for (ModelPart descendant : ancestor.getAllParts()) {
            if (descendant == candidate && descendant != ancestor) {
                return true;
            }
        }
        return false;
    }

    private static Set<ModelPart.Cube> collectOwnCubes(ModelPart part) {
        Set<ModelPart.Cube> cubes = Collections.newSetFromMap(new IdentityHashMap<>());
        part.visit(new PoseStack(), (pose, path, idx, cube) -> {
            if (path == null || path.isEmpty()) {
                cubes.add(cube);
            }
        });
        return cubes;
    }

    private static float[] measureLocalCubeBounds(ModelPart part) {
        boolean prevVis = part.visible;
        part.visible = true;
        float[] b = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        boolean[] found = {false};
        try {
            part.visit(new PoseStack(), (p, path, idx, cube) -> {
                if (path != null && !path.isEmpty()) {
                    return;
                }
                found[0] = true;
                if (cube.minX < b[0]) b[0] = cube.minX;
                if (cube.minY < b[1]) b[1] = cube.minY;
                if (cube.minZ < b[2]) b[2] = cube.minZ;
                if (cube.maxX > b[3]) b[3] = cube.maxX;
                if (cube.maxY > b[4]) b[4] = cube.maxY;
                if (cube.maxZ > b[5]) b[5] = cube.maxZ;
            });
        } finally {
            part.visible = prevVis;
        }
        return found[0] ? b : null;
    }

    public static void compileClippedCube(
            PoseStack.Pose pose,
            VertexConsumer vc,
            ModelPart.Cube cube,
            float visibleFrac,
            MorphProportionMath.ClipAxis axis,
            int packedLight,
            int color
    ) {
        compileClippedCube(pose, vc, cube, visibleFrac, MorphProportionMath.ClipDirection.fromPositiveAxis(axis), packedLight, color);
    }

    public static void compileClippedCube(
            PoseStack.Pose pose,
            VertexConsumer vc,
            ModelPart.Cube cube,
            float visibleFrac,
            MorphProportionMath.ClipDirection dir,
            int packedLight,
            int color
    ) {
        if (visibleFrac <= 0.005f) {
            return;
        }
        if (visibleFrac >= 0.995f) {
            cube.compile(pose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
            return;
        }
        MorphProportionMath.ClipAxis axis = dir.axis();
        boolean fromMax = dir.fromMax();
        float minAxis = axis == MorphProportionMath.ClipAxis.X ? cube.minX : (axis == MorphProportionMath.ClipAxis.Z ? cube.minZ : cube.minY);
        float maxAxis = axis == MorphProportionMath.ClipAxis.X ? cube.maxX : (axis == MorphProportionMath.ClipAxis.Z ? cube.maxZ : cube.maxY);
        float span = maxAxis - minAxis;
        if (span <= 1e-4f) {
            cube.compile(pose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
            return;
        }
        float cut = fromMax ? (maxAxis - span * visibleFrac) : (minAxis + span * visibleFrac);
        Matrix4f mat = pose.pose();
        Vector3f normalVec = new Vector3f();
        Vector4f posVec = new Vector4f();
        for (ModelPart.Polygon poly : cube.polygons) {
            ModelPart.Vertex[] verts = poly.vertices();
            if (verts == null || verts.length < 4) {
                continue;
            }
            boolean allBeyond = true;
            for (ModelPart.Vertex v : verts) {
                float coord = vertexAxisCoord(v, axis);
                if (fromMax ? (coord >= cut - 1e-4f) : (coord <= cut + 1e-4f)) {
                    allBeyond = false;
                    break;
                }
            }
            Vector3fc n = poly.normal();
            pose.transformNormal(n.x(), n.y(), n.z(), normalVec);
            for (int i = 0; i < verts.length; i++) {
                ModelPart.Vertex cur = verts[i];
                float vx = cur.x();
                float vy = cur.y();
                float vz = cur.z();
                float vu = cur.u();
                float vv = cur.v();
                float coord = vertexAxisCoord(cur, axis);
                if (allBeyond) {
                    if (axis == MorphProportionMath.ClipAxis.X) {
                        vx = cut;
                    } else if (axis == MorphProportionMath.ClipAxis.Z) {
                        vz = cut;
                    } else {
                        vy = cut;
                    }
                } else if (fromMax ? (coord < cut) : (coord > cut)) {
                    ModelPart.Vertex pair = findAxisPair(verts, i, cut, axis, fromMax);
                    if (pair != null) {
                        float pairCoord = vertexAxisCoord(pair, axis);
                        if (Math.abs(coord - pairCoord) > 1e-4f) {
                            float t = (cut - pairCoord) / (coord - pairCoord);
                            vx = pair.x() + (vx - pair.x()) * t;
                            vy = pair.y() + (vy - pair.y()) * t;
                            vz = pair.z() + (vz - pair.z()) * t;
                            vu = pair.u() + (vu - pair.u()) * t;
                            vv = pair.v() + (vv - pair.v()) * t;
                        }
                    }
                    if (axis == MorphProportionMath.ClipAxis.X) {
                        vx = cut;
                    } else if (axis == MorphProportionMath.ClipAxis.Z) {
                        vz = cut;
                    } else {
                        vy = cut;
                    }
                }
                posVec.set(vx / 16.0f, vy / 16.0f, vz / 16.0f, 1.0f).mul(mat);
                vc.addVertex(
                        posVec.x, posVec.y, posVec.z,
                        color,
                        vu, vv,
                        OverlayTexture.NO_OVERLAY,
                        packedLight,
                        normalVec.x, normalVec.y, normalVec.z
                );
            }
        }
    }

    private static float vertexAxisCoord(ModelPart.Vertex v, MorphProportionMath.ClipAxis axis) {
        return switch (axis) {
            case X -> v.x();
            case Y -> v.y();
            case Z -> v.z();
        };
    }

    private static ModelPart.Vertex findAxisPair(
            ModelPart.Vertex[] verts,
            int idx,
            float cut,
            MorphProportionMath.ClipAxis axis,
            boolean fromMax
    ) {
        ModelPart.Vertex cur = verts[idx];
        ModelPart.Vertex prev = verts[(idx + verts.length - 1) % verts.length];
        ModelPart.Vertex next = verts[(idx + 1) % verts.length];
        float curC = vertexAxisCoord(cur, axis);
        float prevC = vertexAxisCoord(prev, axis);
        float nextC = vertexAxisCoord(next, axis);
        boolean prevOk = (fromMax ? prevC >= cut - 1e-4f : prevC <= cut + 1e-4f) && Math.abs(curC - prevC) > 1e-4f;
        boolean nextOk = (fromMax ? nextC >= cut - 1e-4f : nextC <= cut + 1e-4f) && Math.abs(curC - nextC) > 1e-4f;
        if (prevOk && !nextOk) {
            return prev;
        }
        if (nextOk && !prevOk) {
            return next;
        }
        if (prevOk) {
            float dPrev = axisOrthogonalDist(cur, prev, axis);
            float dNext = axisOrthogonalDist(cur, next, axis);
            return dPrev <= dNext ? prev : next;
        }
        return null;
    }

    private static float axisOrthogonalDist(ModelPart.Vertex a, ModelPart.Vertex b, MorphProportionMath.ClipAxis axis) {
        return switch (axis) {
            case X -> Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());
            case Y -> Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z());
            case Z -> Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y());
        };
    }

    private static MorphProportionMath.PartBounds transformCubeBounds(Matrix4f mat, ModelPart.Cube cube) {
        float x0 = cube.minX / 16.0f;
        float y0 = cube.minY / 16.0f;
        float z0 = cube.minZ / 16.0f;
        float x1 = cube.maxX / 16.0f;
        float y1 = cube.maxY / 16.0f;
        float z1 = cube.maxZ / 16.0f;
        MorphProportionMath.PartBounds out = MorphProportionMath.PartBounds.EMPTY;
        Vector4f v = new Vector4f();
        float[] xs = {x0, x1};
        float[] ys = {y0, y1};
        float[] zs = {z0, z1};
        for (float x : xs) {
            for (float y : ys) {
                for (float z : zs) {
                    v.set(x, y, z, 1.0f);
                    mat.transform(v);
                    out = out.includePoint(v.x, v.y, v.z);
                }
            }
        }
        return out;
    }

    private static String topPartBucket(String partPath) {
        if (partPath == null || partPath.isEmpty()) {
            return "part";
        }
        String[] segs = partPath.split("/");
        for (int i = segs.length - 1; i >= 0; i--) {
            if (!segs[i].isBlank()) {
                return segs[i];
            }
        }
        return partPath;
    }

    private static MorphProportionMath.PartBounds pickLargestPart(Map<String, MorphProportionMath.PartBounds> parts) {
        MorphProportionMath.PartBounds best = MorphProportionMath.PartBounds.EMPTY;
        float bestVol = -1.0f;
        for (MorphProportionMath.PartBounds b : parts.values()) {
            if (!b.isValid()) {
                continue;
            }
            float vol = b.sizeX() * b.sizeY() * b.sizeZ();
            if (vol > bestVol) {
                bestVol = vol;
                best = b;
            }
        }
        return best;
    }
}
