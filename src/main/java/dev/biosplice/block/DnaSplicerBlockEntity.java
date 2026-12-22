package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.item.SplicedVialItem;
import dev.biosplice.menu.DnaSplicerMenu;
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
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

public class DnaSplicerBlockEntity extends BioContainerBlockEntity {
    private static final int TOTAL_TICKS = 80;
    private static final int[] INPUT_SLOTS = {0, 1};
    private static final int[] OUTPUT_SLOTS = {2, 3};
    private int progress;

    private boolean clientHasSource;
    private boolean clientHasTarget;
    private boolean clientHasOutput;
    private int clientSourceColor = 0xFF22D3EE;
    private int clientTargetColor = 0xFF4ADE80;
    private int clientProgress;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> Math.min(100, (int) Math.round((progress * 100.0) / TOTAL_TICKS));
                case 1 -> previewPurity();
                default -> 0;
            };
        }

        @Override public void set(int index, int value) {}
        @Override public int getCount() { return 2; }
    };

    private sealed interface SlotVial permits SlotVial.Empty, SlotVial.Present {
        enum Empty implements SlotVial { INSTANCE }
        record Present(DnaVialComponent component) implements SlotVial {}
    }

    private sealed interface ConnectedPurifier permits ConnectedPurifier.None, ConnectedPurifier.Found {
        enum None implements ConnectedPurifier { INSTANCE }
        record Found(VialPurifierBlockEntity purifier) implements ConnectedPurifier {}
    }

    public DnaSplicerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.DNA_SPLICER_BE, pos, state, 4);
    }

    private int previewPurity() {
        Level lvl = this.level;
        if (!(lvl instanceof Level)
                || !(getVial(0) instanceof SlotVial.Present(DnaVialComponent a))
                || !(getVial(1) instanceof SlotVial.Present(DnaVialComponent b))) {
            return 0;
        }
        long now = lvl.getGameTime();
        int pA = a.effectivePurity(now);
        int pB = b.effectivePurity(now);
        if (a.canRefineWith(b, now)) {
            return PurityMath.refinePurity(pA, pB);
        }
        return Math.min(pA, pB);
    }

    public static boolean isValidInputVial(ItemStack stack) {
        if (!stack.is(BioSpliceRegistries.DNA_VIAL)) return false;
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        return comp instanceof DnaVialComponent && comp.isValid();
    }

    private SlotVial getVial(int slot) {
        ItemStack s = items.get(slot);
        if (!s.is(BioSpliceRegistries.DNA_VIAL)) {
            return SlotVial.Empty.INSTANCE;
        }
        DnaVialComponent comp = s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        return comp instanceof DnaVialComponent ? new SlotVial.Present(comp) : SlotVial.Empty.INSTANCE;
    }

    private static int colorFor(SlotVial slot, int fallback) {
        if (!(slot instanceof SlotVial.Present(DnaVialComponent comp))) return fallback;
        if (comp.isHuman()) return 0xFFEF4444;
        return MobDnaProfile.byId(comp.mobId()).map(MobDnaProfile::accentColor).orElse(fallback);
    }

    public boolean quickInsertVial(ItemStack stack) {
        if (!isValidInputVial(stack)) return false;
        if (items.get(0).isEmpty()) {
            items.set(0, stack.split(1));
            setChanged();
            syncUpdate();
            return true;
        }
        if (items.get(1).isEmpty()) {
            items.set(1, stack.split(1));
            setChanged();
            syncUpdate();
            return true;
        }
        return false;
    }

    public ItemStack quickExtractVial() {
        int[] order = {2, 3, 1, 0};
        for (int slot : order) {
            if (!items.get(slot).isEmpty()) {
                ItemStack out = items.get(slot).copy();
                items.set(slot, ItemStack.EMPTY);
                if (slot < 2) {
                    ruinIncompleteSplice(slot);
                }
                setChanged();
                syncUpdate();
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    private void ruinIncompleteSplice(int removedSlot) {
        if (this.progress <= 0 || this.progress >= TOTAL_TICKS) {
            this.progress = 0;
            return;
        }
        this.progress = 0;
        int otherSlot = removedSlot == 0 ? 1 : 0;
        if (!items.get(otherSlot).isEmpty()) {
            items.set(otherSlot, ItemStack.EMPTY);
            ItemStack out = items.get(2);
            if (out.isEmpty()) {
                items.set(2, new ItemStack(BioSpliceRegistries.WASTED_VIAL));
            } else if (out.is(BioSpliceRegistries.WASTED_VIAL) && out.getCount() < 16) {
                out.grow(1);
            } else {
                items.set(otherSlot, new ItemStack(BioSpliceRegistries.WASTED_VIAL));
            }
            if (this.level instanceof Level) {
                playSplicerSound(this.level, SoundEvents.FIRE_EXTINGUISH, 0.7f, 0.9f);
            }
        }
    }

    private void playSplicerSound(Level lvl, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        WorldAudio.play(lvl, worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
    }

    public void serverTick() {
        Level lvl = this.level;
        if (!(lvl instanceof Level)) return;
        if (!items.get(3).isEmpty() && lvl.getGameTime() % 20 == 0
                && findConnectedPurifier(lvl) instanceof ConnectedPurifier.Found(VialPurifierBlockEntity purifier)
                && purifier.acceptDirtyVial(1)) {
            items.get(3).shrink(1);
            setChanged();
            syncUpdate();
        }
        if (!(getVial(0) instanceof SlotVial.Present(DnaVialComponent src))
                || !(getVial(1) instanceof SlotVial.Present(DnaVialComponent dst))) {
            if (this.progress > 0) {
                this.progress = 0;
                setChanged();
                syncUpdate();
            }
            return;
        }
        long now = lvl.getGameTime();
        boolean canRefine = src.canRefineWith(dst, now);
        boolean sameAtMax = src.isSameTargetAs(dst) && !canRefine;
        boolean willWaste = !src.isValid() || !dst.isValid();
        ItemStack out2 = items.get(2);
        boolean canOut2 = out2.isEmpty() || (willWaste && out2.is(BioSpliceRegistries.WASTED_VIAL) && out2.getCount() < 16);
        boolean canOutput = canOut2 && (items.get(3).isEmpty() || (items.get(3).is(BioSpliceRegistries.DIRTY_VIAL) && items.get(3).getCount() < 16));
        if (sameAtMax || !canOutput) {
            if (this.progress > 0) {
                this.progress = 0;
                setChanged();
                syncUpdate();
            }
            return;
        }
        boolean started = (this.progress == 0);
        this.progress++;
        if (started || this.progress % 10 == 0) {
            syncUpdate();
        }
        if (lvl instanceof ServerLevel sl && this.progress % 8 == 0) {
            BioSpliceParticles.send(sl, ParticleTypes.ELECTRIC_SPARK,
                    worldPosition.getX() + 0.5, worldPosition.getY() + 0.78, worldPosition.getZ() + 0.5,
                    3, 0.16, 0.08, 0.16, 0.01);
        }
        if (this.progress >= TOTAL_TICKS) {
            this.progress = 0;
            items.set(0, ItemStack.EMPTY);
            items.set(1, ItemStack.EMPTY);
            if (canRefine) {
                ItemStack refined = new ItemStack(BioSpliceRegistries.DNA_VIAL);
                refined.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, src.refineWith(dst, now));
                items.set(2, refined);
                playSplicerSound(lvl, SoundEvents.AMETHYST_BLOCK_CHIME, 0.85f, 1.35f);
            } else if (willWaste) {
                if (out2.isEmpty()) {
                    items.set(2, new ItemStack(BioSpliceRegistries.WASTED_VIAL));
                } else {
                    out2.grow(1);
                }
                playSplicerSound(lvl, SoundEvents.FIRE_EXTINGUISH, 0.75f, 0.85f);
            } else {
                items.set(2, SplicedVialItem.create(src, dst, now));
                playSplicerSound(lvl, SoundEvents.BEACON_ACTIVATE, 0.7f, 1.5f);
            }
            boolean routedDirty = findConnectedPurifier(lvl) instanceof ConnectedPurifier.Found(VialPurifierBlockEntity purifier)
                    && purifier.acceptDirtyVial(1);
            if (!routedDirty) {
                if (items.get(3).isEmpty()) {
                    items.set(3, new ItemStack(BioSpliceRegistries.DIRTY_VIAL));
                } else {
                    items.get(3).grow(1);
                }
            }
            setChanged();
            syncUpdate();
        }
    }

    private ConnectedPurifier findConnectedPurifier(Level lvl) {
        Queue<BlockPos> q = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        q.add(worldPosition);
        seen.add(worldPosition);
        int steps = 0;
        while (!q.isEmpty() && steps < 64) {
            BlockPos cur = q.poll();
            steps++;
            for (Direction d : Direction.values()) {
                BlockPos next = cur.relative(d);
                if (!seen.add(next)) continue;
                if (lvl.getBlockEntity(next) instanceof VialPurifierBlockEntity purifier) {
                    return new ConnectedPurifier.Found(purifier);
                }
                if (lvl.getBlockState(next).getBlock() instanceof BioPipeBlock) q.add(next);
            }
        }
        return ConnectedPurifier.None.INSTANCE;
    }

    public boolean clientHasSource() { return clientHasSource; }
    public boolean clientHasTarget() { return clientHasTarget; }
    public boolean clientHasOutput() { return clientHasOutput; }
    public int clientSourceColor() { return clientSourceColor; }
    public int clientTargetColor() { return clientTargetColor; }
    public int clientProgressPercent() { return Math.min(100, (int) Math.round((clientProgress * 100.0) / TOTAL_TICKS)); }
    public boolean isSplicing() { return clientProgress > 0; }

    @Override public Component getDisplayName() { return Component.literal("DNA Splicer"); }
    @Override public @Nullable AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new DnaSplicerMenu(id, inv, this, this.data); }
    @Override public ItemStack removeItem(int slot, int amount) { ItemStack o = ContainerHelper.removeItem(items, slot, amount); if (!o.isEmpty()) { if (slot < 2) ruinIncompleteSplice(slot); setChanged(); syncUpdate(); } return o; }
    @Override public void setItem(int slot, ItemStack stack) { if (slot < 2 && stack.isEmpty() && !items.get(slot).isEmpty()) { items.set(slot, stack); ruinIncompleteSplice(slot); } else { items.set(slot, stack); } setChanged(); syncUpdate(); }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        return direction != Direction.DOWN && (slot == 0 || slot == 1) && isValidInputVial(stack) && items.get(slot).isEmpty();
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        return direction == Direction.DOWN && (slot == 2 || slot == 3);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return (slot == 0 || slot == 1) && isValidInputVial(stack);
    }

    @Override
    protected void saveMachineData(ValueOutput output) {
        output.putInt("progress", this.progress);
        output.putBoolean("has_src", !items.get(0).isEmpty());
        output.putBoolean("has_dst", !items.get(1).isEmpty());
        output.putBoolean("has_out", !items.get(2).isEmpty());
        output.putInt("src_col", colorFor(getVial(0), 0xFF22D3EE));
        output.putInt("dst_col", colorFor(getVial(1), 0xFF4ADE80));
    }

    @Override
    protected void loadMachineData(ValueInput input) {
        this.clientProgress = input.getIntOr("progress", 0);
        this.progress = this.clientProgress;
        this.clientHasSource = input.getBooleanOr("has_src", !items.get(0).isEmpty());
        this.clientHasTarget = input.getBooleanOr("has_dst", !items.get(1).isEmpty());
        this.clientHasOutput = input.getBooleanOr("has_out", !items.get(2).isEmpty());
        this.clientSourceColor = input.getIntOr("src_col", colorFor(getVial(0), 0xFF22D3EE));
        this.clientTargetColor = input.getIntOr("dst_col", colorFor(getVial(1), 0xFF4ADE80));
    }
}
