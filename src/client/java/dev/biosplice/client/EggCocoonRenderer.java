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
                    renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, eggP, 0.0f, active.speciesId(), palette, mobFluidPalette, time);
                    renderEggPrinterArm(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, eggP, 0.0f, palette, time);
                }
            }
            case TransformationState.BuildEgg s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, false, false, 0.0f, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, s.eggProgress().value(), 0.0f, active.speciesId(), palette, mobFluidPalette, time);
                renderEggPrinterArm(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, s.eggProgress().value(), 0.0f, palette, time);
            }
            case TransformationState.SubmergeAndPartialMorph s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, true, false, s.fluidLevel().value(), mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, 0.0f, active.speciesId(), palette, mobFluidPalette, time);
                float printerRetract = EggStageVisualMath.clamp01((s.elapsed().value() + pt) / PRINTER_RETRACT_TICKS);
                if (printerRetract < 0.995f) {
                    renderEggPrinterArm(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, 1.0f, EggChamberRenderMath.smoothstep(printerRetract), palette, time);
                }
                renderTopFedFluidAndPool(poseStack, collector, cam, sx, sy, sz, s, mobFluidPalette, profile, time);
            }
            case TransformationState.Dissolve s -> {
                float dissolveP = Math.max(0.0f, Math.min(1.0f, 1.0f - s.playerAlpha().value()));
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, true, false, 1.0f, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, 0.0f, active.speciesId(), palette, mobFluidPalette, time);
                renderDissolvePool(poseStack, collector, cam, sx, sy, sz, 1.0f, s.agitationLevel().value(), dissolveP, false, mobFluidPalette, profile, time);
                float cuffExtend = EggChamberRenderMath.smoothstep(EggStageVisualMath.clamp01((dissolveP - 0.55f) / 0.45f));
                if (cuffExtend > 0.01f) {
                    renderConduitPipeTransfer(poseStack, collector, cam, hx, hy, hz, ax, ay, az, 0.0f, mobFluidPalette, time);
                    renderRoboticArmEggCuffAndPin(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, ArmDockProgress.of(cuffExtend * 0.85f), 0.0f, 0.0f, false, mobFluidPalette, time);
                }
            }
            case TransformationState.PipeTransfer s -> {
                float stepFrac = Math.min(1.0f, (s.elapsed().value() + pt) / (float) Math.max(1, s.duration().value()));
                float smoothRemaining = Math.max(0.0f, 1.0f - stepFrac);
                float smoothFlow = stepFrac;
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, false, true, smoothRemaining, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, smoothFlow * 0.30f, active.speciesId(), palette, mobFluidPalette, time);
                if (smoothRemaining > 0.005f) {
                    renderDissolvePool(poseStack, collector, cam, sx, sy, sz, smoothRemaining, 0.72f, 1.0f, true, mobFluidPalette, profile, time);
                }
                renderConduitPipeTransfer(poseStack, collector, cam, hx, hy, hz, ax, ay, az, smoothFlow, mobFluidPalette, time);
                float cuffDock = Math.min(1.0f, 0.85f + smoothFlow * 0.75f);
                float pinExtend = EggChamberRenderMath.smoothstep(EggStageVisualMath.clamp01((smoothFlow - 0.12f) / 0.32f));
                renderRoboticArmEggCuffAndPin(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, ArmDockProgress.of(cuffDock), pinExtend, smoothFlow * 0.30f, smoothFlow > 0.35f, mobFluidPalette, time);
            }
            case TransformationState.ArmInject s -> {
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, 0.0f, false, false, 0.0f, mobFluidPalette, time);
                float visualFill = 0.30f + 0.70f * s.eggFillLevel().value();
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, visualFill, active.speciesId(), palette, mobFluidPalette, time);
                renderConduitPipeTransfer(poseStack, collector, cam, hx, hy, hz, ax, ay, az, 1.0f, mobFluidPalette, time);
                renderRoboticArmEggCuffAndPin(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, ArmDockProgress.DOCKED, 1.0f, visualFill, true, mobFluidPalette, time);
            }
            case TransformationState.IncubationDelay s -> {
                float resetP = s.rigResetProgress().value();
                renderArticulatedHelmetRig(poseStack, collector, cam, sx, sy, sz, hy, 1.0f, 1.0f, resetP, false, false, 0.0f, mobFluidPalette, time);
                renderExtrudedEggShell(poseStack, collector, cam, ex, ey, ez, dims, 1.0f, 1.0f, active.speciesId(), palette, mobFluidPalette, time);
                float pinRetracted = 1.0f - EggChamberRenderMath.smoothstep(EggStageVisualMath.clamp01(resetP / 0.45f));
                float cuffRetracted = 1.0f - EggChamberRenderMath.smoothstep(EggStageVisualMath.clamp01((resetP - 0.45f) / 0.55f));
                if (cuffRetracted > 0.01f) {
                    renderRoboticArmEggCuffAndPin(poseStack, collector, cam, ax, ay, az, ex, ey, ez, dims, ArmDockProgress.of(cuffRetracted), pinRetracted, 0.0f, false, mobFluidPalette, time);
                }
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
            int clearSolvent = 0x3658D6F0;
            int streamCore = 0x88AEEFF9;
            int glowCol = 0xB8E8FCFF;

            switch (s.pourPhase()) {
                case PourSubPhase.ValveOpenAndPour v -> {
                    double rawTip = floorY + v.streamTipHeight().value() * (nozzleY - floorY);
                    float clampedBottom = (float) EggChamberRenderMath.clampStreamTipY(rawTip, v.floorImpacted() ? floorY : playerHeadY, floorY);
                    if (nozzleY > clampedBottom + 0.02f) {
                        float swayX = 0.011f * (float) Math.sin(time * 0.75f);
                        float swayZ = 0.011f * (float) Math.cos(time * 0.65f);
                        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, nozzleY, 0.0f, swayX, clampedBottom, swayZ, 0.052f, clearSolvent);
                        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, nozzleY, 0.0f, swayX * 0.5f, clampedBottom, swayZ * 0.5f, 0.026f, streamCore);
                    }
                }
                case PourSubPhase.PoolRiseAndSplash p -> {
                    float clampedBottom = Math.max(floorY, liquidY);
                    if (nozzleY > clampedBottom + 0.02f) {
                        float swayX = 0.012f * (float) Math.sin(time * 0.85f);
                        float swayZ = 0.012f * (float) Math.cos(time * 0.72f);
                        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, nozzleY, 0.0f, swayX, clampedBottom, swayZ, 0.056f, clearSolvent);
                        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, nozzleY, 0.0f, swayX * 0.5f, clampedBottom, swayZ * 0.5f, 0.028f, streamCore);
                        drawHollowRing(pose, vc, 0.09f + 0.03f * (float) Math.sin(time * 0.9f), clampedBottom, clampedBottom + 0.03f, 0.035f, glowCol);
                    }
                    if (fluidLevel > 0.005f) {
                        drawMultiColorFluidColumn(pose, vc, POOL_HALF_EXTENT, floorY, liquidY, 0.0f, mobPalette, clearSolvent, glowCol, time);
                        drawPlayerWaterlineFoam(pose, vc, liquidY, fluidLevel, glowCol, clearSolvent, time);
                    }
                }
                case PourSubPhase.TopOffAndShutoff t -> {
                    float taper = t.streamTaper().value();
                    if (taper > 0.02f && !t.valvesClosed() && nozzleY > liquidY + 0.02f) {
                        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, nozzleY, 0.0f, 0.0f, liquidY, 0.0f, 0.048f * taper, clearSolvent);
                        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, nozzleY, 0.0f, 0.0f, liquidY, 0.0f, 0.022f * taper, streamCore);
                    }
                    drawMultiColorFluidColumn(pose, vc, POOL_HALF_EXTENT, floorY, liquidY, 0.0f, mobPalette, clearSolvent, glowCol, time);
                    drawPlayerWaterlineFoam(pose, vc, liquidY, fluidLevel, glowCol, clearSolvent, time);
                }
            }
        });
        poseStack.popPose();
    }

    private static void drawPlayerWaterlineFoam(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float liquidY,
            float fluidLevel,
            int foamArgb,
            int tintArgb,
            float time
    ) {
        int whiteFoam = 0xE6F0FDFA;
        float bodyRadius = Math.max(0.14f, 0.34f * (1.0f - fluidLevel * 0.45f));
        drawHollowRing(pose, vc, bodyRadius + 0.06f, Math.max(0.04f, liquidY - 0.04f), liquidY + 0.055f, 0.065f, whiteFoam);
        drawHollowRing(pose, vc, bodyRadius + 0.13f, Math.max(0.04f, liquidY - 0.02f), liquidY + 0.035f, 0.042f, (foamArgb & 0x00FFFFFF) | 0xCC000000);
        for (int i = 0; i < 8; i++) {
            float angle = time * 0.18f + i * (float) (Math.PI * 0.25);
            float dist = bodyRadius * (0.65f + 0.35f * (float) Math.sin(time * 0.4f + i * 1.3f));
            float fx = (float) Math.cos(angle) * dist;
            float fz = (float) Math.sin(angle) * dist;
            float bob = 0.03f * (float) Math.sin(time * 0.6f + i * 1.9f);
            float sz = 0.032f + 0.014f * (float) Math.cos(time * 0.5f + i);
            int col = (i % 2 == 0) ? whiteFoam : ((tintArgb & 0x00FFFFFF) | 0xDD000000);
            BlueprintHologramRenderer.drawBox(pose, vc, fx - sz, liquidY - 0.02f + bob, fz - sz, fx + sz, liquidY + sz * 2.0f + bob, fz + sz, col);
        }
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
            int clearSolvent = 0x3658D6F0;
            drawMultiColorFluidColumn(pose, vc, POOL_HALF_EXTENT, floorY, topY, mobColorMix, mobPalette, clearSolvent, profile.fluidPalette().foamArgb(), time);
            if (!suctionVortex && mobColorMix > 0.005f && mobColorMix < 0.995f) {
                drawThanosDissolveDust(pose, vc, floorY, topY, mobColorMix, mobPalette, time);
            }
            if (agitation > 0.02f) {
                for (int i = 0; i < 4; i++) {
                    float phase = (time * 0.055f + i * 0.25f) % 1.0f;
                    float ringY = floorY + phase * (topY - floorY);
                    int ringCol = blendArgb(clearSolvent, TargetPaletteExtractor.colorAt(mobPalette, i + (int) (time * 0.15f)), mobColorMix);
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

    private static void drawThanosDissolveDust(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float floorY,
            float topY,
            float dissolveP,
            int[] mobPalette,
            float time
    ) {
        float floatCenterY = 0.74f + 0.075f * (float) Math.sin(time * 0.15f) + 0.24f;
        float zoneOffsetY = dissolveP < 0.36f ? -0.10f : (dissolveP < 0.70f ? 0.02f : 0.14f);
        float zoneSpreadR = dissolveP < 0.36f ? 0.24f : (dissolveP < 0.70f ? 0.18f : 0.12f);
        int count = 44;
        for (int i = 0; i < count; i++) {
            float life = (time * 0.028f + i * 0.0731f) % 1.0f;
            float baseAngle = i * 2.39996f + time * 0.045f + life * 1.85f;
            float radial = zoneSpreadR * (0.35f + 0.65f * ((i * 37 % 100) / 100.0f)) + life * (POOL_HALF_EXTENT - zoneSpreadR - 0.05f);
            radial = Math.min(POOL_HALF_EXTENT - 0.04f, radial);
            float dx = (float) Math.cos(baseAngle) * radial;
            float dz = (float) Math.sin(baseAngle) * radial;
            float driftY = floatCenterY + zoneOffsetY + life * 0.52f + 0.08f * (float) Math.sin(time * 0.22f + i * 1.17f);
            float dy = Math.max(floorY + 0.05f, Math.min(topY - 0.05f, driftY));
            float fade = (float) Math.sin(life * Math.PI);
            float size = (0.012f + 0.016f * (1.0f - life)) * (0.5f + 0.5f * fade);
            int alpha = Math.max(18, Math.min(235, Math.round(fade * 225.0f)));
            int rgb = mobPalette[i % mobPalette.length] & 0x00FFFFFF;
            int col = (alpha << 24) | rgb;
            BlueprintHologramRenderer.drawBox(pose, vc, dx - size, dy - size, dz - size, dx + size, dy + size, dz + size, col);
        }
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
        float mix = Math.max(0.0f, Math.min(1.0f, mobMix));
        float cycle = (time * 0.045f) % mobPalette.length;
        int idx0 = ((int) cycle) % mobPalette.length;
        int idx1 = (idx0 + 1) % mobPalette.length;
        float frac = cycle - (float) Math.floor(cycle);
        int cBotTarget = (blendArgb(mobPalette[idx0], mobPalette[idx1], frac) & 0x00FFFFFF) | 0x98000000;
        int idx2 = (idx1 + 1) % mobPalette.length;
        int cTopTarget = (blendArgb(mobPalette[idx1], mobPalette[idx2], frac) & 0x00FFFFFF) | 0x86000000;
        int bottomCol = blendArgb(baseFluidArgb, cBotTarget, mix);
        int topCol = blendArgb(baseFluidArgb, cTopTarget, mix);
        int meniscusCol = blendArgb((foamArgb & 0x00FFFFFF) | 0x7A000000, topCol, 0.35f);

        drawGradientFluidPrism(pose, vc, -r, floorY, -r, r, topY, r, bottomCol, topCol, meniscusCol);
    }

    private static void drawGradientFluidPrism(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            int bottomCol,
            int topCol,
            int topCapCol
    ) {
        int ba = (bottomCol >>> 24) & 0xFF;
        int br = (bottomCol >>> 16) & 0xFF;
        int bg = (bottomCol >>> 8) & 0xFF;
        int bb = bottomCol & 0xFF;
        int ta = (topCol >>> 24) & 0xFF;
        int tr = (topCol >>> 16) & 0xFF;
        int tg = (topCol >>> 8) & 0xFF;
        int tb = topCol & 0xFF;
        int ca = (topCapCol >>> 24) & 0xFF;
        int cr = (topCapCol >>> 16) & 0xFF;
        int cg = (topCapCol >>> 8) & 0xFF;
        int cb = topCapCol & 0xFF;
        int light = 0x00F000F0;
        int overlay = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;

        vc.addVertex(pose, x0, y0, z0).setColor(br, bg, bb, ba).setUv(0.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, -1.0f);
        vc.addVertex(pose, x0, y1, z0).setColor(tr, tg, tb, ta).setUv(0.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, -1.0f);
        vc.addVertex(pose, x1, y1, z0).setColor(tr, tg, tb, ta).setUv(1.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, -1.0f);
        vc.addVertex(pose, x1, y0, z0).setColor(br, bg, bb, ba).setUv(1.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, -1.0f);

        vc.addVertex(pose, x1, y0, z1).setColor(br, bg, bb, ba).setUv(0.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, 1.0f);
        vc.addVertex(pose, x1, y1, z1).setColor(tr, tg, tb, ta).setUv(0.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, 1.0f);
        vc.addVertex(pose, x0, y1, z1).setColor(tr, tg, tb, ta).setUv(1.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, 1.0f);
        vc.addVertex(pose, x0, y0, z1).setColor(br, bg, bb, ba).setUv(1.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 0.0f, 1.0f);

        vc.addVertex(pose, x0, y0, z1).setColor(br, bg, bb, ba).setUv(0.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, -1.0f, 0.0f, 0.0f);
        vc.addVertex(pose, x0, y1, z1).setColor(tr, tg, tb, ta).setUv(0.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, -1.0f, 0.0f, 0.0f);
        vc.addVertex(pose, x0, y1, z0).setColor(tr, tg, tb, ta).setUv(1.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, -1.0f, 0.0f, 0.0f);
        vc.addVertex(pose, x0, y0, z0).setColor(br, bg, bb, ba).setUv(1.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, -1.0f, 0.0f, 0.0f);

        vc.addVertex(pose, x1, y0, z0).setColor(br, bg, bb, ba).setUv(0.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 1.0f, 0.0f, 0.0f);
        vc.addVertex(pose, x1, y1, z0).setColor(tr, tg, tb, ta).setUv(0.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 1.0f, 0.0f, 0.0f);
        vc.addVertex(pose, x1, y1, z1).setColor(tr, tg, tb, ta).setUv(1.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 1.0f, 0.0f, 0.0f);
        vc.addVertex(pose, x1, y0, z1).setColor(br, bg, bb, ba).setUv(1.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 1.0f, 0.0f, 0.0f);

        vc.addVertex(pose, x0, y0, z0).setColor(br, bg, bb, ba).setUv(0.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, -1.0f, 0.0f);
        vc.addVertex(pose, x1, y0, z0).setColor(br, bg, bb, ba).setUv(1.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, -1.0f, 0.0f);
        vc.addVertex(pose, x1, y0, z1).setColor(br, bg, bb, ba).setUv(1.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, -1.0f, 0.0f);
        vc.addVertex(pose, x0, y0, z1).setColor(br, bg, bb, ba).setUv(0.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, -1.0f, 0.0f);

        vc.addVertex(pose, x0, y1, z1).setColor(cr, cg, cb, ca).setUv(0.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 1.0f, 0.0f);
        vc.addVertex(pose, x1, y1, z1).setColor(cr, cg, cb, ca).setUv(1.0f, 1.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 1.0f, 0.0f);
        vc.addVertex(pose, x1, y1, z0).setColor(cr, cg, cb, ca).setUv(1.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 1.0f, 0.0f);
        vc.addVertex(pose, x0, y1, z0).setColor(cr, cg, cb, ca).setUv(0.0f, 0.0f).setOverlay(overlay).setLight(light).setNormal(pose, 0.0f, 1.0f, 0.0f);
    }

    private static void renderEggPrinterArm(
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
            float buildProgress,
            float retractProgress,
            EggStageVisualMath.SpeciesPalette palette,
            float time
    ) {
        float clampedBuild = Math.max(0.0f, Math.min(1.0f, buildProgress));
        float clampedRetract = Math.max(0.0f, Math.min(1.0f, retractProgress));
        float r = dims.halfWidth();
        float maxH = dims.height();
        float curH = maxH * clampedBuild;
        EggChamberRenderMath.Vec3d shoulder = new EggChamberRenderMath.Vec3d(ax, ay, az);
        EggChamberRenderMath.Vec3d retracted = new EggChamberRenderMath.Vec3d(ax, ay - 0.16, az);
        EggChamberRenderMath.Vec3d printHead = new EggChamberRenderMath.Vec3d(ex, ey + curH + 0.14, ez);
        ArmDockProgress reach = ArmDockProgress.of(1.0f - clampedRetract);
        EggChamberRenderMath.Vec3d tipGoal = EggChamberRenderMath.computeArmTipForDock(retracted, printHead, reach);
        double span = shoulder.distanceTo(printHead);
        double linkLen = Math.max(0.75, span * 0.62);
        EggChamberRenderMath.ArmIKSolution ik = EggChamberRenderMath.solveTwoLinkArmIK(shoulder, tipGoal, linkLen, linkLen, true);

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            int armPrimary = argb(0.95f, TITANIUM_RGB);
            int armJoint = argb(0.95f, SLATE_RGB);
            int printGlow = argb(0.88f, palette.coreRgb());

            float sx0 = (float) shoulder.x();
            float sy0 = (float) shoulder.y();
            float sz0 = (float) shoulder.z();
            float elx = (float) ik.elbow().x();
            float ely = (float) ik.elbow().y();
            float elz = (float) ik.elbow().z();
            float tx = (float) ik.tip().x();
            float ty = (float) ik.tip().y();
            float tz = (float) ik.tip().z();

            BioSpliceMorphLayer.drawBeam(pose, vc, sx0, sy0, sz0, elx, ely, elz, 0.044f, armPrimary);
            BioSpliceMorphLayer.drawBeam(pose, vc, elx, ely, elz, tx, ty, tz, 0.032f, armPrimary);

            float jh = 0.054f;
            BlueprintHologramRenderer.drawBox(pose, vc, elx - jh, ely - jh, elz - jh, elx + jh, ely + jh, elz + jh, armJoint);

            float headR = Math.max(0.042f, Math.min(0.085f, r * 0.45f));
            BlueprintHologramRenderer.drawBox(pose, vc, tx - headR, ty - 0.06f, tz - headR, tx + headR, ty + 0.02f, tz + headR, armJoint);

            if (clampedRetract < 0.05f && clampedBuild < 0.995f) {
                float pulse = 0.72f + 0.24f * (float) Math.sin(time * 0.6f);
                BioSpliceMorphLayer.drawBeam(pose, vc, tx, ty - 0.06f, tz, (float) ex, (float) ey + curH, (float) ez, headR * 0.35f, printGlow);
                BlueprintHologramRenderer.drawBox(
                        pose, vc,
                        (float) ex - r * 1.06f, (float) ey + curH - 0.012f, (float) ez - r * 1.06f,
                        (float) ex + r * 1.06f, (float) ey + curH + 0.018f, (float) ez + r * 1.06f,
                        argb(pulse, palette.coreRgb())
                );
            }
        });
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

    private static void renderRoboticArmEggCuffAndPin(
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
            ArmDockProgress cuffDock,
            float pinExtend,
            float eggFill,
            boolean wireFlowActive,
            int[] mobPalette,
            float time
    ) {
        float eggMidY = (float) (ey + dims.height() * 0.50);
        double dx = ax - ex;
        double dz = az - ez;
        double horizLen = Math.hypot(dx, dz);
        float dirX = horizLen > 1e-4 ? (float) (dx / horizLen) : 1.0f;
        float dirZ = horizLen > 1e-4 ? (float) (dz / horizLen) : 0.0f;
        float cuffHalf = dims.halfWidth() + 0.026f;

        EggChamberRenderMath.Vec3d shoulder = new EggChamberRenderMath.Vec3d(ax, ay, az);
        EggChamberRenderMath.Vec3d retracted = new EggChamberRenderMath.Vec3d(ax, ay - 0.16, az);
        EggChamberRenderMath.Vec3d cuffAnchor = new EggChamberRenderMath.Vec3d(
                ex + dirX * (cuffHalf + 0.035),
                eggMidY,
                ez + dirZ * (cuffHalf + 0.035)
        );
        EggChamberRenderMath.Vec3d tipGoal = EggChamberRenderMath.computeArmTipForDock(retracted, cuffAnchor, cuffDock);
        double span = shoulder.distanceTo(cuffAnchor);
        double linkLen = Math.max(0.75, span * 0.62);
        EggChamberRenderMath.ArmIKSolution ik = EggChamberRenderMath.solveTwoLinkArmIK(shoulder, tipGoal, linkLen, linkLen, true);

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            int armPrimary = argb(0.95f, TITANIUM_RGB);
            int armJoint = argb(0.95f, SLATE_RGB);
            int accentCol = (mobPalette[(int) (time * 0.2f) % mobPalette.length] & 0x00FFFFFF) | 0xEE000000;

            float sx0 = (float) shoulder.x();
            float sy0 = (float) shoulder.y();
            float sz0 = (float) shoulder.z();
            float elx = (float) ik.elbow().x();
            float ely = (float) ik.elbow().y();
            float elz = (float) ik.elbow().z();
            float tx = (float) ik.tip().x();
            float ty = (float) ik.tip().y();
            float tz = (float) ik.tip().z();

            BioSpliceMorphLayer.drawBeam(pose, vc, sx0, sy0, sz0, elx, ely, elz, 0.044f, armPrimary);
            BioSpliceMorphLayer.drawBeam(pose, vc, elx, ely, elz, tx, ty, tz, 0.032f, armPrimary);

            float jh = 0.054f;
            BlueprintHologramRenderer.drawBox(pose, vc, elx - jh, ely - jh, elz - jh, elx + jh, ely + jh, elz + jh, armJoint);

            drawHelicalArmWire(pose, vc, sx0, sy0, sz0, elx, ely, elz, 0.060f, 12, wireFlowActive, mobPalette, time);
            drawHelicalArmWire(pose, vc, elx, ely, elz, tx, ty, tz, 0.048f, 12, wireFlowActive, mobPalette, time + 4.0f);

            float latchP = EggStageVisualMath.clamp01((cuffDock.value() - 0.55f) / 0.45f);
            float openGap = (1.0f - latchP) * 0.09f;
            float cx = EggStageVisualMath.lerp(tx - dirX * (cuffHalf + 0.035f), (float) ex, latchP);
            float cy = EggStageVisualMath.lerp(ty, eggMidY, latchP);
            float cz = EggStageVisualMath.lerp(tz - dirZ * (cuffHalf + 0.035f), (float) ez, latchP);
            float ch = Math.max(0.024f, dims.height() * 0.14f);
            float band = 0.022f;
            float cr = cuffHalf + openGap;
            BlueprintHologramRenderer.drawBox(pose, vc, cx - cr, cy - ch, cz - cr, cx + cr, cy + ch, cz - cr + band, armJoint);
            BlueprintHologramRenderer.drawBox(pose, vc, cx - cr, cy - ch, cz + cr - band, cx + cr, cy + ch, cz + cr, armJoint);
            BlueprintHologramRenderer.drawBox(pose, vc, cx - cr, cy - ch, cz - cr + band, cx - cr + band, cy + ch, cz + cr - band, armJoint);
            BlueprintHologramRenderer.drawBox(pose, vc, cx + cr - band, cy - ch, cz - cr + band, cx + cr, cy + ch, cz + cr - band, armJoint);
            if (latchP > 0.35f) {
                float glowH = ch * 0.45f;
                BlueprintHologramRenderer.drawBox(pose, vc, cx - cr - 0.008f, cy - glowH, cz - cr - 0.008f, cx + cr + 0.008f, cy + glowH, cz - cr + 0.008f, accentCol);
                BlueprintHologramRenderer.drawBox(pose, vc, cx - cr - 0.008f, cy - glowH, cz + cr - 0.008f, cx + cr + 0.008f, cy + glowH, cz + cr + 0.008f, accentCol);
            }

            if (pinExtend > 0.01f && latchP > 0.5f) {
                float pinR = dims.microPinRadius();
                float cosA = 0.788f;
                float sinA = 0.616f;
                float entryX = (float) ex + dirX * (dims.halfWidth() * 0.72f);
                float entryY = (float) ey + dims.height() * 0.72f;
                float entryZ = (float) ez + dirZ * (dims.halfWidth() * 0.72f);
                float baseDist = 0.16f;
                float collarX = entryX + dirX * (baseDist * cosA);
                float collarY = entryY + baseDist * sinA;
                float collarZ = entryZ + dirZ * (baseDist * cosA);
                float tipX = EggStageVisualMath.lerp(collarX, entryX - dirX * 0.02f * cosA, pinExtend);
                float tipY = EggStageVisualMath.lerp(collarY, entryY - 0.02f * sinA, pinExtend);
                float tipZ = EggStageVisualMath.lerp(collarZ, entryZ - dirZ * 0.02f * cosA, pinExtend);

                BioSpliceMorphLayer.drawBeam(pose, vc, tx, ty, tz, collarX, collarY, collarZ, 0.016f, 0x99CBD5E1);
                float nh = Math.max(0.020f, pinR * 1.7f);
                BlueprintHologramRenderer.drawBox(pose, vc, collarX - nh, collarY - nh, collarZ - nh, collarX + nh, collarY + nh, collarZ + nh, armJoint);
                BioSpliceMorphLayer.drawBeam(pose, vc, collarX, collarY, collarZ, tipX, tipY, tipZ, pinR, 0xFFE2E8F0);
                if (wireFlowActive && pinExtend > 0.75f && eggFill > 0.01f) {
                    BioSpliceMorphLayer.drawBeam(pose, vc, collarX, collarY, collarZ, tipX, tipY, tipZ, pinR * 1.45f, accentCol);
                }
            }
        });
        poseStack.popPose();
    }

    private static void drawHelicalArmWire(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float radius,
            int steps,
            boolean flowActive,
            int[] mobPalette,
            float time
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
        vx /= vLen;
        vy /= vLen;
        vz /= vLen;
        float wx = vy * uz - vz * uy;
        float wy = vz * ux - vx * uz;
        float wz = vx * uy - vy * ux;

        float pulseHead = (time * 0.06f) % 1.0f;
        float px = x0 + vx * radius;
        float py = y0 + vy * radius;
        float pz = z0 + vz * radius;
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            float angle = t * (float) (Math.PI * 5.0);
            float ca = (float) Math.cos(angle) * radius;
            float sa = (float) Math.sin(angle) * radius;
            float cx = x0 + dx * t + vx * ca + wx * sa;
            float cy = y0 + dy * t + vy * ca + wy * sa;
            float cz = z0 + dz * t + vz * ca + wz * sa;
            BioSpliceMorphLayer.drawBeam(pose, vc, px, py, pz, cx, cy, cz, 0.011f, 0x99CBD5E1);
            if (flowActive) {
                float d0 = Math.abs(t - pulseHead);
                float d1 = Math.abs(t - ((pulseHead + 0.5f) % 1.0f));
                if (d0 < 0.16f || d1 < 0.16f) {
                    int pCol = (mobPalette[(i + (int) (time * 0.2f)) % mobPalette.length] & 0x00FFFFFF) | 0xF0000000;
                    BioSpliceMorphLayer.drawBeam(pose, vc, px, py, pz, cx, cy, cz, 0.019f, pCol);
                }
            }
            px = cx;
            py = cy;
            pz = cz;
        }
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
            String speciesId,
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
        boolean isTurtle = speciesId.contains("turtle");
        poseStack.pushPose();
        poseStack.translate(ex - cam.x, ey - cam.y, ez - cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawHollowRing(pose, vc, r + 0.045f, 0.004f, 0.028f, 0.028f, argb(0.84f, SLATE_RGB));
            int shellCol = isTurtle ? 0xF2E3E5D4 : argb(0.90f, palette.shellRgb());
            int capCol = isTurtle ? 0xF2D8DBC6 : argb(0.90f, palette.shellRgb());
            float y1 = Math.min(curH, maxH * 0.72f);
            if (y1 > 0.006f) {
                BlueprintHologramRenderer.drawBox(pose, vc, -r, 0.006f, -r, r, y1, r, shellCol);
            }
            if (curH > y1 + 0.006f) {
                float topR = r * 0.68f;
                BlueprintHologramRenderer.drawBox(pose, vc, -topR, y1, -topR, topR, curH, topR, capCol);
            }
            if (isTurtle) {
                int tealDark = 0xF53B9679;
                int tealMid = 0xF554B395;
                int tealLight = 0xF57CCBB0;
                float eps = 0.004f;
                float px = r / 3.0f;
                float[][] speckles = {
                        {-px * 1.4f, maxH * 0.24f, r + eps, px * 0.9f, maxH * 0.14f, 0},
                        {px * 0.9f, maxH * 0.48f, r + eps, px * 0.85f, maxH * 0.15f, 1},
                        {-px * 0.2f, maxH * 0.60f, r + eps, px * 0.7f, maxH * 0.10f, 2},
                        {px * 1.2f, maxH * 0.28f, -r - eps, px * 0.9f, maxH * 0.14f, 1},
                        {-px * 1.1f, maxH * 0.52f, -r - eps, px * 0.85f, maxH * 0.14f, 0},
                        {r + eps, maxH * 0.26f, px * 0.9f, px * 0.85f, maxH * 0.14f, 0},
                        {r + eps, maxH * 0.50f, -px * 1.1f, px * 0.9f, maxH * 0.15f, 2},
                        {-r - eps, maxH * 0.30f, -px * 0.8f, px * 0.9f, maxH * 0.14f, 1},
                        {-r - eps, maxH * 0.54f, px * 1.0f, px * 0.8f, maxH * 0.13f, 0}
                };
                for (int i = 0; i < speckles.length; i++) {
                    float[] sp = speckles[i];
                    float sy0 = sp[1];
                    float sy1 = Math.min(curH, sy0 + sp[4]);
                    if (sy1 <= sy0 + 0.004f) {
                        continue;
                    }
                    int sc = sp[5] == 0 ? tealDark : (sp[5] == 1 ? tealMid : tealLight);
                    if (i < 5) {
                        float z0 = sp[2] > 0 ? r - 0.002f : -r - eps;
                        float z1 = sp[2] > 0 ? r + eps : -r + 0.002f;
                        BlueprintHologramRenderer.drawBox(pose, vc, sp[0] - sp[3] * 0.5f, sy0, z0, sp[0] + sp[3] * 0.5f, sy1, z1, sc);
                    } else {
                        float x0 = sp[0] > 0 ? r - 0.002f : -r - eps;
                        float x1 = sp[0] > 0 ? r + eps : -r + 0.002f;
                        BlueprintHologramRenderer.drawBox(pose, vc, x0, sy0, sp[2] - sp[3] * 0.5f, x1, sy1, sp[2] + sp[3] * 0.5f, sc);
                    }
                }
            }
            if (clamped < 0.99f) {
                float pulseAlpha = 0.70f + 0.22f * (float) Math.sin(time * 0.45f);
                drawHollowRing(pose, vc, r + 0.035f, curH, curH + 0.025f, 0.022f, argb(pulseAlpha, palette.coreRgb()));
            }
            if (fillLevel > 0.01f) {
                float glowH = 0.02f + Math.max(0.02f, maxH - 0.05f) * fillLevel;
                float ir = r * 0.62f;
                int fillCol = (mobPalette[(int) (time * 0.15f) % mobPalette.length] & 0x00FFFFFF) | 0x99000000;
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
