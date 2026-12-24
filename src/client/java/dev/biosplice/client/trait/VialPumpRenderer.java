package dev.biosplice.client.trait;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.client.BlueprintHologramRenderer;
import dev.biosplice.domain.trait.ChamberColorPalette;
import dev.biosplice.domain.trait.TraitChamberState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;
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
            renderOverheadInjectionFeed(bay, state, cam, poseStack, collector);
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

    private static void renderOverheadInjectionFeed(
            GeneSculptorBlockEntity bay,
            TraitChamberRenderState state,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        double topY = state.ceilingY() - 0.08;
        double hx = state.headAnchor().x();
        double hy = state.headAnchor().y();
        double hz = state.headAnchor().z();
        double bottomY = hy + 0.18;
        if (topY <= bottomY + 0.05) {
            return;
        }

        float pipeFill = bay.fluidFillLevel();
        int rgb = bay.fluidColorRgb() & 0xFFFFFF;
        int fluidCol = 0xE6000000 | rgb;
        int pulseCol = 0xFF000000 | rgb;
        float tSec = (System.currentTimeMillis() % 100000L) / 1000.0f;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> {
            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (hx - 0.06), (float) (topY - 0.06), (float) (hz - 0.06),
                    (float) (hx + 0.06), (float) (topY + 0.04), (float) (hz + 0.06),
                    0xF22E3847);

            BlueprintHologramRenderer.drawBox(pose, vc,
                    (float) (hx - 0.036), (float) bottomY, (float) (hz - 0.036),
                    (float) (hx + 0.036), (float) topY, (float) (hz + 0.036),
                    0x7A475569);

            if (pipeFill > 0.01f) {
                double span = topY - bottomY;
                double reachBottom = topY - span * Math.max(0.05f, Math.min(1.0f, pipeFill));
                BlueprintHologramRenderer.drawBox(pose, vc,
                        (float) (hx - 0.022), (float) reachBottom, (float) (hz - 0.022),
                        (float) (hx + 0.022), (float) topY, (float) (hz + 0.022),
                        fluidCol);

                double pulseCenter = topY - ((tSec * 1.6f) % 1.0f) * span;
                float p0 = (float) Math.max(reachBottom, pulseCenter - 0.09);
                float p1 = (float) Math.min(topY, pulseCenter + 0.09);
                if (p1 > p0 + 0.01f) {
                    BlueprintHologramRenderer.drawBox(pose, vc,
                            (float) (hx - 0.030), p0, (float) (hz - 0.030),
                            (float) (hx + 0.030), p1, (float) (hz + 0.030),
                            pulseCol);
                }
            }
        });
        poseStack.popPose();
    }
}
