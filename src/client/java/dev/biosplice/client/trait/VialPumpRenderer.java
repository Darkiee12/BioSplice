package dev.biosplice.client.trait;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.client.BlueprintHologramRenderer;
import dev.biosplice.domain.trait.ChamberColorPalette;
import dev.biosplice.domain.trait.TraitChamberState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class VialPumpRenderer {
    private VialPumpRenderer() {}

    public static void render(
            GeneSculptorBlockEntity bay,
            TraitChamberRenderState state,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        TraitChamberState.Phase phase = bay.chamberPhase();
        if (phase == TraitChamberState.Phase.ANALYZING) {
            renderAnalyzeBloodAndBrainScan(bay, state, cam, poseStack, collector);
        } else if (phase == TraitChamberState.Phase.TRAINING || phase == TraitChamberState.Phase.PURGING) {
            renderPhysicalVialAndFluidPipes(bay, state, cam, poseStack, collector);
        }
    }

    private static void renderAnalyzeBloodAndBrainScan(
            GeneSculptorBlockEntity bay,
            TraitChamberRenderState state,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        float u = bay.normalizedProgress01();
        if (u < 0.36f || u > 0.84f) {
            return;
        }
        float scanP = Math.min(1.0f, Math.max(0.0f, (u - 0.38f) / 0.42f));
        double hx = state.headAnchor().x();
        double hy = state.headAnchor().y();
        double hz = state.headAnchor().z();
        double pipeX = hx + 0.34;
        double pipeZ = hz + 0.18;
        double startY = state.subject().getY() + state.subject().getBbHeight() * 0.55;
        double topY = state.ceilingY() - 0.15;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        int bloodCol = 0xEA000000 | (ChamberColorPalette.BLOOD_CRIMSON_SECONDARY & 0xFFFFFF);
        int pipeShellCol = 0x8C475766;
        int scanCol = 0x9E2ED9FA;
        collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> {
            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (pipeX - 0.045), (float) startY, (float) (pipeZ - 0.045),
                    (float) (pipeX + 0.045), (float) topY, (float) (pipeZ + 0.045),
                    pipeShellCol);

            float pulseY = (float) (startY + (topY - startY) * ((scanP * 3.0f) % 1.0f));
            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (pipeX - 0.032), (float) Math.max(startY, pulseY - 0.22f), (float) (pipeZ - 0.032),
                    (float) (pipeX + 0.032), (float) Math.min(topY, pulseY + 0.22f), (float) (pipeZ + 0.032),
                    bloodCol);

            float sweepY = (float) (hy - 0.22 + 0.48 * Math.abs(Math.sin(scanP * Math.PI * 3.0)));
            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (hx - 0.38), sweepY - 0.018f, (float) (hz - 0.38),
                    (float) (hx + 0.38), sweepY + 0.018f, (float) (hz + 0.38),
                    scanCol);
        });
        poseStack.popPose();
    }

    private static void renderPhysicalVialAndFluidPipes(
            GeneSculptorBlockEntity bay,
            TraitChamberRenderState state,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        AABB bounds = state.bounds();
        double dockX = bounds.minX + 0.32;
        double dockY = bounds.minY + 0.12;
        double dockZ = bounds.minZ + 0.32;
        double topY = state.ceilingY() - 0.12;
        double hx = state.headAnchor().x();
        double hy = state.headAnchor().y();
        double hz = state.headAnchor().z();

        float fluidLevel = bay.physicalVialFluidLevel01();
        float pipeFill = bay.fluidFillLevel();
        int rgb = bay.fluidColorRgb() & 0xFFFFFF;
        int fluidCol = 0xEB000000 | rgb;
        int manifoldCol = 0xE0000000 | rgb;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> {
            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (dockX - 0.12), (float) dockY, (float) (dockZ - 0.12),
                    (float) (dockX + 0.12), (float) (dockY + 0.06), (float) (dockZ + 0.12),
                    0xF22E3847);

            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (dockX - 0.075), (float) (dockY + 0.06), (float) (dockZ - 0.075),
                    (float) (dockX + 0.075), (float) (dockY + 0.44), (float) (dockZ + 0.075),
                    0x59BFE0F5);

            if (fluidLevel > 0.01f) {
                float fluidTop = (float) (dockY + 0.07 + 0.34 * fluidLevel);
                BlueprintHologramRenderer.drawBox(pose, vc,
                        (float) (dockX - 0.058), (float) (dockY + 0.07), (float) (dockZ - 0.058),
                        (float) (dockX + 0.058), fluidTop, (float) (dockZ + 0.058),
                        fluidCol);
            }

            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (dockX - 0.036), (float) (dockY + 0.44), (float) (dockZ - 0.036),
                    (float) (dockX + 0.036), (float) topY, (float) (dockZ + 0.036),
                    0x8C384757);

            if (pipeFill > 0.01f) {
                float fillTop = (float) (dockY + 0.44 + (topY - (dockY + 0.44)) * pipeFill);
                BlueprintHologramRenderer.drawBox(pose, vc,
                        (float) (dockX - 0.025), (float) (dockY + 0.44), (float) (dockZ - 0.025),
                        (float) (dockX + 0.025), fillTop, (float) (dockZ + 0.025),
                        fluidCol);

                if (pipeFill > 0.65f) {
                    float minX = (float) Math.min(dockX, hx);
                    float maxX = (float) Math.max(dockX, hx);
                    float minZ = (float) Math.min(dockZ, hz);
                    float maxZ = (float) Math.max(dockZ, hz);
                    BlueprintHologramRenderer.drawBox(pose, vc,
                            minX - 0.024f, (float) (topY - 0.024), (float) (dockZ - 0.024),
                            maxX + 0.024f, (float) (topY + 0.024), (float) (dockZ + 0.024),
                            manifoldCol);
                    BlueprintHologramRenderer.drawBox(pose, vc,
                            (float) (hx - 0.024), (float) (topY - 0.024), minZ - 0.024f,
                            (float) (hx + 0.024), (float) (topY + 0.024), maxZ + 0.024f,
                            manifoldCol);
                    BlueprintHologramRenderer.drawBox(pose, vc,
                            (float) (hx - 0.026), (float) (hy + 0.18), (float) (hz - 0.026),
                            (float) (hx + 0.026), (float) topY, (float) (hz + 0.026),
                            manifoldCol);
                }
            }
        });
        poseStack.popPose();
    }
}
