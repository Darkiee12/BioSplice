package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.menu.DnaAnalyzerMenu;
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

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;


public final class DnaAnalyzerBlockEntity extends BioContainerBlockEntity implements LockedStructureController {
    private static final int[] VIAL_SLOT = {1};
    private static final int[] SIDE_SLOTS = {0, 1};
    private static final List<Identifier> MOB_CODES = buildMobCodes();

    private static List<Identifier> buildMobCodes() {
        java.util.ArrayList<Identifier> list = new java.util.ArrayList<>(MobDnaProfile.all().keySet());
        list.add(DnaVialComponent.HUMAN_DNA_ID);
        return List.copyOf(list);
    }

    private final NonNullList<ItemStack> guiSlots = this.items;
    private boolean hasVial;
    private @Nullable Identifier mobId;
    private double sampleUnits;
    private int purity;
    private String variant = "";
    private String ownerName = "";
    private DnaLifeStage stage = DnaLifeStage.ADULT;
    private double pendingUnits;
    private int processTicks;
    private int totalProcessTicks;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> purity;
                case 1 -> progressPercent();
                case 2 -> switch (stage) {
                    case BABY -> 1;
                    case BABY_LOCKED -> 2;
                    case HUMAN, ADULT -> 0;
                };
                case 3 -> mobId == null ? -1 : MOB_CODES.indexOf(mobId);
                case 4 -> isAssemblyValid() ? 1 : 0;
                default -> 0;
            };
        }

        @Override public void set(int index, int value) {}
        @Override public int getCount() { return 5; }
    };

    public DnaAnalyzerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.DNA_ANALYZER_BE, pos, state, 2);
    }

    public void serverTick() {
        if (this.level == null) return;
        if (this.hasVial) {
            ItemStack flowerSlot = this.guiSlots.get(0);
            if (!flowerSlot.isEmpty()) {
                applyGoldenDandelion(flowerSlot);
            }
        }
        if (this.totalProcessTicks <= 0) return;
        int remainingTicks = Math.max(1, this.totalProcessTicks - this.processTicks);
        double dripUnits = this.pendingUnits / remainingTicks;
        this.sampleUnits += dripUnits;
        this.pendingUnits = Math.max(0.0, this.pendingUnits - dripUnits);
        this.processTicks++;
        boolean completed = this.processTicks >= this.totalProcessTicks;
        if (completed) {
            if (this.pendingUnits > 0.0) {
                this.sampleUnits += this.pendingUnits;
                this.pendingUnits = 0.0;
            }
            this.processTicks = 0;
            this.totalProcessTicks = 0;
        }
        int prevPurity = this.purity;
        DnaLifeStage prevStage = this.stage;
        boolean wasEmptyVial = this.guiSlots.get(1).is(BioSpliceRegistries.EMPTY_VIAL);
        recomputePurityAndStage();
        boolean stateChanged = completed || this.purity != prevPurity || this.stage != prevStage || (wasEmptyVial && this.sampleUnits > 0.0);
        if (stateChanged) {
            rebuildVialSlotItem();
            setChanged();
        }
        if (this.level instanceof ServerLevel sl && !completed && this.processTicks % 6 == 0) {
            BioSpliceParticles.send(sl, ParticleTypes.FALLING_WATER,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.80, this.worldPosition.getZ() + 0.5,
                    2, 0.02, 0.02, 0.02, 0.0);
            BioSpliceParticles.send(sl, ParticleTypes.ELECTRIC_SPARK,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.18, this.worldPosition.getZ() + 0.5,
                    2, 0.10, 0.05, 0.10, 0.01);
            syncUpdate();
        } else if (stateChanged) {
            syncUpdate();
        }
        if (completed) {
            this.level.playSound(null, this.worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.8f, 1.35f);
        }
    }

    private void recomputePurityAndStage() {
        if (DnaVialComponent.HUMAN_DNA_ID.equals(this.mobId)) {
            this.purity = PurityMath.purityPercent(this.sampleUnits, DnaVialComponent.PLAYER_TARGET_90);
            this.stage = DnaVialComponent.computeHumanStage(this.sampleUnits, this.stage);
        } else if (this.mobId != null) {
            var profileOpt = MobDnaProfile.byId(this.mobId);
            if (profileOpt.isPresent()) {
                MobDnaProfile profile = profileOpt.get();
                this.purity = PurityMath.purityPercent(this.sampleUnits, profile.target90());
                this.stage = DnaVialComponent.computeStage(profile, this.sampleUnits, this.stage);
            } else {
                double t90 = MobCompatRegistry.resolveTarget90(this.mobId);
                this.purity = PurityMath.purityPercent(this.sampleUnits, t90);
            }
        }
    }

    private void rebuildVialSlotItem() {
        if (!this.hasVial) {
            this.guiSlots.set(1, ItemStack.EMPTY);
            return;
        }
        if (this.mobId == null || this.sampleUnits <= 0.0) {
            this.guiSlots.set(1, new ItemStack(BioSpliceRegistries.EMPTY_VIAL));
        } else {
            long tick = (DnaVialComponent.HUMAN_DNA_ID.equals(this.mobId) && this.level != null) ? this.level.getGameTime() : 0L;
            ItemStack out = new ItemStack(BioSpliceRegistries.DNA_VIAL);
            out.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, new DnaVialComponent(
                    this.mobId, this.sampleUnits, this.purity, this.variant, this.stage, tick, this.ownerName
            ));
            this.guiSlots.set(1, out);
        }
    }

    private void syncFromVialSlot(ItemStack stack) {
        if (stack.isEmpty()) {
            this.hasVial = false;
            this.mobId = null;
            this.sampleUnits = 0.0;
            this.purity = 0;
            this.variant = "";
            this.ownerName = "";
            this.stage = DnaLifeStage.ADULT;
            this.pendingUnits = 0.0;
            this.processTicks = 0;
            this.totalProcessTicks = 0;
        } else if (stack.is(BioSpliceRegistries.EMPTY_VIAL)) {
            this.hasVial = true;
            this.mobId = null;
            this.sampleUnits = 0.0;
            this.purity = 0;
            this.variant = "";
            this.ownerName = "";
            this.stage = DnaLifeStage.ADULT;
        } else if (stack.is(BioSpliceRegistries.DNA_VIAL)) {
            DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            if (comp != null) {
                this.hasVial = true;
                this.mobId = comp.mobId();
                this.sampleUnits = comp.sampleUnits();
                this.purity = comp.purity();
                this.variant = comp.variant();
                this.ownerName = comp.ownerName();
                this.stage = comp.stage();
            }
        }
        setChanged();
        syncUpdate();
    }

    public boolean insertVial(ItemStack stack) {
        if (this.hasVial) return false;
        if (stack.is(BioSpliceRegistries.EMPTY_VIAL) || stack.is(BioSpliceRegistries.DNA_VIAL)) {
            ItemStack single = stack.split(1);
            this.guiSlots.set(1, single);
            syncFromVialSlot(single);
            triggerHatchPulse();
            return true;
        }
        return false;
    }

    public boolean applyGoldenDandelion(ItemStack stack) {
        if (!this.hasVial || this.mobId == null || !stack.is(Items.GOLDEN_DANDELION)) return false;
        if (this.stage != DnaLifeStage.BABY) return false;
        this.stage = DnaLifeStage.BABY_LOCKED;
        stack.shrink(1);
        rebuildVialSlotItem();
        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.9f, 1.4f);
        }
        setChanged();
        syncUpdate();
        return true;
    }

    public boolean isAtMaxPurity() {
        if (this.purity >= 100) {
            return true;
        }
        if (this.mobId == null) {
            return false;
        }
        double totalUnits = this.sampleUnits + this.pendingUnits;
        Identifier currentMob = this.mobId;
        if (currentMob == null) return false;
        double target90 = DnaVialComponent.HUMAN_DNA_ID.equals(currentMob)
                ? DnaVialComponent.PLAYER_TARGET_90
                : MobDnaProfile.byId(currentMob)
                        .map(MobDnaProfile::target90)
                        .orElseGet(() -> MobCompatRegistry.resolveTarget90(currentMob));
        return PurityMath.purityPercent(totalUnits, target90) >= 100;
    }

    public boolean canAcceptSample(ItemStack stack) {
        if (stack.isEmpty() || !this.hasVial || !isAssemblyValid()) {
            return false;
        }
        if (stack.is(Items.GOLDEN_DANDELION)) {
            return this.mobId != null && this.stage == DnaLifeStage.BABY;
        }
        if (isAtMaxPurity()) {
            return false;
        }
        if (stack.is(BioSpliceRegistries.BLOOD_SAMPLE)) {
            DnaVialComponent sample = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            if (sample == null) return false;
            return this.mobId == null || (DnaVialComponent.HUMAN_DNA_ID.equals(this.mobId)
                    && (this.variant.isEmpty() || this.variant.equals(sample.variant())));
        }
        Optional<MobDnaProfile.SampleMatch> matchOpt = MobDnaProfile.matchRawMaterial(stack);
        if (matchOpt.isEmpty()) return false;
        MobDnaProfile.SampleMatch match = matchOpt.get();
        if (this.mobId == null) return true;
        if (!this.mobId.equals(match.profile().mobId())) return false;
        if ("copper_golem".equals(this.mobId.getPath())
                && !this.variant.isEmpty()
                && !match.variant().isEmpty()
                && !this.variant.equals(match.variant())) {
            return false;
        }
        return true;
    }

    public boolean feedSample(ItemStack stack, boolean wholeStack) {
        if (!this.hasVial || !isAssemblyValid() || isAtMaxPurity()) return false;
        if (stack.is(BioSpliceRegistries.BLOOD_SAMPLE)) {
            DnaVialComponent sample = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            if (sample == null) return false;
            if (this.mobId != null && (!DnaVialComponent.HUMAN_DNA_ID.equals(this.mobId) || (!this.variant.isEmpty() && !this.variant.equals(sample.variant())))) {
                return false;
            }
            int consume = wholeStack ? stack.getCount() : 1;
            boolean fresh = this.mobId == null;
            this.mobId = DnaVialComponent.HUMAN_DNA_ID;
            this.variant = sample.variant();
            this.ownerName = sample.ownerName();
            if (fresh) {
                this.stage = DnaLifeStage.BABY;
            }
            this.pendingUnits += consume * 1.5;
            this.totalProcessTicks = Math.max(this.totalProcessTicks, this.processTicks + 24);
            stack.shrink(consume);

            if (this.level != null) {
                this.level.playSound(null, this.worldPosition, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.65f, 1.3f);
            }
            setChanged();
            syncUpdate();
            return true;
        }
        Optional<MobDnaProfile.SampleMatch> matchOpt = MobDnaProfile.matchRawMaterial(stack);
        if (matchOpt.isEmpty()) return false;
        MobDnaProfile.SampleMatch match = matchOpt.get();
        MobDnaProfile profile = match.profile();
        if (this.mobId != null && !this.mobId.equals(profile.mobId())) return false;
        if (this.mobId != null
                && "copper_golem".equals(this.mobId.getPath())
                && !this.variant.isEmpty()
                && !match.variant().isEmpty()
                && !this.variant.equals(match.variant())) {
            return false;
        }
        int consume = wholeStack ? stack.getCount() : 1;
        this.mobId = profile.mobId();
        if (!match.variant().isEmpty()) {
            this.variant = match.variant();
        }
        this.pendingUnits += consume * match.unitsPerItem();
        int addedTicks = Math.min(140, 22 + consume * 2);
        this.totalProcessTicks = Math.max(this.totalProcessTicks, this.processTicks + addedTicks);
        stack.shrink(consume);

        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.65f, 1.25f);
        }
        setChanged();
        syncUpdate();
        return true;
    }

    public ItemStack extractVial() {
        if (!this.hasVial || isProcessing()) return ItemStack.EMPTY;
        rebuildVialSlotItem();
        ItemStack out = this.guiSlots.get(1).copy();
        this.guiSlots.set(1, ItemStack.EMPTY);
        syncFromVialSlot(ItemStack.EMPTY);
        triggerHatchPulse();
        return out;
    }

    private void triggerHatchPulse() {
        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.6f, 1.5f);
        }
    }

    public boolean hasVial() { return hasVial; }

    public boolean hasSupportPillar() {
        if (this.level == null) return false;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos base = this.worldPosition.relative(dir);
            if (isFrameBlock(base) && isFrameBlock(base.above()) && isFrameBlock(base.above(2))) {
                return true;
            }
        }
        return false;
    }

    private boolean isFrameBlock(BlockPos pos) {
        if (this.level == null) return false;
        var b = this.level.getBlockState(pos).getBlock();
        return b instanceof LabCasingBlock || b instanceof ContainmentGlassBlock || b instanceof ContainmentGlassCubeBlock || b instanceof BioPipeBlock;
    }

    public boolean hasOverheadPipe() {
        if (this.level == null || !this.level.getBlockState(this.worldPosition.above()).isAir()) {
            return false;
        }
        var b = this.level.getBlockState(this.worldPosition.above(2)).getBlock();
        return b instanceof BioPipeBlock || b instanceof BioIntakePortBlock;
    }

    public boolean isAssemblyValid() {
        if (this.level == null) return false;
        if (!this.level.getBlockState(this.worldPosition.above()).isAir()) {
            return false;
        }
        if (!hasSupportPillar()) {
            return false;
        }
        BlockPos overhead = this.worldPosition.above(2);
        var topBlock = this.level.getBlockState(overhead).getBlock();
        if (topBlock instanceof BioIntakePortBlock) {
            return true;
        }
        if (!(topBlock instanceof BioPipeBlock)) {
            return false;
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(overhead);
        visited.add(overhead);
        int steps = 0;
        while (!queue.isEmpty() && steps < 64) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) continue;
                var b = this.level.getBlockState(next).getBlock();
                if (b instanceof BioIntakePortBlock) {
                    return true;
                }
                if (b instanceof BioPipeBlock) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    public boolean isProcessing() { return totalProcessTicks > 0; }
    public int progressPercent() { return totalProcessTicks <= 0 ? 0 : Math.min(100, (int) Math.round((processTicks * 100.0) / totalProcessTicks)); }
    public int currentPurity() { return purity; }
    public float visualFillRatio() {
        if (!hasVial || mobId == null) {
            return 0.0f;
        }
        if (sampleUnits <= 0.0) {
            return Math.max(0.0f, Math.min(1.0f, purity / 100.0f));
        }
        double target90 = DnaVialComponent.HUMAN_DNA_ID.equals(mobId)
                ? DnaVialComponent.PLAYER_TARGET_90
                : MobCompatRegistry.resolveTarget90(mobId);
        int effPurity = PurityMath.purityPercent(sampleUnits, target90);
        return Math.max(0.08f, Math.min(1.0f, effPurity / 100.0f));
    }
    public DnaLifeStage currentStage() { return stage; }
    public int liquidColor() {
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) return 0xFFEF4444;
        if (mobId == null) return 0xFF22D3EE;
        return MobCompatRegistry.resolveAccentColor(mobId, variant, null);
    }

    public String targetMobName() {
        if (mobId == null) return "Empty";
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) return ownerName.isEmpty() ? "Player" : ownerName;
        return MobCompatRegistry.resolveDisplayName(mobId, variant, null);
    }

    public static String mobNameFromCode(int code) {
        if (code < 0 || code >= MOB_CODES.size()) return "Empty";
        Identifier id = MOB_CODES.get(code);
        if (DnaVialComponent.HUMAN_DNA_ID.equals(id)) return "Player";
        return MobDnaProfile.byId(id).map(MobDnaProfile::displayName).orElse("Empty");
    }

    @Override public Component getDisplayName() { return Component.literal("DNA Extractor"); }
    @Override public @Nullable AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { rebuildVialSlotItem(); return new DnaAnalyzerMenu(id, inv, this, this.data); }
    @Override public ItemStack removeItem(int slot, int amount) { if (slot == 1 && isProcessing()) return ItemStack.EMPTY; ItemStack out = ContainerHelper.removeItem(guiSlots, slot, amount); if (slot == 1 && !out.isEmpty()) syncFromVialSlot(guiSlots.get(1)); else if (!out.isEmpty()) setChanged(); return out; }
    @Override public ItemStack removeItemNoUpdate(int slot) { ItemStack out = ContainerHelper.takeItem(guiSlots, slot); if (slot == 1) syncFromVialSlot(ItemStack.EMPTY); return out; }
    @Override public void setItem(int slot, ItemStack stack) { guiSlots.set(slot, stack); if (slot == 1) syncFromVialSlot(stack); else setChanged(); }
    @Override public void clearContent() { guiSlots.clear(); syncFromVialSlot(ItemStack.EMPTY); }

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.UP || side == Direction.DOWN) {
            return VIAL_SLOT;
        }
        return SIDE_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        if (slot == 0) {
            return direction != Direction.UP && direction != Direction.DOWN && stack.is(Items.GOLDEN_DANDELION);
        }
        return direction != Direction.DOWN && !this.hasVial
                && (stack.is(BioSpliceRegistries.EMPTY_VIAL) || stack.is(BioSpliceRegistries.DNA_VIAL));
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        return direction == Direction.DOWN && slot == 1 && !isProcessing() && stack.is(BioSpliceRegistries.DNA_VIAL);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (slot == 0) return stack.is(Items.GOLDEN_DANDELION);
        return !this.hasVial && (stack.is(BioSpliceRegistries.EMPTY_VIAL) || stack.is(BioSpliceRegistries.DNA_VIAL));
    }

    @Override
    protected void beforeSaveItems() {
        if (this.hasVial) {
            rebuildVialSlotItem();
        }
    }

    @Override
    protected void saveMachineData(ValueOutput output) {
        output.putBoolean("has_vial", hasVial);
        output.putString("mob_id", mobId == null ? "" : mobId.toString());
        output.putDouble("sample_units", sampleUnits);
        output.putInt("purity", purity);
        output.putString("variant", variant);
        output.putString("owner_name", ownerName);
        output.putString("stage", stage.getSerializedName());
        output.putDouble("pending_units", pendingUnits);
        output.putInt("process_ticks", processTicks);
        output.putInt("total_process_ticks", totalProcessTicks);
    }

    @Override
    protected void loadMachineData(ValueInput input) {
        this.hasVial = input.getBooleanOr("has_vial", false);
        String mobStr = input.getStringOr("mob_id", "");
        this.mobId = mobStr.isEmpty() ? null : Identifier.tryParse(mobStr);
        this.sampleUnits = input.getDoubleOr("sample_units", 0.0);
        this.purity = input.getIntOr("purity", 0);
        this.variant = input.getStringOr("variant", "");
        this.ownerName = input.getStringOr("owner_name", "");
        this.stage = DnaLifeStage.parseOrAdult(input.getStringOr("stage", DnaLifeStage.ADULT.getSerializedName()));
        this.pendingUnits = input.getDoubleOr("pending_units", 0.0);
        this.processTicks = input.getIntOr("process_ticks", 0);
        this.totalProcessTicks = input.getIntOr("total_process_ticks", 0);
        if (this.hasVial) {
            rebuildVialSlotItem();
        }
    }

    @Override
    public AssemblyKind assemblyKind() {
        return AssemblyKind.DNA_ANALYZER;
    }

    @Override
    public BlockPos structureControllerPos() {
        return this.worldPosition;
    }

    @Override
    public net.minecraft.world.level.@Nullable Level structureLevel() {
        return this.level;
    }

    @Override
    public LockValidation validateForLock(net.minecraft.server.level.ServerLevel level) {
        return LockedStructureController.collectMachineNetwork(level, this.worldPosition);
    }
}
