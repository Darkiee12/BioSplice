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
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class ClientMobModelMorpher {
    private static final Map<String, MorphProportionMath.TargetProportions> PROPORTION_CACHE = new HashMap<>();
    private static final Map<String, dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout> LIMB_LAYOUT_CACHE = new HashMap<>();
    private static final Map<String, dev.biosplice.domain.rig.OrientedHeadVolume.HeadProfile> HEAD_PROFILE_CACHE = new HashMap<>();
    private static final Map<String, MorphProportionMath.PartRegion> PART_REGION_CACHE = new HashMap<>();

    private ClientMobModelMorpher() {}

    public static void reset() {
        PROPORTION_CACHE.clear();
        LIMB_LAYOUT_CACHE.clear();
        HEAD_PROFILE_CACHE.clear();
        PART_REGION_CACHE.clear();
    }

    public static dev.biosplice.domain.rig.OrientedHeadVolume.HeadProfile getHeadProfile(
            String mobIdStr,
            boolean isBaby,
            String variant
    ) {
        if (mobIdStr.isEmpty()) {
            return dev.biosplice.domain.rig.OrientedHeadVolume.HeadProfile.Neutral.INSTANCE;
        }
        getProportions(mobIdStr, isBaby, variant);
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + variant;
        return HEAD_PROFILE_CACHE.getOrDefault(
                key,
                dev.biosplice.domain.rig.OrientedHeadVolume.HeadProfile.Neutral.INSTANCE
        );
    }

    private static MorphProportionMath.PartRegion cachedRegion(String partPath) {
        return PART_REGION_CACHE.computeIfAbsent(partPath, MorphProportionMath::classifyPartPath);
    }

    private static Set<String> collectPromotedHeadPaths(ModelPart root) {
        float[] maxHeadVol = {0.0f};
        Map<String, Float> candidateMaxVol = new HashMap<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            float vol = Math.max(0.0f, cube.maxX - cube.minX)
                    * Math.max(0.0f, cube.maxY - cube.minY)
                    * Math.max(0.0f, cube.maxZ - cube.minZ);
            MorphProportionMath.PartRegion region = cachedRegion(partPath);
            if (region == MorphProportionMath.PartRegion.HEAD && !MorphProportionMath.isNeckPartPath(partPath)) {
                if (vol > maxHeadVol[0]) {
                    maxHeadVol[0] = vol;
                }
            } else if (region == MorphProportionMath.PartRegion.HEAD_APPENDAGE
                    && MorphProportionMath.isCranialAppendageCandidate(partPath)) {
                candidateMaxVol.merge(partPath, vol, Math::max);
            }
        });
        if (candidateMaxVol.isEmpty()) {
            return Set.of();
        }
        Set<String> promoted = new HashSet<>();
        for (var entry : candidateMaxVol.entrySet()) {
            if (MorphProportionMath.shouldPromoteAppendageToHead(entry.getKey(), entry.getValue(), maxHeadVol[0])) {
                promoted.add(entry.getKey());
            }
        }
        return promoted.isEmpty() ? Set.of() : promoted;
    }

    private static MorphProportionMath.PartRegion effectiveRegion(String partPath, Set<String> promotedHeadPaths) {
        if (!promotedHeadPaths.isEmpty() && promotedHeadPaths.contains(partPath)) {
            return MorphProportionMath.PartRegion.HEAD;
        }
        return cachedRegion(partPath);
    }

    public static MorphProportionMath.TargetProportions getProportions(String mobIdStr, boolean isBaby, String variant) {
        if (mobIdStr.isEmpty()) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (!(mobId instanceof Identifier) || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        if (DnaVialComponent.AVATAR_DNA_ID.equals(mobId)) {
            return dev.biosplice.client.compat.figura.ClientAvatarMorphController.activeTargetProportions();
        }
        String path = mobId.getPath();
        if (CubeMobKind.isCubeMob(path)) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + variant;
        MorphProportionMath.TargetProportions cached = PROPORTION_CACHE.get(key);
        if (cached instanceof Object) {
            return cached;
        }
        MorphProportionMath.TargetProportions measured = inspectMobModel(key, mobId, isBaby, variant);
        PROPORTION_CACHE.put(key, measured);
        return measured;
    }

    public static dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout getTargetLimbLayout(
            String mobIdStr,
            boolean isBaby,
            String variant,
            float babyScaleProgress
    ) {
        return getTargetLimbLayout(mobIdStr, isBaby, variant, babyScaleProgress, 1.0f);
    }

    public static dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout getTargetLimbLayout(
            String mobIdStr,
            boolean isBaby,
            String variant,
            float babyScaleProgress,
            float visualFitScale
    ) {
        MorphProportionMath.TargetProportions props = getProportions(mobIdStr, isBaby, variant);
        if (!props.valid()) {
            return dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.EMPTY;
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        boolean isCustomAvatar = mobId instanceof Identifier && DnaVialComponent.AVATAR_DNA_ID.equals(mobId);
        dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout raw;
        if (isCustomAvatar) {
            raw = dev.biosplice.client.compat.figura.ClientAvatarMorphController.activeTargetLimbLayout();
        } else {
            String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + variant;
            raw = LIMB_LAYOUT_CACHE.getOrDefault(
                    key,
                    dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.EMPTY
            );
        }
        if (!raw.valid()) {
            return dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.EMPTY;
        }
        if (isCustomAvatar) {
            return raw.scaledToUpright(
                    MorphProportionMath.PLAYER_FLOOR_Y,
                    MorphProportionMath.ModelNormalization.forStanding(MorphProportionMath.PLAYER_HEIGHT, 1.0f)
            );
        }
        float babyMul = (isBaby && babyScaleProgress > 0.02f) ? Math.max(0.25f, 1.0f - 0.50f * babyScaleProgress) : 1.0f;
        MorphProportionMath.ModelNormalization baseNorm = MorphProportionMath.resolveNormalization(props, babyMul);
        float safeVisualFit = Float.isFinite(visualFitScale) ? Math.max(0.25f, Math.min(2.5f, visualFitScale)) : 1.0f;
        MorphProportionMath.ModelNormalization effectiveNorm = new MorphProportionMath.ModelNormalization(
                baseNorm.referenceHeight() * safeVisualFit,
                MorphProportionMath.PLAYER_FLOOR_Y - (MorphProportionMath.PLAYER_FLOOR_Y - baseNorm.anchorBottomY()) * safeVisualFit,
                baseNorm.normScale() * safeVisualFit
        );
        return raw.scaledToUpright(props.modelBottomY(), effectiveNorm);
    }

    private sealed interface PosedRoot permits PosedRoot.Missing, PosedRoot.Ready {
        enum Missing implements PosedRoot {
            INSTANCE
        }

        record Ready(ModelPart root) implements PosedRoot {
        }

        static PosedRoot of(@Nullable ModelPart root) {
            return root instanceof ModelPart ? new Ready(root) : Missing.INSTANCE;
        }
    }

    private sealed interface BfsTexturePass permits BfsTexturePass.Skipped, BfsTexturePass.Masked {
        enum Skipped implements BfsTexturePass {
            INSTANCE
        }

        record Masked(Identifier texture) implements BfsTexturePass {
        }

        static BfsTexturePass of(BfsFeatureTextureCache.MaskedTextureLookup lookup) {
            return switch (lookup) {
                case BfsFeatureTextureCache.MaskedTextureLookup.Ready(Identifier texture) -> new Masked(texture);
                case BfsFeatureTextureCache.MaskedTextureLookup.Unavailable _ -> Skipped.INSTANCE;
            };
        }
    }

    private sealed interface ModelPoint permits ModelPoint.Absent, ModelPoint.At {
        enum Absent implements ModelPoint {
            INSTANCE
        }

        record At(float x, float y, float z) implements ModelPoint {
        }

        default WorldPivot toWorld(Matrix4f pose) {
            return switch (this) {
                case Absent _ -> WorldPivot.None.INSTANCE;
                case At(float x, float y, float z) ->
                        new WorldPivot.At(new Vector4f(x, y, z, 1.0f).mul(pose));
            };
        }
    }

    private sealed interface WorldPivot permits WorldPivot.None, WorldPivot.At {
        enum None implements WorldPivot {
            INSTANCE
        }

        record At(Vector4f position) implements WorldPivot {
        }

        default PoseStack.Pose scalePoseIfNeeded(PoseStack.Pose partPose, float scale) {
            if (scale >= 0.999f) {
                return partPose;
            }
            return switch (this) {
                case None _ -> partPose;
                case At(Vector4f pos) -> scalePoseAroundWorldPivot(partPose, pos, scale);
            };
        }
    }

    private sealed interface InversePose permits InversePose.Singular, InversePose.Ready {
        enum Singular implements InversePose {
            INSTANCE
        }

        record Ready(Matrix4f matrix) implements InversePose {
        }

        static InversePose invert(Matrix4f pose) {
            return Math.abs(pose.determinant()) > 1e-8f
                    ? new Ready(new Matrix4f(pose).invert())
                    : Singular.INSTANCE;
        }
    }

    private sealed interface OverlayLayer permits OverlayLayer.None, OverlayLayer.Texture {
        enum None implements OverlayLayer {
            INSTANCE
        }

        record Texture(Identifier texture) implements OverlayLayer {
        }

        static OverlayLayer fromLookup(DirectionalMorphSkinCache.OverlayLookup lookup) {
            return switch (lookup) {
                case DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier tex) -> new Texture(tex);
                case DirectionalMorphSkinCache.OverlayLookup.Unavailable _ -> None.INSTANCE;
            };
        }
    }

    public sealed interface OuterLayer permits OuterLayer.None, OuterLayer.Part {
        enum None implements OuterLayer {
            INSTANCE
        }

        record Part(ModelPart part) implements OuterLayer {
        }

        public static OuterLayer of(boolean showOuter, ModelPart part) {
            return showOuter ? new Part(part) : None.INSTANCE;
        }
    }

    private record HeadCubeSample(String partPath, ModelPart.Cube cube, MorphProportionMath.PartBounds bounds) {
    }

    private record SkullCubeBounds(float volume, float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
    }

    private record WingSegmentWindow(float offset, float span, float total) {
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private sealed interface ModelResolution permits ModelResolution.Unavailable, ModelResolution.Resolved {
        enum Unavailable implements ModelResolution {
            INSTANCE
        }

        sealed interface Resolved extends ModelResolution permits Resolved.Vanilla, Resolved.Cobblemon {
            record Vanilla(LivingEntityRenderer renderer, EntityModel model, LivingEntityRenderState state) implements Resolved {
            }

            record Cobblemon(CobblemonModelExtractor.PosedCobblemonModel model) implements Resolved {
            }

            default PosedRoot resetAndPose() {
                return switch (this) {
                    case Vanilla(LivingEntityRenderer r, EntityModel m, LivingEntityRenderState s) -> {
                        m.resetPose();
                        m.setupAnim(s);
                        yield PosedRoot.of(m.root());
                    }
                    case Cobblemon(CobblemonModelExtractor.PosedCobblemonModel cm) -> PosedRoot.of(cm.resetAndPose());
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
                        float entityScale = (Float.isFinite(living.getScale()) && living.getScale() > 0.05f)
                                ? living.getScale()
                                : 1.0f;
                        yield rScale * entityScale;
                    }
                    case Cobblemon _ -> Float.NaN;
                };
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ModelResolution resolveMobModel(LivingEntity living) {
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            if (renderer instanceof LivingEntityRenderer livingRenderer) {
                EntityRenderState state = dispatcher.extractEntity(living, 0.0f);
                if (!(state instanceof LivingEntityRenderState livingState)) {
                    return ModelResolution.Unavailable.INSTANCE;
                }
                EntityModel<?> resolvedRawModel = livingRenderer instanceof dev.biosplice.client.mixin.AgeableMobRendererAccessor ageable
                        ? (livingState.isBaby ? ageable.biosplice$babyModel() : ageable.biosplice$adultModel())
                        : livingRenderer.getModel();
                if (!(resolvedRawModel instanceof EntityModel model)
                        || !(model.root() instanceof ModelPart)) {
                    return ModelResolution.Unavailable.INSTANCE;
                }
                return new ModelResolution.Resolved.Vanilla(livingRenderer, model, livingState);
            }
            return CobblemonModelExtractor.extract(renderer, living)
                    .<ModelResolution>map(ModelResolution.Resolved.Cobblemon::new)
                    .orElse(ModelResolution.Unavailable.INSTANCE);
        } catch (Throwable ignored) {
            return ModelResolution.Unavailable.INSTANCE;
        }
    }

    private static MorphProportionMath.TargetProportions inspectMobModel(String cacheKey, Identifier mobId, boolean isBaby, String variant) {
        if (!(ClientMobTextureCache.getPreviewEntity(mobId, isBaby, variant) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity living))) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        try {
            if (!(resolveMobModel(living) instanceof ModelResolution.Resolved resolved)) {
                return MorphProportionMath.TargetProportions.IDENTITY;
            }
            if (!(resolved.resetAndPose() instanceof PosedRoot.Ready(ModelPart root))) {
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
            final Map<String, SkullCubeBounds> headSkullByPath = new HashMap<>();
            final java.util.List<HeadCubeSample> headCubes = new java.util.ArrayList<>();
            final java.util.List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint> headSamples = new java.util.ArrayList<>();
            final float[] dominantHeadVol = {-1.0f};
            final Matrix4f dominantHeadMat = new Matrix4f();
            final float[] dominantHeadHalf = {0.0f, 0.0f, 0.0f};
            final float[] dominantHeadCenter = {0.0f, 0.0f, 0.0f};

            Set<String> promotedHeadPaths = collectPromotedHeadPaths(root);
            PoseStack measureStack = new PoseStack();
            root.visit(measureStack, (pose, partPath, idx, cube) -> {
                MorphProportionMath.PartBounds cb = transformCubeBounds(pose.pose(), cube);
                if (!cb.isValid()) {
                    return;
                }
                whole[0] = whole[0].union(cb);
                MorphProportionMath.PartRegion region = effectiveRegion(partPath, promotedHeadPaths);
                boolean isCore = MorphProportionMath.isCoreAnatomyPart(partPath, region);
                if (isCore && region != MorphProportionMath.PartRegion.HEAD) {
                    coreWhole[0] = coreWhole[0].union(cb);
                }
                switch (region) {
                    case HEAD -> {
                        MorphProportionMath.PartBounds headBounds = transformHeadCubeBounds(pose.pose(), cube, cb);
                        head[0] = head[0].union(headBounds);
                        recordLargestCube(headSkullByPath, partPath, cube);
                        headCubes.add(new HeadCubeSample(partPath, cube, headBounds));
                        if (!MorphProportionMath.isNeckPartPath(partPath)) {
                            Matrix4f mat = pose.pose();
                            float sx = (float) Math.sqrt(mat.m00() * mat.m00() + mat.m01() * mat.m01() + mat.m02() * mat.m02());
                            float sy = (float) Math.sqrt(mat.m10() * mat.m10() + mat.m11() * mat.m11() + mat.m12() * mat.m12());
                            float sz = (float) Math.sqrt(mat.m20() * mat.m20() + mat.m21() * mat.m21() + mat.m22() * mat.m22());
                            float hx = Math.abs(cube.maxX - cube.minX) * 0.5f / 16.0f * sx;
                            float hy = Math.abs(cube.maxY - cube.minY) * 0.5f / 16.0f * sy;
                            float hz = Math.abs(cube.maxZ - cube.minZ) * 0.5f / 16.0f * sz;
                            float vol = hx * hy * hz;
                            if (vol > dominantHeadVol[0]) {
                                dominantHeadVol[0] = vol;
                                dominantHeadMat.set(mat);
                                dominantHeadHalf[0] = hx;
                                dominantHeadHalf[1] = hy;
                                dominantHeadHalf[2] = hz;
                                dominantHeadCenter[0] = cb.centerX();
                                dominantHeadCenter[1] = cb.centerY();
                                dominantHeadCenter[2] = cb.centerZ();
                            }
                            Vector4f corner = new Vector4f();
                            float[] xs = {cube.minX / 16.0f, cube.maxX / 16.0f};
                            float[] ys = {cube.minY / 16.0f, cube.maxY / 16.0f};
                            float[] zs = {cube.minZ / 16.0f, cube.maxZ / 16.0f};
                            for (float x : xs) {
                                for (float y : ys) {
                                    for (float z : zs) {
                                        corner.set(x, y, z, 1.0f);
                                        mat.transform(corner);
                                        headSamples.add(new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(
                                                corner.x, corner.y, corner.z, 0xFFFFFFFF
                                        ));
                                    }
                                }
                            }
                        }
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
            for (HeadCubeSample sample : headCubes) {
                SkullCubeBounds headSkull = headSkullByPath.get(sample.partPath());
                ModelPart.Cube c = sample.cube();
                boolean isBakedAppendage = headSkull instanceof Object && MorphProportionMath.detectBakedHeadAppendageDirection(
                        c.minX, c.minY, c.minZ, c.maxX, c.maxY, c.maxZ,
                        headSkull.minX(), headSkull.minY(), headSkull.minZ(),
                        headSkull.maxX(), headSkull.maxY(), headSkull.maxZ()
                ) instanceof MorphProportionMath.BakedAppendageMatch.Matched;
                if (isBakedAppendage) {
                    headAppendages[0] = headAppendages[0].union(sample.bounds());
                } else {
                    if (!MorphProportionMath.isNeckPartPath(sample.partPath())) {
                        skull[0] = skull[0].union(sample.bounds());
                    }
                    if (MorphProportionMath.isCoreAnatomyPart(sample.partPath(), MorphProportionMath.PartRegion.HEAD)) {
                        coreWhole[0] = coreWhole[0].union(sample.bounds());
                    }
                }
            }

            MorphProportionMath.PartBounds repHead = skull[0].isValid() ? skull[0] : head[0];
            dev.biosplice.domain.rig.OrientedHeadVolume.HeadProfile headProfile =
                    dev.biosplice.domain.rig.OrientedHeadVolume.HeadProfile.Neutral.INSTANCE;
            if (dominantHeadVol[0] > 0.0f) {
                dev.biosplice.domain.rig.OrientedHeadVolume.HeadOrientation headOrientation =
                        dev.biosplice.domain.rig.OrientedHeadVolume.HeadOrientation.fromRotationColumns(
                                dominantHeadMat.m00(), dominantHeadMat.m01(), dominantHeadMat.m02(),
                                dominantHeadMat.m10(), dominantHeadMat.m11(), dominantHeadMat.m12(),
                                dominantHeadMat.m20(), dominantHeadMat.m21(), dominantHeadMat.m22()
                        );
                if (headOrientation instanceof dev.biosplice.domain.rig.OrientedHeadVolume.HeadOrientation.Pitched) {
                    dev.biosplice.domain.rig.OrientedHeadVolume.OrientedHeadBox headBox =
                            new dev.biosplice.domain.rig.OrientedHeadVolume.OrientedHeadBox(
                                    dominantHeadCenter[0],
                                    dominantHeadCenter[1],
                                    dominantHeadCenter[2],
                                    dominantHeadHalf[0],
                                    dominantHeadHalf[1],
                                    dominantHeadHalf[2],
                                    dominantHeadMat.m30(),
                                    dominantHeadMat.m31(),
                                    dominantHeadMat.m32(),
                                    headOrientation
                            );
                    dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume headCarve =
                            dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(
                                    headBox.toAxisAlignedBounds(),
                                    headSamples,
                                    0xFFFFFFFF,
                                    dev.biosplice.domain.rig.RegionVoxelCarveGrid.DEFAULT_GRID_RES
                            );
                    headProfile = new dev.biosplice.domain.rig.OrientedHeadVolume.HeadProfile.Oriented(headBox, headCarve);
                }
            }
            HEAD_PROFILE_CACHE.put(cacheKey, headProfile);
            MorphProportionMath.PartBounds repArm = pickLargestPart(armParts);
            MorphProportionMath.PartBounds repLeg = pickLargestPart(legParts);
            dev.biosplice.morph.ArmPoseArchetype armPose = dev.biosplice.morph.ArmPoseArchetype.classify(armParts);
            LIMB_LAYOUT_CACHE.put(cacheKey, dev.biosplice.morph.RestraintAnchorMapper.measureFromParts(armParts, legParts, armPose));
            int structuralLegCount = (int) legParts.keySet().stream()
                    .filter(k -> !MorphProportionMath.isClothingOverlayPart(k))
                    .count();
            int baseLegCount = structuralLegCount > 0 ? structuralLegCount : legParts.size();
            boolean hasExplicitMiddleLeg = legParts.keySet().stream().anyMatch(dev.biosplice.morph.ExtraLimbGrowthPlan::isExplicitMiddleLeg);
            int effectiveLegCount = hasExplicitMiddleLeg ? Math.max(baseLegCount, 6) : baseLegCount;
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

    public sealed interface SpineTiltPose permits SpineTiltPose.None, SpineTiltPose.MorphQuadruped, SpineTiltPose.TraitHorizontal {
        enum None implements SpineTiltPose { INSTANCE }
        record MorphQuadruped(float progress) implements SpineTiltPose {}
        record TraitHorizontal(float progress, boolean lateralOutOfWater, float lateralWiggleDeg) implements SpineTiltPose {}
    }

    public static SpineTiltPose resolveSpineTiltPose(
            net.minecraft.world.entity.player.Player player,
            boolean hasMorphSpineTilt,
            float morphSpineP,
            float ageInTicks
    ) {
        if (hasMorphSpineTilt && morphSpineP > 0.02f) {
            return new SpineTiltPose.MorphQuadruped(morphSpineP);
        }
        if (!player.isVisuallySwimming()
                && !player.isPassenger()
                && !player.isFallFlying()
                && !player.isSleeping()
                && player.level() instanceof net.minecraft.client.multiplayer.ClientLevel level) {
            float traitSpineTilt = dev.biosplice.block.GeneSculptorBlockEntity.clientSpineTilt(level, player.getUUID());
            dev.biosplice.domain.trait.SpinePosture posture = dev.biosplice.trait.TraitAttachments.get(player).sculpt().posture();
            float effectiveTilt = traitSpineTilt >= 0.0f
                    ? traitSpineTilt
                    : (posture.isHorizontalLike() ? 1.0f : 0.0f);
            if (effectiveTilt > 0.005f) {
                boolean lateralOutOfWater = posture == dev.biosplice.domain.trait.SpinePosture.LATERAL
                        && !player.isInWater()
                        && traitSpineTilt < 0.0f;
                float wiggle = lateralOutOfWater
                        ? (float) Math.sin((player.tickCount + ageInTicks) * 0.45) * 10.0f
                        : 0.0f;
                return new SpineTiltPose.TraitHorizontal(effectiveTilt, lateralOutOfWater, wiggle);
            }
        }
        return SpineTiltPose.None.INSTANCE;
    }

    public static void applyInverseSpineTilt(PoseStack poseStack, SpineTiltPose tiltPose) {
        switch (tiltPose) {
            case SpineTiltPose.None _ -> {}
            case SpineTiltPose.MorphQuadruped(float p) -> {
                poseStack.translate(0.0, 0.58 * p, 0.0);
                ClientRenderMath.rotateXDeg(poseStack, 76.0f * p);
                poseStack.translate(0.0, -0.72 * p, 0.0);
            }
            case SpineTiltPose.TraitHorizontal(float t, boolean lateral, float wiggle) -> {
                if (lateral) {
                    ClientRenderMath.rotateZDeg(poseStack, -(90.0f + wiggle));
                    poseStack.translate(0.0, -0.18, 0.0);
                }
                poseStack.translate(0.0, 1.056 * t, 0.0);
                ClientRenderMath.rotateXDeg(poseStack, 84.0f * t);
                poseStack.translate(0.0, -0.72 * t, 0.0);
            }
        }
    }

    public static Matrix4f buildModelToUprightMatrix(boolean hasSpineTilt, float spineP, boolean hasBabyScale, float babyP) {
        float avatarScale = hasBabyScale ? (1.0f - 0.50f * babyP) : 1.0f;
        return buildModelToUprightMatrix(hasSpineTilt, spineP, avatarScale);
    }

    public static Matrix4f buildModelToUprightMatrix(boolean hasSpineTilt, float spineP, float avatarScale) {
        SpineTiltPose tiltPose = hasSpineTilt ? new SpineTiltPose.MorphQuadruped(spineP) : SpineTiltPose.None.INSTANCE;
        return buildModelToUprightMatrix(tiltPose, avatarScale);
    }

    public static Matrix4f buildModelToUprightMatrix(SpineTiltPose tiltPose, float avatarScale) {
        Matrix4f modelToUpright = new Matrix4f();
        boolean hasAvatarScale = Float.isFinite(avatarScale) && Math.abs(avatarScale - 1.0f) > 0.005f;
        boolean hasTilt = !(tiltPose instanceof SpineTiltPose.None);
        if (hasTilt || hasAvatarScale) {
            modelToUpright.translate(0.0f, 1.501f, 0.0f);
            modelToUpright.scale(1.0f / 0.9375f, 1.0f / 0.9375f, 1.0f / 0.9375f);
            modelToUpright.scale(-1.0f, -1.0f, 1.0f);
            if (hasAvatarScale) {
                float safeScale = Math.max(0.20f, Math.min(2.50f, avatarScale));
                modelToUpright.scale(safeScale, safeScale, safeScale);
            }
            switch (tiltPose) {
                case SpineTiltPose.None _ -> {}
                case SpineTiltPose.MorphQuadruped(float p) -> {
                    modelToUpright.translate(0.0f, 0.72f * p, 0.0f);
                    modelToUpright.rotate(Axis.XP.rotationDegrees(-76.0f * p));
                    modelToUpright.translate(0.0f, -0.58f * p, 0.0f);
                }
                case SpineTiltPose.TraitHorizontal(float t, boolean lateral, float wiggle) -> {
                    modelToUpright.translate(0.0f, 0.72f * t, 0.0f);
                    modelToUpright.rotate(Axis.XP.rotationDegrees(-84.0f * t));
                    modelToUpright.translate(0.0f, -1.056f * t, 0.0f);
                    if (lateral) {
                        modelToUpright.translate(0.0f, 0.18f, 0.0f);
                        modelToUpright.rotate(Axis.ZP.rotationDegrees(90.0f + wiggle));
                    }
                }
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
        if (!(mobId instanceof Identifier) || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return;
        }
        if (!(ClientMobTextureCache.resolveMobTexture(mobIdStr, isBaby, variant) instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier mobTex))) {
            return;
        }
        if (!(ClientMobTextureCache.getPreviewEntity(mobId, isBaby, variant) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity living))) {
            return;
        }
        if (!(resolveMobModel(living) instanceof ModelResolution.Resolved resolvedModel)) {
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
                : ((!orbitingOnly && swapPlan.isFusedBody() && torsoSwap > RenderOpacity.HIDDEN_THRESHOLD && torsoSwap < 0.99f)
                        ? (0.90f + 0.10f * torsoSwap)
                        : 1.0f);
        float headAlpha = MorphProportionMath.swapVisualAlpha(headSwap);
        float wingAlpha = wingGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        float tailAlpha = tailGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        float headAppAlpha = headAppendageGrowth > RenderOpacity.HIDDEN_THRESHOLD ? 1.0f : 0.0f;
        int totalLegCount = props.legPartCount();
        dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage extraLimbStage = swapPlan.extraLimbGrowthStage(props.hasExtraLimbs());
        BfsTexturePass bfsWingPass = (wingGrowth > RenderOpacity.HIDDEN_THRESHOLD && wingGrowth < 0.995f)
                ? resolveBfsWingTexture(mobTex, mobIdStr + "|" + isBaby + "|" + variant, resolvedModel, wingGrowth)
                : BfsTexturePass.Skipped.INSTANCE;
        BfsTexturePass bfsExtraLimbPass = (extraLimbStage instanceof dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.GrowingBfs(dev.biosplice.type.UnitInterval extraP))
                ? resolveBfsExtraLimbTexture(mobTex, mobIdStr + "|" + isBaby + "|" + variant, resolvedModel, totalLegCount, extraP.value())
                : BfsTexturePass.Skipped.INSTANCE;
        boolean skipWingsInBasePass = bfsWingPass instanceof BfsTexturePass.Masked;
        boolean skipSupernumeraryInBasePass = bfsExtraLimbPass instanceof BfsTexturePass.Masked;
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

        java.util.List<TintedOverlayPass> overlayPasses = resolveTintedOverlayPasses(resolvedModel);

        if (hasCutout) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(mobTex), (basePose, vc) ->
                    emitSwappedMobPass(basePose, vc, resolvedModel, packedLight, limbsSwap, limbsAlpha, totalLegCount, extraLimbStage, skipSupernumeraryInBasePass, torsoAlpha, torsoScale, orbitingOnly, orbitRodProgress, torsoProgress, headAlpha, skipWingsInBasePass ? 0.0f : wingGrowth, skipWingsInBasePass ? 0.0f : wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.CUTOUT, 0xFFFFFF));
            for (TintedOverlayPass overlay : overlayPasses) {
                collector.order(overlay.order()).submitCustomGeometry(poseStack, RenderTypes.entityCutout(overlay.texture()), (basePose, vc) ->
                        emitSwappedMobPass(basePose, vc, overlay.model(), packedLight, limbsSwap, limbsAlpha, totalLegCount, extraLimbStage, skipSupernumeraryInBasePass, torsoAlpha, torsoScale, orbitingOnly, orbitRodProgress, torsoProgress, headAlpha, skipWingsInBasePass ? 0.0f : wingGrowth, skipWingsInBasePass ? 0.0f : wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.CUTOUT, overlay.tintRgb()));
            }
        }
        if (hasTranslucent) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(mobTex), (basePose, vc) ->
                    emitSwappedMobPass(basePose, vc, resolvedModel, packedLight, limbsSwap, limbsAlpha, totalLegCount, extraLimbStage, skipSupernumeraryInBasePass, torsoAlpha, torsoScale, orbitingOnly, orbitRodProgress, torsoProgress, headAlpha, skipWingsInBasePass ? 0.0f : wingGrowth, skipWingsInBasePass ? 0.0f : wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.TRANSLUCENT, 0xFFFFFF));
            for (TintedOverlayPass overlay : overlayPasses) {
                collector.order(overlay.order()).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(overlay.texture()), (basePose, vc) ->
                        emitSwappedMobPass(basePose, vc, overlay.model(), packedLight, limbsSwap, limbsAlpha, totalLegCount, extraLimbStage, skipSupernumeraryInBasePass, torsoAlpha, torsoScale, orbitingOnly, orbitRodProgress, torsoProgress, headAlpha, skipWingsInBasePass ? 0.0f : wingGrowth, skipWingsInBasePass ? 0.0f : wingAlpha, tailGrowth, tailAlpha, headAppendageGrowth, headAppAlpha, RenderOpacity.DrawBucket.TRANSLUCENT, overlay.tintRgb()));
            }
        }
        if (bfsWingPass instanceof BfsTexturePass.Masked(Identifier bfsWingTex)) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(bfsWingTex), (basePose, vc) ->
                    emitBfsWingPass(basePose, vc, resolvedModel, packedLight, torsoScale));
        }
        if (bfsExtraLimbPass instanceof BfsTexturePass.Masked(Identifier bfsExtraLimbTex)) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(bfsExtraLimbTex), (basePose, vc) ->
                    emitBfsExtraLimbPass(basePose, vc, resolvedModel, packedLight, torsoScale, totalLegCount));
        }

        poseStack.popPose();
    }

    private static BfsTexturePass resolveBfsWingTexture(
            Identifier mobTex,
            String cacheKey,
            ModelResolution.Resolved resolvedModel,
            float wingGrowth
    ) {
        if (!(resolvedModel.resetAndPose() instanceof PosedRoot.Ready(ModelPart root))) {
            return BfsTexturePass.Skipped.INSTANCE;
        }
        Map<String, WingSegmentWindow> wingSegmentWindows = collectWingSegmentWindows(root);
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
            WingSegmentWindow window = wingSegmentWindows.get(partPath);
            float winStart = 0.0f;
            float winEnd = 1.0f;
            if (window instanceof Object && window.total() > 1e-4f) {
                winStart = Math.max(0.0f, Math.min(1.0f, window.offset() / window.total()));
                winEnd = Math.max(winStart, Math.min(1.0f, window.span() / window.total()));
            }
            for (ModelPart.Polygon poly : cube.polygons) {
                inputs.add(new BfsFeatureTextureCache.WingPolygonInput(poly, dir, winStart, winEnd));
            }
        });
        if (inputs.isEmpty()) {
            return BfsTexturePass.Skipped.INSTANCE;
        }
        return BfsTexturePass.of(BfsFeatureTextureCache.getMaskedTexture(mobTex, cacheKey + "|wings", inputs, wingGrowth));
    }

    private static void emitBfsWingPass(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ModelResolution.Resolved resolvedModel,
            int packedLight,
            float torsoScale
    ) {
        try {
            if (!(resolvedModel.resetAndPose() instanceof PosedRoot.Ready(ModelPart root))) {
                return;
            }
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            WorldPivot wingPivotWorld = torsoScale < 0.999f
                    ? computeTorsoPivotModelSpace(root).toWorld(basePose.pose())
                    : WorldPivot.None.INSTANCE;
            root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                if (cachedRegion(partPath) != MorphProportionMath.PartRegion.WINGS) {
                    return;
                }
                PoseStack.Pose effectivePose = wingPivotWorld.scalePoseIfNeeded(partPose, torsoScale);
                cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            });
        } catch (Throwable ignored) {
        }
    }

    private static BfsTexturePass resolveBfsExtraLimbTexture(
            Identifier mobTex,
            String cacheKey,
            ModelResolution.Resolved resolvedModel,
            int totalLegCount,
            float extraLimbGrowth
    ) {
        if (!(resolvedModel.resetAndPose() instanceof PosedRoot.Ready(ModelPart root))) {
            return BfsTexturePass.Skipped.INSTANCE;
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
            return BfsTexturePass.Skipped.INSTANCE;
        }
        return BfsTexturePass.of(BfsFeatureTextureCache.getMaskedTexture(mobTex, cacheKey + "|extra_limbs", inputs, extraLimbGrowth));
    }

    private static void emitBfsExtraLimbPass(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ModelResolution.Resolved resolvedModel,
            int packedLight,
            float torsoScale,
            int totalLegCount
    ) {
        try {
            if (!(resolvedModel.resetAndPose() instanceof PosedRoot.Ready(ModelPart root))) {
                return;
            }
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            WorldPivot legPivotWorld = torsoScale < 0.999f
                    ? computeTorsoPivotModelSpace(root).toWorld(basePose.pose())
                    : WorldPivot.None.INSTANCE;
            root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                if (cachedRegion(partPath) != MorphProportionMath.PartRegion.LEGS) {
                    return;
                }
                if (!(dev.biosplice.morph.ExtraLimbGrowthPlan.classifyLegPart(partPath, totalLegCount) instanceof dev.biosplice.morph.ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb)) {
                    return;
                }
                PoseStack.Pose effectivePose = legPivotWorld.scalePoseIfNeeded(partPose, torsoScale);
                cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            });
        } catch (Throwable ignored) {
        }
    }

    private record TintedOverlayPass(
            ModelResolution.Resolved model,
            Identifier texture,
            int tintRgb,
            int order
    ) {
    }

    private sealed interface SheepWoolModels {
        enum Empty implements SheepWoolModels {
            INSTANCE
        }

        record Loaded(
                net.minecraft.client.model.geom.EntityModelSet modelSet,
                net.minecraft.client.model.animal.sheep.SheepFurModel adultWool,
                net.minecraft.client.model.animal.sheep.SheepFurModel babyWool,
                net.minecraft.client.model.animal.sheep.SheepFurModel undercoat
        ) implements SheepWoolModels {
        }
    }

    private static final Identifier SHEEP_WOOL_TEXTURE =
            Identifier.withDefaultNamespace("textures/entity/sheep/sheep_wool.png");
    private static final Identifier SHEEP_BABY_WOOL_TEXTURE =
            Identifier.withDefaultNamespace("textures/entity/sheep/sheep_wool_baby.png");
    private static final Identifier SHEEP_WOOL_UNDERCOAT_TEXTURE =
            Identifier.withDefaultNamespace("textures/entity/sheep/sheep_wool_undercoat.png");
    private static SheepWoolModels cachedSheepWoolModels = SheepWoolModels.Empty.INSTANCE;

    private static SheepWoolModels.Loaded resolveSheepWoolModels(net.minecraft.client.model.geom.EntityModelSet modelSet) {
        if (cachedSheepWoolModels instanceof SheepWoolModels.Loaded loaded && loaded.modelSet() == modelSet) {
            return loaded;
        }
        SheepWoolModels.Loaded built = new SheepWoolModels.Loaded(
                modelSet,
                new net.minecraft.client.model.animal.sheep.SheepFurModel(
                        modelSet.bakeLayer(net.minecraft.client.model.geom.ModelLayers.SHEEP_WOOL)
                ),
                new net.minecraft.client.model.animal.sheep.SheepFurModel(
                        modelSet.bakeLayer(net.minecraft.client.model.geom.ModelLayers.SHEEP_BABY_WOOL)
                ),
                new net.minecraft.client.model.animal.sheep.SheepFurModel(
                        modelSet.bakeLayer(net.minecraft.client.model.geom.ModelLayers.SHEEP_WOOL_UNDERCOAT)
                )
        );
        cachedSheepWoolModels = built;
        return built;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static java.util.List<TintedOverlayPass> resolveTintedOverlayPasses(ModelResolution.Resolved resolvedModel) {
        if (!(resolvedModel instanceof ModelResolution.Resolved.Vanilla vanilla)
                || !(vanilla.state() instanceof net.minecraft.client.renderer.entity.state.SheepRenderState sheepState)) {
            return java.util.List.of();
        }
        try {
            SheepWoolModels.Loaded woolModels = resolveSheepWoolModels(Minecraft.getInstance().getEntityModels());
            int woolRgb = sheepState.getWoolColor() & 0xFFFFFF;
            java.util.List<TintedOverlayPass> overlays = new java.util.ArrayList<>(2);
            if (!sheepState.isBaby && (sheepState.isJebSheep || sheepState.woolColor != net.minecraft.world.item.DyeColor.WHITE)) {
                overlays.add(new TintedOverlayPass(
                        new ModelResolution.Resolved.Vanilla(vanilla.renderer(), woolModels.undercoat(), sheepState),
                        SHEEP_WOOL_UNDERCOAT_TEXTURE,
                        woolRgb,
                        1
                ));
            }
            if (!sheepState.isSheared) {
                net.minecraft.client.model.animal.sheep.SheepFurModel woolModel =
                        sheepState.isBaby ? woolModels.babyWool() : woolModels.adultWool();
                Identifier woolTex = sheepState.isBaby ? SHEEP_BABY_WOOL_TEXTURE : SHEEP_WOOL_TEXTURE;
                overlays.add(new TintedOverlayPass(
                        new ModelResolution.Resolved.Vanilla(vanilla.renderer(), woolModel, sheepState),
                        woolTex,
                        woolRgb,
                        2
                ));
            }
            return overlays;
        } catch (Throwable ignored) {
            return java.util.List.of();
        }
    }

    private static void emitSwappedMobPass(
            PoseStack.Pose basePose,
            VertexConsumer vc,
            ModelResolution.Resolved resolvedModel,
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
            RenderOpacity.DrawBucket pass,
            int tintRgb
    ) {
        int safeTint = tintRgb & 0xFFFFFF;
        int opaqueTint = 0xFF000000 | safeTint;
        try {
            if (!(resolvedModel.resetAndPose() instanceof PosedRoot.Ready(ModelPart root))) {
                return;
            }
            PoseStack visitStack = new PoseStack();
            visitStack.last().pose().set(basePose.pose());
            visitStack.last().normal().set(basePose.normal());
            Set<String> promotedHeadPaths = collectPromotedHeadPaths(root);
            Map<String, SkullCubeBounds> skullByPath = collectHeadSkullBounds(root, promotedHeadPaths);
            Map<String, WingSegmentWindow> wingSegmentWindows = (wingGrowth > RenderOpacity.HIDDEN_THRESHOLD
                    && wingGrowth < 0.995f
                    && RenderOpacity.DrawBucket.classify(wingAlpha) == pass)
                    ? collectWingSegmentWindows(root)
                    : Map.of();
            boolean tailActive = tailGrowth > RenderOpacity.HIDDEN_THRESHOLD
                    && RenderOpacity.DrawBucket.classify(tailAlpha) == pass;
            ModelPoint torsoPivotModel = (torsoScale < 0.999f || tailActive)
                    ? computeTorsoPivotModelSpace(root)
                    : ModelPoint.Absent.INSTANCE;
            Map<String, MorphProportionMath.ChainSegmentWindow> tailSegmentWindows = (tailActive && tailGrowth < 0.995f)
                    ? collectTailSegmentWindows(root, torsoPivotModel)
                    : Map.of();
            OrbitRodState rodState = (orbitingOnly
                    && orbitRodProgress > RenderOpacity.HIDDEN_THRESHOLD
                    && orbitRodProgress < 0.995f
                    && pass == RenderOpacity.DrawBucket.CUTOUT)
                    ? new OrbitRodState.Active(collectOrbitingRodLayout(root))
                    : OrbitRodState.Inactive.INSTANCE;
            boolean headAppendagesActive = headAppendageGrowth > RenderOpacity.HIDDEN_THRESHOLD
                    && RenderOpacity.DrawBucket.classify(headAppAlpha) == pass;
            ModelPoint headCenterModel = headAppendagesActive
                    ? computeHeadCenterModelSpace(root, promotedHeadPaths)
                    : ModelPoint.Absent.INSTANCE;
            Map<String, MorphProportionMath.ChainSegmentWindow> headAppSegmentWindows = (headAppendagesActive && headAppendageGrowth < 0.995f)
                    ? collectHeadAppendageSegmentWindows(root, headCenterModel, promotedHeadPaths)
                    : Map.of();
            InversePose basePoseInv = (rodState instanceof OrbitRodState.Active
                    || headCenterModel instanceof ModelPoint.At
                    || (tailActive && torsoPivotModel instanceof ModelPoint.At))
                    ? InversePose.invert(basePose.pose())
                    : InversePose.Singular.INSTANCE;
            WorldPivot neckPivotWorld = (headAppendagesActive && headAppendageGrowth < 0.995f)
                    ? computeNeckPivotModelSpace(root).toWorld(basePose.pose())
                    : WorldPivot.None.INSTANCE;
            WorldPivot torsoPivotWorld = torsoScale < 0.999f
                    ? torsoPivotModel.toWorld(basePose.pose())
                    : WorldPivot.None.INSTANCE;
            WorldPivot headPivotWorld = (headAlpha > RenderOpacity.HIDDEN_THRESHOLD && headAlpha < 0.99f)
                    ? computeHeadCenterModelSpace(root, promotedHeadPaths).toWorld(basePose.pose())
                    : WorldPivot.None.INSTANCE;
            root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                MorphProportionMath.PartRegion region = effectiveRegion(partPath, promotedHeadPaths);
                PoseStack.Pose effectivePose = MorphProportionMath.couplesWithTorsoScale(region)
                        ? torsoPivotWorld.scalePoseIfNeeded(partPose, torsoScale)
                        : partPose;
                if (region == MorphProportionMath.PartRegion.TORSO
                        && orbitingOnly
                        && orbitRodProgress < 0.995f
                        && MorphProportionMath.isOrbitingRodPath(partPath)) {
                    if (pass != RenderOpacity.DrawBucket.CUTOUT
                            || !(rodState instanceof OrbitRodState.Active(OrbitingRodLayout rodLayout))
                            || !(basePoseInv instanceof InversePose.Ready(Matrix4f invMat))) {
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
                            .mul(invMat)
                            .mul(partPose.pose());
                    PoseStack rodPose = new PoseStack();
                    rodPose.last().pose().set(radialMat);
                    rodPose.last().normal().set(partPose.normal());
                    compileClippedCube(rodPose.last(), vc, cube, rodGrowth, MorphProportionMath.ClipDirection.POS_Y, packedLight, opaqueTint);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.WINGS) {
                    if (wingGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(wingAlpha) != pass) {
                        return;
                    }
                    WingSegmentWindow window = wingSegmentWindows.get(partPath);
                    float segGrowth = window instanceof Object
                            ? MorphProportionMath.wingSegmentGrowth(wingGrowth, window.offset(), window.span(), window.total())
                            : wingGrowth;
                    if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(wingAlpha * 255.0f)));
                    int color = (a << 24) | safeTint;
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
                    float segGrowth = window instanceof Object ? window.segmentGrowth(tailGrowth) : tailGrowth;
                    if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(tailAlpha * 255.0f)));
                    int color = (a << 24) | safeTint;
                    MorphProportionMath.ClipDirection dir = resolveTailClipDirection(
                            basePoseInv, partPose, partPath, cube, torsoPivotModel
                    );
                    compileClippedCube(effectivePose, vc, cube, segGrowth, dir, packedLight, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
                    if (headAppendageGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(headAppAlpha) != pass) {
                        return;
                    }
                    MorphProportionMath.ChainSegmentWindow window = headAppSegmentWindows.get(partPath);
                    float segGrowth = window instanceof Object ? window.segmentGrowth(headAppendageGrowth) : headAppendageGrowth;
                    if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                        return;
                    }
                    int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(headAppAlpha * 255.0f)));
                    int color = (a << 24) | safeTint;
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
                    int color = (a << 24) | safeTint;
                    float collarScale = MorphProportionMath.neckCollarScale(headAppendageGrowth);
                    PoseStack.Pose collarPose = neckPivotWorld.scalePoseIfNeeded(effectivePose, collarScale);
                    cube.compile(collarPose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
                    return;
                }
                if (region == MorphProportionMath.PartRegion.HEAD) {
                    SkullCubeBounds skull = skullByPath.get(partPath);
                    if (skull instanceof Object && MorphProportionMath.detectBakedHeadAppendageDirection(
                            cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ,
                            skull.minX(), skull.minY(), skull.minZ(), skull.maxX(), skull.maxY(), skull.maxZ()
                    ) instanceof MorphProportionMath.BakedAppendageMatch.Matched(var bakedDir)) {
                        if (headAppendageGrowth <= RenderOpacity.HIDDEN_THRESHOLD || RenderOpacity.DrawBucket.classify(headAppAlpha) != pass) {
                            return;
                        }
                        int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(48, Math.min(254, Math.round(headAppAlpha * 255.0f)));
                        int color = (a << 24) | safeTint;
                        compileClippedCube(partPose, vc, cube, headAppendageGrowth, bakedDir, packedLight, color);
                        return;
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
                                    compileClippedCube(effectivePose, vc, cube, localP, dir, packedLight, opaqueTint);
                                    return;
                                }
                                case dev.biosplice.morph.ExtraLimbGrowthPlan.GrowthStage.Complete _ -> {
                                    if (pass != RenderOpacity.DrawBucket.CUTOUT) {
                                        return;
                                    }
                                    cube.compile(effectivePose, vc, packedLight, OverlayTexture.NO_OVERLAY, opaqueTint);
                                    return;
                                }
                            }
                        }
                        case dev.biosplice.morph.ExtraLimbGrowthPlan.LimbSlotRole.PrimaryLimb _ -> {
                            if (RenderOpacity.DrawBucket.classify(limbsAlpha) != pass) {
                                return;
                            }
                            int a = pass == RenderOpacity.DrawBucket.CUTOUT ? 255 : Math.max(12, Math.min(254, Math.round(limbsAlpha * 255.0f)));
                            int color = (a << 24) | safeTint;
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
                int color = (a << 24) | safeTint;
                PoseStack.Pose finalPose = effectivePose;
                if (region == MorphProportionMath.PartRegion.HEAD && headAlpha > RenderOpacity.HIDDEN_THRESHOLD && headAlpha < 0.99f) {
                    float headShellScale = 0.90f + 0.10f * headAlpha;
                    finalPose = headPivotWorld.scalePoseIfNeeded(effectivePose, headShellScale);
                }
                cube.compile(finalPose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
            });
        } catch (Throwable ignored) {
        }
    }

    private static ModelPoint computeTorsoPivotModelSpace(ModelPart root) {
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
            return ModelPoint.Absent.INSTANCE;
        }
        return new ModelPoint.At(chosen.centerX(), chosen.centerY(), chosen.centerZ());
    }

    private static ModelPoint computeHeadCenterModelSpace(ModelPart root, Set<String> promotedHeadPaths) {
        final MorphProportionMath.PartBounds[] headBounds = {MorphProportionMath.PartBounds.EMPTY};
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (effectiveRegion(partPath, promotedHeadPaths) != MorphProportionMath.PartRegion.HEAD) {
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
            return ModelPoint.Absent.INSTANCE;
        }
        return new ModelPoint.At(headBounds[0].centerX(), headBounds[0].centerY(), headBounds[0].centerZ());
    }

    private static ModelPoint computeNeckPivotModelSpace(ModelPart root) {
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
            return ModelPoint.Absent.INSTANCE;
        }
        return new ModelPoint.At(chosen.centerX(), chosen.centerY(), chosen.centerZ());
    }

    private static boolean isNeckBonePath(String partPath) {
        return MorphProportionMath.isNeckPartPath(partPath);
    }

    private static Map<String, MorphProportionMath.ChainSegmentWindow> collectHeadAppendageSegmentWindows(
            ModelPart root,
            ModelPoint headCenterModel,
            Set<String> promotedHeadPaths
    ) {
        if (!(headCenterModel instanceof ModelPoint.At(float hx, float hy, float hz))) {
            return Map.of();
        }
        Map<String, float[]> partBoundsByPath = new LinkedHashMap<>();
        Map<String, float[]> chainBoundsByRoot = new HashMap<>();
        Map<String, String> chainRootByPath = new HashMap<>();
        Vector4f corner = new Vector4f();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (effectiveRegion(partPath, promotedHeadPaths) != MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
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
                        float dx = corner.x - hx;
                        float dy = corner.y - hy;
                        float dz = corner.z - hz;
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
            partBoundsByPath.merge(partPath, new float[]{minDist, maxDist}, (cur, add) -> new float[]{Math.min(cur[0], add[0]), Math.max(cur[1], add[1])});
            chainBoundsByRoot.merge(chainRoot, new float[]{minDist, maxDist}, (cur, add) -> new float[]{Math.min(cur[0], add[0]), Math.max(cur[1], add[1])});
            chainRootByPath.putIfAbsent(partPath, chainRoot);
        });
        Map<String, MorphProportionMath.ChainSegmentWindow> windows = new HashMap<>();
        for (var entry : partBoundsByPath.entrySet()) {
            String path = entry.getKey();
            float[] seg = entry.getValue();
            String rootKey = chainRootByPath.get(path);
            if (rootKey instanceof String) {
                float[] chain = chainBoundsByRoot.get(rootKey);
                if (chain instanceof Object) {
                    windows.put(path, MorphProportionMath.ChainSegmentWindow.fromArcBounds(seg[0], seg[1], chain[0], chain[1]));
                }
            }
        }
        return windows;
    }

    private static MorphProportionMath.ClipDirection resolveHeadAppendageDirection(
            InversePose basePoseInv,
            PoseStack.Pose partPose,
            String partPath,
            ModelPart.Cube cube,
            ModelPoint headCenterModel
    ) {
        if (basePoseInv instanceof InversePose.Ready(Matrix4f invMat)
                && headCenterModel instanceof ModelPoint.At(float hx, float hy, float hz)) {
            Matrix4f modelMat = new Matrix4f(invMat).mul(partPose.pose());
            Vector3f cubeCenter = modelMat.transformPosition(
                    (cube.minX + cube.maxX) * 0.5f / 16.0f,
                    (cube.minY + cube.maxY) * 0.5f / 16.0f,
                    (cube.minZ + cube.maxZ) * 0.5f / 16.0f,
                    new Vector3f()
            );
            Vector3f outModel = cubeCenter.sub(hx, hy, hz);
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
            if (MorphProportionMath.pickLocalOutwardDirection(
                    outModel.dot(axX),
                    outModel.dot(axY),
                    outModel.dot(axZ),
                    cube.maxX - cube.minX,
                    cube.maxY - cube.minY,
                    cube.maxZ - cube.minZ
            ) instanceof MorphProportionMath.OutwardDirection.Resolved(MorphProportionMath.ClipDirection geomDir)) {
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

    private static MorphProportionMath.ClipDirection resolveTailClipDirection(
            InversePose basePoseInv,
            PoseStack.Pose partPose,
            String partPath,
            ModelPart.Cube cube,
            ModelPoint torsoCenterModel
    ) {
        if (basePoseInv instanceof InversePose.Ready(Matrix4f invMat)
                && torsoCenterModel instanceof ModelPoint.At(float tx, float ty, float tz)) {
            Matrix4f modelMat = new Matrix4f(invMat).mul(partPose.pose());
            Vector3f cubeCenter = modelMat.transformPosition(
                    (cube.minX + cube.maxX) * 0.5f / 16.0f,
                    (cube.minY + cube.maxY) * 0.5f / 16.0f,
                    (cube.minZ + cube.maxZ) * 0.5f / 16.0f,
                    new Vector3f()
            );
            Vector3f outModel = cubeCenter.sub(tx, ty, tz);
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
            if (MorphProportionMath.pickTorsoFeatureOutwardDirection(
                    partPath,
                    outModel.dot(axX),
                    outModel.dot(axY),
                    outModel.dot(axZ),
                    cube.maxX - cube.minX,
                    cube.maxY - cube.minY,
                    cube.maxZ - cube.minZ
            ) instanceof MorphProportionMath.OutwardDirection.Resolved(MorphProportionMath.ClipDirection geomDir)) {
                return geomDir;
            }
        }
        return MorphProportionMath.pickTailClipDirection(
                cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ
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
            DirectionalMorphSkinCache.OverlayLookup overlayLookup,
            int packedLight,
            ModelPart limbPart,
            OuterLayer outerLayer,
            float visibleFrac,
            int frontierArgb
    ) {
        submitWipedPlayerPart(collector, poseStack, skinTex, OverlayLayer.fromLookup(overlayLookup), packedLight, limbPart,
                outerLayer, visibleFrac, frontierArgb, MorphProportionMath.ClipDirection.POS_Y);
    }

    public static void submitWipedPlayerTorso(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            DirectionalMorphSkinCache.OverlayLookup overlayLookup,
            int packedLight,
            ModelPart bodyPart,
            OuterLayer outerLayer,
            float visibleFrac,
            int frontierArgb
    ) {
        submitWipedPlayerPart(collector, poseStack, skinTex, OverlayLayer.fromLookup(overlayLookup), packedLight, bodyPart,
                outerLayer, visibleFrac, frontierArgb, MorphProportionMath.ClipDirection.POS_Y);
    }

    public static void submitWipedPlayerHead(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            DirectionalMorphSkinCache.OverlayLookup overlayLookup,
            int packedLight,
            ModelPart headPart,
            OuterLayer outerLayer,
            float visibleFrac,
            int frontierArgb,
            MorphProportionMath.ClipDirection keepDir
    ) {
        submitWipedPlayerPart(collector, poseStack, skinTex, OverlayLayer.fromLookup(overlayLookup), packedLight, headPart,
                outerLayer, visibleFrac, frontierArgb, keepDir);
    }

    private static void submitWipedPlayerPart(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier skinTex,
            OverlayLayer overlayLayer,
            int packedLight,
            ModelPart corePart,
            OuterLayer outerLayer,
            float visibleFrac,
            int frontierArgb,
            MorphProportionMath.ClipDirection keepDir
    ) {
        if (visibleFrac <= 0.01f) {
            return;
        }
        float clamped = Math.max(0.0f, Math.min(1.0f, visibleFrac));
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (basePose, vc) -> {
            try {
                emitClippedLayeredPart(basePose, vc, corePart, outerLayer, clamped, keepDir, packedLight, 0xFFFFFFFF);
            } catch (Throwable ignored) {
            }
        });
        if (overlayLayer instanceof OverlayLayer.Texture(Identifier overlayTex)) {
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
                    if (measureLocalCubeBounds(corePart) instanceof LocalCubeBounds.Box bounds) {
                        float x0 = bounds.minX() / 16.0f - 0.014f;
                        float x1 = bounds.maxX() / 16.0f + 0.014f;
                        float y0 = bounds.minY() / 16.0f - 0.014f;
                        float y1 = bounds.maxY() / 16.0f + 0.014f;
                        float z0 = bounds.minZ() / 16.0f - 0.014f;
                        float z1 = bounds.maxZ() / 16.0f + 0.014f;
                        int seamColor = (0xDD << 24) | (frontierArgb & 0x00FFFFFF);
                        switch (keepDir.axis()) {
                            case X -> {
                                float span = bounds.maxX() - bounds.minX();
                                float cutX = (keepDir.fromMax()
                                        ? bounds.maxX() - span * clamped
                                        : bounds.minX() + span * clamped) / 16.0f;
                                BioSpliceMorphLayer.drawBox(ringStack.last(), vc, cutX - 0.015f, y0, z0, cutX + 0.015f, y1, z1, seamColor);
                            }
                            case Y -> {
                                float span = bounds.maxY() - bounds.minY();
                                float cutY = (keepDir.fromMax()
                                        ? bounds.maxY() - span * clamped
                                        : bounds.minY() + span * clamped) / 16.0f;
                                BioSpliceMorphLayer.drawBox(ringStack.last(), vc, x0, cutY - 0.015f, z0, x1, cutY + 0.015f, z1, seamColor);
                            }
                            case Z -> {
                                float span = bounds.maxZ() - bounds.minZ();
                                float cutZ = (keepDir.fromMax()
                                        ? bounds.maxZ() - span * clamped
                                        : bounds.minZ() + span * clamped) / 16.0f;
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
        if (!(mobId instanceof Identifier) || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return;
        }
        if (!(ClientMobTextureCache.resolveMobTexture(mobIdStr, isBaby, variant) instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier mobTex))) {
            return;
        }
        if (!(ClientMobTextureCache.getPreviewEntity(mobId, isBaby, variant) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity living))) {
            return;
        }
        if (!(resolveMobModel(living) instanceof ModelResolution.Resolved resolvedModel)) {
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
                if (!(resolvedModel.resetAndPose() instanceof PosedRoot.Ready(ModelPart root))) {
                    return;
                }
                PoseStack visitStack = new PoseStack();
                visitStack.last().pose().set(basePose.pose());
                visitStack.last().normal().set(basePose.normal());
                Set<String> promotedHeadPaths = target == BudTarget.HEAD_APPENDAGES ? collectPromotedHeadPaths(root) : Set.of();
                Map<String, SkullCubeBounds> skullByPath = target == BudTarget.HEAD_APPENDAGES ? collectHeadSkullBounds(root, promotedHeadPaths) : Map.of();
                ModelPoint headCenterModel = target == BudTarget.HEAD_APPENDAGES
                        ? computeHeadCenterModelSpace(root, promotedHeadPaths)
                        : ModelPoint.Absent.INSTANCE;
                ModelPoint torsoCenterModel = target == BudTarget.TAIL
                        ? computeTorsoPivotModelSpace(root)
                        : ModelPoint.Absent.INSTANCE;
                Map<String, MorphProportionMath.ChainSegmentWindow> headAppSegmentWindows = (target == BudTarget.HEAD_APPENDAGES && visibleFrac < 0.995f)
                        ? collectHeadAppendageSegmentWindows(root, headCenterModel, promotedHeadPaths)
                        : Map.of();
                InversePose basePoseInv = (headCenterModel instanceof ModelPoint.At || torsoCenterModel instanceof ModelPoint.At)
                        ? InversePose.invert(basePose.pose())
                        : InversePose.Singular.INSTANCE;
                WorldPivot neckPivotWorld = (target == BudTarget.HEAD_APPENDAGES && visibleFrac < 0.995f)
                        ? computeNeckPivotModelSpace(root).toWorld(basePose.pose())
                        : WorldPivot.None.INSTANCE;
                Map<String, MorphProportionMath.ChainSegmentWindow> tailSegmentWindows = (target == BudTarget.TAIL && visibleFrac < 0.995f)
                        ? collectTailSegmentWindows(root, torsoCenterModel)
                        : Map.of();
                int color = 0xFFFFFFFF;
                root.visit(visitStack, (partPose, partPath, idx, cube) -> {
                    MorphProportionMath.PartRegion region = effectiveRegion(partPath, promotedHeadPaths);
                    if (target == BudTarget.TAIL) {
                        if (region != MorphProportionMath.PartRegion.TAIL) {
                            return;
                        }
                        MorphProportionMath.ChainSegmentWindow window = tailSegmentWindows.get(partPath);
                        float segGrowth = window instanceof Object ? window.segmentGrowth(visibleFrac) : visibleFrac;
                        if (segGrowth <= RenderOpacity.HIDDEN_THRESHOLD) {
                            return;
                        }
                        MorphProportionMath.ClipDirection dir = resolveTailClipDirection(
                                basePoseInv, partPose, partPath, cube, torsoCenterModel
                        );
                        compileClippedCube(partPose, vc, cube, segGrowth, dir, packedLight, color);
                        return;
                    }
                    if (target == BudTarget.HEAD_APPENDAGES) {
                        if (region == MorphProportionMath.PartRegion.HEAD_APPENDAGE) {
                            MorphProportionMath.ChainSegmentWindow window = headAppSegmentWindows.get(partPath);
                            float segGrowth = window instanceof Object ? window.segmentGrowth(visibleFrac) : visibleFrac;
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
                            PoseStack.Pose collarPose = neckPivotWorld.scalePoseIfNeeded(partPose, collarScale);
                            cube.compile(collarPose, vc, packedLight, OverlayTexture.NO_OVERLAY, color);
                            return;
                        }
                        if (region == MorphProportionMath.PartRegion.HEAD) {
                            SkullCubeBounds skull = skullByPath.get(partPath);
                            if (skull instanceof Object && MorphProportionMath.detectBakedHeadAppendageDirection(
                                    cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ,
                                    skull.minX(), skull.minY(), skull.minZ(), skull.maxX(), skull.maxY(), skull.maxZ()
                            ) instanceof MorphProportionMath.BakedAppendageMatch.Matched(var bakedDir)) {
                                compileClippedCube(partPose, vc, cube, visibleFrac, bakedDir, packedLight, color);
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

    private static Map<String, SkullCubeBounds> collectHeadSkullBounds(ModelPart root, Set<String> promotedHeadPaths) {
        Map<String, SkullCubeBounds> skullByPath = new HashMap<>();
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (effectiveRegion(partPath, promotedHeadPaths) == MorphProportionMath.PartRegion.HEAD) {
                recordLargestCube(skullByPath, partPath, cube);
            }
        });
        return skullByPath;
    }

    private sealed interface OrbitRodState permits OrbitRodState.Inactive, OrbitRodState.Active {
        enum Inactive implements OrbitRodState {
            INSTANCE
        }

        record Active(OrbitingRodLayout layout) implements OrbitRodState {
        }
    }

    private record OrbitingRodLayout(
            float axisX,
            float axisZ,
            float minRodY,
            float maxRodY,
            Map<String, MorphProportionMath.PartBounds> rodBoundsByPath
    ) {
        float normalizedHeightFor(String partPath) {
            MorphProportionMath.PartBounds seg = rodBoundsByPath.getOrDefault(partPath, MorphProportionMath.PartBounds.EMPTY);
            float span = maxRodY - minRodY;
            if (!seg.isValid() || span <= 1e-4f) {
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

    private sealed interface TailAncestor permits TailAncestor.Root, TailAncestor.Parent {
        enum Root implements TailAncestor {
            INSTANCE
        }

        record Parent(TailBoneAnchor anchor) implements TailAncestor {
        }
    }

    private static Map<String, MorphProportionMath.ChainSegmentWindow> collectTailSegmentWindows(
            ModelPart root,
            ModelPoint torsoCenterModel
    ) {
        Map<String, TailBoneAnchor> boneAnchors = new HashMap<>();
        Map<String, float[]> partBoundsByPath = new LinkedHashMap<>();
        Map<String, float[]> chainBoundsByRoot = new HashMap<>();
        Map<String, String> chainRootByPath = new HashMap<>();
        InversePose identityInv = new InversePose.Ready(new Matrix4f());
        root.visit(new PoseStack(), (pose, partPath, idx, cube) -> {
            if (cachedRegion(partPath) != MorphProportionMath.PartRegion.TAIL) {
                return;
            }
            String chainRoot = MorphProportionMath.tailChainRootPath(partPath);
            MorphProportionMath.ClipDirection dir = resolveTailClipDirection(
                    identityInv, pose, partPath, cube, torsoCenterModel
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
            TailBoneAnchor anchor = boneAnchors.computeIfAbsent(partPath, ignored -> {
                float pivotArc = switch (findNearestTailAncestor(boneAnchors, partPath, chainRoot)) {
                    case TailAncestor.Parent(TailBoneAnchor parent) ->
                            parent.pivotArc + new Vector3f(bonePivot).sub(parent.pivot).dot(parent.worldDir);
                    case TailAncestor.Root _ -> 0.0f;
                };
                return new TailBoneAnchor(bonePivot, pivotArc, worldDir, weight);
            });
            if (weight > anchor.weight) {
                anchor.worldDir = worldDir;
                anchor.weight = weight;
            }
            float cMin = axisMin(cube, dir.axis()) / 16.0f;
            float cMax = axisMax(cube, dir.axis()) / 16.0f;
            float cubeStart = dir.fromMax() ? (anchor.pivotArc - cMax) : (anchor.pivotArc + cMin);
            float cubeEnd = dir.fromMax() ? (anchor.pivotArc - cMin) : (anchor.pivotArc + cMax);
            partBoundsByPath.merge(partPath, new float[]{cubeStart, cubeEnd}, (cur, add) -> new float[]{Math.min(cur[0], add[0]), Math.max(cur[1], add[1])});
            chainBoundsByRoot.merge(chainRoot, new float[]{cubeStart, cubeEnd}, (cur, add) -> new float[]{Math.min(cur[0], add[0]), Math.max(cur[1], add[1])});
            chainRootByPath.putIfAbsent(partPath, chainRoot);
        });
        Map<String, MorphProportionMath.ChainSegmentWindow> windows = new HashMap<>();
        for (var entry : partBoundsByPath.entrySet()) {
            String path = entry.getKey();
            float[] seg = entry.getValue();
            String rootKey = chainRootByPath.get(path);
            if (rootKey instanceof String) {
                float[] chain = chainBoundsByRoot.get(rootKey);
                if (chain instanceof Object) {
                    windows.put(path, MorphProportionMath.ChainSegmentWindow.fromArcBounds(seg[0], seg[1], chain[0], chain[1]));
                }
            }
        }
        return windows;
    }

    private static TailAncestor findNearestTailAncestor(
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
            if (found instanceof Object) {
                return new TailAncestor.Parent(found);
            }
        }
        return TailAncestor.Root.INSTANCE;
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

    private static Map<String, WingSegmentWindow> collectWingSegmentWindows(ModelPart root) {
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
        Map<String, WingSegmentWindow> windows = new HashMap<>();
        for (Map<String, Float> chain : chains.values()) {
            float total = 0.0f;
            for (float s : chain.values()) {
                total += s;
            }
            float offset = 0.0f;
            for (var entry : chain.entrySet()) {
                float span = entry.getValue();
                windows.put(entry.getKey(), new WingSegmentWindow(offset, span, total));
                offset += span;
            }
        }
        return windows;
    }

    private static void recordLargestCube(Map<String, SkullCubeBounds> skullByPath, String partPath, ModelPart.Cube cube) {
        float vol = Math.max(0.0f, cube.maxX - cube.minX)
                * Math.max(0.0f, cube.maxY - cube.minY)
                * Math.max(0.0f, cube.maxZ - cube.minZ);
        SkullCubeBounds candidate = new SkullCubeBounds(vol, cube.minX, cube.minY, cube.minZ, cube.maxX, cube.maxY, cube.maxZ);
        skullByPath.merge(partPath, candidate, (cur, next) -> next.volume() > cur.volume() ? next : cur);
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
                if (!path.isEmpty()) {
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
            OuterLayer outerLayer,
            float visibleFrac,
            MorphProportionMath.ClipDirection keepDir,
            int packedLight,
            int color
    ) {
        if (!(outerLayer instanceof OuterLayer.Part(ModelPart outerPart)) || outerPart == corePart) {
            emitClippedModelPart(basePose, vc, corePart, visibleFrac, keepDir, packedLight, color);
            return;
        }
        if (!isStrictDescendant(corePart, outerPart)) {
            emitClippedModelPart(basePose, vc, corePart, visibleFrac, keepDir, packedLight, color);
            emitClippedModelPart(basePose, vc, outerPart, visibleFrac, keepDir, packedLight, color);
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
                if (path.isEmpty() || outerCubes.contains(cube)) {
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
            if (path.isEmpty()) {
                cubes.add(cube);
            }
        });
        return cubes;
    }

    private sealed interface LocalCubeBounds permits LocalCubeBounds.Empty, LocalCubeBounds.Box {
        enum Empty implements LocalCubeBounds {
            INSTANCE
        }

        record Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) implements LocalCubeBounds {
        }
    }

    private static LocalCubeBounds measureLocalCubeBounds(ModelPart part) {
        boolean prevVis = part.visible;
        part.visible = true;
        float[] b = {Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY};
        boolean[] found = {false};
        try {
            part.visit(new PoseStack(), (p, path, idx, cube) -> {
                if (!path.isEmpty()) {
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
        return found[0] ? new LocalCubeBounds.Box(b[0], b[1], b[2], b[3], b[4], b[5]) : LocalCubeBounds.Empty.INSTANCE;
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
            if (!(verts instanceof Object) || verts.length < 4) {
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
                    if (findAxisPair(verts, i, cut, axis, fromMax) instanceof AxisVertexPair.Found(ModelPart.Vertex pair)) {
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

    private sealed interface AxisVertexPair permits AxisVertexPair.None, AxisVertexPair.Found {
        enum None implements AxisVertexPair {
            INSTANCE
        }

        record Found(ModelPart.Vertex vertex) implements AxisVertexPair {
        }
    }

    private static AxisVertexPair findAxisPair(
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
            return new AxisVertexPair.Found(prev);
        }
        if (nextOk && !prevOk) {
            return new AxisVertexPair.Found(next);
        }
        if (prevOk) {
            float dPrev = axisOrthogonalDist(cur, prev, axis);
            float dNext = axisOrthogonalDist(cur, next, axis);
            return new AxisVertexPair.Found(dPrev <= dNext ? prev : next);
        }
        return AxisVertexPair.None.INSTANCE;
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

    private static MorphProportionMath.PartBounds transformHeadCubeBounds(
            Matrix4f mat,
            ModelPart.Cube cube,
            MorphProportionMath.PartBounds aabb
    ) {
        float sx = (float) Math.sqrt(mat.m00() * mat.m00() + mat.m01() * mat.m01() + mat.m02() * mat.m02());
        float sy = (float) Math.sqrt(mat.m10() * mat.m10() + mat.m11() * mat.m11() + mat.m12() * mat.m12());
        float sz = (float) Math.sqrt(mat.m20() * mat.m20() + mat.m21() * mat.m21() + mat.m22() * mat.m22());
        if (sy <= 1.0e-5f || sz <= 1.0e-5f) {
            return aabb;
        }
        boolean pitchedHead = Math.abs(mat.m12()) > 0.25f * sy || Math.abs(mat.m21()) > 0.25f * sz;
        if (!pitchedHead) {
            return aabb;
        }
        float hx = Math.abs(cube.maxX - cube.minX) * 0.5f / 16.0f * sx;
        float hy = Math.abs(cube.maxY - cube.minY) * 0.5f / 16.0f * sy;
        float hz = Math.abs(cube.maxZ - cube.minZ) * 0.5f / 16.0f * sz;
        float cx = aabb.centerX();
        float cy = aabb.centerY();
        float cz = aabb.centerZ();
        return new MorphProportionMath.PartBounds(cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz);
    }

    private static String topPartBucket(String partPath) {
        if (partPath.isEmpty()) {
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
