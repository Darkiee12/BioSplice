package dev.biosplice.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.trait.TraitCategory;
import dev.biosplice.domain.trait.TraitDurationMath;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class BioSpliceConfig {
    public static final double MIN_OVERALL_SPEED = 0.10;
    public static final double MAX_OVERALL_SPEED = 4.0;
    public static final double MIN_STAGE_SPEED = 0.25;
    public static final double MAX_STAGE_SPEED = 3.0;
    public static final int MIN_TIMEOUT_MINUTES = 1;
    public static final int MAX_TIMEOUT_MINUTES = 15;
    public static final int MIN_BODY_SHAKE = 0;
    public static final int MAX_BODY_SHAKE = 150;
    public static final int MIN_CAMERA_SHAKE = 0;
    public static final int MAX_CAMERA_SHAKE = 100;
    public static final int MIN_PARTICLE_DENSITY = 0;
    public static final int MAX_PARTICLE_DENSITY = 200;
    public static final int MIN_CLONE_VAT_DURATION_SECONDS = 10;
    public static final int MAX_CLONE_VAT_DURATION_SECONDS = 300;
    public static final double MIN_EGG_CRACK_SPEED = 0.25;
    public static final double MAX_EGG_CRACK_SPEED = 5.0;
    public static final double MIN_EGG_SIPHON_SPEED = 0.25;
    public static final double MAX_EGG_SIPHON_SPEED = 4.0;
    public static final double MIN_EGG_DISSOLVE_SPEED = 0.25;
    public static final double MAX_EGG_DISSOLVE_SPEED = 10.0;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile BioSpliceConfig instance = new BioSpliceConfig();

    public enum Preset {
        CINEMATIC("Cinematic", 0.6, 1.0, 0.8, 0.8, 0.75, 0.7, 0.75, 5, 100, 50, 125),
        BALANCED("Balanced", 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 3, 100, 35, 100),
        SNAPPY("Snappy", 2.0, 1.5, 1.5, 1.5, 1.5, 1.5, 1.5, 2, 75, 20, 75),
        COMFORT("Comfort", 1.2, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 3, 30, 0, 50),
        CUSTOM("Custom", 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 3, 100, 35, 100);

        private final String displayName;
        private final double overallSpeed;
        private final double scaleSpeed;
        private final double limbsSpeed;
        private final double torsoSpeed;
        private final double bodyFeaturesSpeed;
        private final double headSpeed;
        private final double headFeaturesSpeed;
        private final int timeoutMinutes;
        private final int bodyShake;
        private final int cameraShake;
        private final int particleDensity;

        Preset(
                String displayName,
                double overallSpeed,
                double scaleSpeed,
                double limbsSpeed,
                double torsoSpeed,
                double bodyFeaturesSpeed,
                double headSpeed,
                double headFeaturesSpeed,
                int timeoutMinutes,
                int bodyShake,
                int cameraShake,
                int particleDensity
        ) {
            this.displayName = displayName;
            this.overallSpeed = overallSpeed;
            this.scaleSpeed = scaleSpeed;
            this.limbsSpeed = limbsSpeed;
            this.torsoSpeed = torsoSpeed;
            this.bodyFeaturesSpeed = bodyFeaturesSpeed;
            this.headSpeed = headSpeed;
            this.headFeaturesSpeed = headFeaturesSpeed;
            this.timeoutMinutes = timeoutMinutes;
            this.bodyShake = bodyShake;
            this.cameraShake = cameraShake;
            this.particleDensity = particleDensity;
        }

        public String displayName() {
            return displayName;
        }

        public double overallSpeed() {
            return overallSpeed;
        }

        public double scaleSpeed() {
            return scaleSpeed;
        }

        public double limbsSpeed() {
            return limbsSpeed;
        }

        public double torsoSpeed() {
            return torsoSpeed;
        }

        public double bodyFeaturesSpeed() {
            return bodyFeaturesSpeed;
        }

        public double headSpeed() {
            return headSpeed;
        }

        public double headFeaturesSpeed() {
            return headFeaturesSpeed;
        }

        public int timeoutMinutes() {
            return timeoutMinutes;
        }

        public int bodyShake() {
            return bodyShake;
        }

        public int cameraShake() {
            return cameraShake;
        }

        public int particleDensity() {
            return particleDensity;
        }

        public double eggCrackSpeed() {
            return switch (this) {
                case CINEMATIC -> 0.75;
                case BALANCED, CUSTOM -> 1.0;
                case SNAPPY -> 1.75;
                case COMFORT -> 2.5;
            };
        }

        public double eggSiphonSpeed() {
            return switch (this) {
                case CINEMATIC -> 0.75;
                case BALANCED, CUSTOM -> 1.0;
                case SNAPPY -> 1.75;
                case COMFORT -> 2.0;
            };
        }

        public double eggDissolveSpeed() {
            return switch (this) {
                case CINEMATIC -> 0.75;
                case BALANCED, CUSTOM -> 1.0;
                case SNAPPY -> 2.0;
                case COMFORT -> 2.5;
            };
        }

        private static final Preset[] SELECTABLE = {CINEMATIC, BALANCED, SNAPPY, COMFORT};

        public Preset nextSelectable() {
            for (int i = 0; i < SELECTABLE.length; i++) {
                if (SELECTABLE[i] == this) {
                    return SELECTABLE[(i + 1) % SELECTABLE.length];
                }
            }
            return CINEMATIC;
        }

        public Preset prevSelectable() {
            for (int i = 0; i < SELECTABLE.length; i++) {
                if (SELECTABLE[i] == this) {
                    return SELECTABLE[(i - 1 + SELECTABLE.length) % SELECTABLE.length];
                }
            }
            return COMFORT;
        }
    }

    public enum FiguraRevealMode {
        CPU_QUAD_CLIP("CPU Quad Clip"),
        GPU_SHADER_CLIP("GPU Shader Clip");

        private final String displayName;

        FiguraRevealMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public FiguraRevealMode next() {
            return this == CPU_QUAD_CLIP ? GPU_SHADER_CLIP : CPU_QUAD_CLIP;
        }
    }

    public Preset preset = Preset.BALANCED;
    public double overallSpeedMultiplier = 1.0;
    public double lockingStageSpeed = 1.0;
    public double scaleStageSpeed = 1.0;
    public double limbsStageSpeed = 1.0;
    public double torsoStageSpeed = 1.0;
    public double bodyFeaturesStageSpeed = 1.0;
    public double headStageSpeed = 1.0;
    public double headFeaturesStageSpeed = 1.0;
    public double finalizeStageSpeed = 1.0;
    public double paintSubPhaseSpeed = 1.0;
    public double resizeSubPhaseSpeed = 1.0;
    public double carveSubPhaseSpeed = 1.0;
    public int safetyTimeoutMinutes = 3;
    public int bodyShakeIntensity = 100;
    public int cameraShakeIntensity = 35;
    public int particleDensity = 100;
    public boolean showStageLabelInHud = true;
    public boolean enableLiquidPulses = true;
    public boolean enablePodCommentary = true;
    public boolean enableVisionTransitions = true;
    public boolean enablePodAcoustics = true;
    public boolean enableAcclimationEffect = true;
    public boolean autoThirdPersonInPod = false;
    public int cloneVatDurationSeconds = 60;
    public double traitSpliceSpeed = 1.0;
    public enum VisionShaderMode {
        FULL_SHADER("Full Shader"),
        HUD_OVERLAY_ONLY("HUD Overlay Only"),
        OFF("Off");

        private final String displayName;

        VisionShaderMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public VisionShaderMode next() {
            return switch (this) {
                case FULL_SHADER -> HUD_OVERLAY_ONLY;
                case HUD_OVERLAY_ONLY -> OFF;
                case OFF -> FULL_SHADER;
            };
        }
    }

    public FiguraRevealMode figuraRevealMode = FiguraRevealMode.CPU_QUAD_CLIP;
    public VisionShaderMode visionShaderMode = VisionShaderMode.FULL_SHADER;
    public double headShakeIntensity = 0.75;
    public int baseTrainingTicks = TraitDurationMath.DEFAULT_BASE_TRAINING_TICKS;
    public double physicalTimeMultiplier = 1.0;
    public double survivalTimeMultiplier = 1.0;
    public double mobilityTimeMultiplier = 1.0;
    public double combatTimeMultiplier = 1.0;
    public double sensesSocialTimeMultiplier = 1.0;

    public static BioSpliceConfig get() {
        return instance;
    }

    public static void set(BioSpliceConfig config) {
        instance = config.copy();
    }

    public static Path defaultPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("biosplice.json");
    }

    public static BioSpliceConfig load() {
        BioSpliceConfig loaded = load(defaultPath());
        instance = loaded;
        return loaded;
    }

    public static BioSpliceConfig load(Path path) {
        if (!Files.exists(path)) {
            BioSpliceConfig defaults = new BioSpliceConfig();
            defaults.clampAll();
            save(defaults, path);
            return defaults;
        }
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            BioSpliceConfig parsed = GSON.fromJson(raw, BioSpliceConfig.class);
            if (!(parsed instanceof BioSpliceConfig)) {
                parsed = new BioSpliceConfig();
            }
            parsed.clampAll();
            return parsed;
        } catch (IOException | JsonParseException e) {
            BioSpliceMod.LOGGER.warn("Failed to read BioSplice config at {}, using defaults", path, e);
            BioSpliceConfig defaults = new BioSpliceConfig();
            defaults.clampAll();
            return defaults;
        }
    }

    public static void save() {
        save(instance, defaultPath());
    }

    public static void save(BioSpliceConfig config, Path path) {
        BioSpliceConfig snapshot = config.copy();
        try {
            Path dir = path.getParent() instanceof Path parent ? parent : Path.of(".");
            Files.createDirectories(dir);
            Path tmp = Files.createTempFile(dir, "biosplice-", ".tmp");
            boolean moved = false;
            try {
                Files.writeString(tmp, GSON.toJson(snapshot), StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
                }
                moved = true;
            } finally {
                if (!moved) {
                    try {
                        Files.deleteIfExists(tmp);
                    } catch (IOException ignored) {
                    }
                }
            }
        } catch (IOException e) {
            BioSpliceMod.LOGGER.warn("Failed to save BioSplice config to {}", path, e);
        }
    }

    public BioSpliceConfig copy() {
        BioSpliceConfig copy = new BioSpliceConfig();
        copy.preset = this.preset;
        copy.overallSpeedMultiplier = this.overallSpeedMultiplier;
        copy.lockingStageSpeed = this.lockingStageSpeed;
        copy.scaleStageSpeed = this.scaleStageSpeed;
        copy.limbsStageSpeed = this.limbsStageSpeed;
        copy.torsoStageSpeed = this.torsoStageSpeed;
        copy.bodyFeaturesStageSpeed = this.bodyFeaturesStageSpeed;
        copy.headStageSpeed = this.headStageSpeed;
        copy.headFeaturesStageSpeed = this.headFeaturesStageSpeed;
        copy.finalizeStageSpeed = this.finalizeStageSpeed;
        copy.paintSubPhaseSpeed = this.paintSubPhaseSpeed;
        copy.resizeSubPhaseSpeed = this.resizeSubPhaseSpeed;
        copy.carveSubPhaseSpeed = this.carveSubPhaseSpeed;
        copy.safetyTimeoutMinutes = this.safetyTimeoutMinutes;
        copy.bodyShakeIntensity = this.bodyShakeIntensity;
        copy.cameraShakeIntensity = this.cameraShakeIntensity;
        copy.particleDensity = this.particleDensity;
        copy.showStageLabelInHud = this.showStageLabelInHud;
        copy.enableLiquidPulses = this.enableLiquidPulses;
        copy.enablePodCommentary = this.enablePodCommentary;
        copy.enableVisionTransitions = this.enableVisionTransitions;
        copy.enablePodAcoustics = this.enablePodAcoustics;
        copy.enableAcclimationEffect = this.enableAcclimationEffect;
        copy.autoThirdPersonInPod = this.autoThirdPersonInPod;
        copy.cloneVatDurationSeconds = this.cloneVatDurationSeconds;
        copy.traitSpliceSpeed = this.traitSpliceSpeed;
        copy.eggCrackSpeedMultiplier = this.eggCrackSpeedMultiplier;
        copy.eggSiphonSpeedMultiplier = this.eggSiphonSpeedMultiplier;
        copy.eggDissolveSpeedMultiplier = this.eggDissolveSpeedMultiplier;
        copy.figuraRevealMode = this.figuraRevealMode;
        copy.visionShaderMode = this.visionShaderMode;
        copy.headShakeIntensity = this.headShakeIntensity;
        copy.baseTrainingTicks = this.baseTrainingTicks;
        copy.physicalTimeMultiplier = this.physicalTimeMultiplier;
        copy.survivalTimeMultiplier = this.survivalTimeMultiplier;
        copy.mobilityTimeMultiplier = this.mobilityTimeMultiplier;
        copy.combatTimeMultiplier = this.combatTimeMultiplier;
        copy.sensesSocialTimeMultiplier = this.sensesSocialTimeMultiplier;
        copy.clampAll();
        return copy;
    }

    public void applyPreset(Preset target) {
        Preset resolved = target;
        this.preset = resolved;
        if (resolved == Preset.CUSTOM) {
            clampAll();
            return;
        }
        this.overallSpeedMultiplier = resolved.overallSpeed();
        this.lockingStageSpeed = 1.0;
        this.scaleStageSpeed = resolved.scaleSpeed();
        this.limbsStageSpeed = resolved.limbsSpeed();
        this.torsoStageSpeed = resolved.torsoSpeed();
        this.bodyFeaturesStageSpeed = resolved.bodyFeaturesSpeed();
        this.headStageSpeed = resolved.headSpeed();
        this.headFeaturesStageSpeed = resolved.headFeaturesSpeed();
        this.finalizeStageSpeed = 1.0;
        this.paintSubPhaseSpeed = 1.0;
        this.resizeSubPhaseSpeed = 1.0;
        this.carveSubPhaseSpeed = 1.0;
        this.safetyTimeoutMinutes = resolved.timeoutMinutes();
        this.bodyShakeIntensity = resolved.bodyShake();
        this.cameraShakeIntensity = resolved.cameraShake();
        this.particleDensity = resolved.particleDensity();
        this.eggCrackSpeedMultiplier = resolved.eggCrackSpeed();
        this.eggSiphonSpeedMultiplier = resolved.eggSiphonSpeed();
        this.eggDissolveSpeedMultiplier = resolved.eggDissolveSpeed();
        if (resolved == Preset.COMFORT) {
            this.enableVisionTransitions = false;
            this.enableAcclimationEffect = false;
        } else if (resolved == Preset.SNAPPY) {
            this.enableVisionTransitions = true;
            this.enableAcclimationEffect = false;
        } else {
            this.enableVisionTransitions = true;
            this.enableAcclimationEffect = true;
        }
        clampAll();
    }

    public Preset detectPreset() {
        for (Preset candidate : Preset.values()) {
            if (candidate == Preset.CUSTOM) {
                continue;
            }
            if (approx(overallSpeedMultiplier, candidate.overallSpeed())
                    && approx(lockingStageSpeed, 1.0)
                    && approx(scaleStageSpeed, candidate.scaleSpeed())
                    && approx(limbsStageSpeed, candidate.limbsSpeed())
                    && approx(torsoStageSpeed, candidate.torsoSpeed())
                    && approx(bodyFeaturesStageSpeed, candidate.bodyFeaturesSpeed())
                    && approx(headStageSpeed, candidate.headSpeed())
                    && approx(headFeaturesStageSpeed, candidate.headFeaturesSpeed())
                    && approx(finalizeStageSpeed, 1.0)
                    && approx(paintSubPhaseSpeed, 1.0)
                    && approx(resizeSubPhaseSpeed, 1.0)
                    && approx(carveSubPhaseSpeed, 1.0)
                    && safetyTimeoutMinutes == candidate.timeoutMinutes()
                    && bodyShakeIntensity == candidate.bodyShake()
                    && cameraShakeIntensity == candidate.cameraShake()
                    && particleDensity == candidate.particleDensity()
                    && approx(eggCrackSpeedMultiplier, candidate.eggCrackSpeed())
                    && approx(eggSiphonSpeedMultiplier, candidate.eggSiphonSpeed())
                    && approx(eggDissolveSpeedMultiplier, candidate.eggDissolveSpeed())) {
                return candidate;
            }
        }
        return Preset.CUSTOM;
    }

    public void clampAll() {
        if (!(preset instanceof Preset)) {
            preset = Preset.BALANCED;
        }
        if (!(figuraRevealMode instanceof FiguraRevealMode)) {
            figuraRevealMode = FiguraRevealMode.CPU_QUAD_CLIP;
        }
        overallSpeedMultiplier = clampDouble(overallSpeedMultiplier, MIN_OVERALL_SPEED, MAX_OVERALL_SPEED, 1.0);
        lockingStageSpeed = clampDouble(lockingStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        scaleStageSpeed = clampDouble(scaleStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        limbsStageSpeed = clampDouble(limbsStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        torsoStageSpeed = clampDouble(torsoStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        bodyFeaturesStageSpeed = clampDouble(bodyFeaturesStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        headStageSpeed = clampDouble(headStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        headFeaturesStageSpeed = clampDouble(headFeaturesStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        finalizeStageSpeed = clampDouble(finalizeStageSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        paintSubPhaseSpeed = clampDouble(paintSubPhaseSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        resizeSubPhaseSpeed = clampDouble(resizeSubPhaseSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        carveSubPhaseSpeed = clampDouble(carveSubPhaseSpeed, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        safetyTimeoutMinutes = clampInt(safetyTimeoutMinutes, MIN_TIMEOUT_MINUTES, MAX_TIMEOUT_MINUTES);
        bodyShakeIntensity = clampInt(bodyShakeIntensity, MIN_BODY_SHAKE, MAX_BODY_SHAKE);
        cameraShakeIntensity = clampInt(cameraShakeIntensity, MIN_CAMERA_SHAKE, MAX_CAMERA_SHAKE);
        particleDensity = clampInt(particleDensity, MIN_PARTICLE_DENSITY, MAX_PARTICLE_DENSITY);
        cloneVatDurationSeconds = clampInt(cloneVatDurationSeconds, MIN_CLONE_VAT_DURATION_SECONDS, MAX_CLONE_VAT_DURATION_SECONDS);
        if (!(visionShaderMode instanceof VisionShaderMode)) {
            visionShaderMode = VisionShaderMode.FULL_SHADER;
        }
        traitSpliceSpeed = clampDouble(traitSpliceSpeed, MIN_OVERALL_SPEED, MAX_OVERALL_SPEED, 1.0);
        eggCrackSpeedMultiplier = clampDouble(eggCrackSpeedMultiplier, MIN_EGG_CRACK_SPEED, MAX_EGG_CRACK_SPEED, 1.0);
        eggSiphonSpeedMultiplier = clampDouble(eggSiphonSpeedMultiplier, MIN_EGG_SIPHON_SPEED, MAX_EGG_SIPHON_SPEED, 1.0);
        eggDissolveSpeedMultiplier = clampDouble(eggDissolveSpeedMultiplier, MIN_EGG_DISSOLVE_SPEED, MAX_EGG_DISSOLVE_SPEED, 1.0);
        headShakeIntensity = clampDouble(headShakeIntensity, 0.0, 1.0, 0.75);
        baseTrainingTicks = clampInt(baseTrainingTicks, TraitDurationMath.MIN_TRAINING_TICKS, TraitDurationMath.MAX_TRAINING_TICKS);
        physicalTimeMultiplier = clampDouble(physicalTimeMultiplier, 0.1, 10.0, 1.0);
        survivalTimeMultiplier = clampDouble(survivalTimeMultiplier, 0.1, 10.0, 1.0);
        mobilityTimeMultiplier = clampDouble(mobilityTimeMultiplier, 0.1, 10.0, 1.0);
        combatTimeMultiplier = clampDouble(combatTimeMultiplier, 0.1, 10.0, 1.0);
        sensesSocialTimeMultiplier = clampDouble(sensesSocialTimeMultiplier, 0.1, 10.0, 1.0);
        preset = detectPreset();
    }

    public double eggCrackSpeedMultiplier = 1.0;
    public double eggSiphonSpeedMultiplier = 1.0;
    public double eggDissolveSpeedMultiplier = 1.0;

    public double effectiveTraitSpliceSpeed() {
        return Math.max(0.10, Math.min(8.0, overallSpeedMultiplier * traitSpliceSpeed));
    }

    public double categoryTimeMultiplier(TraitCategory category) {
        return switch (category) {
            case PHYSICAL -> physicalTimeMultiplier;
            case SURVIVAL -> survivalTimeMultiplier;
            case MOBILITY -> mobilityTimeMultiplier;
            case COMBAT -> combatTimeMultiplier;
            case SENSES_SOCIAL -> sensesSocialTimeMultiplier;
        };
    }

    public int cloneVatDurationTicks() {
        return clampInt(cloneVatDurationSeconds, MIN_CLONE_VAT_DURATION_SECONDS, MAX_CLONE_VAT_DURATION_SECONDS) * 20;
    }

    public int scaleParticleCount(int baseCount, double roll01) {
        if (baseCount <= 0) {
            return 0;
        }
        int density = clampInt(particleDensity, MIN_PARTICLE_DENSITY, MAX_PARTICLE_DENSITY);
        if (density == 0) {
            return 0;
        }
        if (density == 100) {
            return baseCount;
        }
        double exact = baseCount * (density / 100.0);
        int whole = (int) Math.floor(exact);
        double frac = exact - whole;
        double safeRoll = Double.isFinite(roll01) ? Math.max(0.0, Math.min(0.999999, roll01)) : 0.5;
        return whole + (safeRoll < frac ? 1 : 0);
    }

    public int safetyTimeoutTicks() {
        return clampInt(safetyTimeoutMinutes, MIN_TIMEOUT_MINUTES, MAX_TIMEOUT_MINUTES) * 60 * 20;
    }

    public double effectiveStageSpeed(double stageMultiplier) {
        double safeOverall = clampDouble(overallSpeedMultiplier, MIN_OVERALL_SPEED, MAX_OVERALL_SPEED, 1.0);
        double safeStage = clampDouble(stageMultiplier, MIN_STAGE_SPEED, MAX_STAGE_SPEED, 1.0);
        return safeOverall * safeStage;
    }

    private static double clampDouble(double val, double min, double max, double fallback) {
        if (!Double.isFinite(val)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, val));
    }

    private static int clampInt(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    private static boolean approx(double a, double b) {
        return Math.abs(a - b) < 1e-4;
    }
}
