package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

@SuppressWarnings("NullAway.Init")
public class BioSpliceConfigScreen extends Screen {
    private static final int COLOR_VALID = 0xFFE2E8F0;
    private static final int COLOR_PENDING = 0xFFFBBF24;

    private final Screen parent;
    private BioSpliceConfig working;

    private sealed interface MountedWidget<W> permits MountedWidget.Unmounted, MountedWidget.Mounted {
        enum Unmounted implements MountedWidget<Object> { INSTANCE }
        record Mounted<W>(W widget) implements MountedWidget<W> {}

        @SuppressWarnings("unchecked")
        static <W> MountedWidget<W> unmounted() {
            return (MountedWidget<W>) Unmounted.INSTANCE;
        }

        default void ifMounted(java.util.function.Consumer<W> action) {
            if (this instanceof Mounted<W>(W w)) {
                action.accept(w);
            }
        }
    }

    private sealed interface ParsedDouble permits ParsedDouble.Invalid, ParsedDouble.Valid {
        enum Invalid implements ParsedDouble { INSTANCE }
        record Valid(double value) implements ParsedDouble {}
    }

    private sealed interface ParsedInt permits ParsedInt.Invalid, ParsedInt.Valid {
        enum Invalid implements ParsedInt { INSTANCE }
        record Valid(int value) implements ParsedInt {}
    }

    private enum SettingsTab {
        STAGES("Stages & Timing"),
        SUBPHASES("Sub-Phases & Pod"),
        VISUALS("Visuals & Audio");

        private final String label;

        SettingsTab(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    private SettingsTab activeTab = SettingsTab.STAGES;
    private MountedWidget<Button> presetButton = MountedWidget.unmounted();
    private MountedWidget<CycleButton<Boolean>> hudLabelToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<Boolean>> liquidPulseToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<Boolean>> podCommentaryToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<Boolean>> visionTransitionsToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<Boolean>> podAcousticsToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<Boolean>> acclimationEffectToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<Boolean>> autoThirdPersonToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<BioSpliceConfig.FiguraRevealMode>> figuraRevealModeToggle = MountedWidget.unmounted();
    private MountedWidget<CycleButton<BioSpliceConfig.VisionShaderMode>> visionShaderModeToggle = MountedWidget.unmounted();
    private final List<NumericControlBinding> numericBindings = new ArrayList<>();
    private final List<ScrollableEntry> scrollableEntries = new ArrayList<>();
    private int scrollOffset = 0;
    private int maxScroll = 0;
    private int contentTop = 0;
    private int contentBottom = 0;
    private int scrollbarX = 0;

    private record ScrollableEntry(AbstractWidget widget, int baseY) {}

    private boolean syncingWidgets = false;

    public BioSpliceConfigScreen(Screen parent) {
        super(Component.literal("BioSplice Settings"));
        this.parent = parent;
        this.working = BioSpliceConfig.get().copy();
    }

    private void selectTab(SettingsTab tab) {
        if (tab == activeTab) {
            return;
        }
        commitAllNumericInputs();
        activeTab = tab;
        scrollOffset = 0;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        numericBindings.clear();
        scrollableEntries.clear();
        presetButton = MountedWidget.unmounted();
        hudLabelToggle = MountedWidget.unmounted();
        liquidPulseToggle = MountedWidget.unmounted();
        podCommentaryToggle = MountedWidget.unmounted();
        visionTransitionsToggle = MountedWidget.unmounted();
        podAcousticsToggle = MountedWidget.unmounted();
        acclimationEffectToggle = MountedWidget.unmounted();
        autoThirdPersonToggle = MountedWidget.unmounted();
        figuraRevealModeToggle = MountedWidget.unmounted();
        visionShaderModeToggle = MountedWidget.unmounted();

        int colW = Math.min(186, Math.max(136, (this.width - 28) / 2));
        int gap = 10;
        int leftX = this.width / 2 - colW - gap / 2;
        int rightX = this.width / 2 + gap / 2;
        int fullW = colW * 2 + gap;
        boolean compact = this.height < 250;
        int topY = compact ? 20 : 28;
        int footerH = compact ? 18 : 20;
        int availH = Math.max(140, this.height - topY - footerH - 14);
        int rowH = Math.max(18, Math.min(24, availH / 8));
        int widgetH = Math.min(20, Math.max(16, rowH - 3));
        int sectionGap = compact ? 3 : 6;
        int boxW = 40;
        int boxGap = 3;
        int sliderW = colW - boxW - boxGap;
        int y = topY;

        int arrowW = 20;
        int arrowGap = 3;
        int centerW = fullW - (arrowW + arrowGap) * 2;

        Button prevPresetBtn = Button.builder(Component.literal("<"), btn -> cyclePreset(false))
                .bounds(leftX, y, arrowW, widgetH)
                .tooltip(Tooltip.create(Component.literal("Previous transformation preset.")))
                .build();
        addRenderableWidget(prevPresetBtn);

        Button builtPreset = Button.builder(presetLabel(), btn -> cyclePreset(true))
                .bounds(leftX + arrowW + arrowGap, y, centerW, widgetH)
                .tooltip(Tooltip.create(Component.literal("Click or use < / > to cycle presets, or tune sliders / numbers below.")))
                .build();
        presetButton = new MountedWidget.Mounted<>(builtPreset);
        addRenderableWidget(builtPreset);

        Button nextPresetBtn = Button.builder(Component.literal(">"), btn -> cyclePreset(true))
                .bounds(leftX + fullW - arrowW, y, arrowW, widgetH)
                .tooltip(Tooltip.create(Component.literal("Next transformation preset.")))
                .build();
        addRenderableWidget(nextPresetBtn);

        y += rowH + 2;
        SettingsTab[] tabs = SettingsTab.values();
        int tabGap = 4;
        int tabW = (fullW - tabGap * (tabs.length - 1)) / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            SettingsTab tab = tabs[i];
            int tabX = leftX + i * (tabW + tabGap);
            int w = i == tabs.length - 1 ? (leftX + fullW - tabX) : tabW;
            Button tabBtn = Button.builder(Component.literal(tab.label()), btn -> selectTab(tab))
                    .bounds(tabX, y, w, widgetH)
                    .build();
            tabBtn.active = tab != activeTab;
            addRenderableWidget(tabBtn);
        }

        y += rowH + sectionGap;
        int footerY = this.height - footerH - 8;
        contentTop = y;
        contentBottom = Math.max(contentTop + 20, footerY - 6);
        scrollbarX = Math.min(this.width - 8, leftX + fullW + 4);

        switch (activeTab) {
            case STAGES -> {
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Overall Speed", "x",
                        BioSpliceConfig.MIN_OVERALL_SPEED, BioSpliceConfig.MAX_OVERALL_SPEED, 0.05,
                        () -> working.overallSpeedMultiplier,
                        val -> working.overallSpeedMultiplier = val,
                        "Master multiplier applied to every stage and sub-phase (0.10x - 4.00x)."
                );
                addIntControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Safety Timeout", " min",
                        BioSpliceConfig.MIN_TIMEOUT_MINUTES, BioSpliceConfig.MAX_TIMEOUT_MINUTES,
                        () -> working.safetyTimeoutMinutes,
                        val -> working.safetyTimeoutMinutes = val,
                        "Maximum duration before the server forces completion to prevent stuck states."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Locking", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.lockingStageSpeed,
                        val -> working.lockingStageSpeed = val,
                        "Speed of chamber lock-in, restraint deployment, and pressurization."
                );
                addDoubleControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Size Scaling", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.scaleStageSpeed,
                        val -> working.scaleStageSpeed = val,
                        "Speed of the initial shrink or growth stage to match the target size."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Limbs Stage", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.limbsStageSpeed,
                        val -> working.limbsStageSpeed = val,
                        "Overall speed of the arms and legs transformation stage."
                );
                addDoubleControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Torso Stage", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.torsoStageSpeed,
                        val -> working.torsoStageSpeed = val,
                        "Overall speed of the torso transformation stage."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Body Features", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.bodyFeaturesStageSpeed,
                        val -> working.bodyFeaturesStageSpeed = val,
                        "Speed of wings, fins, and tail growing out of the transformed body."
                );
                addDoubleControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Head Stage", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.headStageSpeed,
                        val -> working.headStageSpeed = val,
                        "Overall speed of the head remapping stage."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Head Features", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.headFeaturesStageSpeed,
                        val -> working.headFeaturesStageSpeed = val,
                        "Speed of ears, horns, snouts, beaks, and gills growing out of the remapped head."
                );
                addDoubleControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Finalize", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.finalizeStageSpeed,
                        val -> working.finalizeStageSpeed = val,
                        "Speed of neural-link stabilization and chamber purge."
                );
            }
            case SUBPHASES -> {
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Paint Origin", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.paintSubPhaseSpeed,
                        val -> working.paintSubPhaseSpeed = val,
                        "Speed of the pixel-painting sub-phase on limbs, torso, and head."
                );
                addDoubleControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Resize & Align", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.resizeSubPhaseSpeed,
                        val -> working.resizeSubPhaseSpeed = val,
                        "Speed of the bounding-box grow/shrink and spine alignment sub-phase."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Carve & Swap", "x",
                        BioSpliceConfig.MIN_STAGE_SPEED, BioSpliceConfig.MAX_STAGE_SPEED, 0.05,
                        () -> working.carveSubPhaseSpeed,
                        val -> working.carveSubPhaseSpeed = val,
                        "Speed of the Figura carving sweep and mob mesh swap sub-phase."
                );
                addIntControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Clone Vat", " s",
                        BioSpliceConfig.MIN_CLONE_VAT_DURATION_SECONDS, BioSpliceConfig.MAX_CLONE_VAT_DURATION_SECONDS,
                        () -> working.cloneVatDurationSeconds,
                        val -> working.cloneVatDurationSeconds = val,
                        "Duration in seconds for Clone Vat growth cycles (10 - 300s)."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Trait Splice", "x",
                        BioSpliceConfig.MIN_OVERALL_SPEED, BioSpliceConfig.MAX_OVERALL_SPEED, 0.05,
                        () -> working.traitSpliceSpeed,
                        val -> working.traitSpliceSpeed = val,
                        "Speed multiplier for Trait Chamber animations and spine posture transitions (0.10x - 4.00x)."
                );
                addDoubleControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Egg Crack Speed", "x",
                        BioSpliceConfig.MIN_EGG_CRACK_SPEED, BioSpliceConfig.MAX_EGG_CRACK_SPEED, 0.25,
                        () -> working.eggCrackSpeedMultiplier,
                        val -> working.eggCrackSpeedMultiplier = val,
                        "Multiplier for egg incubation and crack-exertion progress speed (0.25x - 5.00x)."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Egg Siphon Speed", "x",
                        BioSpliceConfig.MIN_EGG_SIPHON_SPEED, BioSpliceConfig.MAX_EGG_SIPHON_SPEED, 0.25,
                        () -> working.eggSiphonSpeedMultiplier,
                        val -> working.eggSiphonSpeedMultiplier = val,
                        "Speed multiplier for siphoning dissolved bio-fluid up the helical conduit into the egg (0.25x - 4.00x)."
                );

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Egg Dissolve Speed", "x",
                        BioSpliceConfig.MIN_EGG_DISSOLVE_SPEED, BioSpliceConfig.MAX_EGG_DISSOLVE_SPEED, 0.25,
                        () -> working.eggDissolveSpeedMultiplier,
                        val -> working.eggDissolveSpeedMultiplier = val,
                        "Speed multiplier for part-by-part cellular dissolution in the chamber (default 1.0x = 60s, range 0.25x - 10.00x)."
                );

                y += rowH + sectionGap;
                CycleButton<BioSpliceConfig.FiguraRevealMode> figuraRevealModeWidget =
                        CycleButton.<BioSpliceConfig.FiguraRevealMode>builder(
                                        mode -> Component.literal(mode.displayName()),
                                        () -> working.figuraRevealMode
                                )
                                .withValues(BioSpliceConfig.FiguraRevealMode.values())
                                .withTooltip(mode -> Tooltip.create(Component.literal(switch (mode) {
                                    case CPU_QUAD_CLIP -> "CPU quad-clipping sweep against the scan plane. Broadest compatibility with shaderpacks.";
                                    case GPU_SHADER_CLIP -> "GPU shader clip sweep (falls back to CPU clip if unsupported by the active pipeline).";
                                })))
                                .create(leftX, y, fullW, widgetH, Component.literal("Avatar Sweep"), (btn, val) -> working.figuraRevealMode = val);
                figuraRevealModeToggle = new MountedWidget.Mounted<>(figuraRevealModeWidget);
                addBodyWidget(figuraRevealModeWidget);
            }
            case VISUALS -> {
                addIntControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Body Shake", "%",
                        BioSpliceConfig.MIN_BODY_SHAKE, BioSpliceConfig.MAX_BODY_SHAKE,
                        () -> working.bodyShakeIntensity,
                        val -> working.bodyShakeIntensity = val,
                        "Intensity of the restrained subject body tremor inside the chamber."
                );
                addIntControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Camera Shake", "%",
                        BioSpliceConfig.MIN_CAMERA_SHAKE, BioSpliceConfig.MAX_CAMERA_SHAKE,
                        () -> working.cameraShakeIntensity,
                        val -> working.cameraShakeIntensity = val,
                        "Intensity of first-person camera tremor. Set to 0% for motion comfort."
                );

                y += rowH;
                addIntControl(
                        leftX, y, fullW - boxW - boxGap, boxW, boxGap, widgetH,
                        "Particle Effects", "%",
                        BioSpliceConfig.MIN_PARTICLE_DENSITY, BioSpliceConfig.MAX_PARTICLE_DENSITY,
                        () -> working.particleDensity,
                        val -> working.particleDensity = val,
                        "Density of BioSplice particle effects (0% off, 100% default, 200% extra)."
                );

                y += rowH + sectionGap;
                CycleButton<Boolean> hudLabelToggleWidget = CycleButton.onOffBuilder(working.showStageLabelInHud)
                        .withTooltip(v -> Tooltip.create(Component.literal("Show the active transformation stage label on the visor HUD.")))
                        .create(leftX, y, colW, widgetH, Component.literal("HUD Stage Label"), (btn, val) -> working.showStageLabelInHud = val);
                hudLabelToggle = new MountedWidget.Mounted<>(hudLabelToggleWidget);
                addBodyWidget(hudLabelToggleWidget);

                CycleButton<Boolean> liquidPulseToggleWidget = CycleButton.onOffBuilder(working.enableLiquidPulses)
                        .withTooltip(v -> Tooltip.create(Component.literal("Animate target-colored liquid pulses through restraint arms and helmet pipe.")))
                        .create(rightX, y, colW, widgetH, Component.literal("Liquid Pulses"), (btn, val) -> working.enableLiquidPulses = val);
                liquidPulseToggle = new MountedWidget.Mounted<>(liquidPulseToggleWidget);
                addBodyWidget(liquidPulseToggleWidget);

                y += rowH;
                CycleButton<Boolean> podCommentaryToggleWidget = CycleButton.onOffBuilder(working.enablePodCommentary)
                        .withTooltip(v -> Tooltip.create(Component.literal("Emit [Pod] transformation commentary in chat for the subject and CCTV viewers.")))
                        .create(leftX, y, colW, widgetH, Component.literal("Pod Chat Log"), (btn, val) -> working.enablePodCommentary = val);
                podCommentaryToggle = new MountedWidget.Mounted<>(podCommentaryToggleWidget);
                addBodyWidget(podCommentaryToggleWidget);

                CycleButton<Boolean> visionTransitionsToggleWidget = CycleButton.onOffBuilder(working.enableVisionTransitions)
                        .withTooltip(v -> Tooltip.create(Component.literal("Show peripheral visor vignette transitions during head remapping.")))
                        .create(rightX, y, colW, widgetH, Component.literal("Vision Transitions"), (btn, val) -> working.enableVisionTransitions = val);
                visionTransitionsToggle = new MountedWidget.Mounted<>(visionTransitionsToggleWidget);
                addBodyWidget(visionTransitionsToggleWidget);

                y += rowH;
                CycleButton<Boolean> podAcousticsToggleWidget = CycleButton.onOffBuilder(working.enablePodAcoustics)
                        .withTooltip(v -> Tooltip.create(Component.literal("Play subject-only ramping heartbeat acoustics inside the transformation pod.")))
                        .create(leftX, y, colW, widgetH, Component.literal("Pod Acoustics"), (btn, val) -> working.enablePodAcoustics = val);
                podAcousticsToggle = new MountedWidget.Mounted<>(podAcousticsToggleWidget);
                addBodyWidget(podAcousticsToggleWidget);

                CycleButton<Boolean> acclimationEffectToggleWidget = CycleButton.onOffBuilder(working.enableAcclimationEffect)
                        .withTooltip(v -> Tooltip.create(Component.literal("Enable cosmetic post-morph calibration HUD and brief camera settle.")))
                        .create(rightX, y, colW, widgetH, Component.literal("Acclimation"), (btn, val) -> working.enableAcclimationEffect = val);
                acclimationEffectToggle = new MountedWidget.Mounted<>(acclimationEffectToggleWidget);
                addBodyWidget(acclimationEffectToggleWidget);

                y += rowH;
                CycleButton<Boolean> autoThirdPersonWidget = CycleButton.onOffBuilder(working.autoThirdPersonInPod)
                        .withTooltip(v -> Tooltip.create(Component.literal("Automatically switch to third-person camera while inside a transformation pod.")))
                        .create(leftX, y, colW, widgetH, Component.literal("Auto 3rd Person"), (btn, val) -> working.autoThirdPersonInPod = val);
                autoThirdPersonToggle = new MountedWidget.Mounted<>(autoThirdPersonWidget);
                addBodyWidget(autoThirdPersonWidget);

                CycleButton<BioSpliceConfig.VisionShaderMode> visionShaderWidget = CycleButton.<BioSpliceConfig.VisionShaderMode>builder(
                                m -> Component.literal(m.name().replace('_', ' ')),
                                working.visionShaderMode
                        )
                        .withValues(BioSpliceConfig.VisionShaderMode.values())
                        .withTooltip(v -> Tooltip.create(Component.literal("Eye Vision trait overlay mode (FULL SHADER, HUD OVERLAY ONLY, or OFF).")))
                        .create(rightX, y, colW, widgetH, Component.literal("Vision Mode"), (btn, val) -> working.visionShaderMode = val);
                visionShaderModeToggle = new MountedWidget.Mounted<>(visionShaderWidget);
                addBodyWidget(visionShaderWidget);

                y += rowH;
                addDoubleControl(
                        leftX, y, sliderW, boxW, boxGap, widgetH,
                        "Head Shake", "x",
                        0.0, 1.0, 0.05,
                        () -> working.headShakeIntensity,
                        val -> working.headShakeIntensity = val,
                        "Intensity of the Trait Chamber training head-shake animation (0.00 = off, 1.00 = full)."
                );
                addIntControl(
                        rightX, y, sliderW, boxW, boxGap, widgetH,
                        "Train Ticks", "t",
                        60, 1200,
                        () -> working.baseTrainingTicks,
                        val -> working.baseTrainingTicks = val,
                        "Base duration in ticks for Trait Chamber Stage 2 training."
                );
            }
        }

        int contentEndY = y + widgetH + 4;
        maxScroll = Math.max(0, contentEndY - contentBottom);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));
        applyScroll();
        int btnW = Math.min(108, Math.max(76, (fullW - 16) / 3));
        int btnGap = 8;
        int startX = this.width / 2 - (btnW * 3 + btnGap * 2) / 2;

        addRenderableWidget(Button.builder(Component.literal("Reset Defaults"), btn -> {
            working = new BioSpliceConfig();
            syncWidgetsFromConfig();
        }).bounds(startX, footerY, btnW, footerH).build());

        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(startX + btnW + btnGap, footerY, btnW, footerH).build());

        addRenderableWidget(Button.builder(Component.literal("Save & Close"), btn -> {
            commitAllNumericInputs();
            working.clampAll();
            BioSpliceConfig.set(working.copy());
            BioSpliceConfig.save();
            onClose();
        }).bounds(startX + (btnW + btnGap) * 2, footerY, btnW, footerH).build());
    }

    private <W extends AbstractWidget> void addBodyWidget(W widget) {
        addWidget(widget);
        scrollableEntries.add(new ScrollableEntry(widget, widget.getY()));
    }

    private void applyScroll() {
        for (ScrollableEntry entry : scrollableEntries) {
            int wy = entry.baseY() - scrollOffset;
            entry.widget().setY(wy);
            boolean visible = (wy + entry.widget().getHeight() > contentTop) && (wy < contentBottom);
            entry.widget().visible = visible;
        }
    }

    private void cyclePreset(boolean forward) {
        if (syncingWidgets) {
            return;
        }
        BioSpliceConfig.Preset next = forward ? working.preset.nextSelectable() : working.preset.prevSelectable();
        working.applyPreset(next);
        syncWidgetsFromConfig();
    }

    private Component presetLabel() {
        return Component.literal("Transformation Preset: " + working.preset.displayName());
    }

    private void addDoubleControl(
            int x, int y, int sliderW, int boxW, int boxGap, int height,
            String label, String suffix,
            double min, double max, double step,
            DoubleSupplier getter, DoubleConsumer setter,
            String tooltip
    ) {
        EditBox box = new EditBox(this.font, x + sliderW + boxGap, y, boxW, height, Component.literal(label + " Input"));
        box.setMaxLength(6);
        box.setTooltip(Tooltip.create(Component.literal(String.format(Locale.ROOT, "Type exact value (%.2f - %.2f)", min, max))));

        DoubleConfigSlider slider = new DoubleConfigSlider(
                x, y, sliderW, height,
                label, suffix, min, max, step,
                getter.getAsDouble(),
                val -> {
                    setter.accept(val);
                    if (!syncingWidgets) {
                        syncingWidgets = true;
                        try {
                            box.setValue(formatDouble(val));
                            box.setTextColor(COLOR_VALID);
                        } finally {
                            syncingWidgets = false;
                        }
                        refreshDetectedPreset();
                    }
                }
        );
        slider.setTooltip(Tooltip.create(Component.literal(tooltip)));

        box.setValue(formatDouble(getter.getAsDouble()));
        box.setTextColor(COLOR_VALID);
        box.setResponder(raw -> {
            if (syncingWidgets) {
                return;
            }
            if (!(tryParseFiniteDouble(raw) instanceof ParsedDouble.Valid(double parsed)) || parsed < min || parsed > max) {
                box.setTextColor(COLOR_PENDING);
                return;
            }
            double rounded = Math.round(parsed * 100.0) / 100.0;
            setter.accept(rounded);
            box.setTextColor(COLOR_VALID);
            syncingWidgets = true;
            try {
                slider.setRawValue(rounded);
            } finally {
                syncingWidgets = false;
            }
            refreshDetectedPreset();
        });

        addBodyWidget(slider);
        addBodyWidget(box);
        numericBindings.add(new NumericControlBinding() {
            @Override
            public void syncFromConfig() {
                double val = getter.getAsDouble();
                slider.setRawValue(val);
                box.setValue(formatDouble(val));
                box.setTextColor(COLOR_VALID);
            }

            @Override
            public void commitInput() {
                if (tryParseFiniteDouble(box.getValue()) instanceof ParsedDouble.Valid(double parsed)) {
                    double clamped = Math.max(min, Math.min(max, Math.round(parsed * 100.0) / 100.0));
                    setter.accept(clamped);
                }
            }
        });
    }

    private void addIntControl(
            int x, int y, int sliderW, int boxW, int boxGap, int height,
            String label, String suffix,
            int min, int max,
            IntSupplier getter, IntConsumer setter,
            String tooltip
    ) {
        EditBox box = new EditBox(this.font, x + sliderW + boxGap, y, boxW, height, Component.literal(label + " Input"));
        box.setMaxLength(4);
        box.setTooltip(Tooltip.create(Component.literal("Type exact value (" + min + " - " + max + ")")));

        IntConfigSlider slider = new IntConfigSlider(
                x, y, sliderW, height,
                label, suffix, min, max,
                getter.getAsInt(),
                val -> {
                    setter.accept(val);
                    if (!syncingWidgets) {
                        syncingWidgets = true;
                        try {
                            box.setValue(Integer.toString(val));
                            box.setTextColor(COLOR_VALID);
                        } finally {
                            syncingWidgets = false;
                        }
                        refreshDetectedPreset();
                    }
                }
        );
        slider.setTooltip(Tooltip.create(Component.literal(tooltip)));

        box.setValue(Integer.toString(getter.getAsInt()));
        box.setTextColor(COLOR_VALID);
        box.setResponder(raw -> {
            if (syncingWidgets) {
                return;
            }
            if (!(tryParseInt(raw) instanceof ParsedInt.Valid(int parsed)) || parsed < min || parsed > max) {
                box.setTextColor(COLOR_PENDING);
                return;
            }
            setter.accept(parsed);
            box.setTextColor(COLOR_VALID);
            syncingWidgets = true;
            try {
                slider.setRawValue(parsed);
            } finally {
                syncingWidgets = false;
            }
            refreshDetectedPreset();
        });

        addBodyWidget(slider);
        addBodyWidget(box);
        numericBindings.add(new NumericControlBinding() {
            @Override
            public void syncFromConfig() {
                int val = getter.getAsInt();
                slider.setRawValue(val);
                box.setValue(Integer.toString(val));
                box.setTextColor(COLOR_VALID);
            }

            @Override
            public void commitInput() {
                if (tryParseInt(box.getValue()) instanceof ParsedInt.Valid(int parsed)) {
                    int clamped = Math.max(min, Math.min(max, parsed));
                    setter.accept(clamped);
                }
            }
        });
    }

    private void commitAllNumericInputs() {
        for (NumericControlBinding binding : numericBindings) {
            binding.commitInput();
        }
    }

    private void refreshDetectedPreset() {
        if (syncingWidgets) {
            return;
        }
        working.preset = working.detectPreset();
        presetButton.ifMounted(btn -> btn.setMessage(presetLabel()));
    }

    private void syncWidgetsFromConfig() {
        syncingWidgets = true;
        try {
            presetButton.ifMounted(btn -> btn.setMessage(presetLabel()));
            for (NumericControlBinding binding : numericBindings) {
                binding.syncFromConfig();
            }
            hudLabelToggle.ifMounted(btn -> btn.setValue(working.showStageLabelInHud));
            liquidPulseToggle.ifMounted(btn -> btn.setValue(working.enableLiquidPulses));
            podCommentaryToggle.ifMounted(btn -> btn.setValue(working.enablePodCommentary));
            visionTransitionsToggle.ifMounted(btn -> btn.setValue(working.enableVisionTransitions));
            podAcousticsToggle.ifMounted(btn -> btn.setValue(working.enablePodAcoustics));
            acclimationEffectToggle.ifMounted(btn -> btn.setValue(working.enableAcclimationEffect));
            autoThirdPersonToggle.ifMounted(btn -> btn.setValue(working.autoThirdPersonInPod));
            figuraRevealModeToggle.ifMounted(btn -> btn.setValue(working.figuraRevealMode));
            visionShaderModeToggle.ifMounted(btn -> btn.setValue(working.visionShaderMode));
        } finally {
            syncingWidgets = false;
        }
    }

    private static String formatDouble(double val) {
        return String.format(Locale.ROOT, "%.2f", val);
    }

    private static ParsedDouble tryParseFiniteDouble(String raw) {
        String trimmed = raw.trim().replace(',', '.');
        if (trimmed.endsWith("x") || trimmed.endsWith("X")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty() || ".".equals(trimmed)) {
            return ParsedDouble.Invalid.INSTANCE;
        }
        try {
            double val = Double.parseDouble(trimmed);
            return Double.isFinite(val) ? new ParsedDouble.Valid(val) : ParsedDouble.Invalid.INSTANCE;
        } catch (NumberFormatException ignored) {
            return ParsedDouble.Invalid.INSTANCE;
        }
    }

    private static ParsedInt tryParseInt(String raw) {
        String trimmed = raw.trim();
        if (trimmed.endsWith("%")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
        }
        if (trimmed.isEmpty()) {
            return ParsedInt.Invalid.INSTANCE;
        }
        try {
            return new ParsedInt.Valid(Integer.parseInt(trimmed));
        } catch (NumberFormatException ignored) {
            return ParsedInt.Invalid.INSTANCE;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll > 0) {
            int delta = (int) Math.round(scrollY * 18.0);
            int next = Math.max(0, Math.min(maxScroll, scrollOffset - delta));
            if (next != scrollOffset) {
                scrollOffset = next;
                applyScroll();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (maxScroll > 0 && mx >= scrollbarX - 2 && mx <= scrollbarX + 6 && my >= contentTop && my <= contentBottom) {
            int trackH = Math.max(1, contentBottom - contentTop);
            double ratio = Math.max(0.0, Math.min(1.0, (my - contentTop) / trackH));
            scrollOffset = (int) Math.round(ratio * maxScroll);
            applyScroll();
            return true;
        }
        if (my < contentTop || my >= contentBottom) {
            for (ScrollableEntry entry : scrollableEntries) {
                entry.widget().active = false;
            }
            try {
                return super.mouseClicked(event, doubleClick);
            } finally {
                for (ScrollableEntry entry : scrollableEntries) {
                    entry.widget().active = true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xCC060C18);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int bodyMouseY = (mouseY >= contentTop && mouseY < contentBottom) ? mouseY : -10000;
        g.enableScissor(0, contentTop, this.width, contentBottom);
        for (ScrollableEntry entry : scrollableEntries) {
            if (entry.widget().visible) {
                entry.widget().extractRenderState(g, mouseX, bodyMouseY, partialTick);
            }
        }
        g.disableScissor();
        if (maxScroll > 0) {
            int trackH = Math.max(12, contentBottom - contentTop);
            int contentH = trackH + maxScroll;
            int thumbH = Math.max(16, (trackH * trackH) / contentH);
            int thumbY = contentTop + ((trackH - thumbH) * scrollOffset) / maxScroll;
            g.fill(scrollbarX, contentTop, scrollbarX + 4, contentBottom, 0x881E293B);
            g.fill(scrollbarX, thumbY, scrollbarX + 4, thumbY + thumbH, 0xFF38BDF8);
        }
        g.centeredText(this.font, this.title, this.width / 2, 12, 0xFF67E8F9);
    }

    private interface NumericControlBinding {
        void syncFromConfig();

        void commitInput();
    }

    private static final class DoubleConfigSlider extends AbstractSliderButton {
        private final String label;
        private final String suffix;
        private final double min;
        private final double max;
        private final double step;
        private final DoubleConsumer onChange;
        private double exactRaw;

        DoubleConfigSlider(
                int x, int y, int width, int height,
                String label, String suffix,
                double min, double max, double step,
                double initial, DoubleConsumer onChange
        ) {
            super(x, y, width, height, Component.empty(), normalize(initial, min, max));
            this.label = label;
            this.suffix = suffix;
            this.min = min;
            this.max = max;
            this.step = step;
            this.onChange = onChange;
            this.exactRaw = Math.max(min, Math.min(max, initial));
            updateMessage();
        }

        void setRawValue(double raw) {
            this.exactRaw = Math.max(min, Math.min(max, raw));
            this.value = normalize(this.exactRaw, min, max);
            updateMessage();
        }

        private double snappedRaw() {
            double raw = min + this.value * (max - min);
            double snapped = Math.round(raw / step) * step;
            return Math.max(min, Math.min(max, snapped));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(String.format(Locale.ROOT, "%s: %.2f%s", label, exactRaw, suffix)));
        }

        @Override
        protected void applyValue() {
            this.exactRaw = snappedRaw();
            updateMessage();
            onChange.accept(this.exactRaw);
        }

        private static double normalize(double val, double min, double max) {
            if (max <= min) {
                return 0.0;
            }
            return Math.max(0.0, Math.min(1.0, (val - min) / (max - min)));
        }
    }

    private static final class IntConfigSlider extends AbstractSliderButton {
        private final String label;
        private final String suffix;
        private final int min;
        private final int max;
        private final IntConsumer onChange;

        IntConfigSlider(
                int x, int y, int width, int height,
                String label, String suffix,
                int min, int max,
                int initial, IntConsumer onChange
        ) {
            super(x, y, width, height, Component.empty(), normalize(initial, min, max));
            this.label = label;
            this.suffix = suffix;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            updateMessage();
        }

        void setRawValue(int raw) {
            this.value = normalize(raw, min, max);
            updateMessage();
        }

        private int currentRaw() {
            int raw = (int) Math.round(min + this.value * (max - min));
            return Math.max(min, Math.min(max, raw));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + ": " + currentRaw() + suffix));
        }

        @Override
        protected void applyValue() {
            onChange.accept(currentRaw());
        }

        private static double normalize(int val, int min, int max) {
            if (max <= min) {
                return 0.0;
            }
            return Math.max(0.0, Math.min(1.0, (double) (val - min) / (double) (max - min)));
        }
    }
}
