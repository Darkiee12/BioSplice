package dev.biosplice.client.trait;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.client.BlueprintHologramRenderer;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayList;
import java.util.List;

@NullMarked
public final class ChamberFluidRenderer {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    private record FluidVolume(AABB bounds, float fill) {}

    private ChamberFluidRenderer() {}

    public static void renderChamberFluids(
            Level level,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        var podPositions = TransformationPodBlockEntity.activeFluidPods();
        var traitPositions = GeneSculptorBlockEntity.activeTraitBays();
        if (podPositions.isEmpty() && traitPositions.isEmpty()) {
            return;
        }
        List<FluidVolume> fluids = new ArrayList<>();
        for (BlockPos pos : podPositions) {
            if (cam.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 2304.0) {
                continue;
            }
            if (level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod) {
                float fill = pod.fluidFillLevel();
                if (fill > 0.005f
                        && pod.activeChamberBounds() instanceof TransformationPodBlockEntity.ChamberBoundsState.Active(var bounds)) {
                    fluids.add(new FluidVolume(bounds, fill));
                }
            }
        }
        for (BlockPos pos : traitPositions) {
            if (cam.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 2304.0) {
                continue;
            }
            if (level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity bay) {
                float fill = bay.fluidFillLevel();
                AABB bounds = bay.activeInteriorBounds();
                if (fill > 0.005f && bounds != null) {
                    fluids.add(new FluidVolume(bounds, fill));
                }
            }
        }
        if (fluids.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        float ripple = (float) Math.sin(now * 0.0045) * 0.016f;
        float bubblePhase = (now % 2600L) / 2600.0f;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            for (FluidVolume cf : fluids) {
                float x0 = (float) cf.bounds.minX + 0.015f;
                float z0 = (float) cf.bounds.minZ + 0.015f;
                float x1 = (float) cf.bounds.maxX - 0.015f;
                float z1 = (float) cf.bounds.maxZ - 0.015f;
                float y0 = (float) cf.bounds.minY + 0.015f;
                float maxH = Math.max(0.05f, (float) (cf.bounds.maxY - cf.bounds.minY) - 0.03f);
                float h = maxH * Math.max(0.01f, Math.min(1.0f, cf.fill));
                float y1 = Math.min((float) cf.bounds.maxY - 0.015f, y0 + h + (cf.fill < 0.99f ? ripple : 0.0f));
                if (y1 <= y0 + 0.01f) {
                    continue;
                }
                BlueprintHologramRenderer.drawBox(pose, vc, x0, y0, z0, x1, y1, z1, 0x3038BDF8);
                float surfBottom = Math.max(y0, y1 - 0.045f);
                BlueprintHologramRenderer.drawBox(pose, vc, x0 + 0.005f, surfBottom, z0 + 0.005f, x1 - 0.005f, y1 + 0.002f, z1 - 0.005f, 0x587DD3FC);

                float spanX = Math.max(0.2f, (x1 - x0) - 0.24f);
                float spanZ = Math.max(0.2f, (z1 - z0) - 0.24f);
                float fluidH = y1 - y0;
                if (fluidH > 0.25f) {
                    for (int i = 0; i < 12; i++) {
                        float fx = ((i * 37 + 13) % 100) / 100.0f;
                        float fz = ((i * 53 + 29) % 100) / 100.0f;
                        float rise = (bubblePhase + (i * 0.17f)) % 1.0f;
                        float bx = x0 + 0.12f + fx * spanX;
                        float bz = z0 + 0.12f + fz * spanZ;
                        float by = y0 + 0.06f + rise * (fluidH - 0.14f);
                        float r = 0.045f;
                        BlueprintHologramRenderer.drawBox(pose, vc, bx - r, by - r, bz - r, bx + r, by + r, bz + r, 0x66BAE6FD);
                    }
                }
            }
        });
        poseStack.popPose();
    }
}
