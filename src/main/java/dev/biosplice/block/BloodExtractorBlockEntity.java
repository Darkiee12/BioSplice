package dev.biosplice.block;

import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.network.BloodExtractorStatePayload;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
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
    private static final Map<UUID, BlockPos> ACTIVE_PLAYERS = new HashMap<>();

    private ItemStack vialSlot = ItemStack.EMPTY;
    private UUID lockedPlayerId;
    private Vec3 lockedPos;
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
        if (existing != null) {
            if (player.level().getBlockEntity(existing) instanceof BloodExtractorBlockEntity be) {
                be.releasePlayer(player);
            } else {
                ACTIVE_PLAYERS.remove(id);
                ServerPlayNetworking.send(player, new BloodExtractorStatePayload(false, 0));
            }
            return true;
        }
        BlockPos center = player.blockPosition();
        BloodExtractorBlockEntity nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (player.level().getBlockEntity(p) instanceof BloodExtractorBlockEntity be) {
                        double dSq = p.distSqr(center);
                        if (dSq < bestDistSq) {
                            bestDistSq = dSq;
                            nearest = be;
                        }
                    }
                }
            }
        }
        if (nearest != null) {
            return nearest.engagePlayer(player);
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

    public boolean insertOrExtractVial(ServerPlayer player, ItemStack handStack) {
        if (this.lockedPlayerId != null) {
            return false;
        }
        if (this.vialSlot.isEmpty()) {
            if (handStack.is(BioSpliceRegistries.EMPTY_VIAL)) {
                this.vialSlot = handStack.split(1);
                syncUpdate();
                if (this.level != null) {
                    this.level.playSound(null, this.worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 1.5f);
                }
                return true;
            }
            if (handStack.is(BioSpliceRegistries.DNA_VIAL)) {
                DnaVialComponent comp = handStack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                if (comp != null && comp.isHuman()) {
                    this.vialSlot = handStack.split(1);
                    syncUpdate();
                    if (this.level != null) {
                        this.level.playSound(null, this.worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 1.5f);
                    }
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
        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.6f, 1.4f);
        }
        return true;
    }

    public boolean engagePlayer(ServerPlayer player) {
        if (this.lockedPlayerId != null) {
            player.sendSystemMessage(Component.literal("[BioSplice] Blood Extractor Station is currently in use.")
                    .withStyle(ChatFormatting.YELLOW));
            return false;
        }
        DnaAnalyzerBlockEntity pipedAnalyzer = findConnectedAnalyzer();
        if (this.vialSlot.isEmpty() && pipedAnalyzer == null) {
            ItemStack main = player.getMainHandItem();
            ItemStack off = player.getOffhandItem();
            if (!insertOrExtractVial(player, main) && !insertOrExtractVial(player, off)) {
                player.sendSystemMessage(Component.literal("[BioSplice] Load an Empty Bio-Vial into the Blood Extractor (Right-Click with Empty Bio-Vial) or pipe it to a DNA Extractor first!")
                        .withStyle(ChatFormatting.YELLOW));
                return false;
            }
        }
        if (pipedAnalyzer == null && this.vialSlot.is(BioSpliceRegistries.DNA_VIAL)) {
            DnaVialComponent comp = this.vialSlot.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            if (comp != null && comp.isHuman() && !comp.variant().isEmpty() && !comp.variant().equals(player.getUUID().toString())) {
                player.sendSystemMessage(Component.literal("[BioSplice] Blood Extractor holds another player's DNA vial — Right-Click to remove it first.")
                        .withStyle(ChatFormatting.YELLOW));
                return false;
            }
        }
        this.lockedPlayerId = player.getUUID();
        var facing = getBlockState().hasProperty(BloodExtractorBlock.FACING)
                ? getBlockState().getValue(BloodExtractorBlock.FACING)
                : Direction.NORTH;
        var leftShift = facing.getClockWise();
        double sx = this.worldPosition.getX() + 0.5 + facing.getStepX() * 0.72 + leftShift.getStepX() * 0.30;
        double sy = this.worldPosition.getY();
        double sz = this.worldPosition.getZ() + 0.5 + facing.getStepZ() * 0.72 + leftShift.getStepZ() * 0.30;
        this.lockedPos = new Vec3(sx, sy, sz);
        float yaw = facing.getOpposite().toYRot();
        player.connection.teleport(sx, sy, sz, yaw, 40.0f);
        this.jabTimer = 10;
        ACTIVE_PLAYERS.put(player.getUUID(), this.worldPosition);
        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.8f, 1.2f);
        }
        int initPurity = pipedAnalyzer != null ? Math.round(pipedAnalyzer.visualFillRatio() * 100.0f) : currentPurity();
        ServerPlayNetworking.send(player, new BloodExtractorStatePayload(true, initPurity));
        syncUpdate();
        return true;
    }

    public void releasePlayer(ServerPlayer player) {
        if (this.lockedPlayerId != null) {
            ACTIVE_PLAYERS.remove(this.lockedPlayerId);
        }
        this.lockedPlayerId = null;
        this.lockedPos = null;
        this.jabTimer = 0;
        if (player != null) {
            ServerPlayNetworking.send(player, new BloodExtractorStatePayload(false, currentPurity()));
        }
        if (this.level != null) {
            this.level.playSound(null, this.worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.8f, 1.2f);
        }
        syncUpdate();
    }

    public void serverTick() {
        if (!(this.level instanceof ServerLevel sl) || this.lockedPlayerId == null) {
            return;
        }
        ServerPlayer player = sl.getServer().getPlayerList().getPlayer(this.lockedPlayerId);
        DnaAnalyzerBlockEntity pipedAnalyzer = findConnectedAnalyzer();
        if (player == null || !player.isAlive() || (this.vialSlot.isEmpty() && pipedAnalyzer == null)) {
            releasePlayer(player);
            return;
        }
        if (this.lockedPos != null) {
            player.teleportTo(this.lockedPos.x, this.lockedPos.y, this.lockedPos.z);
            player.setDeltaMovement(Vec3.ZERO);
        }
        this.jabTimer--;
        if (this.jabTimer <= 0) {
            this.jabTimer = 28;
            player.hurtServer(sl, sl.damageSources().generic(), 1.0f);
            sl.playSound(null, this.worldPosition, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.7f, 1.55f);
            BioSpliceParticles.send(sl, ParticleTypes.DAMAGE_INDICATOR,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 0.85, this.worldPosition.getZ() + 0.5,
                    3, 0.12, 0.12, 0.12, 0.02);

            int livePurity;
            if (pipedAnalyzer != null) {
                ItemStack sample = new ItemStack(BioSpliceRegistries.BLOOD_SAMPLE);
                sample.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, DnaVialComponent.playerBlood(
                        player.getUUID().toString(), player.getName().getString(), 1.5, sl.getGameTime()
                ));
                if (!pipedAnalyzer.feedSample(sample, false)) {
                    releasePlayer(player);
                    return;
                }
                livePurity = Math.min(100, Math.round(pipedAnalyzer.visualFillRatio() * 100.0f));
            } else {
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
                livePurity = next.purity();
            }
            syncUpdate();
            ServerPlayNetworking.send(player, new BloodExtractorStatePayload(true, livePurity));
            if (livePurity >= 99 || player.getHealth() <= 2.0f) {
                sl.playSound(null, this.worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.9f, 1.3f);
                releasePlayer(player);
            }
        }
    }

    private DnaAnalyzerBlockEntity findConnectedAnalyzer() {
        if (this.level == null) return null;
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(this.worldPosition);
        seen.add(this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < 48) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction d : Direction.values()) {
                BlockPos next = cur.relative(d);
                if (!seen.add(next)) continue;
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof DnaAnalyzerBlockEntity analyzer && analyzer.hasVial() && analyzer.isAssemblyValid()) {
                    return analyzer;
                }
                Block b = this.level.getBlockState(next).getBlock();
                if (b instanceof BioPipeBlock || b instanceof BioIntakePortBlock || b instanceof VialPurifierBlock) {
                    queue.add(next);
                    if (d == Direction.DOWN || b instanceof BioPipeBlock) {
                        BlockPos dropCheck = next.below(2);
                        if (this.level.getBlockEntity(dropCheck) instanceof DnaAnalyzerBlockEntity analyzer
                                && analyzer.hasVial() && analyzer.isAssemblyValid()) {
                            return analyzer;
                        }
                    }
                }
            }
        }
        return null;
    }

    private void syncUpdate() {
        setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean hasVial() {
        return this.level != null && this.level.isClientSide() ? clientHasVial : !vialSlot.isEmpty();
    }

    public boolean isLocked() {
        return this.level != null && this.level.isClientSide() ? clientLocked : lockedPlayerId != null;
    }

    public int currentPurity() {
        if (this.level != null && this.level.isClientSide()) {
            return clientPurity;
        }
        if (this.vialSlot.is(BioSpliceRegistries.DNA_VIAL)) {
            DnaVialComponent c = this.vialSlot.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            return c == null ? 0 : c.purity();
        }
        return 0;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel sl && this.lockedPlayerId != null) {
            ServerPlayer locked = sl.getServer().getPlayerList().getPlayer(this.lockedPlayerId);
            if (locked != null) {
                releasePlayer(locked);
            } else {
                ACTIVE_PLAYERS.remove(this.lockedPlayerId);
                this.lockedPlayerId = null;
            }
        }
        if (this.level != null && !this.vialSlot.isEmpty()) {
            net.minecraft.world.Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, this.vialSlot);
            this.vialSlot = ItemStack.EMPTY;
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putBoolean("has_vial", !vialSlot.isEmpty());
        output.putBoolean("locked", lockedPlayerId != null);
        output.putInt("purity", currentPurity());
        if (vialSlot.is(BioSpliceRegistries.DNA_VIAL)) {
            DnaVialComponent c = vialSlot.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            if (c != null) {
                output.putBoolean("is_dna", true);
                output.putString("uuid", c.variant());
                output.putString("owner", c.ownerName());
                output.putDouble("units", c.sampleUnits());
                output.putLong("tick", c.extractedAtTick());
            }
        } else {
            output.putBoolean("is_dna", false);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.clientHasVial = input.getBooleanOr("has_vial", false);
        this.clientLocked = input.getBooleanOr("locked", false);
        this.clientPurity = input.getIntOr("purity", 0);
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
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
