package dev.biosplice.domain.trait;

import dev.biosplice.block.GeneSculptorReagentCodec;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitChamberLockManifestTest {
    @Test
    void mergesShellBlocksAndFeedPipesIntoSingleLockManifest() {
        BlockPos shellA = new BlockPos(0, 1, 0);
        BlockPos shellB = new BlockPos(0, 2, 0);
        BlockPos pipeA = new BlockPos(0, 3, 0);
        BlockPos pipeB = new BlockPos(0, 4, 0);

        Set<BlockPos> merged = GeneSculptorReagentCodec.mergeLockMembers(Set.of(shellA, shellB), Set.of(pipeA, pipeB));
        assertEquals(4, merged.size());
        assertTrue(merged.contains(shellA));
        assertTrue(merged.contains(pipeA));
        assertTrue(merged.contains(pipeB));
    }

    @Test
    void preservesShellManifestWhenNoFeedPipesPresent() {
        BlockPos shell = new BlockPos(1, 2, 3);
        Set<BlockPos> merged = GeneSculptorReagentCodec.mergeLockMembers(Set.of(shell), Set.of());
        assertEquals(Set.of(shell), merged);
    }
}
