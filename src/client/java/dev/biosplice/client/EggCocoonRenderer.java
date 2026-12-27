package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.morph.EggStageVisualMath;
import org.joml.Matrix4f;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class EggCocoonRenderer {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    private EggCocoonRenderer() {
    }

    public static void render(Minecraft mc, Vec3 cam, PoseStack poseStack, SubmitNodeCollector collector) {
        if (!(ClientEggState.view() instanceof ClientEggState.EggView.Active active)) {
            return;
        }
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float progress = active.phaseProgress(pt);
        float impulse = ClientEggState.exertionImpulse(pt);
        float time = ClientEggState.timeTicks(pt);
        EggStageVisualMath.CocoonSample sample = EggStageVisualMath.evaluateCocoon(
                active.phase(),
                progress,
                impulse,
                time,
                active.crackStage()
        );
        if (!sample.visible()) {
            return;
        }

        BlockPos pos = active.eggPos();
        if (cam.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 2304.0) {
            return;
        }

        EggStageVisualMath.SpeciesPalette palette = EggStageVisualMath.paletteFor(active.speciesId());
        int outerRgb = active.overheated() ? 0xEF4444
                : (active.phase() == EggStageVisualMath.EggVisualPhase.SEALING
                || active.phase() == EggStageVisualMath.EggVisualPhase.LIQUEFYING
                ? palette.fluidRgb()
                : palette.shellRgb());
        int coreRgb = active.overheated() ? 0xFCA5A5 : palette.coreRgb();
        int ringRgb = palette.fluidRgb();

        poseStack.pushPose();
        poseStack.translate(pos.getX() + 0.5 - cam.x, pos.getY() - cam.y, pos.getZ() + 0.5 - cam.z);
        if (Math.abs(sample.tiltDeg()) > 0.05f) {
            poseStack.mulPose(new Matrix4f()
                    .rotateZ((float) Math.toRadians(sample.tiltDeg()))
                    .rotateX((float) Math.toRadians(sample.tiltDeg() * 0.45f)));
        }

        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            if (sample.outerAlpha() > 0.01f) {
                int outerArgb = argb(sample.outerAlpha(), outerRgb);
                float r = sample.outerRadiusXZ();
                float h = sample.outerHeight();
                if (sample.burstSpread() > 0.01f) {
                    float s = sample.burstSpread();
                    float shardR = r * 0.42f;
                    float shardH = h * 0.48f;
                    int shardArgb = argb(sample.outerAlpha() * 0.9f, palette.shellRgb());
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR - s, 0.06f + s * 0.35f, -shardR - s, shardR * 0.2f - s, 0.06f + shardH + s * 0.35f, shardR * 0.2f - s, shardArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR * 0.2f + s, 0.08f + s * 0.45f, -shardR - s, shardR + s, 0.08f + shardH + s * 0.45f, shardR * 0.2f - s, shardArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR - s, 0.05f + s * 0.30f, -shardR * 0.2f + s, shardR * 0.2f - s, 0.05f + shardH + s * 0.30f, shardR + s, shardArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR * 0.2f + s, 0.10f + s * 0.50f, -shardR * 0.2f + s, shardR + s, 0.10f + shardH + s * 0.50f, shardR + s, shardArgb);
                } else {
                    float rBase = r * 0.84f;
                    float rCrown = r * 0.68f;
                    float y1 = h * 0.24f;
                    float y2 = h * 0.74f;
                    BlueprintHologramRenderer.drawBox(pose, vc, -rBase, 0.01f, -rBase, rBase, y1, rBase, outerArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -r, y1, -r, r, y2, r, outerArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -rCrown, y2, -rCrown, rCrown, h, rCrown, outerArgb);
                }
            }

            if (sample.coreAlpha() > 0.01f && sample.coreRadius() > 0.01f) {
                int coreArgb = argb(sample.coreAlpha(), coreRgb);
                float cr = sample.coreRadius();
                float cy0 = Math.max(0.05f, sample.outerHeight() * 0.20f);
                float cy1 = cy0 + cr * 1.65f;
                BlueprintHologramRenderer.drawBox(pose, vc, -cr, cy0, -cr, cr, cy1, cr, coreArgb);
            }

            if (sample.ringAlpha() > 0.01f) {
                int ringArgb = argb(sample.ringAlpha(), ringRgb);
                float rr = sample.outerRadiusXZ() + 0.08f;
                float ry = sample.ringY();
                float thick = 0.055f;
                float band = 0.05f;
                BlueprintHologramRenderer.drawBox(pose, vc, -rr, ry, -rr, rr, ry + thick, -rr + band, ringArgb);
                BlueprintHologramRenderer.drawBox(pose, vc, -rr, ry, rr - band, rr, ry + thick, rr, ringArgb);
                BlueprintHologramRenderer.drawBox(pose, vc, -rr, ry, -rr + band, -rr + band, ry + thick, rr - band, ringArgb);
                BlueprintHologramRenderer.drawBox(pose, vc, rr - band, ry, -rr + band, rr, ry + thick, rr - band, ringArgb);
            }
        });

        poseStack.popPose();
    }

    private static int argb(float alpha01, int rgb) {
        int a = Math.max(0, Math.min(255, Math.round(alpha01 * 255.0f)));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }
}
