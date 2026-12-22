package dev.biosplice.block;

import net.minecraft.world.level.Level;
import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.identity.RawProteinRegistry;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.NonNullList;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

public class BioIntakePortBlockEntity extends BlockEntity implements WorldlyContainer {
    public static final int GRIND_CYCLE_TICKS = 20;
    private static final int[] SLOTS = new int[]{0};

    private ItemStack buffer = ItemStack.EMPTY;
    private boolean grinding;
    private int grindTicks;
    private int liquidColor = 0xFF22D3EE;

    public BioIntakePortBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.BIO_INTAKE_PORT_BE, pos, state);
    }

    public static boolean isGrindable(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.GOLDEN_DANDELION)
                || stack.is(BioSpliceRegistries.BLOOD_SAMPLE)
                || RawProteinRegistry.isRawProtein(stack)
                || MobDnaProfile.matchRawMaterial(stack).isPresent());
    }

    public static int colorForStack(ItemStack stack) {
        if (stack.isEmpty()) return 0xFF22D3EE;
        if (stack.is(BioSpliceRegistries.BLOOD_SAMPLE)) return 0xFFEF4444;
        if (stack.is(Items.GOLDEN_DANDELION)) return 0xFFFACC15;
        if (RawProteinRegistry.isRawProtein(stack)) return RawProteinRegistry.colorForStack(stack);
        return MobDnaProfile.matchRawMaterial(stack)
                .map(m -> m.profile().accentColor())
                .orElse(0xFF22D3EE);
    }

    public boolean acceptItem(ItemStack stack, boolean wholeStack) {
        if (!(this.level instanceof Level) || !isGrindable(stack)) {
            return false;
        }
        if (!this.buffer.isEmpty() && !ItemStack.isSameItemSameComponents(this.buffer, stack)) {
            return false;
        }
        int room = this.buffer.isEmpty() ? stack.getMaxStackSize() : this.buffer.getMaxStackSize() - this.buffer.getCount();
        if (room <= 0) {
            return false;
        }
        int take = Math.min(room, wholeStack ? stack.getCount() : 1);
        if (this.buffer.isEmpty()) {
            this.buffer = stack.split(take);
        } else {
            this.buffer.grow(take);
            stack.shrink(take);
        }
        this.liquidColor = colorForStack(this.buffer);
        if (this.level instanceof ServerLevel sl) {
            playPortSound(sl, this.worldPosition, SoundEvents.ITEM_PICKUP, 0.55f, 1.2f);
        }
        setChanged();
        syncUpdate();
        return true;
    }

    public ItemStack extractBuffer() {
        if (this.buffer.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack out = this.buffer.copy();
        this.buffer = ItemStack.EMPTY;
        this.grinding = false;
        this.grindTicks = 0;
        setChanged();
        syncUpdate();
        return out;
    }

    public ItemStack getDisplayBuffer() {
        return this.buffer;
    }

    public boolean isGrinding() {
        return this.grinding;
    }

    public int getGrindTicks() {
        return this.grindTicks;
    }

    public int getLiquidColor() {
        return this.liquidColor;
    }

    public void serverTick() {
        if (!(this.level instanceof Level)) {
            return;
        }
        if (this.level.getGameTime() % 5 == 0) {
            AABB topBox = new AABB(
                    this.worldPosition.getX(), this.worldPosition.getY() + 0.85, this.worldPosition.getZ(),
                    this.worldPosition.getX() + 1.0, this.worldPosition.getY() + 1.6, this.worldPosition.getZ() + 1.0
            );
            for (ItemEntity entity : this.level.getEntitiesOfClass(ItemEntity.class, topBox)) {
                if (!entity.isAlive() || entity.getItem().isEmpty()) {
                    continue;
                }
                if (acceptItem(entity.getItem(), true) && entity.getItem().isEmpty()) {
                    entity.discard();
                }
            }
        }
        if (this.buffer.isEmpty()) {
            if (this.grinding || this.grindTicks != 0) {
                this.grinding = false;
                this.grindTicks = 0;
                syncUpdate();
            }
            return;
        }
        IntakeTarget target = resolveIntakeTarget();
        if (target instanceof IntakeTarget.None) {
            if (this.grinding || this.grindTicks != 0) {
                this.grinding = false;
                this.grindTicks = 0;
                syncUpdate();
            }
            return;
        }
        boolean started = !this.grinding;
        this.grinding = true;
        this.liquidColor = colorForStack(this.buffer);
        this.grindTicks++;
        if (started) {
            syncUpdate();
        }
        if (this.grindTicks == 12) {
            boolean returnsBucket = this.buffer.is(Items.MILK_BUCKET)
                    || this.buffer.is(Items.SALMON_BUCKET)
                    || this.buffer.is(Items.PUFFERFISH_BUCKET);
            boolean returnsBottle = this.buffer.is(Items.POTION);
            boolean fed;
            List<BlockPos> pipePath;
            BlockPos targetPos;
            switch (target) {
                case IntakeTarget.Analyzer(PipeRoute route) -> {
                    if (this.buffer.is(Items.GOLDEN_DANDELION)) {
                        fed = route.analyzer().applyGoldenDandelion(this.buffer);
                    } else {
                        fed = route.analyzer().feedSample(this.buffer, false);
                    }
                    pipePath = route.pipePath();
                    targetPos = route.analyzer().getBlockPos();
                }
                case IntakeTarget.Reconfigurator(ReconfigRoute reconfigRoute) -> {
                    fed = reconfigRoute.reconfigurator().feedRawProtein(this.buffer);
                    pipePath = reconfigRoute.pipePath();
                    targetPos = reconfigRoute.reconfigurator().getBlockPos();
                }
                case IntakeTarget.None ignored -> {
                    return;
                }
            }
            if (fed) {
                if ((returnsBucket || returnsBottle) && this.level instanceof ServerLevel sl) {
                    ItemStack container = new ItemStack(returnsBucket ? Items.BUCKET : Items.GLASS_BOTTLE);
                    ItemEntity drop = new ItemEntity(
                            sl,
                            this.worldPosition.getX() + 0.5,
                            this.worldPosition.getY() + 1.05,
                            this.worldPosition.getZ() + 0.5,
                            container
                    );
                    sl.addFreshEntity(drop);
                }
                setChanged();
                syncUpdate();
                if (this.level instanceof ServerLevel sl) {
                    playPortSound(sl, this.worldPosition, SoundEvents.PISTON_EXTEND, 0.35f, 1.55f);
                    playPortSound(sl, this.worldPosition, SoundEvents.GRINDSTONE_USE, 0.45f, 1.45f);
                    BioSpliceParticles.send(sl, ParticleTypes.CRIT,
                            this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.35, this.worldPosition.getZ() + 0.5,
                            5, 0.14, 0.06, 0.14, 0.02);
                    for (BlockPos p : pipePath) {
                        BioSpliceParticles.send(sl, ParticleTypes.GLOW,
                                p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5,
                                2, 0.1, 0.1, 0.1, 0.0);
                    }
                    BioSpliceParticles.send(sl, ParticleTypes.FALLING_WATER,
                            targetPos.getX() + 0.5, targetPos.getY() + 1.80, targetPos.getZ() + 0.5,
                            5, 0.03, 0.03, 0.03, 0.0);
                }
            }
        }
        if (this.grindTicks >= GRIND_CYCLE_TICKS) {
            this.grindTicks = 0;
            if (this.buffer.isEmpty()) {
                this.grinding = false;
                syncUpdate();
            }
        }
    }

    private IntakeTarget resolveIntakeTarget() {
        if (RawProteinRegistry.isRawProtein(this.buffer)) {
            var reconfig = findConnectedReconfigurator();
            if (reconfig.isPresent() && reconfig.get().reconfigurator().canAcceptProtein(this.buffer)) {
                return new IntakeTarget.Reconfigurator(reconfig.get());
            }
        }
        var analyzer = findConnectedAnalyzer();
        if (analyzer.isPresent() && analyzer.get().analyzer().canAcceptSample(this.buffer)) {
            return new IntakeTarget.Analyzer(analyzer.get());
        }
        return IntakeTarget.None.INSTANCE;
    }

    private java.util.Optional<PipeRoute> findConnectedAnalyzer() {
        if (!(this.level instanceof Level)) {
            return java.util.Optional.empty();
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        queue.add(this.worldPosition);
        parent.put(this.worldPosition, this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < 64) {
            BlockPos cur = queue.poll();
            steps++;
            if (this.level.getBlockState(cur.below()).isAir()
                    && this.level.getBlockEntity(cur.below(2)) instanceof DnaAnalyzerBlockEntity analyzer) {
                List<BlockPos> path = new ArrayList<>();
                BlockPos step = cur;
                while (!step.equals(this.worldPosition)) {
                    path.add(step);
                    step = parent.getOrDefault(step, this.worldPosition);
                }
                return java.util.Optional.of(new PipeRoute(analyzer, path));
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (parent.containsKey(next)) {
                    continue;
                }
                parent.put(next, cur);
                BlockState st = this.level.getBlockState(next);
                if (st.getBlock() instanceof BioPipeBlock) {
                    queue.add(next);
                }
            }
        }
        return java.util.Optional.empty();
    }

    private java.util.Optional<ReconfigRoute> findConnectedReconfigurator() {
        if (!(this.level instanceof Level)) {
            return java.util.Optional.empty();
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        queue.add(this.worldPosition);
        parent.put(this.worldPosition, this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < 64) {
            BlockPos cur = queue.poll();
            steps++;
            if (this.level.getBlockState(cur.below()).isAir()
                    && this.level.getBlockEntity(cur.below(2)) instanceof DnaReconfiguratorBlockEntity reconfig) {
                return java.util.Optional.of(buildReconfigRoute(reconfig, cur, parent));
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (parent.containsKey(next)) {
                    continue;
                }
                parent.put(next, cur);
                if (this.level.getBlockEntity(next) instanceof DnaReconfiguratorBlockEntity reconfig) {
                    return java.util.Optional.of(buildReconfigRoute(reconfig, cur, parent));
                }
                BlockState st = this.level.getBlockState(next);
                if (st.getBlock() instanceof BioPipeBlock
                        || st.getBlock() instanceof DnaAnalyzerBlock
                        || st.getBlock() instanceof BioLinkRouterBlock
                        || st.getBlock() instanceof LabCasingBlock
                        || st.getBlock() instanceof LabMonitorBlock) {
                    queue.add(next);
                }
            }
        }
        java.util.Optional<DnaReconfiguratorBlockEntity> nearest = java.util.Optional.empty();
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dz = -6; dz <= 6; dz++) {
                    BlockPos p = this.worldPosition.offset(dx, dy, dz);
                    if (this.level.getBlockEntity(p) instanceof DnaReconfiguratorBlockEntity reconfig) {
                        double d = p.distSqr(this.worldPosition);
                        if (d < bestDistSq) {
                            bestDistSq = d;
                            nearest = java.util.Optional.of(reconfig);
                        }
                    }
                }
            }
        }
        return nearest.map(r -> new ReconfigRoute(r, List.of()));
    }

    private ReconfigRoute buildReconfigRoute(DnaReconfiguratorBlockEntity reconfig, BlockPos end, Map<BlockPos, BlockPos> parent) {
        List<BlockPos> path = new ArrayList<>();
        BlockPos step = end;
        while (!step.equals(this.worldPosition)) {
            path.add(step);
            step = parent.getOrDefault(step, this.worldPosition);
        }
        return new ReconfigRoute(reconfig, path);
    }

    private static void playPortSound(ServerLevel sl, BlockPos pos, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        WorldAudio.play(sl, pos, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private void syncUpdate() {
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private sealed interface IntakeTarget permits IntakeTarget.None, IntakeTarget.Analyzer, IntakeTarget.Reconfigurator {
        enum None implements IntakeTarget { INSTANCE }
        record Analyzer(PipeRoute route) implements IntakeTarget {}
        record Reconfigurator(ReconfigRoute route) implements IntakeTarget {}
    }

    private record PipeRoute(DnaAnalyzerBlockEntity analyzer, List<BlockPos> pipePath) {}

    private record ReconfigRoute(DnaReconfiguratorBlockEntity reconfigurator, List<BlockPos> pipePath) {}

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof Level) {
            net.minecraft.world.Containers.dropContents(this.level, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        NonNullList<ItemStack> single = NonNullList.withSize(1, ItemStack.EMPTY);
        single.set(0, this.buffer);
        ContainerHelper.saveAllItems(output, single);
        output.putBoolean("grinding", this.grinding);
        output.putInt("grind_ticks", this.grindTicks);
        output.putInt("liquid_color", this.liquidColor);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        NonNullList<ItemStack> single = NonNullList.withSize(1, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, single);
        if (!single.get(0).isEmpty()) {
            this.buffer = single.get(0);
        } else {
            String itemStr = input.getStringOr("buffer_item", "");
            int count = input.getIntOr("buffer_count", 0);
            if (itemStr.isEmpty() || count <= 0) {
                this.buffer = ItemStack.EMPTY;
            } else {
                Identifier id = Identifier.tryParse(itemStr);
                if (id instanceof Identifier) {
                    var itemOpt = BuiltInRegistries.ITEM.getOptional(id);
                    this.buffer = itemOpt.map(item -> new ItemStack(item, count)).orElse(ItemStack.EMPTY);
                } else {
                    this.buffer = ItemStack.EMPTY;
                }
            }
        }
        this.grinding = input.getBooleanOr("grinding", false);
        this.grindTicks = input.getIntOr("grind_ticks", 0);
        this.liquidColor = input.getIntOr("liquid_color", colorForStack(this.buffer));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public int[] getSlotsForFace(Direction side) { return SLOTS; }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return isGrindable(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) { return false; }

    @Override
    public int getContainerSize() { return 1; }

    @Override
    public boolean isEmpty() { return buffer.isEmpty(); }

    @Override
    public ItemStack getItem(int slot) { return slot == 0 ? buffer : ItemStack.EMPTY; }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (slot != 0 || buffer.isEmpty()) return ItemStack.EMPTY;
        ItemStack split = buffer.split(amount);
        setChanged();
        syncUpdate();
        return split;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (slot != 0) return ItemStack.EMPTY;
        ItemStack out = buffer;
        buffer = ItemStack.EMPTY;
        return out;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot == 0) {
            buffer = stack;
            liquidColor = colorForStack(stack);
            setChanged();
            syncUpdate();
        }
    }

    @Override
    public boolean stillValid(Player player) { return true; }

    @Override
    public void clearContent() {
        buffer = ItemStack.EMPTY;
        grinding = false;
        grindTicks = 0;
        setChanged();
        syncUpdate();
    }
}
