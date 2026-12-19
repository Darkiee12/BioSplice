package dev.biosplice.block;

import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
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
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class BioFusionControllerBlockEntity extends BlockEntity {
    public static final int STAGE_IDLE = 0;
    public static final int STAGE_DUAL_LOCK = 1;
    public static final int STAGE_DONOR_EXTRACTION = 2;
    public static final int STAGE_CONDUIT_TRANSFER = 3;
    public static final int STAGE_SYNTHESIS_FLASH = 4;
    public static final int STAGE_DECOMPRESSION = 5;

    public static final int TOTAL_TICKS = 500;
    public static final int LOCK_END = 80;
    public static final int EXTRACTION_END = 220;
    public static final int TRANSFER_END = 340;
    public static final int SYNTHESIS_END = 440;

    private int stage = STAGE_IDLE;
    private int stageTicks = 0;
    private int structureCode = BioFusionStructureValidator.STRUCT_NO_FLOOR;
    private int validationCooldown = 0;
    private String lastError = "";
    private BioFusionStructureValidator.LayoutMatch layout;

    private UUID recipientId;
    private UUID donorId;
    private boolean donorInLeftBay = false;
    private boolean recipientWasNoAi;
    private boolean donorWasNoAi;
    private boolean recipientWasNoGravity;
    private boolean donorWasNoGravity;
    private int recipientColor = 0x22D3EE;
    private int donorColor = 0xF472B6;
    private boolean synthesisApplied = false;

    public BioFusionControllerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BE, pos, state);
    }

    public boolean isStructureValid() {
        return this.structureCode == BioFusionStructureValidator.STRUCT_VALID;
    }

    public int getStage() {
        return stage;
    }

    public int getStageTicks() {
        return stageTicks;
    }

    public boolean isDonorInLeftBay() {
        return donorInLeftBay;
    }

    public float getProgressRatio() {
        if (stage == STAGE_IDLE) {
            return 0.0f;
        }
        return Math.min(1.0f, stageTicks / (float) TOTAL_TICKS);
    }

    public int getRecipientColor() {
        return recipientColor;
    }

    public int getDonorColor() {
        return donorColor;
    }

    public BioFusionStructureValidator.LayoutMatch getOrComputeLayout() {
        if (this.layout != null) {
            return this.layout;
        }
        return BioFusionStructureValidator.computeGeometry(this.worldPosition, getFrontDirection());
    }

    public Direction getFrontDirection() {
        if (layout != null) {
            return layout.front();
        }
        return getBlockState().hasProperty(BioFusionControllerBlock.FACING)
                ? getBlockState().getValue(BioFusionControllerBlock.FACING)
                : Direction.NORTH;
    }

    public String getStatusSummary() {
        if (!isStructureValid()) {
            return "Bio-Fusion: " + BioFusionStructureValidator.diagnosticMessage(this.structureCode);
        }
        if (stage == STAGE_IDLE) {
            return lastError.isEmpty()
                    ? "Bio-Fusion: Ready (1 subject in Bay A + 1 in Bay B)"
                    : "Bio-Fusion: " + lastError;
        }
        String phaseName = switch (stage) {
            case STAGE_DUAL_LOCK -> "Dual Stasis Lock";
            case STAGE_DONOR_EXTRACTION -> "Donor Extraction";
            case STAGE_CONDUIT_TRANSFER -> "Conduit Transfer";
            case STAGE_SYNTHESIS_FLASH -> "Synthesis Transform";
            case STAGE_DECOMPRESSION -> "Decompression";
            default -> "Processing";
        };
        int pct = Math.min(100, Math.round(getProgressRatio() * 100.0f));
        return "Bio-Fusion: " + phaseName + " (" + pct + "%)";
    }

    public void revalidateStructure() {
        if (this.level == null) {
            return;
        }
        Direction front = getBlockState().hasProperty(BioFusionControllerBlock.FACING)
                ? getBlockState().getValue(BioFusionControllerBlock.FACING)
                : Direction.NORTH;
        BioFusionStructureValidator.LayoutMatch match = BioFusionStructureValidator.validate(
                this.worldPosition,
                front,
                this::classifyBlock
        );
        boolean changed = match.code() != this.structureCode;
        this.layout = match;
        this.structureCode = match.code();
        if (changed) {
            syncBlock();
        }
    }

    private BioFusionStructureValidator.BlockKind classifyBlock(BlockPos pos) {
        if (this.level == null) {
            return BioFusionStructureValidator.BlockKind.OTHER;
        }
        BlockState st = this.level.getBlockState(pos);
        if (st.is(BioSpliceRegistries.LAB_CASING_BLOCK)
                || st.is(BioSpliceRegistries.CONTAINMENT_GLASS_BLOCK)
                || st.is(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK)
                || st.is(BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK)) {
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
        if (!(this.level instanceof ServerLevel sl)) {
            return false;
        }
        revalidateStructure();
        if (!isStructureValid() || this.layout == null) {
            playFailSound(sl);
            return false;
        }
        if (this.stage != STAGE_IDLE) {
            if (this.stage == STAGE_DUAL_LOCK) {
                abortActive(sl);
                this.lastError = "Aborted";
                syncBlock();
                return true;
            }
            return false;
        }

        List<LivingEntity> leftList = findSubjectsInBay(sl, layout.leftBayPos());
        List<LivingEntity> rightList = findSubjectsInBay(sl, layout.rightBayPos());
        if (leftList.size() > 1 || rightList.size() > 1) {
            this.lastError = "Multiple Subjects in Bay (1 per bay required)";
            playFailSound(sl);
            syncBlock();
            return false;
        }
        if (leftList.isEmpty() || rightList.isEmpty()) {
            this.lastError = "Need 1 Subject in Bay A (Left) & 1 in Bay B (Right)";
            playFailSound(sl);
            syncBlock();
            return false;
        }

        LivingEntity leftSub = leftList.get(0);
        LivingEntity rightSub = rightList.get(0);
        if (leftSub.getUUID().equals(rightSub.getUUID())) {
            this.lastError = "Need 2 Distinct Subjects";
            playFailSound(sl);
            syncBlock();
            return false;
        }
        if (leftSub instanceof ServerPlayer && rightSub instanceof ServerPlayer) {
            this.lastError = "Cannot Fuse Two Players";
            playFailSound(sl);
            syncBlock();
            return false;
        }

        LivingEntity recipient;
        LivingEntity donor;
        if (rightSub instanceof ServerPlayer) {
            recipient = rightSub;
            donor = leftSub;
            this.donorInLeftBay = true;
        } else {
            recipient = leftSub;
            donor = rightSub;
            this.donorInLeftBay = false;
        }

        this.recipientId = recipient.getUUID();
        this.donorId = donor.getUUID();
        this.recipientWasNoAi = recipient instanceof Mob m && m.isNoAi();
        this.donorWasNoAi = donor instanceof Mob m && m.isNoAi();
        this.recipientWasNoGravity = recipient.isNoGravity();
        this.donorWasNoGravity = donor.isNoGravity();
        this.recipientColor = resolveEntityColor(recipient);
        this.donorColor = resolveEntityColor(donor);
        this.stage = STAGE_DUAL_LOCK;
        this.stageTicks = 0;
        this.synthesisApplied = false;
        this.lastError = "";

        Vec3 recipientAnchor = Vec3.atBottomCenterOf(this.donorInLeftBay ? layout.rightBayPos() : layout.leftBayPos());
        Vec3 donorAnchor = Vec3.atBottomCenterOf(this.donorInLeftBay ? layout.leftBayPos() : layout.rightBayPos());
        lockSubject(recipient, recipientAnchor);
        lockSubject(donor, donorAnchor);
        setAirlockDoors(sl, false);
        sl.playSound(null, this.worldPosition, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.72f);
        sl.playSound(null, this.worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.9f, 0.68f);
        syncBlock();
        return true;
    }

    private List<LivingEntity> findSubjectsInBay(ServerLevel sl, BlockPos bayPos) {
        AABB box = new AABB(
                bayPos.getX() - 1.0,
                bayPos.getY(),
                bayPos.getZ() - 1.0,
                bayPos.getX() + 2.0,
                bayPos.getY() + 3.0,
                bayPos.getZ() + 2.0
        );
        return sl.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator());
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
        resetPehkui(entity);
    }

    public void serverTick() {
        if (!(this.level instanceof ServerLevel sl)) {
            return;
        }
        if (this.validationCooldown <= 0 || this.layout == null) {
            revalidateStructure();
            this.validationCooldown = 20;
        } else {
            this.validationCooldown--;
        }
        if (this.stage == STAGE_IDLE) {
            return;
        }
        if (!isStructureValid() || this.layout == null) {
            abortActive(sl);
            return;
        }

        Entity rawRec = this.recipientId != null ? sl.getEntity(this.recipientId) : null;
        Entity rawDon = this.donorId != null ? sl.getEntity(this.donorId) : null;
        LivingEntity recipient = rawRec instanceof LivingEntity la && la.isAlive() ? la : null;
        LivingEntity donor = rawDon instanceof LivingEntity lb && lb.isAlive() ? lb : null;

        if (recipient == null || (!this.synthesisApplied && donor == null)) {
            abortActive(sl);
            return;
        }

        this.stageTicks++;
        int t = this.stageTicks;
        BlockPos recipientBay = this.donorInLeftBay ? layout.rightBayPos() : layout.leftBayPos();
        BlockPos donorBay = this.donorInLeftBay ? layout.leftBayPos() : layout.rightBayPos();
        Vec3 recCenter = Vec3.atBottomCenterOf(recipientBay);
        Vec3 donCenter = Vec3.atBottomCenterOf(donorBay);
        double lift = t < SYNTHESIS_END
                ? Math.min(0.22, (t / 40.0) * 0.22)
                : Math.max(0.0, 0.22 * (1.0 - (t - SYNTHESIS_END) / 30.0));

        if (t < LOCK_END) {
            this.stage = STAGE_DUAL_LOCK;
            holdAt(recipient, recCenter.x, recCenter.y + lift * 0.5, recCenter.z);
            holdAt(donor, donCenter.x, donCenter.y + lift * 0.5, donCenter.z);
            if (t % 4 == 0) {
                double scanY = (t % 36) / 36.0 * 1.8;
                emitScanRing(sl, recCenter.x, recCenter.y + scanY, recCenter.z, 0x22D3EE);
                emitScanRing(sl, donCenter.x, donCenter.y + scanY, donCenter.z, 0x22D3EE);
            }
        } else if (t < EXTRACTION_END) {
            if (this.stage != STAGE_DONOR_EXTRACTION) {
                this.stage = STAGE_DONOR_EXTRACTION;
                sl.playSound(null, this.worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.9f, 1.2f);
                if (donor != null) {
                    applyPehkuiScale(donor, 0.25f, EXTRACTION_END - LOCK_END);
                }
            }
            holdAt(recipient, recCenter.x, recCenter.y + lift, recCenter.z);
            holdAt(donor, donCenter.x, donCenter.y + lift, donCenter.z);
            if (t % 2 == 0) {
                emitExtractionHelix(sl, donCenter, t, this.donorColor);
            }
            if (t % 20 == 0) {
                sl.playSound(null, donorBay, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.75f, 1.05f);
            }
        } else if (t < TRANSFER_END) {
            if (this.stage != STAGE_CONDUIT_TRANSFER) {
                this.stage = STAGE_CONDUIT_TRANSFER;
                sl.playSound(null, this.worldPosition, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.0f, 1.15f);
                if (donor != null) {
                    applyPehkuiScale(donor, 0.08f, TRANSFER_END - EXTRACTION_END);
                    float targetScale = Math.max(0.45f, Math.min(2.0f, donor.getBbHeight() / Math.max(0.25f, recipient.getBbHeight())));
                    applyPehkuiScale(recipient, targetScale, TRANSFER_END - EXTRACTION_END);
                }
            }
            holdAt(recipient, recCenter.x, recCenter.y + lift, recCenter.z);
            holdAt(donor, donCenter.x, donCenter.y + lift, donCenter.z);
            if (t % 2 == 0) {
                emitConduitParticles(sl, donCenter, recCenter, t, this.donorColor);
            }
            if (t % 16 == 0) {
                sl.playSound(null, recipientBay, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.85f, 1.35f);
            }
        } else if (t < SYNTHESIS_END) {
            if (this.stage != STAGE_SYNTHESIS_FLASH) {
                this.stage = STAGE_SYNTHESIS_FLASH;
                LivingEntity result = performSynthesis(sl, recipient, donor, recCenter, lift);
                if (result != null) {
                    this.recipientId = result.getUUID();
                    recipient = result;
                }
                this.synthesisApplied = true;
                sl.playSound(null, recipientBay, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0f, 1.35f);
                sl.playSound(null, recipientBay, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.65f, 1.3f);
                sl.sendParticles(ParticleTypes.END_ROD, recCenter.x, recCenter.y + lift + 1.0, recCenter.z, 32, 0.45, 0.8, 0.45, 0.12);
                emitShockwave(sl, recCenter.x, recCenter.y + 0.5, recCenter.z, this.recipientColor, this.donorColor);
            }
            holdAt(recipient, recCenter.x, recCenter.y + lift, recCenter.z);
        } else if (t < TOTAL_TICKS) {
            if (this.stage != STAGE_DECOMPRESSION) {
                this.stage = STAGE_DECOMPRESSION;
                sl.playSound(null, this.worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.9f, 1.1f);
                sl.sendParticles(ParticleTypes.CLOUD, recCenter.x, recCenter.y + 0.7, recCenter.z, 24, 0.7, 0.6, 0.7, 0.05);
                sl.sendParticles(ParticleTypes.CLOUD, donCenter.x, donCenter.y + 0.7, donCenter.z, 20, 0.7, 0.6, 0.7, 0.05);
            }
            holdAt(recipient, recCenter.x, recCenter.y + lift, recCenter.z);
        } else {
            restoreSubject(recipient, this.recipientWasNoAi, this.recipientWasNoGravity);
            setAirlockDoors(sl, true);
            sl.playSound(null, this.worldPosition, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.85f);
            clearSession();
            syncBlock();
            return;
        }

        if (t % 4 == 0 || t == LOCK_END || t == EXTRACTION_END || t == TRANSFER_END || t == SYNTHESIS_END) {
            syncBlock();
        }
    }

    private LivingEntity performSynthesis(ServerLevel sl, LivingEntity recipient, LivingEntity donor, Vec3 recCenter, double lift) {
        if (donor == null) {
            return recipient;
        }
        Identifier donorTypeId = EntityType.getKey(donor.getType());
        boolean donorBaby = donor instanceof AgeableMob ageable && ageable.isBaby();
        String variant = MobCompatRegistry.extractVariant(donor);
        CompoundTag extra = MobCompatRegistry.extractExtraData(donor);

        sl.sendParticles(new DustParticleOptions(this.donorColor, 1.5f), donor.getX(), donor.getY() + 0.8, donor.getZ(), 28, 0.4, 0.5, 0.4, 0.05);
        donor.discard();
        this.donorId = null;

        if (recipient instanceof ServerPlayer player) {
            String stageTag = donorBaby ? DnaVialComponent.STAGE_BABY : DnaVialComponent.STAGE_ADULT;
            DnaVialComponent targetDna = new DnaVialComponent(donorTypeId, 100.0, 100, variant, stageTag, 0L, "", extra);
            MorphManager.applyFusionTransformation(sl, player, targetDna);
            return player;
        }

        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(donorTypeId);
        if (typeOpt.isPresent()) {
            Entity created = typeOpt.get().create(sl, EntitySpawnReason.CONVERSION);
            if (created instanceof LivingEntity living) {
                living.setPos(recCenter.x, recCenter.y + lift, recCenter.z);
                if (recipient.hasCustomName()) {
                    living.setCustomName(recipient.getCustomName());
                    living.setCustomNameVisible(recipient.isCustomNameVisible());
                }
                if (donorBaby && living instanceof AgeableMob ageable) {
                    ageable.setBaby(true);
                }
                MobCompatRegistry.applyToEntity(sl, living, variant, extra);
                living.setNoGravity(true);
                if (living instanceof Mob mob) {
                    mob.setPersistenceRequired();
                    mob.setNoAi(true);
                }
                recipient.discard();
                sl.addFreshEntity(living);
                return living;
            }
        }
        resetPehkui(recipient);
        return recipient;
    }

    private void abortActive(ServerLevel sl) {
        if (this.recipientId != null && sl.getEntity(this.recipientId) instanceof LivingEntity a) {
            restoreSubject(a, this.recipientWasNoAi, this.recipientWasNoGravity);
        }
        if (this.donorId != null && sl.getEntity(this.donorId) instanceof LivingEntity b) {
            restoreSubject(b, this.donorWasNoAi, this.donorWasNoGravity);
        }
        setAirlockDoors(sl, true);
        clearSession();
        syncBlock();
    }

    private void clearSession() {
        this.stage = STAGE_IDLE;
        this.stageTicks = 0;
        this.recipientId = null;
        this.donorId = null;
        this.synthesisApplied = false;
    }

    private void setAirlockDoors(ServerLevel sl, boolean open) {
        if (this.layout == null) {
            return;
        }
        for (BlockPos doorPos : this.layout.airlockDoors()) {
            BlockState st = sl.getBlockState(doorPos);
            if (st.getBlock() instanceof AirlockDoorBlock) {
                sl.setBlock(doorPos, st.setValue(AirlockDoorBlock.OPEN, open).setValue(AirlockDoorBlock.SEALED, !open), 3);
            }
        }
    }

    private static void holdAt(LivingEntity entity, double x, double y, double z) {
        if (entity == null) {
            return;
        }
        entity.teleportTo(x, y, z);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.fallDistance = 0.0f;
    }

    private static int resolveEntityColor(LivingEntity entity) {
        if (entity instanceof Player) {
            return 0x22D3EE;
        }
        Identifier id = EntityType.getKey(entity.getType());
        return MobCompatRegistry.resolveAccentColor(id, "", new CompoundTag()) & 0xFFFFFF;
    }

    public boolean isActive() {
        return this.stage != STAGE_IDLE;
    }

    private static void emitScanRing(ServerLevel sl, double cx, double y, double cz, int rgb) {
        DustParticleOptions dust = new DustParticleOptions(rgb, 0.9f);
        for (int i = 0; i < 8; i++) {
            double a = (i / 8.0) * Math.PI * 2.0;
            sl.sendParticles(dust, cx + Math.cos(a) * 0.65, y, cz + Math.sin(a) * 0.65, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private static void emitExtractionHelix(ServerLevel sl, Vec3 center, int t, int col) {
        double angle = t * 0.35;
        double ry = (t % 36) / 16.0;
        double rx = Math.cos(angle) * 0.42;
        double rz = Math.sin(angle) * 0.42;
        DustParticleOptions dust = new DustParticleOptions(col, 1.25f);
        sl.sendParticles(dust, center.x + rx, center.y + ry, center.z + rz, 2, 0.04, 0.04, 0.04, 0.01);
        sl.sendParticles(dust, center.x - rx, center.y + ry, center.z - rz, 2, 0.04, 0.04, 0.04, 0.01);
    }

    private static void emitConduitParticles(ServerLevel sl, Vec3 donCenter, Vec3 recCenter, int t, int col) {
        double p = ((t - EXTRACTION_END) % 24) / 24.0;
        double bridgeY = donCenter.y + 4.5;
        double bx = donCenter.x + (recCenter.x - donCenter.x) * p;
        double bz = donCenter.z + (recCenter.z - donCenter.z) * p;
        DustParticleOptions dust = new DustParticleOptions(col, 1.35f);
        sl.sendParticles(dust, bx, bridgeY, bz, 3, 0.06, 0.06, 0.06, 0.01);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, recCenter.x, recCenter.y + 1.4, recCenter.z, 3, 0.25, 0.45, 0.25, 0.03);
    }

    private static void emitShockwave(ServerLevel sl, double cx, double y, double cz, int colA, int colB) {
        DustParticleOptions dA = new DustParticleOptions(colA, 1.4f);
        DustParticleOptions dB = new DustParticleOptions(colB, 1.4f);
        for (int i = 0; i < 20; i++) {
            double a = (i / 20.0) * Math.PI * 2.0;
            double r = 1.2;
            sl.sendParticles(i % 2 == 0 ? dA : dB, cx + Math.cos(a) * r, y, cz + Math.sin(a) * r, 2, 0.06, 0.06, 0.06, 0.02);
        }
    }

    private static void applyPehkuiScale(Entity entity, float scale, int tickDelay) {
        for (ScaleType type : new ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            ScaleData data = type.getScaleData(entity);
            data.setScaleTickDelay(Math.max(1, tickDelay));
            data.setTargetScale(scale);
        }
    }

    private static void resetPehkui(Entity entity) {
        for (ScaleType type : new ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            type.getScaleData(entity).resetScale(true);
        }
    }

    private void playFailSound(ServerLevel sl) {
        sl.playSound(null, this.worldPosition, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.75f, 0.45f);
    }

    private void syncBlock() {
        setChanged();
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel sl && this.stage != STAGE_IDLE) {
            abortActive(sl);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("stage", this.stage);
        output.putInt("stage_ticks", this.stageTicks);
        output.putInt("structure_code", this.structureCode);
        output.putInt("recipient_color", this.recipientColor);
        output.putInt("donor_color", this.donorColor);
        output.putBoolean("donor_left", this.donorInLeftBay);
        output.putBoolean("synthesis_applied", this.synthesisApplied);
        output.putString("recipient_id", this.recipientId != null ? this.recipientId.toString() : "");
        output.putString("donor_id", this.donorId != null ? this.donorId.toString() : "");
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.stage = input.getIntOr("stage", STAGE_IDLE);
        this.stageTicks = input.getIntOr("stage_ticks", 0);
        this.structureCode = input.getIntOr("structure_code", BioFusionStructureValidator.STRUCT_NO_FLOOR);
        this.recipientColor = input.getIntOr("recipient_color", 0x22D3EE);
        this.donorColor = input.getIntOr("donor_color", 0xF472B6);
        this.donorInLeftBay = input.getBooleanOr("donor_left", false);
        this.synthesisApplied = input.getBooleanOr("synthesis_applied", false);
        String sa = input.getStringOr("recipient_id", "");
        String sb = input.getStringOr("donor_id", "");
        this.recipientId = sa.isEmpty() ? null : UUID.fromString(sa);
        this.donorId = sb.isEmpty() ? null : UUID.fromString(sb);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putInt("stage", this.stage);
        tag.putInt("stage_ticks", this.stageTicks);
        tag.putInt("structure_code", this.structureCode);
        tag.putInt("recipient_color", this.recipientColor);
        tag.putInt("donor_color", this.donorColor);
        tag.putBoolean("donor_left", this.donorInLeftBay);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
