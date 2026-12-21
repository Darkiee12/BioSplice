package dev.biosplice.morph;

import java.util.Locale;
import java.util.Set;

public record MobInteractionProfile(
        boolean leashable,
        SaddleKind saddleKind,
        int maxRiders,
        boolean hasSaddlebag,
        BodyArmorKind bodyArmorKind
) {
    public enum SaddleKind {
        NONE,
        EQUINE,
        STEERABLE
    }

    public enum BodyArmorKind {
        NONE,
        HORSE_ARMOR,
        WOLF_ARMOR
    }

    private static final Set<String> NON_LEASHABLE = Set.of(
            "human", "player", "ender_dragon", "wither", "warden", "elder_guardian",
            "guardian", "bat", "phantom", "vex", "shulker", "blaze", "breeze",
            "ghast", "silverfish", "endermite", "villager", "wandering_trader",
            "pillager", "vindicator", "evoker", "ravager", "witch", "illusioner",
            "creeper", "zombie", "husk", "drowned", "zombie_villager",
            "skeleton", "stray", "bogged", "wither_skeleton", "spider", "cave_spider",
            "enderman", "slime", "magma_cube", "sulfur_cube", "piglin", "piglin_brute",
            "zombified_piglin", "hoglin", "zoglin", "creaking", "armor_stand"
    );

    private static final Set<String> JOCKEY_UNDEAD = Set.of(
            "zombie", "husk", "drowned", "zombie_villager", "zombified_piglin"
    );

    public static final MobInteractionProfile UNLEASHABLE = new MobInteractionProfile(
            false, SaddleKind.NONE, 0, false, BodyArmorKind.NONE
    );
    public static final MobInteractionProfile GENERIC_LEASHABLE = new MobInteractionProfile(
            true, SaddleKind.NONE, 0, false, BodyArmorKind.NONE
    );
    public static final MobInteractionProfile HORSE = new MobInteractionProfile(
            true, SaddleKind.EQUINE, 1, false, BodyArmorKind.HORSE_ARMOR
    );
    public static final MobInteractionProfile DONKEY = new MobInteractionProfile(
            true, SaddleKind.EQUINE, 1, true, BodyArmorKind.NONE
    );
    public static final MobInteractionProfile CAMEL = new MobInteractionProfile(
            true, SaddleKind.EQUINE, 2, true, BodyArmorKind.NONE
    );
    public static final MobInteractionProfile STEERABLE_MOUNT = new MobInteractionProfile(
            true, SaddleKind.STEERABLE, 1, false, BodyArmorKind.NONE
    );
    public static final MobInteractionProfile WOLF = new MobInteractionProfile(
            true, SaddleKind.NONE, 0, false, BodyArmorKind.WOLF_ARMOR
    );

    public boolean canEquipSaddle() {
        return saddleKind != SaddleKind.NONE;
    }

    public boolean isRideable() {
        return maxRiders > 0;
    }

    public boolean canMountWithoutSaddle() {
        return saddleKind == SaddleKind.EQUINE;
    }

    public static boolean canRideAsJockey(String riderMobPath, boolean riderIsBaby, String mountMobPath) {
        if (!riderIsBaby || riderMobPath == null || mountMobPath == null) {
            return false;
        }
        return "chicken".equals(mountMobPath.toLowerCase(Locale.ROOT))
                && JOCKEY_UNDEAD.contains(riderMobPath.toLowerCase(Locale.ROOT));
    }

    public static MobInteractionProfile forMobPath(String mobPath) {
        if (mobPath == null || mobPath.isBlank()) {
            return UNLEASHABLE;
        }
        String normalized = mobPath.toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "horse" -> HORSE;
            case "donkey", "mule" -> DONKEY;
            case "camel" -> CAMEL;
            case "pig", "strider" -> STEERABLE_MOUNT;
            case "wolf" -> WOLF;
            default -> NON_LEASHABLE.contains(normalized) ? UNLEASHABLE : GENERIC_LEASHABLE;
        };
    }
}
