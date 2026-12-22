package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.identity.RawProteinRegistry;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

public class TissueAutoclaveBlockEntity extends BlockEntity implements WorldlyContainer {
    public static final int STERILIZE_TICKS = 40;
    private static final int[] INPUT_SLOTS = new int[]{0};
    private static final int[] OUTPUT_SLOTS = new int[]{1};
    private final NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
    private int progressTicks;

    public TissueAutoclaveBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.TISSUE_AUTOCLAVE_BE, pos, state);
    }

    public int progressPercent() {
        return Math.min(100, (progressTicks * 100) / STERILIZE_TICKS);
    }

    public boolean isSterilizing() {
        return progressTicks > 0 && !items.get(0).isEmpty();
    }

    public boolean insertRawMeat(ItemStack source) {
        if (source.isEmpty() || !RawProteinRegistry.isRawProtein(source)) {
            return false;
        }
        ItemStack in = items.get(0);
        if (in.isEmpty()) {
            items.set(0, source.split(1));
            syncUpdate();
            return true;
        }
        if (ItemStack.isSameItemSameComponents(in, source) && in.getCount() < in.getMaxStackSize()) {
            in.grow(1);
            source.shrink(1);
            syncUpdate();
            return true;
        }
        return false;
    }

    public ItemStack extractOutput() {
        ItemStack out = items.get(1);
        if (out.isEmpty()) {
            return ItemStack.EMPTY;
        }
        items.set(1, ItemStack.EMPTY);
        syncUpdate();
        return out;
    }

    public void serverTick() {
        if (!(this.level instanceof Level)) {
            return;
        }
        ItemStack in = items.get(0);
        ItemStack out = items.get(1);

        if (!out.isEmpty() && this.level.getGameTime() % 10 == 0) {
            pushSterileTissueToConnectedVat();
            out = items.get(1);
        }

        if (in.isEmpty() || !RawProteinRegistry.isRawProtein(in)) {
            if (progressTicks != 0) {
                progressTicks = 0;
                syncUpdate();
            }
            return;
        }

        if (!out.isEmpty() && (!out.is(BioSpliceRegistries.STERILE_TISSUE) || out.getCount() >= out.getMaxStackSize())) {
            return;
        }

        boolean started = progressTicks == 0;
        progressTicks++;
        if (started) {
            syncUpdate();
        }
        if (this.level instanceof ServerLevel sl && progressTicks % 10 == 0) {
            BioSpliceParticles.send(sl, ParticleTypes.CLOUD,
                    worldPosition.getX() + 0.5, worldPosition.getY() + 1.02, worldPosition.getZ() + 0.5,
                    2, 0.14, 0.05, 0.14, 0.01);
        }
        if (progressTicks >= STERILIZE_TICKS) {
            progressTicks = 0;
            in.shrink(1);
            if (in.isEmpty()) {
                items.set(0, ItemStack.EMPTY);
            }
            if (out.isEmpty()) {
                items.set(1, new ItemStack(BioSpliceRegistries.STERILE_TISSUE, 1));
            } else {
                out.grow(1);
            }
            if (this.level instanceof ServerLevel sl) {
                WorldAudio.play(sl, worldPosition, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.45f, 1.35f);
            }
            pushSterileTissueToConnectedVat();
            syncUpdate();
        }
    }

    private sealed interface ConnectedVat permits ConnectedVat.None, ConnectedVat.Found {
        enum None implements ConnectedVat { INSTANCE }
        record Found(CloneVatControllerBlockEntity vat) implements ConnectedVat {}
    }

    private void pushSterileTissueToConnectedVat() {
        ItemStack out = items.get(1);
        Level lvl = this.level;
        if (!(lvl instanceof Level) || out.isEmpty() || !out.is(BioSpliceRegistries.STERILE_TISSUE)) {
            return;
        }
        if (findConnectedVat(lvl) instanceof ConnectedVat.Found(CloneVatControllerBlockEntity vat)
                && vat.feedIngredient(out)) {
            if (out.isEmpty()) {
                items.set(1, ItemStack.EMPTY);
            }
            syncUpdate();
        }
    }

    private ConnectedVat findConnectedVat(Level lvl) {
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(this.worldPosition);
        visited.add(this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < 64) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                if (!PipeNetwork.canTraverse(lvl, cur, dir)) {
                    continue;
                }
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !lvl.isLoaded(next)) {
                    continue;
                }
                BlockEntity be = lvl.getBlockEntity(next);
                if (be instanceof CloneVatControllerBlockEntity vat) {
                    return new ConnectedVat.Found(vat);
                }
                if (be instanceof CloneVatIntakeBlockEntity intake) {
                    if (intake.findController() instanceof CloneVatIntakeBlockEntity.ControllerLookup.Found(CloneVatControllerBlockEntity vat)) {
                        return new ConnectedVat.Found(vat);
                    }
                }
                Block b = lvl.getBlockState(next).getBlock();
                if (b instanceof LabCasingBlock || b instanceof CloneVatIntakeBlock) {
                    ConnectedVat nearby = findNearbyCloneVat(lvl, next);
                    if (nearby instanceof ConnectedVat.Found) {
                        return nearby;
                    }
                }
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock) {
                    queue.add(next);
                }
            }
        }
        return ConnectedVat.None.INSTANCE;
    }

    private ConnectedVat findNearbyCloneVat(Level lvl, BlockPos baseBlockPos) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                BlockPos check = baseBlockPos.offset(dx, 0, dz);
                if (lvl.isLoaded(check)
                        && lvl.getBlockEntity(check) instanceof CloneVatControllerBlockEntity vat) {
                    return new ConnectedVat.Found(vat);
                }
            }
        }
        return ConnectedVat.None.INSTANCE;
    }

    private void syncUpdate() {
        setChanged();
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
            PerfusionTubingBlock.refreshConnectedNetwork(this.level, this.worldPosition);
        }
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index == 0 && RawProteinRegistry.isRawProtein(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index == 1;
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        return items.get(0).isEmpty() && items.get(1).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            syncUpdate();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        syncUpdate();
    }

    @Override
    public boolean stillValid(Player player) {
        return this.level instanceof Level && !this.isRemoved() && this.level.getBlockEntity(this.worldPosition) == this;
    }

    @Override
    public void clearContent() {
        items.clear();
        syncUpdate();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof Level) {
            Containers.dropContents(this.level, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, items);
        output.putInt("progress_ticks", progressTicks);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
        progressTicks = Math.max(0, input.getIntOr("progress_ticks", 0));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
