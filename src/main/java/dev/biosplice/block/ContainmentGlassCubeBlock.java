package dev.biosplice.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public class ContainmentGlassCubeBlock extends Block {
    public ContainmentGlassCubeBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
        return adjacentState.getBlock() instanceof ContainmentGlassCubeBlock || super.skipRendering(state, adjacentState, direction);
    }
}
