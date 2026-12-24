package dev.biosplice.domain.faithfulness;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class JockeyMountingRegistry {
    private JockeyMountingRegistry() {}

    public sealed interface MountAccess permits MountAccess.DirectRightClick, MountAccess.HiddenSaddle {
        enum DirectRightClick implements MountAccess { INSTANCE }
        enum HiddenSaddle implements MountAccess { INSTANCE }
    }

    public record JockeyRule(
            String mountMobId,
            Set<String> allowedRiderMobIds,
            boolean riderMustBeBaby,
            int maxPassengers,
            MountAccess access,
            boolean blockRearPassengerFriendlyFire,
            boolean grantsNautilusBreath
    ) {}

    private static final List<JockeyRule> RULES = List.of(
            new JockeyRule(
                    "minecraft:spider",
                    Set.of("minecraft:skeleton", "minecraft:stray", "minecraft:wither_skeleton"),
                    false,
                    1,
                    MountAccess.DirectRightClick.INSTANCE,
                    false,
                    false
            ),
            new JockeyRule(
                    "minecraft:chicken",
                    Set.of(
                            "minecraft:zombie",
                            "minecraft:zombie_villager",
                            "minecraft:husk",
                            "minecraft:drowned",
                            "minecraft:zombified_piglin",
                            "minecraft:villager"
                    ),
                    true,
                    1,
                    MountAccess.DirectRightClick.INSTANCE,
                    false,
                    false
            ),
            new JockeyRule(
                    "minecraft:horse",
                    Set.of("minecraft:zombie"),
                    false,
                    1,
                    MountAccess.HiddenSaddle.INSTANCE,
                    false,
                    false
            ),
            new JockeyRule(
                    "minecraft:zombie_horse",
                    Set.of("minecraft:zombie"),
                    false,
                    1,
                    MountAccess.HiddenSaddle.INSTANCE,
                    false,
                    false
            ),
            new JockeyRule(
                    "minecraft:camel",
                    Set.of("minecraft:husk", "minecraft:parched", "minecraft:zombie"),
                    false,
                    2,
                    MountAccess.HiddenSaddle.INSTANCE,
                    true,
                    false
            ),
            new JockeyRule(
                    "minecraft:camel_husk",
                    Set.of("minecraft:husk", "minecraft:parched"),
                    false,
                    2,
                    MountAccess.HiddenSaddle.INSTANCE,
                    true,
                    false
            ),
            new JockeyRule(
                    "minecraft:nautilus",
                    Set.of("minecraft:drowned"),
                    false,
                    1,
                    MountAccess.HiddenSaddle.INSTANCE,
                    false,
                    true
            ),
            new JockeyRule(
                    "minecraft:zombie_nautilus",
                    Set.of("minecraft:drowned"),
                    false,
                    1,
                    MountAccess.HiddenSaddle.INSTANCE,
                    false,
                    true
            )
    );

    public static Optional<JockeyRule> match(String mountMobId, String riderMobId, boolean riderIsBaby, int currentPassengers) {
        for (JockeyRule rule : RULES) {
            if (!rule.mountMobId().equals(mountMobId)) {
                continue;
            }
            if (!rule.allowedRiderMobIds().contains(riderMobId)) {
                continue;
            }
            if (rule.riderMustBeBaby() && !riderIsBaby && !"minecraft:villager".equals(riderMobId)) {
                continue;
            }
            if (currentPassengers >= rule.maxPassengers()) {
                continue;
            }
            return Optional.of(rule);
        }
        return Optional.empty();
    }

    public static boolean canRideUnderwaterWithoutDismount(String mountMobId) {
        return "minecraft:skeleton_horse".equals(mountMobId)
                || "minecraft:nautilus".equals(mountMobId)
                || "minecraft:zombie_nautilus".equals(mountMobId);
    }

    public static boolean blocksRearPassengerFriendlyFire(String mountMobId) {
        return "minecraft:camel".equals(mountMobId) || "minecraft:camel_husk".equals(mountMobId);
    }
}
