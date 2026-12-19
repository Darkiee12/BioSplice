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
    public static final int STAGE_HELIX_EXTRACTION = 2;
    public static final int STAGE_CONVERGENCE_PULL = 3;
    public static final int STAGE_SYNTHESIS_FLASH = 4;
    public static final int STAGE_DECOMPRESSION = 5;

    public static final int TOTAL_TICKS = 960;
    public static final int LOCK_END = 144;
    public static final int HELIX_END = 384;
    public static final int PULL_STAGE_A_END = 504;
    public static final int CONVERGENCE_END = 624;
    public static final int SYNTHESIS_END = 792;

    private int stage = STAGE_IDLE;
    private int stageTicks = 0;
    private int structureCode = BioFusionStructureValidator.STRUCT_NO_FLOOR;
    private int validationCooldown = 0;
    private String lastError = "";
    private BioFusionStructureValidator.LayoutMatch layout;

    private UUID subjectAId;
    private UUID subjectBId;
    private boolean subjectAWasNoAi;
    private boolean subjectBWasNoAi;
    private boolean subjectAWasNoGravity;
    private boolean subjectBWasNoGravity;
    private int colorA = 0x22D3EE;
    private int colorB = 0xF472B6;
    private boolean synthesisApplied = false;

    public BioFusionControllerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BE, pos, state);
    }

    public boolean isStructureValid() {
        return structureCode == BioFusionStructureValidator.STRUCT_VALID && layout != null;
    }

    public int getStage() {
        return stage;
    }

    public int getStageTicks() {
        return stageTicks;
    }

    public float getProgressRatio() {
        if (stage == STAGE_IDLE) {
            return 0.0f;
        }
        return Math.min(1.0f, stageTicks / (float) TOTAL_TICKS);
    }

    public int getColorA() {
        return colorA;
    }

    public int getColorB() {
        return colorB;
    }

    public BlockPos getCoreFloorPos() {
        return layout != null ? layout.coreFloorPos() : null;
    }

    public BlockPos getLeftBayPos() {
        return layout != null ? layout.leftBayPos() : null;
    }

    public BlockPos getRightBayPos() {
        return layout != null ? layout.rightBayPos() : null;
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
            return switch (structureCode) {
                case BioFusionStructureValidator.STRUCT_NO_FLOOR -> "Bio-Fusion: Need 9x5 Casing/Glass Floor";
                case BioFusionStructureValidator.STRUCT_NO_WALLS -> "Bio-Fusion: Need Sealed 9x5x5 Twin-Bay Walls (3x3x3 per Bay)";
                case BioFusionStructureValidator.STRUCT_NO_AIRLOCK -> "Bio-Fusion: Need Front Airlock Door";
                case BioFusionStructureValidator.STRUCT_NO_ROOF -> "Bio-Fusion: Need Complete 9x5 Roof (Y+4)";
                case BioFusionStructureValidator.STRUCT_NO_CONDUIT_ARCH -> "Bio-Fusion: Need 5x Overhead Bio-Pipe Conduit Arch (Y+5)";
                default -> "Bio-Fusion: Incomplete Structure";
            };
        }
        if (stage == STAGE_IDLE) {
            return lastError.isEmpty()
                    ? "Bio-Fusion: Ready (1 subject in Left Bay + 1 in Right Bay)"
                    : "Bio-Fusion: " + lastError;
        }
        String phaseName = switch (stage) {
            case STAGE_DUAL_LOCK -> "Dual Lock";
            case STAGE_HELIX_EXTRACTION -> "Helix Extraction";
            case STAGE_CONVERGENCE_PULL -> stageTicks < PULL_STAGE_A_END ? "Gravity Pull" : "Binary Orbit";
            case STAGE_SYNTHESIS_FLASH -> "Synthesis Flash";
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
        return BioFusionStructureValidator.BlockKind.OTHER;
    }

    public boolean tryStartFusion(Player operator) {
        if (!(this.level instanceof ServerLevel sl)) {
            return false;
        }
        revalidateStructure();
        if (!isStructureValid()) {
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
            this.lastError = "Need 1 Subject in Left Bay & 1 in Right Bay";
            playFailSound(sl);
            syncBlock();
            return false;
        }

        LivingEntity a = leftList.get(0);
        LivingEntity b = rightList.get(0);
        if (a.getUUID().equals(b.getUUID())) {
            this.lastError = "Need 2 Distinct Subjects";
            playFailSound(sl);
            syncBlock();
            return false;
        }
        if (a instanceof ServerPlayer && b instanceof ServerPlayer) {
            this.lastError = "Cannot Fuse Two Players";
            playFailSound(sl);
            syncBlock();
            return false;
        }

        if (b instanceof ServerPlayer && !(a instanceof ServerPlayer)) {
            LivingEntity tmp = a;
            a = b;
            b = tmp;
        }

        this.subjectAId = a.getUUID();
        this.subjectBId = b.getUUID();
        this.subjectAWasNoAi = a instanceof Mob m && m.isNoAi();
        this.subjectBWasNoAi = b instanceof Mob m && m.isNoAi();
        this.subjectAWasNoGravity = a.isNoGravity();
        this.subjectBWasNoGravity = b.isNoGravity();
        this.colorA = resolveEntityColor(a);
        this.colorB = resolveEntityColor(b);
        this.stage = STAGE_DUAL_LOCK;
        this.stageTicks = 0;
        this.synthesisApplied = false;
        this.lastError = "";

        lockSubject(a, Vec3.atBottomCenterOf(layout.leftBayPos()));
        lockSubject(b, Vec3.atBottomCenterOf(layout.rightBayPos()));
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
        if (!isStructureValid()) {
            abortActive(sl);
            return;
        }

        Entity rawA = this.subjectAId != null ? sl.getEntity(this.subjectAId) : null;
        Entity rawB = this.subjectBId != null ? sl.getEntity(this.subjectBId) : null;
        LivingEntity subA = rawA instanceof LivingEntity la && la.isAlive() ? la : null;
        LivingEntity subB = rawB instanceof LivingEntity lb && lb.isAlive() ? lb : null;

        if (subA == null || (!this.synthesisApplied && subB == null)) {
            abortActive(sl);
            return;
        }

        this.stageTicks++;
        int t = this.stageTicks;
        Vec3 leftCenter = Vec3.atBottomCenterOf(layout.leftBayPos());
        Vec3 rightCenter = Vec3.atBottomCenterOf(layout.rightBayPos());
        Vec3 coreCenter = Vec3.atBottomCenterOf(layout.coreFloorPos().above(1));
        double lift = t < SYNTHESIS_END
                ? Math.min(0.55, (t / 40.0) * 0.55)
                : Math.max(0.0, 0.55 * (1.0 - (t - SYNTHESIS_END) / 30.0));

        if (t < LOCK_END) {
            this.stage = STAGE_DUAL_LOCK;
            holdAt(subA, leftCenter.x, leftCenter.y + lift * 0.35, leftCenter.z);
            holdAt(subB, rightCenter.x, rightCenter.y + lift * 0.35, rightCenter.z);
            if (t % 4 == 0) {
                double scanY = (t % 36) / 36.0 * 1.8;
                emitScanRing(sl, leftCenter.x, leftCenter.y + scanY, leftCenter.z, 0x22D3EE);
                emitScanRing(sl, rightCenter.x, rightCenter.y + scanY, rightCenter.z, 0x22D3EE);
            }
        } else if (t < HELIX_END) {
            if (this.stage != STAGE_HELIX_EXTRACTION) {
                this.stage = STAGE_HELIX_EXTRACTION;
                sl.playSound(null, this.worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.9f, 1.2f);
            }
            holdAt(subA, leftCenter.x, leftCenter.y + lift, leftCenter.z);
            holdAt(subB, rightCenter.x, rightCenter.y + lift, rightCenter.z);
            if (t % 2 == 0) {
                emitHelixParticles(sl, coreCenter, t, this.colorA, this.colorB);
            }
            if (t % 24 == 0) {
                sl.playSound(null, this.worldPosition, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.75f, 1.0f);
            }
        } else if (t < CONVERGENCE_END) {
            if (this.stage != STAGE_CONVERGENCE_PULL) {
                this.stage = STAGE_CONVERGENCE_PULL;
                sl.playSound(null, this.worldPosition, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.0f, 0.9f);
                if (subB != null) {
                    float targetScale = Math.max(0.4f, Math.min(2.2f, subB.getBbHeight() / Math.max(0.25f, subA.getBbHeight())));
                    applyPehkuiScale(subA, targetScale, Math.max(40, CONVERGENCE_END - HELIX_END - 20));
                }
            }
            if (t < PULL_STAGE_A_END) {
                double p = (t - HELIX_END) / (double) Math.max(1, PULL_STAGE_A_END - HELIX_END);
                double ax = leftCenter.x + (coreCenter.x - leftCenter.x) * p * 0.55;
                double az = leftCenter.z + (coreCenter.z - leftCenter.z) * p * 0.55;
                double bx = rightCenter.x + (coreCenter.x - rightCenter.x) * p * 0.55;
                double bz = rightCenter.z + (coreCenter.z - rightCenter.z) * p * 0.55;
                holdAt(subA, ax, coreCenter.y + lift, az);
                holdAt(subB, bx, coreCenter.y + lift, bz);
            } else {
                double p = (t - PULL_STAGE_A_END) / (double) Math.max(1, CONVERGENCE_END - PULL_STAGE_A_END);
                double radius = Math.max(0.0, 1.15 * (1.0 - p));
                double angle = (t - PULL_STAGE_A_END) * (0.14 + p * 0.24);
                double ox = Math.cos(angle) * radius;
                double oz = Math.sin(angle) * radius;
                holdAt(subA, coreCenter.x + ox, coreCenter.y + lift, coreCenter.z + oz);
                holdAt(subB, coreCenter.x - ox, coreCenter.y + lift, coreCenter.z - oz);
            }
            if (t % 2 == 0) {
                emitHelixParticles(sl, coreCenter, t, this.colorA, this.colorB);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, coreCenter.x, coreCenter.y + lift + 0.9, coreCenter.z, 6, 0.7, 0.7, 0.7, 0.04);
            }
            if (t % 18 == 0) {
                sl.playSound(null, this.worldPosition, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.85f, 1.3f);
            }
        } else if (t < SYNTHESIS_END) {
            if (this.stage != STAGE_SYNTHESIS_FLASH) {
                this.stage = STAGE_SYNTHESIS_FLASH;
                LivingEntity result = performSynthesis(sl, subA, subB, coreCenter, lift);
                if (result != null) {
                    this.subjectAId = result.getUUID();
                    subA = result;
                }
                this.synthesisApplied = true;
                sl.playSound(null, this.worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0f, 1.35f);
                sl.playSound(null, this.worldPosition, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.7f, 1.25f);
                sl.sendParticles(ParticleTypes.END_ROD, coreCenter.x, coreCenter.y + lift + 1.0, coreCenter.z, 36, 0.5, 0.8, 0.5, 0.12);
                emitShockwave(sl, coreCenter.x, coreCenter.y + 0.6, coreCenter.z, this.colorA, this.colorB);
            }
            holdAt(subA, coreCenter.x, coreCenter.y + lift, coreCenter.z);
        } else if (t < TOTAL_TICKS) {
            if (this.stage != STAGE_DECOMPRESSION) {
                this.stage = STAGE_DECOMPRESSION;
                sl.playSound(null, this.worldPosition, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.9f, 1.1f);
                sl.sendParticles(ParticleTypes.CLOUD, coreCenter.x, coreCenter.y + 0.7, coreCenter.z, 36, 0.9, 0.7, 0.9, 0.06);
                sl.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, coreCenter.x, coreCenter.y + 0.25, coreCenter.z, 18, 0.9, 0.25, 0.9, 0.03);
            }
            holdAt(subA, coreCenter.x, coreCenter.y + lift, coreCenter.z);
        } else {
            restoreSubject(subA, this.subjectAWasNoAi, this.subjectAWasNoGravity);
            setAirlockDoors(sl, true);
            sl.playSound(null, this.worldPosition, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.85f);
            clearSession();
            syncBlock();
            return;
        }

        if (t % 4 == 0 || t == LOCK_END || t == HELIX_END || t == CONVERGENCE_END || t == SYNTHESIS_END) {
            syncBlock();
        }
    }

    private LivingEntity performSynthesis(ServerLevel sl, LivingEntity subA, LivingEntity subB, Vec3 coreCenter, double lift) {
        if (subB == null) {
            return subA;
        }
        Identifier donorId = EntityType.getKey(subB.getType());
        boolean donorBaby = subB instanceof AgeableMob ageable && ageable.isBaby();
        String variant = MobCompatRegistry.extractVariant(subB);
        CompoundTag extra = MobCompatRegistry.extractExtraData(subB);

        sl.sendParticles(new DustParticleOptions(this.colorB, 1.5f), coreCenter.x, coreCenter.y + lift + 0.8, coreCenter.z, 32, 0.45, 0.55, 0.45, 0.05);
        subB.discard();
        this.subjectBId = null;

        if (subA instanceof ServerPlayer player) {
            String stageTag = donorBaby ? DnaVialComponent.STAGE_BABY : DnaVialComponent.STAGE_ADULT;
            DnaVialComponent targetDna = new DnaVialComponent(donorId, 100.0, 100, variant, stageTag, 0L, "", extra);
            MorphManager.applyFusionTransformation(sl, player, targetDna);
            return player;
        }

        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(donorId);
        if (typeOpt.isPresent()) {
            Entity created = typeOpt.get().create(sl, EntitySpawnReason.CONVERSION);
            if (created instanceof LivingEntity living) {
                living.setPos(coreCenter.x, coreCenter.y + lift, coreCenter.z);
                if (subA.hasCustomName()) {
                    living.setCustomName(subA.getCustomName());
                    living.setCustomNameVisible(subA.isCustomNameVisible());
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
                subA.discard();
                sl.addFreshEntity(living);
                return living;
            }
        }
        resetPehkui(subA);
        return subA;
    }

    private void abortActive(ServerLevel sl) {
        if (this.subjectAId != null && sl.getEntity(this.subjectAId) instanceof LivingEntity a) {
            restoreSubject(a, this.subjectAWasNoAi, this.subjectAWasNoGravity);
        }
        if (this.subjectBId != null && sl.getEntity(this.subjectBId) instanceof LivingEntity b) {
            restoreSubject(b, this.subjectBWasNoAi, this.subjectBWasNoGravity);
        }
        setAirlockDoors(sl, true);
        clearSession();
        syncBlock();
    }

    private void clearSession() {
        this.stage = STAGE_IDLE;
        this.stageTicks = 0;
        this.subjectAId = null;
        this.subjectBId = null;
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

    private static void emitHelixParticles(ServerLevel sl, Vec3 center, int t, int colA, int colB) {
        double angle = t * 0.30;
        double ry = (t % 44) / 22.0;
        double rx = Math.cos(angle) * 0.45;
        double rz = Math.sin(angle) * 0.45;
        sl.sendParticles(new DustParticleOptions(colA, 1.25f), center.x + rx, center.y + ry, center.z + rz, 2, 0.04, 0.04, 0.04, 0.01);
        sl.sendParticles(new DustParticleOptions(colB, 1.25f), center.x - rx, center.y + (2.0 - ry), center.z - rz, 2, 0.04, 0.04, 0.04, 0.01);
    }

    private static void emitShockwave(ServerLevel sl, double cx, double y, double cz, int colA, int colB) {
        DustParticleOptions dA = new DustParticleOptions(colA, 1.5f);
        DustParticleOptions dB = new DustParticleOptions(colB, 1.5f);
        for (int i = 0; i < 24; i++) {
            double a = (i / 24.0) * Math.PI * 2.0;
            double r = 2.2;
            sl.sendParticles(i % 2 == 0 ? dA : dB, cx + Math.cos(a) * r, y, cz + Math.sin(a) * r, 2, 0.08, 0.08, 0.08, 0.02);
        }
    }

    private static void applyPehkuiScale(Entity entity, float scale, int tickDelay) {
        for (ScaleType type : new ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            ScaleData data = type.getScaleData(entity);
            data.setScaleTickDelay(tickDelay);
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
        output.putInt("color_a", this.colorA);
        output.putInt("color_b", this.colorB);
        output.putBoolean("synthesis_applied", this.synthesisApplied);
        output.putString("subject_a", this.subjectAId != null ? this.subjectAId.toString() : "");
        output.putString("subject_b", this.subjectBId != null ? this.subjectBId.toString() : "");
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.stage = input.getIntOr("stage", STAGE_IDLE);
        this.stageTicks = input.getIntOr("stage_ticks", 0);
        this.structureCode = input.getIntOr("structure_code", BioFusionStructureValidator.STRUCT_NO_FLOOR);
        this.colorA = input.getIntOr("color_a", 0x22D3EE);
        this.colorB = input.getIntOr("color_b", 0xF472B6);
        this.synthesisApplied = input.getBooleanOr("synthesis_applied", false);
        String sa = input.getStringOr("subject_a", "");
        String sb = input.getStringOr("subject_b", "");
        this.subjectAId = sa.isEmpty() ? null : UUID.fromString(sa);
        this.subjectBId = sb.isEmpty() ? null : UUID.fromString(sb);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putInt("stage", this.stage);
        tag.putInt("stage_ticks", this.stageTicks);
        tag.putInt("structure_code", this.structureCode);
        tag.putInt("color_a", this.colorA);
        tag.putInt("color_b", this.colorB);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
