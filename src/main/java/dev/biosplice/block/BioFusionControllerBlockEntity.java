package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.chimera.ChimeraArchetype;
import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.chimera.ChimeraData;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaEligibility;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.morph.TargetPaletteExtractor;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

import dev.biosplice.assembly.AssemblyLockManager;

public final class BioFusionControllerBlockEntity extends BlockEntity implements LockedStructureController {
    public static final int BASE_LOCK_TICKS = 70;
    public static final int BASE_DISSOLUTION_TICKS = 130;
    public static final int BASE_TRANSFER_TICKS = 120;
    public static final int BASE_GRAFTING_TICKS = 120;

    private static final Set<BioFusionControllerBlockEntity> ACTIVE_CONTROLLERS =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private FusionStage stage = FusionStage.IDLE;
    private int stageTicks = 0;
    private int lockEnd = BASE_LOCK_TICKS;
    private int dissolutionEnd = BASE_LOCK_TICKS + BASE_DISSOLUTION_TICKS;
    private int transferEnd = BASE_LOCK_TICKS + BASE_DISSOLUTION_TICKS + BASE_TRANSFER_TICKS;
    private int totalTicks = BASE_LOCK_TICKS + BASE_DISSOLUTION_TICKS + BASE_TRANSFER_TICKS + BASE_GRAFTING_TICKS;
    private int structureCode = BioFusionStructureValidator.STRUCT_NO_FLOOR;
    private int validationCooldown = 0;
    private String lastError = "";
    private sealed interface LayoutState permits LayoutState.Unvalidated, LayoutState.Valid {
        enum Unvalidated implements LayoutState { INSTANCE }
        record Valid(BioFusionStructureValidator.LayoutMatch match) implements LayoutState {}
    }

    private sealed interface SubjectRef permits SubjectRef.None, SubjectRef.Tracked {
        enum None implements SubjectRef { INSTANCE }
        record Tracked(UUID id) implements SubjectRef {}

        static SubjectRef parse(String raw) {
            if (raw.isEmpty()) {
                return None.INSTANCE;
            }
            try {
                return new Tracked(UUID.fromString(raw));
            } catch (IllegalArgumentException ignored) {
                return None.INSTANCE;
            }
        }

        default boolean matches(UUID candidate) {
            return this instanceof Tracked(UUID id) && id.equals(candidate);
        }

        default String serialized() {
            return switch (this) {
                case None _ -> "";
                case Tracked(UUID id) -> id.toString();
            };
        }
    }

    private sealed interface ResolvedSubject permits ResolvedSubject.Missing, ResolvedSubject.Present {
        enum Missing implements ResolvedSubject { INSTANCE }
        record Present(LivingEntity entity) implements ResolvedSubject {}

        static ResolvedSubject lookup(ServerLevel sl, SubjectRef ref) {
            if (ref instanceof SubjectRef.Tracked(UUID id) && sl.getEntity(id) instanceof LivingEntity living && living.isAlive()) {
                return new Present(living);
            }
            return Missing.INSTANCE;
        }
    }

    private LayoutState layoutState = LayoutState.Unvalidated.INSTANCE;
    private List<BlockPos> airGaps = List.of();

    private SubjectRef recipientRef = SubjectRef.None.INSTANCE;
    private SubjectRef donorRef = SubjectRef.None.INSTANCE;
    private boolean donorIsPlayer = false;
    private boolean donorInLeftBay = false;
    private boolean recipientWasNoAi;
    private boolean donorWasNoAi;
    private boolean recipientWasNoGravity;
    private boolean donorWasNoGravity;
    private int recipientColor = 0x22D3EE;
    private int donorColor = 0xF472B6;
    private int donorSecondaryColor = 0x38BDF8;
    private int donorTertiaryColor = 0xA855F7;
    private String pendingDonorMobId = "";
    private String pendingDonorName = "";
    private ChimeraArchetype pendingArchetype = ChimeraArchetype.QUADRUPED;
    private boolean donorResolved = false;
    private boolean graftStarted = false;

    public BioFusionControllerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BE, pos, state);
    }

    public static boolean isSubjectActive(UUID entityId) {
        for (BioFusionControllerBlockEntity be : ACTIVE_CONTROLLERS) {
            if (be.stage.isActive() && !be.isRemoved()
                    && (be.recipientRef.matches(entityId) || be.donorRef.matches(entityId))) {
                return true;
            }
        }
        return false;
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        UUID playerId = player.getUUID();
        for (BioFusionControllerBlockEntity be : List.copyOf(ACTIVE_CONTROLLERS)) {
            if (!be.stage.isActive()) {
                ACTIVE_CONTROLLERS.remove(be);
                continue;
            }
            boolean isRecipient = be.recipientRef.matches(playerId);
            boolean isDonor = be.donorRef.matches(playerId);
            if (!isRecipient && !isDonor) {
                continue;
            }
            if (isRecipient) {
                be.restoreSubject(player, be.recipientWasNoAi, be.recipientWasNoGravity);
                if (be.graftStarted && be.stageTicks < be.totalTicks) {
                    if (ChimeraAttachments.get(player) instanceof ChimeraAttachments.ChimeraLookup.Attached(ChimeraData cur)
                            && !cur.graftProgress().isComplete()) {
                        ChimeraAttachments.clear(player);
                    }
                }
            }
            if (isDonor) {
                be.restoreSubject(player, be.donorWasNoAi, be.donorWasNoGravity);
            }
            if (be.level instanceof ServerLevel sl) {
                be.abortActive(sl);
            } else {
                be.clearSession();
            }
        }
    }

    public static void clearActiveRegistry() {
        ACTIVE_CONTROLLERS.clear();
    }

    public boolean isStructureValid() {
        return this.structureCode == BioFusionStructureValidator.STRUCT_VALID;
    }

    public FusionStage getStage() {
        return stage;
    }

    public int getStageTicks() {
        return stageTicks;
    }

    public int getLockEnd() {
        return lockEnd;
    }

    public int getDissolutionEnd() {
        return dissolutionEnd;
    }

    public int getTransferEnd() {
        return transferEnd;
    }

    public int getTotalTicks() {
        return totalTicks;
    }

    public boolean isDonorInLeftBay() {
        return donorInLeftBay;
    }

    public List<BlockPos> getAirGaps() {
        return airGaps;
    }

    public float getProgressRatio() {
        if (!stage.isActive()) {
            return 0.0f;
        }
        return Math.min(1.0f, stageTicks / (float) Math.max(1, totalTicks));
    }

    public int getRecipientColor() {
        return recipientColor;
    }

    public int getDonorColor() {
        return donorColor;
    }

    public int[] getDonorPalette() {
        return new int[]{
                0xFF000000 | (donorColor & 0xFFFFFF),
                0xFF000000 | (donorSecondaryColor & 0xFFFFFF),
                0xFF000000 | (donorTertiaryColor & 0xFFFFFF)
        };
    }

    public BioFusionStructureValidator.LayoutMatch getOrComputeLayout() {
        if (this.layoutState instanceof LayoutState.Valid(var match)) {
            return match;
        }
        if (this.level instanceof Level) {
            Direction front = getBlockState().hasProperty(BioFusionControllerBlock.FACING)
                    ? getBlockState().getValue(BioFusionControllerBlock.FACING)
                    : Direction.NORTH;
            ChunkSectionScanner.FastBlockReader reader = new ChunkSectionScanner.FastBlockReader(this.level);
            BioFusionStructureValidator.LayoutMatch match = BioFusionStructureValidator.validate(
                    this.worldPosition,
                    front,
                    pos -> classifyBlockState(reader.getBlockState(pos))
            );
            if (match.code() == BioFusionStructureValidator.STRUCT_VALID) {
                this.layoutState = new LayoutState.Valid(match);
                return match;
            }
        }
        return BioFusionStructureValidator.computeGeometry(this.worldPosition, getFrontDirection());
    }

    public Direction getFrontDirection() {
        if (this.layoutState instanceof LayoutState.Valid(var match)) {
            return match.front();
        }
        return getBlockState().hasProperty(BioFusionControllerBlock.FACING)
                ? getBlockState().getValue(BioFusionControllerBlock.FACING)
                : Direction.NORTH;
    }

    public String getStatusSummary() {
        if (!isStructureValid()) {
            return "Bio-Fusion: " + BioFusionStructureValidator.diagnosticMessage(this.structureCode);
        }
        if (!stage.isActive()) {
            return lastError.isEmpty()
                    ? "Bio-Fusion: Ready (Stand in either bay with Mob in other)"
                    : "Bio-Fusion: " + lastError;
        }
        String phaseName = switch (stage) {
            case IDLE -> "Idle";
            case DUAL_LOCK -> "Dual Stasis Lock";
            case DONOR_DISSOLUTION -> "Upward Donor Dissolution";
            case CONDUIT_TRANSFER -> "Conduit Transfer";
            case LIVE_GRAFTING -> "Live Chimera Grafting";
        };
        int pct = Math.min(100, Math.round(getProgressRatio() * 100.0f));
        return "Bio-Fusion: " + phaseName + " (" + pct + "%)";
    }

    public void revalidateStructure() {
        if (!(this.level instanceof Level lvl)) {
            return;
        }
        Direction front = getBlockState().hasProperty(BioFusionControllerBlock.FACING)
                ? getBlockState().getValue(BioFusionControllerBlock.FACING)
                : Direction.NORTH;
        ChunkSectionScanner.FastBlockReader reader = new ChunkSectionScanner.FastBlockReader(lvl);
        BioFusionStructureValidator.LayoutMatch match = BioFusionStructureValidator.validate(
                this.worldPosition,
                front,
                pos -> classifyBlockState(reader.getBlockState(pos))
        );
        boolean changed = match.code() != this.structureCode || !match.airGaps().equals(this.airGaps);
        this.layoutState = new LayoutState.Valid(match);
        this.structureCode = match.code();
        this.airGaps = match.airGaps();
        if (changed) {
            syncBlock();
        }
    }

    public void emitAirGapParticles(ServerLevel sl) {
        if (this.airGaps.isEmpty()) {
            return;
        }
        DustParticleOptions red = new DustParticleOptions(0xFF2222, 1.45f);
        for (BlockPos gap : this.airGaps) {
            BioSpliceParticles.send(sl, red, gap.getX() + 0.5, gap.getY() + 0.5, gap.getZ() + 0.5, 10, 0.28, 0.28, 0.28, 0.01);
        }
    }

    private BioFusionStructureValidator.BlockKind classifyBlock(BlockPos pos) {
        if (!(this.level instanceof Level)) {
            return BioFusionStructureValidator.BlockKind.OTHER;
        }
        return classifyBlockState(this.level.getBlockState(pos));
    }

    private static BioFusionStructureValidator.BlockKind classifyBlockState(BlockState st) {
        if (st.is(BioSpliceRegistries.LAB_CASING_BLOCK)
                || st.is(BioSpliceRegistries.CONTAINMENT_GLASS_BLOCK)
                || st.is(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK)
                || st.is(BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK)
                || st.is(BioSpliceRegistries.LAB_MONITOR_BLOCK)
                || st.is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
            return BioFusionStructureValidator.BlockKind.ENCLOSURE;
        }
        if (st.is(BioSpliceRegistries.AIRLOCK_DOOR_BLOCK)) {
            return BioFusionStructureValidator.BlockKind.AIRLOCK_DOOR;
        }
        if (st.is(BioSpliceRegistries.BIO_PIPE_BLOCK)) {
            return BioFusionStructureValidator.BlockKind.BIO_PIPE;
        }
        if (st.is(BioSpliceRegistries.RESTRAINT_ARM_BLOCK)) {
            return BioFusionStructureValidator.BlockKind.RESTRAINT_ARM;
        }
        if (st.is(BioSpliceRegistries.STASIS_HELMET_RIG_BLOCK)) {
            return BioFusionStructureValidator.BlockKind.STASIS_HELMET;
        }
        if (st.is(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BLOCK)) {
            return BioFusionStructureValidator.BlockKind.CONTROLLER;
        }
        return BioFusionStructureValidator.BlockKind.OTHER;
    }

    public boolean tryStartFusion(Player operator) {
        return tryStartFusion(true);
    }

    public boolean tryStartFusion(boolean allowAbort) {
        if (!(this.level instanceof ServerLevel sl)) {
            return false;
        }
        revalidateStructure();
        if (!isStructureValid() || !(this.layoutState instanceof LayoutState.Valid(var layout))) {
            emitAirGapParticles(sl);
            playFailSound(sl);
            return false;
        }
        if (this.stage.isActive()) {
            if (allowAbort && this.stage == FusionStage.DUAL_LOCK) {
                abortActive(sl);
                this.lastError = "Aborted";
                syncBlock();
                return true;
            }
            return false;
        }

        List<LivingEntity> leftList = findSubjectsInBay(sl, layout.bayAMin(), layout.bayAMax());
        List<LivingEntity> rightList = findSubjectsInBay(sl, layout.bayBMin(), layout.bayBMax());
        if (leftList.size() > 1 || rightList.size() > 1) {
            this.lastError = "Multiple Subjects in Bay (1 per bay required)";
            playFailSound(sl);
            syncBlock();
            return false;
        }
        if (leftList.isEmpty() || rightList.isEmpty()) {
            this.lastError = "Need 1 Subject in each Bay (Player + Mob)";
            playFailSound(sl);
            syncBlock();
            return false;
        }

        LivingEntity leftEntity = leftList.get(0);
        LivingEntity rightEntity = rightList.get(0);
        boolean swapDonorLeft = !(leftEntity instanceof Player) && (rightEntity instanceof Player);
        LivingEntity recipient = swapDonorLeft ? rightEntity : leftEntity;
        LivingEntity donor = swapDonorLeft ? leftEntity : rightEntity;
        if (recipient.getUUID().equals(donor.getUUID())) {
            this.lastError = "Need 2 Distinct Subjects";
            playFailSound(sl);
            syncBlock();
            return false;
        }

        configureStageDurations();
        this.donorInLeftBay = swapDonorLeft;
        this.recipientRef = new SubjectRef.Tracked(recipient.getUUID());
        this.donorRef = new SubjectRef.Tracked(donor.getUUID());
        this.donorIsPlayer = donor instanceof ServerPlayer;
        this.recipientWasNoAi = recipient instanceof Mob m && m.isNoAi();
        this.donorWasNoAi = donor instanceof Mob m && m.isNoAi();
        this.recipientWasNoGravity = recipient.isNoGravity();
        this.donorWasNoGravity = donor.isNoGravity();
        this.recipientColor = resolveEntityColor(recipient);
        this.donorColor = resolveEntityColor(donor);
        this.donorSecondaryColor = deriveSecondaryColor(this.donorColor);
        this.donorTertiaryColor = deriveTertiaryColor(this.donorColor);
        this.pendingDonorMobId = donor instanceof Player
                ? "biosplice:human"
                : EntityType.getKey(donor.getType()).toString();
        this.pendingDonorName = donor.getDisplayName().getString();
        this.pendingArchetype = ChimeraArchetype.fromEntity(donor);
        this.stage = FusionStage.DUAL_LOCK;
        this.stageTicks = 0;
        this.donorResolved = false;
        this.graftStarted = false;
        this.lastError = "";
        ACTIVE_CONTROLLERS.add(this);

        Vec3 recipientAnchor = Vec3.atBottomCenterOf(swapDonorLeft ? layout.rightBayPos() : layout.leftBayPos());
        Vec3 donorAnchor = Vec3.atBottomCenterOf(swapDonorLeft ? layout.leftBayPos() : layout.rightBayPos());
        lockSubject(recipient, recipientAnchor);
        lockSubject(donor, donorAnchor);
        setAirlockDoors(sl, false);
        playWorldSound(sl, this.worldPosition, SoundEvents.IRON_DOOR_CLOSE, 1.0f, 0.72f);
        playWorldSound(sl, this.worldPosition, SoundEvents.PISTON_EXTEND, 0.9f, 0.68f);
        syncBlock();
        return true;
    }

    private void configureStageDurations() {
        double speed = Math.max(BioSpliceConfig.MIN_OVERALL_SPEED, BioSpliceConfig.get().overallSpeedMultiplier);
        int extraArmTicks = 0;
        int extraConduitTicks = 0;
        if (this.layoutState instanceof LayoutState.Valid(var layout)) {
            double maxArmDist = 0.0;
            BlockPos leftBay = layout.leftBayPos();
            for (BlockPos arm : layout.leftArms()) {
                maxArmDist = Math.max(maxArmDist, Math.hypot(arm.getX() - leftBay.getX(), arm.getZ() - leftBay.getZ()));
            }
            BlockPos rightBay = layout.rightBayPos();
            for (BlockPos arm : layout.rightArms()) {
                maxArmDist = Math.max(maxArmDist, Math.hypot(arm.getX() - rightBay.getX(), arm.getZ() - rightBay.getZ()));
            }
            if (maxArmDist > 3.0) {
                extraArmTicks = (int) Math.min(200, Math.round((maxArmDist - 3.0) * 6.0));
            }
            int pipeCount = layout.conduitBridge().size();
            if (pipeCount > 4) {
                extraConduitTicks = Math.min(240, (pipeCount - 4) * 3);
            }
        }
        int lockDur = Math.max(20, (int) Math.round((BASE_LOCK_TICKS + extraArmTicks) / speed));
        int dissDur = Math.max(25, (int) Math.round(BASE_DISSOLUTION_TICKS / speed));
        int transDur = Math.max(25, (int) Math.round((BASE_TRANSFER_TICKS + extraConduitTicks) / speed));
        int graftDur = Math.max(25, (int) Math.round(BASE_GRAFTING_TICKS / speed));
        int sum = lockDur + dissDur + transDur + graftDur;
        int maxAllowed = Math.max(96, BioSpliceConfig.get().safetyTimeoutTicks() + extraArmTicks + extraConduitTicks - 20);
        if (sum > maxAllowed) {
            double scale = maxAllowed / (double) sum;
            lockDur = Math.max(16, (int) Math.floor(lockDur * scale));
            dissDur = Math.max(20, (int) Math.floor(dissDur * scale));
            transDur = Math.max(20, (int) Math.floor(transDur * scale));
            graftDur = Math.max(20, maxAllowed - lockDur - dissDur - transDur);
        }
        this.lockEnd = lockDur;
        this.dissolutionEnd = lockDur + dissDur;
        this.transferEnd = this.dissolutionEnd + transDur;
        this.totalTicks = this.transferEnd + graftDur;
    }

    public java.util.Set<BlockPos> collectShellBlocks() {
        java.util.Set<BlockPos> result = new java.util.HashSet<>();
        if (!(this.level instanceof Level) || !(this.layoutState instanceof LayoutState.Valid(var layout))) {
            return result;
        }
        collectBayShell(result, layout.bayAMin(), layout.bayAMax());
        collectBayShell(result, layout.bayBMin(), layout.bayBMax());
        return result;
    }

    private void collectBayShell(java.util.Set<BlockPos> out, BlockPos min, BlockPos max) {
        for (int x = min.getX() - 1; x <= max.getX() + 1; x++) {
            for (int y = min.getY() - 1; y <= max.getY() + 1; y++) {
                for (int z = min.getZ() - 1; z <= max.getZ() + 1; z++) {
                    boolean inside = x >= min.getX() && x <= max.getX()
                            && y >= min.getY() && y <= max.getY()
                            && z >= min.getZ() && z <= max.getZ();
                    if (inside) {
                        continue;
                    }
                    BlockPos p = new BlockPos(x, y, z);
                    if (classifyBlock(p) != BioFusionStructureValidator.BlockKind.OTHER) {
                        out.add(p);
                    }
                }
            }
        }
    }

    private List<LivingEntity> findSubjectsInBay(ServerLevel sl, BlockPos min, BlockPos max) {
        AABB box = new AABB(
                min.getX(),
                min.getY(),
                min.getZ(),
                max.getX() + 1.0,
                max.getY() + 1.0,
                max.getZ() + 1.0
        );
        return sl.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive()
                && !e.isSpectator()
                && DnaEligibility.isBiologicalSubject(e)
                && !isBusyInOtherMachine(e));
    }

    private static boolean isBusyInOtherMachine(LivingEntity entity) {
        UUID id = entity.getUUID();
        boolean activeInMorph = entity instanceof ServerPlayer
                ? MorphManager.isSubjectActive(id)
                : MorphManager.isMobSubjectActive(id);
        return activeInMorph
                || isSubjectActive(id)
                || BioConveyorControllerBlockEntity.isSubjectActive(id);
    }

    private void lockSubject(LivingEntity entity, Vec3 pos) {
        entity.teleportTo(pos.x, pos.y + 0.05, pos.z);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.setNoGravity(true);
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            mob.getNavigation().stop();
        }
    }

    private void restoreSubject(LivingEntity entity, boolean wasNoAi, boolean wasNoGravity) {
        entity.setNoGravity(wasNoGravity);
        if (entity instanceof Mob mob) {
            mob.setNoAi(wasNoAi);
        }
    }

    public void serverTick() {
        if (!(this.level instanceof ServerLevel sl)) {
            return;
        }
        boolean skipLockedRescan = isAssemblyLocked()
                && isStructureValid()
                && this.layoutState instanceof LayoutState.Valid;
        if (!skipLockedRescan) {
            if (this.validationCooldown <= 0 || this.layoutState instanceof LayoutState.Unvalidated) {
                revalidateStructure();
                this.validationCooldown = this.stage.isActive() ? 20 : 40;
            } else {
                this.validationCooldown--;
            }
        }
        if (!this.stage.isActive()) {
            ACTIVE_CONTROLLERS.remove(this);
            return;
        }
        ACTIVE_CONTROLLERS.add(this);
        if (!isStructureValid() || !(this.layoutState instanceof LayoutState.Valid(var layout))) {
            abortActive(sl);
            return;
        }

        int safetyCap = Math.max(BioSpliceConfig.get().safetyTimeoutTicks(), this.totalTicks + 120);
        if (this.stageTicks >= safetyCap) {
            abortActive(sl);
            this.lastError = "Safety Timeout Reached";
            syncBlock();
            return;
        }

        ResolvedSubject recResolved = ResolvedSubject.lookup(sl, this.recipientRef);
        ResolvedSubject donResolved = ResolvedSubject.lookup(sl, this.donorRef);
        if (!(recResolved instanceof ResolvedSubject.Present(LivingEntity recipient))
                || (!this.donorResolved && donResolved instanceof ResolvedSubject.Missing)) {
            abortActive(sl);
            return;
        }

        this.stageTicks++;
        int t = this.stageTicks;
        BlockPos recipientBay = this.donorInLeftBay ? layout.rightBayPos() : layout.leftBayPos();
        BlockPos donorBay = this.donorInLeftBay ? layout.leftBayPos() : layout.rightBayPos();
        Vec3 recCenter = Vec3.atBottomCenterOf(recipientBay);
        Vec3 donCenter = Vec3.atBottomCenterOf(donorBay);
        int[] palette = getDonorPalette();
        double lift = t < transferEnd
                ? Math.min(0.22, (t / 40.0) * 0.22)
                : Math.max(0.0, 0.22 * (1.0 - (t - transferEnd) / (double) Math.max(1, totalTicks - transferEnd)));

        if (t < lockEnd) {
            this.stage = FusionStage.DUAL_LOCK;
            holdAt(recipient, recCenter.x, recCenter.y + lift * 0.5, recCenter.z);
            if (donResolved instanceof ResolvedSubject.Present(LivingEntity donor)) {
                holdAt(donor, donCenter.x, donCenter.y + lift * 0.5, donCenter.z);
            }
            if (t % 10 == 0) {
                applyStasisParalysis(recipient);
                if (donResolved instanceof ResolvedSubject.Present(LivingEntity donor)) applyStasisParalysis(donor);
            }
            if (t % 4 == 0) {
                double scanY = (t % 36) / 36.0 * 1.8;
                emitScanRing(sl, recCenter.x, recCenter.y + scanY, recCenter.z, 0x22D3EE);
                emitScanRing(sl, donCenter.x, donCenter.y + scanY, donCenter.z, 0x22D3EE);
            }
        } else if (t < dissolutionEnd) {
            if (this.stage != FusionStage.DONOR_DISSOLUTION) {
                this.stage = FusionStage.DONOR_DISSOLUTION;
                playWorldSound(sl, this.worldPosition, SoundEvents.BEACON_ACTIVATE, 0.9f, 1.2f);
            }
            holdAt(recipient, recCenter.x, recCenter.y + lift, recCenter.z);
            if (donResolved instanceof ResolvedSubject.Present(LivingEntity donor)) {
                holdAt(donor, donCenter.x, donCenter.y + lift, donCenter.z);
            }
            if (t % 2 == 0) {
                float dissFrac = (t - lockEnd) / (float) Math.max(1, dissolutionEnd - lockEnd);
                int pulseColor = TargetPaletteExtractor.colorAt(palette, t / 4) & 0xFFFFFF;
                emitUpwardDissolution(sl, donCenter, dissFrac, t, pulseColor);
            }
            if (t % 20 == 0) {
                playWorldSound(sl, donorBay, SoundEvents.WARDEN_HEARTBEAT, 0.75f, 1.08f);
            }
        } else if (t < transferEnd) {
            if (this.stage != FusionStage.CONDUIT_TRANSFER) {
                this.stage = FusionStage.CONDUIT_TRANSFER;
                if (donResolved instanceof ResolvedSubject.Present(LivingEntity donor)) resolveDonorAfterDissolution(sl, donor, donCenter);
                playWorldSound(sl, this.worldPosition, SoundEvents.BEACON_AMBIENT, 1.0f, 1.18f);
            }
            holdAt(recipient, recCenter.x, recCenter.y + lift, recCenter.z);
            if (t % 2 == 0 && BioSpliceConfig.get().enableLiquidPulses) {
                int pulseColor = TargetPaletteExtractor.colorAt(palette, (t - dissolutionEnd) / 6) & 0xFFFFFF;
                emitConduitParticles(sl, donCenter, recCenter, t - dissolutionEnd, pulseColor);
            }
            if (t % 16 == 0) {
                playWorldSound(sl, recipientBay, SoundEvents.WARDEN_HEARTBEAT, 0.85f, 1.35f);
            }
        } else if (t < totalTicks) {
            if (this.stage != FusionStage.LIVE_GRAFTING) {
                this.stage = FusionStage.LIVE_GRAFTING;
                this.graftStarted = true;
                playWorldSound(sl, recipientBay, SoundEvents.BEACON_POWER_SELECT, 1.0f, 1.32f);
                BioSpliceParticles.send(sl, ParticleTypes.END_ROD, recCenter.x, recCenter.y + lift + 1.0, recCenter.z, 26, 0.45, 0.8, 0.45, 0.10);
                emitShockwave(sl, recCenter.x, recCenter.y + 0.5, recCenter.z, this.recipientColor, this.donorColor);
            }
            float graftP = Math.min(1.0f, Math.max(0.02f, (t - transferEnd) / (float) Math.max(1, totalTicks - transferEnd)));
            if ((t - transferEnd) % 4 == 0 || t == transferEnd) {
                ChimeraAttachments.set(recipient, buildChimeraData(graftP));
            }
            if (t % 3 == 0) {
                int graftCol = TargetPaletteExtractor.colorAt(palette, t / 3) & 0xFFFFFF;
                emitGraftingRings(sl, recCenter, graftP, graftCol);
            }
            holdAt(recipient, recCenter.x, recCenter.y + lift, recCenter.z);
        } else {
            ChimeraAttachments.set(recipient, buildChimeraData(1.0f));
            restoreSubject(recipient, this.recipientWasNoAi, this.recipientWasNoGravity);
            if (donResolved instanceof ResolvedSubject.Present(LivingEntity donor) && this.donorIsPlayer) {
                restoreSubject(donor, this.donorWasNoAi, this.donorWasNoGravity);
            }
            setAirlockDoors(sl, true);
            playWorldSound(sl, this.worldPosition, SoundEvents.FIRE_EXTINGUISH, 0.85f, 1.15f);
            playWorldSound(sl, this.worldPosition, SoundEvents.LEVER_CLICK, 1.0f, 0.9f);
            BioSpliceParticles.send(sl, ParticleTypes.CLOUD, recCenter.x, recCenter.y + 0.7, recCenter.z, 20, 0.6, 0.5, 0.6, 0.04);
            BioSpliceParticles.send(sl, ParticleTypes.CLOUD, donCenter.x, donCenter.y + 0.7, donCenter.z, 16, 0.6, 0.5, 0.6, 0.04);
            clearSession();
            syncBlock();
            return;
        }

        if (t % 4 == 0 || t == lockEnd || t == dissolutionEnd || t == transferEnd) {
            syncBlock();
        }
    }

    private void resolveDonorAfterDissolution(ServerLevel sl, LivingEntity donor, Vec3 donCenter) {
        if (this.donorResolved) {
            return;
        }
        this.donorResolved = true;
        BioSpliceParticles.send(sl, new DustParticleOptions(this.donorColor, 1.5f), donCenter.x, donCenter.y + 1.0, donCenter.z, 32, 0.4, 0.8, 0.4, 0.06);
        BioSpliceParticles.send(sl, ParticleTypes.END_ROD, donCenter.x, donCenter.y + 1.5, donCenter.z, 14, 0.3, 0.6, 0.3, 0.05);
        if (donor instanceof ServerPlayer) {
            restoreSubject(donor, this.donorWasNoAi, this.donorWasNoGravity);
            return;
        }
        donor.discard();
        this.donorRef = SubjectRef.None.INSTANCE;
    }

    private ChimeraData buildChimeraData(float progress) {
        return ChimeraData.createFromDonor(
                this.pendingDonorMobId,
                this.pendingDonorName,
                this.pendingArchetype,
                this.donorColor,
                this.donorSecondaryColor,
                progress
        );
    }

    private void abortActive(ServerLevel sl) {
        if (this.recipientRef instanceof SubjectRef.Tracked(UUID recId) && sl.getEntity(recId) instanceof LivingEntity a) {
            restoreSubject(a, this.recipientWasNoAi, this.recipientWasNoGravity);
            if (this.graftStarted && this.stageTicks < totalTicks) {
                if (ChimeraAttachments.get(a) instanceof ChimeraAttachments.ChimeraLookup.Attached(ChimeraData cur)
                        && !cur.graftProgress().isComplete()) {
                    ChimeraAttachments.clear(a);
                }
            }
        }
        if (this.donorRef instanceof SubjectRef.Tracked(UUID donId) && sl.getEntity(donId) instanceof LivingEntity b) {
            restoreSubject(b, this.donorWasNoAi, this.donorWasNoGravity);
        }
        setAirlockDoors(sl, true);
        clearSession();
        syncBlock();
    }

    private void clearSession() {
        ACTIVE_CONTROLLERS.remove(this);
        this.stage = FusionStage.IDLE;
        this.stageTicks = 0;
        this.recipientRef = SubjectRef.None.INSTANCE;
        this.donorRef = SubjectRef.None.INSTANCE;
        this.donorIsPlayer = false;
        this.donorResolved = false;
        this.graftStarted = false;
    }

    private void setAirlockDoors(ServerLevel sl, boolean unlock) {
        if (!(this.layoutState instanceof LayoutState.Valid(var layout))) {
            return;
        }
        for (BlockPos doorPos : layout.airlockDoors()) {
            BlockState st = sl.getBlockState(doorPos);
            if (st.getBlock() instanceof AirlockDoorBlock) {
                BlockState next = unlock
                        ? st.setValue(AirlockDoorBlock.SEALED, false)
                        : st.setValue(AirlockDoorBlock.OPEN, false).setValue(AirlockDoorBlock.SEALED, true);
                sl.setBlock(doorPos, next, 3);
            }
        }
    }

    private static void applyStasisParalysis(LivingEntity entity) {
        if (!entity.isAlive()) {
            return;
        }
        entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, 6, false, false, false));
        entity.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 25, 4, false, false, false));
    }

    private static void holdAt(LivingEntity entity, double x, double y, double z) {
        entity.teleportTo(x, y, z);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0.0f;
    }

    private static int resolveEntityColor(LivingEntity entity) {
        if (entity instanceof Player player) {
            int hash = player.getUUID().hashCode();
            int r = 64 + Math.abs(hash & 0x7F);
            int g = 140 + Math.abs((hash >>> 8) & 0x5F);
            int b = 180 + Math.abs((hash >>> 16) & 0x4F);
            return ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        }
        Identifier id = EntityType.getKey(entity.getType());
        return MobCompatRegistry.resolveAccentColor(id, "", new CompoundTag()) & 0xFFFFFF;
    }

    private static int deriveSecondaryColor(int rgb) {
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        int nr = Math.min(255, (g + 48));
        int ng = Math.min(255, (b + 36));
        int nb = Math.min(255, (r + 24));
        return (nr << 16) | (ng << 8) | nb;
    }

    private static int deriveTertiaryColor(int rgb) {
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        int nr = Math.min(255, (b + 64));
        int ng = Math.min(255, (r + 32));
        int nb = Math.min(255, (g + 48));
        return (nr << 16) | (ng << 8) | nb;
    }

    public boolean isActive() {
        return this.stage.isActive();
    }

    private static void emitScanRing(ServerLevel sl, double cx, double y, double cz, int rgb) {
        DustParticleOptions dust = new DustParticleOptions(rgb, 0.9f);
        for (int i = 0; i < 8; i++) {
            double a = (i / 8.0) * Math.PI * 2.0;
            BioSpliceParticles.send(sl, dust, cx + Math.cos(a) * 0.65, y, cz + Math.sin(a) * 0.65, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private static void emitUpwardDissolution(ServerLevel sl, Vec3 center, float frac, int t, int col) {
        double angle = t * 0.38;
        double sweepY = 0.1 + frac * 2.3;
        double r = 0.48 * (1.0 - frac * 0.25);
        double rx = Math.cos(angle) * r;
        double rz = Math.sin(angle) * r;
        DustParticleOptions dust = new DustParticleOptions(col, 1.3f);
        BioSpliceParticles.send(sl, dust, center.x + rx, center.y + sweepY, center.z + rz, 2, 0.05, 0.12, 0.05, 0.02);
        BioSpliceParticles.send(sl, dust, center.x - rx, center.y + sweepY, center.z - rz, 2, 0.05, 0.12, 0.05, 0.02);
        BioSpliceParticles.send(sl, ParticleTypes.ENCHANT, center.x, center.y + sweepY, center.z, 2, 0.28, 0.25, 0.28, 0.06);
    }

    public static List<BlockPos> orderConduitBridge(List<BlockPos> bridge, BlockPos donorHelmet, BlockPos recipientHelmet) {
        if (bridge.isEmpty()) {
            return List.of();
        }
        Set<BlockPos> pipeSet = new HashSet<>(bridge);
        BlockPos start = bridge.getFirst();
        double bestStartDist = start.distSqr(donorHelmet);
        BlockPos goal = start;
        double bestGoalDist = start.distSqr(recipientHelmet);
        for (BlockPos p : pipeSet) {
            double ds = p.distSqr(donorHelmet);
            if (ds < bestStartDist) {
                bestStartDist = ds;
                start = p;
            }
            double dg = p.distSqr(recipientHelmet);
            if (dg < bestGoalDist) {
                bestGoalDist = dg;
                goal = p;
            }
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        queue.add(start);
        visited.add(start);
        boolean found = false;
        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            if (cur.equals(goal)) {
                found = true;
                break;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (pipeSet.contains(next) && visited.add(next)) {
                    parent.put(next, cur);
                    queue.add(next);
                }
            }
        }
        if (!found) {
            return List.copyOf(bridge);
        }
        List<BlockPos> path = new ArrayList<>();
        BlockPos step = goal;
        path.add(step);
        while (!step.equals(start)) {
            BlockPos prev = parent.get(step);
            if (!(prev instanceof Object)) {
                break;
            }
            step = prev;
            path.add(step);
        }
        Collections.reverse(path);
        return path;
    }

    private void emitConduitParticles(ServerLevel sl, Vec3 donCenter, Vec3 recCenter, int relTick, int col) {
        double p = (relTick % 24) / 24.0;
        DustParticleOptions dust = new DustParticleOptions(col, 1.35f);
        if (this.layoutState instanceof LayoutState.Valid(var layout) && !layout.conduitBridge().isEmpty()) {
            BlockPos donHelmet = this.donorInLeftBay ? layout.leftHelmetPos() : layout.rightHelmetPos();
            BlockPos recHelmet = this.donorInLeftBay ? layout.rightHelmetPos() : layout.leftHelmetPos();
            List<BlockPos> ordered = orderConduitBridge(layout.conduitBridge(), donHelmet, recHelmet);
            if (!ordered.isEmpty()) {
                double scaled = p * Math.max(1, ordered.size() - 1);
                int idx = Math.min(ordered.size() - 1, (int) Math.floor(scaled));
                int nextIdx = Math.min(ordered.size() - 1, idx + 1);
                double frac = scaled - idx;
                BlockPos a = ordered.get(idx);
                BlockPos b = ordered.get(nextIdx);
                double bx = a.getX() + 0.5 + (b.getX() - a.getX()) * frac;
                double by = a.getY() + 0.5 + (b.getY() - a.getY()) * frac;
                double bz = a.getZ() + 0.5 + (b.getZ() - a.getZ()) * frac;
                BioSpliceParticles.send(sl, dust, bx, by, bz, 3, 0.06, 0.06, 0.06, 0.01);
                BioSpliceParticles.send(sl, ParticleTypes.ELECTRIC_SPARK, recCenter.x, recCenter.y + 1.4, recCenter.z, 2, 0.25, 0.45, 0.25, 0.03);
                return;
            }
        }
        double bridgeY = resolveBridgeWorldY(donCenter.y);
        double bx = donCenter.x + (recCenter.x - donCenter.x) * p;
        double bz = donCenter.z + (recCenter.z - donCenter.z) * p;
        BioSpliceParticles.send(sl, dust, bx, bridgeY, bz, 3, 0.06, 0.06, 0.06, 0.01);
        BioSpliceParticles.send(sl, ParticleTypes.ELECTRIC_SPARK, recCenter.x, recCenter.y + 1.4, recCenter.z, 2, 0.25, 0.45, 0.25, 0.03);
    }

    private double resolveBridgeWorldY(double fallbackBaseY) {
        if (this.layoutState instanceof LayoutState.Valid(var layout) && !layout.conduitBridge().isEmpty()) {
            int sumY = 0;
            for (BlockPos p : layout.conduitBridge()) {
                sumY += p.getY();
            }
            return (sumY / (double) layout.conduitBridge().size()) + 0.5;
        }
        return fallbackBaseY + 4.5;
    }

    private static void emitGraftingRings(ServerLevel sl, Vec3 center, float graftP, int col) {
        DustParticleOptions dust = new DustParticleOptions(col, 1.2f);
        double y = center.y + 0.2 + graftP * 1.7;
        for (int i = 0; i < 6; i++) {
            double a = (i / 6.0) * Math.PI * 2.0 + graftP * 6.0;
            BioSpliceParticles.send(sl, dust, center.x + Math.cos(a) * 0.58, y, center.z + Math.sin(a) * 0.58, 1, 0.03, 0.03, 0.03, 0.01);
        }
    }

    private static void emitShockwave(ServerLevel sl, double cx, double y, double cz, int colA, int colB) {
        DustParticleOptions dA = new DustParticleOptions(colA, 1.4f);
        DustParticleOptions dB = new DustParticleOptions(colB, 1.4f);
        for (int i = 0; i < 20; i++) {
            double a = (i / 20.0) * Math.PI * 2.0;
            double r = 1.2;
            BioSpliceParticles.send(sl, i % 2 == 0 ? dA : dB, cx + Math.cos(a) * r, y, cz + Math.sin(a) * r, 2, 0.06, 0.06, 0.06, 0.02);
        }
    }

    private void playFailSound(ServerLevel sl) {
        playWorldSound(sl, this.worldPosition, SoundEvents.NOTE_BLOCK_BASS.value(), 0.75f, 0.45f);
    }

    private void syncBlock() {
        setChanged();
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private static String encodePositions(List<BlockPos> list) {
        if (list.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i).asLong());
        }
        return sb.toString();
    }

    private static List<BlockPos> decodePositions(String raw) {
        if (raw.isEmpty()) {
            return List.of();
        }
        String[] parts = raw.split(",");
        List<BlockPos> out = new ArrayList<>(parts.length);
        for (String p : parts) {
            if (p.isEmpty()) continue;
            try {
                out.add(BlockPos.of(Long.parseLong(p)));
            } catch (NumberFormatException ignored) {
            }
        }
        return List.copyOf(out);
    }

    @Override
    public void setRemoved() {
        ACTIVE_CONTROLLERS.remove(this);
        super.setRemoved();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel sl && this.stage.isActive()) {
            abortActive(sl);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("stage", this.stage.id());
        output.putInt("stage_ticks", this.stageTicks);
        output.putInt("lock_end", this.lockEnd);
        output.putInt("dissolution_end", this.dissolutionEnd);
        output.putInt("transfer_end", this.transferEnd);
        output.putInt("total_ticks", this.totalTicks);
        output.putInt("structure_code", this.structureCode);
        output.putInt("recipient_color", this.recipientColor);
        output.putInt("donor_color", this.donorColor);
        output.putInt("donor_secondary_color", this.donorSecondaryColor);
        output.putInt("donor_tertiary_color", this.donorTertiaryColor);
        output.putBoolean("donor_left", this.donorInLeftBay);
        output.putBoolean("donor_is_player", this.donorIsPlayer);
        output.putBoolean("recipient_was_no_ai", this.recipientWasNoAi);
        output.putBoolean("donor_was_no_ai", this.donorWasNoAi);
        output.putBoolean("recipient_was_no_gravity", this.recipientWasNoGravity);
        output.putBoolean("donor_was_no_gravity", this.donorWasNoGravity);
        output.putBoolean("donor_resolved", this.donorResolved);
        output.putBoolean("graft_started", this.graftStarted);
        output.putString("pending_donor_mob", this.pendingDonorMobId);
        output.putString("pending_donor_name", this.pendingDonorName);
        output.putString("pending_archetype", this.pendingArchetype.serializedName());
        output.putString("recipient_id", this.recipientRef.serialized());
        output.putString("donor_id", this.donorRef.serialized());
        output.putString("air_gaps", encodePositions(this.airGaps));
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        FusionStage prevStage = this.stage;
        int prevStructureCode = this.structureCode;
        this.stage = FusionStage.fromId(input.getIntOr("stage", FusionStage.IDLE.id()));
        this.stageTicks = input.getIntOr("stage_ticks", 0);
        this.lockEnd = Math.max(1, input.getIntOr("lock_end", BASE_LOCK_TICKS));
        this.dissolutionEnd = Math.max(this.lockEnd + 1, input.getIntOr("dissolution_end", BASE_LOCK_TICKS + BASE_DISSOLUTION_TICKS));
        this.transferEnd = Math.max(this.dissolutionEnd + 1, input.getIntOr("transfer_end", BASE_LOCK_TICKS + BASE_DISSOLUTION_TICKS + BASE_TRANSFER_TICKS));
        this.totalTicks = Math.max(this.transferEnd + 1, input.getIntOr("total_ticks", BASE_LOCK_TICKS + BASE_DISSOLUTION_TICKS + BASE_TRANSFER_TICKS + BASE_GRAFTING_TICKS));
        this.structureCode = input.getIntOr("structure_code", BioFusionStructureValidator.STRUCT_NO_FLOOR);
        this.recipientColor = input.getIntOr("recipient_color", 0x22D3EE);
        this.donorColor = input.getIntOr("donor_color", 0xF472B6);
        this.donorSecondaryColor = input.getIntOr("donor_secondary_color", 0x38BDF8);
        this.donorTertiaryColor = input.getIntOr("donor_tertiary_color", 0xA855F7);
        this.donorInLeftBay = input.getBooleanOr("donor_left", false);
        this.donorIsPlayer = input.getBooleanOr("donor_is_player", false);
        this.recipientWasNoAi = input.getBooleanOr("recipient_was_no_ai", false);
        this.donorWasNoAi = input.getBooleanOr("donor_was_no_ai", false);
        this.recipientWasNoGravity = input.getBooleanOr("recipient_was_no_gravity", false);
        this.donorWasNoGravity = input.getBooleanOr("donor_was_no_gravity", false);
        this.donorResolved = input.getBooleanOr("donor_resolved", false);
        this.graftStarted = input.getBooleanOr("graft_started", false);
        this.pendingDonorMobId = input.getStringOr("pending_donor_mob", "");
        this.pendingDonorName = input.getStringOr("pending_donor_name", "");
        this.pendingArchetype = ChimeraArchetype.fromSerializedName(input.getStringOr("pending_archetype", "quadruped"));
        String sa = input.getStringOr("recipient_id", "");
        String sb = input.getStringOr("donor_id", "");
        this.recipientRef = SubjectRef.parse(sa);
        this.donorRef = SubjectRef.parse(sb);
        this.airGaps = decodePositions(input.getStringOr("air_gaps", ""));
        if (this.level instanceof Level && this.level.isClientSide()
                && (prevStructureCode != this.structureCode || (prevStage != this.stage && this.stage.id() <= FusionStage.DUAL_LOCK.id()))) {
            this.layoutState = LayoutState.Unvalidated.INSTANCE;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putInt("stage", this.stage.id());
        tag.putInt("stage_ticks", this.stageTicks);
        tag.putInt("lock_end", this.lockEnd);
        tag.putInt("dissolution_end", this.dissolutionEnd);
        tag.putInt("transfer_end", this.transferEnd);
        tag.putInt("total_ticks", this.totalTicks);
        tag.putInt("structure_code", this.structureCode);
        tag.putInt("recipient_color", this.recipientColor);
        tag.putInt("donor_color", this.donorColor);
        tag.putInt("donor_secondary_color", this.donorSecondaryColor);
        tag.putInt("donor_tertiary_color", this.donorTertiaryColor);
        tag.putBoolean("donor_left", this.donorInLeftBay);
        tag.putString("air_gaps", encodePositions(this.airGaps));
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AssemblyKind assemblyKind() {
        return AssemblyKind.BIO_FUSION;
    }

    @Override
    public BlockPos structureControllerPos() {
        return this.worldPosition;
    }

    @Override
    public void onAssemblyUnlocked(ServerLevel level) {
        this.validationCooldown = 0;
    }

    @Override
    public UnlockCheck checkCanUnlock(ServerLevel level) {
        if (this.isActive()) {
            return new UnlockCheck.Blocked("Cannot unlock Bio-Fusion Chamber while fusion is active");
        }
        return new UnlockCheck.Allowed();
    }

    @Override
    public void onLockValidationFailed(ServerLevel level, net.minecraft.server.level.ServerPlayer player, LockValidation.Invalid invalid) {
        this.emitAirGapParticles(level);
    }

    @Override
    public LockValidation validateForLock(ServerLevel level) {
        this.revalidateStructure();
        if (!this.isStructureValid()) {
            return new LockValidation.Invalid(this.getStatusSummary());
        }
        BioFusionStructureValidator.LayoutMatch layout = this.getOrComputeLayout();
        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> shell = new HashSet<>();
        exclusive.add(this.worldPosition.immutable());
        exclusive.addAll(layout.airlockDoors());
        exclusive.addAll(layout.leftArms());
        exclusive.addAll(layout.rightArms());
        exclusive.addAll(layout.conduitBridge());
        if (layout.leftHelmetPos() instanceof BlockPos) {
            exclusive.add(layout.leftHelmetPos().immutable());
        }
        if (layout.rightHelmetPos() instanceof BlockPos) {
            exclusive.add(layout.rightHelmetPos().immutable());
        }
        for (BlockPos member : this.collectShellBlocks()) {
            net.minecraft.world.level.block.Block b = level.getBlockState(member).getBlock();
            if (AssemblyLockManager.isSharedShellBlock(b)) {
                shell.add(member.immutable());
            } else {
                exclusive.add(member.immutable());
            }
        }
        return new LockValidation.Ready(exclusive, shell);
    }

    private static void playWorldSound(ServerLevel sl, BlockPos pos, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        WorldAudio.play(sl, pos, sound, SoundSource.BLOCKS, volume, pitch);
    }
}
