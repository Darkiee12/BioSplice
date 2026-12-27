package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.domain.eggchamber.ArmDockProgress;
import dev.biosplice.domain.eggchamber.EggChamberRenderMath;
import dev.biosplice.domain.eggchamber.EggDimensions;
import dev.biosplice.domain.eggchamber.MobMorphProfile;
import dev.biosplice.domain.eggchamber.PourSubPhase;
import dev.biosplice.domain.eggchamber.TransformationState;
import dev.biosplice.morph.EggStageVisualMath;
import dev.biosplice.morph.TargetPaletteExtractor;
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
    private static final int AMBER_RGB = 0xF5A623;
    private static final float POD_HALF_EXTENT = 0.56f;
    private static final float POOL_HALF_EXTENT = 0.50f;
    private static final float POD_HELMET_TOP_Y = 2.18f;
    private static final float POD_HELMET_BOT_Y = 1.50f;
    private static final float POD_FLOOR_Y = 0.0f;
    private static final float POOL_MAX_Y = 2.02f;
    private static final float PRINTER_RETRACT_TICKS = 35.0f;

    private static final Map<String, LivingEntity> BABY_PREVIEW_CACHE = new HashMap<>();

    private EggCocoonRenderer() {}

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
        float time = ClientEggState.timeTicks(pt);
        BlockPos eggPos = active.eggPos();
        if (cam.distanceToSqr(eggPos.getX() + 0.5, eggPos.getY() + 0.5, eggPos.getZ() + 0.5) > 2304.0) {
            return;
        }

        TransformationState chamberState = active.chamberState();
        if (!(chamberState instanceof TransformationState.Idle)) {
            renderChamberEngineSequence(mc, clientLevel, cameraState, poseStack, collector, cam, active, chamberState, pt, time);
            return;
        }

        float progress = active.phaseProgress(pt);
        float impulse = ClientEggState.exertionImpulse(pt);
        EggStageVisualMath.SpeciesPalette palette = EggStageVisualMath.paletteFor(active.speciesId());
        double ex = eggPos.getX() + 0.5;
        double ey = eggPos.getY();
        double ez = eggPos.getZ() + 0.5;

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

    private static void renderChamberEngineSequence(
            Minecraft mc,
            ClientLevel clientLevel,
            CameraRenderState cameraState,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            ClientEggState.EggView.Active active,
            TransformationState state,
            float pt,
            float time
    ) {
        MobMorphProfile profile = ClientEggState.resolveProfileForSpecies(active.speciesId());
        EggDimensions dims = profile.eggDimensions();
        EggStageVisualMath.SpeciesPalette palette = EggStageVisualMath.paletteFor(active.speciesId());
        int[] mobFluidPalette = resolveMultiColorMobPalette(active.speciesId(), profile);

        double sx = active.subjectPos().getX() + 0.5;
        double sy = active.subjectPos().getY();
        double sz = active.subjectPos().getZ() + 0.5;
        double ex = active.eggPos().getX() + 0.5;
        double ey = active.eggPos().getY();
        double ez = active.eggPos().getZ() + 0.5;
        double hx = active.hasHelmet() ? active.helmetPos().getX() + 0.5 : sx;
        double hy = active.hasHelmet() ? active.helmetPos().getY() + 0.15 : sy + 2.75;
        double hz = active.hasHelmet() ? active.helmetPos().getZ() + 0.5 : sz;
        double ax = active.hasArm() ? active.armPos().getX() + 0.5 : ex + 1.15;
        double ay = active.hasArm() ? active.armPos().getY() + 0.5 : ey + 2.15;
        double az = active.hasArm() ? active.armPos().getZ() + 0.5 : ez;

        switch (state) {
            case TransformationState.Idle _ -> {}
            case TransformationState.LockIn s -> {
                float p = s.cameraBlend().value();
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 0.25f * p, 0.0f, 0.0f, false, false, 0.0f, mobFluidPalette, time);
                renderScanRing(poseStack, collector, cam, sx, sy, sz, p, profile.fluidPalette().foamArgb());
            }
            case TransformationState.Encapsulate s -> {
                float wrap = EggChamberRenderMath.smoothstep(s.rigWrapProgress().value());
                float helmetP = Math.min(1.0f, 0.25f + wrap * 1.15f);
                float shroudP = Math.max(0.0f, (wrap - 0.18f) / 0.82f);
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, helmetP, shroudP, 0.0f, false, false, 0.0f, mobFluidPalette, time);
                if (s.earlyEggProgress().value() > 0.005f) {
                    float eggP = s.earlyEggProgress().value();
                    renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, eggP, 0.0f, palette, mobFluidPalette, time);
                    renderEggPrinterTube(poseStack, collector, cam, ex, ey, ez, dims, eggP, 0.0f, palette, time);
                }
            }
            case TransformationState.BuildEgg s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, false, false, 0.0f, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, s.eggProgress().value(), 0.0f, palette, mobFluidPalette, time);
                renderEggPrinterTube(poseStack, collector, cam, ex, ey, ez, dims, s.eggProgress().value(), 0.0f, palette, time);
            }
            case TransformationState.SubmergeAndPartialMorph s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, true, false, s.fluidLevel().value(), mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, 0.0f, palette, mobFluidPalette, time);
                float printerRetract = EggStageVisualMath.clamp01((s.elapsed().value() + pt) / PRINTER_RETRACT_TICKS);
                if (printerRetract < 0.995f) {
                    renderEggPrinterTube(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, EggChamberRenderMath.smoothstep(printerRetract), palette, time);
                }
                renderTopFedFluidAndPool(poseStack, collector, cam, sx, sy, sz, s, mobFluidPalette, profile, time);
            }
            case TransformationState.Dissolve s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, true, false, 1.0f, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, 0.0f, palette, mobFluidPalette, time);
                float dissolveMix = 1.0f - s.playerAlpha().value();
                renderDissolvePool(poseStack, collector, cam, sx, sy, sz, 1.0f, s.agitationLevel().value(), dissolveMix, false, mobFluidPalette, profile, time);
                float armPreExtend = EggStageVisualMath.clamp01((dissolveMix - 0.35f) / 0.65f);
                if (armPreExtend > 0.01f) {
                    renderConduitPipeTransfer(poseStack, collector, cam, hx, hy, hz, ax, ay, az, 0.0f, mobFluidPalette, time);
                    renderRoboticArmInject(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, ArmDockProgress.of(armPreExtend * 0.45f), 0.0f, false, mobFluidPalette, time);
                }
            }
            case TransformationState.PipeTransfer s -> {
                float stepFrac = Math.min(1.0f, (s.elapsed().value() + pt) / (float) Math.max(1, s.duration().value()));
                float smoothRemaining = Math.max(0.0f, 1.0f - stepFrac);
                float smoothFlow = stepFrac;
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, false, true, smoothRemaining, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, smoothFlow * 0.25f, palette, mobFluidPalette, time);
                if (smoothRemaining > 0.005f) {
                    renderDissolvePool(poseStack, collector, cam, sx, sy, sz, smoothRemaining, 0.72f, 1.0f, true, mobFluidPalette, profile, time);
                }
                renderConduitPipeTransfer(poseStack, collector, cam, hx, hy, hz, ax, ay, az, smoothFlow, mobFluidPalette, time);
                ArmDockProgress prepDock = ArmDockProgress.of(0.45f + 0.45f * EggChamberRenderMath.smoothstep(smoothFlow));
                renderRoboticArmInject(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, prepDock, smoothFlow * 0.25f, smoothFlow > 0.55f, mobFluidPalette, time);
            }
            case TransformationState.ArmInject s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, false, false, 0.0f, mobFluidPalette, time);
                float visualFill = 0.25f + 0.75f * s.eggFillLevel().value();
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, visualFill, palette, mobFluidPalette, time);
                renderConduitPipeTransfer(poseStack, collector, cam, hx, hy, hz, ax, ay, az, 1.0f, mobFluidPalette, time);
                ArmDockProgress fullDock = ArmDockProgress.of(0.90f + 0.10f * s.armDock().value());
                renderRoboticArmInject(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, fullDock, visualFill, true, mobFluidPalette, time);
            }
            case TransformationState.IncubationDelay s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, s.rigResetProgress().value(), false, false, 0.0f, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, 1.0f, palette, mobFluidPalette, time);
                float armRetract = 1.0f - EggChamberRenderMath.smoothstep(s.rigResetProgress().value());
                if (armRetract > 0.02f) {
                    renderRoboticArmInject(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, ArmDockProgress.of(armRetract), 0.0f, false, mobFluidPalette, time);
                }
                float pulseScale = profile.babyScaleRange().endScale() * (0.94f + 0.06f * (float) Math.sin(s.eggPulsePhase().value() * Math.PI * 2.0));
                renderBabySpeciesEntity(
                        mc,
                        clientLevel,
                        cameraState,
                        poseStack,
                        collector,
                        active.speciesId(),
                        ex - cam.x,
                        ey + dims.height() * 0.22 - cam.y,
                        ez - cam.z,
                        pulseScale * 0.65f,
                        (time * 0.9f) % 360.0f,
                        0.0f,
                        pt
                );
            }
            case TransformationState.HatchComplete s -> {
                float burst = s.hatchBreakProgress().value();
                EggStageVisualMath.CocoonSample burstSample = EggStageVisualMath.evaluateCocoon(
                        EggStageVisualMath.EggVisualPhase.HATCHING,
                        burst,
                        0.0f,
                        time,
                        2
                );
                renderEggShellFormingOrBursting(poseStack, collector, cam, ex, ey, ez, burstSample, palette);
            }
        }
    }

    private static int[] resolveMultiColorMobPalette(String speciesId, MobMorphProfile profile) {
        int[] texPalette = ClientMobTextureCache.resolveTargetPalette(speciesId, true, "", "");
        int c0 = texPalette.length > 0 ? texPalette[0] : profile.fluidPalette().primaryArgb();
        int c1 = texPalette.length > 1 ? texPalette[1] : profile.fluidPalette().secondaryArgb();
        int c2 = texPalette.length > 2 ? texPalette[2] : profile.fluidPalette().foamArgb();
        int c3 = profile.fluidPalette().foamArgb();
        return new int[]{
                (c0 & 0x00FFFFFF) | 0xD8000000,
                (c1 & 0x00FFFFFF) | 0xCC000000,
                (c2 & 0x00FFFFFF) | 0xDD000000,
                (c3 & 0x00FFFFFF) | 0xE8000000
        };
    }

    private static void renderArticulatedHelmetRig(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double sx,
            double sy,
            double sz,
            double hy,
            float helmetP,
            float shroudExtend,
            float rigResetProgress,
            boolean injecting,
            boolean suctionMode,
            float fluidLevel,
            int[] liquidPalette,
            float time
    ) {
        if (helmetP <= 0.01f || rigResetProgress >= 0.99f) {
            return;
        }
        float ceilingY = (float) Math.max(2.65, hy - sy);
        float easedH = EggChamberRenderMath.smoothstep(helmetP);
        float topY = ceilingY - 0.16f + (POD_HELMET_TOP_Y - (ceilingY - 0.16f)) * easedH;
        float botY = topY - (0.28f + (POD_HELMET_TOP_Y - POD_HELMET_BOT_Y - 0.28f) * easedH);
        float pulsePos = (time * (suctionMode ? 0.055f : 0.045f)) % 1.0f;
        int pulseCycle = (int) (time / 10.0f);

        poseStack.pushPose();
        poseStack.translate(sx - cam.x, sy - cam.y, sz - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                RestraintBoxRenderer.renderWorldStasisPodAssembly(
                        pose,
                        vc,
                        ceilingY,
                        topY,
                        botY,
                        POD_FLOOR_Y,
                        POD_HALF_EXTENT,
                        POD_HALF_EXTENT,
                        helmetP,
                        shroudExtend,
                        rigResetProgress,
                        injecting,
                        suctionMode,
                        fluidLevel,
                        pulsePos,
                        liquidPalette,
                        pulseCycle
                )
        );
        poseStack.popPose();
    }

    private static void renderScanRing(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double sx,
            double sy,
            double sz,
            float progress,
            int glowArgb
    ) {
        float y = 2.05f * (1.0f - progress) + 0.12f;
        poseStack.pushPose();
        poseStack.translate(sx - cam.x, sy - cam.y, sz - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                drawHollowRing(pose, vc, POD_HALF_EXTENT + 0.02f, y, y + 0.045f, 0.038f, glowArgb)
        );
        poseStack.popPose();
    }

    private static void renderTopFedFluidAndPool(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double sx,
            double sy,
            double sz,
            TransformationState.SubmergeAndPartialMorph s,
            int[] mobPalette,
            MobMorphProfile profile,
            float time
    ) {
        float nozzleY = POD_HELMET_TOP_Y - 0.12f;
        float floorY = 0.04f;
        float fluidLevel = s.fluidLevel().value();
        float liquidY = floorY + (POOL_MAX_Y - floorY) * fluidLevel;
        float playerHeadY = 1.65f;
        float playerShoulderY = 1.35f;

        poseStack.pushPose();
        poseStack.translate(sx - cam.x, sy - cam.y, sz - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            int fluidCol = profile.fluidPalette().primaryArgb();
            int accentCol = mobPalette[1];
            int glowCol = profile.fluidPalette().foamArgb();
            float nozOff = POD_HALF_EXTENT * 0.54f;
            float[][] nozzles = {{nozOff, nozOff}, {-nozOff, nozOff}, {nozOff, -nozOff}, {-nozOff, -nozOff}};

            switch (s.pourPhase()) {
                case PourSubPhase.ValveOpenAndPour v -> {
                    double rawTip = floorY + v.streamTipHeight().value() * (nozzleY - floorY);
                    for (int i = 0; i < nozzles.length; i++) {
                        float collisionY = (i % 2 == 0) ? playerHeadY : playerShoulderY;
                        float clampedBottom = (float) EggChamberRenderMath.clampStreamTipY(rawTip, v.floorImpacted() ? floorY : collisionY, floorY);
                        if (nozzleY > clampedBottom + 0.02f) {
                            float jitter = 0.009f * (float) Math.sin(time * 0.8f + i * 1.7f);
                            int streamCol = (i % 2 == 0) ? fluidCol : accentCol;
                            BioSpliceMorphLayer.drawBeam(pose, vc, nozzles[i][0], nozzleY, nozzles[i][1], nozzles[i][0] + jitter, clampedBottom, nozzles[i][1] - jitter, 0.030f, streamCol);
                            BioSpliceMorphLayer.drawBeam(pose, vc, nozzles[i][0], nozzleY, nozzles[i][1], nozzles[i][0] + jitter, clampedBottom, nozzles[i][1] - jitter, 0.015f, glowCol);
                        }
                    }
                }
                case PourSubPhase.PoolRiseAndSplash p -> {
                    for (int i = 0; i < nozzles.length; i++) {
                        float collisionY = (i % 2 == 0) ? playerShoulderY : floorY;
                        float clampedBottom = (float) EggChamberRenderMath.clampStreamTipY(floorY, collisionY, liquidY);
                        if (nozzleY > clampedBottom + 0.02f) {
                            float sway = 0.013f * (float) Math.sin(time * 0.9f + i * 1.5f);
                            int streamCol = (i % 2 == 0) ? fluidCol : accentCol;
                            BioSpliceMorphLayer.drawBeam(pose, vc, nozzles[i][0], nozzleY, nozzles[i][1], nozzles[i][0] + sway, clampedBottom, nozzles[i][1] - sway, 0.034f, streamCol);
                            BioSpliceMorphLayer.drawBeam(pose, vc, nozzles[i][0], nozzleY, nozzles[i][1], nozzles[i][0] + sway, clampedBottom, nozzles[i][1] - sway, 0.016f, glowCol);
                        }
                    }
                    if (fluidLevel > 0.005f) {
                        drawMultiColorFluidColumn(pose, vc, POOL_HALF_EXTENT, floorY, liquidY, 0.35f * s.morphFactor().value(), mobPalette, profile.fluidPalette().primaryArgb(), glowCol, time);
                    }
                }
                case PourSubPhase.TopOffAndShutoff t -> {
                    float taper = t.streamTaper().value();
                    if (taper > 0.02f && !t.valvesClosed()) {
                        for (float[] n : nozzles) {
                            if (nozzleY > liquidY + 0.02f) {
                                BioSpliceMorphLayer.drawBeam(pose, vc, n[0], nozzleY, n[1], n[0], liquidY, n[1], 0.028f * taper, fluidCol);
                            }
                        }
                    }
                    drawMultiColorFluidColumn(pose, vc, POOL_HALF_EXTENT, floorY, liquidY, 0.40f, mobPalette, profile.fluidPalette().primaryArgb(), glowCol, time);
                }
            }
        });
        poseStack.popPose();
    }

    private static void renderDissolvePool(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double sx,
            double sy,
            double sz,
            float fluidLevel,
            float agitation,
            float mobColorMix,
            boolean suctionVortex,
            int[] mobPalette,
            MobMorphProfile profile,
            float time
    ) {
        float floorY = 0.04f;
        float topY = floorY + (POOL_MAX_Y - floorY) * Math.max(0.0f, Math.min(1.0f, fluidLevel));
        if (topY <= floorY + 0.01f) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(sx - cam.x, sy - cam.y, sz - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawMultiColorFluidColumn(pose, vc, POOL_HALF_EXTENT, floorY, topY, mobColorMix, mobPalette, profile.fluidPalette().primaryArgb(), profile.fluidPalette().foamArgb(), time);
            if (agitation > 0.02f) {
                for (int i = 0; i < 4; i++) {
                    float phase = (time * 0.055f + i * 0.25f) % 1.0f;
                    float ringY = floorY + phase * (topY - floorY);
                    int ringCol = TargetPaletteExtractor.colorAt(mobPalette, i + (int) (time * 0.15f));
                    float ringR = POOL_HALF_EXTENT - 0.04f - 0.04f * (float) Math.sin(phase * Math.PI);
                    drawHollowRing(pose, vc, ringR, ringY, ringY + 0.032f, 0.042f, (ringCol & 0x00FFFFFF) | 0xCC000000);
                }
            }
            if (suctionVortex) {
                float vortexR = 0.22f + 0.06f * (float) Math.sin(time * 0.65f);
                drawHollowRing(pose, vc, vortexR, Math.max(floorY, topY - 0.04f), topY + 0.02f, 0.048f, (mobPalette[2] & 0x00FFFFFF) | 0xEE000000);
                drawHollowRing(pose, vc, vortexR * 0.52f, Math.max(floorY, topY - 0.06f), topY + 0.01f, 0.036f, profile.fluidPalette().foamArgb());
            }
        });
        poseStack.popPose();
    }

    private static void drawMultiColorFluidColumn(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float r,
            float floorY,
            float topY,
            float mobMix,
            int[] mobPalette,
            int baseFluidArgb,
            int foamArgb,
            float time
    ) {
        int bands = 4;
        float span = topY - floorY;
        float bandH = span / bands;
        for (int b = 0; b < bands; b++) {
            float y0 = floorY + b * bandH;
            float y1 = (b == bands - 1) ? topY : (y0 + bandH + 0.004f);
            int targetBandCol = mobPalette[(b + (int) (time * 0.08f)) % mobPalette.length];
            int mixed = blendArgb(baseFluidArgb, targetBandCol, Math.max(0.0f, Math.min(1.0f, mobMix)));
            float inset = 0.006f * (float) Math.sin(time * 0.35f + b * 1.4f);
            float br = r - Math.abs(inset);
            BlueprintHologramRenderer.drawBox(pose, vc, -br, y0, -br, br, y1, br, mixed);
        }
        BlueprintHologramRenderer.drawBox(pose, vc, -r, Math.max(floorY, topY - 0.032f), -r, r, topY + 0.010f, r, foamArgb);
    }

    private static void renderEggPrinterTube(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ex,
            float ey,
            float ez,
            EggDimensions dims,
            float buildProgress,
            float retractProgress,
            EggStageVisualMath.SpeciesPalette palette,
            float time
    ) {
        float r = dims.halfWidth();
        float maxH = dims.height();
        float curH = maxH * Math.max(0.0f, Math.min(1.0f, buildProgress));
        float ceilingTopY = ey + 2.15f;
        float activeTipY = ey + 0.02f + curH;
        float tipY = activeTipY + (ceilingTopY - activeTipY) * Math.max(0.0f, Math.min(1.0f, retractProgress));
        if (ceilingTopY <= tipY + 0.04f) {
            return;
        }
        float tubeR = Math.max(0.048f, Math.min(0.11f, r * 0.62f));
        int tubeCol = argb(0.92f, TITANIUM_RGB);
        int cuffCol = argb(0.95f, SLATE_RGB);
        int printGlow = argb(0.88f, palette.coreRgb());

        BioSpliceMorphLayer.drawBeam(pose, vc, ex, ceilingTopY, ez, ex, tipY + 0.05f, ez, tubeR, tubeCol);
        BlueprintHologramRenderer.drawBox(
                pose, vc,
                ex - tubeR * 1.35f, tipY, ez - tubeR * 1.35f,
                ex + tubeR * 1.35f, tipY + 0.075f, ez + tubeR * 1.35f,
                cuffCol
        );
        if (retractProgress < 0.05f && buildProgress < 0.995f) {
            float pulse = 0.72f + 0.24f * (float) Math.sin(time * 0.6f);
            BlueprintHologramRenderer.drawBox(
                    pose, vc,
                    ex - r * 1.10f, tipY - 0.015f, ez - r * 1.10f,
                    ex + r * 1.10f, tipY + 0.020f, ez + r * 1.10f,
                    argb(pulse, palette.coreRgb())
            );
            BioSpliceMorphLayer.drawBeam(pose, vc, ex, tipY, ez, ex, ey + curH, ez, tubeR * 0.45f, printGlow);
        }
    }

    private static void renderEggPrinterTube(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double ex,
            double ey,
            double ez,
            EggDimensions dims,
            float buildProgress,
            float retractProgress,
            EggStageVisualMath.SpeciesPalette palette,
            float time
    ) {
        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                renderEggPrinterTube(pose, vc, (float) ex, (float) ey, (float) ez, dims, buildProgress, retractProgress, palette, time)
        );
        poseStack.popPose();
    }

    private static void renderConduitPipeTransfer(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double hx,
            double hy,
            double hz,
            double ax,
            double ay,
            double az,
            float conduitFlow,
            int[] mobPalette,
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

            int pipeCol = argb(0.76f, TITANIUM_RGB);
            int innerCol = mobPalette[0];
            BioSpliceMorphLayer.drawBeam(pose, vc, p0x, p0y, p0z, p1x, p1y, p1z, 0.044f, pipeCol);
            BioSpliceMorphLayer.drawBeam(pose, vc, p1x, p1y, p1z, p2x, p2y, p2z, 0.044f, pipeCol);
            BioSpliceMorphLayer.drawBeam(pose, vc, p2x, p2y, p2z, p3x, p3y, p3z, 0.044f, pipeCol);
            if (conduitFlow > 0.01f) {
                BioSpliceMorphLayer.drawBeam(pose, vc, p1x, p1y, p1z, p2x, p2y, p2z, 0.026f, innerCol);
                float flowHead = (time * 0.04f) % 1.0f;
                for (int k = 0; k < 4; k++) {
                    float s = (flowHead + k * 0.25f) % 1.0f;
                    if (s <= conduitFlow + 0.08f) {
                        float[] ptA = samplePolyline(p0x, p0y, p0z, p1x, p1y, p1z, p2x, p2y, p2z, p3x, p3y, p3z, Math.max(0.0f, s - 0.06f));
                        float[] ptB = samplePolyline(p0x, p0y, p0z, p1x, p1y, p1z, p2x, p2y, p2z, p3x, p3y, p3z, Math.min(1.0f, s + 0.06f));
                        int slugCol = (mobPalette[k % mobPalette.length] & 0x00FFFFFF) | 0xF5000000;
                        BioSpliceMorphLayer.drawBeam(pose, vc, ptA[0], ptA[1], ptA[2], ptB[0], ptB[1], ptB[2], 0.064f, slugCol);
                    }
                }
            }
        });
        poseStack.popPose();
    }

    private static void renderRoboticArmInject(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double ax,
            double ay,
            double az,
            double ex,
            double ey,
            double ez,
            EggDimensions dims,
            ArmDockProgress armDock,
            float eggFill,
            boolean wireFlowActive,
            int[] mobPalette,
            float time
    ) {
        float pinR = dims.microPinRadius();
        float pinLen = Math.max(0.08f, dims.height() * 0.34f);
        EggChamberRenderMath.Vec3d shoulder = new EggChamberRenderMath.Vec3d(ax, ay, az);
        EggChamberRenderMath.Vec3d retracted = new EggChamberRenderMath.Vec3d(ax, ay - 0.18, az);
        EggChamberRenderMath.Vec3d eggSocket = new EggChamberRenderMath.Vec3d(ex, ey + dims.height() + pinLen, ez);
        EggChamberRenderMath.Vec3d tipGoal = EggChamberRenderMath.computeArmTipForDock(retracted, eggSocket, armDock);
        double span = shoulder.distanceTo(eggSocket);
        double linkLen = Math.max(0.75, span * 0.62);
        EggChamberRenderMath.ArmIKSolution ik = EggChamberRenderMath.solveTwoLinkArmIK(shoulder, tipGoal, linkLen, linkLen, true);

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            int armPrimary = argb(0.95f, TITANIUM_RGB);
            int armJoint = argb(0.95f, SLATE_RGB);
            BioSpliceMorphLayer.drawBeam(
                    pose, vc,
                    (float) shoulder.x(), (float) shoulder.y(), (float) shoulder.z(),
                    (float) ik.elbow().x(), (float) ik.elbow().y(), (float) ik.elbow().z(),
                    0.046f, armPrimary
            );
            BioSpliceMorphLayer.drawBeam(
                    pose, vc,
                    (float) ik.elbow().x(), (float) ik.elbow().y(), (float) ik.elbow().z(),
                    (float) ik.tip().x(), (float) ik.tip().y(), (float) ik.tip().z(),
                    0.034f, armPrimary
            );
            float jh = 0.056f;
            BlueprintHologramRenderer.drawBox(
                    pose, vc,
                    (float) ik.elbow().x() - jh, (float) ik.elbow().y() - jh, (float) ik.elbow().z() - jh,
                    (float) ik.elbow().x() + jh, (float) ik.elbow().y() + jh, (float) ik.elbow().z() + jh,
                    armJoint
            );
            float nh = Math.max(0.022f, pinR * 1.9f);
            BlueprintHologramRenderer.drawBox(
                    pose, vc,
                    (float) ik.tip().x() - nh, (float) ik.tip().y() - nh, (float) ik.tip().z() - nh,
                    (float) ik.tip().x() + nh, (float) ik.tip().y() + nh, (float) ik.tip().z() + nh,
                    armJoint
            );

            float wireOffY = 0.048f;
            BioSpliceMorphLayer.drawBeam(
                    pose, vc,
                    (float) shoulder.x(), (float) shoulder.y() + wireOffY, (float) shoulder.z(),
                    (float) ik.elbow().x(), (float) ik.elbow().y() + wireOffY, (float) ik.elbow().z(),
                    0.014f, 0x99CBD5E1
            );
            BioSpliceMorphLayer.drawBeam(
                    pose, vc,
                    (float) ik.elbow().x(), (float) ik.elbow().y() + wireOffY, (float) ik.elbow().z(),
                    (float) ik.tip().x(), (float) ik.tip().y() + wireOffY * 0.6f, (float) ik.tip().z(),
                    0.012f, 0x99CBD5E1
            );
            if (wireFlowActive) {
                float u = (time * 0.06f) % 1.0f;
                int wCol = (mobPalette[(int) (time * 0.2f) % mobPalette.length] & 0x00FFFFFF) | 0xF0000000;
                float wx0 = EggStageVisualMath.lerp((float) shoulder.x(), (float) ik.elbow().x(), u);
                float wy0 = EggStageVisualMath.lerp((float) shoulder.y() + wireOffY, (float) ik.elbow().y() + wireOffY, u);
                float wz0 = EggStageVisualMath.lerp((float) shoulder.z(), (float) ik.elbow().z(), u);
                float wx1 = EggStageVisualMath.lerp((float) ik.elbow().x(), (float) ik.tip().x(), u);
                float wy1 = EggStageVisualMath.lerp((float) ik.elbow().y() + wireOffY, (float) ik.tip().y() + wireOffY * 0.6f, u);
                float wz1 = EggStageVisualMath.lerp((float) ik.elbow().z(), (float) ik.tip().z(), u);
                BioSpliceMorphLayer.drawBeam(pose, vc, (float) shoulder.x(), (float) shoulder.y() + wireOffY, (float) shoulder.z(), wx0, wy0, wz0, 0.018f, wCol);
                BioSpliceMorphLayer.drawBeam(pose, vc, (float) ik.elbow().x(), (float) ik.elbow().y() + wireOffY, (float) ik.elbow().z(), wx1, wy1, wz1, 0.016f, wCol);
            }

            float needleTipY = (float) ik.tip().y() - pinLen;
            BioSpliceMorphLayer.drawBeam(
                    pose, vc,
                    (float) ik.tip().x(), (float) ik.tip().y() - nh, (float) ik.tip().z(),
                    (float) ik.tip().x(), needleTipY, (float) ik.tip().z(),
                    pinR, 0xFFE2E8F0
            );
            if (eggFill > 0.01f && armDock.value() > 0.85f) {
                float pulseR = pinR * (1.25f + 0.35f * (float) Math.sin(time * 0.7f));
                int injCol = (mobPalette[(int) (time * 0.25f) % mobPalette.length] & 0x00FFFFFF) | 0xEE000000;
                BioSpliceMorphLayer.drawBeam(
                        pose, vc,
                        (float) ik.tip().x(), needleTipY, (float) ik.tip().z(),
                        (float) ex, (float) (ey + Math.min(dims.height() * 0.85f, 0.04f + eggFill * dims.height() * 0.75f)), (float) ez,
                        pulseR, injCol
                );
            }
        });
        poseStack.popPose();
    }

    private static void renderExtrudedEggShell(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Vec3 cam,
            double ex,
            double ey,
            double ez,
            EggDimensions dims,
            float buildProgress,
            float fillLevel,
            EggStageVisualMath.SpeciesPalette palette,
            int[] mobPalette,
            float time
    ) {
        float clamped = Math.max(0.0f, Math.min(1.0f, buildProgress));
        if (clamped <= 0.01f) {
            return;
        }
        float maxH = dims.height();
        float curH = maxH * clamped;
        float r = dims.halfWidth();
        poseStack.pushPose();
        poseStack.translate(ex - cam.x, ey - cam.y, ez - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawHollowRing(pose, vc, r + 0.045f, 0.004f, 0.028f, 0.028f, argb(0.84f, SLATE_RGB));
            int shellCol = argb(0.86f, palette.shellRgb());
            float y1 = Math.min(curH, maxH * 0.25f);
            float y2 = Math.min(curH, maxH * 0.75f);
            if (y1 > 0.006f) {
                BlueprintHologramRenderer.drawBox(pose, vc, -r * 0.85f, 0.01f, -r * 0.85f, r * 0.85f, y1, r * 0.85f, shellCol);
            }
            if (y2 > y1 + 0.006f) {
                BlueprintHologramRenderer.drawBox(pose, vc, -r, y1, -r, r, y2, r, shellCol);
            }
            if (curH > y2 + 0.006f) {
                BlueprintHologramRenderer.drawBox(pose, vc, -r * 0.68f, y2, -r * 0.68f, r * 0.68f, curH, r * 0.68f, shellCol);
            }
            if (clamped < 0.99f) {
                float pulseAlpha = 0.70f + 0.22f * (float) Math.sin(time * 0.45f);
                drawHollowRing(pose, vc, r + 0.035f, curH, curH + 0.025f, 0.022f, argb(pulseAlpha, palette.coreRgb()));
            }
            if (fillLevel > 0.01f) {
                float glowH = 0.02f + Math.max(0.02f, maxH - 0.05f) * fillLevel;
                float ir = r * 0.66f;
                int fillCol = (mobPalette[(int) (time * 0.15f) % mobPalette.length] & 0x00FFFFFF) | 0xB8000000;
                BlueprintHologramRenderer.drawBox(pose, vc, -ir, 0.02f, -ir, ir, glowH, ir, fillCol);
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

    private static int blendArgb(int argbA, int argbB, float t) {
        float c = Math.max(0.0f, Math.min(1.0f, t));
        int a = Math.round(((argbA >>> 24) & 0xFF) * (1.0f - c) + ((argbB >>> 24) & 0xFF) * c);
        int r = Math.round(((argbA >>> 16) & 0xFF) * (1.0f - c) + ((argbB >>> 16) & 0xFF) * c);
        int g = Math.round(((argbA >>> 8) & 0xFF) * (1.0f - c) + ((argbB >>> 8) & 0xFF) * c);
        int b = Math.round((argbA & 0xFF) * (1.0f - c) + (argbB & 0xFF) * c);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int argb(float alpha01, int rgb) {
        int a = Math.max(0, Math.min(255, Math.round(alpha01 * 255.0f)));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }
}
