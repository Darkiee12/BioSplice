package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.chimera.ChimeraArchetype;
import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.chimera.ChimeraData;
import dev.biosplice.chimera.ChimeraSlot;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

public final class ChimeraRenderLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
    private static final Identifier CHIMERA_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public ChimeraRenderLayer(RenderLayerParent<S, M> parent) {
        super(parent);
    }

    public static void recordState(LivingEntityRenderState state, ChimeraAttachments.ChimeraLookup lookup) {
        if (state instanceof ChimeraRenderStateAccess access) {
            access.biosplice$setChimeraAttachment(ChimeraRenderStateAccess.ChimeraAttachment.fromLookup(lookup));
        }
    }

    @Override
    public void submit(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            S state,
            float yRot,
            float xRot
    ) {
        if (!(state instanceof ChimeraRenderStateAccess access)
                || !(access.biosplice$getChimeraAttachment() instanceof ChimeraRenderStateAccess.ChimeraAttachment.Attached(ChimeraData data))
                || data.graftProgress().value() <= 0.01f) {
            return;
        }
        float rawG = data.graftProgress().value();
        float g = 1.0f - (1.0f - rawG) * (1.0f - rawG) * (1.0f - rawG);
        int primary = data.primaryColor().argb(0xEE);
        int secondary = data.secondaryColor().argb(0xDD);
        int aura = data.secondaryColor().argb(0x77);

        float bbH = Math.max(0.45f, Math.min(3.2f, state.boundingBoxHeight));
        float bbW = Math.max(0.35f, Math.min(1.6f, state.boundingBoxWidth));
        float groundY = 1.50f;
        float topY = groundY - bbH;
        float shoulderY = groundY - bbH * 0.74f;
        float midY = groundY - bbH * 0.52f;
        float hipY = groundY - bbH * 0.36f;
        float halfW = bbW * 0.45f;
        float age = state.ageInTicks;
        ChimeraArchetype arch = data.archetype();

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(CHIMERA_TEX), (pose, vc) -> {
            if (data.hasSlot(ChimeraSlot.HEAD_CREST)) {
                renderHeadCrest(pose, vc, arch, topY, halfW, g, age, primary, secondary, packedLight);
            }
            if (data.hasSlot(ChimeraSlot.BACK_WINGS)) {
                renderBackWings(pose, vc, arch, shoulderY, halfW, g, age, primary, secondary, packedLight);
            }
            if (data.hasSlot(ChimeraSlot.TAIL_APPENDAGE)) {
                renderTail(pose, vc, arch, hipY, halfW, g, age, primary, secondary, packedLight);
            }
            if (data.hasSlot(ChimeraSlot.LIMB_ACCENT)) {
                renderLimbAccents(pose, vc, arch, groundY, midY, bbH, halfW, g, primary, secondary, packedLight);
            }
            if (data.hasSlot(ChimeraSlot.AURA_TRAIL)) {
                renderAuraTrail(pose, vc, midY, halfW, g, age, aura, packedLight);
            }
        });
        poseStack.popPose();
    }

    private static void renderHeadCrest(
            PoseStack.Pose pose,
            VertexConsumer vc,
            ChimeraArchetype arch,
            float topY,
            float halfW,
            float g,
            float age,
            int primary,
            int secondary,
            int light
    ) {
        float earX = Math.max(0.16f, halfW * 0.65f);
        float h = 0.24f * g;
        switch (arch) {
            case QUADRUPED -> {
                for (int side : new int[]{-1, 1}) {
                    float sx = side * earX;
                    drawBox(pose, vc, sx - 0.055f, topY - h, -0.06f, sx + 0.055f, topY + 0.02f, 0.06f, primary, light);
                    drawBox(pose, vc, sx + side * 0.04f - 0.035f, topY - h * 1.45f, -0.04f,
                            sx + side * 0.04f + 0.035f, topY - h * 0.85f, 0.04f, secondary, light);
                }
            }
            case FLYING -> {
                for (int i = 0; i < 3; i++) {
                    float z = -0.08f + i * 0.11f;
                    float segH = h * (1.25f - i * 0.22f);
                    drawBox(pose, vc, -0.04f, topY - segH, z - 0.045f, 0.04f, topY + 0.02f, z + 0.045f,
                            i % 2 == 0 ? primary : secondary, light);
                }
            }
            case AQUATIC -> {
                float flare = (float) Math.sin(age * 0.22f) * 0.02f;
                for (int side : new int[]{-1, 1}) {
                    float x0 = side > 0 ? earX : -(earX + 0.16f * g);
                    float x1 = side > 0 ? earX + 0.16f * g : -earX;
                    drawBox(pose, vc, x0, topY + 0.05f + flare, -0.05f, x1, topY + 0.20f + flare, 0.05f, secondary, light);
                }
                drawBox(pose, vc, -0.035f, topY - h * 1.1f, -0.10f, 0.035f, topY + 0.02f, 0.14f, primary, light);
            }
            case ARTHROPOD -> {
                float sway = (float) Math.sin(age * 0.3f) * 0.03f;
                for (int side : new int[]{-1, 1}) {
                    float sx = side * (earX * 0.65f);
                    float z1a = -0.18f * g + sway;
                    float z1b = -0.04f;
                    drawBox(pose, vc, sx - 0.025f, topY - h * 1.3f, Math.min(z1a, z1b),
                            sx + 0.025f, topY, Math.max(z1a, z1b), primary, light);
                    float z2a = -0.26f * g;
                    float z2b = -0.12f;
                    drawBox(pose, vc, sx - 0.03f, topY + 0.28f, Math.min(z2a, z2b),
                            sx + 0.03f, topY + 0.36f, Math.max(z2a, z2b), secondary, light);
                }
            }
            case BIPED -> {
                drawBox(pose, vc, -earX, topY - h * 0.7f, -0.14f, earX, topY + 0.01f, -0.06f, primary, light);
                drawBox(pose, vc, -0.05f, topY - h * 1.15f, -0.16f, 0.05f, topY - h * 0.55f, -0.04f, secondary, light);
            }
        }
    }

    private static void renderBackWings(
            PoseStack.Pose pose,
            VertexConsumer vc,
            ChimeraArchetype arch,
            float shoulderY,
            float halfW,
            float g,
            float age,
            int primary,
            int secondary,
            int light
    ) {
        float backZ = halfW * 0.55f + 0.06f;
        switch (arch) {
            case FLYING -> {
                float flap = (float) Math.sin(age * 0.32f) * 0.14f * g;
                for (int side : new int[]{-1, 1}) {
                    float innerX = side * (halfW * 0.45f);
                    float midX = side * (halfW * 0.45f + 0.42f * g);
                    float tipX = side * (halfW * 0.45f + 0.78f * g);
                    drawBox(pose, vc, Math.min(innerX, midX), shoulderY - 0.08f + flap * 0.5f, backZ,
                            Math.max(innerX, midX), shoulderY + 0.26f + flap * 0.5f, backZ + 0.07f, primary, light);
                    drawBox(pose, vc, Math.min(midX, tipX), shoulderY - 0.18f + flap, backZ + 0.05f,
                            Math.max(midX, tipX), shoulderY + 0.18f + flap, backZ + 0.11f, secondary, light);
                }
            }
            case AQUATIC -> {
                for (int i = 0; i < 3; i++) {
                    float y = shoulderY + i * 0.16f;
                    float depth = (0.28f - i * 0.05f) * g;
                    drawBox(pose, vc, -0.035f, y - 0.07f, backZ, 0.035f, y + 0.07f, backZ + depth,
                            i == 0 ? secondary : primary, light);
                }
            }
            case ARTHROPOD -> {
                drawBox(pose, vc, -halfW * 0.7f, shoulderY - 0.05f, backZ,
                        halfW * 0.7f, shoulderY + 0.36f, backZ + 0.14f * g, primary, light);
                float twitch = (float) Math.sin(age * 0.25f) * 0.05f;
                for (int side : new int[]{-1, 1}) {
                    for (int leg = 0; leg < 2; leg++) {
                        float ly = shoulderY + leg * 0.22f;
                        float xStart = side * halfW * 0.65f;
                        float xEnd = side * (halfW * 0.65f + 0.45f * g);
                        drawBox(pose, vc, Math.min(xStart, xEnd), ly - 0.035f + twitch * (leg == 0 ? 1 : -1), backZ + 0.08f,
                                Math.max(xStart, xEnd), ly + 0.035f + twitch * (leg == 0 ? 1 : -1), backZ + 0.16f, secondary, light);
                    }
                }
            }
            default -> {
                drawBox(pose, vc, -0.04f, shoulderY, backZ, 0.04f, shoulderY + 0.30f * g, backZ + 0.20f * g, primary, light);
            }
        }
    }

    private static void renderTail(
            PoseStack.Pose pose,
            VertexConsumer vc,
            ChimeraArchetype arch,
            float hipY,
            float halfW,
            float g,
            float age,
            int primary,
            int secondary,
            int light
    ) {
        float startZ = halfW * 0.55f + 0.04f;
        float sway = (float) Math.sin(age * 0.22f) * 0.12f * g;
        int segs = 4;
        for (int i = 0; i < segs; i++) {
            float frac = (i + 1) / (float) segs;
            float z0 = startZ + i * 0.16f * g;
            float z1 = startZ + (i + 1) * 0.16f * g;
            float xOff = sway * frac;
            float yOff = arch == ChimeraArchetype.ARTHROPOD
                    ? -frac * frac * 0.32f * g
                    : frac * 0.12f * g;
            float halfThick = arch == ChimeraArchetype.AQUATIC && i == segs - 1
                    ? 0.14f * g
                    : Math.max(0.035f, (0.075f - i * 0.01f) * g);
            int col = i == segs - 1 ? secondary : primary;
            drawBox(pose, vc, xOff - halfThick, hipY + yOff - halfThick, z0,
                    xOff + halfThick, hipY + yOff + halfThick, z1, col, light);
        }
    }

    private static void renderLimbAccents(
            PoseStack.Pose pose,
            VertexConsumer vc,
            ChimeraArchetype arch,
            float groundY,
            float midY,
            float bbH,
            float halfW,
            float g,
            int primary,
            int secondary,
            int light
    ) {
        float cuffW = 0.085f * g;
        float armX = halfW + 0.08f;
        float ankleY = groundY - Math.min(0.24f, bbH * 0.16f);
        for (int side : new int[]{-1, 1}) {
            float sx = side * armX;
            drawBox(pose, vc, sx - cuffW, midY - 0.07f, -cuffW, sx + cuffW, midY + 0.07f, cuffW, primary, light);
            float legX = side * Math.max(0.12f, halfW * 0.45f);
            drawBox(pose, vc, legX - cuffW, ankleY - 0.06f, -cuffW, legX + cuffW, ankleY + 0.06f, cuffW,
                    arch == ChimeraArchetype.QUADRUPED ? secondary : primary, light);
        }
    }

    private static void renderAuraTrail(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float midY,
            float halfW,
            float g,
            float age,
            int auraArgb,
            int light
    ) {
        float radius = (halfW + 0.26f) * g;
        for (int i = 0; i < 4; i++) {
            double a = age * 0.12 + i * (Math.PI * 0.5);
            float mx = (float) Math.cos(a) * radius;
            float mz = (float) Math.sin(a) * radius;
            float my = midY + (float) Math.sin(age * 0.18 + i * 1.4) * 0.18f;
            float s = 0.045f * g;
            drawBox(pose, vc, mx - s, my - s, mz - s, mx + s, my + s, mz + s, auraArgb, light);
        }
    }

    private static void drawBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb,
            int light
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        quad(pose, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a, light, 0, 1, 0);
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a, light, 0, -1, 0);
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a, light, 0, 0, 1);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a, light, 0, 0, -1);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a, light, -1, 0, 0);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a, light, 1, 0, 0);
    }

    private static void quad(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            int light,
            float nx, float ny, float nz
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0f, 0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1f, 0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1f, 1f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0f, 1f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }
}
