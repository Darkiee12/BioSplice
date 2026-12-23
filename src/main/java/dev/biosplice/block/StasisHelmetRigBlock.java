package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import dev.biosplice.drone.DroneConstructAssembler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class StasisHelmetRigBlock extends Block {
    private static final VoxelShape SHAPE = Block.box(1, 2, 1, 15, 16, 15);

    public StasisHelmetRigBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel sl) {
            DroneConstructAssembler.AssemblyInitiator initiator = placer instanceof ServerPlayer sp
                    ? new DroneConstructAssembler.AssemblyInitiator.ByPlayer(sp)
                    : DroneConstructAssembler.AssemblyInitiator.Automated.INSTANCE;
            DroneConstructAssembler.tryAssemble(sl, pos, initiator);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }
}
