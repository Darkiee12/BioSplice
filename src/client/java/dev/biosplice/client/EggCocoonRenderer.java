package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.morph.EggStageVisualMath;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.NullMarked;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@NullMarked
public final class EggCocoonRenderer {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");
    private static final int TITANIUM_RGB = 0x5A6570;
    private static final int SLATE_RGB = 0x28333E;
    private static final int GLASS_RGB = 0xB8D4DA;
    private static final int AMBER_RGB = 0xF5A623;

    private static final Map<String, LivingEntity> BABY_PREVIEW_CACHE = new HashMap<>();

    private EggCocoonRenderer() {
    }

    public static void render(
            Minecraft mc,
            Vec3 cam,
            CameraRenderState cameraState,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        if (!(ClientEggState.view() instanceof ClientEggState.EggView.Active active)) {
            return;
        }
        if (!(mc.level instanceof ClientLevel clientLevel)) {
            return;
        }
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float progress = active.phaseProgress(pt);
        float impulse = ClientEggState.exertionImpulse(pt);
        float time = ClientEggState.timeTicks(pt);
        EggStageVisualMath.SpeciesPalette palette = EggStageVisualMath.paletteFor(active.speciesId());

        BlockPos eggPos = active.eggPos();
        BlockPos subjectPos = active.subjectPos();
        if (cam.distanceToSqr(eggPos.getX() + 0.5, eggPos.getY() + 0.5, eggPos.getZ() + 0.5) > 2304.0) {
            return;
        }

        double sx = subjectPos.getX() + 0.5;
        double sy = subjectPos.getY();
        double sz = subjectPos.getZ() + 0.5;
        double ex = eggPos.getX() + 0.5;
        double ey = eggPos.getY();
        double ez = eggPos.getZ() + 0.5;
        double hx = active.hasHelmet() ? active.helmetPos().getX() + 0.5 : sx;
        double hy = active.hasHelmet() ? active.helmetPos().getY() + 0.15 : sy + 2.35;
        double hz = active.hasHelmet() ? active.helmetPos().getZ() + 0.5 : sz;
        double ax = active.hasArm() ? active.armPos().getX() + 0.5 : ex + 1.15;
        double ay = active.hasArm() ? active.armPos().getY() + 0.5 : ey + 2.15;
        double az = active.hasArm() ? active.armPos().getZ() + 0.5 : ez;

        EggStageVisualMath.SleeveSample sleeve = EggStageVisualMath.evaluateSleeve(active.phase(), progress);
        if (sleeve.visible()) {
            renderFullBodySleeve(poseStack, collector, cam, sx, sy, sz, hx, hy, hz, sleeve, palette, time);
            if (sleeve.babyMorphMix() > 0.04f) {
                float babyScale = EggStageVisualMath.lerp(0.24f, 0.58f, sleeve.babyMorphMix())
                        * (1.0f - sleeve.dissolveAmount() * 0.65f);
                renderBabySpeciesEntity(
                        mc,
                        clientLevel,
                        cameraState,
                        poseStack,
                        collector,
                        active.speciesId(),
                        sx - cam.x,
                        sy + 0.14 + sleeve.fluidFill() * 0.22 - cam.y,
                        sz - cam.z,
                        babyScale,
                        (time * 2.4f) % 360.0f,
                        0.0f,
                        pt
                );
            }
        }

        EggStageVisualMath.SiphonSample siphon = EggStageVisualMath.evaluateSiphon(active.phase(), progress);
        if (siphon.visible()) {
            renderSiphonAndRoboticArm(poseStack, collector, cam, hx, hy, hz, ax, ay, az, ex, ey, ez, siphon, palette, time);
        }

        EggStageVisualMath.CocoonSample cocoon = EggStageVisualMath.evaluateCocoon(
                active.phase(),
                progress,
                impulse,
                time,
                active.crackStage()
        );
        if (cocoon.visible()) {
            renderEggShellFormingOrBursting(poseStack, collector, cam, ex, ey, ez, cocoon, palette);
        }

        EggStageVisualMath.BabyEggSample babySample = EggStageVisualMath.evaluateBabyInEgg(
                active.phase(),
                progress,
                impulse,
                time,
                active.overheated(),
                active.crackStage()
        );
        if (babySample.visible()) {
            renderCradleBaseRing(poseStack, collector, cam, ex, ey, ez, babySample, palette);
            renderBabySpeciesEntity(
                    mc,
                    clientLevel,
                    cameraState,
                    poseStack,
                    collector,
                    active.speciesId(),
                    ex - cam.x,
                    ey + babySample.breatheOffsetY() - cam.y,
                    ez - cam.z,
                    babySample.scale(),
                    (time * 0.85f) % 360.0f,
                    babySample.wobbleDeg(),
                    pt
            );
        }
    }

    private static void renderFullBodySleeve(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double sx,
            double sy,
            double sz,
            double hx,
            double hy,
            double hz,
            EggStageVisualMath.SleeveSample sleeve,
            EggStageVisualMath.SpeciesPalette palette,
            float time
    ) {
        float topY = (float) Math.max(2.02, hy - sy);
        float bottomY = EggStageVisualMath.lerp(topY - 0.24f, 0.02f, sleeve.dropProgress());
        float r = 0.44f;
        float collarH = 0.085f;
        float strut = 0.036f;
        float hdx = (float) (hx - sx);
        float hdz = (float) (hz - sz);

        poseStack.pushPose();
        poseStack.translate(sx - cam.x, sy - cam.y, sz - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            int titanium = argb(0.92f, TITANIUM_RGB);
            int slate = argb(0.90f, SLATE_RGB);
            int glass = argb(0.22f, GLASS_RGB);

            BioSpliceMorphLayer.drawBeam(pose, vc, hdx, topY + 0.35f, hdz, 0.0f, topY, 0.0f, 0.055f, titanium);
            drawHollowRing(pose, vc, r + 0.04f, topY - collarH, topY, 0.07f, titanium);
            drawHollowRing(pose, vc, r + 0.04f, bottomY, bottomY + collarH, 0.07f, titanium);

            float strutBot = bottomY + collarH;
            float strutTop = topY - collarH;
            if (strutTop > strutBot + 0.02f) {
                BlueprintHologramRenderer.drawBox(pose, vc, -r, strutBot, -r, -r + strut, strutTop, -r + strut, slate);
                BlueprintHologramRenderer.drawBox(pose, vc, r - strut, strutBot, -r, r, strutTop, -r + strut, slate);
                BlueprintHologramRenderer.drawBox(pose, vc, -r, strutBot, r - strut, -r + strut, strutTop, r, slate);
                BlueprintHologramRenderer.drawBox(pose, vc, r - strut, strutBot, r - strut, r, strutTop, r, slate);

                float wallT = 0.015f;
                float gx = r - 0.01f;
                BlueprintHologramRenderer.drawBox(pose, vc, -gx, strutBot, -gx, gx, strutTop, -gx + wallT, glass);
                BlueprintHologramRenderer.drawBox(pose, vc, -gx, strutBot, gx - wallT, gx, strutTop, gx, glass);
                BlueprintHologramRenderer.drawBox(pose, vc, -gx, strutBot, -gx + wallT, -gx + wallT, strutTop, gx - wallT, glass);
                BlueprintHologramRenderer.drawBox(pose, vc, gx - wallT, strutBot, -gx + wallT, gx, strutTop, gx - wallT, glass);
            }

            if (sleeve.fluidFill() > 0.01f) {
                float fluidMaxH = Math.max(0.15f, (topY - collarH) - (bottomY + collarH));
                float fluidH = fluidMaxH * sleeve.fluidFill();
                float fy0 = bottomY + collarH;
                float fy1 = fy0 + fluidH;
                float fr = r - 0.045f;
                float shimmer = 0.48f + 0.06f * (float) Math.sin(time * 0.28f);
                int fluidArgb = argb(shimmer, palette.fluidRgb());
                int meniscusArgb = argb(0.82f, palette.coreRgb());
                BlueprintHologramRenderer.drawBox(pose, vc, -fr, fy0, -fr, fr, fy1, fr, fluidArgb);
                BlueprintHologramRenderer.drawBox(pose, vc, -fr, Math.max(fy0, fy1 - 0.035f), -fr, fr, fy1 + 0.01f, fr, meniscusArgb);
            }
        });
        poseStack.popPose();
    }

    private static void renderSiphonAndRoboticArm(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double hx,
            double hy,
            double hz,
            double ax,
            double ay,
            double az,
            double ex,
            double ey,
            double ez,
            EggStageVisualMath.SiphonSample siphon,
            EggStageVisualMath.SpeciesPalette palette,
            float time
    ) {
        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            float p0x = (float) hx;
            float p0y = (float) hy;
            float p0z = (float) hz;
            float peakY = (float) Math.max(hy, ay) + 0.35f;
            float p1x = p0x;
            float p1y = peakY;
            float p1z = p0z;
            float p2x = (float) ax;
            float p2y = peakY;
            float p2z = (float) az;
            float p3x = (float) ax;
            float p3y = (float) ay;
            float p3z = (float) az;

            if (siphon.pipeAlpha() > 0.02f) {
                int pipeCol = argb(0.75f * siphon.pipeAlpha(), TITANIUM_RGB);
                int innerCol = argb(0.35f * siphon.pipeAlpha(), palette.fluidRgb());
                BioSpliceMorphLayer.drawBeam(pose, vc, p0x, p0y, p0z, p1x, p1y, p1z, 0.042f, pipeCol);
                BioSpliceMorphLayer.drawBeam(pose, vc, p1x, p1y, p1z, p2x, p2y, p2z, 0.042f, pipeCol);
                BioSpliceMorphLayer.drawBeam(pose, vc, p2x, p2y, p2z, p3x, p3y, p3z, 0.042f, pipeCol);
                BioSpliceMorphLayer.drawBeam(pose, vc, p1x, p1y, p1z, p2x, p2y, p2z, 0.026f, innerCol);

                float[] slugs = {siphon.slug0(), siphon.slug1(), siphon.slug2()};
                for (float s : slugs) {
                    if (s >= 0.0f && s <= 1.0f) {
                        float[] ptA = samplePolyline(p0x, p0y, p0z, p1x, p1y, p1z, p2x, p2y, p2z, p3x, p3y, p3z, Math.max(0.0f, s - 0.07f));
                        float[] ptB = samplePolyline(p0x, p0y, p0z, p1x, p1y, p1z, p2x, p2y, p2z, p3x, p3y, p3z, Math.min(1.0f, s + 0.07f));
                        BioSpliceMorphLayer.drawBeam(pose, vc, ptA[0], ptA[1], ptA[2], ptB[0], ptB[1], ptB[2], 0.068f, argb(0.92f, palette.coreRgb()));
                    }
                }
            }

            if (siphon.armExtend() > 0.02f) {
                float nozzleGoalX = (float) ex;
                float nozzleGoalY = (float) (ey + 0.96);
                float nozzleGoalZ = (float) ez;
                float ext = siphon.armExtend();
                float tipX = EggStageVisualMath.lerp(p3x, nozzleGoalX, ext);
                float tipY = EggStageVisualMath.lerp(p3y - 0.15f, nozzleGoalY, ext);
                float tipZ = EggStageVisualMath.lerp(p3z, nozzleGoalZ, ext);
                float elbowX = EggStageVisualMath.lerp(p3x, tipX, 0.48f);
                float elbowY = Math.max(p3y, tipY) + 0.28f * ext;
                float elbowZ = EggStageVisualMath.lerp(p3z, tipZ, 0.48f);

                int armPrimary = argb(0.95f, TITANIUM_RGB);
                int armJoint = argb(0.95f, SLATE_RGB);
                BioSpliceMorphLayer.drawBeam(pose, vc, p3x, p3y, p3z, elbowX, elbowY, elbowZ, 0.056f, armPrimary);
                BioSpliceMorphLayer.drawBeam(pose, vc, elbowX, elbowY, elbowZ, tipX, tipY, tipZ, 0.044f, armPrimary);
                float jh = 0.072f;
                BlueprintHologramRenderer.drawBox(pose, vc, elbowX - jh, elbowY - jh, elbowZ - jh, elbowX + jh, elbowY + jh, elbowZ + jh, armJoint);
                float nh = 0.062f;
                BlueprintHologramRenderer.drawBox(pose, vc, tipX - nh, tipY - 0.09f, tipZ - nh, tipX + nh, tipY + 0.05f, tipZ + nh, armJoint);

                if (siphon.streamActive() > 0.02f) {
                    float streamBottomY = (float) (ey + 0.05 + siphon.eggBuildFraction() * 0.36);
                    float pulseR = 0.036f + 0.012f * (float) Math.sin(time * 0.65f);
                    BioSpliceMorphLayer.drawBeam(pose, vc, tipX, tipY - 0.09f, tipZ, (float) ex, streamBottomY, (float) ez, pulseR, argb(0.76f * siphon.streamActive(), palette.fluidRgb()));
                    BioSpliceMorphLayer.drawBeam(pose, vc, tipX, tipY - 0.09f, tipZ, (float) ex, streamBottomY, (float) ez, pulseR * 0.55f, argb(0.92f * siphon.streamActive(), palette.coreRgb()));
                }
            }
        });
        poseStack.popPose();
    }

    private static void renderEggShellFormingOrBursting(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double ex,
            double ey,
            double ez,
            EggStageVisualMath.CocoonSample sample,
            EggStageVisualMath.SpeciesPalette palette
    ) {
        poseStack.pushPose();
        poseStack.translate(ex - cam.x, ey - cam.y, ez - cam.z);
        if (Math.abs(sample.tiltDeg()) > 0.05f) {
            poseStack.mulPose(new Matrix4f()
                    .rotateZ((float) Math.toRadians(sample.tiltDeg()))
                    .rotateX((float) Math.toRadians(sample.tiltDeg() * 0.45f)));
        }
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            if (sample.outerAlpha() > 0.01f) {
                int outerArgb = argb(sample.outerAlpha(), palette.shellRgb());
                float r = sample.outerRadiusXZ();
                float h = sample.outerHeight();
                if (sample.burstSpread() > 0.01f) {
                    float s = sample.burstSpread();
                    float shardR = r * 0.40f;
                    float shardH = h * 0.46f;
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR - s, 0.06f + s * 0.35f, -shardR - s, shardR * 0.2f - s, 0.06f + shardH + s * 0.35f, shardR * 0.2f - s, outerArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR * 0.2f + s, 0.08f + s * 0.45f, -shardR - s, shardR + s, 0.08f + shardH + s * 0.45f, shardR * 0.2f - s, outerArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR - s, 0.05f + s * 0.30f, -shardR * 0.2f + s, shardR * 0.2f - s, 0.05f + shardH + s * 0.30f, shardR + s, outerArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -shardR * 0.2f + s, 0.10f + s * 0.50f, -shardR * 0.2f + s, shardR + s, 0.10f + shardH + s * 0.50f, shardR + s, outerArgb);
                } else {
                    float rBase = r * 0.85f;
                    float rCrown = r * 0.68f;
                    float y1 = h * 0.25f;
                    float y2 = h * 0.75f;
                    BlueprintHologramRenderer.drawBox(pose, vc, -rBase, 0.01f, -rBase, rBase, y1, rBase, outerArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -r, y1, -r, r, y2, r, outerArgb);
                    BlueprintHologramRenderer.drawBox(pose, vc, -rCrown, y2, -rCrown, rCrown, h, rCrown, outerArgb);
                }
            }
            if (sample.ringAlpha() > 0.01f) {
                drawHollowRing(pose, vc, sample.outerRadiusXZ() + 0.07f, sample.ringY(), sample.ringY() + 0.04f, 0.04f, argb(sample.ringAlpha(), palette.coreRgb()));
            }
        });
        poseStack.popPose();
    }

    private static void renderCradleBaseRing(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double ex,
            double ey,
            double ez,
            EggStageVisualMath.BabyEggSample babySample,
            EggStageVisualMath.SpeciesPalette palette
    ) {
        poseStack.pushPose();
        poseStack.translate(ex - cam.x, ey - cam.y, ez - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawHollowRing(pose, vc, 0.36f, 0.005f, 0.045f, 0.045f, argb(0.75f, SLATE_RGB));
            int accentRgb = babySample.heatAccent() ? AMBER_RGB : palette.fluidRgb();
            drawHollowRing(pose, vc, 0.37f, 0.045f, 0.072f, 0.032f, argb(babySample.cradleRingAlpha(), accentRgb));
        });
        poseStack.popPose();
    }

    private static void renderBabySpeciesEntity(
            Minecraft mc,
            ClientLevel clientLevel,
            CameraRenderState cameraState,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            String speciesId,
            double relX,
            double relY,
            double relZ,
            float scale,
            float yawDeg,
            float wobbleDeg,
            float partialTicks
    ) {
        if (scale <= 0.02f) {
            return;
        }
        Optional<LivingEntity> previewOpt = resolveBabyPreview(clientLevel, speciesId);
        if (previewOpt.isEmpty()) {
            return;
        }
        LivingEntity preview = previewOpt.get();
        preview.setYRot(0.0f);
        preview.yRotO = 0.0f;
        preview.yBodyRot = 0.0f;
        preview.yBodyRotO = 0.0f;
        preview.setYHeadRot(0.0f);
        preview.yHeadRotO = 0.0f;
        preview.setXRot(0.0f);
        preview.xRotO = 0.0f;
        preview.tickCount = (int) (clientLevel.getGameTime() & 0x7FFFFFFFL);

        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        EntityRenderState extracted = dispatcher.extractEntity(preview, partialTicks);
        extracted.lightCoords = 0x00F000F0;
        extracted.shadowRadius = 0.0f;
        extracted.nameTag = null;

        poseStack.pushPose();
        poseStack.translate(relX, relY, relZ);
        if (Math.abs(wobbleDeg) > 0.05f) {
            poseStack.mulPose(new Matrix4f()
                    .rotateZ((float) Math.toRadians(wobbleDeg))
                    .rotateX((float) Math.toRadians(wobbleDeg * 0.4f)));
        }
        poseStack.mulPose(new Matrix4f().rotateY((float) Math.toRadians(yawDeg)));
        poseStack.scale(scale, scale, scale);
        dispatcher.submit(extracted, cameraState, 0.0, 0.0, 0.0, poseStack, collector);
        poseStack.popPose();
    }

    private static Optional<LivingEntity> resolveBabyPreview(ClientLevel level, String speciesId) {
        LivingEntity cached = BABY_PREVIEW_CACHE.get(speciesId);
        if (cached != null && cached.level() == level) {
            return Optional.of(cached);
        }
        Identifier parsed = Identifier.tryParse(speciesId);
        if (parsed == null) {
            return Optional.empty();
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(parsed);
        if (typeOpt.isEmpty()) {
            return Optional.empty();
        }
        Entity created = typeOpt.get().create(level, EntitySpawnReason.LOAD);
        if (!(created instanceof LivingEntity living)) {
            return Optional.empty();
        }
        if (living instanceof AgeableMob ageable) {
            ageable.setBaby(true);
        }
        BABY_PREVIEW_CACHE.put(speciesId, living);
        return Optional.of(living);
    }

    private static void drawHollowRing(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float radius,
            float y0,
            float y1,
            float band,
            int argb
    ) {
        BlueprintHologramRenderer.drawBox(pose, vc, -radius, y0, -radius, radius, y1, -radius + band, argb);
        BlueprintHologramRenderer.drawBox(pose, vc, -radius, y0, radius - band, radius, y1, radius, argb);
        BlueprintHologramRenderer.drawBox(pose, vc, -radius, y0, -radius + band, -radius + band, y1, radius - band, argb);
        BlueprintHologramRenderer.drawBox(pose, vc, radius - band, y0, -radius + band, radius, y1, radius - band, argb);
    }

    private static float[] samplePolyline(
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float t
    ) {
        float c = EggStageVisualMath.clamp01(t);
        if (c < 0.25f) {
            float u = c / 0.25f;
            return new float[]{
                    EggStageVisualMath.lerp(x0, x1, u),
                    EggStageVisualMath.lerp(y0, y1, u),
                    EggStageVisualMath.lerp(z0, z1, u)
            };
        }
        if (c < 0.75f) {
            float u = (c - 0.25f) / 0.50f;
            return new float[]{
                    EggStageVisualMath.lerp(x1, x2, u),
                    EggStageVisualMath.lerp(y1, y2, u),
                    EggStageVisualMath.lerp(z1, z2, u)
            };
        }
        float u = (c - 0.75f) / 0.25f;
        return new float[]{
                EggStageVisualMath.lerp(x2, x3, u),
                EggStageVisualMath.lerp(y2, y3, u),
                EggStageVisualMath.lerp(z2, z3, u)
        };
    }

    private static int argb(float alpha01, int rgb) {
        int a = Math.max(0, Math.min(255, Math.round(alpha01 * 255.0f)));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }
}
