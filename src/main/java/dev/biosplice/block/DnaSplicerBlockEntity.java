package dev.biosplice.block;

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

public class DnaSplicerBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    private static final int TOTAL_TICKS = 80;
    private static final int[] INPUT_SLOTS = {0, 1};
    private static final int[] OUTPUT_SLOTS = {2, 3};
    private final NonNullList<ItemStack> items = NonNullList.withSize(4, ItemStack.EMPTY);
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

    public DnaSplicerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.DNA_SPLICER_BE, pos, state);
    }

    private int previewPurity() {
        DnaVialComponent a = getVial(0);
        DnaVialComponent b = getVial(1);
        if (a == null || b == null || this.level == null) return 0;
        long now = this.level.getGameTime();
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
        return comp != null && comp.isValid();
    }

    private DnaVialComponent getVial(int slot) {
        ItemStack s = items.get(slot);
        return s.is(BioSpliceRegistries.DNA_VIAL) ? s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT) : null;
    }

    private static int colorFor(DnaVialComponent comp, int fallback) {
        if (comp == null) return fallback;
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
            if (this.level != null) {
                this.level.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7f, 0.9f);
            }
        }
    }

    public void serverTick() {
        if (this.level == null) return;
        if (!items.get(3).isEmpty() && this.level.getGameTime() % 20 == 0) {
            VialPurifierBlockEntity purifier = findConnectedPurifier();
            if (purifier != null && purifier.acceptDirtyVial(1)) {
                items.get(3).shrink(1);
                setChanged();
                syncUpdate();
            }
        }
        DnaVialComponent src = getVial(0);
        DnaVialComponent dst = getVial(1);
        long now = this.level.getGameTime();
        boolean canRefine = src != null && dst != null && src.canRefineWith(dst, now);
        boolean sameAtMax = src != null && dst != null && src.isSameTargetAs(dst) && !canRefine;
        boolean willWaste = src != null && dst != null && (!src.isValid() || !dst.isValid());
        ItemStack out2 = items.get(2);
        boolean canOut2 = out2.isEmpty() || (willWaste && out2.is(BioSpliceRegistries.WASTED_VIAL) && out2.getCount() < 16);
        boolean canOutput = canOut2 && (items.get(3).isEmpty() || (items.get(3).is(BioSpliceRegistries.DIRTY_VIAL) && items.get(3).getCount() < 16));
        if (src == null || dst == null || sameAtMax || !canOutput) {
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
        if (this.level instanceof ServerLevel sl && this.progress % 8 == 0) {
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
                this.level.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.85f, 1.35f);
            } else if (willWaste) {
                if (out2.isEmpty()) {
                    items.set(2, new ItemStack(BioSpliceRegistries.WASTED_VIAL));
                } else {
                    out2.grow(1);
                }
                this.level.playSound(null, worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.75f, 0.85f);
            } else {
                items.set(2, SplicedVialItem.create(src, dst, now));
                this.level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.5f);
            }
            VialPurifierBlockEntity purifier = findConnectedPurifier();
            if (purifier == null || !purifier.acceptDirtyVial(1)) {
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

    private VialPurifierBlockEntity findConnectedPurifier() {
        if (this.level == null) return null;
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
                if (this.level.getBlockEntity(next) instanceof VialPurifierBlockEntity purifier) return purifier;
                if (this.level.getBlockState(next).getBlock() instanceof BioPipeBlock) q.add(next);
            }
        }
        return null;
    }

    private void syncUpdate() {
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean clientHasSource() { return clientHasSource; }
    public boolean clientHasTarget() { return clientHasTarget; }
    public boolean clientHasOutput() { return clientHasOutput; }
    public int clientSourceColor() { return clientSourceColor; }
    public int clientTargetColor() { return clientTargetColor; }
    public int clientProgressPercent() { return Math.min(100, (int) Math.round((clientProgress * 100.0) / TOTAL_TICKS)); }
    public boolean isSplicing() { return clientProgress > 0; }

    @Override public Component getDisplayName() { return Component.literal("DNA Fusion Splicer"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new DnaSplicerMenu(id, inv, this, this.data); }
    @Override public int getContainerSize() { return items.size(); }
    @Override public boolean isEmpty() { for (ItemStack s : items) if (!s.isEmpty()) return false; return true; }
    @Override public ItemStack getItem(int slot) { return items.get(slot); }
    @Override public ItemStack removeItem(int slot, int amount) { ItemStack o = ContainerHelper.removeItem(items, slot, amount); if (!o.isEmpty()) { if (slot < 2) ruinIncompleteSplice(slot); setChanged(); syncUpdate(); } return o; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
    @Override public void setItem(int slot, ItemStack stack) { if (slot < 2 && stack.isEmpty() && !items.get(slot).isEmpty()) { items.set(slot, stack); ruinIncompleteSplice(slot); } else { items.set(slot, stack); } setChanged(); syncUpdate(); }
    @Override public boolean stillValid(Player player) { return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0; }
    @Override public void clearContent() { items.clear(); setChanged(); syncUpdate(); }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return direction != Direction.DOWN && (slot == 0 || slot == 1) && isValidInputVial(stack) && items.get(slot).isEmpty();
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return direction == Direction.DOWN && (slot == 2 || slot == 3);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return (slot == 0 || slot == 1) && isValidInputVial(stack);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level != null) {
            Containers.dropContents(this.level, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("progress", this.progress);
        output.putBoolean("has_src", !items.get(0).isEmpty());
        output.putBoolean("has_dst", !items.get(1).isEmpty());
        output.putBoolean("has_out", !items.get(2).isEmpty());
        output.putInt("src_col", colorFor(getVial(0), 0xFF22D3EE));
        output.putInt("dst_col", colorFor(getVial(1), 0xFF4ADE80));
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.clientProgress = input.getIntOr("progress", 0);
        this.progress = this.clientProgress;
        this.clientHasSource = input.getBooleanOr("has_src", false);
        this.clientHasTarget = input.getBooleanOr("has_dst", false);
        this.clientHasOutput = input.getBooleanOr("has_out", false);
        this.clientSourceColor = input.getIntOr("src_col", 0xFF22D3EE);
        this.clientTargetColor = input.getIntOr("dst_col", 0xFF4ADE80);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
