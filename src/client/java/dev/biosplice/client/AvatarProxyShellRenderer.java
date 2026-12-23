package dev.biosplice.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.rig.FiguraStagedAnimationPlan;
import dev.biosplice.domain.rig.RegionScanlineSweep;
import dev.biosplice.domain.rig.RegionVoxelCarveGrid;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayList;
import java.util.List;

@NullMarked
final class AvatarProxyShellRenderer {
    static final BodyRegion[] CORE_REGIONS = {
            BodyRegion.LEFT_LEG,
            BodyRegion.RIGHT_LEG,
            BodyRegion.LEFT_ARM,
            BodyRegion.RIGHT_ARM,
            BodyRegion.TORSO,
            BodyRegion.HEAD
    };

    private static final Identifier VOXEL_WHITE_TEX_ID = BioSpliceRegistries.id("dynamic/voxel_carve_white");
    private static final Matrix4f SCRATCH_ROTATION = new Matrix4f();

    private sealed interface WhiteTextureSlot permits WhiteTextureSlot.Unallocated, WhiteTextureSlot.Ready {
        enum Unallocated implements WhiteTextureSlot { INSTANCE }

        record Ready(Identifier id) implements WhiteTextureSlot {}
    }

    private static WhiteTextureSlot voxelWhiteSlot = WhiteTextureSlot.Unallocated.INSTANCE;

    private AvatarProxyShellRenderer() {}

    static Identifier resolveVoxelWhiteTexture() {
        if (voxelWhiteSlot instanceof WhiteTextureSlot.Ready(Identifier id)) {
            return id;
        }
        NativeImage img = new NativeImage(1, 1, false);
        img.setPixel(0, 0, 0xFFFFFFFF);
        DynamicTexture tex = new DynamicTexture(() -> "biosplice_voxel_carve_white", img);
        Minecraft.getInstance().getTextureManager().register(VOXEL_WHITE_TEX_ID, tex);
        voxelWhiteSlot = new WhiteTextureSlot.Ready(VOXEL_WHITE_TEX_ID);
        return VOXEL_WHITE_TEX_ID;
    }

    static void submit(
            SubmitNodeCollector collector,
            PoseStack poseStack,
            PlayerModel pm,
            RegionVoxelCarveGrid.AvatarCarveVolumes volumes,
            FiguraStagedAnimationPlan.RegionRenderOwner[] owners,
            FiguraStagedAnimationPlan.PartEnvelopeFit leftLegFit,
            FiguraStagedAnimationPlan.PartEnvelopeFit rightLegFit,
            FiguraStagedAnimationPlan.PartEnvelopeFit torsoFit,
            FiguraStagedAnimationPlan.PartEnvelopeFit headFit
    ) {
        BioSpliceConfig.FiguraRevealMode revealMode = BioSpliceConfig.get().figuraRevealMode;
        int bandArgb = revealMode == BioSpliceConfig.FiguraRevealMode.GPU_SHADER_CLIP ? 0x99FDE047 : 0x9967E8F9;
        float bandPad = revealMode == BioSpliceConfig.FiguraRevealMode.GPU_SHADER_CLIP ? 0.008f : 0.006f;
        RegionScanlineSweep.SpineOrientation spine = RegionScanlineSweep.SpineOrientation.inferFromVolumes(volumes);

        for (int i = 0; i < CORE_REGIONS.length; i++) {
            BodyRegion region = CORE_REGIONS[i];
            FiguraStagedAnimationPlan.RegionRenderOwner owner = owners[i];
            if (!owner.hasProxyShell()) {
                continue;
            }
            List<RegionScanlineSweep.ColoredBox> solidBoxes;
            List<RegionScanlineSweep.BoxBounds> bandBoxes;
            switch (owner) {
                case FiguraStagedAnimationPlan.RegionRenderOwner.ResizeProxy(var resizeP, var grid) -> {
                    solidBoxes = new ArrayList<>(4);
                    RegionScanlineSweep.BoxBounds start = vanillaRegionBox(region, pm, leftLegFit, rightLegFit, torsoFit, headFit);
                    RegionScanlineSweep.collectResizeBoxes(region, start, resizeP, grid, solidBoxes);
                    bandBoxes = List.of();
                }
                case FiguraStagedAnimationPlan.RegionRenderOwner.CarveProxyAndMesh(var carveP, var grid) -> {
                    if (RegionScanlineSweep.evaluate(region, spine, grid, carveP, bandPad)
                            instanceof RegionScanlineSweep.SweepState.Scanning scan) {
                        solidBoxes = scan.remainingBoxes();
                        bandBoxes = scan.scanBands();
                    } else {
                        solidBoxes = List.of();
                        bandBoxes = List.of();
                    }
                }
                default -> {
                    solidBoxes = List.of();
                    bandBoxes = List.of();
                }
            }
            if (solidBoxes.isEmpty() && bandBoxes.isEmpty()) {
                continue;
            }
            ModelPart part = regionModelPart(pm, region);
            poseStack.pushPose();
            if (part.xRot != 0.0f || part.yRot != 0.0f || part.zRot != 0.0f) {
                float px = part.x / 16.0f;
                float py = part.y / 16.0f;
                float pz = part.z / 16.0f;
                poseStack.translate(px, py, pz);
                poseStack.mulPose(SCRATCH_ROTATION.rotationZYX(part.zRot, part.yRot, part.xRot));
                poseStack.translate(-px, -py, -pz);
            }
            if (!solidBoxes.isEmpty()) {
                List<RegionScanlineSweep.ColoredBox> finalSolid = solidBoxes;
                collector.submitCustomGeometry(poseStack, RenderTypes.entitySolid(resolveVoxelWhiteTexture()), (pose, vc) -> {
                    for (RegionScanlineSweep.ColoredBox cb : finalSolid) {
                        RegionScanlineSweep.BoxBounds b = cb.bounds();
                        drawBox(pose, vc, b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(), cb.argb() | 0xFF000000);
                    }
                });
            }
            if (!bandBoxes.isEmpty()) {
                List<RegionScanlineSweep.BoxBounds> finalBands = bandBoxes;
                collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(resolveVoxelWhiteTexture()), (pose, vc) -> {
                    for (RegionScanlineSweep.BoxBounds b : finalBands) {
                        drawBox(pose, vc, b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(), bandArgb);
                    }
                });
            }
            poseStack.popPose();
        }
    }

    private static ModelPart regionModelPart(PlayerModel pm, BodyRegion region) {
        return switch (region) {
            case HEAD -> pm.head;
            case LEFT_LEG -> pm.leftLeg;
            case RIGHT_LEG -> pm.rightLeg;
            case LEFT_ARM -> pm.leftArm;
            case RIGHT_ARM -> pm.rightArm;
            case TORSO, CAPE, ELYTRA -> pm.body;
        };
    }

    private static RegionScanlineSweep.BoxBounds vanillaRegionBox(
            BodyRegion region,
            PlayerModel pm,
            FiguraStagedAnimationPlan.PartEnvelopeFit leftLegFit,
            FiguraStagedAnimationPlan.PartEnvelopeFit rightLegFit,
            FiguraStagedAnimationPlan.PartEnvelopeFit torsoFit,
            FiguraStagedAnimationPlan.PartEnvelopeFit headFit
    ) {
        return switch (region) {
            case TORSO, CAPE, ELYTRA -> {
                float cx = pm.body.x / 16.0f - torsoFit.dxBlocks();
                float cy = pm.body.y / 16.0f - torsoFit.dyBlocks() + 0.375f;
                float cz = pm.body.z / 16.0f - torsoFit.dzBlocks();
                yield new RegionScanlineSweep.BoxBounds(cx - 0.25f, cy - 0.375f, cz - 0.125f, cx + 0.25f, cy + 0.375f, cz + 0.125f);
            }
            case HEAD -> {
                float cx = pm.head.x / 16.0f - headFit.dxBlocks();
                float cy = pm.head.y / 16.0f - headFit.dyBlocks() - 0.25f;
                float cz = pm.head.z / 16.0f - headFit.dzBlocks();
                yield new RegionScanlineSweep.BoxBounds(cx - 0.25f, cy - 0.25f, cz - 0.25f, cx + 0.25f, cy + 0.25f, cz + 0.25f);
            }
            case LEFT_LEG -> {
                float cx = pm.leftLeg.x / 16.0f - leftLegFit.dxBlocks();
                float cy = pm.leftLeg.y / 16.0f - leftLegFit.dyBlocks() + 0.375f;
                float cz = pm.leftLeg.z / 16.0f - leftLegFit.dzBlocks();
                yield new RegionScanlineSweep.BoxBounds(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f);
            }
            case RIGHT_LEG -> {
                float cx = pm.rightLeg.x / 16.0f - rightLegFit.dxBlocks();
                float cy = pm.rightLeg.y / 16.0f - rightLegFit.dyBlocks() + 0.375f;
                float cz = pm.rightLeg.z / 16.0f - rightLegFit.dzBlocks();
                yield new RegionScanlineSweep.BoxBounds(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f);
            }
            case LEFT_ARM -> {
                float cx = pm.leftArm.x / 16.0f + 0.0625f;
                float cy = pm.leftArm.y / 16.0f + 0.3125f;
                float cz = pm.leftArm.z / 16.0f;
                yield new RegionScanlineSweep.BoxBounds(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f);
            }
            case RIGHT_ARM -> {
                float cx = pm.rightArm.x / 16.0f - 0.0625f;
                float cy = pm.rightArm.y / 16.0f + 0.3125f;
                float cz = pm.rightArm.z / 16.0f;
                yield new RegionScanlineSweep.BoxBounds(cx - 0.125f, cy - 0.375f, cz - 0.125f, cx + 0.125f, cy + 0.375f, cz + 0.125f);
            }
        };
    }

    private static void drawBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = 0x00F000F0;
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, 0, 0, -1, r, g, b, a, light);
        quad(pose, vc, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, 0, 0, 1, r, g, b, a, light);
        quad(pose, vc, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, -1, 0, 0, r, g, b, a, light);
        quad(pose, vc, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, 1, 0, 0, r, g, b, a, light);
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, 0, -1, 0, r, g, b, a, light);
        quad(pose, vc, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, 0, 1, 0, r, g, b, a, light);
    }

    private static void quad(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float nx, float ny, float nz,
            int r, int g, int b, int a, int light
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0.0f, 0.0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1.0f, 0.0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1.0f, 1.0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0.0f, 1.0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
