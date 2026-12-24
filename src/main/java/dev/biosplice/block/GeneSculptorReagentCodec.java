package dev.biosplice.block;

import dev.biosplice.domain.trait.ChamberColorPalette;
import dev.biosplice.domain.trait.ReagentDockState;
import dev.biosplice.domain.trait.TraitChamberPipeGraph;
import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.domain.trait.TraitRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@NullMarked
public final class GeneSculptorReagentCodec {
    private GeneSculptorReagentCodec() {}

    public static ReagentDockState resolveDockState(
            ItemStack slot0,
            TraitChamberState.Phase phase,
            String syncedMobId,
            boolean syncedBaby,
            int syncedFluidRgb
    ) {
        if (phase == TraitChamberState.Phase.TRAINING && !syncedMobId.isEmpty()) {
            return new ReagentDockState.DnaVial(syncedMobId, syncedBaby, syncedFluidRgb);
        }
        if (phase == TraitChamberState.Phase.PURGING && syncedFluidRgb == ReagentDockState.MILK_FLUID_RGB) {
            return ReagentDockState.MilkBucket.INSTANCE;
        }
        if (slot0.isEmpty()) {
            return ReagentDockState.Empty.INSTANCE;
        }
        if (slot0.is(Items.MILK_BUCKET)) {
            return ReagentDockState.MilkBucket.INSTANCE;
        }
        if (slot0.is(Items.BUCKET)) {
            return ReagentDockState.EmptyBucket.INSTANCE;
        }
        Optional<String> mobOpt = GeneSculptorBlockEntity.extractMobIdFromStack(slot0);
        if (mobOpt.isPresent()) {
            int rgb = ChamberColorPalette.resolvePrimaryRgb(mobOpt.get(), Optional.empty(), TraitRegistry.instance());
            return new ReagentDockState.DnaVial(mobOpt.get(), GeneSculptorBlockEntity.isBabyVial(slot0), rgb);
        }
        return ReagentDockState.Empty.INSTANCE;
    }

    public static Set<BlockPos> mergeLockMembers(Set<BlockPos> shellBlocks, Set<BlockPos> feedPipeBlocks) {
        if (feedPipeBlocks.isEmpty()) {
            return Set.copyOf(shellBlocks);
        }
        Set<BlockPos> merged = new LinkedHashSet<>(shellBlocks.size() + feedPipeBlocks.size());
        merged.addAll(shellBlocks);
        merged.addAll(feedPipeBlocks);
        return Set.copyOf(merged);
    }

    public static void writeDockAndPipes(ValueOutput output, ReagentDockState dock, List<BlockPos> feedPipes) {
        output.putString("DockKind", dock.wireKind());
        if (dock instanceof ReagentDockState.DnaVial vial) {
            output.putString("DockMobId", vial.mobId());
            output.putBoolean("DockBaby", vial.baby());
            output.putInt("DockRgb", vial.fluidRgb());
        } else {
            output.putString("DockMobId", "");
            output.putBoolean("DockBaby", false);
            output.putInt("DockRgb", dock.fluidRgb());
        }
        int count = Math.min(feedPipes.size(), TraitChamberPipeGraph.MAX_PIPE_BLOCKS);
        StringBuilder sb = new StringBuilder(count * 18);
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(feedPipes.get(i).asLong());
        }
        output.putString("FeedPipes", sb.toString());
    }

    public static ReagentDockState readDock(ValueInput input) {
        return ReagentDockState.fromWire(
                input.getStringOr("DockKind", "EMPTY"),
                input.getStringOr("DockMobId", ""),
                input.getBooleanOr("DockBaby", false),
                input.getIntOr("DockRgb", ChamberColorPalette.SCAN_CYAN)
        );
    }

    public static List<BlockPos> readFeedPipes(ValueInput input) {
        String raw = input.getStringOr("FeedPipes", "");
        if (raw.isEmpty()) {
            return List.of();
        }
        String[] parts = raw.split(",");
        int limit = Math.min(parts.length, TraitChamberPipeGraph.MAX_PIPE_BLOCKS);
        List<BlockPos> out = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            String token = parts[i].trim();
            if (token.isEmpty()) {
                continue;
            }
            try {
                out.add(BlockPos.of(Long.parseLong(token)));
            } catch (NumberFormatException ignored) {
            }
        }
        return List.copyOf(out);
    }

    public static void writeBounds(ValueOutput output, @Nullable AABB bounds) {
        if (bounds == null) {
            output.putBoolean("HasBounds", false);
            return;
        }
        output.putBoolean("HasBounds", true);
        output.putDouble("BoundsMinX", bounds.minX);
        output.putDouble("BoundsMinY", bounds.minY);
        output.putDouble("BoundsMinZ", bounds.minZ);
        output.putDouble("BoundsMaxX", bounds.maxX);
        output.putDouble("BoundsMaxY", bounds.maxY);
        output.putDouble("BoundsMaxZ", bounds.maxZ);
    }

    public static @Nullable AABB readBounds(ValueInput input) {
        if (!input.getBooleanOr("HasBounds", false)) {
            return null;
        }
        return new AABB(
                input.getDoubleOr("BoundsMinX", 0.0),
                input.getDoubleOr("BoundsMinY", 0.0),
                input.getDoubleOr("BoundsMinZ", 0.0),
                input.getDoubleOr("BoundsMaxX", 0.0),
                input.getDoubleOr("BoundsMaxY", 0.0),
                input.getDoubleOr("BoundsMaxZ", 0.0)
        );
    }

    public static @Nullable UUID parseUuid(String rawUuid) {
        if (rawUuid.isEmpty()) {
            return null;
        }
        try {
            return UUID.fromString(rawUuid);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
