package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.config.BioSpliceParticles;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;

public sealed interface LockedStructureController
        permits TransformationPodBlockEntity,
                BioFusionControllerBlockEntity,
                CloneVatControllerBlockEntity,
                DroneStationCoreBlockEntity,
                DnaReconfiguratorBlockEntity,
                DnaAnalyzerBlockEntity {

    enum AssemblyKind {
        TRANSFORMATION_POD("transformation_pod", "Transformation Pod"),
        BIO_FUSION("bio_fusion", "Bio-Fusion Chamber"),
        CLONE_VAT("clone_vat", "Bio-Replicator"),
        DRONE_STATION("drone_station", "Drone Station"),
        DNA_RECONFIGURATOR("dna_reconfigurator", "DNA Reconfigurator"),
        DNA_ANALYZER("dna_analyzer", "DNA Analyzer");

        private final String serializedId;
        private final String displayName;

        AssemblyKind(String serializedId, String displayName) {
            this.serializedId = serializedId;
            this.displayName = displayName;
        }

        public String serializedId() {
            return serializedId;
        }

        public String displayName() {
            return displayName;
        }

        public static AssemblyKind fromId(String raw) {
            if (raw != null) {
                for (AssemblyKind kind : values()) {
                    if (kind.serializedId.equals(raw)) {
                        return kind;
                    }
                }
            }
            return TRANSFORMATION_POD;
        }
    }

    sealed interface LockValidation permits LockValidation.Ready, LockValidation.Invalid {
        record Ready(Set<BlockPos> exclusiveBlocks, Set<BlockPos> shellBlocks) implements LockValidation {
            public Ready {
                exclusiveBlocks = immutableCopy(exclusiveBlocks);
                shellBlocks = immutableCopy(shellBlocks);
            }
        }

        record Invalid(String errorMessage, List<BlockPos> errorPositions) implements LockValidation {
            public Invalid {
                errorMessage = errorMessage == null ? "Invalid structure" : errorMessage;
                errorPositions = errorPositions == null ? List.of() : List.copyOf(errorPositions);
            }

            public Invalid(String errorMessage) {
                this(errorMessage, List.of());
            }
        }
    }

    sealed interface UnlockCheck permits UnlockCheck.Allowed, UnlockCheck.Blocked {
        record Allowed() implements UnlockCheck {}

        record Blocked(String reason, ChatFormatting color) implements UnlockCheck {
            public Blocked(String reason) {
                this(reason, ChatFormatting.RED);
            }
        }
    }

    record LockedStructureManifest(
            String assemblyId,
            AssemblyKind kind,
            BlockPos controllerPos,
            Set<BlockPos> exclusiveBlocks,
            Set<BlockPos> shellBlocks,
            Set<BlockPos> allBlocks
    ) {
        public LockedStructureManifest {
            controllerPos = controllerPos.immutable();
            exclusiveBlocks = immutableCopy(exclusiveBlocks);
            shellBlocks = immutableCopy(shellBlocks);
            allBlocks = immutableCopy(allBlocks);
        }

        public boolean contains(BlockPos pos) {
            return pos != null && allBlocks.contains(pos);
        }

        public boolean ownsExclusively(BlockPos pos) {
            return pos != null && exclusiveBlocks.contains(pos);
        }

        public List<BlockPos> findMembers(Level level, Predicate<BlockState> predicate) {
            if (level == null || predicate == null) {
                return List.of();
            }
            List<BlockPos> matched = new ArrayList<>();
            for (BlockPos pos : allBlocks) {
                if (level.isLoaded(pos) && predicate.test(level.getBlockState(pos))) {
                    matched.add(pos);
                }
            }
            return List.copyOf(matched);
        }

        public <B extends Block> List<BlockPos> findBlocks(Level level, Class<B> blockClass) {
            if (level == null || blockClass == null) {
                return List.of();
            }
            return findMembers(level, state -> blockClass.isInstance(state.getBlock()));
        }

        public <BE extends BlockEntity> List<BE> findBlockEntities(Level level, Class<BE> beClass) {
            if (level == null || beClass == null) {
                return List.of();
            }
            List<BE> matched = new ArrayList<>();
            for (BlockPos pos : allBlocks) {
                if (!level.isLoaded(pos)) {
                    continue;
                }
                BlockEntity be = level.getBlockEntity(pos);
                if (beClass.isInstance(be)) {
                    matched.add(beClass.cast(be));
                }
            }
            return List.copyOf(matched);
        }
    }

    AssemblyKind assemblyKind();

    BlockPos structureControllerPos();

    @Nullable Level structureLevel();

    LockValidation validateForLock(ServerLevel level);

    default UnlockCheck checkCanUnlock(ServerLevel level) {
        return new UnlockCheck.Allowed();
    }

    default void onAssemblyLocked(ServerLevel level, LockedStructureManifest manifest) {}

    default void onAssemblyUnlocked(ServerLevel level) {}

    default void onLockValidationFailed(ServerLevel level, ServerPlayer player, LockValidation.Invalid invalid) {}

    default boolean isAssemblyLocked() {
        return structureLevel() instanceof ServerLevel sl
                && AssemblyLockManager.isAssemblyLocked(sl, structureControllerPos());
    }

    default Optional<LockedStructureManifest> lockedManifest() {
        if (!(structureLevel() instanceof ServerLevel sl)) {
            return Optional.empty();
        }
        return AssemblyLockManager.getManifest(sl, structureControllerPos());
    }

    default boolean ownsBlock(BlockPos pos) {
        return lockedManifest().map(m -> m.contains(pos)).orElse(false);
    }

    default <B extends Block> List<BlockPos> findScopedBlocks(Class<B> blockClass) {
        Level level = structureLevel();
        if (level == null) {
            return List.of();
        }
        return lockedManifest().map(m -> m.findBlocks(level, blockClass)).orElse(List.of());
    }

    default List<BlockPos> findScopedMembers(Predicate<BlockState> predicate) {
        Level level = structureLevel();
        if (level == null) {
            return List.of();
        }
        return lockedManifest().map(m -> m.findMembers(level, predicate)).orElse(List.of());
    }

    default InteractionResult toggleHammerLock(ServerLevel level, ServerPlayer player) {
        BlockPos pos = structureControllerPos();
        if (AssemblyLockManager.isAssemblyLocked(level, pos)) {
            UnlockCheck check = checkCanUnlock(level);
            if (check instanceof UnlockCheck.Blocked(String reason, ChatFormatting color)) {
                player.sendOverlayMessage(Component.literal(reason).withStyle(color));
                level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.9f);
                return InteractionResult.FAIL;
            }
            AssemblyLockManager.unlock(level, pos);
            onAssemblyUnlocked(level);
            player.sendOverlayMessage(Component.literal(assemblyKind().displayName() + " assembly unlocked").withStyle(ChatFormatting.AQUA));
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.9f, 1.15f);
            BioSpliceParticles.send(level, ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 10, 0.35, 0.35, 0.35, 0.02);
            return InteractionResult.SUCCESS;
        }

        LockValidation validation = validateForLock(level);
        if (validation instanceof LockValidation.Invalid invalid) {
            onLockValidationFailed(level, player, invalid);
            player.sendOverlayMessage(Component.literal("Cannot form " + assemblyKind().displayName() + ": " + invalid.errorMessage()).withStyle(ChatFormatting.RED));
            level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.85f, 0.8f);
            emitErrorParticles(level, invalid.errorPositions());
            return InteractionResult.FAIL;
        }

        LockValidation.Ready ready = (LockValidation.Ready) validation;
        AssemblyLockManager.LockResult result = AssemblyLockManager.tryLock(
                level,
                assemblyKind().serializedId(),
                pos,
                ready.exclusiveBlocks(),
                ready.shellBlocks()
        );
        if (!result.locked()) {
            player.sendOverlayMessage(Component.literal(result.message()).withStyle(ChatFormatting.RED));
            level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.85f, 0.8f);
            emitErrorParticles(level, result.conflicts());
            return InteractionResult.FAIL;
        }
        AssemblyLockManager.getManifest(level, pos).ifPresent(manifest -> onAssemblyLocked(level, manifest));
        player.sendOverlayMessage(Component.literal(result.message()).withStyle(ChatFormatting.GREEN));
        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7f, 1.35f);
        BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 18, 0.45, 0.45, 0.45, 0.04);
        return InteractionResult.SUCCESS;
    }

    static Optional<LockedStructureController> findOwningController(ServerLevel level, BlockPos memberPos) {
        if (level == null || memberPos == null) {
            return Optional.empty();
        }
        BlockPos ownerPos = AssemblyLockManager.findOwnerController(level, memberPos);
        if (ownerPos == null || !level.isLoaded(ownerPos)) {
            return Optional.empty();
        }
        BlockEntity be = level.getBlockEntity(ownerPos);
        return be instanceof LockedStructureController controller ? Optional.of(controller) : Optional.empty();
    }

    static <T extends LockedStructureController> Optional<T> findOwningController(ServerLevel level, BlockPos memberPos, Class<T> type) {
        return findOwningController(level, memberPos).filter(type::isInstance).map(type::cast);
    }

    static Optional<LockedStructureManifest> findOwningManifest(ServerLevel level, BlockPos memberPos) {
        if (level == null || memberPos == null) {
            return Optional.empty();
        }
        return AssemblyLockManager.findOwnerManifest(level, memberPos);
    }

    static LockValidation collectMachineNetwork(ServerLevel level, BlockPos origin) {
        Set<BlockPos> exclusive = new LinkedHashSet<>();
        Set<BlockPos> visited = new LinkedHashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        BlockPos start = origin.immutable();
        queue.add(start);
        visited.add(start);
        exclusive.add(start);
        int steps = 0;
        while (!queue.isEmpty() && steps < 512) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !level.isLoaded(next)) {
                    continue;
                }
                if (AssemblyLockManager.isOwnedExclusivelyByOther(level, next, start)) {
                    continue;
                }
                Block b = level.getBlockState(next).getBlock();
                if (b instanceof BioPipeBlock
                        || b instanceof BioIntakePortBlock
                        || b instanceof BioLinkRouterBlock
                        || b instanceof UplinkDishBlock
                        || b instanceof CryoFreezerBlock
                        || b instanceof LabMonitorBlock
                        || b instanceof LabCameraBlock) {
                    BlockPos imm = next.immutable();
                    exclusive.add(imm);
                    queue.add(imm);
                }
            }
        }
        return new LockValidation.Ready(exclusive, Set.of());
    }

    private static Set<BlockPos> immutableCopy(Set<BlockPos> source) {
        if (source == null || source.isEmpty()) {
            return Set.of();
        }
        Set<BlockPos> copy = new LinkedHashSet<>(source.size());
        for (BlockPos pos : source) {
            if (pos != null) {
                copy.add(pos.immutable());
            }
        }
        return Collections.unmodifiableSet(copy);
    }

    private static void emitErrorParticles(ServerLevel level, List<BlockPos> positions) {
        if (positions == null || positions.isEmpty()) {
            return;
        }
        DustParticleOptions red = new DustParticleOptions(0xFF2222, 1.45f);
        int limit = Math.min(24, positions.size());
        for (int i = 0; i < limit; i++) {
            BlockPos c = positions.get(i);
            BioSpliceParticles.send(level, red, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.01);
        }
    }
}
