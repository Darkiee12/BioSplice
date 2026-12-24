package dev.biosplice.assembly;

import dev.biosplice.util.WorldAudio;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.block.BioFusionControllerBlock;
import dev.biosplice.block.CloneVatControllerBlock;
import dev.biosplice.block.DroneStationCoreBlock;
import dev.biosplice.block.ContainmentGlassBlock;
import dev.biosplice.block.ContainmentGlassCubeBlock;
import dev.biosplice.block.DissolutionBoothCoreBlock;
import dev.biosplice.block.DnaAnalyzerBlock;
import dev.biosplice.block.DnaReconfiguratorBlock;
import dev.biosplice.block.LabCasingBlock;
import dev.biosplice.block.LockedStructureController;
import dev.biosplice.block.GeneSculptorBlock;
import dev.biosplice.block.TransformationPodBlock;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class AssemblyLockManager {
    public record LockedAssembly(
            String assemblyId,
            String kind,
            long controllerPos,
            List<Long> exclusiveBlocks,
            List<Long> shellBlocks
    ) {
        public static final Codec<LockedAssembly> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(LockedAssembly::assemblyId),
                Codec.STRING.optionalFieldOf("kind", "assembly").forGetter(LockedAssembly::kind),
                Codec.LONG.fieldOf("controller").forGetter(LockedAssembly::controllerPos),
                Codec.LONG.listOf().optionalFieldOf("exclusive", List.of()).forGetter(LockedAssembly::exclusiveBlocks),
                Codec.LONG.listOf().optionalFieldOf("shell", List.of()).forGetter(LockedAssembly::shellBlocks)
        ).apply(instance, LockedAssembly::new));
    }

    public record LockResult(boolean locked, String message, List<BlockPos> conflicts) {}

    public static final class AssemblyLockData extends SavedData {
        public static final Codec<AssemblyLockData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.unboundedMap(Codec.STRING, LockedAssembly.CODEC)
                        .optionalFieldOf("assemblies", Map.of())
                        .forGetter(d -> d.assemblies)
        ).apply(instance, AssemblyLockData::new));

        @SuppressWarnings("NullAway")
        public static final SavedDataType<AssemblyLockData> TYPE = new SavedDataType<>(
                BioSpliceRegistries.id("assembly_locks"),
                AssemblyLockData::new,
                CODEC,
                null
        );

        private final Map<String, LockedAssembly> assemblies;
        private final Map<Long, String> exclusiveOwners = new HashMap<>();
        private final Map<Long, Set<String>> shellOwners = new HashMap<>();
        private final Map<Long, String> controllerToId = new HashMap<>();

        public AssemblyLockData() {
            this.assemblies = new HashMap<>();
        }

        private AssemblyLockData(Map<String, LockedAssembly> loaded) {
            this.assemblies = new HashMap<>(loaded);
            rebuildIndices();
        }

        private void rebuildIndices() {
            exclusiveOwners.clear();
            shellOwners.clear();
            controllerToId.clear();
            for (LockedAssembly a : assemblies.values()) {
                controllerToId.put(a.controllerPos(), a.assemblyId());
                for (long pos : a.exclusiveBlocks()) {
                    exclusiveOwners.put(pos, a.assemblyId());
                }
                for (long pos : a.shellBlocks()) {
                    shellOwners.computeIfAbsent(pos, k -> new HashSet<>()).add(a.assemblyId());
                }
            }
        }

        private void pruneMissingControllers(ServerLevel level) {
            List<String> stale = new ArrayList<>();
            for (LockedAssembly a : assemblies.values()) {
                BlockPos cpos = BlockPos.of(a.controllerPos());
                if (level.isLoaded(cpos) && !isControllerBlock(level.getBlockState(cpos))) {
                    stale.add(a.assemblyId());
                }
            }
            if (!stale.isEmpty()) {
                for (String id : stale) {
                    assemblies.remove(id);
                }
                rebuildIndices();
                setDirty();
            }
        }

        private Optional<String> resolveOwnerId(long key) {
            return Optional.ofNullable(exclusiveOwners.get(key))
                    .or(() -> shellOwners.getOrDefault(key, Set.of()).stream().findFirst());
        }

        boolean isProtected(ServerLevel level, BlockPos pos) {
            pruneMissingControllers(level);
            long key = pos.asLong();
            return exclusiveOwners.containsKey(key) || !shellOwners.getOrDefault(key, Set.of()).isEmpty();
        }

        Optional<BlockPos> findOwnerController(ServerLevel level, BlockPos pos) {
            return findOwnerAssembly(level, pos).map(a -> BlockPos.of(a.controllerPos()));
        }

        boolean isAssemblyLocked(ServerLevel level, BlockPos controllerPos) {
            pruneMissingControllers(level);
            return controllerToId.containsKey(controllerPos.asLong());
        }

        Optional<LockedAssembly> getAssembly(ServerLevel level, BlockPos controllerPos) {
            pruneMissingControllers(level);
            return Optional.ofNullable(controllerToId.get(controllerPos.asLong()))
                    .flatMap(id -> Optional.ofNullable(assemblies.get(id)));
        }

        Optional<LockedAssembly> findOwnerAssembly(ServerLevel level, BlockPos pos) {
            pruneMissingControllers(level);
            return resolveOwnerId(pos.asLong())
                    .flatMap(id -> Optional.ofNullable(assemblies.get(id)));
        }

        boolean isOwnedExclusivelyByOther(ServerLevel level, BlockPos pos, BlockPos controllerPos) {
            pruneMissingControllers(level);
            return Optional.ofNullable(exclusiveOwners.get(pos.asLong()))
                    .flatMap(id -> Optional.ofNullable(assemblies.get(id)))
                    .map(owner -> owner.controllerPos() != controllerPos.asLong())
                    .orElse(false);
        }

        LockResult tryLock(
                ServerLevel level,
                String kind,
                BlockPos controllerPos,
                Set<BlockPos> exclusiveSet,
                Set<BlockPos> shellSet
        ) {
            pruneMissingControllers(level);
            long cKey = controllerPos.asLong();
            String assemblyId = Optional.ofNullable(controllerToId.get(cKey)).orElseGet(() -> UUID.randomUUID().toString());

            List<BlockPos> conflicts = new ArrayList<>();
            for (BlockPos p : exclusiveSet) {
                String owner = exclusiveOwners.get(p.asLong());
                if (owner instanceof String && !owner.equals(assemblyId)) {
                    conflicts.add(p.immutable());
                }
            }
            if (!conflicts.isEmpty()) {
                return new LockResult(false, "Conflict: " + conflicts.size() + " functional block(s) belong to another locked assembly", conflicts);
            }

            List<Long> excl = new ArrayList<>(exclusiveSet.size());
            for (BlockPos p : exclusiveSet) {
                excl.add(p.asLong());
            }
            List<Long> shell = new ArrayList<>(shellSet.size());
            for (BlockPos p : shellSet) {
                if (!exclusiveSet.contains(p)) {
                    shell.add(p.asLong());
                }
            }

            LockedAssembly record = new LockedAssembly(assemblyId, kind, cKey, excl, shell);
            assemblies.put(assemblyId, record);
            rebuildIndices();
            setDirty();
            return new LockResult(true, "Assembly locked (" + excl.size() + " functional, " + shell.size() + " shell blocks)", List.of());
        }

        boolean unlock(ServerLevel level, BlockPos controllerPos) {
            pruneMissingControllers(level);
            return Optional.ofNullable(controllerToId.get(controllerPos.asLong())).map(id -> {
                assemblies.remove(id);
                rebuildIndices();
                setDirty();
                return true;
            }).orElse(false);
        }
    }

    private AssemblyLockManager() {}

    public static void init() {
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel serverLevel)) {
                return true;
            }
            AssemblyLockData data = get(serverLevel);
            if (!data.isProtected(serverLevel, pos)) {
                return true;
            }
            if (player instanceof ServerPlayer sp) {
                String loc = data.findOwnerController(serverLevel, pos)
                        .map(owner -> " (" + owner.getX() + ", " + owner.getY() + ", " + owner.getZ() + ")")
                        .orElse("");
                sp.sendOverlayMessage(Component.literal("Locked assembly — use Assembly Hammer on controller" + loc + " to unlock")
                        .withStyle(ChatFormatting.RED));
                WorldAudio.play(serverLevel, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.35f, 1.85f);
            }
            return false;
        });
    }

    public static AssemblyLockData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(AssemblyLockData.TYPE);
    }

    public static boolean isProtected(ServerLevel level, BlockPos pos) {
        return get(level).isProtected(level, pos);
    }

    public static List<BlockPos> filterExplosionTargets(ServerLevel level, List<BlockPos> candidates) {
        if (candidates.isEmpty()) {
            return candidates;
        }
        AssemblyLockData data = get(level);
        data.pruneMissingControllers(level);
        return filterUnprotectedPositions(candidates, pos -> {
            long key = pos.asLong();
            return data.exclusiveOwners.containsKey(key) || !data.shellOwners.getOrDefault(key, Set.of()).isEmpty();
        });
    }

    public static List<BlockPos> filterUnprotectedPositions(
            List<BlockPos> candidates,
            java.util.function.Predicate<BlockPos> isProtected
    ) {
        List<BlockPos> kept = new ArrayList<>(candidates.size());
        for (BlockPos pos : candidates) {
            if (!isProtected.test(pos)) {
                kept.add(pos);
            }
        }
        return kept;
    }

    public static boolean isAssemblyLocked(ServerLevel level, BlockPos controllerPos) {
        return get(level).isAssemblyLocked(level, controllerPos);
    }

    public sealed interface ControllerLookup permits ControllerLookup.None, ControllerLookup.Found {
        enum None implements ControllerLookup { INSTANCE }

        record Found(BlockPos controllerPos) implements ControllerLookup {}
    }

    public static ControllerLookup findOwnerController(ServerLevel level, BlockPos pos) {
        return get(level).findOwnerController(level, pos)
                .<ControllerLookup>map(ControllerLookup.Found::new)
                .orElse(ControllerLookup.None.INSTANCE);
    }

    public static Optional<LockedStructureController.LockedStructureManifest> getManifest(ServerLevel level, BlockPos controllerPos) {
        return get(level).getAssembly(level, controllerPos).map(AssemblyLockManager::toManifest);
    }

    public static Optional<LockedStructureController.LockedStructureManifest> findOwnerManifest(ServerLevel level, BlockPos pos) {
        return get(level).findOwnerAssembly(level, pos).map(AssemblyLockManager::toManifest);
    }

    public static boolean isOwnedExclusivelyByOther(ServerLevel level, BlockPos pos, BlockPos controllerPos) {
        return get(level).isOwnedExclusivelyByOther(level, pos, controllerPos);
    }

    public static LockedStructureController.LockedStructureManifest toManifest(LockedAssembly assembly) {
        Set<BlockPos> exclusive = new LinkedHashSet<>(assembly.exclusiveBlocks().size());
        Set<BlockPos> shell = new LinkedHashSet<>(assembly.shellBlocks().size());
        Set<BlockPos> all = new LinkedHashSet<>(assembly.exclusiveBlocks().size() + assembly.shellBlocks().size());
        for (long raw : assembly.exclusiveBlocks()) {
            BlockPos p = BlockPos.of(raw);
            exclusive.add(p);
            all.add(p);
        }
        for (long raw : assembly.shellBlocks()) {
            BlockPos p = BlockPos.of(raw);
            shell.add(p);
            all.add(p);
        }
        return new LockedStructureController.LockedStructureManifest(
                assembly.assemblyId(),
                LockedStructureController.AssemblyKind.fromId(assembly.kind()),
                BlockPos.of(assembly.controllerPos()),
                exclusive,
                shell,
                all
        );
    }

    public static LockResult tryLock(
            ServerLevel level,
            String kind,
            BlockPos controllerPos,
            Set<BlockPos> exclusiveBlocks,
            Set<BlockPos> shellBlocks
    ) {
        return get(level).tryLock(level, kind, controllerPos, exclusiveBlocks, shellBlocks);
    }

    public static boolean unlock(ServerLevel level, BlockPos controllerPos) {
        return get(level).unlock(level, controllerPos);
    }

    public static boolean isSharedShellBlock(Block block) {
        return block instanceof LabCasingBlock
                || block instanceof ContainmentGlassBlock
                || block instanceof ContainmentGlassCubeBlock
                || block instanceof DissolutionBoothCoreBlock;
    }

    public static boolean isControllerBlock(BlockState state) {
        Block b = state.getBlock();
        return b instanceof TransformationPodBlock || b instanceof GeneSculptorBlock
                || b instanceof BioFusionControllerBlock
                || b instanceof DnaReconfiguratorBlock
                || b instanceof DnaAnalyzerBlock
                || b instanceof CloneVatControllerBlock
                || b instanceof DroneStationCoreBlock;
    }
}
