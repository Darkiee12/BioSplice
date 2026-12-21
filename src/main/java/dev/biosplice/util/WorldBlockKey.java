package dev.biosplice.util;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Objects;

public record WorldBlockKey(ResourceKey<Level> dimension, BlockPos pos) {
    public WorldBlockKey {
        Objects.requireNonNull(dimension, "dimension");
        pos = Objects.requireNonNull(pos, "pos").immutable();
    }

    public static WorldBlockKey of(Level level, BlockPos pos) {
        Objects.requireNonNull(level, "level");
        return new WorldBlockKey(level.dimension(), pos);
    }
}
