package dev.biosplice.block;

import dev.biosplice.domain.trait.MobTraitProfile;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.menu.CreativeTraitControllerMenu;
import dev.biosplice.network.CreativeTraitActionPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.trait.TraitAttachments;
import dev.biosplice.trait.TraitRuntimeHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

public class CreativeTraitControllerBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 16, 15);

    public CreativeTraitControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult
    ) {
        return openMenu(level, pos, player);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        return openMenu(level, pos, player);
    }

    private static InteractionResult openMenu(Level level, BlockPos pos, Player player) {
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        serverPlayer.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new CreativeTraitControllerMenu(id, inv, pos),
                Component.translatable("block.biosplice.creative_trait_controller")
        ));
        return InteractionResult.SUCCESS;
    }

    public static void handleAction(ServerPlayer player, CreativeTraitActionPayload payload) {
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        BlockPos pos = payload.pos();
        Level level = player.level();
        if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0
                || !level.isLoaded(pos)
                || !level.getBlockState(pos).is(BioSpliceRegistries.CREATIVE_TRAIT_CONTROLLER_BLOCK)) {
            return;
        }
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile current = TraitAttachments.get(player);
        PlayerTraitProfile updated = switch (payload.action()) {
            case CLEAR_ALL -> PlayerTraitProfile.EMPTY;
            case TOGGLE_TRAIT -> toggleTrait(current, payload.targetId(), registry);
            case DECREMENT_TRAIT -> decrementTrait(current, payload.targetId(), registry);
            case APPLY_MOB_PRESET -> applyMobPreset(current, payload.targetId(), registry);
        };
        if (updated.equals(current)) {
            return;
        }
        TraitAttachments.set(player, updated);
        TraitRuntimeHandler.syncTrainingScale(player, payload.targetId(), 1.0f, true);
        level.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5f, 1.3f);
    }

    private static PlayerTraitProfile toggleTrait(
            PlayerTraitProfile current,
            Identifier traitId,
            TraitRegistry registry
    ) {
        Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
        if (defOpt.isEmpty()) {
            return current;
        }
        TraitDefinition def = defOpt.get();
        if (current.hasTrait(traitId)) {
            dev.biosplice.domain.trait.TraitLevel lvl = current.levelOrOne(traitId);
            if (def.levelCap().canUpgradeFrom(lvl)) {
                return current.withTrainedTrait(traitId, registry);
            }
            if (!def.removable()) {
                return current;
            }
            return current.withRemovedTrait(traitId, registry);
        }
        return current.withTrainedTrait(traitId, registry);
    }

    private static PlayerTraitProfile decrementTrait(
            PlayerTraitProfile current,
            Identifier traitId,
            TraitRegistry registry
    ) {
        Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
        if (defOpt.isEmpty() || !current.hasTrait(traitId)) {
            return current;
        }
        TraitDefinition def = defOpt.get();
        Optional<dev.biosplice.domain.trait.TraitLevel> lower = current.levelOrOne(traitId).decrement();
        if (lower.isPresent()) {
            return current.withTraitLevel(traitId, lower.get(), registry);
        }
        if (!def.removable()) {
            return current;
        }
        return current.withRemovedTrait(traitId, registry);
    }

    private static PlayerTraitProfile applyMobPreset(
            PlayerTraitProfile current,
            Identifier mobId,
            TraitRegistry registry
    ) {
        PlayerTraitProfile next = current;
        for (Identifier traitId : registry.traitsForMob(mobId, false)) {
            next = next.withTrainedTrait(traitId, registry);
        }
        return next;
    }
}
