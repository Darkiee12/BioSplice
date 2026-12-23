package dev.biosplice.vat;

import dev.biosplice.block.BioFluidPumpBlock;
import dev.biosplice.block.BioLinkRouterBlock;
import dev.biosplice.block.BioPipeBlock;
import dev.biosplice.block.CloneVatControllerBlock;
import dev.biosplice.block.CloneVatGlassProxyBlock;
import dev.biosplice.block.CloneVatIntakeBlock;
import dev.biosplice.block.ContainmentGlassCubeBlock;
import dev.biosplice.block.LabCasingBlock;
import dev.biosplice.block.PerfusionTubingBlock;
import dev.biosplice.block.RestraintArmBlock;
import dev.biosplice.block.StasisHelmetRigBlock;
import dev.biosplice.block.UplinkDishBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class CloneVatStructureValidator {
    public static final int CYLINDER_HEIGHT = 3;
    public static final int BASE_RADIUS = 2;

    public enum BlockKind {
        OTHER,
        AIR,
        CASING,
        INTAKE,
        PIPE,
        GLASS,
        GLASS_PROXY,
        CONTROLLER,
        ARM,
        HELMET,
        ROUTER,
        DISH
    }

    public enum Status {
        VALID("Vat Ready"),
        MISSING_BASE("Finish the 5x5 base with Lab Casing, Bio-Replicator Ports, or Tubing"),
        MISSING_GLASS("Build 3-block-tall Lab Glass or Stained Glass walls around the 3x3x3 interior"),
        INTERIOR_BLOCKED("Keep the 3x3x3 center chamber space empty"),
        MISSING_CAP("Roof (5x5) needs 1 Stasis Helmet (center), 4 Restraint Arms at inner corners, and 20 Lab Casings");

        private final String message;

        Status(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }

        public boolean isValid() {
            return this == VALID;
        }
    }

    public record ValidationResult(
            Status status,
            BlockPos centerBasePos,
            List<BlockPos> baseBlocks,
            List<BlockPos> glassWallBlocks,
            List<BlockPos> capBlocks,
            List<BlockPos> intakeBlocks,
            List<BlockPos> uplinkBlocks,
            List<BlockPos> errorPositions,
            int glassTintRgb
    ) {
        public boolean isValid() {
            return status.isValid();
        }
    }

    public sealed interface GlassTint permits GlassTint.Clear, GlassTint.Tinted {
        enum Clear implements GlassTint { INSTANCE }
        record Tinted(int rgb) implements GlassTint {}
    }

    private CloneVatStructureValidator() {}

    public static BlockPos computeCenterBase(BlockPos controllerPos, Direction facing) {
        Direction back = !(facing instanceof Direction) ? Direction.SOUTH : facing.getOpposite();
        return controllerPos.relative(back, BASE_RADIUS);
    }

    public static ValidationResult validate(
            BlockPos controllerPos,
            Direction facing,
            Function<BlockPos, BlockKind> lookup,
            Function<BlockPos, GlassTint> tintLookup
    ) {
        BlockPos center = computeCenterBase(controllerPos, facing);
        List<BlockPos> base = new ArrayList<>(25);
        List<BlockPos> glass = new ArrayList<>(48);
        List<BlockPos> cap = new ArrayList<>(25);
        List<BlockPos> intakes = new ArrayList<>(12);
        List<BlockPos> uplinks = new ArrayList<>(4);
        List<BlockPos> baseErrors = new ArrayList<>();
        List<BlockPos> glassErrors = new ArrayList<>();
        List<BlockPos> interiorErrors = new ArrayList<>();
        List<BlockPos> capErrors = new ArrayList<>();
        int tint = 0x38BDF8;
        boolean foundTint = false;

        for (int dx = -BASE_RADIUS; dx <= BASE_RADIUS; dx++) {
            for (int dz = -BASE_RADIUS; dz <= BASE_RADIUS; dz++) {
                BlockPos bp = center.offset(dx, 0, dz);
                BlockKind k = lookup.apply(bp);
                if (bp.equals(controllerPos)) {
                    if (k != BlockKind.CONTROLLER) {
                        baseErrors.add(bp);
                    } else {
                        base.add(bp);
                    }
                } else if (k == BlockKind.CASING || k == BlockKind.INTAKE || k == BlockKind.PIPE) {
                    base.add(bp);
                    if (k == BlockKind.INTAKE) {
                        intakes.add(bp);
                    }
                } else {
                    baseErrors.add(bp);
                }
            }
        }

        for (int dy = 1; dy <= CYLINDER_HEIGHT; dy++) {
            for (int dx = -BASE_RADIUS; dx <= BASE_RADIUS; dx++) {
                for (int dz = -BASE_RADIUS; dz <= BASE_RADIUS; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    BlockKind k = lookup.apply(p);
                    boolean interior = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                    if (interior) {
                        if (k != BlockKind.AIR) {
                            interiorErrors.add(p);
                        }
                    } else {
                        if (k == BlockKind.GLASS || k == BlockKind.GLASS_PROXY) {
                            glass.add(p);
                            if (!foundTint) {
                                if (tintLookup.apply(p) instanceof GlassTint.Tinted(int sampled)) {
                                    tint = sampled & 0xFFFFFF;
                                    foundTint = true;
                                }
                            }
                        } else {
                            glassErrors.add(p);
                        }
                    }
                }
            }
        }

        for (int dx = -BASE_RADIUS; dx <= BASE_RADIUS; dx++) {
            for (int dz = -BASE_RADIUS; dz <= BASE_RADIUS; dz++) {
                BlockPos cp = center.offset(dx, CYLINDER_HEIGHT + 1, dz);
                BlockKind k = lookup.apply(cp);
                boolean innerCorner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                boolean centerCap = dx == 0 && dz == 0;
                boolean validCap = (innerCorner && k == BlockKind.ARM)
                        || (centerCap && k == BlockKind.HELMET)
                        || (!innerCorner && !centerCap && k == BlockKind.CASING);
                if (validCap) {
                    cap.add(cp);
                } else {
                    capErrors.add(cp);
                }
            }
        }

        for (int dx = -BASE_RADIUS; dx <= BASE_RADIUS; dx++) {
            for (int dz = -BASE_RADIUS; dz <= BASE_RADIUS; dz++) {
                BlockPos up = center.offset(dx, CYLINDER_HEIGHT + 2, dz);
                BlockKind k = lookup.apply(up);
                if (k == BlockKind.ROUTER || k == BlockKind.DISH) {
                    uplinks.add(up);
                }
            }
        }

        if (!baseErrors.isEmpty()) {
            return new ValidationResult(Status.MISSING_BASE, center, base, glass, cap, intakes, uplinks, baseErrors, tint);
        }
        if (!interiorErrors.isEmpty()) {
            return new ValidationResult(Status.INTERIOR_BLOCKED, center, base, glass, cap, intakes, uplinks, interiorErrors, tint);
        }
        if (!glassErrors.isEmpty()) {
            return new ValidationResult(Status.MISSING_GLASS, center, base, glass, cap, intakes, uplinks, glassErrors, tint);
        }
        if (!capErrors.isEmpty()) {
            return new ValidationResult(Status.MISSING_CAP, center, base, glass, cap, intakes, uplinks, capErrors, tint);
        }
        return new ValidationResult(Status.VALID, center, base, glass, cap, intakes, uplinks, List.of(), tint);
    }

    public static ValidationResult validateWorld(Level level, BlockPos controllerPos, Direction facing) {
        return validate(
                controllerPos,
                facing,
                pos -> classify(level, pos),
                pos -> resolveGlassTint(level, pos)
        );
    }

    public static BlockKind classify(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return BlockKind.OTHER;
        }
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) {
            return BlockKind.AIR;
        }
        Block b = state.getBlock();
        if (b instanceof CloneVatControllerBlock) {
            return BlockKind.CONTROLLER;
        }
        if (b instanceof CloneVatIntakeBlock) {
            return BlockKind.INTAKE;
        }
        if (b instanceof CloneVatGlassProxyBlock) {
            return BlockKind.GLASS_PROXY;
        }
        if (b instanceof RestraintArmBlock) {
            return BlockKind.ARM;
        }
        if (b instanceof StasisHelmetRigBlock) {
            return BlockKind.HELMET;
        }
        if (b instanceof BioLinkRouterBlock) {
            return BlockKind.ROUTER;
        }
        if (b instanceof UplinkDishBlock) {
            return BlockKind.DISH;
        }
        if (b instanceof StainedGlassBlock || b instanceof ContainmentGlassCubeBlock) {
            return BlockKind.GLASS;
        }
        if (b instanceof LabCasingBlock) {
            return BlockKind.CASING;
        }
        if (b instanceof BioPipeBlock || b instanceof BioFluidPumpBlock || b instanceof PerfusionTubingBlock) {
            return BlockKind.PIPE;
        }
        return BlockKind.OTHER;
    }

    public static GlassTint resolveGlassTint(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return GlassTint.Clear.INSTANCE;
        }
        Block b = level.getBlockState(pos).getBlock();
        if (b instanceof StainedGlassBlock stained) {
            DyeColor color = stained.getColor();
            return new GlassTint.Tinted(color.getTextureDiffuseColor() & 0xFFFFFF);
        }
        if (b instanceof ContainmentGlassCubeBlock) {
            return new GlassTint.Tinted(0x38BDF8);
        }
        return GlassTint.Clear.INSTANCE;
    }
}
