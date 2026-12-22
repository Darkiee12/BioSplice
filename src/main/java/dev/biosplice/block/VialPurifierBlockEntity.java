package dev.biosplice.block;

import net.minecraft.world.level.Level;
import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.item.PurifiableVial;
import dev.biosplice.menu.VialPurifierMenu;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

public class VialPurifierBlockEntity extends BioContainerBlockEntity {
    private static final int TOTAL_TICKS = 60;
    private static final int MAX_WATER = 100;
    private static final int[] TOP_SLOTS = {0};
    private static final int[] SIDE_SLOTS = {1};
    private static final int[] BOTTOM_SLOTS = {2, 1};
    private int waterLevel;
    private int progress;
    private int clientDirtyCount;
    private int clientCleanCount;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> Math.min(100, (int) Math.round((progress * 100.0) / TOTAL_TICKS));
                case 1 -> waterLevel;
                default -> 0;
            };
        }
        @Override public void set(int index, int value) {}
        @Override public int getCount() { return 2; }
    };

    public VialPurifierBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.VIAL_PURIFIER_BE, pos, state, 3);
    }

    public boolean acceptDirtyVial(int count) {
        if (count <= 0) return false;
        ItemStack dirty = items.get(0);
        if (dirty.isEmpty()) {
            items.set(0, new ItemStack(BioSpliceRegistries.DIRTY_VIAL, Math.min(16, count)));
            setChanged();
            syncUpdate();
            return true;
        }
        if (dirty.is(BioSpliceRegistries.DIRTY_VIAL) && dirty.getCount() < 16) {
            dirty.grow(Math.min(count, 16 - dirty.getCount()));
            setChanged();
            syncUpdate();
            return true;
        }
        return false;
    }

    public static boolean isPurifiableVial(ItemStack stack) {
        return PurifiableVial.isPurifiable(stack);
    }

    public boolean quickInsertDirty(ItemStack stack) {
        if (!isPurifiableVial(stack) || stack.isEmpty()) return false;
        ItemStack dirty = items.get(0);
        int room = dirty.isEmpty() ? 16 : (ItemStack.isSameItemSameComponents(dirty, stack) ? 16 - dirty.getCount() : 0);
        if (room <= 0) return false;
        int move = Math.min(room, stack.getCount());
        if (dirty.isEmpty()) {
            items.set(0, stack.split(move));
        } else {
            dirty.grow(move);
            stack.shrink(move);
        }
        setChanged();
        syncUpdate();
        return true;
    }

    public boolean quickPourWater() {
        if (waterLevel > MAX_WATER - 25) return false;
        waterLevel = Math.min(MAX_WATER, waterLevel + 50);
        setChanged();
        syncUpdate();
        return true;
    }

    public ItemStack quickExtractClean() {
        ItemStack out = items.get(2);
        if (out.isEmpty()) return ItemStack.EMPTY;
        ItemStack copy = out.copy();
        items.set(2, ItemStack.EMPTY);
        setChanged();
        syncUpdate();
        return copy;
    }

    public void serverTick() {
        if (!(this.level instanceof Level)) return;
        if (items.get(1).is(Items.WATER_BUCKET) && waterLevel <= MAX_WATER - 25) {
            waterLevel = Math.min(MAX_WATER, waterLevel + 50);
            items.set(1, new ItemStack(Items.BUCKET));
            setChanged();
            syncUpdate();
        }
        if (waterLevel < MAX_WATER && this.level.getGameTime() % 20 == 0) {
            if (hasConnectedWaterSource()) {
                waterLevel = Math.min(MAX_WATER, waterLevel + 25);
                setChanged();
                syncUpdate();
            } else {
                if (findConnectedPump() instanceof TransformationPodBlockEntity.ConnectedPump.Found(BioFluidPumpBlockEntity pump)
                        && pump.consumeWater(1)) {
                    waterLevel = Math.min(MAX_WATER, waterLevel + 50);
                    setChanged();
                    syncUpdate();
                }
            }
        }
        if (!items.get(2).isEmpty() && this.level.getGameTime() % 20 == 0) {
            tryRouteCleanVial();
        }
        ItemStack dirty = items.get(0);
        ItemStack out = items.get(2);
        boolean canOut = out.isEmpty() || (out.is(BioSpliceRegistries.EMPTY_VIAL) && out.getCount() < 16);
        if (!isPurifiableVial(dirty) || waterLevel < 10 || !canOut) {
            if (progress > 0) {
                progress = 0;
                setChanged();
                syncUpdate();
            }
            return;
        }
        progress++;
        if (progress == 1 || progress % 4 == 0) {
            syncUpdate();
        }
        if (this.level instanceof ServerLevel sl && progress % 6 == 0) {
            BioSpliceParticles.send(sl, ParticleTypes.SPLASH,
                    worldPosition.getX() + 0.5, worldPosition.getY() + 1.05, worldPosition.getZ() + 0.5,
                    4, 0.2, 0.08, 0.2, 0.02);
        }
        if (progress >= TOTAL_TICKS) {
            progress = 0;
            dirty.shrink(1);
            waterLevel = Math.max(0, waterLevel - 10);
            if (out.isEmpty()) {
                items.set(2, new ItemStack(BioSpliceRegistries.EMPTY_VIAL));
            } else {
                out.grow(1);
            }
            WorldAudio.play(this.level, worldPosition, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.BLOCKS, 0.8f, 1.4f);
            tryRouteCleanVial();
            setChanged();
            syncUpdate();
        }
    }

    private void tryRouteCleanVial() {
        if (!(this.level instanceof Level)) return;
        ItemStack out = items.get(2);
        if (!out.is(BioSpliceRegistries.EMPTY_VIAL) || out.isEmpty()) return;

        Queue<BlockPos> q = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        q.add(worldPosition);
        seen.add(worldPosition);
        int steps = 0;
        while (!q.isEmpty() && steps < 48) {
            BlockPos cur = q.poll();
            steps++;
            for (Direction d : Direction.values()) {
                BlockPos next = cur.relative(d);
                if (!seen.add(next)) continue;
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof DnaAnalyzerBlockEntity analyzer && !analyzer.hasVial()) {
                    if (analyzer.insertVial(out)) {
                        setChanged();
                        syncUpdate();
                        return;
                    }
                }
                if (cur.equals(worldPosition) && be instanceof Container container
                        && !(be instanceof VialPurifierBlockEntity)
                        && !(be instanceof DnaSplicerBlockEntity)
                        && !(be instanceof TransformationPodBlockEntity)
                        && !(be instanceof CryoFreezerBlockEntity)) {
                    for (int i = 0; i < container.getContainerSize(); i++) {
                        ItemStack slot = container.getItem(i);
                        if (slot.isEmpty()) {
                            container.setItem(i, out.split(1));
                            container.setChanged();
                            setChanged();
                            syncUpdate();
                            return;
                        } else if (slot.is(BioSpliceRegistries.EMPTY_VIAL) && slot.getCount() < slot.getMaxStackSize()) {
                            slot.grow(1);
                            out.shrink(1);
                            container.setChanged();
                            setChanged();
                            syncUpdate();
                            return;
                        }
                    }
                }
                if (this.level.getBlockState(next).getBlock() instanceof BioPipeBlock) {
                    q.add(next);
                }
            }
        }
    }

    private boolean hasConnectedWaterSource() {
        if (!(this.level instanceof Level)) return false;
        Queue<BlockPos> q = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        q.add(worldPosition);
        seen.add(worldPosition);
        int steps = 0;
        while (!q.isEmpty() && steps < 48) {
            BlockPos cur = q.poll();
            steps++;
            for (Direction d : Direction.values()) {
                BlockPos next = cur.relative(d);
                if (!seen.add(next)) continue;
                BlockState st = this.level.getBlockState(next);
                if (st.is(Blocks.WATER) || st.getFluidState().is(FluidTags.WATER)) return true;
                if (st.getBlock() instanceof BioPipeBlock) q.add(next);
            }
        }
        return false;
    }

    private TransformationPodBlockEntity.ConnectedPump findConnectedPump() {
        Queue<BlockPos> q = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        q.add(worldPosition);
        seen.add(worldPosition);
        if (!(this.level instanceof net.minecraft.world.level.Level lvl)) {
            return TransformationPodBlockEntity.ConnectedPump.Absent.INSTANCE;
        }
        int steps = 0;
        while (!q.isEmpty() && steps < 48) {
            BlockPos cur = q.poll();
            steps++;
            for (Direction d : Direction.values()) {
                BlockPos next = cur.relative(d);
                if (!seen.add(next)) continue;
                if (lvl.getBlockEntity(next) instanceof BioFluidPumpBlockEntity pump) return new TransformationPodBlockEntity.ConnectedPump.Found(pump);
                if (lvl.getBlockState(next).getBlock() instanceof BioPipeBlock) q.add(next);
            }
        }
        return TransformationPodBlockEntity.ConnectedPump.Absent.INSTANCE;
    }

    public int getWaterLevel() { return waterLevel; }
    public int getDirtyCount() { return clientDirtyCount; }
    public int getCleanCount() { return clientCleanCount; }
    public int getProgressTicks() { return progress; }
    public int getTotalTicks() { return TOTAL_TICKS; }
    public boolean isPurifying() { return progress > 0 && (isPurifiableVial(items.get(0)) || clientDirtyCount > 0); }

    public float visualProgress(float partialTicks) {
        if (!isPurifying()) {
            return 0.0f;
        }
        float pt = Float.isFinite(partialTicks) ? Math.max(0.0f, Math.min(1.0f, partialTicks)) : 0.0f;
        return Math.max(0.0f, Math.min(1.0f, (progress + pt) / (float) TOTAL_TICKS));
    }

    public int getInputLiquidColor() {
        ItemStack dirty = items.get(0);
        if (dirty.isEmpty()) {
            return VialPurifierAnimation.DIRTY_RESIDUE_RGB;
        }
        DnaVialComponent dna = dirty.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        if (dna instanceof DnaVialComponent) {
            if (dna.isHuman()) {
                return 0xEF4444;
            }
            return MobCompatRegistry.resolveAccentColor(dna.mobId(), dna.variant()) & 0x00FFFFFF;
        }
        if (dirty.is(BioSpliceRegistries.SPLICED_DNA_VIAL)) {
            return 0xC026D3;
        }
        if (dirty.is(BioSpliceRegistries.DIRTY_VIAL)) {
            return VialPurifierAnimation.DIRTY_RESIDUE_RGB;
        }
        return 0xDC2626;
    }

    public int getProgressPercent() { return Math.min(100, (int) Math.round((progress * 100.0) / TOTAL_TICKS)); }

    @Override public Component getDisplayName() { return Component.literal("Vial Purifier"); }
    @Override public @Nullable AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new VialPurifierMenu(id, inv, this, this.data); }

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.UP) return TOP_SLOTS;
        if (side == Direction.DOWN) return BOTTOM_SLOTS;
        return SIDE_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        if (slot == 0) return direction == Direction.UP && isPurifiableVial(stack);
        if (slot == 1) return direction != Direction.UP && direction != Direction.DOWN && stack.is(Items.WATER_BUCKET) && items.get(1).isEmpty();
        return false;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        return direction == Direction.DOWN && (slot == 2 || (slot == 1 && stack.is(Items.BUCKET)));
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (slot == 0) return isPurifiableVial(stack);
        if (slot == 1) return stack.is(Items.WATER_BUCKET);
        return false;
    }

    @Override
    protected void saveMachineData(ValueOutput output) {
        output.putInt("water_level", this.waterLevel);
        output.putInt("progress", this.progress);
        output.putInt("dirty_count", isPurifiableVial(items.get(0)) ? items.get(0).getCount() : 0);
        output.putInt("clean_count", items.get(2).is(BioSpliceRegistries.EMPTY_VIAL) ? items.get(2).getCount() : 0);
    }

    @Override
    protected void loadMachineData(ValueInput input) {
        this.waterLevel = input.getIntOr("water_level", 0);
        this.progress = input.getIntOr("progress", 0);
        this.clientDirtyCount = input.getIntOr("dirty_count", isPurifiableVial(items.get(0)) ? items.get(0).getCount() : 0);
        this.clientCleanCount = input.getIntOr("clean_count", items.get(2).is(BioSpliceRegistries.EMPTY_VIAL) ? items.get(2).getCount() : 0);
    }
}
