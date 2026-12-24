package dev.biosplice.domain.faithfulness;

import java.util.UUID;

public final class ArmorStandLockRules {
    private ArmorStandLockRules() {}

    public enum EquipmentActorKind {
        SELF_PLAYER,
        OTHER_PLAYER,
        DISPENSER
    }

    public static boolean canModifyEquipment(boolean targetIsArmorStandMorph, EquipmentActorKind actorKind) {
        if (!targetIsArmorStandMorph) {
            return true;
        }
        return switch (actorKind) {
            case SELF_PLAYER -> false;
            case OTHER_PLAYER, DISPENSER -> true;
        };
    }

    public static boolean canPlayerModify(boolean targetIsArmorStandMorph, UUID targetPlayerId, UUID actorPlayerId) {
        EquipmentActorKind kind = targetPlayerId.equals(actorPlayerId)
                ? EquipmentActorKind.SELF_PLAYER
                : EquipmentActorKind.OTHER_PLAYER;
        return canModifyEquipment(targetIsArmorStandMorph, kind);
    }
}
