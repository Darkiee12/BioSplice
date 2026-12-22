package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.block.BioConveyorBeltBlock;
import dev.biosplice.block.BioConveyorControllerBlock;
import dev.biosplice.block.BioEmitterArmBlock;
import dev.biosplice.block.BioFluidPumpBlock;
import dev.biosplice.block.BioFusionControllerBlock;
import dev.biosplice.block.BioIntakeGateBlock;
import dev.biosplice.block.BioIntakePortBlock;
import dev.biosplice.block.BioIntakePortBlockEntity;
import dev.biosplice.block.BioLinkRouterBlock;
import dev.biosplice.block.BioPipeBlock;
import dev.biosplice.block.BloodExtractorBlock;
import dev.biosplice.block.BloodExtractorBlockEntity;
import dev.biosplice.block.BlueprintHologramMath;
import dev.biosplice.blueprint.LabBlueprintCatalog;
import dev.biosplice.network.BlueprintInstantBuildPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import dev.biosplice.block.CloneVatControllerBlock;
import dev.biosplice.block.CloneVatGlassProxyBlock;
import dev.biosplice.block.CloneVatIntakeBlock;
import dev.biosplice.block.ContainmentGlassBlock;
import dev.biosplice.block.ContainmentGlassCubeBlock;
import dev.biosplice.block.CryoFreezerBlock;
import dev.biosplice.block.DissolutionBoothCoreBlock;
import dev.biosplice.block.DnaAnalyzerBlock;
import dev.biosplice.block.DnaAnalyzerBlockEntity;
import dev.biosplice.block.DnaReconfiguratorBlock;
import dev.biosplice.block.DnaSplicerBlock;
import dev.biosplice.block.DroneStationCoreBlock;
import dev.biosplice.block.DroneSupplyBayBlock;
import dev.biosplice.block.LabCasingBlock;
import dev.biosplice.block.LabMonitorBlock;
import dev.biosplice.block.PerfusionReservoirBlock;
import dev.biosplice.block.PerfusionTubingBlock;
import dev.biosplice.block.RestraintArmBlock;
import dev.biosplice.block.StasisHelmetRigBlock;
import dev.biosplice.block.TransformationPodBlock;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.block.UplinkDishBlock;
import dev.biosplice.block.VialPurifierBlock;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;

public final class BlueprintHologramRenderer {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public enum LayerMode {
        ALL,
        SINGLE_LAYER,
        ALL_BELOW
    }

    public sealed interface ExpectedBlock permits ExpectedBlock.None, ExpectedBlock.Named {
        enum None implements ExpectedBlock { INSTANCE }
        record Named(String label) implements ExpectedBlock {}
    }

    private sealed interface ToolState permits ToolState.Idle, ToolState.Armed, ToolState.Placed {
        enum Idle implements ToolState { INSTANCE }

        record Armed(String blueprintId, int variantIndex, Direction facing) implements ToolState {}

        sealed interface DimensionBinding permits DimensionBinding.Unbound, DimensionBinding.Bound {
            enum Unbound implements DimensionBinding { INSTANCE }
            record Bound(ResourceKey<Level> dimension) implements DimensionBinding {}
        }

        final class Placed implements ToolState {
            final String blueprintId;
            final int variantIndex;
            final String title;
            final String sizeLabel;
            final int layerCount;
            BlockPos origin;
            Direction facing;
            final DimensionBinding dimension;
            LayerMode layerMode;
            int activeLayerY;
            List<GhostCell> cells;
            int placedCount;

            Placed(
                    String blueprintId,
                    int variantIndex,
                    String title,
                    String sizeLabel,
                    int layerCount,
                    BlockPos origin,
                    Direction facing,
                    DimensionBinding dimension,
                    LayerMode layerMode,
                    int activeLayerY,
                    List<GhostCell> cells
            ) {
                this.blueprintId = blueprintId;
                this.variantIndex = variantIndex;
                this.title = title;
                this.sizeLabel = sizeLabel;
                this.layerCount = layerCount;
                this.origin = origin;
                this.facing = facing;
                this.dimension = dimension;
                this.layerMode = layerMode;
                this.activeLayerY = activeLayerY;
                this.cells = cells;
                this.placedCount = 0;
            }
        }
    }

    private static ToolState toolState = ToolState.Idle.INSTANCE;

    private BlueprintHologramRenderer() {}

    public static boolean isHoldingManual(Player player) {
        return player.getMainHandItem().is(BioSpliceRegistries.LAB_MANUAL)
                || player.getOffhandItem().is(BioSpliceRegistries.LAB_MANUAL);
    }

    public static void armBlueprint(String blueprintId, int variantIndex, Direction facing) {
        Direction safeFacing = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        if (toolState instanceof ToolState.Placed placed && placed.blueprintId.equals(blueprintId)) {
            placeInternal(blueprintId, variantIndex, placed.origin, placed.facing, placed.layerMode, placed.activeLayerY);
            return;
        }
        toolState = new ToolState.Armed(blueprintId, variantIndex, safeFacing);
        LabBlueprintCatalog.byId(blueprintId).ifPresent(entry ->
                notifyOverlay("Manual Tool: " + entry.variantAt(variantIndex).title() + " — Right-Click block to place"));
    }

    public static boolean handleManualBlockUse(Player player, BlockPos clickedAnchor) {
        return switch (toolState) {
            case ToolState.Idle _ -> false;
            case ToolState.Armed armed -> {
                Direction facing = player.getDirection();
                placeInternal(armed.blueprintId(), armed.variantIndex(), clickedAnchor, facing, LayerMode.ALL, 0);
                notifyOverlay("Placed " + activeTitle() + " at " + formatPos(clickedAnchor));
                yield true;
            }
            case ToolState.Placed placed -> {
                placeInternal(placed.blueprintId, placed.variantIndex, clickedAnchor, placed.facing, placed.layerMode, placed.activeLayerY);
                notifyOverlay("Moved " + activeTitle() + " to " + formatPos(clickedAnchor));
                yield true;
            }
        };
    }

    public static boolean handleManualShiftAirUse(Player player) {
        return switch (toolState) {
            case ToolState.Idle _ -> false;
            case ToolState.Armed armed -> {
                var entryOpt = LabBlueprintCatalog.byId(armed.blueprintId());
                if (entryOpt.isEmpty()) {
                    yield false;
                }
                var entry = entryOpt.get();
                if (entry.hasMultipleSizes()) {
                    int nextIdx = Math.floorMod(armed.variantIndex() + 1, entry.variants().size());
                    toolState = new ToolState.Armed(armed.blueprintId(), nextIdx, armed.facing());
                    notifyOverlay("Size: " + entry.variantAt(nextIdx).title());
                } else {
                    Direction nextFacing = armed.facing().getClockWise();
                    toolState = new ToolState.Armed(armed.blueprintId(), armed.variantIndex(), nextFacing);
                    notifyOverlay("Facing: " + nextFacing.getName().toUpperCase(java.util.Locale.ROOT));
                }
                yield true;
            }
            case ToolState.Placed placed -> {
                var entryOpt = LabBlueprintCatalog.byId(placed.blueprintId);
                if (entryOpt.isEmpty()) {
                    yield false;
                }
                var entry = entryOpt.get();
                if (entry.hasMultipleSizes()) {
                    int nextIdx = Math.floorMod(placed.variantIndex + 1, entry.variants().size());
                    placeInternal(placed.blueprintId, nextIdx, placed.origin, placed.facing, placed.layerMode, placed.activeLayerY);
                    notifyOverlay("Size: " + activeTitle());
                } else {
                    rotateClockwise();
                }
                yield true;
            }
        };
    }

    public static boolean handleManualLeftClick(Player player) {
        if (!isHoldingManual(player) || toolState instanceof ToolState.Idle) {
            return false;
        }
        if (player.isShiftKeyDown()) {
            clear();
            notifyOverlay("Blueprint hologram cleared");
            return true;
        }
        rotateClockwise();
        return true;
    }

    public static void rotateClockwise() {
        switch (toolState) {
            case ToolState.Idle _ -> {}
            case ToolState.Armed armed -> {
                Direction nextFacing = armed.facing().getClockWise();
                toolState = new ToolState.Armed(armed.blueprintId(), armed.variantIndex(), nextFacing);
                notifyOverlay("Facing: " + nextFacing.getName().toUpperCase(java.util.Locale.ROOT));
            }
            case ToolState.Placed placed -> {
                Direction nextFacing = placed.facing.getClockWise();
                placeInternal(placed.blueprintId, placed.variantIndex, placed.origin, nextFacing, placed.layerMode, placed.activeLayerY);
                notifyOverlay("Rotated " + activeTitle() + " -> " + nextFacing.getName().toUpperCase(java.util.Locale.ROOT));
            }
        }
    }

    public static void updateVariantIfSelected(String blueprintId, int variantIndex) {
        switch (toolState) {
            case ToolState.Armed armed when armed.blueprintId().equals(blueprintId) ->
                    toolState = new ToolState.Armed(blueprintId, variantIndex, armed.facing());
            case ToolState.Placed placed when placed.blueprintId.equals(blueprintId) ->
                    placeInternal(blueprintId, variantIndex, placed.origin, placed.facing, placed.layerMode, placed.activeLayerY);
            default -> {}
        }
    }

    public static boolean nudgeAlongLook(Player player, int step) {
        if (!(toolState instanceof ToolState.Placed placed)) {
            return false;
        }
        Direction lookDir = Direction.orderedByNearest(player)[0];
        BlockPos nextOrigin = placed.origin.relative(lookDir, step);
        placed.origin = nextOrigin;
        notifyOverlay("Nudged " + lookDir.getName().toUpperCase(java.util.Locale.ROOT) + " -> " + formatPos(nextOrigin));
        return true;
    }

    public static boolean cycleLayerScroll(int delta) {
        if (!(toolState instanceof ToolState.Placed placed)) {
            return false;
        }
        int maxY = Math.max(0, placed.layerCount - 1);
        if (placed.layerMode == LayerMode.ALL) {
            placed.layerMode = LayerMode.SINGLE_LAYER;
            placed.activeLayerY = delta > 0 ? 0 : maxY;
        } else {
            int nextY = placed.activeLayerY + (delta > 0 ? 1 : -1);
            if (nextY < 0 || nextY > maxY) {
                placed.layerMode = LayerMode.ALL;
                placed.activeLayerY = 0;
            } else {
                placed.activeLayerY = nextY;
            }
        }
        notifyOverlay("Render Layer: " + activeLayerLabel());
        return true;
    }

    public static void requestCreativeInstantBuild(Minecraft mc, String blueprintId, int variantIndex) {
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer) || !mc.player.isCreative()) {
            notifyOverlay("Instant Build requires Creative Mode");
            return;
        }
        var entryOpt = LabBlueprintCatalog.byId(blueprintId);
        if (entryOpt.isEmpty()) {
            return;
        }
        var variant = entryOpt.get().variantAt(variantIndex);
        BlockPos origin;
        Direction facing;
        if (toolState instanceof ToolState.Placed placed && placed.blueprintId.equals(blueprintId)) {
            origin = placed.origin;
            facing = placed.facing;
        } else {
            facing = mc.player.getDirection();
            int dist = LabBlueprintCatalog.maxHorizontalRadius(variant) + 2;
            origin = mc.player.blockPosition().relative(facing, dist);
        }
        ClientPlayNetworking.send(new BlueprintInstantBuildPayload(blueprintId, variantIndex, origin, facing));
    }

    private static void placeInternal(
            String blueprintId,
            int variantIndex,
            BlockPos anchor,
            Direction facing,
            LayerMode layerMode,
            int activeLayerY
    ) {
        var entryOpt = LabBlueprintCatalog.byId(blueprintId);
        if (entryOpt.isEmpty()) {
            toolState = ToolState.Idle.INSTANCE;
            return;
        }
        var entry = entryOpt.get();
        int safeIdx = Math.floorMod(variantIndex, entry.variants().size());
        var variant = entry.variantAt(safeIdx);
        Direction safeFacing = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        List<LabBlueprintCatalog.BlueprintCell> catalogCells = LabBlueprintCatalog.buildPlacementCells(variant, safeFacing);
        List<GhostCell> built = new ArrayList<>(catalogCells.size());
        for (var cell : catalogCells) {
            built.add(new GhostCell(cell.dx(), cell.dy(), cell.dz(), cell.code()));
        }
        if (built.isEmpty()) {
            toolState = ToolState.Idle.INSTANCE;
            return;
        }
        ToolState.DimensionBinding dim = Minecraft.getInstance().level instanceof Level currentLevel
                ? new ToolState.DimensionBinding.Bound(currentLevel.dimension())
                : ToolState.DimensionBinding.Unbound.INSTANCE;
        int clampedY = Math.max(0, Math.min(Math.max(0, variant.layers().size() - 1), activeLayerY));
        toolState = new ToolState.Placed(
                blueprintId,
                safeIdx,
                variant.title(),
                variant.sizeLabel(),
                variant.layers().size(),
                anchor.immutable(),
                safeFacing,
                dim,
                layerMode,
                clampedY,
                List.copyOf(built)
        );
    }

    private static void notifyOverlay(String msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer) {
            mc.player.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.AQUA));
        }
    }

    private static String formatPos(BlockPos p) {
        return p.getX() + ", " + p.getY() + ", " + p.getZ();
    }

    public static void clear() {
        toolState = ToolState.Idle.INSTANCE;
    }

    public static void resetCaches() {
        clear();
    }

    public static boolean isActive() {
        return !(toolState instanceof ToolState.Idle);
    }

    public static boolean isPlaced() {
        return toolState instanceof ToolState.Placed;
    }

    public static boolean isBlueprintSelected(String blueprintId) {
        return switch (toolState) {
            case ToolState.Idle _ -> false;
            case ToolState.Armed armed -> armed.blueprintId().equals(blueprintId);
            case ToolState.Placed placed -> placed.blueprintId.equals(blueprintId);
        };
    }

    public static String activeBlueprintId() {
        return switch (toolState) {
            case ToolState.Idle _ -> "";
            case ToolState.Armed armed -> armed.blueprintId();
            case ToolState.Placed placed -> placed.blueprintId;
        };
    }

    public static int activeVariantIndex() {
        return switch (toolState) {
            case ToolState.Idle _ -> 0;
            case ToolState.Armed armed -> armed.variantIndex();
            case ToolState.Placed placed -> placed.variantIndex;
        };
    }

    public static Direction activeFacing() {
        return switch (toolState) {
            case ToolState.Idle _ -> Direction.NORTH;
            case ToolState.Armed armed -> armed.facing();
            case ToolState.Placed placed -> placed.facing;
        };
    }

    public static String activeTitle() {
        return switch (toolState) {
            case ToolState.Idle _ -> "";
            case ToolState.Armed armed -> LabBlueprintCatalog.byId(armed.blueprintId())
                    .map(e -> e.variantAt(armed.variantIndex()).title())
                    .orElse("");
            case ToolState.Placed placed -> placed.title;
        };
    }

    public static String activeLayerLabel() {
        if (!(toolState instanceof ToolState.Placed placed)) {
            return "All";
        }
        return switch (placed.layerMode) {
            case ALL -> "All Layers";
            case SINGLE_LAYER -> "Layer Y+" + placed.activeLayerY + " (" + (placed.activeLayerY + 1) + "/" + placed.layerCount + ")";
            case ALL_BELOW -> "Up to Y+" + placed.activeLayerY;
        };
    }

    public static int placedCount() {
        return toolState instanceof ToolState.Placed placed ? placed.placedCount : 0;
    }

    public static int totalCount() {
        return toolState instanceof ToolState.Placed placed ? placed.cells.size() : 0;
    }

    public static ExpectedBlock expectedBlockNameAt(BlockPos targetPos) {
        if (!(toolState instanceof ToolState.Placed placed)) return ExpectedBlock.None.INSTANCE;
        int dx = targetPos.getX() - placed.origin.getX();
        int dy = targetPos.getY() - placed.origin.getY();
        int dz = targetPos.getZ() - placed.origin.getZ();
        for (GhostCell cell : placed.cells) {
            if (cell.dx == dx && cell.dy == dy && cell.dz == dz) {
                return new ExpectedBlock.Named(labelForCode(cell.code));
            }
        }
        return ExpectedBlock.None.INSTANCE;
    }

    public static void collectSubmits(LevelRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel) || !(mc.player instanceof net.minecraft.client.player.LocalPlayer)) {
            return;
        }
        Vec3 cam = context.levelState().cameraRenderState.pos;
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();

        renderChamberFluids(mc.level, cam, poseStack, collector);
        renderChamberCondensation(mc.level, cam, poseStack, collector);
        renderCustomLeashes(mc.level, cam, poseStack, collector);
        renderFallbackCustomRig(mc, cam, poseStack, collector);

        if (toolState instanceof ToolState.Placed placed) {
            renderHologram(mc.level, cam, poseStack, collector, placed);
        }
    }

    private static void renderHologram(Level level, Vec3 cam, PoseStack poseStack, SubmitNodeCollector collector, ToolState.Placed active) {
        if (active.dimension instanceof ToolState.DimensionBinding.Bound(ResourceKey<Level> boundDim)
                && !Objects.equals(boundDim, level.dimension())) {
            clear();
            return;
        }
        long now = System.currentTimeMillis();
        float pulse = 0.75f + 0.25f * (float) Math.sin(now * 0.005);
        int placed = 0;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        List<GhostRender> toRender = new ArrayList<>();
        BlockPos baseOrigin = active.origin;
        for (GhostCell cell : active.cells) {
            BlockPos pos = baseOrigin.offset(cell.dx, cell.dy, cell.dz);
            BlockState actual = level.getBlockState(pos);
            boolean matched = matches(actual, cell.code);
            if (matched) {
                placed++;
                continue;
            }
            boolean visible = switch (active.layerMode) {
                case ALL -> true;
                case SINGLE_LAYER -> cell.dy == active.activeLayerY;
                case ALL_BELOW -> cell.dy <= active.activeLayerY;
            };
            if (!visible) {
                continue;
            }
            boolean wrongBlock = BlueprintHologramMath.isWrongBlock(actual.isAir(), matched);
            int baseColor = wrongBlock ? 0x00EF4444 : colorForCode(cell.code);
            int alpha = Math.round((wrongBlock ? 115 : (cell.code == '_' ? 42 : 76)) * pulse);
            int argb = (alpha << 24) | (baseColor & 0x00FFFFFF);
            toRender.add(new GhostRender(pos, argb, cell.code == '_' && !wrongBlock));
        }
        active.placedCount = placed;
        if (placed >= active.cells.size()) {
            poseStack.popPose();
            clear();
            return;
        }

        if (!toRender.isEmpty()) {
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                for (GhostRender g : toRender) {
                    float inset = g.isAirGap ? 0.22f : 0.04f;
                    float x0 = g.pos.getX() + inset;
                    float y0 = g.pos.getY() + inset;
                    float z0 = g.pos.getZ() + inset;
                    float x1 = g.pos.getX() + 1.0f - inset;
                    float y1 = g.pos.getY() + 1.0f - inset;
                    float z1 = g.pos.getZ() + 1.0f - inset;
                    drawBox(pose, vc, x0, y0, z0, x1, y1, z1, g.argb);
                }
            });
        }
        poseStack.popPose();
    }

    private static void renderChamberFluids(Level level, Vec3 cam, PoseStack poseStack, SubmitNodeCollector collector) {
        var podPositions = TransformationPodBlockEntity.activeFluidPods();
        if (podPositions.isEmpty()) {
            return;
        }
        List<ChamberFluidRender> fluids = new ArrayList<>();
        for (BlockPos pos : podPositions) {
            if (cam.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 2304.0) {
                continue;
            }
            if (level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod) {
                float fill = pod.fluidFillLevel();
                if (fill > 0.005f
                        && pod.activeChamberBounds() instanceof TransformationPodBlockEntity.ChamberBoundsState.Active(var bounds)) {
                    fluids.add(new ChamberFluidRender(bounds, fill));
                }
            }
        }
        if (fluids.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        float ripple = (float) Math.sin(now * 0.0045) * 0.016f;
        float bubblePhase = (now % 2600L) / 2600.0f;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            for (ChamberFluidRender cf : fluids) {
                float x0 = (float) cf.bounds.minX + 0.015f;
                float z0 = (float) cf.bounds.minZ + 0.015f;
                float x1 = (float) cf.bounds.maxX - 0.015f;
                float z1 = (float) cf.bounds.maxZ - 0.015f;
                float y0 = (float) cf.bounds.minY + 0.015f;
                float maxH = Math.max(0.05f, (float) (cf.bounds.maxY - cf.bounds.minY) - 0.03f);
                float h = maxH * Math.max(0.01f, Math.min(1.0f, cf.fill));
                float y1 = Math.min((float) cf.bounds.maxY - 0.015f, y0 + h + (cf.fill < 0.99f ? ripple : 0.0f));
                if (y1 <= y0 + 0.01f) {
                    continue;
                }
                drawBox(pose, vc, x0, y0, z0, x1, y1, z1, 0x3038BDF8);
                float surfBottom = Math.max(y0, y1 - 0.045f);
                drawBox(pose, vc, x0 + 0.005f, surfBottom, z0 + 0.005f, x1 - 0.005f, y1 + 0.002f, z1 - 0.005f, 0x587DD3FC);

                float spanX = Math.max(0.2f, (x1 - x0) - 0.24f);
                float spanZ = Math.max(0.2f, (z1 - z0) - 0.24f);
                float fluidH = y1 - y0;
                if (fluidH > 0.25f) {
                    for (int i = 0; i < 12; i++) {
                        float fx = ((i * 37 + 13) % 100) / 100.0f;
                        float fz = ((i * 53 + 29) % 100) / 100.0f;
                        float rise = (bubblePhase + (i * 0.17f)) % 1.0f;
                        float bx = x0 + 0.12f + fx * spanX;
                        float bz = z0 + 0.12f + fz * spanZ;
                        float by = y0 + 0.06f + rise * (fluidH - 0.14f);
                        float r = 0.045f;
                        drawBox(pose, vc, bx - r, by - r, bz - r, bx + r, by + r, bz + r, 0x66BAE6FD);
                    }
                }
            }
        });
        poseStack.popPose();
    }

    private static void renderChamberCondensation(Level level, Vec3 cam, PoseStack poseStack, SubmitNodeCollector collector) {
        var podPositions = TransformationPodBlockEntity.activeFluidPods();
        if (podPositions.isEmpty()) {
            return;
        }
        List<ChamberCondensationRender> panels = new ArrayList<>();
        for (BlockPos pos : podPositions) {
            if (cam.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 2304.0) {
                continue;
            }
            if (level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod) {
                if (!(pod.activeChamberBounds() instanceof TransformationPodBlockEntity.ChamberBoundsState.Active(var bounds))) {
                    continue;
                }
                float stabP = pod.activePhase() == dev.biosplice.morph.MorphPhase.STABILIZING
                        ? Math.max(0.0f, Math.min(1.0f, (pod.overallProgress() - 0.945f) / 0.055f))
                        : 0.0f;
                int accent = 0x38BDF8;
                var sample = dev.biosplice.morph.ChamberCondensation.evaluate(
                        pod.activePhase(),
                        pod.activeStage(),
                        pod.torsoProgress(),
                        stabP,
                        accent
                );
                if (sample.isVisible()) {
                    panels.add(new ChamberCondensationRender(bounds, sample));
                }
            }
        }
        if (panels.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        float drift = (now % 4200L) / 4200.0f;
        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            for (ChamberCondensationRender cr : panels) {
                var s = cr.sample;
                float x0 = (float) cr.bounds.minX + 0.008f;
                float z0 = (float) cr.bounds.minZ + 0.008f;
                float x1 = (float) cr.bounds.maxX - 0.008f;
                float z1 = (float) cr.bounds.maxZ - 0.008f;
                float y0 = (float) cr.bounds.minY + 0.02f;
                float fullH = Math.max(0.1f, (float) (cr.bounds.maxY - cr.bounds.minY) - 0.04f);
                float mistH = fullH * Math.max(0.15f, s.mistHeightFraction());
                float y1 = y0 + mistH;
                float wallT = 0.018f;
                if (s.fogAlpha() > 0.01f) {
                    int fogA = Math.min(170, Math.max(10, Math.round(s.fogAlpha() * 220.0f)));
                    int fogCol = (fogA << 24) | s.tintRgb();
                    drawBox(pose, vc, x0, y0, z0, x1, y1, z0 + wallT, fogCol);
                    drawBox(pose, vc, x0, y0, z1 - wallT, x1, y1, z1, fogCol);
                    drawBox(pose, vc, x0, y0, z0 + wallT, x0 + wallT, y1, z1 - wallT, fogCol);
                    drawBox(pose, vc, x1 - wallT, y0, z0 + wallT, x1, y1, z1 - wallT, fogCol);
                }
                if (s.dropletAlpha() > 0.02f) {
                    int dropA = Math.min(180, Math.max(12, Math.round(s.dropletAlpha() * 200.0f)));
                    int dropCol = (dropA << 24) | 0xE0F2FE;
                    for (int i = 0; i < 8; i++) {
                        float u = ((i * 29 + 7) % 100) / 100.0f;
                        float dropY = y1 - (((drift + i * 0.13f) % 1.0f) * mistH * 0.85f);
                        float px = x0 + 0.15f + u * Math.max(0.2f, (x1 - x0) - 0.30f);
                        float pz = z0 + 0.15f + u * Math.max(0.2f, (z1 - z0) - 0.30f);
                        drawBox(pose, vc, px - 0.012f, dropY - 0.055f, z0 + 0.016f, px + 0.012f, dropY, z0 + 0.028f, dropCol);
                        drawBox(pose, vc, x0 + 0.016f, dropY - 0.055f, pz - 0.012f, x0 + 0.028f, dropY, pz + 0.012f, dropCol);
                    }
                }
                if (s.purgeSteamAlpha() > 0.01f) {
                    int steamA = Math.min(190, Math.max(12, Math.round(s.purgeSteamAlpha() * 225.0f)));
                    int steamCol = (steamA << 24) | 0xF8FAFC;
                    float steamTop = y0 + fullH * (0.45f + 0.55f * (1.0f - s.purgeSteamAlpha()));
                    drawBox(pose, vc, x0 + 0.04f, y0, z0 + 0.04f, x1 - 0.04f, steamTop, z1 - 0.04f, steamCol);
                }
            }
        });
        poseStack.popPose();
    }

    private static void renderCustomLeashes(Level level, Vec3 cam, PoseStack poseStack, SubmitNodeCollector collector) {
        var links = ClientMorphState.activeLeashes();
        if (links.isEmpty()) return;

        List<float[]> ropeBeams = new ArrayList<>();
        List<float[]> fenceKnots = new ArrayList<>();
        for (var link : links) {
            Entity leashed = level.getEntity(link.leashedEntityId());
            if (!(leashed instanceof Object)) continue;
            Vec3 p0;
            if (link.fenceAnchored()) {
                p0 = new Vec3(link.anchorX(), link.anchorY() + 0.18, link.anchorZ());
                fenceKnots.add(new float[]{(float) p0.x, (float) p0.y, (float) p0.z});
            } else {
                Entity holder = level.getEntity(link.holderEntityId());
                if (!(holder instanceof Object)) continue;
                float yawRad = (float) Math.toRadians(holder.getYRot());
                double sideX = -Math.cos(yawRad) * 0.32;
                double sideZ = -Math.sin(yawRad) * 0.32;
                double fwdX = -Math.sin(yawRad) * 0.22;
                double fwdZ = Math.cos(yawRad) * 0.22;
                p0 = new Vec3(
                        holder.getX() + sideX + fwdX,
                        holder.getY() + holder.getBbHeight() * 0.52,
                        holder.getZ() + sideZ + fwdZ
                );
            }
            Vec3 p1 = new Vec3(leashed.getX(), leashed.getY() + leashed.getBbHeight() * 0.68, leashed.getZ());
            double dist = p0.distanceTo(p1);
            double sag = Math.min(0.85, Math.max(0.06, (6.0 - dist) * 0.13));
            int steps = 16;
            float prevX = (float) p0.x;
            float prevY = (float) p0.y;
            float prevZ = (float) p0.z;
            for (int i = 1; i <= steps; i++) {
                float u = i / (float) steps;
                float x = (float) (p0.x + (p1.x - p0.x) * u);
                float y = (float) (p0.y + (p1.y - p0.y) * u - Math.sin(u * Math.PI) * sag);
                float z = (float) (p0.z + (p1.z - p0.z) * u);
                ropeBeams.add(new float[]{prevX, prevY, prevZ, x, y, z, (i & 1)});
                prevX = x;
                prevY = y;
                prevZ = z;
            }
        }
        if (ropeBeams.isEmpty()) return;

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            for (float[] b : ropeBeams) {
                int color = b[6] > 0.5f ? 0xFFA67C52 : 0xFF7D5836;
                BioSpliceMorphLayer.drawBeam(pose, vc, b[0], b[1], b[2], b[3], b[4], b[5], 0.024f, color);
            }
            for (float[] k : fenceKnots) {
                drawBox(pose, vc, k[0] - 0.15f, k[1] - 0.08f, k[2] - 0.15f, k[0] + 0.15f, k[1] + 0.08f, k[2] + 0.15f, 0xFF8A623C);
            }
        });
        poseStack.popPose();
    }

    private static void renderFallbackCustomRig(Minecraft mc, Vec3 cam, PoseStack poseStack, SubmitNodeCollector collector) {
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
            return;
        }
        List<Integer> chamberIds = ClientMorphState.chamberPlayerIds(mc);
        if (!(chamberIds instanceof Object)) return;
        for (int playerId : chamberIds) {
            net.minecraft.world.entity.Entity raw = (mc.player instanceof net.minecraft.client.player.LocalPlayer && mc.player.getId() == playerId)
                    ? mc.player
                    : mc.level.getEntity(playerId);
            if (!(raw instanceof net.minecraft.world.entity.player.Player subject)) {
                continue;
            }
            if (!ClientMorphState.pushRenderSubject(playerId)) {
                continue;
            }
            try {
                if (!ClientMorphState.isInsideChamber()) {
                    continue;
                }
                MorphPhase phase = ClientMorphState.phase();
                if (!ClientMorphState.isRestrained() && phase != MorphPhase.STABILIZING) {
                    continue;
                }
                var shape = PlayerShape.getCurrentShape(subject);
                if (!(shape instanceof Object)) {
                    continue;
                }
                if (MobMorphRigLayer.wasPlayerRigRenderedRecently(playerId, 120L)) {
                    continue;
                }
                float helmetP = ClientMorphState.helmetProgress();
                float wristP = ClientMorphState.wristRestraintProgress();
                float ankleP = ClientMorphState.ankleRestraintProgress();
                if (helmetP <= 0.01f && wristP <= 0.05f && ankleP <= 0.05f) {
                    continue;
                }
                int ticks = ClientMorphState.elapsedTicks();
                boolean injecting = phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH;
                float pulsePos = (ticks % 20) / 20.0f;
                float bbH = Math.max(0.45f, Math.min(3.2f, Math.max(shape.getBbHeight(), subject.getBbHeight())));
                float bbW = Math.max(0.35f, Math.min(1.6f, Math.max(shape.getBbWidth(), subject.getBbWidth())));
                float headHalf = Math.max(0.22f, Math.min(0.42f, bbW * 0.54f));
                float headTopY = 1.50f - bbH - 0.04f;
                float headH = Math.max(0.30f, Math.min(0.58f, bbH * 0.44f));
                float halfW = Math.max(0.22f, bbW * 0.56f);
                float upperArmY = 1.50f - bbH * 0.56f;
                float lowerArmY = 1.50f - bbH * 0.18f;
                double helmetWorldY = ClientMorphState.helmetY();
                float relHelmet = helmetWorldY > 0.0
                        ? (float) (helmetWorldY - subject.getY())
                        : 2.6f;
                float ceilingY = Math.min(headTopY - 0.35f, 1.501f - (Math.max(1.2f, Math.min(6.5f, relHelmet)) + 0.35f));
                float bodyRot = subject.yBodyRot;
                dev.biosplice.morph.RestraintRigKinematics.ArmRigState rigState = ClientMorphState.rigState();

                poseStack.pushPose();
                poseStack.translate(subject.getX() - cam.x, subject.getY() - cam.y, subject.getZ() - cam.z);
                poseStack.mulPose(new org.joml.Matrix4f().rotate(Axis.YP.rotationDegrees(180.0f - bodyRot)));
                poseStack.scale(-1.0f, -1.0f, 1.0f);
                poseStack.translate(0.0f, -1.501f, 0.0f);
                collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                    if (helmetP > 0.01f) {
                        float dropSpan = Math.max(0.85f, headTopY - ceilingY);
                        float dropOffset = (1.0f - helmetP) * dropSpan;
                        float top = headTopY - dropOffset;
                        float bot = top + headH;
                        float rim = Math.max(0.045f, Math.min(0.08f, headH * 0.16f));
                        BioSpliceMorphLayer.drawBox(pose, vc, -headHalf, top, -headHalf, headHalf, top + rim, headHalf, 0xEE111827);
                        BioSpliceMorphLayer.drawBox(pose, vc, -headHalf, bot - rim, -headHalf, headHalf, bot, headHalf, 0xEE111827);
                        BioSpliceMorphLayer.drawBox(pose, vc, -headHalf + 0.01f, top + rim, -headHalf + 0.01f, headHalf - 0.01f, bot - rim, headHalf - 0.01f, 0x8822D3EE);
                        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, ceilingY, 0.0f, 0.0f, top + 0.02f, 0.0f, 0.045f, 0xCC1E293B);
                        if (injecting) {
                            float t0 = pulsePos;
                            float t1 = Math.min(1.0f, t0 + 0.14f);
                            float py0 = ceilingY + (top - ceilingY) * t0;
                            float py1 = ceilingY + (top - ceilingY) * t1;
                            BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, py0, 0.0f, 0.0f, py1, 0.0f, 0.062f, 0xEE38BDF8);
                        }
                    }
                    if (wristP > 0.05f || ankleP > 0.05f) {
                        List<float[]> activeTargets = new ArrayList<>();
                        if (wristP > 0.05f) {
                            activeTargets.add(new float[]{-halfW, upperArmY, 0.0f, wristP});
                            activeTargets.add(new float[]{halfW, upperArmY, 0.0f, wristP});
                        }
                        if (ankleP > 0.05f) {
                            activeTargets.add(new float[]{-halfW * 0.85f, lowerArmY, 0.0f, ankleP});
                            activeTargets.add(new float[]{halfW * 0.85f, lowerArmY, 0.0f, ankleP});
                        }
                        float armP = Math.max(wristP, ankleP);
                        BioSpliceMorphLayer.renderConnectedArms(mc, subject, bodyRot, activeTargets.toArray(new float[0][]), armP, injecting, pulsePos, 1.0f, rigState, pose, vc);
                    }
                });
                poseStack.popPose();
            } finally {
                ClientMorphState.popRenderSubject();
            }
        }
    }

    private static boolean matches(BlockState state, char code) {
        Block b = state.getBlock();
        return switch (code) {
            case 'C' -> b instanceof LabCasingBlock
                    || b instanceof AirlockDoorBlock
                    || b instanceof TransformationPodBlock
                    || b instanceof BioFusionControllerBlock
                    || b instanceof BioConveyorControllerBlock
                    || b instanceof CloneVatControllerBlock
                    || b instanceof CloneVatIntakeBlock
                    || b instanceof BioPipeBlock
                    || b instanceof LabMonitorBlock;
            case 'G' -> b instanceof ContainmentGlassBlock
                    || b instanceof ContainmentGlassCubeBlock
                    || b instanceof CloneVatGlassProxyBlock
                    || b instanceof net.minecraft.world.level.block.TransparentBlock
                    || b instanceof net.minecraft.world.level.block.IronBarsBlock;
            case 'D' -> b instanceof AirlockDoorBlock;
            case 'O' -> b instanceof TransformationPodBlock;
            case 'A' -> b instanceof RestraintArmBlock;
            case 'H' -> b instanceof StasisHelmetRigBlock;
            case 'P' -> b instanceof BioPipeBlock;
            case 'U' -> b instanceof BioFluidPumpBlock;
            case 'E' -> b instanceof DnaAnalyzerBlock;
            case 'B' -> b instanceof BioIntakePortBlock;
            case 'S' -> b instanceof DnaSplicerBlock;
            case 'V' -> b instanceof VialPurifierBlock;
            case 'X' -> b instanceof BloodExtractorBlock;
            case 'F' -> b instanceof CryoFreezerBlock;
            case 'M' -> b instanceof LabMonitorBlock;
            case 'K' -> b instanceof BioConveyorControllerBlock;
            case 'N' -> b instanceof BioFusionControllerBlock;
            case 'R' -> b instanceof DissolutionBoothCoreBlock;
            case 'T' -> b instanceof BioConveyorBeltBlock;
            case 'I' -> b instanceof BioIntakeGateBlock;
            case 'L' -> b instanceof BioEmitterArmBlock;
            case 'Q' -> b instanceof DnaReconfiguratorBlock;
            case 'Z' -> b instanceof BioLinkRouterBlock;
            case 'Y' -> b instanceof UplinkDishBlock;
            case 'v' -> b instanceof CloneVatControllerBlock;
            case 'k' -> b instanceof CloneVatIntakeBlock;
            case 'd' -> b instanceof DroneStationCoreBlock;
            case 'y' -> b instanceof DroneSupplyBayBlock;
            case 't' -> b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock;
            case 'r' -> b instanceof PerfusionReservoirBlock;
            case 's' -> b instanceof StainedGlassBlock
                    || b instanceof ContainmentGlassCubeBlock
                    || b instanceof CloneVatGlassProxyBlock;
            case 'W' -> state.is(Blocks.WATER);
            case '_' -> state.isAir();
            default -> true;
        };
    }

    private static int colorForCode(char code) {
        return switch (code) {
            case 'C' -> 0x38BDF8;
            case 'G', 's' -> 0x67E8F9;
            case 'D' -> 0x4ADE80;
            case 'O', 'B', 'K', 'N', 'Q', 'v', 'd' -> 0xFACC15;
            case 'A', 'H', 'L' -> 0xC084FC;
            case 'R' -> 0xF43F5E;
            case 'T', 'I', 'Z', 'k', 'y' -> 0x34D399;
            case 'W', 'U', 'Y' -> 0x0EA5E9;
            case '_' -> 0x22D3EE;
            default -> 0x7DD3FC;
        };
    }

    private static String labelForCode(char code) {
        return switch (code) {
            case 'C' -> "Bio-Lab Casing (or Glass)";
            case 'G' -> "Lab Glass (or Casing)";
            case 'D' -> "Containment Airlock Door";
            case 'O' -> "Pod Controller";
            case 'A' -> "Robotic Restraint Arm";
            case 'H' -> "Stasis Helmet Rig";
            case 'P' -> "Bio-Fluid Pipe";
            case 'U' -> "Bio-Fluid Pump";
            case 'E' -> "DNA Extractor";
            case 'B' -> "Bio-Grinder Press";
            case 'S' -> "DNA Splicer";
            case 'V' -> "Vial Purifier";
            case 'X' -> "Blood Extractor Station";
            case 'F' -> "Cryo-Freezer";
            case 'M' -> "Lab Console Monitor";
            case 'K' -> "Bio-Conveyor Controller";
            case 'N' -> "Bio-Fusion Controller";
            case 'R' -> "Dissolution Booth Core";
            case 'T' -> "Bio-Conveyor Belt";
            case 'I' -> "Bio-Intake Gate";
            case 'L' -> "Bio-Emitter Arm";
            case 'Q' -> "DNA Reconfigurator";
            case 'Z' -> "Bio-Link Router";
            case 'Y' -> "Phased-Array Uplink Dish";
            case 'v' -> "Bio-Replicator Core";
            case 'k' -> "Bio-Replicator Port";
            case 'd' -> "Drone Station Core";
            case 'y' -> "Drone Supply Bay";
            case 't' -> "Perfusion Tubing (or Bio-Pipe)";
            case 'r' -> "Perfusion Reservoir";
            case 's' -> "Lab Glass or Stained Glass";
            case 'W' -> "Water Source";
            case '_' -> "Keep Open Air Gap!";
            default -> "Lab Block";
        };
    }

    private static void drawBox(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a, 0, 0, 1);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a, 0, 0, -1);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a, -1, 0, 0);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a, 1, 0, 0);
        quad(pose, vc, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b, a, 0, 1, 0);
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a, 0, -1, 0);
    }

    private static void quad(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            float nx, float ny, float nz
    ) {
        int light = 0xF000F0;
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    private record GhostCell(int dx, int dy, int dz, char code) {}
    private record GhostRender(BlockPos pos, int argb, boolean isAirGap) {}
    private record ChamberFluidRender(net.minecraft.world.phys.AABB bounds, float fill) {}

    private record ChamberCondensationRender(net.minecraft.world.phys.AABB bounds, dev.biosplice.morph.ChamberCondensation.CondensationSample sample) {}
}
