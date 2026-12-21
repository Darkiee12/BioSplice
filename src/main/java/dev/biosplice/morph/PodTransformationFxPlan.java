package dev.biosplice.morph;

import java.util.Locale;

public final class PodTransformationFxPlan {
    public static final int ABORT_DURATION_TICKS = 30;
    public static final int ABORT_NAUSEA_TICKS = 60;
    public static final double ABORT_EJECT_SPEED = 0.58;

    private PodTransformationFxPlan() {
    }

    public record PulseArrivalSample(float arrivalFlash, float skinWaveKick) {
        public static final PulseArrivalSample NONE = new PulseArrivalSample(0.0f, 0.0f);
    }

    public static PulseArrivalSample evaluatePulseArrival(float pulsePos, float headFrac, boolean injecting) {
        if (!injecting || headFrac < 0.45f) {
            return PulseArrivalSample.NONE;
        }
        float safePos = wrap01(pulsePos);
        float safeFrac = clamp01(headFrac);
        float maxFlash = 0.0f;
        for (int k = 0; k < 3; k++) {
            float p = wrap01(safePos + k / 3.0f);
            float distToTip = 1.0f - p;
            if (distToTip < 0.14f) {
                float local = 1.0f - (distToTip / 0.14f);
                maxFlash = Math.max(maxFlash, local * local);
            } else if (p < 0.06f) {
                float tail = 1.0f - (p / 0.06f);
                maxFlash = Math.max(maxFlash, tail * 0.65f);
            }
        }
        float scaledFlash = clamp01(maxFlash * safeFrac);
        float kick = scaledFlash * 0.042f;
        return new PulseArrivalSample(scaledFlash, kick);
    }

    public sealed interface SubdermalPattern permits SubdermalPattern.OrganicVeins, SubdermalPattern.SyntheticHexGrid {
        record OrganicVeins(int branchCount) implements SubdermalPattern {
        }

        record SyntheticHexGrid(int gridDensity) implements SubdermalPattern {
        }
    }

    public record SubdermalCreepSample(
            boolean active,
            SubdermalPattern pattern,
            float leadFront,
            float bandWidth,
            float glowAlpha,
            int colorArgb
    ) {
        public static final SubdermalCreepSample INACTIVE = new SubdermalCreepSample(
                false,
                new SubdermalPattern.OrganicVeins(4),
                0.0f,
                0.0f,
                0.0f,
                0
        );
    }

    public static SubdermalCreepSample evaluateSubdermalCreep(
            MorphPhase phase,
            String mobPath,
            float activeSkinProgress,
            int speciesArgb,
            float pulseFlash
    ) {
        if (phase == null || !phase.isActivelyMorphing() || activeSkinProgress <= 0.02f || activeSkinProgress >= 0.98f) {
            return SubdermalCreepSample.INACTIVE;
        }
        String norm = normalize(mobPath);
        boolean synthetic = isSyntheticSpecies(norm);
        SubdermalPattern pattern = synthetic
                ? new SubdermalPattern.SyntheticHexGrid(6)
                : new SubdermalPattern.OrganicVeins(5);
        float leadFront = clamp01(activeSkinProgress + 0.12f);
        float bandWidth = synthetic ? 0.16f : 0.14f;
        float envelope = (float) Math.sin(clamp01(activeSkinProgress) * Math.PI);
        float glowAlpha = clamp01((0.36f + 0.34f * envelope + 0.25f * clamp01(pulseFlash)));
        int baseRgb = synthetic ? 0x0038BDF8 : (speciesArgb & 0x00FFFFFF);
        if (baseRgb == 0) {
            baseRgb = 0x0022D3EE;
        }
        int alphaByte = Math.clamp(Math.round(glowAlpha * 235.0f), 0, 255);
        int argb = (alphaByte << 24) | baseRgb;
        return new SubdermalCreepSample(true, pattern, leadFront, bandWidth, glowAlpha, argb);
    }

    public record ZeroGSuspensionSample(float liftBlocks, float bobBlocks, boolean hoveringSpecies) {
        public static final ZeroGSuspensionSample GROUNDED = new ZeroGSuspensionSample(0.0f, 0.0f, false);

        public float totalOffsetBlocks() {
            return liftBlocks + bobBlocks;
        }
    }

    public static ZeroGSuspensionSample evaluateZeroGSuspension(
            MorphPhase phase,
            TransformStage stage,
            float scaleProgress,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            String mobPath,
            float timeTicks
    ) {
        if (phase == null || phase == MorphPhase.IDLE || phase == MorphPhase.FAILED || phase == MorphPhase.MORPHED) {
            return ZeroGSuspensionSample.GROUNDED;
        }
        boolean hovering = isHoveringSpecies(normalize(mobPath));
        float rise = smoothstep(clamp01(scaleProgress * 1.35f));
        float settle;
        if (phase == MorphPhase.STABILIZING) {
            settle = hovering ? 0.55f : 0.0f;
        } else if (phase == MorphPhase.NEURAL_LOCK || headProgress > 0.35f) {
            float dropP = clamp01((headProgress - 0.35f) / 0.65f);
            settle = hovering ? (1.0f - 0.35f * smoothstep(dropP)) : (1.0f - smoothstep(dropP));
        } else {
            settle = 1.0f;
        }
        float stageBoost = (stage == TransformStage.SCALE || stage == TransformStage.LIMBS || stage == TransformStage.TORSO || stage == TransformStage.BODY_FEATURES)
                ? 1.0f
                : 0.72f;
        float envelope = clamp01(rise * settle * stageBoost);
        if (envelope <= 0.005f) {
            return new ZeroGSuspensionSample(0.0f, 0.0f, hovering);
        }
        float baseLift = (0.34f + 0.10f * clamp01(torsoProgress)) * envelope;
        float bob = (float) Math.sin(timeTicks * 0.13f + limbsProgress * 2.0f) * 0.045f * envelope;
        return new ZeroGSuspensionSample(baseLift, bob, hovering);
    }

    public record ReflexTwitchSample(
            boolean active,
            float handFlexRad,
            float headTiltRad,
            float appendageSpasmRad
    ) {
        public static final ReflexTwitchSample STILL = new ReflexTwitchSample(false, 0.0f, 0.0f, 0.0f);
    }

    public static ReflexTwitchSample evaluateReflexTwitch(
            MorphPhase phase,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            float timeTicks
    ) {
        if (phase == null || !phase.isActivelyMorphing()) {
            return ReflexTwitchSample.STILL;
        }
        float handoffImpulse = Math.max(
                handoffSpike(limbsProgress, 0.08f),
                Math.max(handoffSpike(torsoProgress, 0.08f), handoffSpike(headProgress, 0.08f))
        );
        float periodicBeat = (float) Math.pow(Math.max(0.0, Math.sin(timeTicks * 0.37f) * Math.sin(timeTicks * 1.13f)), 6.0);
        float amp = clamp01(handoffImpulse * 0.95f + periodicBeat * 0.55f);
        if (amp <= 0.04f) {
            return ReflexTwitchSample.STILL;
        }
        float signA = (float) Math.sin(timeTicks * 2.7f);
        float signB = (float) Math.cos(timeTicks * 3.1f + 1.2f);
        float handFlex = signA * 0.24f * amp;
        float headTilt = signB * 0.14f * amp;
        float appendage = (float) Math.sin(timeTicks * 4.3f) * 0.32f * amp;
        return new ReflexTwitchSample(true, handFlex, headTilt, appendage);
    }

    public enum EcgArchetype {
        HUMAN_BASELINE(72.0f, 0xFF22D3EE),
        RAPID_INSECT(165.0f, 0xFFFACC15),
        HEAVY_GOLEM(42.0f, 0xFF94A3B8),
        ERRATIC_ELEMENTAL(138.0f, 0xFFF97316),
        AQUATIC_STEADY(58.0f, 0xFF38BDF8),
        AGILE_PREDATOR(112.0f, 0xFF4ADE80);

        private final float nativeBpm;
        private final int traceArgb;

        EcgArchetype(float nativeBpm, int traceArgb) {
            this.nativeBpm = nativeBpm;
            this.traceArgb = traceArgb;
        }

        public float nativeBpm() {
            return nativeBpm;
        }

        public int traceArgb() {
            return traceArgb;
        }
    }

    public static EcgArchetype classifyEcg(String mobPath) {
        String norm = normalize(mobPath);
        if (norm.isEmpty() || norm.equals("human") || norm.equals("player")) {
            return EcgArchetype.HUMAN_BASELINE;
        }
        if (containsAny(norm, "bee", "bat", "silverfish", "endermite", "spider", "vex", "allay", "parrot", "chicken", "rabbit", "butterfree", "beedrill", "yanma", "joltik", "scizor")) {
            return EcgArchetype.RAPID_INSECT;
        }
        if (containsAny(norm, "golem", "ravager", "warden", "snorlax", "steelix", "aggron", "regirock", "registeel", "regice", "turtle", "sniffer")) {
            return EcgArchetype.HEAVY_GOLEM;
        }
        if (containsAny(norm, "blaze", "breeze", "ghast", "magma", "slime", "enderman", "creeper", "phantom", "flareon", "jolteon", "glaceon", "rotom", "gastly", "haunter", "gengar")) {
            return EcgArchetype.ERRATIC_ELEMENTAL;
        }
        if (containsAny(norm, "squid", "guardian", "axolotl", "dolphin", "cod", "salmon", "pufferfish", "frog", "tadpole", "vaporeon", "magikarp", "gyarados", "lapras")) {
            return EcgArchetype.AQUATIC_STEADY;
        }
        return EcgArchetype.AGILE_PREDATOR;
    }

    public static float blendedBpm(EcgArchetype target, float morphProgress) {
        EcgArchetype safe = target != null ? target : EcgArchetype.HUMAN_BASELINE;
        float p = clamp01(morphProgress);
        return EcgArchetype.HUMAN_BASELINE.nativeBpm() * (1.0f - p) + safe.nativeBpm() * p;
    }

    public static float sampleEcgVoltage(EcgArchetype target, float morphProgress, float timeSec) {
        float bpm = blendedBpm(target, morphProgress);
        float period = 60.0f / Math.max(20.0f, bpm);
        float phase = wrap01(timeSec / period);
        float pWave = 0.16f * gaussian(phase, 0.16f, 0.032f);
        float qDip = -0.18f * gaussian(phase, 0.27f, 0.012f);
        float rSpike = 1.00f * gaussian(phase, 0.30f, 0.014f);
        float sDip = -0.28f * gaussian(phase, 0.33f, 0.015f);
        float tWave = 0.28f * gaussian(phase, 0.54f, 0.055f);
        float jitter = (target == EcgArchetype.ERRATIC_ELEMENTAL)
                ? (float) Math.sin(timeSec * 29.0f) * 0.12f * clamp01(morphProgress)
                : 0.0f;
        return Math.clamp(pWave + qDip + rSpike + sDip + tWave + jitter, -0.6f, 1.15f);
    }

    public sealed interface ElementalReaction permits
            ElementalReaction.None,
            ElementalReaction.FrostCreep,
            ElementalReaction.HeatEmbers,
            ElementalReaction.StaticArcs,
            ElementalReaction.EndPortalMotes {
        record None() implements ElementalReaction {
        }

        record FrostCreep(float intensity, int frostArgb) implements ElementalReaction {
        }

        record HeatEmbers(float intensity, int emberArgb) implements ElementalReaction {
        }

        record StaticArcs(float intensity, int arcArgb) implements ElementalReaction {
        }

        record EndPortalMotes(float intensity, int moteArgb) implements ElementalReaction {
        }
    }

    public static ElementalReaction classifyElementalReaction(MorphPhase phase, String mobPath, float anatomyProgress) {
        if (phase == null || !phase.isActivelyMorphing() || anatomyProgress <= 0.10f) {
            return new ElementalReaction.None();
        }
        String norm = normalize(mobPath);
        float intensity = clamp01((anatomyProgress - 0.10f) / 0.80f);
        if (containsAny(norm, "stray", "snow_golem", "polar_bear", "glaceon", "froslass", "snorunt", "spheal", "avalugg", "cryogonal", "regice", "articuno", "ice")) {
            return new ElementalReaction.FrostCreep(intensity, 0xCCBAE6FD);
        }
        if (containsAny(norm, "blaze", "magma", "strider", "flareon", "charmander", "charmeleon", "charizard", "vulpix", "growlithe", "cyndaquil", "torchic", "chimchar", "scorbunny", "moltres", "fire")) {
            return new ElementalReaction.HeatEmbers(intensity, 0xEEFB923C);
        }
        if (containsAny(norm, "creeper", "breeze", "jolteon", "pikachu", "raichu", "magnemite", "electabuzz", "zapdos", "shinx", "rotom", "ampharos", "electric")) {
            return new ElementalReaction.StaticArcs(intensity, 0xEE38BDF8);
        }
        if (containsAny(norm, "enderman", "shulker", "endermite", "ender", "umbreon", "espeon", "mewtwo", "deoxys")) {
            return new ElementalReaction.EndPortalMotes(intensity, 0xDDC084FC);
        }
        return new ElementalReaction.None();
    }

    public enum MoltingMoteKind {
        FEATHER,
        SCALE,
        FUR_TUFT,
        SKIN_FLAKE
    }

    public record MoltingMoteSample(boolean active, MoltingMoteKind kind, float intensity, float ventPullSpeed) {
        public static final MoltingMoteSample INACTIVE = new MoltingMoteSample(false, MoltingMoteKind.SKIN_FLAKE, 0.0f, 0.0f);
    }

    public static MoltingMoteSample evaluateMoltingMotes(
            MorphPhase phase,
            String mobPath,
            float limbsProgress,
            float torsoProgress
    ) {
        if (phase == null || !phase.isActivelyMorphing()) {
            return MoltingMoteSample.INACTIVE;
        }
        float band = Math.max(
                (float) Math.sin(clamp01(limbsProgress) * Math.PI),
                (float) Math.sin(clamp01(torsoProgress) * Math.PI)
        );
        if (band <= 0.12f) {
            return MoltingMoteSample.INACTIVE;
        }
        String norm = normalize(mobPath);
        MoltingMoteKind kind;
        if (containsAny(norm, "chicken", "parrot", "phantom", "pidgey", "starly", "rowlet", "torchic", "articuno", "zapdos", "moltres")) {
            kind = MoltingMoteKind.FEATHER;
        } else if (containsAny(norm, "guardian", "cod", "salmon", "pufferfish", "turtle", "dragon", "axolotl", "silverfish", "magikarp", "gyarados", "dratini")) {
            kind = MoltingMoteKind.SCALE;
        } else if (containsAny(norm, "wolf", "fox", "cat", "ocelot", "sheep", "cow", "horse", "rabbit", "polar_bear", "panda", "llama", "camel", "goat", "eevee", "flareon", "jolteon", "vaporeon", "glaceon", "umbreon", "espeon", "pikachu")) {
            kind = MoltingMoteKind.FUR_TUFT;
        } else {
            kind = MoltingMoteKind.SKIN_FLAKE;
        }
        return new MoltingMoteSample(true, kind, clamp01(band), 0.045f + 0.035f * band);
    }

    public record AcousticCalibrationSample(
            boolean active,
            float ringRadius,
            float secondaryRadius,
            float alpha,
            boolean triggerVocalCry
    ) {
        public static final AcousticCalibrationSample INACTIVE = new AcousticCalibrationSample(false, 0.0f, 0.0f, 0.0f, false);
    }

    public static AcousticCalibrationSample evaluateAcousticRing(
            MorphPhase phase,
            float headProgress,
            float prevHeadProgress,
            float timeTicks
    ) {
        if (phase == null || !phase.isActivelyMorphing() || headProgress < 0.52f || headProgress > 0.98f) {
            return AcousticCalibrationSample.INACTIVE;
        }
        float localP = clamp01((headProgress - 0.52f) / 0.46f);
        float cycle = wrap01(timeTicks * 0.085f);
        float cycle2 = wrap01(cycle + 0.5f);
        float ringRadius = 0.24f + cycle * 0.68f;
        float secondaryRadius = 0.24f + cycle2 * 0.68f;
        float env = (float) Math.sin(localP * Math.PI);
        float alpha = clamp01(env * (1.0f - cycle * 0.72f) * 0.85f);
        boolean triggerCry = prevHeadProgress < 0.76f && headProgress >= 0.76f;
        return new AcousticCalibrationSample(true, ringRadius, secondaryRadius, alpha, triggerCry);
    }

    public static AcousticCalibrationSample evaluateAcousticRingVisual(
            MorphPhase phase,
            float headProgress,
            int tickCount
    ) {
        return evaluateAcousticRing(phase, headProgress, headProgress, tickCount);
    }

    public record EmergencyAbortSample(
            boolean active,
            float progress,
            float alarmFlash,
            float reverseDissolve,
            float cuffSparkIntensity
    ) {
        public static final EmergencyAbortSample INACTIVE = new EmergencyAbortSample(false, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    public static EmergencyAbortSample evaluateEmergencyAbort(int abortTicksRemaining) {
        if (abortTicksRemaining <= 0) {
            return EmergencyAbortSample.INACTIVE;
        }
        float progress = clamp01(1.0f - (abortTicksRemaining / (float) ABORT_DURATION_TICKS));
        float strobe = 0.5f + 0.5f * (float) Math.sin(progress * Math.PI * 10.0);
        float alarmFlash = clamp01((1.0f - progress * 0.55f) * (0.45f + 0.55f * strobe));
        float reverseDissolve = clamp01(1.0f - smoothstep(progress));
        float sparks = clamp01((1.0f - progress) * 1.15f);
        return new EmergencyAbortSample(true, progress, alarmFlash, reverseDissolve, sparks);
    }

    private static boolean isSyntheticSpecies(String norm) {
        return containsAny(norm, "golem", "guardian", "shulker", "breeze", "vex", "allay", "magnemite", "magneton", "porygon", "metang", "metagross", "registeel", "rotom", "klink", "genesect");
    }

    private static boolean isHoveringSpecies(String norm) {
        return containsAny(norm, "bee", "blaze", "breeze", "bat", "phantom", "ghast", "allay", "vex", "parrot", "wither", "butterfree", "beedrill", "gastly", "haunter", "magnemite", "rotom");
    }

    private static float handoffSpike(float progress, float width) {
        if (progress <= 0.001f || progress >= width) {
            return 0.0f;
        }
        float x = progress / width;
        return (float) Math.exp(-x * 3.5f);
    }

    private static float gaussian(float x, float mean, float sigma) {
        float d = (x - mean) / sigma;
        return (float) Math.exp(-0.5f * d * d);
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    private static float wrap01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        float m = v % 1.0f;
        return m < 0.0f ? m + 1.0f : m;
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float smoothstep(float x) {
        float c = clamp01(x);
        return c * c * (3.0f - 2.0f * c);
    }
}
