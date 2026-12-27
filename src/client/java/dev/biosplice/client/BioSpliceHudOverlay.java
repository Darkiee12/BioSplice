package dev.biosplice.client;

import dev.biosplice.block.BioFluidPumpBlockEntity;
import dev.biosplice.block.BioFusionControllerBlockEntity;
import dev.biosplice.block.BioIntakePortBlockEntity;
import dev.biosplice.block.CryoFreezerBlockEntity;
import dev.biosplice.block.DnaAnalyzerBlockEntity;
import dev.biosplice.block.DnaSplicerBlockEntity;
import dev.biosplice.block.LabCameraMath;
import dev.biosplice.block.LabMonitorBlockEntity;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.block.VialPurifierBlockEntity;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.morph.EggStageVisualMath;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.TransformProgressEngine;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class BioSpliceHudOverlay implements HudElement {
    private static void renderEyeVisionOverlay(GuiGraphicsExtractor g, Minecraft mc, int w, int h) {
        BioSpliceConfig.VisionShaderMode mode = BioSpliceConfig.get().visionShaderMode;
        if (mode != BioSpliceConfig.VisionShaderMode.HUD_OVERLAY_ONLY || mc.player == null || mc.level == null) {
            return;
        }
        dev.biosplice.domain.trait.PlayerTraitProfile profile = dev.biosplice.trait.TraitAttachments.get(mc.player);
        long t = mc.level.getGameTime();
        if (profile.hasTrait(dev.biosplice.domain.trait.BuiltInTraits.CREEPER_VISION)) {
            g.fill(0, 0, w, h, 0x2416A34A);
            for (int y = 0; y < h; y += 4) {
                g.fill(0, y, w, y + 1, 0x14052E16);
            }
            drawVignette(g, w, h, 14, 0x4415803D);
        } else if (profile.hasTrait(dev.biosplice.domain.trait.BuiltInTraits.SPIDER_VISION)) {
            g.fill(0, 0, w, h, 0x22991B1B);
            drawVignette(g, w, h, 22, 0x557F1D1D);
            g.fill(w / 2 - 1, 0, w / 2 + 1, h, 0x16450A0A);
        } else if (profile.hasTrait(dev.biosplice.domain.trait.BuiltInTraits.ENDER_VISION)) {
            g.fill(0, 0, w, h, 0x247E22CE);
            drawVignette(g, w, h, 18, 0x4C3B0764);
        } else if (profile.hasTrait(dev.biosplice.domain.trait.BuiltInTraits.WARDEN_VISION)) {
            double pulse = 0.5 + 0.5 * Math.sin(t * 0.14);
            int edgeA = (int) (0x44 + pulse * 0x28);
            g.fill(0, 0, w, h, 0x28082F49);
            drawVignette(g, w, h, 26, (edgeA << 24) | 0x0E7490);
        }
    }

    private static void drawVignette(GuiGraphicsExtractor g, int w, int h, int band, int argb) {
        g.fill(0, 0, w, band, argb);
        g.fill(0, h - band, w, h, argb);
        g.fill(0, band, band, h - band, argb);
        g.fill(w - band, band, w, h - band, argb);
    }

    private static void renderEggStageOverlay(
            GuiGraphicsExtractor g,
            Font font,
            Minecraft mc,
            ClientEggState.EggView.Active active,
            float partialTicks,
            int w,
            int h
    ) {
        EggStageVisualMath.SpeciesPalette palette = EggStageVisualMath.paletteFor(active.speciesId());
        if (!(active.chamberState() instanceof dev.biosplice.domain.eggchamber.TransformationState.Idle)) {
            float overall = ClientEggState.chamberOverallProgress(partialTicks);
            String stageLabel = ClientEggState.chamberStageLabel();
            renderStandardTransformBar(g, font, w, h, overall, stageLabel);
            return;
        }
        float progress = active.phaseProgress(partialTicks);
        float impulse = ClientEggState.exertionImpulse(partialTicks);
        float heatFlash = ClientEggState.overheatFlash();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        switch (active.phase()) {
            case SEALING -> {
                int band = Math.max(4, Math.round(12 * progress));
                drawVignette(g, w, h, band, (Math.round(45 * progress) << 24) | (palette.fluidRgb() & 0x00FFFFFF));
                int scanY = (int) (h * progress);
                g.fill(0, scanY, w, scanY + 2, 0x8822D3EE);
                renderStandardTransformBar(g, font, w, h, progress * 0.25f, "Sealing");
            }
            case LIQUEFYING -> {
                int fluidTop = (int) (h * (1.0f - progress * 0.65f));
                int fluidAlpha = Math.round(28 + progress * 44);
                g.fill(0, fluidTop, w, h, (fluidAlpha << 24) | (palette.fluidRgb() & 0x00FFFFFF));
                drawVignette(g, w, h, 14, (Math.round(55 + progress * 35) << 24) | (palette.fluidRgb() & 0x00FFFFFF));
                renderStandardTransformBar(g, font, w, h, 0.25f + progress * 0.50f, "Liquefying");
            }
            case MATERIALIZING -> {
                int band = Math.round(14 + progress * 10);
                int alpha = Math.round((80 - progress * 30));
                drawVignette(g, w, h, band, (alpha << 24) | (palette.shellRgb() & 0x00FFFFFF));
                if (progress > 0.72f) {
                    float flash = 1.0f - (progress - 0.72f) / 0.28f;
                    g.fill(0, 0, w, h, (Math.round(flash * 60) << 24) | (palette.coreRgb() & 0x00FFFFFF));
                }
                renderStandardTransformBar(g, font, w, h, 0.75f + progress * 0.25f, "Materializing");
            }
            case INCUBATING -> {
                if (firstPerson) {
                    int edgeRgb = active.overheated() ? 0xEF4444 : palette.shellRgb();
                    int edgeAlpha = Math.min(115, Math.round(30 + active.crackStage() * 10 + impulse * 42 + heatFlash * 45));
                    int band = 10 + Math.round(impulse * 6);
                    drawVignette(g, w, h, band, (edgeAlpha << 24) | (edgeRgb & 0x00FFFFFF));
                } else if (heatFlash > 0.05f) {
                    drawVignette(g, w, h, 8, (Math.round(heatFlash * 65) << 24) | 0xEF4444);
                }

                int barW = 112;
                int barX = (w - barW) / 2;
                int barY = h - 48;
                g.fill(barX - 4, barY - 4, barX + barW + 4, barY + 12, 0x880B1220);

                g.fill(barX, barY, barX + barW, barY + 4, 0xFF1E293B);
                int crackFill = Math.round(barW * (active.crackPercent() / 100.0f));
                if (crackFill > 0) {
                    int fillColor = 0xFF000000 | (palette.shellRgb() & 0x00FFFFFF);
                    g.fill(barX, barY, barX + crackFill, barY + 4, fillColor);
                }
                g.fill(barX + barW / 3, barY, barX + barW / 3 + 1, barY + 4, 0xAA0B1220);
                g.fill(barX + (barW * 2) / 3, barY, barX + (barW * 2) / 3 + 1, barY + 4, 0xAA0B1220);

                g.fill(barX, barY + 6, barX + barW, barY + 8, 0xFF1E293B);
                int strainFill = Math.round(barW * (active.strainPercent() / 100.0f));
                if (strainFill > 0) {
                    int strainCol = active.overheated()
                            ? 0xFFEF4444
                            : (active.strainPercent() >= 70 ? 0xFFF97316 : 0xFFF59E0B);
                    g.fill(barX, barY + 6, barX + strainFill, barY + 8, strainCol);
                }

                if (active.crackPercent() == 0 && !active.overheated()) {
                    g.centeredText(font, "WASD / Click", w / 2, barY - 14, 0x99CBD5E1);
                }
            }
            case ITEMIZED -> {
                drawVignette(g, w, h, 10, 0x44F59E0B);
                g.centeredText(font, "Carried", w / 2, h - 54, 0xCCFDE68A);
            }
            case HATCHING -> {
                float peak = progress < 0.75f ? progress / 0.75f : 1.0f - (progress - 0.75f) / 0.25f;
                int flashAlpha = Math.min(185, Math.round(peak * 175));
                g.fill(0, 0, w, h, (flashAlpha << 24) | (palette.coreRgb() & 0x00FFFFFF));
            }
        }
    }

    private static void renderStandardTransformBar(
            GuiGraphicsExtractor graphics,
            Font font,
            int w,
            int h,
            float overall,
            String stageLabel
    ) {
        float clamped = EggStageVisualMath.clamp01(overall);
        int barW = 200;
        int barX = (w - barW) / 2;
        int barY = h - 54;
        int pct = Math.min(100, Math.round(clamped * 100.0f));
        graphics.fill(barX - 6, barY - 14, barX + barW + 6, barY + 12, 0xAA0F172A);
        graphics.fill(barX, barY, barX + barW, barY + 6, 0xFF1E293B);
        graphics.fill(barX, barY, barX + (int) (barW * clamped), barY + 6, 0xFF22D3EE);
        String label = BioSpliceConfig.get().showStageLabelInHud && !stageLabel.isEmpty()
                ? String.format(Locale.ROOT, "%s  %d%%", stageLabel, pct)
                : String.format(Locale.ROOT, "%d%%", pct);
        graphics.centeredText(font, label, w / 2, barY - 11, 0xFFE0F2FE);
    }
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer) || !(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel) || mc.gui.screen() instanceof Object) {
            return;
        }
        Font font = mc.font;
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();

        if (ClientCctvController.isActive()) {
            renderCctvOverlay(graphics, font, mc, w, h);
            return;
        }

        if (BlueprintHologramRenderer.isActive()) {
            renderHologramStatus(graphics, font, mc, h);
        }

        if (mc.mouseHandler.isMouseGrabbed()) {
            renderBioSwabReticle(graphics, font, mc, w, h);
            renderDiegeticScanner(graphics, font, mc, w, h);
        }

        if (ClientMorphState.isBloodExtractorLocked()) {
            renderBloodExtractorBanner(graphics, font, w, h);
        }

        renderEyeVisionOverlay(graphics, mc, w, h);

        if (ClientEggState.view() instanceof ClientEggState.EggView.Active eggActive) {
            renderEggStageOverlay(graphics, font, mc, eggActive, deltaTracker.getGameTimeDeltaPartialTick(false), w, h);
            return;
        }

        MorphPhase phase = ClientMorphState.phase();
        if (phase == MorphPhase.IDLE) {
            return;
        }
        int ticks = ClientMorphState.elapsedTicks();

        if (phase == MorphPhase.MORPHED) {
            dev.biosplice.morph.AcclimationState acc = ClientMorphState.acclimationState();
            BioSpliceConfig accCfg = BioSpliceConfig.get();
            boolean accEnabled = acc.isActive() && accCfg.enableAcclimationEffect && accCfg.preset != BioSpliceConfig.Preset.COMFORT;
            if (acc.isActive() && accCfg.enableAcclimationEffect) {
                float pt = deltaTracker.getGameTimeDeltaPartialTick(false);
                float blinkAlpha = acc.blinkOverlayAlpha(pt, accEnabled);
                if (blinkAlpha > 0.01f) {
                    int lidH = Math.max(4, Math.round((h * 0.36f) * blinkAlpha));
                    int lidA = Math.min(220, Math.round(blinkAlpha * 240.0f));
                    int lidCol = (lidA << 24) | 0x050810;
                    graphics.fill(0, 0, w, lidH, lidCol);
                    graphics.fill(0, h - lidH, w, h, lidCol);
                }
                float frac = acc.hudFadeFraction();
                int baseRgb = switch (acc.mobPath()) {
                    case "cat", "wolf", "bat" -> 0xF59E0B;
                    case "dolphin", "frog", "allay" -> 0x22D3EE;
                    case "enderman" -> 0xC084FC;
                    default -> 0x4ADE80;
                };
                int edgeAlpha = Math.min(80, (int) (frac * 80.0f));
                int edgeCol = (edgeAlpha << 24) | baseRgb;
                graphics.fill(0, 0, w, 6, edgeCol);
                graphics.fill(0, h - 6, w, h, edgeCol);
                graphics.fill(0, 6, 6, h - 6, edgeCol);
                graphics.fill(w - 6, 6, w, h - 6, edgeCol);
                int textAlpha = Math.max(40, Math.min(255, (int) (frac * 255.0f)));
                String label = "Sensory Calibration Complete — " + acc.targetName() + " Motor Control Online";
                graphics.centeredText(font, label, w / 2, 26, (textAlpha << 24) | 0xE0F2FE);
            }
            return;
        }

        if (phase == MorphPhase.FAILED) {
            graphics.fill(0, 0, w, h, 0x88CC1122);
            graphics.centeredText(font, "Critical DNA Rejection — Containment Failure", w / 2, h / 2 - 8, 0xFFFFEEEE);
            return;
        }

        TransformStage stage = ClientMorphState.stage();
        float overall = ClientMorphState.overallProgress();

        if (phase == MorphPhase.LOCKING) {
            float p = Math.min(1.0f, ticks / TransformProgressEngine.LOCK_BASE_TICKS);
            int fluidTop = (int) (h * (1.0f - p * 0.45f));
            graphics.fill(0, fluidTop, w, h, 0x260891B2);
            int scanY = (int) ((h - 6) * Math.abs(Math.sin(ticks * 0.08)));
            graphics.fill(0, scanY, w, scanY + 3, 0xAA22D3EE);
            String step = p < 0.25f ? "Airlock Sealed — Engaging Restraint Arms"
                    : (p < 0.55f ? "Engaging Stasis Respirator Helmet" : "Pressurizing Bio-Fluid Conduits");
            graphics.centeredText(font, step, w / 2, 24, 0xFFE0F2FE);
        } else if (phase == MorphPhase.INJECTING) {
            float p = ClientMorphState.scaleProgress();
            int alpha = (int) (0x24 + p * 0x22);
            graphics.fill(0, 0, w, h, (alpha << 24) | 0x0E7490);
            int border = 12;
            graphics.fill(0, 0, w, border, 0x5522D3EE);
            graphics.fill(0, h - border, w, h, 0x5522D3EE);
        } else if (phase == MorphPhase.PARTIAL_MORPH) {
            float p = ClientMorphState.dissolveProgress();
            int accent = resolveAccent() & 0x00FFFFFF;
            double pulse = 0.5 + 0.5 * Math.sin(ticks * (0.25 + p * 0.45));
            int alpha = (int) ((0x1A + p * 0x2E) * (0.65 + 0.35 * pulse));
            graphics.fill(0, 0, w, h, (alpha << 24) | accent);
            for (int y = (ticks * 3) % 16; y < h; y += 16) {
                graphics.fill(0, y, w, y + 1, 0x22FFFFFF);
            }
            BioSpliceConfig cfg = BioSpliceConfig.get();
            dev.biosplice.morph.CraniumVisionCue visionCue = dev.biosplice.morph.CraniumVisionCue.evaluateSensory(
                    phase,
                    stage,
                    ClientMorphState.headProgress(),
                    ClientMorphState.targetTopology().headCoupling(),
                    ClientMorphState.mobPath(),
                    ClientMorphState.mobId(),
                    accent,
                    cfg.enableVisionTransitions,
                    cfg.preset == BioSpliceConfig.Preset.COMFORT
            );
            renderCraniumVisionOverlay(graphics, visionCue, w, h, ticks);
            renderVisionRemapOverlay(graphics, ClientMorphState.currentVisionRemap(mc), w, h, ticks);
        } else if (phase == MorphPhase.NEURAL_LOCK) {
            float p = Math.min(1.0f, Math.max(0.0f, (overall - 0.90f) / 0.045f));
            int flashAlpha = (int) ((1.0f - p) * 0x50);
            graphics.fill(0, 0, w, h, (flashAlpha << 24) | 0xE0F2FE);
            renderNeuralSkillSwap(graphics, font, h, Math.round(p * 36.0f), 36, 1.0f);
        } else if (phase == MorphPhase.STABILIZING) {
            float p = ClientMorphState.stabilizeProgress();
            int steamAlpha = (int) ((1.0f - p) * 0x45);
            graphics.fill(0, 0, w, h, (steamAlpha << 24) | 0xF8FAFC);
            renderNeuralSkillSwap(graphics, font, h, 36, 36, 1.0f - p);
        }

        String stageLabel = stage.displayLabel();
        if (stage == TransformStage.HEAD && dev.biosplice.morph.MorphProportionMath.isFusedBodySpecies(ClientMorphState.mobPath())) {
            stageLabel = "Fusing Cranium";
        } else if (stage == TransformStage.SCALE) {
            String subjectLabel = ClientMorphState.subjectName() instanceof dev.biosplice.type.SubjectName.Custom(String customName)
                    ? customName
                    : (mc.player instanceof net.minecraft.client.player.LocalPlayer lp ? lp.getName().getString() : "Subject");
            float targetScaleRatio = 1.0f;
            if (!ClientMorphState.mobId().isEmpty()) {
                net.minecraft.resources.Identifier targetId = net.minecraft.resources.Identifier.tryParse(ClientMorphState.mobId());
                if (targetId instanceof Identifier) {
                    float rel = dev.biosplice.compat.MobCompatRegistry.resolveTargetScale(targetId);
                    targetScaleRatio = rel * (ClientMorphState.targetBaby() ? 0.58f : 1.0f);
                    var props = ClientMobModelMorpher.getProportions(
                            ClientMorphState.mobId(), ClientMorphState.targetBaby(), ClientMorphState.targetVariant()
                    );
                    if (props.valid() && !ClientMorphState.targetTopology().isProceduralCube()) {
                        targetScaleRatio *= props.visualHitboxRatio();
                    }
                }
            }
            stageLabel = stage.formatDisplayLabel(subjectLabel, targetScaleRatio);
        }
        renderStandardTransformBar(graphics, font, w, h, overall, stageLabel);
    }

    private static void renderVisionRemapOverlay(
            GuiGraphicsExtractor graphics,
            dev.biosplice.morph.VisionRemapSequence.VisionPhase visionPhase,
            int w,
            int h,
            int ticks
    ) {
        switch (visionPhase) {
            case dev.biosplice.morph.VisionRemapSequence.VisionPhase.Inactive _,
                 dev.biosplice.morph.VisionRemapSequence.VisionPhase.TargetVisionActive _ -> {
            }
            case dev.biosplice.morph.VisionRemapSequence.VisionPhase.ClosingEyes(
                    float eyelidClosure,
                    float darkness,
                    float blurIntensity,
                    int blinkIndex
            ) -> {
                renderBlurAndDarknessVeil(graphics, w, h, 0x050810, darkness, blurIntensity, ticks);
                renderFeatheredEyelids(graphics, w, h, 0x03050A, eyelidClosure, blurIntensity);
            }
            case dev.biosplice.morph.VisionRemapSequence.VisionPhase.NoVision(_, float neuralPulse) -> {
                graphics.fill(0, 0, w, h, 0xFF020408);
                int pulseAlpha = Math.max(0, Math.min(20, Math.round(neuralPulse * 18.0f)));
                if (pulseAlpha > 0) {
                    int rim = Math.max(6, h / 14);
                    int pulseCol = (pulseAlpha << 24) | 0x0E7490;
                    graphics.fill(0, 0, w, rim, pulseCol);
                    graphics.fill(0, h - rim, w, h, pulseCol);
                }
            }
            case dev.biosplice.morph.VisionRemapSequence.VisionPhase.ReopeningTargetVision(
                    float eyelidClosure,
                    float darkness,
                    float blurIntensity,
                    int blinkIndex,
                    dev.biosplice.morph.VisionRemapSequence.TargetTint targetTint
            ) -> {
                renderBlurAndDarknessVeil(graphics, w, h, targetTint.rgb(), darkness, blurIntensity, ticks);
                renderFeatheredEyelids(graphics, w, h, targetTint.rgb(), eyelidClosure, blurIntensity);
            }
        }
    }

    private static void renderBlurAndDarknessVeil(
            GuiGraphicsExtractor graphics,
            int w,
            int h,
            int tintRgb,
            float darkness,
            float blurIntensity,
            int ticks
    ) {
        int darkAlpha = Math.max(0, Math.min(238, Math.round(darkness * 224.0f)));
        if (darkAlpha > 2) {
            graphics.fill(0, 0, w, h, (darkAlpha << 24) | (tintRgb & 0x00FFFFFF));
        }
        if (blurIntensity <= 0.02f) {
            return;
        }
        int hazeAlpha = Math.max(0, Math.min(96, Math.round(blurIntensity * 72.0f)));
        int hazeCol = (hazeAlpha << 24) | (tintRgb & 0x00FFFFFF);
        int ringSteps = 5;
        int maxBandX = Math.max(12, Math.round(w * 0.24f * blurIntensity));
        int maxBandY = Math.max(10, Math.round(h * 0.22f * blurIntensity));
        for (int i = 0; i < ringSteps; i++) {
            float frac = 1.0f - (i / (float) ringSteps);
            int a = Math.max(4, Math.round(hazeAlpha * frac * 0.55f));
            int col = (a << 24) | (tintRgb & 0x00FFFFFF);
            int bx = Math.max(2, Math.round(maxBandX * frac));
            int by = Math.max(2, Math.round(maxBandY * frac));
            graphics.fill(0, 0, w, by, col);
            graphics.fill(0, h - by, w, h, col);
            graphics.fill(0, by, bx, h - by, col);
            graphics.fill(w - bx, by, w, h - by, col);
        }
        int shimmerAlpha = Math.max(0, Math.min(34, Math.round(blurIntensity * 28.0f)));
        if (shimmerAlpha > 2) {
            int drift = (ticks * 2) % 10;
            int shimmerCol = (shimmerAlpha << 24) | (tintRgb & 0x00FFFFFF);
            for (int y = drift; y < h; y += 10) {
                graphics.fill(0, y, w, y + 3, shimmerCol);
            }
            graphics.fill(0, 0, w, h, hazeCol & 0x33FFFFFF | (Math.min(36, hazeAlpha / 2) << 24) | (tintRgb & 0x00FFFFFF));
        }
    }

    private static void renderFeatheredEyelids(
            GuiGraphicsExtractor graphics,
            int w,
            int h,
            int lidRgb,
            float eyelidClosure,
            float blurIntensity
    ) {
        if (eyelidClosure <= 0.01f) {
            return;
        }
        int halfH = (h + 1) / 2;
        int solidLid = Math.min(halfH, Math.round(halfH * eyelidClosure * 0.94f));
        int solidAlpha = Math.min(255, Math.max(180, Math.round(205.0f + 50.0f * eyelidClosure)));
        int solidCol = (solidAlpha << 24) | (lidRgb & 0x00FFFFFF);
        if (solidLid > 0) {
            graphics.fill(0, 0, w, solidLid, solidCol);
            graphics.fill(0, h - solidLid, w, h, solidCol);
        }
        int featherDepth = Math.max(6, Math.round((14.0f + 26.0f * blurIntensity) * Math.min(1.0f, eyelidClosure * 1.4f)));
        int steps = 8;
        int stepH = Math.max(1, featherDepth / steps);
        for (int i = 0; i < steps; i++) {
            float t = 1.0f - ((i + 1) / (float) (steps + 1));
            int a = Math.max(6, Math.round(solidAlpha * t * t));
            int col = (a << 24) | (lidRgb & 0x00FFFFFF);
            int topY = solidLid + i * stepH;
            int botY = h - solidLid - (i + 1) * stepH;
            if (topY < halfH) {
                graphics.fill(0, topY, w, Math.min(halfH, topY + stepH), col);
            }
            if (botY + stepH > halfH) {
                graphics.fill(0, Math.max(halfH, botY), w, botY + stepH, col);
            }
        }
    }

    private static void renderCraniumVisionOverlay(
            GuiGraphicsExtractor graphics,
            dev.biosplice.morph.CraniumVisionCue visionCue,
            int w,
            int h,
            int ticks
    ) {
        switch (visionCue) {
            case dev.biosplice.morph.CraniumVisionCue.None() -> {
            }
            case dev.biosplice.morph.CraniumVisionCue.EdgeVignette(int rgb, float vigAlpha, int thickness, float scanAlpha) -> {
                drawEdgeVignetteBands(graphics, w, h, rgb, 0xE0F2FE, vigAlpha, thickness, scanAlpha, ticks);
            }
            case dev.biosplice.morph.CraniumVisionCue.SensoryVignette(
                    dev.biosplice.morph.CraniumVisionCue.SensoryProfile profile,
                    int primaryRgb,
                    int secondaryRgb,
                    float vigAlpha,
                    int thickness,
                    float scanAlpha,
                    float sensoryBlend
            ) -> {
                drawEdgeVignetteBands(graphics, w, h, primaryRgb, secondaryRgb, vigAlpha, thickness, scanAlpha, ticks);
                if (sensoryBlend <= 0.02f) {
                    return;
                }
                int sa = Math.min(180, Math.max(12, Math.round(sensoryBlend * 150.0f)));
                switch (profile) {
                    case COMPOUND_HEX -> {
                        int cellSize = 18;
                        int borderDepth = Math.max(thickness + 16, Math.round(sensoryBlend * 54.0f));
                        int hexCol = (sa << 24) | secondaryRgb;
                        int row = 0;
                        for (int y = 0; y < h; y += cellSize) {
                            int xOffset = (row & 1) * (cellSize / 2);
                            for (int x = -xOffset; x < w; x += cellSize) {
                                boolean nearEdge = x < borderDepth || x > w - borderDepth - cellSize
                                        || y < borderDepth || y > h - borderDepth - cellSize;
                                if (nearEdge) {
                                    graphics.outline(x + 2, y + 2, cellSize - 4, cellSize - 4, hexCol);
                                }
                            }
                            row++;
                        }
                    }
                    case THERMAL_AMBER -> {
                        int washAlpha = Math.min(54, Math.round(sensoryBlend * 48.0f));
                        graphics.fill(0, 0, w, h, (washAlpha << 24) | primaryRgb);
                        int shimmerCol = ((sa / 2) << 24) | secondaryRgb;
                        for (int y = h - ((ticks * 3) % 14); y >= 0; y -= 14) {
                            graphics.fill(0, y, w, y + 1, shimmerCol);
                        }
                    }
                    case AQUATIC_CLARITY -> {
                        int washAlpha = Math.min(44, Math.round(sensoryBlend * 38.0f));
                        graphics.fill(0, 0, w, h, (washAlpha << 24) | primaryRgb);
                        int causticCol = ((sa / 2) << 24) | secondaryRgb;
                        for (int i = 0; i < 6; i++) {
                            int cy = (int) ((h * (0.12f + i * 0.15f)) + Math.sin(ticks * 0.12 + i * 1.4) * 8.0);
                            graphics.fill(0, cy, w, cy + 2, causticCol);
                        }
                    }
                    case NOCTURNAL_LOWLIGHT -> {
                        int liftAlpha = Math.min(34, Math.round(sensoryBlend * 30.0f));
                        graphics.fill(0, 0, w, h, (liftAlpha << 24) | 0xD8F3DC);
                        int bracketCol = (sa << 24) | secondaryRgb;
                        int bLen = 22;
                        int pad = thickness + 6;
                        graphics.fill(pad, pad, pad + bLen, pad + 2, bracketCol);
                        graphics.fill(pad, pad, pad + 2, pad + bLen, bracketCol);
                        graphics.fill(w - pad - bLen, pad, w - pad, pad + 2, bracketCol);
                        graphics.fill(w - pad - 2, pad, w - pad, pad + bLen, bracketCol);
                        graphics.fill(pad, h - pad - 2, pad + bLen, h - pad, bracketCol);
                        graphics.fill(pad, h - pad - bLen, pad + 2, h - pad, bracketCol);
                        graphics.fill(w - pad - bLen, h - pad - 2, w - pad, h - pad, bracketCol);
                        graphics.fill(w - pad - 2, h - pad - bLen, w - pad, h - pad, bracketCol);
                    }
                    case DEFAULT -> {
                    }
                }
            }
        }
    }

    private static void drawEdgeVignetteBands(
            GuiGraphicsExtractor graphics,
            int w,
            int h,
            int rgb,
            int scanRgb,
            float vigAlpha,
            int thickness,
            float scanAlpha,
            int ticks
    ) {
        int a = Math.min(255, Math.max(0, Math.round(vigAlpha * 255.0f)));
        int col = (a << 24) | rgb;
        graphics.fill(0, 0, w, thickness, col);
        graphics.fill(0, h - thickness, w, h, col);
        graphics.fill(0, thickness, thickness, h - thickness, col);
        graphics.fill(w - thickness, thickness, w, h - thickness, col);
        int inner = Math.max(2, thickness / 2);
        int innerCol = ((a / 2) << 24) | rgb;
        graphics.fill(thickness, thickness, w - thickness, thickness + inner, innerCol);
        graphics.fill(thickness, h - thickness - inner, w - thickness, h - thickness, innerCol);
        int sa = Math.min(255, Math.max(0, Math.round(scanAlpha * 255.0f)));
        if (sa > 0) {
            int scanCol = (sa << 24) | scanRgb;
            for (int y = (ticks * 2) % 10; y < h; y += 10) {
                graphics.fill(0, y, thickness, y + 1, scanCol);
                graphics.fill(w - thickness, y, w, y + 1, scanCol);
            }
        }
    }

    private static void renderHologramStatus(GuiGraphicsExtractor g, Font font, Minecraft mc, int screenH) {
        boolean holdingBook = mc.player instanceof net.minecraft.client.player.LocalPlayer lp && BlueprintHologramRenderer.isHoldingManual(lp);
        String facing = BlueprintHologramRenderer.activeFacing().getName().toUpperCase(Locale.ROOT);
        String line1 = "Manual Tool: " + BlueprintHologramRenderer.activeTitle() + " [" + facing + "]";
        String line2 = BlueprintHologramRenderer.isPlaced()
                ? "Progress: " + BlueprintHologramRenderer.placedCount() + "/" + BlueprintHologramRenderer.totalCount()
                        + "  |  " + BlueprintHologramRenderer.activeLayerLabel()
                : "Armed — Right-Click a block to place hologram";
        if (holdingBook) {
            String line3 = "R-Click Block: Place/Move  |  L-Click: Rotate  |  Shift+R-Click: Size";
            String line4 = "Alt+Scroll: Nudge  |  Ctrl+Scroll: Layer  |  Shift+L-Click: Clear";
            int bw = Math.max(Math.max(font.width(line1), font.width(line2)), Math.max(font.width(line3), font.width(line4))) + 14;
            int bh = 48;
            int x = 8;
            int y = screenH - bh - 8;
            g.fill(x, y, x + bw, y + bh, 0xD8091322);
            g.outline(x, y, bw, bh, 0xFF22D3EE);
            g.text(font, line1, x + 7, y + 5, 0xFF67E8F9);
            g.text(font, line2, x + 7, y + 16, 0xFFE2E8F0);
            g.text(font, line3, x + 7, y + 27, 0xFF94A3B8);
            g.text(font, line4, x + 7, y + 37, 0xFF94A3B8);
        } else if (BlueprintHologramRenderer.isPlaced()) {
            int bw = Math.max(font.width(line1), font.width(line2)) + 14;
            int bh = 28;
            int x = 8;
            int y = 8;
            g.fill(x, y, x + bw, y + bh, 0xCC091322);
            g.outline(x, y, bw, bh, 0xFF22D3EE);
            g.text(font, line1, x + 7, y + 5, 0xFF67E8F9);
            g.text(font, line2, x + 7, y + 16, 0xFFCBD5E1);
        }
    }

    private static void renderBioSwabReticle(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, int h) {
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer)) return;
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        ItemStack creativeSwab = main.is(BioSpliceRegistries.CREATIVE_BIO_SWAB)
                ? main
                : (off.is(BioSpliceRegistries.CREATIVE_BIO_SWAB) ? off : ItemStack.EMPTY);
        boolean holdingCreative = !creativeSwab.isEmpty();
        boolean holdingSwab = holdingCreative
                || main.is(BioSpliceRegistries.BIO_SWAB)
                || off.is(BioSpliceRegistries.BIO_SWAB);
        if (!holdingSwab || !(mc.hitResult instanceof EntityHitResult ehr) || !(ehr.getEntity() instanceof LivingEntity living)) {
            return;
        }
        Optional<MobDnaProfile> profileOpt = MobDnaProfile.byEntityType(living.getType());
        if (profileOpt.isEmpty()) return;
        MobDnaProfile profile = profileOpt.get();
        int cx = w / 2;
        int cy = h / 2;
        int accent = (profile.accentColor() & 0x00FFFFFF) | 0xEE000000;
        g.fill(cx - 12, cy - 12, cx - 6, cy - 11, accent);
        g.fill(cx - 12, cy - 12, cx - 11, cy - 6, accent);
        g.fill(cx + 6, cy - 12, cx + 12, cy - 11, accent);
        g.fill(cx + 11, cy - 12, cx + 12, cy - 6, accent);
        g.fill(cx - 12, cy + 11, cx - 6, cy + 12, accent);
        g.fill(cx - 12, cy + 6, cx - 11, cy + 12, accent);
        g.fill(cx + 6, cy + 11, cx + 12, cy + 12, accent);
        g.fill(cx + 11, cy + 6, cx + 12, cy + 12, accent);

        List<String> lines = new ArrayList<>();
        lines.add(profile.displayName() + " DNA");
        lines.add("Baby Stage: " + (DnaVialComponent.supportsBabyForm(profile.mobId()) ? "Supported" : "Adult Only"));
        if (holdingCreative) {
            dev.biosplice.item.CreativeBioSwabItem.SwabMode mode = dev.biosplice.item.CreativeBioSwabItem.getMode(creativeSwab);
            lines.add("Creative Mode: " + mode.displayName() + " (100%)");
        } else {
            int existingPurity = -1;
            for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
                ItemStack s = mc.player.getInventory().getItem(i);
                if (s.is(BioSpliceRegistries.DNA_VIAL)) {
                    DnaVialComponent c = s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                    if (c instanceof Object && c.mobId().equals(profile.mobId())) {
                        existingPurity = Math.max(existingPurity, c.purity());
                    }
                }
            }
            lines.add(existingPurity >= 0 ? "Carried Vial: " + existingPurity + "% Purity" : "Right-Click to Swab");
        }
        drawCard(g, font, cx + 16, cy - 18, lines, accent);
    }

    private static void renderDiegeticScanner(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, int h) {
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel) || !(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockPos pos = bhr.getBlockPos();
        BlockEntity be = mc.level.getBlockEntity(pos);
        List<String> lines = new ArrayList<>();
        int border = 0xFF22D3EE;

        if (be instanceof DnaAnalyzerBlockEntity analyzer) {
            lines.add("DNA Extractor");
            lines.add(analyzer.isAssemblyValid() ? "3x2 Rig: Online" : "Need 3x2 Frame + Grinder Above");
            if (analyzer.hasVial()) {
                lines.add(analyzer.targetMobName() + " — " + analyzer.currentPurity() + "% Purity");
            } else {
                lines.add("Vial: Empty (Shift-Click to Load)");
            }
            if (!analyzer.isAssemblyValid()) border = 0xFFF87171;
        } else if (be instanceof BioIntakePortBlockEntity grinder) {
            lines.add("Bio-Grinder Press");
            ItemStack buf = grinder.getDisplayBuffer();
            lines.add(buf.isEmpty() ? "Chamber: Empty" : "Loaded: " + buf.getCount() + "x " + buf.getHoverName().getString());
            lines.add(grinder.isGrinding() ? "Hydraulic Press: Active" : "Shift-Click to Load/Take Stack");
            if (grinder.isGrinding()) border = 0xFF4ADE80;
        } else if (be instanceof DnaSplicerBlockEntity splicer) {
            lines.add("DNA Splicer");
            if (splicer.isSplicing()) {
                lines.add("Splicing: " + splicer.clientProgressPercent() + "%");
                border = 0xFF4ADE80;
            } else if (splicer.clientHasOutput()) {
                lines.add("Output Ready (Shift-Click to Take)");
                border = 0xFFFACC15;
            } else {
                int loaded = (splicer.clientHasSource() ? 1 : 0) + (splicer.clientHasTarget() ? 1 : 0);
                lines.add("Vials Loaded: " + loaded + "/2 (Shift-Click)");
            }
        } else if (be instanceof VialPurifierBlockEntity purifier) {
            lines.add("Vial Purifier");
            lines.add("Water: " + purifier.getWaterLevel() + "%  |  Vials: " + purifier.getDirtyCount() + "  Clean: " + purifier.getCleanCount());
            lines.add(purifier.getProgressPercent() > 0 ? "Sterilizing: " + purifier.getProgressPercent() + "%" : "Shift-Click: Vial / Water / Take");
        } else if (be instanceof CryoFreezerBlockEntity cryo) {
            lines.add("Cryo-Freezer Vault");
            lines.add("Coolant: " + cryo.getCoolantPercent() + "%  |  Vials: " + cryo.storedCount() + "/9");
            lines.add("Shift-Click: Store/Take Vial or Ice");
        } else if (be instanceof TransformationPodBlockEntity pod) {
            lines.add("Pod Controller");
            lines.add("Status: " + pod.statusText());
            lines.add(pod.hasVial() ? "Loaded Purity: " + pod.loadedPurity() + "%" : "Load Spliced Vial (or Redstone Start)");
        } else if (be instanceof BioFusionControllerBlockEntity fusion) {
            lines.add("Bio-Fusion Controller");
            lines.add(fusion.getStatusSummary().replace("Bio-Fusion: ", ""));
            lines.add(fusion.isStructureValid() ? "Right-Click to Start Fusion" : "See Lab Manual: Bio-Fusion");
            if (!fusion.isStructureValid()) border = 0xFFF87171;
        } else if (be instanceof BioFluidPumpBlockEntity pump) {
            lines.add("Bio-Fluid Pump");
            int pct = Math.round(pump.fillRatio() * 100.0f);
            lines.add("Water Reservoir: " + pct + "%");
        } else if (BlueprintHologramRenderer.isActive()) {
            BlockPos adj = pos.relative(bhr.getDirection());
            if (BlueprintHologramRenderer.expectedBlockNameAt(adj) instanceof BlueprintHologramRenderer.ExpectedBlock.Named(String expected)) {
                lines.add("Blueprint Ghost");
                lines.add("Place: " + expected);
                border = 0xFF67E8F9;
            }
        }

        if (!lines.isEmpty()) {
            drawCard(g, font, w / 2 + 14, h / 2 - 14, lines, border);
        }
    }

    private static void drawCard(GuiGraphicsExtractor g, Font font, int x, int y, List<String> lines, int border) {
        int maxW = 0;
        for (String s : lines) {
            maxW = Math.max(maxW, font.width(s));
        }
        int bw = maxW + 12;
        int bh = lines.size() * 10 + 8;
        g.fill(x, y, x + bw, y + bh, 0xCC091322);
        g.outline(x, y, bw, bh, border);
        for (int i = 0; i < lines.size(); i++) {
            int col = i == 0 ? 0xFF67E8F9 : 0xFFE2E8F0;
            g.text(font, lines.get(i), x + 6, y + 4 + i * 10, col);
        }
    }

    private static void renderBloodExtractorBanner(GuiGraphicsExtractor graphics, Font font, int w, int h) {
        int pct = ClientMorphState.bloodExtractorPurity();
        int bw = 196;
        int bx = (w - bw) / 2;
        int by = h - 72;
        graphics.fill(bx - 5, by - 12, bx + bw + 5, by + 15, 0xCC180A10);
        graphics.outline(bx - 5, by - 12, bw + 10, 27, 0xCCEF4444);
        graphics.text(font, "Blood Purity: " + pct + "%", bx, by - 9, 0xFFFCA5A5);
        String hint = "Shift+RMB Release";
        graphics.text(font, hint, bx + bw - font.width(hint), by - 9, 0xFF94A3B8);
        graphics.fill(bx, by + 3, bx + bw, by + 8, 0xFF2B1218);
        graphics.fill(bx, by + 3, bx + (bw * pct) / 100, by + 8, 0xFFEF4444);
    }

    private static void renderNeuralSkillSwap(GuiGraphicsExtractor graphics, Font font, int h, int neuralTicks, int neuralLen, float fadeMul) {
        if (fadeMul <= 0.04f) {
            return;
        }
        String srcName = ClientMorphState.sourceName().isEmpty()
                ? MobDnaProfile.displayNameFor(ClientMorphState.sourceMobId())
                : ClientMorphState.sourceName();
        String dstName = ClientMorphState.targetName().isEmpty()
                ? MobDnaProfile.displayNameFor(ClientMorphState.mobId())
                : ClientMorphState.targetName();
        List<String> losing = MobDnaProfile.traitsFor(ClientMorphState.sourceMobId());
        List<String> learning = MobDnaProfile.traitsFor(ClientMorphState.mobId());

        String[] lines = new String[7];
        int[] colors = new int[7];
        int[] accents = new int[7];
        int count = 0;

        lines[count] = "Neural Remap: " + srcName + " -> " + dstName;
        colors[count] = 0xFF67E8F9;
        accents[count] = 0xFF22D3EE;
        count++;

        for (int i = 0; i < 3; i++) {
            if (i < losing.size()) {
                lines[count] = "- Losing: " + losing.get(i);
                colors[count] = 0xFFF87171;
                accents[count] = 0xFFEF4444;
                count++;
            }
            if (i < learning.size()) {
                lines[count] = "+ Learning: " + learning.get(i);
                colors[count] = 0xFF4ADE80;
                accents[count] = 0xFF22C55E;
                count++;
            }
        }

        int stepTicks = Math.max(5, neuralLen / Math.max(1, count + 1));
        int revealed = Math.min(count, 1 + Math.max(0, neuralTicks / stepTicks));
        int rowH = 12;
        int bottomY = h - 74;
        int baseX = 8;

        for (int i = 0; i < revealed; i++) {
            int appearTick = i * stepTicks;
            float age = Math.min(1.0f, Math.max(0.0f, (neuralTicks - appearTick) / 6.0f));
            int slideOffset = Math.round((1.0f - age) * -14.0f);
            int alpha = Math.max(24, Math.min(255, Math.round(age * fadeMul * 255.0f)));
            int bgAlpha = Math.max(16, Math.min(165, Math.round(age * fadeMul * 165.0f)));

            int rowY = bottomY - (revealed - i) * rowH;
            int px = baseX + slideOffset;
            String text = lines[i];
            int boxW = font.width(text) + 12;

            graphics.fill(px, rowY, px + boxW, rowY + rowH - 1, (bgAlpha << 24) | 0x06131F);
            graphics.fill(px, rowY, px + 2, rowY + rowH - 1, (alpha << 24) | (accents[i] & 0x00FFFFFF));
            graphics.text(font, text, px + 6, rowY + 2, (alpha << 24) | (colors[i] & 0x00FFFFFF));
        }
    }

    private static int resolveAccent() {
        Identifier id = Identifier.tryParse(ClientMorphState.mobId());
        if (!(id instanceof Identifier)) {
            return 0xFF22D3EE;
        }
        return MobDnaProfile.byId(id).map(MobDnaProfile::accentColor).orElse(0xFF22D3EE);
    }

    private static void renderCctvOverlay(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, int h) {
        int m = 12;
        int arm = 18;
        int bracket = 0xCC22D3EE;
        g.fill(m, m, m + arm, m + 2, bracket);
        g.fill(m, m, m + 2, m + arm, bracket);
        g.fill(w - m - arm, m, w - m, m + 2, bracket);
        g.fill(w - m - 2, m, w - m, m + arm, bracket);
        g.fill(m, h - m - 2, m + arm, h - m, bracket);
        g.fill(m, h - m - arm, m + 2, h - m, bracket);
        g.fill(w - m - arm, h - m - 2, w - m, h - m, bracket);
        g.fill(w - m - 2, h - m - arm, w - m, h - m, bracket);

        String camTitle = "CAM " + ClientCctvController.activeCameraNumber() + "/" + Math.max(1, ClientCctvController.cameraCount());
        if (ClientCctvController.activeCamera() instanceof ClientCctvController.CameraLookup.Present(LabCameraMath.CameraEntry cam)) {
            camTitle += "  [" + ClientCctvController.currentFacing().getSerializedName().toUpperCase(Locale.ROOT) + "]  "
                    + cam.pos().getX() + ", " + cam.pos().getY() + ", " + cam.pos().getZ();
        }
        camTitle += String.format(Locale.ROOT, "  |  ZOOM %.1fx", ClientCctvController.currentZoom());
        int boxW = font.width(camTitle) + 46;
        g.fill(m + 6, m + 6, m + 6 + boxW, m + 24, 0xCC06111D);
        g.outline(m + 6, m + 6, boxW, 18, 0xFF155E75);
        boolean blink = (System.currentTimeMillis() / 500L) % 2L == 0L;
        g.fill(m + 12, m + 12, m + 18, m + 18, blink ? 0xFFEF4444 : 0xFF7F1D1D);
        g.text(font, "REC", m + 21, m + 11, 0xFFFCA5A5);
        g.text(font, camTitle, m + 44, m + 11, 0xFFE0F2FE);

        if (ClientCctvController.monitorPos() instanceof ClientCctvController.MonitorLookup.Present(BlockPos monPos)
                && mc.level instanceof net.minecraft.client.multiplayer.ClientLevel
                && mc.level.getBlockEntity(monPos) instanceof LabMonitorBlockEntity monitor
                && monitor.isPodRunning()) {
            String podInfo = "POD: " + monitor.stageName() + " (" + monitor.primaryPercent() + "%)";
            int pw = font.width(podInfo) + 14;
            g.fill(w - m - 6 - pw, m + 6, w - m - 6, m + 24, 0xCC06111D);
            g.outline(w - m - 6 - pw, m + 6, pw, 18, 0xFF22D3EE);
            g.text(font, podInfo, w - m - pw + 1, m + 11, 0xFF67E8F9);
        }

        String hint = ClientCctvController.cameraCount() > 1
                ? "[ESC] Exit   |   [Left / Right] Switch Cam   |   [Scroll / +/-] Zoom"
                : "[ESC] Exit CCTV Feed   |   [Scroll / +/-] Zoom";
        int hw = font.width(hint) + 16;
        int hx = (w - hw) / 2;
        g.fill(hx, h - m - 22, hx + hw, h - m - 4, 0xCC06111D);
        g.outline(hx, h - m - 22, hw, 18, 0xFF155E75);
        g.centeredText(font, hint, w / 2, h - m - 17, 0xFFE2E8F0);
    }
}
