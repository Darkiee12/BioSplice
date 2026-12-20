package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.BodySwapPlan;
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

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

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
        if ("slime".equals(path) || "magma_cube".equals(path)) {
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
        return raw.scaledToUpright(props.modelBottomY(), props.modelHeight(), babyMul);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static MorphProportionMath.TargetProportions inspectMobModel(String cacheKey, Identifier mobId, boolean isBaby, String variant) {
        LivingEntity living = ClientMobTextureCache.getPreviewEntity(mobId, isBaby, variant);
        if (living == null) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            if (!(renderer instanceof LivingEntityRenderer livingRenderer)) {
                return MorphProportionMath.TargetProportions.IDENTITY;
            }
            EntityRenderState state = dispatcher.extractEntity(living, 0.0f);
            if (!(state instanceof LivingEntityRenderState livingState)) {
                return MorphProportionMath.TargetProportions.IDENTITY;
            }
            EntityModel model = livingRenderer.getModel();
            if (model == null) {
                return MorphProportionMath.TargetProportions.IDENTITY;
            }
            model.resetPose();
            model.setupAnim(livingState);
            ModelPart root = model.root();
            if (root == null) {
                return MorphProportionMath.TargetProportions.IDENTITY;
            }

            final MorphProportionMath.PartBounds[] whole = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] head = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] skull = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] headAppendages = {MorphProportionMath.PartBounds.EMPTY};
            final MorphProportionMath.PartBounds[] torso = {MorphProportionMath.PartBounds.EMPTY};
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
                    case TORSO -> torso[0] = torso[0].union(cb);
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
            LIMB_LAYOUT_CACHE.put(cacheKey, dev.biosplice.morph.RestraintAnchorMapper.measureFromParts(armParts, legParts));
            return MorphProportionMath.computeProportions(
                    whole[0], repHead, torso[0], repArm, repLeg, tail[0], headAppendages[0], wings[0], legParts.size()
            );
        } catch (Throwable ex) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
    }

    public static Matrix4f buildModelToUprightMatrix(boolean hasSpineTilt, float spineP, boolean hasBabyScale, float babyP) {
        Matrix4f modelToUpright = new Matrix4f();
        if (hasSpineTilt || hasBabyScale) {
            modelToUpright.translate(0.0f, 1.501f, 0.0f);
            modelToUpright.scale(1.0f / 0.9375f, 1.0f / 0.9375f, 1.0f / 0.9375f);
            modelToUpright.scale(-1.0f, -1.0f, 1.0f);
            if (hasBabyScale) {
                float bScale = 1.0f - 0.50f * babyP;
                modelToUpright.scale(bScale, bScale, bScale);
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
        float babyMul = (isBaby && babyScaleProgress > 0.02f) ? Math.max(0.25f, 1.0f - 0.50f * babyScaleProgress) : 1.0f;
        float normScale = Math.max(0.35f, Math.min(4.2f, MorphProportionMath.PLAYER_HEIGHT / Math.max(0.15f, props.modelHeight()))) * babyMul;
        float ux = props.headCenterX() * normScale;
        float uy = 1.50f + (props.headCenterY() - props.modelBottomY()) * normScale;
        float uz = props.headCenterZ() * normScale;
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
            float torsoProgress
    ) {
        if (swapPlan == null) {
            return;
        }
        boolean torsoSmoothEligible = torsoProgress > 0.52f
                && !(swapPlan.torso() instanceof BodySwapPlan.RegionState.MergingIntoCore)
                && !(swapPlan.torso() instanceof BodySwapPlan.RegionState.Merged);
        if (!swapPlan.hasAnyTargetSwap() && !torsoSmoothEligible) {
            return;
        }
        float limbsSwap = swapPlan.targetLimbsSwapFactor();
        float torsoSwap = swapPlan.torso().targetSwapFactor();
        float headSwap = swapPlan.head().targetSwapFactor();
        float wingGrowth = swapPlan.wingGrowth().value();
        float tailGrowth = swapPlan.tailGrowth().value();
        float headAppendageGrowth = swapPlan.headAppendageGrowth().value();
        MorphProportionMath.TargetProportions props = getProportions(mobIdStr, isBaby, variant);
        if (!props.valid()) {
            return;
        }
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
        EntityModel model;
        LivingEntityRenderState livingState;
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            if (!(renderer instanceof LivingEntityRenderer livingRenderer)) {
                return;
            }
            EntityRenderState state = dispatcher.extractEntity(living, 0.0f);
            if (!(state instanceof LivingEntityRenderState extracted)) {
                return;
            }
            model = livingRenderer.getModel();
            if (model == null || model.root() == null) {
                return;
            }
            livingState = extracted;
        } catch (Throwable ignored) {
            return;
        }

        float babyMul = (isBaby && babyScaleProgress > 0.02f) ? Math.max(0.25f, 1.0f - 0.50f * babyScaleProgress) : 1.0f;
        float normScale = Math.max(0.35f, Math.min(4.2f, MorphProportionMath.PLAYER_HEIGHT / Math.max(0.15f, props.modelHeight()))) * babyMul;
        float bottomY = props.modelBottomY();

        float limbsAlpha = MorphProportionMath.swapVisualAlpha(limbsSwap);
        float smoothTorsoBlend = (torsoSmoothEligible && props.hasSwappableTorso())
                ? MorphProportionMath.smoothRange(torsoProgress, 0.52f, 0.92f)
                : 0.0f;
        float torsoAlpha = Math.max(MorphProportionMath.swapVisualAlpha(torsoSwap), smoothTorsoBlend);
        float torsoScale = (torsoSmoothEligible && props.hasSwappableTorso() && torsoSwap < 0.99f)
                ? (0.78f + 0.22f * MorphProportionMath.smoothRange(torsoProgress, 0.52f, 0.96f))
                : 1.0f;
        float headAlpha = MorphProportionMath.swapVisualAlpha(headSwap);
        float wingAlpha = wingGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        float tailAlpha = tailGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        float headAppAlpha = headAppendageGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        RenderOpacity.DrawBucket limbsBucket = RenderOpacity.DrawBucket.classify(limbsAlpha);
        RenderOpacity.DrawBucket torsoBucket = RenderOpacity.DrawBucket.classify(torsoAlpha);
        RenderOpacity.DrawBucket headBucket = RenderOpacity.DrawBucket.classify(headAlpha);
        RenderOpacity.DrawBucket wingBucket = RenderOpacity.DrawBucket.classify(wingAlpha);
        RenderOpacity.DrawBucket tailBucket = RenderOpacity.DrawBucket.classify(tailAlpha);
        RenderOpacity.DrawBucket headAppBucket = RenderOpacity.DrawBucket.classify(headAppAlpha);
        boolean hasCutout = limbsBucket == RenderOpacity.DrawBucket.CUTOUT
                || torsoBucket == RenderOpacity.DrawBucket.CUTOUT
                || headBucket == RenderOpacity.DrawBucket.CUTOUT
                || wingBucket == RenderOpacity.DrawBucket.CUTOUT
                || tailBucket == RenderOpacity.DrawBucket.CUTOUT
                || headAppBucket == RenderOpacity.DrawBucket.CUTOUT;
        boolean hasTranslucent = limbsBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || torsoBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || headBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || wingBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || tailBucket == RenderOpacity.DrawBucket.TRANSLUCENT
                || headAppBucket == RenderOpacity.DrawBucket.TRANSLUCENT;

        poseStack.pushPose();
        poseStack.translate(0.0f, 1.50f, 0.0f);
        poseStack.scale(normScale, normScale, normScale);
        poseStack.translate(0.0f, -bottomY, 0.0f);

        if (hasCutout) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(mobTex), (basePose, vc) ->
                    emitSwappedMobPass(basePose, vc, model, livingState, packedLight, limbsAlpha, torsoAlpha, torsoScale, headAlpha, wingGrowth, wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.CUTOUT));
        }
        if (hasTranslucent) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(mobTex), (basePose, vc) ->
                    emitSwappedMobPass(basePose, vc, model, livingState, packedLight, limbsAlpha, torsoAlpha, torsoScale, headAlpha, wingGrowth, wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.TRANSLUCENT));
        }

        poseStack.popPose();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void emitSwappedMobPass(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            EntityModel model,
            LivingEntityRenderState livingState,
            int packedLight,
            float limbsAlpha,
            float torsoAlpha,
            float torsoScale,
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
            model.resetPose();
            model.setupAnim(livingState);
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            Map<String, float[]> skullByPath = collectHeadSkullBounds(model.root());
            Map<String, float[]> wingSegmentWindows = (wingGrowth > RenderOpacity.HIDDEN_THRESHOLD
                    && wingGrowth < 0.995f
                    && RenderOpacity.DrawBucket.classify(wingAlpha) == pass)
                    ? collectWingSegmentWindows(model.root())
                    : Map.of();
            model.root().visit(visitStack, (partPose, partPath, idx, cube) -> {
                MorphProportionMath.PartRegion region = cachedRegion(partPath);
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
                    compileClippedCube(partPose, vc, cube, segGrowth, dir, packedLight, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.TAIL) {
                    if (tailGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(tailAlpha) != pass) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(tailAlpha * 255.0f)));
                    int color = (a << 24) | 0xFFFFFF;
                    MorphProportionMath.ClipDirection dir = MorphProportionMath.ClipDirection.fromPositiveAxis(
                            MorphProportionMath.pickTailClipAxis(cube.maxY - cube.minY, cube.maxZ - cube.minZ)
                    );
                    compileClippedCube(partPose, vc, cube, tailGrowth, dir, packedLight, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
                    if (headAppendageGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(headAppAlpha) != pass) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(headAppAlpha * 255.0f)));
                    int color = (a << 24) | 0xFFFFFF;
                    MorphProportionMath.ClipDirection dir = MorphProportionMath.pickHeadAppendageDirection(
                            partPath,
                            cube.maxX - cube.minX,
                            cube.maxY - cube.minY,
                            cube.maxZ - cube.minZ,
                            (cube.minX + cube.maxX) * 0.5f
                    );
                    compileClippedCube(partPose, vc, cube, headAppendageGrowth, dir, packedLight, color);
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
                if ((region == MorphProportionMath.PartRegion.TORSO || region == MorphProportionMath.PartRegion.OTHER) && torsoScale < 0.999f) {
                    float cx = (cube.minX + cube.maxX) * 0.5f / 16.0f;
                    float cy = (cube.minY + cube.maxY) * 0.5f / 16.0f;
                    float cz = (cube.minZ + cube.maxZ) * 0.5f / 16.0f;
                    PoseStack scaled = new PoseStack();
                    scaled.last().pose().set(partPose.pose());
                    scaled.last().normal().set(partPose.normal());
                    scaled.translate(cx, cy, cz);
                    scaled.scale(torsoScale, torsoScale, torsoScale);
                    scaled.translate(-cx, -cy, -cz);
                    cube.compile(scaled.last(), vc, packedLight, OverlayTexture.NO_OVERLAY, color);
                    return;
                }
                cube.compile(partPose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
            });
        } catch (Throwable ignored) {
        }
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
        if (skinTex == null || limbPart == null || visibleFrac <= 0.01f) {
            return;
        }
        float clamped = Math.max(0.0f, Math.min(1.0f, visibleFrac));
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (basePose, vc) -> {
            try {
                emitClippedModelPart(basePose, vc, limbPart, clamped, packedLight, 0xFFFFFFFF);
                if (showOuter && outerPart != null) {
                    emitClippedModelPart(basePose, vc, outerPart, clamped, packedLight, 0xFFFFFFFF);
                }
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
                    float cx = limbPart.x / 16.0f;
                    float cy = limbPart.y / 16.0f;
                    float cz = limbPart.z / 16.0f;
                    inflated.translate(cx, cy, cz);
                    inflated.scale(1.05f, 1.05f, 1.05f);
                    inflated.translate(-cx, -cy, -cz);
                    emitClippedModelPart(inflated.last(), vc, limbPart, clamped, packedLight, 0xFFFFFFFF);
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
                    limbPart.translateAndRotate(ringStack);
                    float[] bounds = measureLocalCubeBounds(limbPart);
                    if (bounds != null) {
                        float cutY = (bounds[1] + (bounds[4] - bounds[1]) * clamped) / 16.0f;
                        float x0 = bounds[0] / 16.0f - 0.014f;
                        float x1 = bounds[3] / 16.0f + 0.014f;
                        float z0 = bounds[2] / 16.0f - 0.014f;
                        float z1 = bounds[5] / 16.0f + 0.014f;
                        int seamColor = (0xDD << 24) | (frontierArgb & 0x00FFFFFF);
                        BioSpliceMorphLayer.drawBox(ringStack.last(), vc, x0, cutY - 0.015f, z0, x1, cutY + 0.015f, z1, seamColor);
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
        EntityModel model;
        LivingEntityRenderState livingState;
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            if (!(renderer instanceof LivingEntityRenderer livingRenderer)) {
                return;
            }
            EntityRenderState state = dispatcher.extractEntity(living, 0.0f);
            if (!(state instanceof LivingEntityRenderState extracted)) {
                return;
            }
            model = livingRenderer.getModel();
            if (model == null || model.root() == null) {
                return;
            }
            livingState = extracted;
        } catch (Throwable ignored) {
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
                model.resetPose();
                model.setupAnim(livingState);
                PoseStack visitStack = new PoseStack();
                visitStack.last().pose().set(basePose.pose());
                visitStack.last().normal().set(basePose.normal());
                Map<String, float[]> skullByPath = target == BudTarget.HEAD_APPENDAGES ? collectHeadSkullBounds(model.root()) : Map.of();
                int color = 0xFFFFFFFF;
                model.root().visit(visitStack, (partPose, partPath, idx, cube) -> {
                    MorphProportionMath.PartRegion region = cachedRegion(partPath);
                    if (target == BudTarget.TAIL) {
                        if (region != MorphProportionMath.PartRegion.TAIL) {
                            return;
                        }
                        MorphProportionMath.ClipDirection dir = MorphProportionMath.ClipDirection.fromPositiveAxis(
                                MorphProportionMath.pickTailClipAxis(cube.maxY - cube.minY, cube.maxZ - cube.minZ)
                        );
                        compileClippedCube(partPose, vc, cube, visibleFrac, dir, packedLight, color);
                        return;
                    }
                    if (target == BudTarget.HEAD_APPENDAGES) {
                        if (region == MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
                            MorphProportionMath.ClipDirection dir = MorphProportionMath.pickHeadAppendageDirection(
                                    partPath,
                                    cube.maxX - cube.minX,
                                    cube.maxY - cube.minY,
                                    cube.maxZ - cube.minZ,
                                    (cube.minX + cube.maxX) * 0.5f
                            );
                            compileClippedCube(partPose, vc, cube, visibleFrac, dir, packedLight, color);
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
                compileClippedCube(partPose, vc, cube, visibleFrac, MorphProportionMath.ClipAxis.Y, packedLight, color);
            });
        } finally {
            part.visible = prevVis;
        }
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
