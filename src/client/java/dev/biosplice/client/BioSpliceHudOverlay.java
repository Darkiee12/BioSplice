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
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.gui.screen() != null) {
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
            renderHologramStatus(graphics, font);
        }

        if (mc.mouseHandler.isMouseGrabbed()) {
            renderBioSwabReticle(graphics, font, mc, w, h);
            renderDiegeticScanner(graphics, font, mc, w, h);
        }

        if (ClientMorphState.isBloodExtractorLocked()) {
            renderBloodExtractorBanner(graphics, font, w, h);
        }

        MorphPhase phase = ClientMorphState.phase();
        if (phase == MorphPhase.IDLE) {
            return;
        }
        int ticks = ClientMorphState.elapsedTicks();

        if (phase == MorphPhase.MORPHED) {
            renderStabilityBar(graphics, font, w);
            int acc = ClientMorphState.acclimationTicks();
            if (acc > 0) {
                float frac = Math.min(1.0f, acc / 120.0f);
                int baseRgb = switch (ClientMorphState.mobPath()) {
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
                String label = "Sensory Calibration Complete — " + ClientMorphState.targetName() + " Motor Control Online";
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

        int barW = 200;
        int barX = (w - barW) / 2;
        int barY = h - 54;
        int pct = Math.min(100, Math.round(overall * 100.0f));
        graphics.fill(barX - 6, barY - 14, barX + barW + 6, barY + 12, 0xAA0F172A);
        graphics.fill(barX, barY, barX + barW, barY + 6, 0xFF1E293B);
        graphics.fill(barX, barY, barX + (int) (barW * overall), barY + 6, 0xFF22D3EE);
        String stageLabel = stage.displayLabel();
        if (stage == TransformStage.HEAD && dev.biosplice.morph.MorphProportionMath.isFusedBodySpecies(ClientMorphState.mobPath())) {
            stageLabel = "Fusing Cranium";
        } else if (stage == TransformStage.SCALE) {
            String subjectLabel = ClientMorphState.subjectName() instanceof dev.biosplice.type.SubjectName.Custom(String customName)
                    ? customName
                    : (mc.player != null ? mc.player.getName().getString() : "Subject");
            float targetScaleRatio = 1.0f;
            if (!ClientMorphState.mobId().isEmpty()) {
                net.minecraft.resources.Identifier targetId = net.minecraft.resources.Identifier.tryParse(ClientMorphState.mobId());
                if (targetId != null) {
                    float rel = dev.biosplice.compat.MobCompatRegistry.resolveTargetScale(targetId, null);
                    targetScaleRatio = rel * (ClientMorphState.targetBaby() ? 0.58f : 1.0f);
                }
            }
            stageLabel = stage.formatDisplayLabel(subjectLabel, targetScaleRatio);
        }
        String label = BioSpliceConfig.get().showStageLabelInHud
                ? String.format(Locale.ROOT, "%s  %d%%", stageLabel, pct)
                : String.format(Locale.ROOT, "%d%%", pct);
        graphics.centeredText(font, label, w / 2, barY - 11, 0xFFE0F2FE);
    }

    private static void renderHologramStatus(GuiGraphicsExtractor g, Font font) {
        String title = "Holo: " + BlueprintHologramRenderer.activeTitle();
        int bw = Math.max(120, font.width(title) + 14);
        int x = 8;
        int y = 8;
        g.fill(x, y, x + bw, y + 18, 0xCC091322);
        g.outline(x, y, bw, 18, 0xFF22D3EE);
        g.text(font, title, x + 7, y + 5, 0xFF67E8F9);
    }

    private static void renderBioSwabReticle(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, int h) {
        if (mc.player == null) return;
        boolean holdingSwab = mc.player.getMainHandItem().is(BioSpliceRegistries.BIO_SWAB)
                || mc.player.getOffhandItem().is(BioSpliceRegistries.BIO_SWAB);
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

        int existingPurity = -1;
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(BioSpliceRegistries.DNA_VIAL)) {
                DnaVialComponent c = s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                if (c != null && c.mobId().equals(profile.mobId())) {
                    existingPurity = Math.max(existingPurity, c.purity());
                }
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add(profile.displayName() + " DNA");
        lines.add("Baby Stage: " + (DnaVialComponent.supportsBabyForm(profile.mobId()) ? "Supported" : "Adult Only"));
        lines.add(existingPurity >= 0 ? "Carried Vial: " + existingPurity + "% Purity" : "Right-Click to Swab");
        drawCard(g, font, cx + 16, cy - 18, lines, accent);
    }

    private static void renderDiegeticScanner(GuiGraphicsExtractor g, Font font, Minecraft mc, int w, int h) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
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
            lines.add("DNA Fusion Splicer");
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
            String expected = BlueprintHologramRenderer.expectedBlockNameAt(adj);
            if (expected != null) {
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
        int bw = 156;
        int bx = (w - bw) / 2;
        int by = h - 72;
        graphics.fill(bx - 5, by - 12, bx + bw + 5, by + 15, 0xCC180A10);
        graphics.outline(bx - 5, by - 12, bw + 10, 27, 0xCCEF4444);
        graphics.text(font, "Blood Purity: " + pct + "%", bx, by - 9, 0xFFFCA5A5);
        String hint = "[V] Release";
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

    private static void renderStabilityBar(GuiGraphicsExtractor graphics, Font font, int w) {
        int barW = 120;
        int x = w - barW - 10;
        int y = 10;
        float stab = Math.max(0.0f, Math.min(1.0f, ClientMorphState.stability()));
        int fillCol = stab > 0.35f ? 0xFF22D3EE : (stab > 0.15f ? 0xFFF59E0B : 0xFFEF4444);
        graphics.fill(x - 4, y - 3, x + barW + 4, y + 19, 0x990F172A);
        String title = ClientMorphState.imperfect() ? "DNA Stability (Imperfect)" : "DNA Stability";
        graphics.text(font, title, x, y, 0xFFE2E8F0);
        graphics.fill(x, y + 11, x + barW, y + 16, 0xFF1E293B);
        graphics.fill(x, y + 11, x + (int) (barW * stab), y + 16, fillCol);
    }

    private static int resolveAccent() {
        Identifier id = Identifier.tryParse(ClientMorphState.mobId());
        if (id == null) {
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

        LabCameraMath.CameraEntry cam = ClientCctvController.activeCamera();
        String camTitle = "CAM " + ClientCctvController.activeCameraNumber() + "/" + Math.max(1, ClientCctvController.cameraCount());
        if (cam != null) {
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

        BlockPos monPos = ClientCctvController.monitorPos();
        if (monPos != null && mc.level != null && mc.level.getBlockEntity(monPos) instanceof LabMonitorBlockEntity monitor && monitor.isPodRunning()) {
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
