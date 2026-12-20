package dev.biosplice.block;

import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.menu.CryoFreezerMenu;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class CryoFreezerBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int MAX_VIALS = 9;
    private static final int MAX_COOLANT = 240000;
    private static final int[] VIAL_SLOTS = {0, 1, 2, 3, 4, 5, 6, 7, 8};
    private static final int[] COOLANT_SLOTS = {9};
    private final NonNullList<ItemStack> items = NonNullList.withSize(10, ItemStack.EMPTY);
    private int coolantTicks;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> Math.min(100, (int) Math.round((coolantTicks * 100.0) / MAX_COOLANT));
                case 1 -> storedCount();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return 2;
        }
    };

    public CryoFreezerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.CRYO_FREEZER_BE, pos, state);
    }

    public void serverTick() {
        if (this.level == null) {
            return;
        }
        ItemStack coolantStack = this.items.get(9);
        if (!coolantStack.isEmpty() && this.coolantTicks < MAX_COOLANT - 12000) {
            addCoolant(coolantStack, true);
        }
        if (this.coolantTicks <= 0) {
            return;
        }
        this.coolantTicks--;
        if (this.level.getGameTime() % 20 == 0) {
            long now = this.level.getGameTime();
            boolean any = false;
            for (int i = 0; i < MAX_VIALS; i++) {
                ItemStack s = this.items.get(i);
                if (s.is(BioSpliceRegistries.DNA_VIAL)) {
                    DnaVialComponent comp = s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                    if (comp != null) {
                        s.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, comp.refreshed(now));
                        any = true;
                    }
                } else if (s.is(BioSpliceRegistries.SPLICED_DNA_VIAL)) {
                    SplicedVialComponent comp = s.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
                    if (comp != null) {
                        s.set(BioSpliceRegistries.SPLICED_VIAL_COMPONENT, comp.refreshed(now));
                        any = true;
                    }
                }
            }
            if (any && this.level instanceof ServerLevel sl && this.level.getGameTime() % 60 == 0) {
                BioSpliceParticles.send(sl, ParticleTypes.SNOWFLAKE,
                        this.worldPosition.getX() + 0.5,
                        this.worldPosition.getY() + 1.05,
                        this.worldPosition.getZ() + 0.5,
                        3, 0.25, 0.1, 0.25, 0.01);
            }
            setChanged();
        }
    }

    public boolean addCoolant(ItemStack stack, boolean consume) {
        int added = 0;
        if (stack.is(Items.ICE)) {
            added = 12000;
        } else if (stack.is(Items.PACKED_ICE)) {
            added = 60000;
        } else if (stack.is(Items.BLUE_ICE)) {
            added = 240000;
        }
        if (added == 0) {
            return false;
        }
        this.coolantTicks = Math.min(MAX_COOLANT, this.coolantTicks + added);
        if (consume) {
            stack.shrink(1);
        }
        setChanged();
        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, 0.7f, 1.6f);
        }
        syncUpdate();
        return true;
    }

    public static boolean isFreezableVial(ItemStack stack) {
        return stack.is(BioSpliceRegistries.DNA_VIAL) || stack.is(BioSpliceRegistries.SPLICED_DNA_VIAL);
    }

    public static boolean isCoolant(ItemStack stack) {
        return stack.is(Items.ICE) || stack.is(Items.PACKED_ICE) || stack.is(Items.BLUE_ICE);
    }

    public boolean storeVial(ItemStack stack) {
        if (!isFreezableVial(stack)) {
            return false;
        }
        for (int i = 0; i < MAX_VIALS; i++) {
            if (this.items.get(i).isEmpty()) {
                this.items.set(i, stack.split(1));
                setChanged();
                syncUpdate();
                if (this.level != null) {
                    this.level.playSound(null, this.worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 1.4f);
                }
                return true;
            }
        }
        return false;
    }

    public ItemStack extractLastVial() {
        for (int i = MAX_VIALS - 1; i >= 0; i--) {
            if (!this.items.get(i).isEmpty()) {
                ItemStack out = this.items.get(i).copy();
                this.items.set(i, ItemStack.EMPTY);
                setChanged();
                syncUpdate();
                return out;
            }
        }
        return ItemStack.EMPTY;
    }

    public int getCoolantPercent() {
        return Math.min(100, (int) Math.round((coolantTicks * 100.0) / MAX_COOLANT));
    }

    private void syncUpdate() {
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public int storedCount() {
        int count = 0;
        for (int i = 0; i < MAX_VIALS; i++) {
            if (!this.items.get(i).isEmpty()) {
                count++;
            }
        }
        return count;
    }

    public boolean isChilled() {
        return coolantTicks > 0;
    }

    @Override
    public Component getDisplayName() {
        return Component.literal("Cryo-Freezer Vault");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new CryoFreezerMenu(containerId, playerInventory, this, this.data);
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack out = ContainerHelper.removeItem(items, slot, amount);
        if (!out.isEmpty()) {
            setChanged();
            syncUpdate();
        }
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        setChanged();
        syncUpdate();
    }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0;
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.UP || side == Direction.DOWN) {
            return VIAL_SLOTS;
        }
        return COOLANT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction direction) {
        if (slot == 9) {
            return direction != Direction.UP && direction != Direction.DOWN && isCoolant(stack);
        }
        return direction == Direction.UP && slot >= 0 && slot < MAX_VIALS && isFreezableVial(stack) && items.get(slot).isEmpty();
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return direction == Direction.DOWN && slot >= 0 && slot < MAX_VIALS;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 9 ? isCoolant(stack) : isFreezableVial(stack);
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
        output.putInt("coolant_ticks", coolantTicks);
        ItemStack coolantItem = items.get(9);
        if (!coolantItem.isEmpty()) {
            output.putString("coolant_item", BuiltInRegistries.ITEM.getKey(coolantItem.getItem()).toString());
            output.putInt("coolant_count", coolantItem.getCount());
        } else {
            output.putString("coolant_item", "");
            output.putInt("coolant_count", 0);
        }
        for (int i = 0; i < MAX_VIALS; i++) {
            ItemStack s = items.get(i);
            if (s.is(BioSpliceRegistries.SPLICED_DNA_VIAL)) {
                SplicedVialComponent sc = s.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
                if (sc != null) {
                    output.putBoolean("v_has_" + i, true);
                    output.putBoolean("v_spliced_" + i, true);
                    output.putLong("v_stick_" + i, sc.splicedAtTick());
                    writeVial(output, "vs_" + i + "_", sc.source());
                    writeVial(output, "vt_" + i + "_", sc.target());
                    continue;
                }
            }
            DnaVialComponent c = s.is(BioSpliceRegistries.DNA_VIAL) ? s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT) : null;
            if (c != null) {
                output.putBoolean("v_has_" + i, true);
                output.putBoolean("v_spliced_" + i, false);
                writeVial(output, "v_" + i + "_", c);
                output.putString("v_mob_" + i, c.mobId().toString());
                output.putDouble("v_units_" + i, c.sampleUnits());
                output.putInt("v_purity_" + i, c.purity());
                output.putString("v_var_" + i, c.variant());
                output.putString("v_stage_" + i, c.stage().getSerializedName());
                output.putLong("v_tick_" + i, c.extractedAtTick());
                output.putString("v_owner_" + i, c.ownerName());
            } else {
                output.putBoolean("v_has_" + i, false);
            }
        }
    }

    private static void writeVial(ValueOutput output, String prefix, DnaVialComponent c) {
        output.putString(prefix + "mob", c.mobId().toString());
        output.putDouble(prefix + "units", c.sampleUnits());
        output.putInt(prefix + "purity", c.purity());
        output.putString(prefix + "var", c.variant());
        output.putString(prefix + "stage", c.stage().getSerializedName());
        output.putLong(prefix + "tick", c.extractedAtTick());
        output.putString(prefix + "owner", c.ownerName());
    }

    private static DnaVialComponent readVial(ValueInput input, String prefix) {
        String raw = input.getStringOr(prefix + "mob", "");
        if (raw.isEmpty()) {
            return null;
        }
        Identifier mob = Identifier.tryParse(raw);
        if (mob == null || mob.getPath().isEmpty()) {
            return null;
        }
        DnaVialComponent comp = new DnaVialComponent(
                mob,
                input.getDoubleOr(prefix + "units", 0.0),
                input.getIntOr(prefix + "purity", 1),
                input.getStringOr(prefix + "var", ""),
                DnaLifeStage.parseOrAdult(input.getStringOr(prefix + "stage", DnaLifeStage.ADULT.getSerializedName())),
                input.getLongOr(prefix + "tick", 0L),
                input.getStringOr(prefix + "owner", "")
        );
        return comp.isValid() ? comp : null;
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.coolantTicks = input.getIntOr("coolant_ticks", 0);
        String coolantItemId = input.getStringOr("coolant_item", "");
        int coolantCount = input.getIntOr("coolant_count", 0);
        if (!coolantItemId.isEmpty() && coolantCount > 0) {
            Identifier parsedCoolant = Identifier.tryParse(coolantItemId);
            if (parsedCoolant != null) {
                var item = BuiltInRegistries.ITEM.getValue(parsedCoolant);
                if (item != Items.AIR) {
                    this.items.set(9, new ItemStack(item, Math.min(coolantCount, item.getDefaultMaxStackSize())));
                } else {
                    this.items.set(9, ItemStack.EMPTY);
                }
            } else {
                this.items.set(9, ItemStack.EMPTY);
            }
        } else {
            this.items.set(9, ItemStack.EMPTY);
        }
        for (int i = 0; i < MAX_VIALS; i++) {
            if (input.getBooleanOr("v_has_" + i, false)) {
                if (input.getBooleanOr("v_spliced_" + i, false)) {
                    DnaVialComponent src = readVial(input, "vs_" + i + "_");
                    DnaVialComponent tgt = readVial(input, "vt_" + i + "_");
                    if (src != null && tgt != null) {
                        ItemStack vial = new ItemStack(BioSpliceRegistries.SPLICED_DNA_VIAL);
                        vial.set(BioSpliceRegistries.SPLICED_VIAL_COMPONENT, new SplicedVialComponent(
                                src, tgt, input.getLongOr("v_stick_" + i, 0L)
                        ));
                        this.items.set(i, vial);
                        continue;
                    }
                }
                DnaVialComponent parsed = readVial(input, "v_" + i + "_");
                if (parsed == null) {
                    String raw = input.getStringOr("v_mob_" + i, "");
                    Identifier mob = raw.isEmpty() ? null : Identifier.tryParse(raw);
                    if (mob != null && !mob.getPath().isEmpty()) {
                        DnaVialComponent candidate = new DnaVialComponent(
                                mob,
                                input.getDoubleOr("v_units_" + i, 0.0),
                                input.getIntOr("v_purity_" + i, 1),
                                input.getStringOr("v_var_" + i, ""),
                                DnaLifeStage.parseOrAdult(input.getStringOr("v_stage_" + i, DnaLifeStage.ADULT.getSerializedName())),
                                input.getLongOr("v_tick_" + i, 0L),
                                input.getStringOr("v_owner_" + i, "")
                        );
                        if (candidate.isValid()) {
                            parsed = candidate;
                        }
                    }
                }
                if (parsed != null) {
                    ItemStack vial = new ItemStack(BioSpliceRegistries.DNA_VIAL);
                    vial.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, parsed);
                    this.items.set(i, vial);
                } else {
                    this.items.set(i, ItemStack.EMPTY);
                }
            } else {
                this.items.set(i, ItemStack.EMPTY);
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
