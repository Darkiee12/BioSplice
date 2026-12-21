package dev.biosplice.item;

import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.block.BioFusionControllerBlockEntity;
import dev.biosplice.block.BioFusionStructureValidator;
import dev.biosplice.block.BioIntakePortBlock;
import dev.biosplice.block.BioLinkRouterBlock;
import dev.biosplice.block.BioPipeBlock;
import dev.biosplice.block.CloneVatControllerBlockEntity;
import dev.biosplice.block.DroneStationCoreBlockEntity;
import dev.biosplice.block.CryoFreezerBlock;
import dev.biosplice.block.DnaAnalyzerBlockEntity;
import dev.biosplice.block.DnaReconfiguratorBlockEntity;
import dev.biosplice.block.PipeNetwork;
import dev.biosplice.block.StasisHelmetRigBlock;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.block.UplinkDishBlock;
import dev.biosplice.drone.DroneConstructAssembler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public final class BioHammerItem extends Item {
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
        if (player == null) {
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
            serverLevel.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.55f, connected ? 1.55f : 1.05f);
            sp.getCooldowns().addCooldown(stack, 4);
            return InteractionResult.SUCCESS;
        }
        if (level.isClientSide()) {
            return (AssemblyLockManager.isControllerBlock(state) || state.getBlock() instanceof StasisHelmetRigBlock)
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
            if (DroneConstructAssembler.tryAssemble(serverLevel, pos, sp)) {
                sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
                return InteractionResult.SUCCESS;
            }
        }

        BlockEntity be = serverLevel.getBlockEntity(pos);
        if (be instanceof TransformationPodBlockEntity pod) {
            sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
            return handlePod(serverLevel, sp, pos, pod);
        }
        if (be instanceof BioFusionControllerBlockEntity fusion) {
            sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
            return handleFusion(serverLevel, sp, pos, fusion);
        }
        if (be instanceof CloneVatControllerBlockEntity vat) {
            sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
            return vat.toggleHammerLock(serverLevel, sp);
        }
        if (be instanceof DroneStationCoreBlockEntity droneStation) {
            sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
            return droneStation.toggleHammerLock(serverLevel, sp);
        }
        if (be instanceof DnaReconfiguratorBlockEntity || be instanceof DnaAnalyzerBlockEntity) {
            sp.getCooldowns().addCooldown(stack, HAMMER_COOLDOWN_TICKS);
            return handleMachineNetwork(serverLevel, sp, pos, be instanceof DnaReconfiguratorBlockEntity ? "dna_reconfigurator" : "dna_analyzer");
        }

        if (AssemblyLockManager.isProtected(serverLevel, pos)) {
            BlockPos owner = AssemblyLockManager.findOwnerController(serverLevel, pos);
            String loc = owner != null ? " at (" + owner.getX() + ", " + owner.getY() + ", " + owner.getZ() + ")" : "";
            sp.sendOverlayMessage(Component.literal("Locked assembly block — right-click its controller" + loc + " to unlock")
                    .withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private InteractionResult handlePod(ServerLevel level, ServerPlayer player, BlockPos pos, TransformationPodBlockEntity pod) {
        if (AssemblyLockManager.isAssemblyLocked(level, pos)) {
            if (pod.isRunning()) {
                player.sendOverlayMessage(Component.literal("Cannot unlock pod while transformation is active").withStyle(ChatFormatting.RED));
                level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.9f);
                return InteractionResult.FAIL;
            }
            AssemblyLockManager.unlock(level, pos);
            player.sendOverlayMessage(Component.literal("Transformation Pod assembly unlocked").withStyle(ChatFormatting.AQUA));
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.9f, 1.15f);
            BioSpliceParticles.send(level, ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 10, 0.35, 0.35, 0.35, 0.02);
            return InteractionResult.SUCCESS;
        }

        TransformationPodBlockEntity.ValidationResult validation = pod.validateChamberDetailed();
        if (validation.layout() == null) {
            player.sendOverlayMessage(Component.literal("Cannot form pod: " + validation.errorText()).withStyle(ChatFormatting.RED));
            level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.8f);
            return InteractionResult.FAIL;
        }
        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> shell = new HashSet<>();
        exclusive.add(pos.immutable());
        for (BlockPos member : validation.layout().structureBlocks()) {
            Block b = level.getBlockState(member).getBlock();
            if (AssemblyLockManager.isSharedShellBlock(b)) {
                shell.add(member.immutable());
            } else {
                exclusive.add(member.immutable());
            }
        }
        return applyLockResult(level, player, pos, AssemblyLockManager.tryLock(level, "transformation_pod", pos, exclusive, shell));
    }

    private InteractionResult handleFusion(ServerLevel level, ServerPlayer player, BlockPos pos, BioFusionControllerBlockEntity fusion) {
        if (AssemblyLockManager.isAssemblyLocked(level, pos)) {
            if (fusion.isActive()) {
                player.sendOverlayMessage(Component.literal("Cannot unlock Bio-Fusion Chamber while fusion is active").withStyle(ChatFormatting.RED));
                level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.9f);
                return InteractionResult.FAIL;
            }
            AssemblyLockManager.unlock(level, pos);
            player.sendOverlayMessage(Component.literal("Bio-Fusion Chamber assembly unlocked").withStyle(ChatFormatting.AQUA));
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.9f, 1.15f);
            BioSpliceParticles.send(level, ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 10, 0.35, 0.35, 0.35, 0.02);
            return InteractionResult.SUCCESS;
        }

        fusion.revalidateStructure();
        if (!fusion.isStructureValid()) {
            fusion.emitAirGapParticles(level);
            player.sendOverlayMessage(Component.literal("Cannot form Bio-Fusion Chamber: " + fusion.getStatusSummary()).withStyle(ChatFormatting.RED));
            level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.8f);
            return InteractionResult.FAIL;
        }

        BioFusionStructureValidator.LayoutMatch layout = fusion.getOrComputeLayout();
        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> shell = new HashSet<>();
        exclusive.add(pos.immutable());
        exclusive.addAll(layout.airlockDoors());
        exclusive.addAll(layout.leftArms());
        exclusive.addAll(layout.rightArms());
        exclusive.addAll(layout.conduitBridge());
        if (layout.leftHelmetPos() != null) {
            exclusive.add(layout.leftHelmetPos().immutable());
        }
        if (layout.rightHelmetPos() != null) {
            exclusive.add(layout.rightHelmetPos().immutable());
        }
        for (BlockPos member : fusion.collectShellBlocks()) {
            Block b = level.getBlockState(member).getBlock();
            if (AssemblyLockManager.isSharedShellBlock(b)) {
                shell.add(member.immutable());
            } else {
                exclusive.add(member.immutable());
            }
        }
        return applyLockResult(level, player, pos, AssemblyLockManager.tryLock(level, "bio_fusion", pos, exclusive, shell));
    }

    private InteractionResult handleMachineNetwork(ServerLevel level, ServerPlayer player, BlockPos pos, String kind) {
        if (AssemblyLockManager.isAssemblyLocked(level, pos)) {
            AssemblyLockManager.unlock(level, pos);
            player.sendOverlayMessage(Component.literal("Lab machine assembly unlocked").withStyle(ChatFormatting.AQUA));
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.9f, 1.15f);
            return InteractionResult.SUCCESS;
        }
        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        queue.add(pos.immutable());
        visited.add(pos.immutable());
        exclusive.add(pos.immutable());
        int steps = 0;
        while (!queue.isEmpty() && steps < 512) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) {
                    continue;
                }
                Block b = level.getBlockState(next).getBlock();
                if (b instanceof BioPipeBlock
                        || b instanceof BioIntakePortBlock
                        || b instanceof BioLinkRouterBlock
                        || b instanceof UplinkDishBlock
                        || b instanceof CryoFreezerBlock) {
                    exclusive.add(next.immutable());
                    queue.add(next.immutable());
                }
            }
        }
        return applyLockResult(level, player, pos, AssemblyLockManager.tryLock(level, kind, pos, exclusive, Set.of()));
    }

    private InteractionResult applyLockResult(ServerLevel level, ServerPlayer player, BlockPos pos, AssemblyLockManager.LockResult result) {
        if (!result.locked()) {
            player.sendOverlayMessage(Component.literal(result.message()).withStyle(ChatFormatting.RED));
            level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.85f, 0.8f);
            emitConflictParticles(level, result.conflicts());
            return InteractionResult.FAIL;
        }
        player.sendOverlayMessage(Component.literal(result.message()).withStyle(ChatFormatting.GREEN));
        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7f, 1.35f);
        BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 18, 0.45, 0.45, 0.45, 0.04);
        return InteractionResult.SUCCESS;
    }

    private static void emitConflictParticles(ServerLevel level, List<BlockPos> conflicts) {
        DustParticleOptions red = new DustParticleOptions(0xFF2222, 1.45f);
        int limit = Math.min(24, conflicts.size());
        for (int i = 0; i < limit; i++) {
            BlockPos c = conflicts.get(i);
            BioSpliceParticles.send(level, red, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.01);
        }
    }
}
