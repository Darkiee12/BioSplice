package dev.biosplice.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.biosplice.block.RestraintArmBlock;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.avatar.BodyRegion;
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
    private static final Identifier VOXEL_WHITE_TEX_ID = BioSpliceRegistries.id("dynamic/voxel_carve_white");

    private sealed interface WhiteTextureSlot permits WhiteTextureSlot.Unallocated, WhiteTextureSlot.Ready {
        enum Unallocated implements WhiteTextureSlot { INSTANCE }

        record Ready(Identifier id) implements WhiteTextureSlot {}
    }

    private static WhiteTextureSlot voxelWhiteSlot = WhiteTextureSlot.Unallocated.INSTANCE;

    private static Identifier resolveVoxelWhiteTexture() {
        if (voxelWhiteSlot instanceof WhiteTextureSlot.Ready(Identifier id)) {
            return id;
        }
        com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(1, 1, false);
        img.setPixel(0, 0, 0xFFFFFFFF);
        net.minecraft.client.renderer.texture.DynamicTexture tex =
                new net.minecraft.client.renderer.texture.DynamicTexture(() -> "biosplice_voxel_carve_white", img);
        Minecraft.getInstance().getTextureManager().register(VOXEL_WHITE_TEX_ID, tex);
        voxelWhiteSlot = new WhiteTextureSlot.Ready(VOXEL_WHITE_TEX_ID);
        return VOXEL_WHITE_TEX_ID;
    }

    private record SolidProxyBox(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, int argb) {
    }

    private static SolidProxyBox vanillaRegionBox(
            BodyRegion region,
            PlayerModel pm,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit leftLegFit,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit rightLegFit,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit torsoFit,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit headFit,
            int argb
    ) {
        return switch (region) {
            case TORSO -> {
                float cx = pm.body.x / 16.0f - torsoFit.dxBlocks();
                float cy = pm.body.y / 16.0f - torsoFit.dyBlocks() + 0.375f;
                float cz = pm.body.z / 16.0f - torsoFit.dzBlocks();
                yield new SolidProxyBox(cx - 0.25f, cy - 0.375f, cz - 0.125f, cx + 0.25f, cy + 0.375f, cz + 0.125f, argb);
            }
            case HEAD -> {
                float cx = pm.head.x / 16.0f - headFit.dxBlocks();
                float cy = pm.head.y / 16.0f - headFit.dyBlocks() - 0.25f;
                float cz = pm.head.z / 16.0f - headFit.dzBlocks();
                yield new SolidProxyBox(cx - 0.25f, cy - 0.25f, cz - 0.25f, cx + 0.25f, cy + 0.25f, cz + 0.25f, argb);
            }
            case LEFT_LEG -> {
                float cx = pm.leftLeg.x / 16.0f - leftLegFit.dxBlocks();
                float cy = pm.leftLeg.y / 16.0f - leftLegFit.dyBlocks() + 0.375f;
                float cz = pm.leftLeg.z / 16.0f - leftLegFit.dzBlocks();
                yield new SolidProxyBox(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f, argb);
            }
            case RIGHT_LEG -> {
                float cx = pm.rightLeg.x / 16.0f - rightLegFit.dxBlocks();
                float cy = pm.rightLeg.y / 16.0f - rightLegFit.dyBlocks() + 0.375f;
                float cz = pm.rightLeg.z / 16.0f - rightLegFit.dzBlocks();
                yield new SolidProxyBox(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f, argb);
            }
            case LEFT_ARM -> {
                float cx = pm.leftArm.x / 16.0f + 0.0625f;
                float cy = pm.leftArm.y / 16.0f + 0.3125f;
                float cz = pm.leftArm.z / 16.0f;
                yield new SolidProxyBox(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f, argb);
            }
            case RIGHT_ARM -> {
                float cx = pm.rightArm.x / 16.0f - 0.0625f;
                float cy = pm.rightArm.y / 16.0f + 0.3125f;
                float cz = pm.rightArm.z / 16.0f;
                yield new SolidProxyBox(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f, argb);
            }
            default -> {
                float cx = pm.body.x / 16.0f - torsoFit.dxBlocks();
                float cy = pm.body.y / 16.0f - torsoFit.dyBlocks() + 0.375f;
                float cz = pm.body.z / 16.0f - torsoFit.dzBlocks();
                yield new SolidProxyBox(cx - 0.25f, cy - 0.375f, cz - 0.125f, cx + 0.25f, cy + 0.375f, cz + 0.125f, argb);
            }
        };
    }

    private static float lerpFloat(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static net.minecraft.client.model.geom.ModelPart regionModelPart(PlayerModel pm, BodyRegion region) {
        return switch (region) {
            case HEAD -> pm.head;
            case LEFT_LEG -> pm.leftLeg;
            case RIGHT_LEG -> pm.rightLeg;
            case LEFT_ARM -> pm.leftArm;
            case RIGHT_ARM -> pm.rightArm;
            case TORSO, CAPE, ELYTRA -> pm.body;
        };
    }

    private static boolean isRegionResizingWithGrid(
            BodyRegion region,
            dev.biosplice.domain.avatar.PartRegionMask mapped,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase subPhase,
            dev.biosplice.domain.rig.RegionVoxelCarveGrid.AvatarCarveVolumes volumes
    ) {
        return mapped.contains(region)
                && subPhase instanceof dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds
                && volumes.forRegion(region) instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid;
    }

    private static void submitAvatarVoxelCarveShells(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            PlayerModel pm,
            MorphProportionMath.TargetProportions targetProps,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit leftLegFit,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit rightLegFit,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit torsoFit,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit headFit,
            int fallbackArgb
    ) {
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.AvatarCarveVolumes volumes =
                ClientAvatarMorphController.activeCarveVolumes();
        dev.biosplice.domain.avatar.PartRegionMask mapped =
                ClientAvatarMorphController.activeMappedCoreRegions();
        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarVisualGeometry geom =
                ClientAvatarMorphController.activeVisualGeometry();
        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionHierarchyGates gates =
                ClientAvatarMorphController.activeRegionHierarchyGates();
        dev.biosplice.morph.StageProgresses progresses = ClientMorphState.stageProgresses();
        boolean hasSwappableTorso = targetProps.hasSwappableTorso();
        boolean hasCoreTorso = targetProps.hasCoreTorso();
        BodyRegion[] regions = {
                BodyRegion.LEFT_LEG,
                BodyRegion.RIGHT_LEG,
                BodyRegion.LEFT_ARM,
                BodyRegion.RIGHT_ARM,
                BodyRegion.TORSO,
                BodyRegion.HEAD
        };
        BioSpliceConfig.FiguraRevealMode revealMode = BioSpliceConfig.get().figuraRevealMode;
        int bandArgb = revealMode == BioSpliceConfig.FiguraRevealMode.GPU_SHADER_CLIP ? 0x99FDE047 : 0x9967E8F9;
        float bandPad = revealMode == BioSpliceConfig.FiguraRevealMode.GPU_SHADER_CLIP ? 0.008f : 0.006f;
        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation spine =
                dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.inferFromVolumes(volumes);
        for (BodyRegion region : regions) {
            if (!mapped.contains(region)) {
                continue;
            }
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase subPhase =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                            region,
                            progresses,
                            geom,
                            hasSwappableTorso,
                            hasCoreTorso,
                            gates
                    );
            dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume volume = volumes.forRegion(region);
            List<SolidProxyBox> solidBoxes = new java.util.ArrayList<>();
            List<SolidProxyBox> bandBoxes = new java.util.ArrayList<>();
            if (subPhase instanceof dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds(dev.biosplice.type.UnitInterval resizeP, _)
                    && volume instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid) {
                int boxArgb = resolveAvatarRegionArgb(volume, fallbackArgb) | 0xFF000000;
                SolidProxyBox start = vanillaRegionBox(region, pm, leftLegFit, rightLegFit, torsoFit, headFit, boxArgb);
                float t = resizeP.value();
                List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds> slabs = grid.slabs();
                if (region == BodyRegion.TORSO && slabs.size() >= 2) {
                    int slabCount = slabs.size();
                    float startH = (start.maxY() - start.minY()) / slabCount;
                    for (int k = 0; k < slabCount; k++) {
                        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds slab = slabs.get(k);
                        float sy0 = start.minY() + k * startH;
                        float sy1 = k == slabCount - 1 ? start.maxY() : start.minY() + (k + 1) * startH;
                        solidBoxes.add(new SolidProxyBox(
                                lerpFloat(start.minX(), slab.minX(), t),
                                lerpFloat(sy0, slab.minY(), t),
                                lerpFloat(start.minZ(), slab.minZ(), t),
                                lerpFloat(start.maxX(), slab.maxX(), t),
                                lerpFloat(sy1, slab.maxY(), t),
                                lerpFloat(start.maxZ(), slab.maxZ(), t),
                                slab.argb() | 0xFF000000
                        ));
                    }
                } else {
                    solidBoxes.add(new SolidProxyBox(
                            lerpFloat(start.minX(), grid.minX(), t),
                            lerpFloat(start.minY(), grid.minY(), t),
                            lerpFloat(start.minZ(), grid.minZ(), t),
                            lerpFloat(start.maxX(), grid.maxX(), t),
                            lerpFloat(start.maxY(), grid.maxY(), t),
                            lerpFloat(start.maxZ(), grid.maxZ(), t),
                            boxArgb
                    ));
                }
            } else if (subPhase instanceof dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase.CarvingToMesh(dev.biosplice.type.UnitInterval carveP)
                    && dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(region, spine, volume, carveP, bandPad)
                            instanceof dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning scan) {
                for (dev.biosplice.domain.rig.RegionScanlineSweep.ColoredBox cb : scan.remainingBoxes()) {
                    dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds rem = cb.bounds();
                    solidBoxes.add(new SolidProxyBox(rem.minX(), rem.minY(), rem.minZ(), rem.maxX(), rem.maxY(), rem.maxZ(), cb.argb() | 0xFF000000));
                }
                for (dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds band : scan.scanBands()) {
                    bandBoxes.add(new SolidProxyBox(band.minX(), band.minY(), band.minZ(), band.maxX(), band.maxY(), band.maxZ(), bandArgb));
                }
            }
            if (solidBoxes.isEmpty() && bandBoxes.isEmpty()) {
                continue;
            }
            net.minecraft.client.model.geom.ModelPart part = regionModelPart(pm, region);
            poseStack.pushPose();
            float px = part.x / 16.0f;
            float py = part.y / 16.0f;
            float pz = part.z / 16.0f;
            if (part.xRot != 0.0f || part.yRot != 0.0f || part.zRot != 0.0f) {
                poseStack.translate(px, py, pz);
                poseStack.mulPose(new Matrix4f().rotationZYX(part.zRot, part.yRot, part.xRot));
                poseStack.translate(-px, -py, -pz);
            }
            if (!solidBoxes.isEmpty()) {
                collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(resolveVoxelWhiteTexture()), (pose, vc) -> {
                    for (SolidProxyBox box : solidBoxes) {
                        drawBox(pose, vc, box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), box.argb());
                    }
                });
            }
            if (!bandBoxes.isEmpty()) {
                collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(resolveVoxelWhiteTexture()), (pose, vc) -> {
                    for (SolidProxyBox box : bandBoxes) {
                        drawBox(pose, vc, box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ(), box.argb());
                    }
                });
            }
            poseStack.popPose();
        }
    }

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
        if (!(mc.player instanceof LocalPlayer) || !(mc.level instanceof ClientLevel) || state.id < 0 || !ClientMorphState.pushRenderSubject(state.id)) {
            return;
        }
        try {
            if (!ClientMorphState.isInsideChamber()) {
                return;
            }
            Player subjectPlayer;
            Entity rawSubject = mc.level.getEntity(state.id);
            if (rawSubject instanceof Player p) {
                subjectPlayer = p;
            } else if (state.id == mc.player.getId()) {
                subjectPlayer = mc.player;
            } else {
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
            TopologyMorphPolicy morphPolicy = ClientMorphState.targetMorphPolicy();
            boolean curTargetBaby = ClientMorphState.targetBaby();
            boolean isCustomAvatar = ClientAvatarMorphController.isCustomAvatarActive(state.id);
            MorphProportionMath.TargetProportions targetProps = ClientMorphState.isTransforming()
                    ? (isCustomAvatar
                            ? ClientAvatarMorphController.activeTargetProportions()
                            : ClientMobModelMorpher.getProportions(ClientMorphState.mobId(), curTargetBaby, ClientMorphState.targetVariant()))
                    : MorphProportionMath.TargetProportions.IDENTITY;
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
                ClientMobTextureCache.FilledPixelsResult pixelsResult = ClientMobTextureCache.resolveFilledMobPixels(
                        ClientMorphState.mobId(),
                        ClientMorphState.targetBaby(),
                        ClientMorphState.targetVariant(),
                        ClientMorphState.targetSkinUuid()
                );
                String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
                DirectionalSkinMath.TorsoSpreadOrigin torsoOrigin = swapPlan.anatomy().isLimbless()
                        ? DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE
                        : DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS;
                DirectionalSkinMath.HeadSpreadOrigin headOrigin = morphPolicy.headSpreadOrigin();
                MorphProportionMath.HeadResizeMode headResizeMode = swapPlan.isFusedBody()
                        ? MorphProportionMath.HeadResizeMode.NONE
                        : MorphProportionMath.classifyHeadResizeMode(targetProps);
                float headSkinP = swapPlan.isFusedBody()
                        ? MorphProportionMath.fusedHeadSkinSpreadProgress(headP)
                        : MorphProportionMath.headSkinSpreadProgress(headP, true);
                float headOutwardLayerP = headResizeMode == MorphProportionMath.HeadResizeMode.GROW_OUTWARD
                        ? MorphProportionMath.headOutwardLayerProgress(headP, true)
                        : 0.0f;
                boolean wipingTorso = swapPlan.torso() instanceof BodySwapPlan.RegionState.DissolvingToOrbit;
                float torsoSkinP = targetProps.isOrbitingOnlyTorso()
                        ? MorphProportionMath.orbitingTorsoSkinSpreadProgress(torsoP)
                        : MorphProportionMath.torsoSkinSpreadProgress(torsoP);
                boolean wipingHead = swapPlan.head() instanceof BodySwapPlan.RegionState.MergingIntoCore;
                float skinPulsePos = (ClientMorphState.elapsedTicks() % 20) / 20.0f;
                dev.biosplice.morph.PodTransformationFxPlan.PulseArrivalSample skinPulse =
                        dev.biosplice.morph.PodTransformationFxPlan.evaluatePulseArrival(
                                skinPulsePos,
                                1.0f,
                                ClientMorphState.phase() == MorphPhase.INJECTING || ClientMorphState.phase() == MorphPhase.PARTIAL_MORPH
                        );
                float limbsPaintP = MorphProportionMath.limbSkinSpreadProgress(limbsP);
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarAlignmentOffset avatarAlignOffset =
                        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarAlignmentOffset.ZERO;
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarLeftLegFit =
                        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarRightLegFit =
                        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarTorsoFit =
                        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarHeadFit =
                        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
                boolean hasLeftLegGrid = false;
                boolean hasRightLegGrid = false;
                boolean resizingLeftArmAvatar = false;
                boolean resizingRightArmAvatar = false;
                boolean resizingLeftLegAvatar = false;
                boolean resizingRightLegAvatar = false;
                boolean resizingTorsoAvatar = false;
                boolean resizingHeadAvatar = false;
                if (isCustomAvatar && targetProps.valid()) {
                    dev.biosplice.morph.StageProgresses stageProgresses = ClientMorphState.stageProgresses();
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarVisualGeometry avatarGeom =
                            ClientAvatarMorphController.activeVisualGeometry();
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionHierarchyGates avatarGates =
                            ClientAvatarMorphController.activeRegionHierarchyGates();
                    dev.biosplice.domain.rig.RegionVoxelCarveGrid.AvatarCarveVolumes avatarCarveVolumes =
                            ClientAvatarMorphController.activeCarveVolumes();
                    dev.biosplice.domain.avatar.PartRegionMask avatarMapped =
                            ClientAvatarMorphController.activeMappedCoreRegions();
                    avatarAlignOffset = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeAvatarAlignmentOffset(
                            stageProgresses,
                            avatarGeom,
                            targetProps,
                            swapPlan.allowsPreHeadTorsoBlend()
                    );
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase leftArmPhase =
                            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                                    BodyRegion.LEFT_ARM,
                                    stageProgresses,
                                    avatarGeom,
                                    targetProps.hasSwappableTorso(),
                                    targetProps.hasCoreTorso(),
                                    avatarGates
                            );
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase rightArmPhase =
                            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                                    BodyRegion.RIGHT_ARM,
                                    stageProgresses,
                                    avatarGeom,
                                    targetProps.hasSwappableTorso(),
                                    targetProps.hasCoreTorso(),
                                    avatarGates
                            );
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase leftLegPhase =
                            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                                    BodyRegion.LEFT_LEG,
                                    stageProgresses,
                                    avatarGeom,
                                    targetProps.hasSwappableTorso(),
                                    targetProps.hasCoreTorso(),
                                    avatarGates
                            );
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase rightLegPhase =
                            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                                    BodyRegion.RIGHT_LEG,
                                    stageProgresses,
                                    avatarGeom,
                                    targetProps.hasSwappableTorso(),
                                    targetProps.hasCoreTorso(),
                                    avatarGates
                            );
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase torsoSubPhase =
                            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                                    BodyRegion.TORSO,
                                    stageProgresses,
                                    avatarGeom,
                                    targetProps.hasSwappableTorso(),
                                    targetProps.hasCoreTorso(),
                                    avatarGates
                            );
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase headSubPhase =
                            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                                    BodyRegion.HEAD,
                                    stageProgresses,
                                    avatarGeom,
                                    targetProps.hasSwappableTorso(),
                                    targetProps.hasCoreTorso(),
                                    avatarGates
                            );
                    resizingLeftArmAvatar = isRegionResizingWithGrid(BodyRegion.LEFT_ARM, avatarMapped, leftArmPhase, avatarCarveVolumes);
                    resizingRightArmAvatar = isRegionResizingWithGrid(BodyRegion.RIGHT_ARM, avatarMapped, rightArmPhase, avatarCarveVolumes);
                    resizingLeftLegAvatar = isRegionResizingWithGrid(BodyRegion.LEFT_LEG, avatarMapped, leftLegPhase, avatarCarveVolumes);
                    resizingRightLegAvatar = isRegionResizingWithGrid(BodyRegion.RIGHT_LEG, avatarMapped, rightLegPhase, avatarCarveVolumes);
                    resizingTorsoAvatar = isRegionResizingWithGrid(BodyRegion.TORSO, avatarMapped, torsoSubPhase, avatarCarveVolumes);
                    resizingHeadAvatar = isRegionResizingWithGrid(BodyRegion.HEAD, avatarMapped, headSubPhase, avatarCarveVolumes);
                    limbsPaintP = leftLegPhase.envelopePaintProgress();
                    torsoSkinP = (targetProps.hasSwappableTorso() && targetProps.hasCoreTorso())
                            ? torsoSubPhase.envelopePaintProgress()
                            : torsoSkinP;
                    headSkinP = headSubPhase.envelopePaintProgress();
                    hasLeftLegGrid = avatarCarveVolumes.leftLeg() instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid;
                    hasRightLegGrid = avatarCarveVolumes.rightLeg() instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid;
                    avatarLeftLegFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                            BodyRegion.LEFT_LEG,
                            leftLegPhase,
                            avatarCarveVolumes.leftLeg(),
                            pm.leftLeg.x / 16.0f,
                            pm.leftLeg.y / 16.0f,
                            pm.leftLeg.z / 16.0f,
                            targetProps.legX(),
                            targetProps.legY(),
                            targetProps.legZ()
                    );
                    avatarRightLegFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                            BodyRegion.RIGHT_LEG,
                            rightLegPhase,
                            avatarCarveVolumes.rightLeg(),
                            pm.rightLeg.x / 16.0f,
                            pm.rightLeg.y / 16.0f,
                            pm.rightLeg.z / 16.0f,
                            targetProps.legX(),
                            targetProps.legY(),
                            targetProps.legZ()
                    );
                    avatarTorsoFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                            BodyRegion.TORSO,
                            torsoSubPhase,
                            avatarCarveVolumes.torso(),
                            pm.body.x / 16.0f,
                            pm.body.y / 16.0f + avatarAlignOffset.bodyDyBlocks(),
                            pm.body.z / 16.0f,
                            targetProps.torsoX(),
                            targetProps.torsoY(),
                            targetProps.torsoZ()
                    );
                    avatarHeadFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                            BodyRegion.HEAD,
                            headSubPhase,
                            avatarCarveVolumes.head(),
                            pm.head.x / 16.0f,
                            pm.head.y / 16.0f + avatarAlignOffset.headDyBlocks(),
                            pm.head.z / 16.0f,
                            targetProps.headX(),
                            targetProps.headY(),
                            targetProps.headZ()
                    );
                    int fallbackArgb = liquidPalette[0] | 0xFF000000;
                    int torsoArgb = resolveAvatarRegionArgb(avatarCarveVolumes.torso(), fallbackArgb);
                    int headArgb = resolveAvatarRegionArgb(avatarCarveVolumes.head(), torsoArgb);
                    int leftLegArgb = resolveAvatarRegionArgb(avatarCarveVolumes.leftLeg(), torsoArgb);
                    int rightLegArgb = resolveAvatarRegionArgb(avatarCarveVolumes.rightLeg(), leftLegArgb);
                    int leftArmArgb = resolveAvatarRegionArgb(avatarCarveVolumes.leftArm(), torsoArgb);
                    int rightArmArgb = resolveAvatarRegionArgb(avatarCarveVolumes.rightArm(), leftArmArgb);
                    targetKey = "figura|" + headArgb + "|" + torsoArgb + "|" + leftLegArgb + "|" + rightLegArgb + "|" + leftArmArgb + "|" + rightArmArgb;
                    pixelsResult = new ClientMobTextureCache.FilledPixelsResult.Ready(
                            getOrBuildAvatarTargetSkinPixels(targetKey, headArgb, torsoArgb, leftLegArgb, rightLegArgb, leftArmArgb, rightArmArgb)
                    );
                }
                float kickedLimbsP = limbsPaintP > 0.005f ? Math.min(1.0f, limbsPaintP + skinPulse.skinWaveKick()) : limbsPaintP;
                float kickedTorsoP = torsoSkinP > 0.005f ? Math.min(1.0f, torsoSkinP + skinPulse.skinWaveKick()) : torsoSkinP;
                float kickedHeadP = headSkinP > 0.005f ? Math.min(1.0f, headSkinP + skinPulse.skinWaveKick()) : headSkinP;
                DirectionalMorphSkinCache.OverlayLookup overlayLookup = pixelsResult instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels)
                        ? DirectionalMorphSkinCache.getOverlayTexture(subjectPlayer.getUUID(), targetKey, targetPixels, liquidPalette[0], kickedLimbsP, kickedTorsoP, kickedHeadP, torsoOrigin, headOrigin)
                        : DirectionalMorphSkinCache.OverlayLookup.Unavailable.INSTANCE;
                boolean hideLeftArmAvatar = resizingLeftArmAvatar || (isCustomAvatar && ClientAvatarMorphController.isVanillaRegionHidden(state.id, subjectPlayer.getUUID(), BodyRegion.LEFT_ARM));
                boolean hideRightArmAvatar = resizingRightArmAvatar || (isCustomAvatar && ClientAvatarMorphController.isVanillaRegionHidden(state.id, subjectPlayer.getUUID(), BodyRegion.RIGHT_ARM));
                boolean hideLeftLegAvatar = resizingLeftLegAvatar || (isCustomAvatar && ClientAvatarMorphController.isVanillaRegionHidden(state.id, subjectPlayer.getUUID(), BodyRegion.LEFT_LEG));
                boolean hideRightLegAvatar = resizingRightLegAvatar || (isCustomAvatar && ClientAvatarMorphController.isVanillaRegionHidden(state.id, subjectPlayer.getUUID(), BodyRegion.RIGHT_LEG));
                boolean hideTorsoAvatar = resizingTorsoAvatar || (isCustomAvatar && ClientAvatarMorphController.isVanillaRegionHidden(state.id, subjectPlayer.getUUID(), BodyRegion.TORSO));
                boolean hideHeadAvatar = resizingHeadAvatar || (isCustomAvatar && ClientAvatarMorphController.isVanillaRegionHidden(state.id, subjectPlayer.getUUID(), BodyRegion.HEAD));
                float avatarBodyDy = avatarAlignOffset.bodyDyBlocks();
                float avatarHeadDy = avatarAlignOffset.headDyBlocks();
                float leftLegDx = hasLeftLegGrid ? avatarLeftLegFit.dxBlocks() : 0.0f;
                float leftLegDy = hasLeftLegGrid ? avatarLeftLegFit.dyBlocks() : avatarBodyDy;
                float leftLegDz = hasLeftLegGrid ? avatarLeftLegFit.dzBlocks() : 0.0f;
                float rightLegDx = hasRightLegGrid ? avatarRightLegFit.dxBlocks() : 0.0f;
                float rightLegDy = hasRightLegGrid ? avatarRightLegFit.dyBlocks() : avatarBodyDy;
                float rightLegDz = hasRightLegGrid ? avatarRightLegFit.dzBlocks() : 0.0f;
                float bodyShiftX = avatarTorsoFit.dxBlocks();
                float bodyShiftY = avatarBodyDy + avatarTorsoFit.dyBlocks();
                float bodyShiftZ = avatarTorsoFit.dzBlocks();
                float headShiftX = avatarHeadFit.dxBlocks();
                float headShiftY = avatarHeadDy + avatarHeadFit.dyBlocks();
                float headShiftZ = avatarHeadFit.dzBlocks();
                if (overlayLookup instanceof DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier directionalTex)) {
                    if (limbsPaintP > 0.005f) {
                        if (!wipingArms && !swapPlan.hidePlayerArms()) {
                            if (!hideLeftArmAvatar) {
                                submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.leftArm, 1.06f, 0.0625f, 0.3125f, 0.125f, 0.375f, 0.125f, 0.0f, avatarBodyDy, 0.0f);
                            }
                            if (!hideRightArmAvatar) {
                                submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.rightArm, 1.06f, -0.0625f, 0.3125f, 0.125f, 0.375f, 0.125f, 0.0f, avatarBodyDy, 0.0f);
                            }
                        }
                        if (!wipingLegs && !swapPlan.hidePlayerLegs()) {
                            if (!hideLeftLegAvatar) {
                                submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.leftLeg, 1.06f, 0.0f, 0.375f, 0.125f, 0.375f, 0.125f, leftLegDx, leftLegDy, leftLegDz);
                            }
                            if (!hideRightLegAvatar) {
                                submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.rightLeg, 1.06f, 0.0f, 0.375f, 0.125f, 0.375f, 0.125f, rightLegDx, rightLegDy, rightLegDz);
                            }
                        }
                    }
                    if (torsoSkinP > 0.005f && !wipingTorso && !swapPlan.hidePlayerTorso() && !hideTorsoAvatar) {
                        submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.body, 1.06f, 0.0f, 0.375f, 0.25f, 0.375f, 0.125f, bodyShiftX, bodyShiftY, bodyShiftZ);
                    }
                    if (headSkinP > 0.005f && !wipingHead && !swapPlan.hidePlayerHead() && !hideHeadAvatar) {
                        submitDirectionalPart(collector, poseStack, directionalTex, packedLight, pm.head, 1.06f, 0.0f, -0.25f, 0.25f, 0.25f, 0.25f, headShiftX, headShiftY, headShiftZ);
                        if (headOutwardLayerP > 0.01f) {
                            submitOutwardHeadGrowthLayers(
                                    collector, poseStack, directionalTex, packedLight, pm.head,
                                    targetProps, headOutwardLayerP
                            );
                        }
                    }
                } else {
                    if (ClientMorphState.resolveTargetSkinTexture() instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier liveMobTex)) {
                        if (!wipingArms && !swapPlan.hidePlayerArms()) {
                            if (!hideLeftArmAvatar) {
                                submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.leftArm, limbsPaintP, 1.06f, 0.0625f, 0.3125f);
                            }
                            if (!hideRightArmAvatar) {
                                submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.rightArm, limbsPaintP, 1.06f, -0.0625f, 0.3125f);
                            }
                        }
                        if (!wipingLegs && !swapPlan.hidePlayerLegs()) {
                            if (!hideLeftLegAvatar) {
                                submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.leftLeg, limbsPaintP, 1.06f, 0.0f, 0.375f);
                            }
                            if (!hideRightLegAvatar) {
                                submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.rightLeg, limbsPaintP, 1.06f, 0.0f, 0.375f);
                            }
                        }
                        if (!wipingTorso && !swapPlan.hidePlayerTorso() && !hideTorsoAvatar) {
                            submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.body, torsoSkinP, 1.06f, 0.0f, 0.375f);
                        }
                        if (!wipingHead && !swapPlan.hidePlayerHead() && !hideHeadAvatar) {
                            submitWavePart(collector, poseStack, liveMobTex, packedLight, pm.head, headSkinP, 1.06f, 0.0f, -0.25f);
                        }
                    }
                }
                if (wipingArms || wipingLegs || wipingTorso || wipingHead) {
                    Identifier playerSkinTex = state.skin.body().texturePath();
                    if (swapPlan.arms() instanceof BodySwapPlan.LimbState.Absorbing armAbsorb && armAbsorb.visibleFraction().value() > 0.01f) {
                        float armVis = armAbsorb.visibleFraction().value();
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, overlayLookup, packedLight, pm.leftArm, ClientMobModelMorpher.OuterLayer.of(state.showLeftSleeve, pm.leftSleeve), armVis, liquidPalette[0]);
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, overlayLookup, packedLight, pm.rightArm, ClientMobModelMorpher.OuterLayer.of(state.showRightSleeve, pm.rightSleeve), armVis, liquidPalette[0]);
                    }
                    if (swapPlan.legs() instanceof BodySwapPlan.LimbState.Absorbing legAbsorb && legAbsorb.visibleFraction().value() > 0.01f) {
                        float legVis = legAbsorb.visibleFraction().value();
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, overlayLookup, packedLight, pm.leftLeg, ClientMobModelMorpher.OuterLayer.of(state.showLeftPants, pm.leftPants), legVis, liquidPalette[0]);
                        ClientMobModelMorpher.submitWipedPlayerLimb(collector, poseStack, playerSkinTex, overlayLookup, packedLight, pm.rightLeg, ClientMobModelMorpher.OuterLayer.of(state.showRightPants, pm.rightPants), legVis, liquidPalette[0]);
                    }
                    if (swapPlan.torso() instanceof BodySwapPlan.RegionState.DissolvingToOrbit(dev.biosplice.type.UnitInterval torsoVisible, _, _)
                            && torsoVisible.value() > 0.01f) {
                        ClientMobModelMorpher.submitWipedPlayerTorso(collector, poseStack, playerSkinTex, overlayLookup, packedLight, pm.body, ClientMobModelMorpher.OuterLayer.of(state.showJacket, pm.jacket), torsoVisible.value(), liquidPalette[0]);
                    }
                    if (swapPlan.head() instanceof BodySwapPlan.RegionState.MergingIntoCore(dev.biosplice.type.UnitInterval headVisible)
                            && headVisible.value() > 0.01f) {
                        ClientMobModelMorpher.submitWipedPlayerHead(collector, poseStack, playerSkinTex, overlayLookup, packedLight, pm.head, ClientMobModelMorpher.OuterLayer.of(state.showHat, pm.hat), headVisible.value(), liquidPalette[0], morphPolicy.headDissolveClipDirection());
                    }
                }
                if (isCustomAvatar && targetProps.valid()) {
                    submitAvatarVoxelCarveShells(
                            collector,
                            poseStack,
                            pm,
                            targetProps,
                            avatarLeftLegFit,
                            avatarRightLegFit,
                            avatarTorsoFit,
                            avatarHeadFit,
                            liquidPalette[0] | 0xFF000000
                    );
                }
            }

            MorphPhase curPhase = ClientMorphState.phase();
            boolean curRestrained = ClientMorphState.isRestrained();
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
            boolean slimeMob = morphPolicy.topology().isProceduralCube();
            CubeMorphGeometry.CubeBodyPose cubePose = (slimeMob && ClientMorphState.isTransforming())
                    ? CubeMorphGeometry.evaluate(torsoPNow, headPNow, ticks)
                    : CubeMorphGeometry.CubeBodyPose.HIDDEN;

            boolean hasRealSwappableModel = targetProps.valid();
            if (anatomy > 0.02f && !hasRealSwappableModel) {
                collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                        renderTargetAnatomy(pose, vc, mob, anatomy, torsoPNow, headPNow, ticks));
            }
            float activeSkinP = Math.max(limbsPNow, Math.max(torsoPNow, headPNow));
            dev.biosplice.morph.PodTransformationFxPlan.PulseArrivalSample fxPulse =
                    dev.biosplice.morph.PodTransformationFxPlan.evaluatePulseArrival(pulsePos, 1.0f, injecting);
            dev.biosplice.morph.PodTransformationFxPlan.SubdermalCreepSample creepSample =
                    dev.biosplice.morph.PodTransformationFxPlan.evaluateSubdermalCreep(curPhase, mob, activeSkinP, liquidPalette[0], fxPulse.arrivalFlash());
            dev.biosplice.morph.PodTransformationFxPlan.ElementalReaction elementalReaction =
                    dev.biosplice.morph.PodTransformationFxPlan.classifyElementalReaction(curPhase, mob, anatomy);
            dev.biosplice.morph.PodTransformationFxPlan.AcousticCalibrationSample acousticRing =
                    dev.biosplice.morph.PodTransformationFxPlan.evaluateAcousticRingVisual(curPhase, headPNow, ticks);
            dev.biosplice.morph.PodTransformationFxPlan.EmergencyAbortSample abortSample =
                    dev.biosplice.morph.PodTransformationFxPlan.evaluateEmergencyAbort(ClientMorphState.abortTicksRemaining());
            if (creepSample.active()
                    || !(elementalReaction instanceof dev.biosplice.morph.PodTransformationFxPlan.ElementalReaction.None)
                    || acousticRing.active()
                    || abortSample.active()) {
                collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                    PodEffectsRenderer.renderSubdermalCreep(pose, vc, creepSample, ticks);
                    PodEffectsRenderer.renderElementalReaction(pose, vc, elementalReaction, ticks);
                    PodEffectsRenderer.renderAcousticCalibrationRing(pose, vc, acousticRing, -0.25f, liquidPalette[0]);
                    PodEffectsRenderer.renderEmergencyAbortPurge(pose, vc, abortSample, ticks);
                });
            }

            boolean hasBabyScale = curTargetBaby && babyP > 0.02f;
            float visualFitScale = ClientMorphState.visualHitboxFitScale();
            float baseBabyScale = hasBabyScale ? (1.0f - 0.50f * babyP) : 1.0f;
            float combinedAvatarScale = baseBabyScale * visualFitScale;
            boolean hasAvatarScale = Math.abs(combinedAvatarScale - 1.0f) > 0.005f;
            boolean hasSpineTilt = (curQuadruped || morphPolicy.topology().isHorizontal()) && spineP > 0.02f;
            Matrix4f modelToUpright = ClientMobModelMorpher.buildModelToUprightMatrix(hasSpineTilt, spineP, combinedAvatarScale);
            PlayerModel pm = getParentModel();
            float wristAnchorY = wipingArms ? MorphProportionMath.slideLimbAnchorY(0.06f, 0.56f, swapPlan.arms().absorbVisibleFraction()) : 0.56f;
            float ankleAnchorY = wipingLegs ? MorphProportionMath.slideLimbAnchorY(0.06f, 0.68f, swapPlan.legs().absorbVisibleFraction()) : 0.68f;
            float[] headPos = transformModelPartPoint(pm.head, 0.0f, -0.25f, 0.0f, modelToUpright);
            float[] leftWristPos = transformModelPartPoint(pm.leftArm, 0.0625f, wristAnchorY, 0.0f, modelToUpright);
            float[] rightWristPos = transformModelPartPoint(pm.rightArm, -0.0625f, wristAnchorY, 0.0f, modelToUpright);
            float[] leftAnklePos = transformModelPartPoint(pm.leftLeg, 0.0f, ankleAnchorY, 0.0f, modelToUpright);
            float[] rightAnklePos = transformModelPartPoint(pm.rightLeg, 0.0f, ankleAnchorY, 0.0f, modelToUpright);
            float avatarBodyShiftY = 0.0f;
            if (isCustomAvatar && targetProps.valid()) {
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarAlignmentOffset alignOffset =
                        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeAvatarAlignmentOffset(
                                ClientMorphState.stageProgresses(),
                                ClientAvatarMorphController.activeVisualGeometry(),
                                targetProps,
                                swapPlan.allowsPreHeadTorsoBlend()
                        );
                avatarBodyShiftY = alignOffset.bodyDyBlocks() * combinedAvatarScale;
                float headShiftY = alignOffset.headDyBlocks() * combinedAvatarScale;
                headPos[1] += headShiftY;
                leftWristPos[1] += avatarBodyShiftY;
                rightWristPos[1] += avatarBodyShiftY;
                leftAnklePos[1] += avatarBodyShiftY;
                rightAnklePos[1] += avatarBodyShiftY;
            }
            float babyCuffScale = combinedAvatarScale;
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
            RestraintRigKinematics.CuffOrientation rightWristOrient;
            RestraintRigKinematics.CuffOrientation leftWristOrient;
            if (!hasSpineTilt && !curQuadruped) {
                rightWristOrient = RestraintRigKinematics.CuffOrientation.fromModelPart(pm.rightArm.xRot, pm.rightArm.yRot, pm.rightArm.zRot);
                leftWristOrient = RestraintRigKinematics.CuffOrientation.fromModelPart(pm.leftArm.xRot, pm.leftArm.yRot, pm.leftArm.zRot);
            } else {
                RestraintRigKinematics.CuffOrientation fallback = defaultWristVertical
                        ? RestraintRigKinematics.CuffOrientation.HORIZONTAL_X
                        : RestraintRigKinematics.CuffOrientation.VERTICAL_Y;
                rightWristOrient = fallback;
                leftWristOrient = fallback;
            }
            dev.biosplice.morph.RestraintAnchorMapper.AnchorSet playerAnchors = new dev.biosplice.morph.RestraintAnchorMapper.AnchorSet(
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(rightWristPos[0], rightWristPos[1], rightWristPos[2], wristCuffHalf, rightWristOrient),
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(leftWristPos[0], leftWristPos[1], leftWristPos[2], wristCuffHalf, leftWristOrient),
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(rightAnklePos[0], rightAnklePos[1], rightAnklePos[2], ankleCuffHalf, RestraintRigKinematics.CuffOrientation.VERTICAL_Y),
                    new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(leftAnklePos[0], leftAnklePos[1], leftAnklePos[2], ankleCuffHalf, RestraintRigKinematics.CuffOrientation.VERTICAL_Y)
            );
            dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout targetLimbLayout = ClientMorphState.isTransforming()
                    ? ClientMobModelMorpher.getTargetLimbLayout(ClientMorphState.mobId(), curTargetBaby, ClientMorphState.targetVariant(), babyP, visualFitScale)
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
                torsoCenterPos[1] += avatarBodyShiftY;
                torsoCoreDims = RestraintRigKinematics.computeLimblessTorsoCuffDimensions(
                        pm.body.xScale, pm.body.yScale, pm.body.zScale, babyCuffScale, torsoCuffAxis
                );
            }
            float headScaleX = Math.max(0.25f, Math.min(4.50f, Math.abs(pm.head.xScale)));
            float headScaleY = Math.max(0.25f, Math.min(4.50f, Math.abs(pm.head.yScale)));
            float headScaleZ = Math.max(0.25f, Math.min(4.50f, Math.abs(pm.head.zScale)));

            poseStack.pushPose();
            if (hasSpineTilt || hasAvatarScale) {
                poseStack.translate(0.0, 1.501, 0.0);
                poseStack.scale(1.0f / 0.9375f, 1.0f / 0.9375f, 1.0f / 0.9375f);
                poseStack.scale(-1.0f, -1.0f, 1.0f);
                if (hasSpineTilt) {
                    poseStack.translate(0.0, 0.58 * spineP, 0.0);
                    ClientRenderMath.rotateXDeg(poseStack, 76.0f * spineP);
                    poseStack.translate(0.0, -0.72 * spineP, 0.0);
                }
                if (hasAvatarScale) {
                    float inv = 1.0f / Math.max(0.20f, combinedAvatarScale);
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
                        ClientMorphState.torsoProgress(),
                        visualFitScale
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
                    LATCHED_TORSO_ARM_BY_ENTITY.remove(subjectPlayer.getId());
                    return;
                }

                float babyScale = combinedAvatarScale;
                float effectiveHelmetP = morphPolicy.resolveHelmetExtend(helmetP, swapPlan);
                if (effectiveHelmetP > 0.01f) {
                    float pehkuiH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(subjectPlayer).getScale());
                    float relHelmet = curHelmetY > 0.0
                            ? (float) (curHelmetY - subjectPlayer.getY())
                            : 2.8f;
                    float ceilingY = Math.min(-0.95f, 1.501f - (Math.max(1.2f, Math.min(6.5f, relHelmet)) + 0.35f) / (pehkuiH * 0.9375f));
                    float hx = headPos[0];
                    float hy = headPos[1];
                    float hz = headPos[2];
                    float halfW = Math.max(0.09f, 0.30f * headScaleX * babyScale);
                    float halfH = Math.max(0.09f, 0.28f * headScaleY * babyScale);
                    float halfD = Math.max(0.09f, 0.30f * headScaleZ * babyScale);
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
                        halfD = hb.halfW();
                        topY = hb.topY();
                        botY = hb.botY();
                    }
                    RestraintBoxRenderer.renderStasisHelmetAssembly(
                            pose, vc, ceilingY, hx, topY, botY, hz, halfW, halfD,
                            effectiveHelmetP, injecting, pulsesEnabled, pulsePos, liquidPalette, ticks / 20,
                            rig.pinDepth(), rig.retracting()
                    );
                }

                boolean[] usedAnchors = new boolean[0];
                if (wristP > 0.05f || ankleP > 0.05f) {
                    List<LimbRigTarget> activeTargets = new ArrayList<>();
                    if (wristP > 0.05f) {
                        var ru = resolvedAnchors.rightUpper();
                        var lu = resolvedAnchors.leftUpper();
                        activeTargets.add(new LimbRigTarget(ru.x(), ru.y(), ru.z(), wristP, ru.cuffHalf(), ru.orientation()));
                        activeTargets.add(new LimbRigTarget(lu.x(), lu.y(), lu.z(), wristP, lu.cuffHalf(), lu.orientation()));
                    }
                    if (ankleP > 0.05f) {
                        var rl = resolvedAnchors.rightLower();
                        var ll = resolvedAnchors.leftLower();
                        activeTargets.add(new LimbRigTarget(rl.x(), rl.y(), rl.z(), ankleP, rl.cuffHalf(), rl.orientation()));
                        activeTargets.add(new LimbRigTarget(ll.x(), ll.y(), ll.z(), ankleP, ll.cuffHalf(), ll.orientation()));
                    }
                    float armP = Math.max(wristP, ankleP);
                    usedAnchors = renderConnectedArmTargets(mc, subjectPlayer, bodyRot, activeTargets, armP, injecting && pulsesEnabled, pulsePos, 0.9375f, liquidPalette, ticks / 20, rig, pose, vc);
                }

                if (swapPlan.anatomy().isLimbless()) {
                    RestraintRigKinematics.ArmRigState coreRig = RestraintRigKinematics.evaluateLimblessCoreRig(
                            true, limbsPNow, curPhase, ClientMorphState.stabilizeProgress(),
                            swapPlan.torso(), targetProps.isOrbitingOnlyTorso()
                    );
                    if (coreRig.phase() instanceof RestraintRigKinematics.RigPhase.Stowed) {
                        LATCHED_TORSO_ARM_BY_ENTITY.remove(subjectPlayer.getId());
                    } else {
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

    private static final float MIN_DIRECTIONAL_SHELL_OFFSET = 0.012f;

    static void submitDirectionalPart(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier tex,
            int packedLight,
            net.minecraft.client.model.geom.ModelPart part,
            float inflate,
            float centerOffsetX,
            float centerOffsetY
    ) {
        submitDirectionalPart(collector, poseStack, tex, packedLight, part, inflate, centerOffsetX, centerOffsetY, 0.125f, 0.375f, 0.125f);
    }

    static void submitDirectionalPart(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier tex,
            int packedLight,
            net.minecraft.client.model.geom.ModelPart part,
            float inflate,
            float centerOffsetX,
            float centerOffsetY,
            float halfExtentX,
            float halfExtentY,
            float halfExtentZ
    ) {
        submitDirectionalPart(collector, poseStack, tex, packedLight, part, inflate, centerOffsetX, centerOffsetY, halfExtentX, halfExtentY, halfExtentZ, 0.0f, 0.0f, 0.0f);
    }

    static void submitDirectionalPart(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier tex,
            int packedLight,
            net.minecraft.client.model.geom.ModelPart part,
            float inflate,
            float centerOffsetX,
            float centerOffsetY,
            float halfExtentX,
            float halfExtentY,
            float halfExtentZ,
            float pivotShiftX,
            float pivotShiftY,
            float pivotShiftZ
    ) {
        if (!part.visible) {
            return;
        }
        Vector3f localCenter = SCRATCH_LOCAL_CENTER.set(centerOffsetX * part.xScale, centerOffsetY * part.yScale, 0.0f);
        localCenter.rotate(SCRATCH_PART_ROT.rotationZYX(part.zRot, part.yRot, part.xRot));
        float cx = part.x / 16.0f + pivotShiftX + localCenter.x;
        float cy = part.y / 16.0f + pivotShiftY + localCenter.y;
        float cz = part.z / 16.0f + pivotShiftZ + localCenter.z;
        float ix = Math.max(inflate, 1.0f + MIN_DIRECTIONAL_SHELL_OFFSET / Math.max(0.02f, halfExtentX * Math.abs(part.xScale)));
        float iy = Math.max(inflate, 1.0f + MIN_DIRECTIONAL_SHELL_OFFSET / Math.max(0.02f, halfExtentY * Math.abs(part.yScale)));
        float iz = Math.max(inflate, 1.0f + MIN_DIRECTIONAL_SHELL_OFFSET / Math.max(0.02f, halfExtentZ * Math.abs(part.zScale)));
        poseStack.pushPose();
        poseStack.translate(cx, cy, cz);
        poseStack.scale(ix, iy, iz);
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

    private static void submitOutwardHeadGrowthLayers(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            Identifier tex,
            int packedLight,
            net.minecraft.client.model.geom.ModelPart headPart,
            MorphProportionMath.TargetProportions targetProps,
            float outwardProgress
    ) {
        if (!headPart.visible || outwardProgress <= 0.01f) {
            return;
        }
        float curX = Math.max(0.20f, Math.abs(headPart.xScale));
        float curY = Math.max(0.20f, Math.abs(headPart.yScale));
        float curZ = Math.max(0.20f, Math.abs(headPart.zScale));
        float ratioX = Math.max(1.06f, targetProps.headX() / curX);
        float ratioY = Math.max(1.06f, targetProps.headY() / curY);
        float ratioZ = Math.max(1.06f, targetProps.headZ() / curZ);
        Vector3f localCenter = SCRATCH_LOCAL_CENTER.set(0.0f, -0.25f * headPart.yScale, 0.0f);
        localCenter.rotate(SCRATCH_PART_ROT.rotationZYX(headPart.zRot, headPart.yRot, headPart.xRot));
        float cx = headPart.x / 16.0f + localCenter.x;
        float cy = headPart.y / 16.0f + localCenter.y;
        float cz = headPart.z / 16.0f + localCenter.z;
        int layerCount = 3;
        for (int i = 0; i < layerCount; i++) {
            float layerStart = i / (float) layerCount;
            float layerEnd = (i + 1) / (float) layerCount;
            float layerP = MorphProportionMath.smoothRange(outwardProgress, layerStart * 0.82f, layerEnd);
            if (layerP <= 0.02f) {
                continue;
            }
            float tierFrac = (i + 1) / (float) layerCount;
            float sx = 1.06f + (ratioX - 1.06f) * tierFrac * layerP;
            float sy = 1.06f + (ratioY - 1.06f) * tierFrac * layerP;
            float sz = 1.06f + (ratioZ - 1.06f) * tierFrac * layerP;
            float fadeOut = 1.0f - 0.45f * MorphProportionMath.smoothRange(outwardProgress, 0.72f, 1.0f);
            int alpha = Math.max(36, Math.min(200, Math.round((0.55f - 0.12f * i) * layerP * fadeOut * 255.0f)));
            int tint = (alpha << 24) | 0xFFFFFF;
            poseStack.pushPose();
            poseStack.translate(cx, cy, cz);
            poseStack.scale(sx, sy, sz);
            poseStack.translate(-cx, -cy, -cz);
            collector.submitModelPart(
                    headPart,
                    poseStack,
                    RenderTypes.entityTranslucent(tex),
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    null,
                    tint
            );
            poseStack.popPose();
        }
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
        Vector3f localCenter = SCRATCH_LOCAL_CENTER.set(centerOffsetX * part.xScale, centerOffsetY * part.yScale, 0.0f);
        localCenter.rotate(SCRATCH_PART_ROT.rotationZYX(part.zRot, part.yRot, part.xRot));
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

    public static void renderFirstPersonHandFeatures(
            PoseStack.Pose pose,
            VertexConsumer vc,
            dev.biosplice.morph.FirstPersonHandPlan.HandPreviewState plan,
            int accentRgb
    ) {
        float g = plan.featureGrowth();
        if (g <= 0.03f) {
            return;
        }
        int baseCol = 0xEE000000 | (accentRgb & 0x00FFFFFF);
        int tipCol = 0xFF1F2937;
        switch (plan.style()) {
            case dev.biosplice.morph.FirstPersonHandPlan.HandMorphStyle.SproutClaws(int clawCount) -> {
                int count = Math.max(2, Math.min(4, clawCount));
                float len = 0.18f * g;
                for (int i = 0; i < count; i++) {
                    float ox = -0.065f + (count == 1 ? 0.0f : (0.13f * i / (count - 1)));
                    drawBox(pose, vc, ox - 0.016f, 0.58f, -0.04f, ox + 0.016f, 0.625f + len, 0.0f, tipCol);
                }
            }
            case dev.biosplice.morph.FirstPersonHandPlan.HandMorphStyle.SproutFin() -> {
                float finW = 0.16f * g;
                drawBox(pose, vc, -0.125f - finW, 0.08f, -0.03f, -0.105f, 0.56f, 0.03f, baseCol);
                drawBox(pose, vc, 0.105f, 0.08f, -0.03f, 0.125f + finW * 0.65f, 0.52f, 0.03f, baseCol);
            }
            case dev.biosplice.morph.FirstPersonHandPlan.HandMorphStyle.SproutWing() -> {
                float span = 0.30f * g;
                drawBox(pose, vc, -0.125f - span, 0.04f, -0.04f, -0.105f, 0.54f, 0.04f, baseCol);
                drawBox(pose, vc, -0.125f - span * 0.85f, 0.36f, -0.02f, -0.105f, 0.60f, 0.02f, 0xCCFFFFFF);
            }
            case dev.biosplice.morph.FirstPersonHandPlan.HandMorphStyle.StandardLimb(),
                    dev.biosplice.morph.FirstPersonHandPlan.HandMorphStyle.DissolveLimbless() -> {
            }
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

    private record CachedArmAnchor(BlockPos blockPos, double x, double y, double z, Direction facing) {}

    private static final java.util.Map<Integer, BlockPos> LATCHED_TORSO_ARM_BY_ENTITY = new java.util.HashMap<>();
    private static final Vector3f SCRATCH_LOCAL_CENTER = new Vector3f();
    private static final Quaternionf SCRATCH_PART_ROT = new Quaternionf();

    static {
        dev.biosplice.util.ScopedCacheRegistry.register(dev.biosplice.util.CacheScope.CLIENT_SESSION, LATCHED_TORSO_ARM_BY_ENTITY::clear);
    }

    public static void resetCaches() {
        LATCHED_TORSO_ARM_BY_ENTITY.clear();
    }

    private static List<CachedArmAnchor> getScopedArmAnchors(net.minecraft.world.level.Level level, Entity subject) {
        List<BlockPos> scopedPositions = ClientMorphState.restraintArmsForEntity(subject.getId());
        if (scopedPositions.isEmpty()) {
            return List.of();
        }
        double sx = subject.getX();
        double sy = subject.getY() + subject.getBbHeight() * 0.5;
        double sz = subject.getZ();
        List<CachedArmAnchor> found = new ArrayList<>(scopedPositions.size());
        for (BlockPos pos : scopedPositions) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState st = level.getBlockState(pos);
            if (!(st.getBlock() instanceof RestraintArmBlock)) {
                continue;
            }
            Direction facing = st.hasProperty(RestraintArmBlock.FACING)
                    ? st.getValue(RestraintArmBlock.FACING)
                    : Direction.NORTH;
            double bx = pos.getX() + 0.5;
            double by = pos.getY() + 0.5;
            double bz = pos.getZ() + 0.5;
            double dx = sx - bx;
            double dy = sy - by;
            double dz = sz - bz;
            facing = RestraintRigKinematics.resolveInteriorArmFacing(
                    facing, dx, dy, dz,
                    dir -> {
                        BlockPos neighbor = pos.relative(dir);
                        return level.isLoaded(neighbor) && level.getBlockState(neighbor).getCollisionShape(level, neighbor).isEmpty();
                    }
            );
            found.add(new CachedArmAnchor(
                    pos.immutable(),
                    bx + facing.getStepX() * 0.505,
                    by + facing.getStepY() * 0.505,
                    bz + facing.getStepZ() * 0.505,
                    facing
            ));
        }
        return found;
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
        if (mc.player instanceof LocalPlayer) renderConnectedArms(mc, mc.player, bodyRot, targets, restraintP, injecting, pulsePos, modelScale, pose, vc);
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
        int cycle = subject.tickCount / 20;
        renderConnectedArms(mc, subject, bodyRot, targets, restraintP, injecting && BioSpliceConfig.get().enableLiquidPulses, pulsePos, modelScale, palette, cycle, rigState, pose, vc);
    }

    private record LimbRigTarget(
            float x,
            float y,
            float z,
            float extend,
            float cuffHalf,
            RestraintRigKinematics.CuffOrientation orientation
    ) {}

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
        List<LimbRigTarget> typedTargets = new ArrayList<>(targets.length);
        for (float[] target : targets) {
            float limbP = target.length > 3 ? target[3] : restraintP;
            boolean isHorizontalLimb = target.length <= 4 || target[4] >= 0.5f;
            float cuffHalf = target.length > 5 ? target[5] : 0.0f;
            RestraintRigKinematics.CuffOrientation orientation = isHorizontalLimb
                    ? RestraintRigKinematics.CuffOrientation.HORIZONTAL_X
                    : RestraintRigKinematics.CuffOrientation.VERTICAL_Y;
            typedTargets.add(new LimbRigTarget(target[0], target[1], target[2], limbP, cuffHalf, orientation));
        }
        return renderConnectedArmTargets(mc, subject, bodyRot, typedTargets, restraintP, injecting, pulsePos, modelScale, liquidPalette, pulseCycle, rigState, pose, vc);
    }

    private static boolean[] renderConnectedArmTargets(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            List<LimbRigTarget> targets,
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
        if (!(mc.level instanceof ClientLevel)) {
            return new boolean[0];
        }
        RestraintRigKinematics.ArmRigState resolvedRig = rigState;
        List<CachedArmAnchor> worldAnchors = getScopedArmAnchors(mc.level, subject);
        List<float[]> armAnchors = computeLocalArmAnchors(mc, subject, bodyRot, modelScale, pose, worldAnchors);
        if (armAnchors.isEmpty() || worldAnchors.size() != armAnchors.size()) {
            return new boolean[0];
        }
        net.minecraft.world.phys.Vec3 camPos = mc.gameRenderer.mainCamera().position();

        float pehkuiW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(subject).getScale()) * modelScale;
        float pehkuiH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(subject).getScale()) * modelScale;
        boolean isPlayerSubject = subject instanceof net.minecraft.world.entity.player.Player;
        boolean slimArm = isPlayerSubject
                && mc.getConnection() instanceof net.minecraft.client.multiplayer.ClientPacketListener connection
                && connection.getPlayerInfo(subject.getUUID()) instanceof net.minecraft.client.multiplayer.PlayerInfo info
                && info.getSkin().model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
        boolean quad = !isPlayerSubject && ClientMorphState.isQuadrupedMobId(
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(subject.getType()).toString(), false, "");
        boolean limbless = !isPlayerSubject && !quad && (subject.getBbWidth() >= subject.getBbHeight() * 0.72f);
        RestraintRigKinematics.ClampArchetype archetype = RestraintRigKinematics.classifyArchetype(isPlayerSubject, quad, limbless);
        float unscaledW = isPlayerSubject ? 0.6f : (subject.getBbWidth() / Math.max(0.15f, pehkuiW));
        float unscaledH = isPlayerSubject ? 1.8f : (subject.getBbHeight() / Math.max(0.15f, pehkuiH));
        RestraintRigKinematics.BoxDimensions baseBoxDims = RestraintRigKinematics.computeBoxDimensions(
                archetype, unscaledW, unscaledH, slimArm);

        boolean[] usedAnchor = new boolean[armAnchors.size()];
        for (LimbRigTarget target : targets) {
            int bestIdx = pickClosestAnchorIndex(armAnchors, usedAnchor, target.x(), target.y(), target.z(), false);
            if (bestIdx < 0) {
                break;
            }
            usedAnchor[bestIdx] = true;
            float limbP = target.extend();
            boolean isHorizontalLimb = target.orientation().axis() != RestraintRigKinematics.CuffAxis.VERTICAL_Y;
            RestraintRigKinematics.BoxDimensions boxDims = baseBoxDims;
            if (target.cuffHalf() > 0.01f) {
                float radialHalf = Math.max(0.022f, Math.min(0.26f, target.cuffHalf()));
                float axialHalf = Math.max(0.018f, Math.min(0.18f, radialHalf * 0.68f));
                boxDims = new RestraintRigKinematics.BoxDimensions(radialHalf, axialHalf, radialHalf);
            } else if (archetype == RestraintRigKinematics.ClampArchetype.HUMANOID_ARM && !isHorizontalLimb) {
                boxDims = RestraintRigKinematics.computeHumanoidLegCuffDimensions(unscaledW, unscaledH);
            }
            float boxLatch = limbP >= 0.99f ? resolvedRig.boxLatch() : Math.max(0.0f, Math.min(1.0f, (limbP - 0.80f) / 0.20f));
            renderSingleConnectedArm(
                    armAnchors.get(bestIdx),
                    worldAnchors.get(bestIdx),
                    camPos,
                    target.x(), target.y(), target.z(),
                    limbP, boxLatch, boxDims, isHorizontalLimb,
                    resolvedRig, injecting, pulsePos, liquidPalette, pulseCycle + bestIdx,
                    pose, vc, target.orientation(),
                    RestraintRigKinematics.InjectionTargetMode.LIMB_SHAFT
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
        if (!(mc.level instanceof ClientLevel)) {
            return;
        }
        if (coreRig.phase() instanceof RestraintRigKinematics.RigPhase.Stowed) {
            LATCHED_TORSO_ARM_BY_ENTITY.remove(subject.getId());
            return;
        }
        List<CachedArmAnchor> cached = getScopedArmAnchors(mc.level, subject);
        List<float[]> armAnchors = computeLocalArmAnchors(mc, subject, bodyRot, modelScale, pose, cached);
        if (armAnchors.isEmpty() || cached.size() != armAnchors.size()) {
            return;
        }
        net.minecraft.world.phys.Vec3 camPos = mc.gameRenderer.mainCamera().position();
        int bestIdx = -1;
        BlockPos latchedPos = LATCHED_TORSO_ARM_BY_ENTITY.get(subject.getId());
        if (latchedPos instanceof BlockPos) {
            for (int i = 0; i < cached.size(); i++) {
                if (latchedPos.equals(cached.get(i).blockPos())) {
                    bestIdx = i;
                    break;
                }
            }
        }
        if (bestIdx < 0) {
            boolean[] mask = usedAnchors.length == armAnchors.size() ? usedAnchors : new boolean[armAnchors.size()];
            bestIdx = pickClosestAnchorIndex(armAnchors, mask, torsoCenterPos[0], torsoCenterPos[1], torsoCenterPos[2], true);
            if (bestIdx < 0) {
                return;
            }
            LATCHED_TORSO_ARM_BY_ENTITY.put(subject.getId(), cached.get(bestIdx).blockPos());
        }
        float extend = Math.max(0.0f, coreRig.boxExtend());
        RestraintRigKinematics.CuffAxis resolvedAxis = cuffAxis;
        renderSingleConnectedArm(
                armAnchors.get(bestIdx),
                cached.get(bestIdx),
                camPos,
                torsoCenterPos[0], torsoCenterPos[1], torsoCenterPos[2],
                extend, coreRig.boxLatch(), torsoCoreDims, resolvedAxis == RestraintRigKinematics.CuffAxis.HORIZONTAL_Z,
                coreRig, injecting, pulsePos, liquidPalette, pulseCycle + bestIdx + 3,
                pose, vc, RestraintRigKinematics.CuffOrientation.ofAxis(resolvedAxis),
                RestraintRigKinematics.InjectionTargetMode.CENTER_CORE
        );
    }

    private static List<float[]> computeLocalArmAnchors(
            Minecraft mc,
            net.minecraft.world.entity.Entity subject,
            float bodyRot,
            float modelScale,
            PoseStack.Pose pose,
            List<CachedArmAnchor> cached
    ) {
        if (cached.isEmpty()) {
            return List.of();
        }
        {
            Matrix4f poseMat = pose.pose();
            if (Math.abs(poseMat.determinant()) > 1.0e-6f) {
                Matrix4f inv = new Matrix4f(poseMat).invert();
                net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.mainCamera().position();
                List<float[]> armAnchors = new ArrayList<>(cached.size());
                for (CachedArmAnchor anchor : cached) {
                    Vector4f localPos = new Vector4f(
                            (float) (anchor.x() - cam.x),
                            (float) (anchor.y() - cam.y),
                            (float) (anchor.z() - cam.z),
                            1.0f
                    );
                    inv.transform(localPos);
                    Vector4f localDir = new Vector4f(
                            anchor.facing().getStepX(),
                            anchor.facing().getStepY(),
                            anchor.facing().getStepZ(),
                            0.0f
                    );
                    inv.transform(localDir);
                    float dirLen = (float) Math.sqrt(
                            localDir.x * localDir.x + localDir.y * localDir.y + localDir.z * localDir.z
                    );
                    float lfx = dirLen > 1.0e-5f ? localDir.x / dirLen : 0.0f;
                    float lfy = dirLen > 1.0e-5f ? localDir.y / dirLen : 0.0f;
                    float lfz = dirLen > 1.0e-5f ? localDir.z / dirLen : 1.0f;
                    armAnchors.add(new float[]{localPos.x, localPos.y, localPos.z, lfx, lfy, lfz});
                }
                return armAnchors;
            }
        }
        double px = subject.getX();
        double py = subject.getY();
        double pz = subject.getZ();
        float pehkuiW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(subject).getScale()) * modelScale;
        float pehkuiH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(subject).getScale()) * modelScale;
        double rad = Math.toRadians(bodyRot);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);

        List<float[]> armAnchors = new ArrayList<>(cached.size());
        for (CachedArmAnchor anchor : cached) {
            float wx = (float) (anchor.x() - px);
            float wy = (float) (anchor.y() - py);
            float wz = (float) (anchor.z() - pz);
            float lx = (wx * cos + wz * sin) / pehkuiW;
            float ly = 1.501f - (wy / pehkuiH);
            float lz = (wx * sin - wz * cos) / pehkuiW;
            float fnx = anchor.facing().getStepX();
            float fny = -anchor.facing().getStepY();
            float fnz = anchor.facing().getStepZ();
            float lfx = fnx * cos + fnz * sin;
            float lfz = fnx * sin - fnz * cos;
            armAnchors.add(new float[]{lx, ly, lz, lfx, fny, lfz});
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
            if (usedAnchor[i]) {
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
            CachedArmAnchor worldAnchor,
            net.minecraft.world.phys.Vec3 camPos,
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
            RestraintRigKinematics.CuffOrientation orientation,
            RestraintRigKinematics.InjectionTargetMode targetMode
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
        {
            PoseStack.Pose worldPose = new PoseStack().last();
            float wax = (float) (worldAnchor.x() - camPos.x);
            float way = (float) (worldAnchor.y() - camPos.y);
            float waz = (float) (worldAnchor.z() - camPos.z);
            float wfx = worldAnchor.facing().getStepX();
            float wfy = worldAnchor.facing().getStepY();
            float wfz = worldAnchor.facing().getStepZ();
            Vector4f worldGoal = new Vector4f(goalX, goalY, goalZ, 1.0f);
            pose.pose().transform(worldGoal);
            float wtx = wax + (worldGoal.x - wax) * limbP;
            float wty = way + (worldGoal.y - way) * limbP;
            float wtz = waz + (worldGoal.z - waz) * limbP;
            float worldBend = (worldGoal.y < way ? -0.12f : 0.14f) * (0.35f + 0.65f * limbP);
            float wj1x = wax + (wtx - wax) * 0.35f;
            float wj1y = way + (wty - way) * 0.35f + worldBend;
            float wj1z = waz + (wtz - waz) * 0.35f;
            float wj2x = wax + (wtx - wax) * 0.70f;
            float wj2y = way + (wty - way) * 0.70f + worldBend * 0.55f;
            float wj2z = waz + (wtz - waz) * 0.70f;
            RestraintBoxRenderer.renderWallAperture(
                    worldPose, vc, wax, way, waz, wfx, wfy, wfz,
                    resolvedRig.apertureOpen(), primaryFluid, injecting && limbP > 0.45f, 1.0f
            );
            if (limbP > 0.02f) {
                drawBeam(worldPose, vc, wax, way, waz, wj1x, wj1y, wj1z, 0.062f, 0xFF334155);
                drawBeam(worldPose, vc, wj1x, wj1y, wj1z, wj2x, wj2y, wj2z, 0.048f, 0xFF283548);
                drawBeam(worldPose, vc, wj2x, wj2y, wj2z, wtx, wty, wtz, 0.036f, 0xFF1E293B);

                drawBox(worldPose, vc, wj1x - 0.075f, wj1y - 0.075f, wj1z - 0.075f, wj1x + 0.075f, wj1y + 0.075f, wj1z + 0.075f, 0xFF475569);
                drawBox(worldPose, vc, wj2x - 0.065f, wj2y - 0.065f, wj2z - 0.065f, wj2x + 0.065f, wj2y + 0.065f, wj2z + 0.065f, 0xFF475569);
            }
        }

        RestraintBoxRenderer.renderGrapplingHookAndCuff(
                pose, vc, a[0], a[1], a[2], tx, ty, tz, boxDims, limbP, boxLatch,
                resolvedRig.hookSpread(), -1.0f, primaryFluid, injecting && limbP > 0.65f, orientation);

        float tubeSlide = resolvedRig.tubeSlide();
        float pinDepth = resolvedRig.pinDepth();
        if (limbP > 0.85f && (tubeSlide > 0.01f || pinDepth > 0.01f)) {
            boolean centerCoreTarget = targetMode == RestraintRigKinematics.InjectionTargetMode.CENTER_CORE;
            float inwardX = !centerCoreTarget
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
                    inwardX, isHorizontalLimb, resolvedRig.retracting(), centerCoreTarget);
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

    private static String cachedAvatarSkinKey = "";
    private static int[] cachedAvatarSkinPixels = new int[64 * 64];

    private static int resolveAvatarRegionArgb(
            dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume volume,
            int fallbackArgb
    ) {
        if (volume instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid) {
            return dev.biosplice.domain.rig.RegionScanlineSweep.resolveDominantArgb(grid) | 0xFF000000;
        }
        return fallbackArgb | 0xFF000000;
    }

    private static int[] getOrBuildAvatarTargetSkinPixels(
            String key,
            int headArgb,
            int torsoArgb,
            int leftLegArgb,
            int rightLegArgb,
            int leftArmArgb,
            int rightArmArgb
    ) {
        if (key.equals(cachedAvatarSkinKey)) {
            return cachedAvatarSkinPixels;
        }
        int[] pixels = new int[64 * 64];
        fillSkinRect(pixels, 0, 0, 64, 64, torsoArgb);
        fillSkinRect(pixels, 0, 0, 64, 16, headArgb);
        fillSkinRect(pixels, 0, 16, 16, 48, rightLegArgb);
        fillSkinRect(pixels, 16, 16, 40, 48, torsoArgb);
        fillSkinRect(pixels, 40, 16, 56, 48, rightArmArgb);
        fillSkinRect(pixels, 0, 48, 32, 64, leftLegArgb);
        fillSkinRect(pixels, 32, 48, 64, 64, leftArmArgb);
        cachedAvatarSkinKey = key;
        cachedAvatarSkinPixels = pixels;
        return pixels;
    }

    private static void fillSkinRect(int[] pixels, int x0, int y0, int x1, int y1, int argb) {
        int opaque = argb | 0xFF000000;
        for (int y = y0; y < y1; y++) {
            int row = y * 64;
            for (int x = x0; x < x1; x++) {
                pixels[row + x] = opaque;
            }
        }
    }
}
