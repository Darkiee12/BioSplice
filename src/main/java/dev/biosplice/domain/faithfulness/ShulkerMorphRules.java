package dev.biosplice.domain.faithfulness;

import java.util.function.IntUnaryOperator;

public final class ShulkerMorphRules {
    public static final int MAX_TELEPORT_ATTEMPTS = 16;
    public static final int TELEPORT_RANGE = 8;
    public static final long TELEPORT_COOLDOWN_TICKS = 20L;
    public static final long BULLET_COOLDOWN_TICKS = 40L;
    public static final double BULLET_MAX_RANGE = 16.0;
    public static final float HURT_TELEPORT_CHANCE = 0.25f;

    @FunctionalInterface
    public interface BlockPredicate {
        boolean test(int x, int y, int z);
    }

    public enum Axis {
        X, Y, Z
    }

    public enum BlockFace {
        DOWN(0, -1, 0, Axis.Y, false),
        UP(0, 1, 0, Axis.Y, true),
        NORTH(0, 0, -1, Axis.Z, true),
        SOUTH(0, 0, 1, Axis.Z, true),
        WEST(-1, 0, 0, Axis.X, true),
        EAST(1, 0, 0, Axis.X, true);

        public static final BlockFace[] VALUES = values();

        private final int dx;
        private final int dy;
        private final int dz;
        private final Axis axis;
        private final boolean wallOrCeiling;

        BlockFace(int dx, int dy, int dz, Axis axis, boolean wallOrCeiling) {
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
            this.axis = axis;
            this.wallOrCeiling = wallOrCeiling;
        }

        public int dx() { return dx; }
        public int dy() { return dy; }
        public int dz() { return dz; }
        public Axis axis() { return axis; }
        public boolean isWallOrCeiling() { return wallOrCeiling; }
    }

    public sealed interface AttachResult permits AttachResult.Attached, AttachResult.NoSupport {
        record Attached(BlockFace face) implements AttachResult {}
        enum NoSupport implements AttachResult { INSTANCE }
    }

    public sealed interface TeleportTarget permits TeleportTarget.Found, TeleportTarget.None {
        record Found(int x, int y, int z, BlockFace attachFace) implements TeleportTarget {}
        enum None implements TeleportTarget { INSTANCE }
    }

    private ShulkerMorphRules() {}

    public static boolean isMovementLocked(boolean isShulkerMorph, boolean isSpectator) {
        return isShulkerMorph && !isSpectator;
    }

    public static AttachResult findAttachFace(int x, int y, int z, BlockPredicate isSpaceEmpty, BlockPredicate isSolidFace) {
        if (!isSpaceEmpty.test(x, y, z)) return AttachResult.NoSupport.INSTANCE;
        for (BlockFace face : BlockFace.VALUES) {
            if (isSolidFace.test(x + face.dx(), y + face.dy(), z + face.dz())) {
                return new AttachResult.Attached(face);
            }
        }
        return AttachResult.NoSupport.INSTANCE;
    }

    public static TeleportTarget findRandomTeleport(
            int originX,
            int originY,
            int originZ,
            IntUnaryOperator nextIntBound,
            BlockPredicate isSpaceEmpty,
            BlockPredicate isSolidFace
    ) {
        int span = TELEPORT_RANGE * 2 + 1;
        for (int attempt = 0; attempt < MAX_TELEPORT_ATTEMPTS; attempt++) {
            int dx = nextIntBound.applyAsInt(span) - TELEPORT_RANGE;
            int dy = nextIntBound.applyAsInt(span) - TELEPORT_RANGE;
            int dz = nextIntBound.applyAsInt(span) - TELEPORT_RANGE;
            if (dx == 0 && dy == 0 && dz == 0) continue;
            int tx = originX + dx;
            int ty = originY + dy;
            int tz = originZ + dz;
            if (findAttachFace(tx, ty, tz, isSpaceEmpty, isSolidFace) instanceof AttachResult.Attached(BlockFace face)) {
                return new TeleportTarget.Found(tx, ty, tz, face);
            }
        }
        return TeleportTarget.None.INSTANCE;
    }

    public static boolean canVoluntaryTeleport(long lastTeleportTick, long currentTick) {
        return lastTeleportTick < 0L || currentTick < lastTeleportTick || (currentTick - lastTeleportTick) >= TELEPORT_COOLDOWN_TICKS;
    }

    public static boolean canFireBullet(long lastShotTick, long currentTick) {
        return lastShotTick < 0L || currentTick < lastShotTick || (currentTick - lastShotTick) >= BULLET_COOLDOWN_TICKS;
    }

    public static boolean shouldTeleportOnDamage(float damageTaken, boolean blocked, float remainingHealth, float maxHealth, float randomRoll) {
        if (blocked || damageTaken <= 0.0f) return false;
        return remainingHealth < maxHealth * 0.5f || randomRoll < HURT_TELEPORT_CHANCE;
    }
}
