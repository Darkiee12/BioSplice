package dev.biosplice.morph;

import java.util.Locale;

public final class CreeperMorphLogic {
    public static final int FUSE_TICKS = 30;
    public static final float NORMAL_BLAST_RADIUS = 3.0f;
    public static final float CHARGED_BLAST_RADIUS = 6.0f;

    public enum HeadKind {
        ZOMBIE,
        SKELETON,
        WITHER_SKELETON,
        CREEPER,
        PIGLIN
    }

    public sealed interface SkullDrop permits SkullDrop.None, SkullDrop.Head {
        enum None implements SkullDrop {
            INSTANCE
        }

        record Head(HeadKind kind) implements SkullDrop {}
    }

    public sealed interface IgnitionDecision permits IgnitionDecision.Ignored, IgnitionDecision.Ignite {
        enum Ignored implements IgnitionDecision {
            INSTANCE
        }

        enum Ignite implements IgnitionDecision {
            INSTANCE
        }
    }

    public sealed interface FuseStep permits FuseStep.Swelling, FuseStep.Detonate {
        record Swelling(int nextTicks) implements FuseStep {}

        record Detonate(float radius, boolean charged) implements FuseStep {}
    }

    private CreeperMorphLogic() {}

    public static float blastRadius(boolean powered) {
        return powered ? CHARGED_BLAST_RADIUS : NORMAL_BLAST_RADIUS;
    }

    public static IgnitionDecision evaluateIgnition(boolean targetIsCreeper, boolean alreadyIgnited, boolean holdingCreeperIgniter) {
        if (!targetIsCreeper || alreadyIgnited || !holdingCreeperIgniter) {
            return IgnitionDecision.Ignored.INSTANCE;
        }
        return IgnitionDecision.Ignite.INSTANCE;
    }

    public static FuseStep advanceFuse(int elapsedTicks, boolean powered) {
        int next = Math.max(0, elapsedTicks) + 1;
        if (next >= FUSE_TICKS) {
            return new FuseStep.Detonate(blastRadius(powered), powered);
        }
        return new FuseStep.Swelling(next);
    }

    public static SkullDrop resolveSkullDrop(String victimMobPath, boolean chargedBlast, boolean skullAlreadyDropped) {
        if (!chargedBlast || skullAlreadyDropped || victimMobPath.isBlank()) {
            return SkullDrop.None.INSTANCE;
        }
        return switch (victimMobPath.toLowerCase(Locale.ROOT)) {
            case "zombie" -> new SkullDrop.Head(HeadKind.ZOMBIE);
            case "skeleton" -> new SkullDrop.Head(HeadKind.SKELETON);
            case "wither_skeleton" -> new SkullDrop.Head(HeadKind.WITHER_SKELETON);
            case "creeper" -> new SkullDrop.Head(HeadKind.CREEPER);
            case "piglin" -> new SkullDrop.Head(HeadKind.PIGLIN);
            default -> SkullDrop.None.INSTANCE;
        };
    }
}
