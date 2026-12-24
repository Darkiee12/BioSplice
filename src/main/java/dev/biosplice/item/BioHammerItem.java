package dev.biosplice.item;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.block.LockedStructureController;
import dev.biosplice.block.PipeNetwork;
import dev.biosplice.block.StasisHelmetRigBlock;
import dev.biosplice.drone.DroneConstructAssembler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class BioHammerItem extends Item {
    private static final int HAMMER_COOLDOWN_TICKS = 40;

    public BioHammerItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        if (!(player instanceof Player)) {
            return InteractionResult.PASS;
        }
        BlockState state = level.getBlockState(pos);
        if (PipeNetwork.isPipe(state.getBlock())) {
            if (level.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (sp.getCooldowns().isOnCooldown(stack)) {
                return InteractionResult.FAIL;
            }
            Direction side = PipeNetwork.resolveClickedSide(pos, context.getClickLocation(), context.getClickedFace());
            boolean connected = PipeNetwork.toggleSide(serverLevel, pos, side);
            String sideName = side.getName().substring(0, 1).toUpperCase(java.util.Locale.ROOT) + side.getName().substring(1);
            sp.sendOverlayMessage(Component.literal("Pipe " + sideName + " side: " + (connected ? "Connected" : "Blocked"))
                    .withStyle(connected ? ChatFormatting.AQUA : ChatFormatting.GOLD));
            WorldAudio.play(serverLevel, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.55f, connected ? 1.55f : 1.05f);
            sp.getCooldowns().addCooldown(stack, 4);
            return InteractionResult.SUCCESS;
        }
        if (level.isClientSide()) {
            return (AssemblyLockManager.isControllerBlock(state)
                    || state.getBlock() instanceof StasisHelmetRigBlock
)
                    ? InteractionResult.SUCCESS
                    : InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.PASS;
        }
        if (sp.getCooldowns().isOnCooldown(stack)) {
            return InteractionResult.FAIL;
        }

        if (state.getBlock() instanceof StasisHelmetRigBlock) {
            if (DroneConstructAssembler.tryAssemble(serverLevel, pos, new DroneConstructAssembler.AssemblyInitiator.ByPlayer(sp))) {
                sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
                return InteractionResult.SUCCESS;
            }
        }

        BlockEntity be = serverLevel.getBlockEntity(pos);
        if (be instanceof LockedStructureController controller) {
            sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
            return controller.toggleHammerLock(serverLevel, sp);
        }

        if (AssemblyLockManager.isProtected(serverLevel, pos)) {
            String loc = switch (AssemblyLockManager.findOwnerController(serverLevel, pos)) {
                case AssemblyLockManager.ControllerLookup.Found(BlockPos owner) ->
                        " at (" + owner.getX() + ", " + owner.getY() + ", " + owner.getZ() + ")";
                case AssemblyLockManager.ControllerLookup.None _ -> "";
            };
            sp.sendOverlayMessage(Component.literal("Locked assembly block — right-click its controller" + loc + " to unlock")
                    .withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}
