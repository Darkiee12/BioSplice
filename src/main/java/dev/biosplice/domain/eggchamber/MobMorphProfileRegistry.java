package dev.biosplice.domain.eggchamber;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class MobMorphProfileRegistry {
    public static final MobMorphProfile BABY_TURTLE = new MobMorphProfile(
            new TargetMobId("minecraft:turtle"),
            "minecraft:textures/entity/turtle/turtle_baby.png",
            new SpineAndLimbPose(
                    new PartTransform(-1.05f, 0.0f, 0.90f, 0.85f, 1.10f),
                    new PartTransform(0.42f, 0.0f, 1.18f, 0.62f, 1.24f),
                    new PartTransform(-0.85f, 0.52f, 0.82f, 0.58f, 1.35f),
                    new PartTransform(-0.85f, -0.52f, 0.82f, 0.58f, 1.35f),
                    new PartTransform(-0.70f, 0.40f, 0.80f, 0.55f, 1.15f),
                    new PartTransform(-0.70f, -0.40f, 0.80f, 0.55f, 1.15f)
            ),
            new BabyScaleRange(1.00f, 0.34f),
            new AttachedMobPart.GrowingPart(
                    ModelPartId.TURTLE_CARAPACE,
                    new ScaleCurve(0.18f, 0.95f, 0.12f, 1.00f, 0.85f)
            ),
            new FluidPalette(0xD93B8E94, 0xCC245E63, 0xEE89D6CF),
            new EggDimensions(0.1875f, 0.4375f)
    );

    public static final MobMorphProfile BABY_SNIFFER = new MobMorphProfile(
            new TargetMobId("minecraft:sniffer"),
            "minecraft:textures/entity/sniffer/sniffer.png",
            new SpineAndLimbPose(
                    new PartTransform(-0.95f, 0.0f, 1.28f, 0.92f, 1.30f),
                    new PartTransform(0.38f, 0.0f, 1.42f, 1.10f, 1.36f),
                    new PartTransform(-1.10f, 0.20f, 1.25f, 0.62f, 1.25f),
                    new PartTransform(-1.10f, -0.20f, 1.25f, 0.62f, 1.25f),
                    new PartTransform(-1.05f, 0.20f, 1.25f, 0.62f, 1.25f),
                    new PartTransform(-1.05f, -0.20f, 1.25f, 0.62f, 1.25f)
            ),
            new BabyScaleRange(1.00f, 0.45f),
            new AttachedMobPart.GrowingPart(
                    ModelPartId.SNIFFER_MOSS_BACK,
                    new ScaleCurve(0.25f, 0.92f, 0.10f, 1.00f, 1.00f)
            ),
            new FluidPalette(0xD92D8C78, 0xCC6B3A2A, 0xEED9A441),
            new EggDimensions(0.21f, 0.48f)
    );

    public static final MobMorphProfile BABY_GHAST = new MobMorphProfile(
            new TargetMobId("minecraft:happy_ghast"),
            "minecraft:textures/entity/ghast/happy_ghast.png",
            new SpineAndLimbPose(
                    new PartTransform(0.0f, 0.0f, 1.30f, 1.28f, 1.30f),
                    new PartTransform(0.05f, 0.0f, 1.35f, 1.15f, 1.35f),
                    new PartTransform(0.0f, 0.12f, 0.30f, 0.25f, 0.30f),
                    new PartTransform(0.0f, -0.12f, 0.30f, 0.25f, 0.30f),
                    new PartTransform(0.0f, 0.08f, 0.35f, 0.35f, 0.35f),
                    new PartTransform(0.0f, -0.08f, 0.35f, 0.35f, 0.35f)
            ),
            new BabyScaleRange(1.00f, 0.48f),
            new AttachedMobPart.GrowingPart(
                    ModelPartId.GHAST_TENTACLES,
                    new ScaleCurve(0.20f, 0.95f, 0.15f, 1.00f, 0.90f)
            ),
            new FluidPalette(0xD95C768D, 0xCC94A3B8, 0xEEE2E8F0),
            new EggDimensions(0.22f, 0.42f)
    );

    public static final MobMorphProfile TADPOLE = new MobMorphProfile(
            new TargetMobId("minecraft:tadpole"),
            "minecraft:textures/entity/tadpole/tadpole.png",
            new SpineAndLimbPose(
                    new PartTransform(-1.15f, 0.0f, 0.95f, 0.78f, 1.12f),
                    new PartTransform(0.50f, 0.0f, 0.72f, 0.68f, 1.28f),
                    new PartTransform(0.10f, 0.08f, 0.18f, 0.16f, 0.18f),
                    new PartTransform(0.10f, -0.08f, 0.18f, 0.16f, 0.18f),
                    new PartTransform(0.15f, 0.06f, 0.22f, 0.20f, 0.22f),
                    new PartTransform(0.15f, -0.06f, 0.22f, 0.20f, 0.22f)
            ),
            new BabyScaleRange(1.00f, 0.28f),
            new AttachedMobPart.GrowingPart(
                    ModelPartId.TADPOLE_TAIL,
                    new ScaleCurve(0.15f, 0.92f, 0.10f, 1.00f, 0.80f)
            ),
            new FluidPalette(0xD92F9474, 0xCC4D6B2A, 0xEEA3C968),
            new EggDimensions(0.22f, 0.08f)
    );

    private static final Map<TargetMobId, MobMorphProfile> PROFILES;

    static {
        Map<TargetMobId, MobMorphProfile> map = new LinkedHashMap<>();
        map.put(BABY_TURTLE.targetMobId(), BABY_TURTLE);
        map.put(BABY_SNIFFER.targetMobId(), BABY_SNIFFER);
        map.put(BABY_GHAST.targetMobId(), BABY_GHAST);
        map.put(TADPOLE.targetMobId(), TADPOLE);
        PROFILES = Map.copyOf(map);
    }

    private MobMorphProfileRegistry() {}

    public static Optional<MobMorphProfile> find(TargetMobId mobId) {
        return Optional.ofNullable(PROFILES.get(mobId));
    }

    public static Optional<MobMorphProfile> findByString(String rawMobId) {
        return TargetMobId.parse(rawMobId).flatMap(MobMorphProfileRegistry::find);
    }

    public static MobMorphProfile resolveOrDefault(TargetMobId mobId) {
        return find(mobId).orElse(BABY_TURTLE);
    }
}
