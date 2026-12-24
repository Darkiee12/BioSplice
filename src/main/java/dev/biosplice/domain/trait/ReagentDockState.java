package dev.biosplice.domain.trait;

import org.jspecify.annotations.NullMarked;

@NullMarked
public sealed interface ReagentDockState permits
        ReagentDockState.Empty,
        ReagentDockState.DnaVial,
        ReagentDockState.MilkBucket,
        ReagentDockState.EmptyBucket {

    int MILK_FLUID_RGB = 0xF2EFE6;

    int fluidRgb();

    boolean hasDrainableFluid();

    String wireKind();

    enum Empty implements ReagentDockState {
        INSTANCE;

        @Override
        public int fluidRgb() {
            return ChamberColorPalette.SCAN_CYAN;
        }

        @Override
        public boolean hasDrainableFluid() {
            return false;
        }

        @Override
        public String wireKind() {
            return "EMPTY";
        }
    }

    record DnaVial(String mobId, boolean baby, int fluidRgb) implements ReagentDockState {
        public DnaVial {
            mobId = mobId == null ? "" : mobId.trim();
            fluidRgb = fluidRgb & 0xFFFFFF;
        }

        @Override
        public boolean hasDrainableFluid() {
            return !mobId.isEmpty();
        }

        @Override
        public String wireKind() {
            return "DNA_VIAL";
        }
    }

    enum MilkBucket implements ReagentDockState {
        INSTANCE;

        @Override
        public int fluidRgb() {
            return MILK_FLUID_RGB;
        }

        @Override
        public boolean hasDrainableFluid() {
            return true;
        }

        @Override
        public String wireKind() {
            return "MILK_BUCKET";
        }
    }

    enum EmptyBucket implements ReagentDockState {
        INSTANCE;

        @Override
        public int fluidRgb() {
            return ChamberColorPalette.SCAN_CYAN;
        }

        @Override
        public boolean hasDrainableFluid() {
            return false;
        }

        @Override
        public String wireKind() {
            return "EMPTY_BUCKET";
        }
    }

    static ReagentDockState fromWire(String rawKind, String mobId, boolean baby, int fluidRgb) {
        if (rawKind == null || rawKind.isBlank()) {
            return Empty.INSTANCE;
        }
        return switch (rawKind.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "DNA_VIAL" -> {
                String clean = mobId == null ? "" : mobId.trim();
                yield clean.isEmpty() ? Empty.INSTANCE : new DnaVial(clean, baby, fluidRgb);
            }
            case "MILK_BUCKET" -> MilkBucket.INSTANCE;
            case "EMPTY_BUCKET" -> EmptyBucket.INSTANCE;
            default -> Empty.INSTANCE;
        };
    }
}
