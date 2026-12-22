package dev.biosplice.morph;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;

import java.util.UUID;

public final class ArmorStandRules {
    public static final long RAPID_HIT_WINDOW_TICKS = 10L;
    public static final long ARROW_BREAK_WINDOW_TICKS = 40L;
    public static final int DESPAWN_LIFETIME_TICKS = 6000;
    public static final double HEAD_MIN_Y = 1.6;
    public static final double CHEST_MIN_Y = 0.9;
    public static final double LEGS_MIN_Y = 0.4;

    private ArmorStandRules() {}

    public enum DamageOutcome {
        CANCEL_IMMUNE,
        WOBBLE_ONLY,
        BREAK_TO_ITEM,
        DESTROY_NO_ITEM,
        FIRE_BURN,
        PASSTHROUGH
    }

    public record DamageContext(
            boolean cactus,
            boolean drownOrWallOrStarve,
            boolean lavaWhileInWater,
            boolean fireOrLava,
            boolean explosionOrFirework,
            boolean creativeAttacker,
            boolean axeHit,
            boolean criticalHit,
            boolean fireAspectWeapon,
            boolean projectile,
            boolean flamingProjectile,
            boolean playerOrMobMelee,
            long ticksSinceLastHit
    ) {}

    public sealed interface ItemizedLocation permits
            ItemizedLocation.GroundItem,
            ItemizedLocation.CarriedByPlayer,
            ItemizedLocation.StoredInContainer {
        record GroundItem(ResourceKey<Level> dimension, UUID itemEntityId, double x, double y, double z) implements ItemizedLocation {}

        record CarriedByPlayer(UUID carrierId, String carrierName) implements ItemizedLocation {}

        record StoredInContainer(ResourceKey<Level> dimension, BlockPos containerPos) implements ItemizedLocation {}
    }

    public sealed interface PlacementValidation permits
            PlacementValidation.Allowed,
            PlacementValidation.StaleCopy,
            PlacementValidation.SubjectOffline,
            PlacementValidation.BlockedSpace {
        enum Allowed implements PlacementValidation { INSTANCE }
        enum StaleCopy implements PlacementValidation { INSTANCE }
        enum SubjectOffline implements PlacementValidation { INSTANCE }
        enum BlockedSpace implements PlacementValidation { INSTANCE }
    }

    public sealed interface CopyDisposition permits
            CopyDisposition.KeepCanonical,
            CopyDisposition.PurgeDuplicate,
            CopyDisposition.PurgeStale {
        enum KeepCanonical implements CopyDisposition { INSTANCE }
        enum PurgeDuplicate implements CopyDisposition { INSTANCE }
        enum PurgeStale implements CopyDisposition { INSTANCE }
    }

    public sealed interface CreativeSlotAction permits
            CreativeSlotAction.Allow,
            CreativeSlotAction.RejectAndResync {
        enum Allow implements CreativeSlotAction { INSTANCE }
        enum RejectAndResync implements CreativeSlotAction { INSTANCE }
    }

    public static PlacementValidation evaluatePlacement(
            boolean subjectOnline,
            boolean subjectIsArmorStand,
            boolean hasActiveItemization,
            boolean instanceMatches,
            boolean spaceClear
    ) {
        if (!hasActiveItemization || !instanceMatches) {
            return PlacementValidation.StaleCopy.INSTANCE;
        }
        if (!subjectOnline) {
            return PlacementValidation.SubjectOffline.INSTANCE;
        }
        if (!subjectIsArmorStand) {
            return PlacementValidation.StaleCopy.INSTANCE;
        }
        if (!spaceClear) {
            return PlacementValidation.BlockedSpace.INSTANCE;
        }
        return PlacementValidation.Allowed.INSTANCE;
    }

    public static CopyDisposition evaluateCopy(
            boolean hasActiveItemization,
            boolean instanceMatches,
            boolean canonicalAlreadyClaimed
    ) {
        if (!hasActiveItemization || !instanceMatches) {
            return CopyDisposition.PurgeStale.INSTANCE;
        }
        if (canonicalAlreadyClaimed) {
            return CopyDisposition.PurgeDuplicate.INSTANCE;
        }
        return CopyDisposition.KeepCanonical.INSTANCE;
    }

    public static CreativeSlotAction evaluateCreativeSlot(
            boolean packetHasPlayerStand,
            boolean stackIsActiveInstance,
            boolean anotherCopyExistsElsewhere,
            int stackCount
    ) {
        if (!packetHasPlayerStand) {
            return CreativeSlotAction.Allow.INSTANCE;
        }
        if (!stackIsActiveInstance || anotherCopyExistsElsewhere || stackCount != 1) {
            return CreativeSlotAction.RejectAndResync.INSTANCE;
        }
        return CreativeSlotAction.Allow.INSTANCE;
    }

    public static DamageOutcome classifyDamage(DamageContext ctx) {
        if (ctx.cactus() || ctx.drownOrWallOrStarve() || ctx.lavaWhileInWater()) {
            return DamageOutcome.CANCEL_IMMUNE;
        }
        if (ctx.explosionOrFirework()) {
            return DamageOutcome.DESTROY_NO_ITEM;
        }
        if (ctx.fireOrLava() || ctx.flamingProjectile() || ctx.fireAspectWeapon()) {
            return DamageOutcome.FIRE_BURN;
        }
        if (ctx.creativeAttacker() || ctx.axeHit() || ctx.criticalHit()) {
            return DamageOutcome.BREAK_TO_ITEM;
        }
        if (ctx.projectile()) {
            if (ctx.ticksSinceLastHit() >= 0L && ctx.ticksSinceLastHit() < ARROW_BREAK_WINDOW_TICKS) {
                return DamageOutcome.BREAK_TO_ITEM;
            }
            return DamageOutcome.WOBBLE_ONLY;
        }
        if (ctx.playerOrMobMelee()) {
            if (ctx.ticksSinceLastHit() >= 0L && ctx.ticksSinceLastHit() < RAPID_HIT_WINDOW_TICKS) {
                return DamageOutcome.BREAK_TO_ITEM;
            }
            return DamageOutcome.WOBBLE_ONLY;
        }
        return DamageOutcome.PASSTHROUGH;
    }

    public static EquipmentSlot slotForClickHeight(double relativeY) {
        if (relativeY >= HEAD_MIN_Y) {
            return EquipmentSlot.HEAD;
        }
        if (relativeY >= CHEST_MIN_Y) {
            return EquipmentSlot.CHEST;
        }
        if (relativeY >= LEGS_MIN_Y) {
            return EquipmentSlot.LEGS;
        }
        return EquipmentSlot.FEET;
    }

    public static float snapPlacementYaw(float rawYaw) {
        return Mth.floor((Mth.wrapDegrees(rawYaw - 180.0f) + 22.5f) / 45.0f) * 45.0f;
    }

    public static String formatDespawnRemaining(int ageTicks) {
        int remainingTicks = Math.max(0, DESPAWN_LIFETIME_TICKS - Math.max(0, ageTicks));
        int totalSeconds = (remainingTicks + 19) / 20;
        int mins = totalSeconds / 60;
        int secs = totalSeconds % 60;
        return mins + ":" + (secs < 10 ? "0" : "") + secs;
    }
}
