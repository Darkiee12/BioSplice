package dev.biosplice.client.compat.figura;

import com.mojang.blaze3d.platform.NativeImage;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.FiguraFeatureBfsPlan;
import dev.biosplice.domain.rig.FiguraNodeRole;
import dev.biosplice.domain.rig.FiguraStagedAnimationPlan;
import dev.biosplice.domain.rig.RegionVoxelCarveGrid;
import dev.biosplice.morph.ArmPoseArchetype;
import dev.biosplice.morph.BfsPixelDiscovery;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintAnchorMapper;
import dev.biosplice.morph.TargetPaletteExtractor;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

@NullMarked
final class FiguraRigProfileExtractor {
    private static final float MIN_PART_SCALE = 0.22f;
    private static final float MAX_PART_SCALE = 3.20f;
    private static final int ALPHA_OPAQUE_THRESHOLD = 160;
    private static final int REGION_HEAD = 0;
    private static final int REGION_TORSO = 1;
    private static final int REGION_ARM = 2;
    private static final int REGION_LEG = 3;
    private static final int REGION_COUNT = 4;

    private FiguraRigProfileExtractor() {}

    record ClassifiedNode(
            Object part,
            FiguraNodeRole role,
            boolean inheritsSameCoreParent,
            FiguraStagedAnimationPlan.ChainPosition chain,
            boolean initialVisible,
            FiguraReflectionBridge.AlphaValue initialAlpha,
            FiguraReflectionBridge.Vec3d initialOffsetScale
    ) {}

    record FeatureTextureTarget(
            Object figuraTexture,
            FiguraFeatureBfsPlan.MaskState.Active plan
    ) {}

    private sealed interface CoreAncestor permits CoreAncestor.None, CoreAncestor.Of {
        enum None implements CoreAncestor { INSTANCE }

        record Of(BodyRegion region) implements CoreAncestor {}
    }

    private sealed interface TextureSlotLookup permits TextureSlotLookup.Missing, TextureSlotLookup.Found {
        enum Missing implements TextureSlotLookup { INSTANCE }

        record Found(DecodedTextureSlot slot) implements TextureSlotLookup {}
    }

    record FiguraRigProfile(
            MorphProportionMath.TargetProportions proportions,
            RestraintAnchorMapper.TargetLimbLayout limbLayout,
            FiguraStagedAnimationPlan.AvatarVisualGeometry visualGeometry,
            FiguraStagedAnimationPlan.RegionHierarchyGates hierarchyGates,
            RegionVoxelCarveGrid.AvatarCarveVolumes carveVolumes,
            PartRegionMask mappedCoreRegions,
            boolean hasBodyFeatures,
            boolean hasHeadFeatures,
            boolean declaresHudOrWorldParts,
            int nonStandardRootCount,
            int extraSpecialPartCount,
            List<ClassifiedNode> nodes,
            int[] filledSkinPixels,
            int[] palette,
            List<FeatureTextureTarget> featureTextures
    ) {}

    private static final class DraftNode {
        final Object part;
        FiguraNodeRole role;
        final CoreAncestor distinctCoreAncestor;
        final boolean inheritsSameCoreParent;
        final boolean initialVisible;
        final FiguraReflectionBridge.AlphaValue initialAlpha;
        final FiguraReflectionBridge.Vec3d initialOffsetScale;
        final Map<Integer, List<FiguraReflectionBridge.RawVertex>> vertices;
        final List<DraftNode> children = new ArrayList<>();
        FiguraStagedAnimationPlan.ChainPosition chain = FiguraStagedAnimationPlan.ChainPosition.ROOT;

        DraftNode(
                Object part,
                FiguraNodeRole role,
                CoreAncestor distinctCoreAncestor,
                boolean inheritsSameCoreParent,
                boolean initialVisible,
                FiguraReflectionBridge.AlphaValue initialAlpha,
                FiguraReflectionBridge.Vec3d initialOffsetScale,
                Map<Integer, List<FiguraReflectionBridge.RawVertex>> vertices
        ) {
            this.part = part;
            this.role = role;
            this.distinctCoreAncestor = distinctCoreAncestor;
            this.inheritsSameCoreParent = inheritsSameCoreParent;
            this.initialVisible = initialVisible;
            this.initialAlpha = initialAlpha;
            this.initialOffsetScale = initialOffsetScale;
            this.vertices = vertices;
        }
    }

    private static final class DecodedTextureSlot {
        final Object figuraTexture;
        final int width;
        final int height;
        final int[] argb;
        final boolean[] anyUsedMask;
        final boolean[] coreUsedMask;
        final boolean[][] regionMasks;
        final List<FiguraFeatureBfsPlan.FeatureUvRect> bodyFeatureRects = new ArrayList<>();
        final List<FiguraFeatureBfsPlan.FeatureUvRect> headFeatureRects = new ArrayList<>();

        DecodedTextureSlot(Object figuraTexture, int width, int height, int[] argb) {
            this.figuraTexture = figuraTexture;
            this.width = width;
            this.height = height;
            this.argb = argb;
            int total = width * height;
            this.anyUsedMask = new boolean[total];
            this.coreUsedMask = new boolean[total];
            this.regionMasks = new boolean[REGION_COUNT][total];
        }
    }

    private static final class ExtractionState {
        PartRegionMask mappedCoreRegions = PartRegionMask.EMPTY;
        boolean hasBodyFeatures = false;
        boolean hasHeadFeatures = false;
        boolean declaresHudOrWorldParts = false;
        int nonStandardRootCount = 0;
        int extraSpecialPartCount = 0;
        MorphProportionMath.PartBounds whole = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds coreWhole = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds head = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds torso = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds leftArm = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds rightArm = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds leftLeg = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds rightLeg = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds tailOrBodyFeature = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds headFeature = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.PartBounds wings = MorphProportionMath.PartBounds.EMPTY;
        final List<RegionVoxelCarveGrid.SamplePoint> leftLegSamples = new ArrayList<>();
        final List<RegionVoxelCarveGrid.SamplePoint> rightLegSamples = new ArrayList<>();
        final List<RegionVoxelCarveGrid.SamplePoint> leftArmSamples = new ArrayList<>();
        final List<RegionVoxelCarveGrid.SamplePoint> rightArmSamples = new ArrayList<>();
        final List<RegionVoxelCarveGrid.SamplePoint> torsoSamples = new ArrayList<>();
        final List<RegionVoxelCarveGrid.SamplePoint> headSamples = new ArrayList<>();
    }

    static FiguraRigProfile extract(FiguraReflectionBridge bridge, Object avatar, Object root) {
        ExtractionState state = new ExtractionState();
        List<DraftNode> allNodes = new ArrayList<>();
        DraftNode rootDraft = new DraftNode(
                root,
                FiguraNodeRole.Container.INSTANCE,
                CoreAncestor.None.INSTANCE,
                false,
                bridge.getPartVisible(root),
                bridge.getPartAlpha(root),
                bridge.getPartOffsetScale(root),
                Map.of()
        );
        FiguraReflectionBridge.PartSpatialTransform rootTransform = bridge.getPartSpatialTransform(root);
        collectTree(bridge, root, rootDraft, FiguraNodeRole.Container.INSTANCE, CoreAncestor.None.INSTANCE, "", true, rootTransform, state, allNodes);
        assignBfsFeatureChains(rootDraft, FiguraNodeRole.Container.INSTANCE);

        MorphProportionMath.PartBounds overallHint = computeOverallBoundsHint(allNodes);
        List<DecodedTextureSlot> textures = decodeTextures(bridge, avatar);
        for (DraftNode node : allNodes) {
            accumulateNodeGeometryAndUvs(node, state, textures, overallHint);
        }
        if (state.hasHeadFeatures && !state.head.isValid() && state.headFeature.isValid()) {
            state.head = state.headFeature;
            state.mappedCoreRegions = state.mappedCoreRegions.with(BodyRegion.HEAD);
        }

        MorphProportionMath.TargetProportions proportions = buildProportions(state);
        RestraintAnchorMapper.TargetLimbLayout limbLayout = buildLimbLayout(state);
        FiguraStagedAnimationPlan.AvatarVisualGeometry visualGeometry = buildVisualGeometry(state);
        FiguraStagedAnimationPlan.RegionHierarchyGates hierarchyGates = buildHierarchyGates(allNodes);
        int[] palette = extractCombinedPalette(textures);
        int fallbackColor = palette.length > 0 ? palette[0] : 0xFF7B8FA6;
        RegionVoxelCarveGrid.AvatarCarveVolumes carveVolumes = buildCarveVolumes(state, fallbackColor);
        int[] filledSkin = synthesizeRegionAwareSkin(textures, palette);
        List<FeatureTextureTarget> featureTextures = buildFeatureBfsTextures(textures);

        List<ClassifiedNode> classified = new ArrayList<>(allNodes.size());
        for (DraftNode node : allNodes) {
            classified.add(new ClassifiedNode(
                    node.part,
                    node.role,
                    node.inheritsSameCoreParent,
                    node.chain,
                    node.initialVisible,
                    node.initialAlpha,
                    node.initialOffsetScale
            ));
        }
        return new FiguraRigProfile(
                proportions,
                limbLayout,
                visualGeometry,
                hierarchyGates,
                carveVolumes,
                state.mappedCoreRegions,
                state.hasBodyFeatures,
                state.hasHeadFeatures,
                state.declaresHudOrWorldParts,
                state.nonStandardRootCount,
                state.extraSpecialPartCount,
                List.copyOf(classified),
                filledSkin,
                palette,
                List.copyOf(featureTextures)
        );
    }

    private static void collectTree(
            FiguraReflectionBridge bridge,
            Object parentPart,
            DraftNode parentDraft,
            FiguraNodeRole inheritedRole,
            CoreAncestor nearestCoreAncestor,
            String parentPath,
            boolean isRoot,
            FiguraReflectionBridge.PartSpatialTransform parentTransform,
            ExtractionState state,
            List<DraftNode> outNodes
    ) {
        for (Object child : bridge.getPartChildren(parentPart)) {
            if (bridge.isParentTypePivot(child)) {
                continue;
            }
            String parentTypeName = bridge.getPartParentTypeName(child);
            switch (bridge.getPartRole(child)) {
                case FiguraReflectionBridge.FiguraPartRole.HudOrWorld _ -> {
                    state.declaresHudOrWorldParts = true;
                    state.nonStandardRootCount++;
                    continue;
                }
                case FiguraReflectionBridge.FiguraPartRole.NonStandardRoot _ -> {
                    if (isRoot) {
                        state.nonStandardRootCount++;
                    }
                    continue;
                }
                default -> {}
            }
            String name = bridge.getPartName(child);
            String fullPath = parentPath.isEmpty() ? name : (parentPath + "/" + name);
            boolean initialVisible = bridge.getPartVisible(child);
            FiguraNodeRole role = FiguraNodeRole.classify(
                    parentTypeName,
                    name,
                    fullPath,
                    initialVisible,
                    inheritedRole
            );
            if (role instanceof FiguraNodeRole.CosmeticExcluded) {
                continue;
            }
            boolean inheritsSameCore = role instanceof FiguraNodeRole.CoreRegion(BodyRegion cur)
                    && inheritedRole instanceof FiguraNodeRole.CoreRegion(BodyRegion prev)
                    && cur == prev;
            CoreAncestor distinctAncestor = CoreAncestor.None.INSTANCE;
            if (role instanceof FiguraNodeRole.CoreRegion(BodyRegion curRegion)
                    && nearestCoreAncestor instanceof CoreAncestor.Of(BodyRegion ancRegion)
                    && ancRegion != curRegion) {
                distinctAncestor = nearestCoreAncestor;
            }
            if (role instanceof FiguraNodeRole.CoreRegion(BodyRegion region)) {
                state.mappedCoreRegions = state.mappedCoreRegions.with(region);
                if (region == BodyRegion.CAPE || region == BodyRegion.ELYTRA) {
                    state.extraSpecialPartCount++;
                }
            } else if (role instanceof FiguraNodeRole.BodyFeature) {
                state.hasBodyFeatures = true;
            } else if (role instanceof FiguraNodeRole.HeadFeature) {
                state.hasHeadFeatures = true;
            }
            FiguraReflectionBridge.PartSpatialTransform worldTransform =
                    parentTransform.compose(bridge.getPartSpatialTransform(child));
            DraftNode draft = new DraftNode(
                    child,
                    role,
                    distinctAncestor,
                    inheritsSameCore,
                    initialVisible,
                    bridge.getPartAlpha(child),
                    bridge.getPartOffsetScale(child),
                    transformVertices(bridge.getPartVertices(child), worldTransform)
            );
            parentDraft.children.add(draft);
            outNodes.add(draft);
            CoreAncestor nextAncestor = role instanceof FiguraNodeRole.CoreRegion(BodyRegion region)
                    ? new CoreAncestor.Of(region)
                    : nearestCoreAncestor;
            collectTree(bridge, child, draft, role, nextAncestor, fullPath, false, worldTransform, state, outNodes);
        }
    }

    private static Map<Integer, List<FiguraReflectionBridge.RawVertex>> transformVertices(
            Map<Integer, List<FiguraReflectionBridge.RawVertex>> raw,
            FiguraReflectionBridge.PartSpatialTransform transform
    ) {
        if (raw.isEmpty()) {
            return raw;
        }
        return switch (transform) {
            case FiguraReflectionBridge.PartSpatialTransform.Collapsed _ -> Map.of();
            case FiguraReflectionBridge.PartSpatialTransform.Affine affine -> {
                if (affine.isIdentity()) {
                    yield raw;
                }
                Map<Integer, List<FiguraReflectionBridge.RawVertex>> out = new java.util.LinkedHashMap<>(raw.size());
                for (Map.Entry<Integer, List<FiguraReflectionBridge.RawVertex>> entry : raw.entrySet()) {
                    List<FiguraReflectionBridge.RawVertex> src = entry.getValue();
                    List<FiguraReflectionBridge.RawVertex> dst = new ArrayList<>(src.size());
                    for (FiguraReflectionBridge.RawVertex v : src) {
                        dst.add(affine.transform(v));
                    }
                    out.put(entry.getKey(), dst);
                }
                yield out;
            }
        };
    }

    private static void assignBfsFeatureChains(DraftNode node, FiguraNodeRole parentRole) {
        boolean isBodyRoot = node.role instanceof FiguraNodeRole.BodyFeature
                && !(parentRole instanceof FiguraNodeRole.BodyFeature);
        boolean isHeadRoot = node.role instanceof FiguraNodeRole.HeadFeature
                && !(parentRole instanceof FiguraNodeRole.HeadFeature);
        if (isBodyRoot || isHeadRoot) {
            assignSubtreeBfsDepths(node, node.role);
        }
        for (DraftNode child : node.children) {
            assignBfsFeatureChains(child, node.role);
        }
    }

    private static void assignSubtreeBfsDepths(DraftNode featureRoot, FiguraNodeRole targetRole) {
        Map<DraftNode, Integer> depths = new IdentityHashMap<>();
        List<DraftNode> visited = new ArrayList<>();
        ArrayDeque<DraftNode> queue = new ArrayDeque<>();
        depths.put(featureRoot, 0);
        queue.add(featureRoot);
        int maxDepth = 0;
        while (!queue.isEmpty()) {
            DraftNode cur = queue.poll();
            int curDepth = depths.getOrDefault(cur, 0);
            visited.add(cur);
            if (curDepth > maxDepth) {
                maxDepth = curDepth;
            }
            for (DraftNode child : cur.children) {
                if (child.role.equals(targetRole) && !depths.containsKey(child)) {
                    depths.put(child, curDepth + 1);
                    queue.add(child);
                }
            }
        }
        for (DraftNode member : visited) {
            int d = depths.getOrDefault(member, 0);
            member.chain = new FiguraStagedAnimationPlan.ChainPosition(d, maxDepth);
        }
    }

    private static List<DecodedTextureSlot> decodeTextures(FiguraReflectionBridge bridge, Object avatar) {
        List<FiguraReflectionBridge.ObjectLookup> rawTextures = bridge.getRendererPrimaryTextures(avatar);
        List<DecodedTextureSlot> slots = new ArrayList<>(rawTextures.size());
        for (FiguraReflectionBridge.ObjectLookup lookup : rawTextures) {
            if (!(lookup instanceof FiguraReflectionBridge.ObjectLookup.Present(Object figTex))) {
                continue;
            }
            if (!(bridge.copyTextureImage(figTex) instanceof FiguraReflectionBridge.NativeImageLookup.Present(NativeImage img))) {
                continue;
            }
            try (NativeImage owned = img) {
                int w = owned.getWidth();
                int h = owned.getHeight();
                if (w <= 0 || h <= 0) {
                    continue;
                }
                int[] pixels = new int[w * h];
                for (int y = 0; y < h; y++) {
                    int row = y * w;
                    for (int x = 0; x < w; x++) {
                        pixels[row + x] = owned.getPixel(x, y);
                    }
                }
                slots.add(new DecodedTextureSlot(figTex, w, h, pixels));
            } catch (Throwable ignored) {
            }
        }
        return slots;
    }

    private static MorphProportionMath.PartBounds computeOverallBoundsHint(List<DraftNode> allNodes) {
        MorphProportionMath.PartBounds bounds = MorphProportionMath.PartBounds.EMPTY;
        for (DraftNode node : allNodes) {
            if (node.vertices.isEmpty()) {
                continue;
            }
            for (List<FiguraReflectionBridge.RawVertex> verts : node.vertices.values()) {
                for (FiguraReflectionBridge.RawVertex v : verts) {
                    if (!Float.isFinite(v.x()) || !Float.isFinite(v.y()) || !Float.isFinite(v.z())) {
                        continue;
                    }
                    bounds = bounds.includePoint(
                            v.x() / 16.0f,
                            MorphProportionMath.PLAYER_FLOOR_Y - (v.y() / 16.0f),
                            v.z() / 16.0f
                    );
                }
            }
        }
        return bounds;
    }

    private static FiguraStagedAnimationPlan.RegionHierarchyGates buildHierarchyGates(List<DraftNode> allNodes) {
        return new FiguraStagedAnimationPlan.RegionHierarchyGates(
                resolveRegionGate(BodyRegion.LEFT_ARM, allNodes),
                resolveRegionGate(BodyRegion.RIGHT_ARM, allNodes),
                resolveRegionGate(BodyRegion.LEFT_LEG, allNodes),
                resolveRegionGate(BodyRegion.RIGHT_LEG, allNodes),
                resolveRegionGate(BodyRegion.TORSO, allNodes),
                resolveRegionGate(BodyRegion.HEAD, allNodes)
        );
    }

    private static FiguraStagedAnimationPlan.ParentRegionGate resolveRegionGate(
            BodyRegion targetRegion,
            List<DraftNode> allNodes
    ) {
        boolean foundAny = false;
        CoreAncestor commonAncestor = CoreAncestor.None.INSTANCE;
        for (DraftNode node : allNodes) {
            if (!(node.role instanceof FiguraNodeRole.CoreRegion(BodyRegion region))
                    || region != targetRegion
                    || node.inheritsSameCoreParent) {
                continue;
            }
            foundAny = true;
            if (node.distinctCoreAncestor instanceof CoreAncestor.None) {
                return FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE;
            }
            if (commonAncestor instanceof CoreAncestor.None) {
                commonAncestor = node.distinctCoreAncestor;
            } else if (!commonAncestor.equals(node.distinctCoreAncestor)) {
                return FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE;
            }
        }
        if (!foundAny) {
            return FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE;
        }
        return switch (commonAncestor) {
            case CoreAncestor.None _ -> FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE;
            case CoreAncestor.Of(BodyRegion ancestor) ->
                    new FiguraStagedAnimationPlan.ParentRegionGate.GatedByAncestor(ancestor);
        };
    }

    private static RegionVoxelCarveGrid.AvatarCarveVolumes buildCarveVolumes(
            ExtractionState state,
            int fallbackArgb
    ) {
        int headRes = Math.min(6, RegionVoxelCarveGrid.DEFAULT_GRID_RES + 2);
        return new RegionVoxelCarveGrid.AvatarCarveVolumes(
                RegionVoxelCarveGrid.build(state.leftLeg, state.leftLegSamples, fallbackArgb, RegionVoxelCarveGrid.DEFAULT_GRID_RES),
                RegionVoxelCarveGrid.build(state.rightLeg, state.rightLegSamples, fallbackArgb, RegionVoxelCarveGrid.DEFAULT_GRID_RES),
                RegionVoxelCarveGrid.build(state.leftArm, state.leftArmSamples, fallbackArgb, RegionVoxelCarveGrid.DEFAULT_GRID_RES),
                RegionVoxelCarveGrid.build(state.rightArm, state.rightArmSamples, fallbackArgb, RegionVoxelCarveGrid.DEFAULT_GRID_RES),
                RegionVoxelCarveGrid.build(state.torso, state.torsoSamples, fallbackArgb, RegionVoxelCarveGrid.DEFAULT_GRID_RES),
                RegionVoxelCarveGrid.build(state.head, state.headSamples, fallbackArgb, headRes)
        );
    }

    private static void accumulateNodeGeometryAndUvs(
            DraftNode node,
            ExtractionState state,
            List<DecodedTextureSlot> textures,
            MorphProportionMath.PartBounds overallHint
    ) {
        if (node.vertices.isEmpty()) {
            return;
        }
        MorphProportionMath.PartBounds partBounds = MorphProportionMath.PartBounds.EMPTY;
        List<RegionVoxelCarveGrid.SamplePoint> nodeSamples = new ArrayList<>();
        for (Map.Entry<Integer, List<FiguraReflectionBridge.RawVertex>> entry : node.vertices.entrySet()) {
            List<FiguraReflectionBridge.RawVertex> verts = entry.getValue();
            TextureSlotLookup slotLookup = resolveTextureSlot(textures, entry.getKey());
            if (slotLookup instanceof TextureSlotLookup.Found(DecodedTextureSlot slot)) {
                int quadCount = verts.size() / 4;
                for (int q = 0; q < quadCount; q++) {
                    int base = q * 4;
                    partBounds = sampleOpaqueQuad(
                            verts.get(base),
                            verts.get(base + 1),
                            verts.get(base + 2),
                            verts.get(base + 3),
                            slot,
                            partBounds,
                            nodeSamples
                    );
                }
                for (int i = quadCount * 4; i < verts.size(); i++) {
                    FiguraReflectionBridge.RawVertex v = verts.get(i);
                    if (!Float.isFinite(v.x()) || !Float.isFinite(v.y()) || !Float.isFinite(v.z())) {
                        continue;
                    }
                    int sampleArgb = sampleSlotPixel(slot, v.u(), v.v());
                    if (((sampleArgb >>> 24) & 0xFF) < ALPHA_OPAQUE_THRESHOLD) {
                        continue;
                    }
                    float mx = v.x() / 16.0f;
                    float my = MorphProportionMath.PLAYER_FLOOR_Y - (v.y() / 16.0f);
                    float mz = v.z() / 16.0f;
                    partBounds = partBounds.includePoint(mx, my, mz);
                    nodeSamples.add(new RegionVoxelCarveGrid.SamplePoint(mx, my, mz, sampleArgb));
                }
                markVertexUvs(node, verts, slot);
            } else {
                for (FiguraReflectionBridge.RawVertex v : verts) {
                    if (!Float.isFinite(v.x()) || !Float.isFinite(v.y()) || !Float.isFinite(v.z())) {
                        continue;
                    }
                    float mx = v.x() / 16.0f;
                    float my = MorphProportionMath.PLAYER_FLOOR_Y - (v.y() / 16.0f);
                    float mz = v.z() / 16.0f;
                    partBounds = partBounds.includePoint(mx, my, mz);
                    nodeSamples.add(new RegionVoxelCarveGrid.SamplePoint(mx, my, mz, 0x00000000));
                }
            }
        }
        if (!partBounds.isValid()) {
            return;
        }
        if (node.role instanceof FiguraNodeRole.Container) {
            BodyRegion inferred = inferRegionFromBounds(partBounds, overallHint);
            node.role = new FiguraNodeRole.CoreRegion(inferred);
            state.mappedCoreRegions = state.mappedCoreRegions.with(inferred);
        }
        state.whole = state.whole.union(partBounds);
        switch (node.role) {
            case FiguraNodeRole.CoreRegion(BodyRegion region) -> {
                state.coreWhole = state.coreWhole.union(partBounds);
                switch (region) {
                    case HEAD -> {
                        state.head = state.head.union(partBounds);
                        state.headSamples.addAll(nodeSamples);
                    }
                    case TORSO -> {
                        state.torso = state.torso.union(partBounds);
                        state.torsoSamples.addAll(nodeSamples);
                    }
                    case LEFT_ARM -> {
                        state.leftArm = state.leftArm.union(partBounds);
                        state.leftArmSamples.addAll(nodeSamples);
                    }
                    case RIGHT_ARM -> {
                        state.rightArm = state.rightArm.union(partBounds);
                        state.rightArmSamples.addAll(nodeSamples);
                    }
                    case LEFT_LEG -> {
                        state.leftLeg = state.leftLeg.union(partBounds);
                        state.leftLegSamples.addAll(nodeSamples);
                    }
                    case RIGHT_LEG -> {
                        state.rightLeg = state.rightLeg.union(partBounds);
                        state.rightLegSamples.addAll(nodeSamples);
                    }
                    case CAPE, ELYTRA -> state.wings = state.wings.union(partBounds);
                }
            }
            case FiguraNodeRole.BodyFeature _ -> state.tailOrBodyFeature = state.tailOrBodyFeature.union(partBounds);
            case FiguraNodeRole.HeadFeature _ -> state.headFeature = state.headFeature.union(partBounds);
            case FiguraNodeRole.Container _, FiguraNodeRole.CosmeticExcluded _ -> {}
        }
    }

    private static MorphProportionMath.PartBounds sampleOpaqueQuad(
            FiguraReflectionBridge.RawVertex v0,
            FiguraReflectionBridge.RawVertex v1,
            FiguraReflectionBridge.RawVertex v2,
            FiguraReflectionBridge.RawVertex v3,
            DecodedTextureSlot slot,
            MorphProportionMath.PartBounds bounds,
            List<RegionVoxelCarveGrid.SamplePoint> outSamples
    ) {
        if (!isFiniteVertex(v0) || !isFiniteVertex(v1) || !isFiniteVertex(v2) || !isFiniteVertex(v3)) {
            return bounds;
        }
        float du = Math.max(Math.abs(v1.u() - v0.u()), Math.abs(v2.u() - v3.u()));
        float dv = Math.max(Math.abs(v3.v() - v0.v()), Math.abs(v2.v() - v1.v()));
        int stepsU = Math.max(2, Math.min(8, Math.round(du) + 1));
        int stepsV = Math.max(2, Math.min(8, Math.round(dv) + 1));
        MorphProportionMath.PartBounds updated = bounds;
        for (int iv = 0; iv <= stepsV; iv++) {
            float t = (iv + 0.5f) / (stepsV + 1.0f);
            float tPos = iv / (float) stepsV;
            for (int iu = 0; iu <= stepsU; iu++) {
                float s = (iu + 0.5f) / (stepsU + 1.0f);
                float sPos = iu / (float) stepsU;
                float uTop = v0.u() + (v1.u() - v0.u()) * s;
                float uBot = v3.u() + (v2.u() - v3.u()) * s;
                float u = uTop + (uBot - uTop) * t;
                float vTop = v0.v() + (v1.v() - v0.v()) * s;
                float vBot = v3.v() + (v2.v() - v3.v()) * s;
                float v = vTop + (vBot - vTop) * t;
                int argb = sampleSlotPixel(slot, u, v);
                if (((argb >>> 24) & 0xFF) < ALPHA_OPAQUE_THRESHOLD) {
                    continue;
                }
                float xTop = v0.x() + (v1.x() - v0.x()) * sPos;
                float xBot = v3.x() + (v2.x() - v3.x()) * sPos;
                float yTop = v0.y() + (v1.y() - v0.y()) * sPos;
                float yBot = v3.y() + (v2.y() - v3.y()) * sPos;
                float zTop = v0.z() + (v1.z() - v0.z()) * sPos;
                float zBot = v3.z() + (v2.z() - v3.z()) * sPos;
                float mx = (xTop + (xBot - xTop) * tPos) / 16.0f;
                float my = MorphProportionMath.PLAYER_FLOOR_Y - ((yTop + (yBot - yTop) * tPos) / 16.0f);
                float mz = (zTop + (zBot - zTop) * tPos) / 16.0f;
                updated = updated.includePoint(mx, my, mz);
                outSamples.add(new RegionVoxelCarveGrid.SamplePoint(mx, my, mz, argb));
            }
        }
        return updated;
    }

    private static boolean isFiniteVertex(FiguraReflectionBridge.RawVertex v) {
        return Float.isFinite(v.x()) && Float.isFinite(v.y()) && Float.isFinite(v.z())
                && Float.isFinite(v.u()) && Float.isFinite(v.v());
    }

    private static int sampleSlotPixel(DecodedTextureSlot slot, float u, float v) {
        if (!Float.isFinite(u) || !Float.isFinite(v) || slot.width <= 0 || slot.height <= 0) {
            return 0x00000000;
        }
        int x = Math.max(0, Math.min(slot.width - 1, (int) Math.floor(u)));
        int y = Math.max(0, Math.min(slot.height - 1, (int) Math.floor(v)));
        return slot.argb[y * slot.width + x];
    }

    private static BodyRegion inferRegionFromBounds(
            MorphProportionMath.PartBounds bounds,
            MorphProportionMath.PartBounds overall
    ) {
        float cy = bounds.centerY();
        float cx = bounds.centerX();
        if (overall.isValid() && overall.sizeY() > 0.25f) {
            float relY = (cy - overall.minY()) / overall.sizeY();
            if (relY > 0.62f) {
                return cx >= 0.0f ? BodyRegion.LEFT_LEG : BodyRegion.RIGHT_LEG;
            }
            if (relY < 0.28f) {
                return BodyRegion.HEAD;
            }
            float halfW = Math.max(0.18f, overall.sizeX() * 0.28f);
            if (Math.abs(cx - overall.centerX()) > halfW) {
                return cx >= overall.centerX() ? BodyRegion.LEFT_ARM : BodyRegion.RIGHT_ARM;
            }
            return BodyRegion.TORSO;
        }
        if (cy > 0.72f) {
            return cx >= 0.0f ? BodyRegion.LEFT_LEG : BodyRegion.RIGHT_LEG;
        }
        if (cy < 0.05f) {
            return BodyRegion.HEAD;
        }
        if (Math.abs(cx) > 0.28f) {
            return cx >= 0.0f ? BodyRegion.LEFT_ARM : BodyRegion.RIGHT_ARM;
        }
        return BodyRegion.TORSO;
    }

    private static TextureSlotLookup resolveTextureSlot(
            List<DecodedTextureSlot> textures,
            int texIndex
    ) {
        if (textures.isEmpty()) {
            return TextureSlotLookup.Missing.INSTANCE;
        }
        if (texIndex >= 0 && texIndex < textures.size()) {
            return new TextureSlotLookup.Found(textures.get(texIndex));
        }
        return new TextureSlotLookup.Found(textures.getFirst());
    }

    private static void markVertexUvs(
            DraftNode node,
            List<FiguraReflectionBridge.RawVertex> verts,
            DecodedTextureSlot slot
    ) {
        int count = verts.size();
        int step = count >= 4 ? 4 : count;
        int regionIndex = skinRegionIndex(node.role);
        boolean isCore = node.role instanceof FiguraNodeRole.CoreRegion;
        boolean isBodyFeat = node.role instanceof FiguraNodeRole.BodyFeature;
        boolean isHeadFeat = node.role instanceof FiguraNodeRole.HeadFeature;
        float winStart = featureWindowStart(node.chain);
        float winEnd = featureWindowEnd(node.chain);

        for (int i = 0; i < count; i += step) {
            int end = Math.min(count, i + step);
            float minU = Float.POSITIVE_INFINITY;
            float minV = Float.POSITIVE_INFINITY;
            float maxU = Float.NEGATIVE_INFINITY;
            float maxV = Float.NEGATIVE_INFINITY;
            for (int j = i; j < end; j++) {
                FiguraReflectionBridge.RawVertex v = verts.get(j);
                if (!Float.isFinite(v.u()) || !Float.isFinite(v.v())) {
                    continue;
                }
                if (v.u() < minU) minU = v.u();
                if (v.v() < minV) minV = v.v();
                if (v.u() > maxU) maxU = v.u();
                if (v.v() > maxV) maxV = v.v();
            }
            if (!Float.isFinite(minU) || !Float.isFinite(minV)) {
                continue;
            }
            int x0 = Math.max(0, Math.min(slot.width - 1, (int) Math.floor(minU)));
            int x1 = Math.max(x0 + 1, Math.min(slot.width, (int) Math.ceil(maxU)));
            int y0 = Math.max(0, Math.min(slot.height - 1, (int) Math.floor(minV)));
            int y1 = Math.max(y0 + 1, Math.min(slot.height, (int) Math.ceil(maxV)));
            for (int y = y0; y < y1; y++) {
                int row = y * slot.width;
                for (int x = x0; x < x1; x++) {
                    int idx = row + x;
                    slot.anyUsedMask[idx] = true;
                    if (isCore) {
                        slot.coreUsedMask[idx] = true;
                    }
                    if (regionIndex >= 0) {
                        slot.regionMasks[regionIndex][idx] = true;
                    }
                }
            }
            if (isBodyFeat) {
                BfsPixelDiscovery.SeedEdge edge = (x1 - x0) >= (y1 - y0)
                        ? BfsPixelDiscovery.SeedEdge.MIN_X
                        : BfsPixelDiscovery.SeedEdge.MIN_Y;
                slot.bodyFeatureRects.add(new FiguraFeatureBfsPlan.FeatureUvRect(
                        x0, y0, x1, y1, edge, winStart, winEnd
                ));
            } else if (isHeadFeat) {
                BfsPixelDiscovery.SeedEdge edge = (x1 - x0) >= (y1 - y0)
                        ? BfsPixelDiscovery.SeedEdge.MIN_X
                        : BfsPixelDiscovery.SeedEdge.MAX_Y;
                slot.headFeatureRects.add(new FiguraFeatureBfsPlan.FeatureUvRect(
                        x0, y0, x1, y1, edge, winStart, winEnd
                ));
            }
        }
    }

    private static float featureWindowStart(FiguraStagedAnimationPlan.ChainPosition chain) {
        if (chain.maxDepth() <= 0) {
            return 0.0f;
        }
        float span = 1.0f / (chain.maxDepth() + 1);
        return Math.max(0.0f, Math.min(0.85f, chain.depth() * span * 0.65f));
    }

    private static float featureWindowEnd(FiguraStagedAnimationPlan.ChainPosition chain) {
        if (chain.maxDepth() <= 0) {
            return 1.0f;
        }
        float start = featureWindowStart(chain);
        float span = 1.0f / (chain.maxDepth() + 1);
        return Math.max(start + 0.15f, Math.min(1.0f, start + span + 0.35f));
    }

    private static int skinRegionIndex(FiguraNodeRole role) {
        if (!(role instanceof FiguraNodeRole.CoreRegion(BodyRegion region))) {
            return -1;
        }
        return switch (region) {
            case HEAD -> REGION_HEAD;
            case TORSO -> REGION_TORSO;
            case LEFT_ARM, RIGHT_ARM -> REGION_ARM;
            case LEFT_LEG, RIGHT_LEG -> REGION_LEG;
            case CAPE, ELYTRA -> -1;
        };
    }

    private static MorphProportionMath.TargetProportions buildProportions(ExtractionState state) {
        if (!state.whole.isValid() || state.whole.sizeY() < 0.05f) {
            return MorphProportionMath.TargetProportions.IDENTITY;
        }
        MorphProportionMath.PartBounds repArm = pickLarger(state.leftArm, state.rightArm);
        MorphProportionMath.PartBounds repLeg = pickLarger(state.leftLeg, state.rightLeg);
        boolean hasHead = state.head.isValid();
        boolean hasTorso = state.torso.isValid();
        boolean hasArm = repArm.isValid();
        boolean hasLeg = repLeg.isValid();
        boolean hasTail = state.tailOrBodyFeature.isValid();
        boolean hasHeadApp = state.headFeature.isValid();
        boolean hasWings = state.wings.isValid();

        float hx = hasHead ? clampScale(state.head.sizeX() / MorphProportionMath.PLAYER_HEAD_W) : 1.0f;
        float hy = hasHead ? clampScale(state.head.sizeY() / MorphProportionMath.PLAYER_HEAD_H) : 1.0f;
        float hz = hasHead ? clampScale(state.head.sizeZ() / MorphProportionMath.PLAYER_HEAD_D) : 1.0f;

        float tx = hasTorso ? clampScale(state.torso.sizeX() / MorphProportionMath.PLAYER_TORSO_W) : 1.0f;
        float ty = hasTorso ? clampScale(state.torso.sizeY() / MorphProportionMath.PLAYER_TORSO_H) : 1.0f;
        float tz = hasTorso ? clampScale(state.torso.sizeZ() / MorphProportionMath.PLAYER_TORSO_D) : 1.0f;

        float ax = hasArm ? clampScale(repArm.sizeX() / MorphProportionMath.PLAYER_LIMB_W) : 1.0f;
        float ay = hasArm ? clampScale(repArm.sizeY() / MorphProportionMath.PLAYER_LIMB_H) : 1.0f;
        float az = hasArm ? clampScale(repArm.sizeZ() / MorphProportionMath.PLAYER_LIMB_D) : 1.0f;

        float lx = hasLeg ? clampScale(repLeg.sizeX() / MorphProportionMath.PLAYER_LIMB_W) : 1.0f;
        float ly = hasLeg ? clampScale(repLeg.sizeY() / MorphProportionMath.PLAYER_LIMB_H) : 1.0f;
        float lz = hasLeg ? clampScale(repLeg.sizeZ() / MorphProportionMath.PLAYER_LIMB_D) : 1.0f;

        float hcx = hasHead ? state.head.centerX() : 0.0f;
        float hcy = hasHead ? state.head.centerY() : -0.25f;
        float hcz = hasHead ? state.head.centerZ() : 0.0f;

        float tcx = hasTorso ? state.torso.centerX() : 0.0f;
        float tcy = hasTorso ? state.torso.centerY() : 0.375f;
        float tcz = hasTorso ? state.torso.centerZ() : 0.0f;

        int legCount = (state.leftLeg.isValid() ? 1 : 0) + (state.rightLeg.isValid() ? 1 : 0);
        MorphProportionMath.PartBounds heightRef = state.coreWhole.isValid() && state.coreWhole.sizeY() >= 0.15f
                ? state.coreWhole
                : state.whole;
        float modelBottomY = heightRef.maxY();
        float modelHeight = Math.max(0.25f, heightRef.sizeY());

        return new MorphProportionMath.TargetProportions(
                true,
                hx, hy, hz,
                tx, ty, tz,
                ax, ay, az,
                lx, ly, lz,
                modelBottomY,
                modelHeight,
                hcx, hcy, hcz,
                hasHead,
                hasTorso,
                hasArm,
                hasLeg,
                hasTail,
                hasHeadApp,
                hasWings,
                false,
                tcx, tcy, tcz,
                false,
                hasTorso,
                1.0f,
                ArmPoseArchetype.HANGING_VERTICAL,
                legCount
        );
    }

    private static RestraintAnchorMapper.TargetLimbLayout buildLimbLayout(ExtractionState state) {
        Map<String, MorphProportionMath.PartBounds> arms = new HashMap<>(2);
        if (state.rightArm.isValid()) {
            arms.put("right_arm", RegionVoxelCarveGrid.measureCuffCrossSectionBounds(
                    state.rightArm, state.rightArmSamples, true, ALPHA_OPAQUE_THRESHOLD
            ));
        }
        if (state.leftArm.isValid()) {
            arms.put("left_arm", RegionVoxelCarveGrid.measureCuffCrossSectionBounds(
                    state.leftArm, state.leftArmSamples, true, ALPHA_OPAQUE_THRESHOLD
            ));
        }
        Map<String, MorphProportionMath.PartBounds> legs = new HashMap<>(2);
        if (state.rightLeg.isValid()) {
            legs.put("right_leg", RegionVoxelCarveGrid.measureCuffCrossSectionBounds(
                    state.rightLeg, state.rightLegSamples, false, ALPHA_OPAQUE_THRESHOLD
            ));
        }
        if (state.leftLeg.isValid()) {
            legs.put("left_leg", RegionVoxelCarveGrid.measureCuffCrossSectionBounds(
                    state.leftLeg, state.leftLegSamples, false, ALPHA_OPAQUE_THRESHOLD
            ));
        }
        if (arms.isEmpty() && legs.isEmpty()) {
            return RestraintAnchorMapper.TargetLimbLayout.EMPTY;
        }
        return RestraintAnchorMapper.measureFromParts(arms, legs, ArmPoseArchetype.HANGING_VERTICAL);
    }

    private static FiguraStagedAnimationPlan.AvatarVisualGeometry buildVisualGeometry(ExtractionState state) {
        MorphProportionMath.PartBounds repLeg = pickLarger(state.leftLeg, state.rightLeg);
        MorphProportionMath.PartBounds repArm = pickLarger(state.leftArm, state.rightArm);
        return FiguraStagedAnimationPlan.AvatarVisualGeometry.fromBounds(
                repLeg,
                repArm,
                state.torso,
                state.head
        );
    }

    private static MorphProportionMath.PartBounds pickLarger(
            MorphProportionMath.PartBounds a,
            MorphProportionMath.PartBounds b
    ) {
        if (!a.isValid()) {
            return b;
        }
        if (!b.isValid()) {
            return a;
        }
        return a.volume() >= b.volume() ? a : b;
    }

    private static float clampScale(float ratio) {
        if (!Float.isFinite(ratio) || ratio <= 0.0f) {
            return 1.0f;
        }
        return Math.max(MIN_PART_SCALE, Math.min(MAX_PART_SCALE, ratio));
    }

    private static int[] extractCombinedPalette(List<DecodedTextureSlot> textures) {
        List<Integer> maskedPixels = new ArrayList<>();
        for (DecodedTextureSlot slot : textures) {
            int[] masked = TargetPaletteExtractor.maskPixelsByUv(slot.argb, slot.anyUsedMask);
            for (int px : masked) {
                if (((px >>> 24) & 0xFF) >= 128) {
                    maskedPixels.add(px);
                }
            }
        }
        if (maskedPixels.isEmpty()) {
            for (DecodedTextureSlot slot : textures) {
                for (int px : slot.argb) {
                    if (((px >>> 24) & 0xFF) >= 128) {
                        maskedPixels.add(px);
                    }
                }
            }
        }
        if (maskedPixels.isEmpty()) {
            return new int[]{TargetPaletteExtractor.FALLBACK_COLOR};
        }
        int[] arr = new int[maskedPixels.size()];
        for (int i = 0; i < maskedPixels.size(); i++) {
            arr[i] = maskedPixels.get(i);
        }
        return TargetPaletteExtractor.extractPalette(arr);
    }

    private record PatchPool(List<int[]> patches, int patchSize, List<Integer> fallbackPixels) {
        boolean isEmpty() {
            return patches.isEmpty() && fallbackPixels.isEmpty();
        }
    }

    private static int[] synthesizeRegionAwareSkin(List<DecodedTextureSlot> textures, int[] palette) {
        int[] out = new int[64 * 64];
        int fallbackColor = palette.length > 0 ? (palette[0] | 0xFF000000) : TargetPaletteExtractor.FALLBACK_COLOR;
        PatchPool globalPool = collectPatchPool(textures, -1);
        PatchPool[] regionPools = new PatchPool[REGION_COUNT];
        for (int r = 0; r < REGION_COUNT; r++) {
            PatchPool candidate = collectPatchPool(textures, r);
            regionPools[r] = candidate.isEmpty() ? globalPool : candidate;
        }
        for (int y = 0; y < 64; y++) {
            int row = y * 64;
            for (int x = 0; x < 64; x++) {
                DirectionalSkinMath.BodyRegion region = DirectionalSkinMath.lookup(x, y).region();
                PatchPool pool = switch (region) {
                    case HEAD -> regionPools[REGION_HEAD];
                    case TORSO -> regionPools[REGION_TORSO];
                    case ARM -> regionPools[REGION_ARM];
                    case LEG -> regionPools[REGION_LEG];
                    case NONE -> globalPool;
                };
                out[row + x] = sampleFromPool(pool, x, y, fallbackColor);
            }
        }
        return out;
    }

    private static PatchPool collectPatchPool(List<DecodedTextureSlot> textures, int regionIdx) {
        List<int[]> patches4 = new ArrayList<>();
        List<int[]> patches2 = new ArrayList<>();
        List<Integer> pixels = new ArrayList<>();
        for (DecodedTextureSlot slot : textures) {
            boolean[] mask = regionIdx >= 0 ? slot.regionMasks[regionIdx] : slot.anyUsedMask;
            int w = slot.width;
            int h = slot.height;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int idx = row + x;
                    if (mask[idx] && ((slot.argb[idx] >>> 24) & 0xFF) >= ALPHA_OPAQUE_THRESHOLD) {
                        pixels.add(slot.argb[idx] | 0xFF000000);
                    }
                }
            }
            for (int y = 0; y <= h - 4; y += 2) {
                for (int x = 0; x <= w - 4; x += 2) {
                    if (isOpaquePatch(slot, mask, x, y, 4)) {
                        patches4.add(copyPatch(slot, x, y, 4));
                    }
                }
            }
            if (patches4.size() < 4) {
                for (int y = 0; y <= h - 2; y++) {
                    for (int x = 0; x <= w - 2; x++) {
                        if (isOpaquePatch(slot, mask, x, y, 2)) {
                            patches2.add(copyPatch(slot, x, y, 2));
                        }
                    }
                }
            }
        }
        if (pixels.isEmpty() && regionIdx < 0) {
            for (DecodedTextureSlot slot : textures) {
                for (int px : slot.argb) {
                    if (((px >>> 24) & 0xFF) >= ALPHA_OPAQUE_THRESHOLD) {
                        pixels.add(px | 0xFF000000);
                    }
                }
            }
        }
        if (patches4.size() >= 4) {
            return new PatchPool(patches4, 4, pixels);
        }
        if (!patches2.isEmpty()) {
            return new PatchPool(patches2, 2, pixels);
        }
        return new PatchPool(patches4, 4, pixels);
    }

    private static boolean isOpaquePatch(DecodedTextureSlot slot, boolean[] mask, int x0, int y0, int size) {
        int w = slot.width;
        for (int dy = 0; dy < size; dy++) {
            int row = (y0 + dy) * w;
            for (int dx = 0; dx < size; dx++) {
                int idx = row + x0 + dx;
                if (!mask[idx] || ((slot.argb[idx] >>> 24) & 0xFF) < ALPHA_OPAQUE_THRESHOLD) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int[] copyPatch(DecodedTextureSlot slot, int x0, int y0, int size) {
        int[] out = new int[size * size];
        int w = slot.width;
        for (int dy = 0; dy < size; dy++) {
            int srcRow = (y0 + dy) * w;
            int dstRow = dy * size;
            for (int dx = 0; dx < size; dx++) {
                out[dstRow + dx] = slot.argb[srcRow + x0 + dx] | 0xFF000000;
            }
        }
        return out;
    }

    private static int sampleFromPool(PatchPool pool, int x, int y, int fallbackColor) {
        if (!pool.patches().isEmpty()) {
            int size = pool.patchSize();
            int bx = x / size;
            int by = y / size;
            int h = Math.abs((bx * 73856093) ^ (by * 19349663) ^ 0x5F3759DF);
            int[] patch = pool.patches().get(h % pool.patches().size());
            return patch[(y % size) * size + (x % size)];
        }
        if (!pool.fallbackPixels().isEmpty()) {
            int h = Math.abs(((x / 2) * 73856093) ^ ((y / 2) * 19349663) ^ 0x5F3759DF);
            return pool.fallbackPixels().get(h % pool.fallbackPixels().size());
        }
        return fallbackColor;
    }

    private static List<FeatureTextureTarget> buildFeatureBfsTextures(List<DecodedTextureSlot> textures) {
        List<FeatureTextureTarget> targets = new ArrayList<>();
        for (DecodedTextureSlot slot : textures) {
            FiguraFeatureBfsPlan.MaskState state = FiguraFeatureBfsPlan.build(
                    slot.width,
                    slot.height,
                    slot.argb,
                    slot.coreUsedMask,
                    slot.bodyFeatureRects,
                    slot.headFeatureRects
            );
            if (state instanceof FiguraFeatureBfsPlan.MaskState.Active active) {
                targets.add(new FeatureTextureTarget(slot.figuraTexture, active));
            }
        }
        return targets;
    }
}
