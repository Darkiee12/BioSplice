package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.network.BloodExtractorStatePayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

public class BloodExtractorBlockEntity extends BlockEntity {
    public sealed interface BloodTarget permits BloodTarget.None, BloodTarget.Reservoir, BloodTarget.CloneVat {
        enum None implements BloodTarget { INSTANCE }
        record Reservoir(PerfusionReservoirBlockEntity reservoir) implements BloodTarget {}
        record CloneVat(CloneVatControllerBlockEntity vat) implements BloodTarget {}
    }

    private sealed interface ExtractorLookup permits ExtractorLookup.Missing, ExtractorLookup.Found {
        enum Missing implements ExtractorLookup { INSTANCE }
        record Found(BloodExtractorBlockEntity extractor, double distSq) implements ExtractorLookup {}
    }

    private sealed interface CloneVatLookup permits CloneVatLookup.Missing, CloneVatLookup.Found {
        enum Missing implements CloneVatLookup { INSTANCE }
        record Found(CloneVatControllerBlockEntity vat) implements CloneVatLookup {}
    }

    private sealed interface ExtractionLock permits ExtractionLock.Idle, ExtractionLock.Locked {
        enum Idle implements ExtractionLock { INSTANCE }
        record Locked(UUID playerId, Vec3 anchorPos) implements ExtractionLock {}
    }

    private static final Map<UUID, BlockPos> ACTIVE_PLAYERS = new HashMap<>();

    static {
        dev.biosplice.util.ScopedCacheRegistry.register(dev.biosplice.util.CacheScope.SERVER_LIFECYCLE, ACTIVE_PLAYERS::clear);
    }

    public static void onPlayerDisconnect(UUID playerId) {
        ACTIVE_PLAYERS.remove(playerId);
    }

    private ItemStack vialSlot = ItemStack.EMPTY;
    private ExtractionLock extractionLock = ExtractionLock.Idle.INSTANCE;
    private int jabTimer;
    private boolean clientLocked;
    private int clientPurity;
    private boolean clientHasVial;

    public BloodExtractorBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.BLOOD_EXTRACTOR_BE, pos, state);
    }

    public static boolean toggleForPlayer(ServerPlayer player) {
        UUID id = player.getUUID();
        BlockPos existing = ACTIVE_PLAYERS.get(id);
        if (existing instanceof BlockPos) {
            if (player.level().getBlockEntity(existing) instanceof BloodExtractorBlockEntity be) {
                be.releasePlayer(player);
            } else {
                ACTIVE_PLAYERS.remove(id);
                ServerPlayNetworking.send(player, new BloodExtractorStatePayload(false, 0));
            }
            return true;
        }
        BlockPos center = player.blockPosition();
        ExtractorLookup nearest = ExtractorLookup.Missing.INSTANCE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (player.level().getBlockEntity(p) instanceof BloodExtractorBlockEntity be) {
                        double dSq = p.distSqr(center);
                        boolean closer = switch (nearest) {
                            case ExtractorLookup.Missing _ -> true;
                            case ExtractorLookup.Found(_, double bestDistSq) -> dSq < bestDistSq;
                        };
                        if (closer) {
                            nearest = new ExtractorLookup.Found(be, dSq);
                        }
                    }
                }
            }
        }
        if (nearest instanceof ExtractorLookup.Found(BloodExtractorBlockEntity extractor, _)) {
            return extractor.engagePlayer(player);
        }
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -6; dz <= 6; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (player.level().getBlockEntity(p) instanceof BloodExtractorBlockEntity) {
                        player.sendSystemMessage(Component.literal("[BioSplice] Move closer to the Blood Extractor Station and press [V].")
                                .withStyle(ChatFormatting.YELLOW));
                        return false;
                    }
                }
            }
        }
        return false;
    }

    private void playBlockSound(SoundEvent sound, float volume, float pitch) {
        if (this.level instanceof Level) {
            WorldAudio.play(this.level, this.worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
        }
    }

    private boolean isClientWorld() {
        return this.level instanceof Level lvl && lvl.isClientSide();
    }

    public boolean insertOrExtractVial(ServerPlayer player, ItemStack handStack) {
        if (this.extractionLock instanceof ExtractionLock.Locked) {
            return false;
        }
        if (this.vialSlot.isEmpty()) {
            if (handStack.is(BioSpliceRegistries.EMPTY_VIAL)) {
                this.vialSlot = handStack.split(1);
                syncUpdate();
                playBlockSound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.6f, 1.5f);
                return true;
            }
            if (handStack.is(BioSpliceRegistries.DNA_VIAL)) {
                DnaVialComponent comp = handStack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                if (comp instanceof DnaVialComponent && comp.isHuman()) {
                    this.vialSlot = handStack.split(1);
                    syncUpdate();
                    playBlockSound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.6f, 1.5f);
                    return true;
                }
            }
            return false;
        }
        ItemStack out = this.vialSlot.copy();
        this.vialSlot = ItemStack.EMPTY;
        syncUpdate();
        if (!player.getInventory().add(out) && this.level instanceof ServerLevel sl) {
            player.spawnAtLocation(sl, out);
        }
        playBlockSound(SoundEvents.IRON_TRAPDOOR_OPEN, 0.6f, 1.4f);
        return true;
    }

    public boolean engagePlayer(ServerPlayer player) {
        if (this.extractionLock instanceof ExtractionLock.Locked) {
            player.sendSystemMessage(Component.literal("[BioSplice] Blood Extractor Station is currently in use.")
                    .withStyle(ChatFormatting.YELLOW));
            return false;
        }
        if (this.vialSlot.isEmpty()) {
            ItemStack main = player.getMainHandItem();
            ItemStack off = player.getOffhandItem();
            insertOrExtractVial(player, main);
            if (this.vialSlot.isEmpty()) {
                insertOrExtractVial(player, off);
            }
        }
        BloodTarget pipedTarget = this.vialSlot.isEmpty() ? findConnectedBloodTarget() : BloodTarget.None.INSTANCE;
        if (this.vialSlot.isEmpty() && pipedTarget instanceof BloodTarget.None) {
            player.sendSystemMessage(Component.literal("[BioSplice] Load an Empty Bio-Vial into the Blood Extractor (Right-Click) or pipe it to a Perfusion Reservoir / Bio-Replicator first!")
                    .withStyle(ChatFormatting.YELLOW));
            return false;
        }
        if (!this.vialSlot.isEmpty() && this.vialSlot.is(BioSpliceRegistries.DNA_VIAL)) {
            DnaVialComponent comp = this.vialSlot.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            if (comp instanceof DnaVialComponent && comp.isHuman() && !comp.variant().isEmpty() && !comp.variant().equals(player.getUUID().toString())) {
                player.sendSystemMessage(Component.literal("[BioSplice] Blood Extractor holds another player's DNA vial — Right-Click to remove it first.")
                        .withStyle(ChatFormatting.YELLOW));
                return false;
            }
            if (currentPurity() >= 99) {
                boolean hasTarget = !(findConnectedBloodTarget() instanceof BloodTarget.None);
                String msg = hasTarget
                        ? "[BioSplice] Mounted vial is already 99% full — Right-Click to take it, then press [V] to pump blood into the piped machine."
                        : "[BioSplice] Mounted vial is already 99% full — Right-Click to collect it.";
                player.sendSystemMessage(Component.literal(msg).withStyle(ChatFormatting.YELLOW));
                return false;
            }
        }
        UUID lockingId = player.getUUID();
        var facing = getBlockState().hasProperty(BloodExtractorBlock.FACING)
                ? getBlockState().getValue(BloodExtractorBlock.FACING)
                : Direction.NORTH;
        var leftShift = facing.getClockWise();
        double sx = this.worldPosition.getX() + 0.5 + facing.getStepX() * 0.72 + leftShift.getStepX() * 0.30;
        double sy = this.worldPosition.getY();
        double sz = this.worldPosition.getZ() + 0.5 + facing.getStepZ() * 0.72 + leftShift.getStepZ() * 0.30;
        this.extractionLock = new ExtractionLock.Locked(lockingId, new Vec3(sx, sy, sz));
        float yaw = facing.getOpposite().toYRot();
        player.connection.teleport(sx, sy, sz, yaw, 40.0f);
        this.jabTimer = 10;
        ACTIVE_PLAYERS.put(player.getUUID(), this.worldPosition);
        playBlockSound(SoundEvents.PISTON_CONTRACT, 0.8f, 1.2f);
        int initProgress = switch (pipedTarget) {
            case BloodTarget.Reservoir r -> Math.round((r.reservoir().bloodSamples() * 100.0f) / PerfusionReservoirBlockEntity.MAX_CAPACITY);
            case BloodTarget.CloneVat c -> Math.round((c.vat().bloodSamples() * 100.0f) / CloneVatResources.REQUIRED_BLOOD_SAMPLES);
            case BloodTarget.None _ -> currentPurity();
        };
        ServerPlayNetworking.send(player, new BloodExtractorStatePayload(true, initProgress));
        syncUpdate();
        return true;
    }

    public void releasePlayer(ServerPlayer player) {
        clearExtractionLock();
        ServerPlayNetworking.send(player, new BloodExtractorStatePayload(false, currentPurity()));
        playBlockSound(SoundEvents.PISTON_EXTEND, 0.8f, 1.2f);
        syncUpdate();
    }

    private void releaseLockedOffline() {
        clearExtractionLock();
        playBlockSound(SoundEvents.PISTON_EXTEND, 0.8f, 1.2f);
        syncUpdate();
    }

    private void clearExtractionLock() {
        if (this.extractionLock instanceof ExtractionLock.Locked(UUID lockedId, Vec3 _)) {
            ACTIVE_PLAYERS.remove(lockedId);
        }
        this.extractionLock = ExtractionLock.Idle.INSTANCE;
        this.jabTimer = 0;
    }

    public void serverTick() {
        if (!(this.level instanceof ServerLevel sl) || !(this.extractionLock instanceof ExtractionLock.Locked(UUID lockedId, Vec3 anchor))) {
            return;
        }
        ServerPlayer player = sl.getServer().getPlayerList().getPlayer(lockedId);
        if (!(player instanceof ServerPlayer)) {
            releaseLockedOffline();
            return;
        }
        BloodTarget pipedTarget = this.vialSlot.isEmpty() ? findConnectedBloodTarget() : BloodTarget.None.INSTANCE;
        if (!player.isAlive() || (this.vialSlot.isEmpty() && pipedTarget instanceof BloodTarget.None)) {
            releasePlayer(player);
            return;
        }
        player.teleportTo(anchor.x, anchor.y, anchor.z);
        player.setDeltaMovement(Vec3.ZERO);
        this.jabTimer--;
        if (this.jabTimer <= 0) {
            this.jabTimer = 28;
            player.hurtServer(sl, sl.damageSources().generic(), 1.0f);
            playBlockSound(SoundEvents.BREWING_STAND_BREW, 0.7f, 1.55f);
            BioSpliceParticles.send(sl, ParticleTypes.DAMAGE_INDICATOR,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.85, this.worldPosition.getZ() + 0.5,
                    3, 0.12, 0.12, 0.12, 0.02);

            int liveProgress;
            boolean done;
            switch (pipedTarget) {
                case BloodTarget.Reservoir r -> {
                    if (!r.reservoir().addBlood(1)) {
                        releasePlayer(player);
                        return;
                    }
                    liveProgress = Math.min(100, Math.round((r.reservoir().bloodSamples() * 100.0f) / PerfusionReservoirBlockEntity.MAX_CAPACITY));
                    done = r.reservoir().bloodSamples() >= PerfusionReservoirBlockEntity.MAX_CAPACITY;
                }
                case BloodTarget.CloneVat c -> {
                    if (!c.vat().addPipedBlood(1)) {
                        releasePlayer(player);
                        return;
                    }
                    liveProgress = Math.min(100, Math.round((c.vat().bloodSamples() * 100.0f) / CloneVatResources.REQUIRED_BLOOD_SAMPLES));
                    done = c.vat().bloodSamples() >= CloneVatResources.REQUIRED_BLOOD_SAMPLES;
                }
                case BloodTarget.None _ -> {
                    DnaVialComponent next;
                    if (this.vialSlot.is(BioSpliceRegistries.EMPTY_VIAL)) {
                        next = DnaVialComponent.playerBlood(player.getUUID().toString(), player.getName().getString(), 1.5, sl.getGameTime());
                        this.vialSlot = new ItemStack(BioSpliceRegistries.DNA_VIAL);
                        this.vialSlot.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, next);
                    } else {
                        DnaVialComponent existing = this.vialSlot.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                        next = existing == null
                                ? DnaVialComponent.playerBlood(player.getUUID().toString(), player.getName().getString(), 1.5, sl.getGameTime())
                                : existing.addPlayerBlood(1.5, sl.getGameTime());
                        this.vialSlot.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, next);
                    }
                    liveProgress = next.purity();
                    done = liveProgress >= 99;
                }
            }
            syncUpdate();
            ServerPlayNetworking.send(player, new BloodExtractorStatePayload(true, liveProgress));
            if (done || player.getHealth() <= 2.0f) {
                playBlockSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f, 1.3f);
                releasePlayer(player);
            }
        }
    }

    public BloodTarget findConnectedBloodTarget() {
        Level lvl = this.level;
        if (!(lvl instanceof Level)) return BloodTarget.None.INSTANCE;
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(this.worldPosition);
        seen.add(this.worldPosition);
        int steps = 0;
        BloodTarget fallbackReservoir = BloodTarget.None.INSTANCE;
        while (!queue.isEmpty() && steps < 64) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction d : Direction.values()) {
                if (!PipeNetwork.canTraverse(lvl, cur, d)) continue;
                BlockPos next = cur.relative(d);
                if (!seen.add(next) || !lvl.isLoaded(next)) continue;
                BlockEntity be = lvl.getBlockEntity(next);
                if (be instanceof CloneVatControllerBlockEntity vat
                        && vat.bloodSamples() < CloneVatResources.REQUIRED_BLOOD_SAMPLES) {
                    return new BloodTarget.CloneVat(vat);
                }
                if (fallbackReservoir instanceof BloodTarget.None && be instanceof PerfusionReservoirBlockEntity reservoir) {
                    var fluid = reservoir.fluid();
                    if ((fluid == PerfusionReservoirBlockEntity.ReservoirFluid.EMPTY
                            || fluid == PerfusionReservoirBlockEntity.ReservoirFluid.BLOOD)
                            && reservoir.units() < PerfusionReservoirBlockEntity.MAX_CAPACITY) {
                        fallbackReservoir = new BloodTarget.Reservoir(reservoir);
                    }
                }
                Block b = lvl.getBlockState(next).getBlock();
                if (b instanceof CloneVatIntakeBlock || b instanceof LabCasingBlock) {
                    if (findNearbyCloneVat(lvl, next) instanceof CloneVatLookup.Found(CloneVatControllerBlockEntity vat)
                            && vat.bloodSamples() < CloneVatResources.REQUIRED_BLOOD_SAMPLES) {
                        return new BloodTarget.CloneVat(vat);
                    }
                }
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock) {
                    queue.add(next);
                }
            }
        }
        return fallbackReservoir;
    }

    private CloneVatLookup findNearbyCloneVat(Level lvl, BlockPos baseBlockPos) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                BlockPos check = baseBlockPos.offset(dx, 0, dz);
                if (lvl.isLoaded(check)
                        && lvl.getBlockEntity(check) instanceof CloneVatControllerBlockEntity vat) {
                    return new CloneVatLookup.Found(vat);
                }
            }
        }
        return CloneVatLookup.Missing.INSTANCE;
    }

    private void syncUpdate() {
        setChanged();
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
            PerfusionTubingBlock.refreshConnectedNetwork(this.level, this.worldPosition);
        }
    }

    public boolean hasVial() {
        return isClientWorld() ? clientHasVial : !vialSlot.isEmpty();
    }

    public boolean isLocked() {
        return isClientWorld() ? clientLocked : extractionLock instanceof ExtractionLock.Locked;
    }

    public int currentPurity() {
        if (isClientWorld()) {
            return clientPurity;
        }
        if (this.vialSlot.is(BioSpliceRegistries.DNA_VIAL)) {
            DnaVialComponent c = this.vialSlot.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            return c instanceof DnaVialComponent v ? v.purity() : 0;
        }
        return 0;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel sl && this.extractionLock instanceof ExtractionLock.Locked(UUID lockedId, Vec3 _)) {
            ServerPlayer locked = sl.getServer().getPlayerList().getPlayer(lockedId);
            if (locked instanceof ServerPlayer) {
                releasePlayer(locked);
            } else {
                clearExtractionLock();
            }
        }
        if (this.level instanceof Level && !this.vialSlot.isEmpty()) {
            net.minecraft.world.Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, this.vialSlot);
            this.vialSlot = ItemStack.EMPTY;
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        NonNullList<ItemStack> single = NonNullList.withSize(1, ItemStack.EMPTY);
        single.set(0, this.vialSlot);
        ContainerHelper.saveAllItems(output, single);
        output.putBoolean("has_vial", !vialSlot.isEmpty());
        output.putBoolean("locked", extractionLock instanceof ExtractionLock.Locked);
        output.putInt("purity", currentPurity());
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.clientHasVial = input.getBooleanOr("has_vial", false);
        this.clientLocked = input.getBooleanOr("locked", false);
        this.clientPurity = input.getIntOr("purity", 0);
        NonNullList<ItemStack> single = NonNullList.withSize(1, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, single);
        if (!single.get(0).isEmpty()) {
            this.vialSlot = single.get(0);
            this.clientHasVial = true;
            return;
        }
        if (this.clientHasVial) {
            if (input.getBooleanOr("is_dna", false)) {
                this.vialSlot = new ItemStack(BioSpliceRegistries.DNA_VIAL);
                this.vialSlot.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, DnaVialComponent.playerBlood(
                        input.getStringOr("uuid", ""),
                        input.getStringOr("owner", "Player"),
                        input.getDoubleOr("units", 1.0),
                        input.getLongOr("tick", 0L)
                ));
            } else {
                this.vialSlot = new ItemStack(BioSpliceRegistries.EMPTY_VIAL);
            }
        } else {
            this.vialSlot = ItemStack.EMPTY;
        }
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
