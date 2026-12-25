package dev.biosplice.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.NullMarked;

import java.util.function.Predicate;

@NullMarked
public final class ChunkSectionScanner {

    @FunctionalInterface
    public interface BlockHitConsumer {
        boolean accept(int x, int y, int z, BlockState state);
    }

    @FunctionalInterface
    public interface SectionSliceVisitor {
        boolean visit(
                int chunkX,
                int chunkZ,
                int sectionY,
                int localMinX,
                int localMaxX,
                int localMinY,
                int localMaxY,
                int localMinZ,
                int localMaxZ
        );
    }

    private sealed interface CachedChunk permits CachedChunk.Unloaded, CachedChunk.Loaded {
        enum Unloaded implements CachedChunk { INSTANCE }
        record Loaded(LevelChunk chunk) implements CachedChunk {}

        static CachedChunk fromBoundary(Level level, int cx, int cz) {
            LevelChunk raw = level.getChunkSource().getChunkNow(cx, cz);
            return raw == null ? Unloaded.INSTANCE : new Loaded(raw);
        }
    }

    private sealed interface CachedSection permits CachedSection.AirOnly, CachedSection.Populated {
        enum AirOnly implements CachedSection { INSTANCE }
        record Populated(LevelChunkSection section) implements CachedSection {}

        static CachedSection fromBoundary(LevelChunk chunk, int secIdx) {
            LevelChunkSection[] sections = chunk.getSections();
            if (secIdx < 0 || secIdx >= sections.length) {
                return AirOnly.INSTANCE;
            }
            LevelChunkSection raw = sections[secIdx];
            if (raw == null || raw.hasOnlyAir()) {
                return AirOnly.INSTANCE;
            }
            return new Populated(raw);
        }
    }

    private ChunkSectionScanner() {}

    public static void visitSectionSlices(
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ,
            int worldMinY,
            int worldMaxY,
            SectionSliceVisitor visitor
    ) {
        int clampedMinY = Math.max(minY, worldMinY);
        int clampedMaxY = Math.min(maxY, worldMaxY);
        if (clampedMinY > clampedMaxY || minX > maxX || minZ > maxZ) {
            return;
        }
        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;
        int minSecY = clampedMinY >> 4;
        int maxSecY = clampedMaxY >> 4;

        for (int cx = minCx; cx <= maxCx; cx++) {
            int chunkMinX = cx << 4;
            int localMinX = Math.max(0, minX - chunkMinX);
            int localMaxX = Math.min(15, maxX - chunkMinX);
            for (int cz = minCz; cz <= maxCz; cz++) {
                int chunkMinZ = cz << 4;
                int localMinZ = Math.max(0, minZ - chunkMinZ);
                int localMaxZ = Math.min(15, maxZ - chunkMinZ);
                for (int secY = minSecY; secY <= maxSecY; secY++) {
                    int secMinY = secY << 4;
                    int localMinY = Math.max(0, clampedMinY - secMinY);
                    int localMaxY = Math.min(15, clampedMaxY - secMinY);
                    if (!visitor.visit(cx, cz, secY, localMinX, localMaxX, localMinY, localMaxY, localMinZ, localMaxZ)) {
                        return;
                    }
                }
            }
        }
    }

    private static final class ChunkCursor {
        private final Level level;
        private int lastCx = Integer.MIN_VALUE;
        private int lastCz = Integer.MIN_VALUE;
        private CachedChunk cached = CachedChunk.Unloaded.INSTANCE;

        ChunkCursor(Level level) {
            this.level = level;
        }

        CachedChunk resolve(int cx, int cz) {
            if (cx != this.lastCx || cz != this.lastCz) {
                this.lastCx = cx;
                this.lastCz = cz;
                this.cached = CachedChunk.fromBoundary(this.level, cx, cz);
            }
            return this.cached;
        }
    }

    public static void scanMatchingBlocks(
            Level level,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ,
            Predicate<BlockState> sectionFilter,
            BlockHitConsumer consumer
    ) {
        ChunkCursor cursor = new ChunkCursor(level);
        visitSectionSlices(
                minX, minY, minZ, maxX, maxY, maxZ,
                level.getMinY(), level.getMaxY(),
                (cx, cz, secY, localMinX, localMaxX, localMinY, localMaxY, localMinZ, localMaxZ) -> {
                    if (!(cursor.resolve(cx, cz) instanceof CachedChunk.Loaded(LevelChunk chunk))) {
                        return true;
                    }
                    int secIdx = level.getSectionIndexFromSectionY(secY);
                    if (!(CachedSection.fromBoundary(chunk, secIdx) instanceof CachedSection.Populated(LevelChunkSection section))) {
                        return true;
                    }
                    if (!section.maybeHas(sectionFilter)) {
                        return true;
                    }
                    int chunkMinX = cx << 4;
                    int chunkMinZ = cz << 4;
                    int secMinY = secY << 4;
                    for (int ly = localMinY; ly <= localMaxY; ly++) {
                        int wy = secMinY + ly;
                        for (int lz = localMinZ; lz <= localMaxZ; lz++) {
                            int wz = chunkMinZ + lz;
                            for (int lx = localMinX; lx <= localMaxX; lx++) {
                                BlockState state = section.getBlockState(lx, ly, lz);
                                if (sectionFilter.test(state)) {
                                    if (!consumer.accept(chunkMinX + lx, wy, wz, state)) {
                                        return false;
                                    }
                                }
                            }
                        }
                    }
                    return true;
                }
        );
    }

    public static final class FastBlockReader {
        private final Level level;
        private final BlockState airState;
        private final int minY;
        private final int maxY;
        private int lastCx = Integer.MIN_VALUE;
        private int lastCz = Integer.MIN_VALUE;
        private CachedChunk lastChunk = CachedChunk.Unloaded.INSTANCE;
        private int lastSecIdx = Integer.MIN_VALUE;
        private CachedSection lastSection = CachedSection.AirOnly.INSTANCE;

        public FastBlockReader(Level level) {
            this.level = level;
            this.airState = Blocks.AIR.defaultBlockState();
            this.minY = level.getMinY();
            this.maxY = level.getMaxY();
        }

        private CachedChunk resolveChunk(int cx, int cz) {
            if (cx != this.lastCx || cz != this.lastCz) {
                this.lastCx = cx;
                this.lastCz = cz;
                this.lastChunk = CachedChunk.fromBoundary(this.level, cx, cz);
                this.lastSecIdx = Integer.MIN_VALUE;
                this.lastSection = CachedSection.AirOnly.INSTANCE;
            }
            return this.lastChunk;
        }

        public boolean isLoaded(int x, int y, int z) {
            if (y < this.minY || y > this.maxY) {
                return false;
            }
            return resolveChunk(x >> 4, z >> 4) instanceof CachedChunk.Loaded;
        }

        public boolean isLoaded(BlockPos pos) {
            return isLoaded(pos.getX(), pos.getY(), pos.getZ());
        }

        public BlockState getBlockState(int x, int y, int z) {
            if (y < this.minY || y > this.maxY) {
                return this.airState;
            }
            if (!(resolveChunk(x >> 4, z >> 4) instanceof CachedChunk.Loaded(LevelChunk chunk))) {
                return this.airState;
            }
            int secIdx = this.level.getSectionIndex(y);
            if (secIdx != this.lastSecIdx) {
                this.lastSecIdx = secIdx;
                this.lastSection = CachedSection.fromBoundary(chunk, secIdx);
            }
            return switch (this.lastSection) {
                case CachedSection.AirOnly _ -> this.airState;
                case CachedSection.Populated(LevelChunkSection sec) -> sec.getBlockState(x & 15, y & 15, z & 15);
            };
        }

        public BlockState getBlockState(BlockPos pos) {
            return getBlockState(pos.getX(), pos.getY(), pos.getZ());
        }
    }
}
