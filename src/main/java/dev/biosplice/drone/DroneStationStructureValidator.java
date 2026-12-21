package dev.biosplice.drone;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class DroneStationStructureValidator {
    private DroneStationStructureValidator() {
    }

    public enum BlockKind {
        CORE,
        SUPPLY_BAY,
        LAB_CASING,
        OTHER
    }

    public sealed interface ValidationResult permits ValidationResult.Valid, ValidationResult.Invalid {
        record Valid(List<BlockPos> structureBlocks, List<BlockPos> supplyBays) implements ValidationResult {
        }

        record Invalid(String reason) implements ValidationResult {
        }
    }

    public static ValidationResult validate(BlockPos corePos, Function<BlockPos, BlockKind> lookup) {
        if (corePos == null || lookup == null) {
            return new ValidationResult.Invalid("missing core");
        }
        if (lookup.apply(corePos) != BlockKind.CORE) {
            return new ValidationResult.Invalid("missing Drone Station Core");
        }
        List<BlockPos> structure = new ArrayList<>(9);
        List<BlockPos> supplyBays = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos pos = corePos.offset(dx, 0, dz);
                BlockKind kind = lookup.apply(pos);
                if (dx == 0 && dz == 0) {
                    structure.add(pos.immutable());
                    continue;
                }
                switch (kind) {
                    case SUPPLY_BAY -> {
                        structure.add(pos.immutable());
                        supplyBays.add(pos.immutable());
                    }
                    case LAB_CASING -> structure.add(pos.immutable());
                    case CORE -> {
                        return new ValidationResult.Invalid("duplicate Drone Station Core");
                    }
                    case OTHER -> {
                        return new ValidationResult.Invalid("incomplete 3x3 base pad");
                    }
                }
            }
        }
        if (supplyBays.isEmpty()) {
            return new ValidationResult.Invalid("needs at least 1 Drone Supply Bay");
        }
        return new ValidationResult.Valid(List.copyOf(structure), List.copyOf(supplyBays));
    }
}
