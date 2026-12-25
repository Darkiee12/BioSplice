package dev.biosplice.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

@NullMarked
public final class ChunkSectionScanner {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    @FunctionalInterface
    public interface BlockHitConsumer {
        boolean accept(int x, int y, int z, BlockState state);
    }

    private ChunkSectionScanner() {}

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
        int clampedMinY = Math.max(minY, level.getMinY());
        int clampedMaxY = Math.min(maxY, level.getMaxY());
        if (clampedMinY > clampedMaxY || minX > maxX || minZ > maxZ) {
            return;
        }
        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;
        int minSec = level.getSectionIndex(clampedMinY);
        int maxSec = level.getSectionIndex(clampedMaxY);
        var chunkSource = level.getChunkSource();

        for (int cx = minCx; cx <= maxCx; cx++) {
            int chunkMinX = cx << 4;
            int localMinX = Math.max(0, minX - chunkMinX);
            int localMaxX = Math.min(15, maxX - chunkMinX);
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = chunkSource.getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                int chunkMinZ = cz << 4;
                int localMinZ = Math.max(0, minZ - chunkMinZ);
                int localMaxZ = Math.min(15, maxZ - chunkMinZ);
                LevelChunkSection[] sections = chunk.getSections();
                int secHi = Math.min(maxSec, sections.length - 1);
                for (int secIdx = Math.max(0, minSec); secIdx <= secHi; secIdx++) {
                    LevelChunkSection section = sections[secIdx];
                    if (section == null || section.hasOnlyAir() || !section.maybeHas(sectionFilter)) {
                        continue;
                    }
                    int secMinY = level.getSectionYFromSectionIndex(secIdx) << 4;
                    int localMinY = Math.max(0, clampedMinY - secMinY);
                    int localMaxY = Math.min(15, clampedMaxY - secMinY);
                    for (int ly = localMinY; ly <= localMaxY; ly++) {
                        int wy = secMinY + ly;
                        for (int lz = localMinZ; lz <= localMaxZ; lz++) {
                            int wz = chunkMinZ + lz;
                            for (int lx = localMinX; lx <= localMaxX; lx++) {
                                BlockState state = section.getBlockState(lx, ly, lz);
                                if (sectionFilter.test(state)) {
                                    if (!consumer.accept(chunkMinX + lx, wy, wz, state)) {
                                        return;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    public static final class FastBlockReader {
        private final Level level;
        private final int minY;
        private final int maxY;
        private int lastCx = Integer.MIN_VALUE;
        private int lastCz = Integer.MIN_VALUE;
        private @Nullable LevelChunk lastChunk = null;
        private int lastSecIdx = Integer.MIN_VALUE;
        private @Nullable LevelChunkSection lastSection = null;
        private boolean lastSectionAirOnly = false;

        public FastBlockReader(Level level) {
            this.level = level;
            this.minY = level.getMinY();
            this.maxY = level.getMaxY();
        }

        private @Nullable LevelChunk resolveChunk(int cx, int cz) {
            if (cx != this.lastCx || cz != this.lastCz) {
                this.lastCx = cx;
                this.lastCz = cz;
                this.lastChunk = this.level.getChunkSource().getChunkNow(cx, cz);
                this.lastSecIdx = Integer.MIN_VALUE;
                this.lastSection = null;
                this.lastSectionAirOnly = false;
            }
            return this.lastChunk;
        }

        public boolean isLoaded(int x, int y, int z) {
            if (y < this.minY || y > this.maxY) {
                return false;
            }
            return resolveChunk(x >> 4, z >> 4) != null;
        }

        public boolean isLoaded(BlockPos pos) {
            return isLoaded(pos.getX(), pos.getY(), pos.getZ());
        }

        public BlockState getBlockState(int x, int y, int z) {
            if (y < this.minY || y > this.maxY) {
                return AIR;
            }
            LevelChunk chunk = resolveChunk(x >> 4, z >> 4);
            if (chunk == null) {
                return AIR;
            }
            int secIdx = this.level.getSectionIndex(y);
            if (secIdx != this.lastSecIdx) {
                LevelChunkSection[] sections = chunk.getSections();
                if (secIdx < 0 || secIdx >= sections.length) {
                    this.lastSecIdx = secIdx;
                    this.lastSection = null;
                    this.lastSectionAirOnly = true;
                    return AIR;
                }
                LevelChunkSection sec = sections[secIdx];
                this.lastSecIdx = secIdx;
                this.lastSection = sec;
                this.lastSectionAirOnly = sec == null || sec.hasOnlyAir();
            }
            if (this.lastSectionAirOnly || this.lastSection == null) {
                return AIR;
            }
            return this.lastSection.getBlockState(x & 15, y & 15, z & 15);
        }

        public BlockState getBlockState(BlockPos pos) {
            return getBlockState(pos.getX(), pos.getY(), pos.getZ());
        }
    }
}
