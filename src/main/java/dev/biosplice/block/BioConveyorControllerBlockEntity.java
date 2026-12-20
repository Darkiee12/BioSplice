package dev.biosplice.block;

import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.menu.BioConveyorControllerMenu;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleTypes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class BioConveyorControllerBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int INPUT_SLOTS = 4;
    public static final int OUTPUT_SLOTS = 12;
    public static final int TOTAL_SLOTS = INPUT_SLOTS + OUTPUT_SLOTS;

    public static final int STRUCT_VALID = 0;
    public static final int STRUCT_NO_BOOTH_CORE = 1;
    public static final int STRUCT_NO_BOOTH_WALLS = 2;
    public static final int STRUCT_NO_BELT = 3;
    public static final int STRUCT_NO_GATE = 4;
    public static final int STRUCT_NO_ARMS = 5;

    private static final int TOTAL_TICKS = 160;
    private static final int CONVEY_END = 42;
    private static final int BEAM_START = 42;
    private static final int DISSOLVE_START = 124;
    private static final int INTAKE_SPACING_TICKS = 10;
    public static final int STANDARD_MAX_SUBJECTS = 6;
    public static final int LARGE_MAX_SUBJECTS = 8;

    private static final int[] TOP_SLOTS = {0, 1, 2, 3};
    private static final int[] BOTTOM_SLOTS = {4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};

    private static final Set<BioConveyorControllerBlockEntity> ACTIVE_CONTROLLERS =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private static final class ActiveSubject {
        final UUID uuid;
        ConveyorStage stage;
        int progressTicks;
        int estimatedYield;
        int accentColor;
        boolean shrinkApplied;
        double laneOffset;
        double curX;
        double curY;
        double curZ;

        ActiveSubject(UUID uuid, ConveyorStage stage, int progressTicks, int estimatedYield, int accentColor, boolean shrinkApplied, double laneOffset, double curX, double curY, double curZ) {
            this.uuid = uuid;
            this.stage = stage;
            this.progressTicks = progressTicks;
            this.estimatedYield = estimatedYield;
            this.accentColor = accentColor;
            this.shrinkApplied = shrinkApplied;
            this.laneOffset = laneOffset;
            this.curX = curX;
            this.curY = curY;
            this.curZ = curZ;
        }
    }

    private final NonNullList<ItemStack> items = NonNullList.withSize(TOTAL_SLOTS, ItemStack.EMPTY);

    private int structureCode = STRUCT_NO_BOOTH_CORE;
    private boolean largeBooth;
    private BlockPos boothCorePos;
    private BlockPos gatePos;
    private Direction trackDirection = Direction.SOUTH;
    private BlockPos leftArmPos;
    private BlockPos rightArmPos;

    private final List<ActiveSubject> activeSubjects = new ArrayList<>();
    private int intakeCooldownTicks;
    private int laneCursor;
    private ConveyorStage stage = ConveyorStage.IDLE;
    private int progressTicks;
    private int estimatedYield;
    private int accentColor = 0xFF22D3EE;
    private double subjectX;
    private double subjectY;
    private double subjectZ;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> Math.min(100, (int) Math.round((progressTicks * 100.0) / TOTAL_TICKS));
                case 1 -> stage.id();
                case 2 -> structureCode;
                case 3 -> countInputVials();
                case 4 -> estimatedYield;
                case 5 -> activeSubjects.size();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return 6;
        }
    };

    public BioConveyorControllerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_BE, pos, state);
    }

    public static boolean isSubjectActive(UUID entityId) {
        if (entityId == null) {
            return false;
        }
        for (BioConveyorControllerBlockEntity be : ACTIVE_CONTROLLERS) {
            if (!be.isRemoved() && be.isAlreadyTracked(entityId)) {
                return true;
            }
        }
        return false;
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID playerId = player.getUUID();
        for (BioConveyorControllerBlockEntity be : List.copyOf(ACTIVE_CONTROLLERS)) {
            boolean removed = be.activeSubjects.removeIf(entry -> playerId.equals(entry.uuid));
            if (!removed) {
                if (be.activeSubjects.isEmpty()) {
                    ACTIVE_CONTROLLERS.remove(be);
                }
                continue;
            }
            resetPehkui(player);
            player.setNoGravity(false);
            if (be.activeSubjects.isEmpty()) {
                be.clearActiveState();
            } else {
                be.refreshLeadSubjectSnapshot();
                be.setChanged();
                be.syncUpdate();
            }
        }
    }

    public static void clearActiveRegistry() {
        ACTIVE_CONTROLLERS.clear();
    }

    public static boolean isAcceptedInput(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.is(BioSpliceRegistries.EMPTY_VIAL)) {
            return true;
        }
        if (stack.is(BioSpliceRegistries.DNA_VIAL)) {
            DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            return comp != null && comp.purity() < 100;
        }
        return false;
    }

    public boolean quickInsertInput(ItemStack stack) {
        if (!isAcceptedInput(stack)) {
            return false;
        }
        boolean movedAny = false;
        for (int i = 0; i < INPUT_SLOTS && !stack.isEmpty(); i++) {
            ItemStack slot = items.get(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, stack)) {
                int room = slot.getMaxStackSize() - slot.getCount();
                if (room > 0) {
                    int move = Math.min(room, stack.getCount());
                    slot.grow(move);
                    stack.shrink(move);
                    movedAny = true;
                }
            }
        }
        for (int i = 0; i < INPUT_SLOTS && !stack.isEmpty(); i++) {
            if (items.get(i).isEmpty()) {
                int move = Math.min(stack.getMaxStackSize(), stack.getCount());
                items.set(i, stack.split(move));
                movedAny = true;
            }
        }
        if (movedAny) {
            setChanged();
            syncUpdate();
        }
        return movedAny;
    }

    public void revalidateStructure() {
        if (this.level == null) {
            return;
        }
        Direction front = getBlockState().hasProperty(BioConveyorControllerBlock.FACING)
                ? getBlockState().getValue(BioConveyorControllerBlock.FACING)
                : Direction.NORTH;

        int prevCode = this.structureCode;
        boolean prevLarge = this.largeBooth;
        BlockPos prevBooth = this.boothCorePos;
        BlockPos prevGate = this.gatePos;
        Direction prevTrack = this.trackDirection;
        BlockPos prevLeft = this.leftArmPos;
        BlockPos prevRight = this.rightArmPos;

        BioConveyorStructureValidator.LayoutMatch chosen = BioConveyorStructureValidator.validate(
                this.worldPosition,
                front,
                this::classifyBlock
        );

        this.structureCode = chosen.code();
        this.largeBooth = chosen.largeBooth();
        this.boothCorePos = chosen.boothCore();
        this.gatePos = chosen.gatePos();
        this.trackDirection = chosen.trackToIntake();
        this.leftArmPos = chosen.leftArm();
        this.rightArmPos = chosen.rightArm();

        if (prevCode != this.structureCode
                || prevLarge != this.largeBooth
                || !java.util.Objects.equals(prevBooth, this.boothCorePos)
                || !java.util.Objects.equals(prevGate, this.gatePos)
                || prevTrack != this.trackDirection
                || !java.util.Objects.equals(prevLeft, this.leftArmPos)
                || !java.util.Objects.equals(prevRight, this.rightArmPos)) {
            setChanged();
            syncUpdate();
        }
    }

    private BioConveyorStructureValidator.BlockKind classifyBlock(BlockPos pos) {
        Block block = this.level.getBlockState(pos).getBlock();
        if (block == BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK) {
            return BioConveyorStructureValidator.BlockKind.BOOTH_CORE;
        }
        if (block == BioSpliceRegistries.CONTAINMENT_GLASS_BLOCK
                || block == BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK
                || block == BioSpliceRegistries.LAB_CASING_BLOCK) {
            return BioConveyorStructureValidator.BlockKind.ENCLOSURE;
        }
        if (block == BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK) {
            return BioConveyorStructureValidator.BlockKind.CONVEYOR_BELT;
        }
        if (block == BioSpliceRegistries.BIO_INTAKE_GATE_BLOCK) {
            return BioConveyorStructureValidator.BlockKind.INTAKE_GATE;
        }
        if (block == BioSpliceRegistries.BIO_EMITTER_ARM_BLOCK) {
            return BioConveyorStructureValidator.BlockKind.EMITTER_ARM;
        }
        return BioConveyorStructureValidator.BlockKind.OTHER;
    }

    public String getStatusSummary() {
        return switch (structureCode) {
            case STRUCT_VALID -> "Bio-Dissolution Conveyor (" + (largeBooth ? "5x6x4" : "3x6x3") + "): Online (" + countInputVials() + " input vials)";
            case STRUCT_NO_BOOTH_CORE -> "Incomplete: place Dissolution Booth Core inside the Booth center";
            case STRUCT_NO_BOOTH_WALLS -> "Incomplete: enclose Booth walls and roof with Containment Glass/Lab Casing";
            case STRUCT_NO_BELT -> "Incomplete: place 3x Bio-Conveyor Belt leading into the Booth Core";
            case STRUCT_NO_GATE -> "Incomplete: place Bio-Intake Gate at the front end of the 3x Belt";
            case STRUCT_NO_ARMS -> "Incomplete: place 2x Bio-Emitter Arm flanking left & right of the Booth/Belt";
            default -> "Incomplete Assembly";
        };
    }

    public int maxConcurrentSubjects() {
        return largeBooth ? LARGE_MAX_SUBJECTS : STANDARD_MAX_SUBJECTS;
    }

    public int getActiveSubjectCount() {
        return activeSubjects.size();
    }

    public void serverTick() {
        if (!(this.level instanceof ServerLevel sl)) {
            return;
        }
        if (sl.getGameTime() % 10L == 0L) {
            revalidateStructure();
        }
        if (this.structureCode != STRUCT_VALID || this.boothCorePos == null || this.gatePos == null) {
            if (!this.activeSubjects.isEmpty() || this.stage.isActive()) {
                abortActive(sl);
            }
            return;
        }

        BlockPos boothPos = this.boothCorePos;
        BlockPos intakePos = this.gatePos;

        if (this.intakeCooldownTicks > 0) {
            this.intakeCooldownTicks--;
        }

        if (sl.getGameTime() % 4L == 0L
                && this.activeSubjects.size() < maxConcurrentSubjects()
                && hasCapacityForAnotherSubject()) {
            tryIntakeSubjects(sl, intakePos, boothPos);
        }

        if (this.activeSubjects.isEmpty()) {
            ACTIVE_CONTROLLERS.remove(this);
            if (this.stage.isActive()) {
                clearActiveState();
            }
            return;
        }
        ACTIVE_CONTROLLERS.add(this);

        Vec3 startPos = new Vec3(intakePos.getX() + 0.5, intakePos.getY() + 0.26, intakePos.getZ() + 0.5);
        Vec3 endPos = new Vec3(boothPos.getX() + 0.5, boothPos.getY() + 0.26, boothPos.getZ() + 0.5);
        Direction lateralDir = this.trackDirection.getClockWise();
        double latX = lateralDir.getStepX();
        double latZ = lateralDir.getStepZ();

        List<ActiveSubject> completed = new ArrayList<>();
        Iterator<ActiveSubject> it = this.activeSubjects.iterator();
        while (it.hasNext()) {
            ActiveSubject entry = it.next();
            Entity found = sl.getEntity(entry.uuid);
            if (!(found instanceof LivingEntity subject) || !subject.isAlive() || subject.isRemoved()) {
                it.remove();
                continue;
            }
            if (subject instanceof ServerPlayer sp && (sp.isCreative() || sp.isSpectator())) {
                resetPehkui(subject);
                subject.setNoGravity(false);
                it.remove();
                continue;
            }

            entry.progressTicks++;
            double tMove = Math.min(1.0, (double) entry.progressTicks / CONVEY_END);
            double curX = startPos.x + (endPos.x - startPos.x) * tMove + latX * entry.laneOffset * tMove;
            double curY = startPos.y + (endPos.y - startPos.y) * tMove;
            double curZ = startPos.z + (endPos.z - startPos.z) * tMove + latZ * entry.laneOffset * tMove;

            subject.setDeltaMovement(Vec3.ZERO);
            subject.setNoGravity(true);
            subject.fallDistance = 0.0f;
            subject.teleportTo(curX, curY, curZ);

            entry.curX = curX;
            entry.curY = curY + Math.max(0.45, subject.getBbHeight() * 0.5);
            entry.curZ = curZ;

            if (entry.progressTicks < BEAM_START) {
                entry.stage = ConveyorStage.CONVEYING;
                if (entry.progressTicks % 8 == 0) {
                    BioSpliceParticles.send(sl, ParticleTypes.ELECTRIC_SPARK, curX, curY + 0.1, curZ, 3, 0.2, 0.05, 0.2, 0.02);
                    sl.playSound(null, BlockPos.containing(curX, curY, curZ), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.25f, 1.8f);
                }
            } else if (entry.progressTicks < DISSOLVE_START) {
                entry.stage = ConveyorStage.BEAM;
                float squeezeT = Math.min(1.0f, (entry.progressTicks - BEAM_START) / (float) Math.max(1, DISSOLVE_START - BEAM_START));
                double jitterX = Math.sin(entry.progressTicks * 2.4) * 0.028 * squeezeT;
                double jitterZ = Math.cos(entry.progressTicks * 2.1) * 0.028 * squeezeT;
                subject.teleportTo(curX + jitterX, curY, curZ + jitterZ);
                if (entry.progressTicks % 4 == 0) {
                    float widthScale = Math.max(0.18f, 1.0f - 0.82f * squeezeT);
                    float heightScale = squeezeT < 0.55f
                            ? (1.0f + 0.10f * (squeezeT / 0.55f))
                            : (1.10f - 0.45f * ((squeezeT - 0.55f) / 0.45f));
                    applyPehkuiSqueeze(subject, widthScale, heightScale, 5);
                    DustParticleOptions dust = new DustParticleOptions(entry.accentColor & 0x00FFFFFF, 1.05f);
                    BioSpliceParticles.send(sl, dust, entry.curX, entry.curY, entry.curZ, 7, 0.26, 0.35, 0.26, 0.02);
                    BioSpliceParticles.send(sl, ParticleTypes.ELECTRIC_SPARK, entry.curX, entry.curY, entry.curZ, 4, 0.22, 0.32, 0.22, 0.04);
                }
                if (entry.progressTicks == BEAM_START) {
                    sl.playSound(null, boothPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.75f, 1.35f);
                } else if ((entry.progressTicks - BEAM_START) % 14 == 0) {
                    float pitch = 0.65f + squeezeT * 0.65f;
                    sl.playSound(null, boothPos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.55f, pitch);
                }
            } else {
                entry.stage = ConveyorStage.DISSOLVING;
                if (!entry.shrinkApplied) {
                    entry.shrinkApplied = true;
                    applyPehkuiScale(subject, 0.06f, TOTAL_TICKS - DISSOLVE_START - 3);
                    sl.playSound(null, boothPos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.9f, 1.6f);
                }
                if (entry.progressTicks % 3 == 0) {
                    DustParticleOptions dust = new DustParticleOptions(entry.accentColor & 0x00FFFFFF, 1.25f);
                    BioSpliceParticles.send(sl, dust, entry.curX, boothPos.getY() + 0.9, entry.curZ, 14, 0.32, 0.55, 0.32, 0.03);
                    BioSpliceParticles.send(sl, ParticleTypes.END_ROD, entry.curX, boothPos.getY() + 0.5, entry.curZ, 4, 0.25, 0.45, 0.25, 0.04);
                    BioSpliceParticles.send(sl, ParticleTypes.CLOUD, entry.curX, boothPos.getY() + 1.2, entry.curZ, 2, 0.22, 0.25, 0.22, 0.01);
                }
            }

            if (entry.progressTicks >= TOTAL_TICKS) {
                completed.add(entry);
                it.remove();
            }
        }

        for (ActiveSubject done : completed) {
            Entity found = sl.getEntity(done.uuid);
            if (found instanceof LivingEntity subject) {
                completeDissolution(sl, done, subject, boothPos);
            }
        }

        refreshLeadSubjectSnapshot();
        if (sl.getGameTime() % 2L == 0L || !completed.isEmpty()) {
            setChanged();
            syncUpdate();
        }
    }

    private void tryIntakeSubjects(ServerLevel sl, BlockPos intakePos, BlockPos boothPos) {
        if (this.intakeCooldownTicks <= 0) {
            AABB gateBox = new AABB(intakePos).inflate(0.35, 0.9, 0.35);
            List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class, gateBox, this::canAcceptSubject);
            if (!candidates.isEmpty()) {
                startSequence(sl, candidates.get(0), intakePos, false);
                this.intakeCooldownTicks = INTAKE_SPACING_TICKS;
                return;
            }
        }
        AABB trackBox = AABB.encapsulatingFullBlocks(intakePos, boothPos).inflate(0.35, 1.25, 0.35);
        List<LivingEntity> trackCandidates = sl.getEntitiesOfClass(LivingEntity.class, trackBox, this::canAcceptSubject);
        for (LivingEntity chosen : trackCandidates) {
            if (this.activeSubjects.size() >= maxConcurrentSubjects() || !hasCapacityForAnotherSubject()) {
                break;
            }
            boolean inBooth = chosen.position().distanceToSqr(boothPos.getX() + 0.5, boothPos.getY() + 0.5, boothPos.getZ() + 0.5) <= 2.25;
            if (!inBooth && this.intakeCooldownTicks > 0) {
                continue;
            }
            startSequence(sl, chosen, intakePos, inBooth);
            if (!inBooth) {
                this.intakeCooldownTicks = INTAKE_SPACING_TICKS;
                break;
            }
        }
    }

    private boolean hasCapacityForAnotherSubject() {
        int available = Math.min(countInputVials(), countFreeOutputSlots());
        if (available <= 0) {
            return false;
        }
        int committedYield = 0;
        for (ActiveSubject entry : this.activeSubjects) {
            committedYield += entry.estimatedYield;
        }
        return committedYield < available;
    }

    private boolean isAlreadyTracked(UUID uuid) {
        for (ActiveSubject entry : this.activeSubjects) {
            if (entry.uuid.equals(uuid)) {
                return true;
            }
        }
        return false;
    }

    private boolean canAcceptSubject(LivingEntity entity) {
        if (!entity.isAlive() || entity.isRemoved()) {
            return false;
        }
        UUID id = entity.getUUID();
        if (isAlreadyTracked(id) || isSubjectActive(id) || BioFusionControllerBlockEntity.isSubjectActive(id)) {
            return false;
        }
        if (entity instanceof ServerPlayer sp) {
            return !sp.isCreative() && !sp.isSpectator() && !MorphManager.isSubjectActive(id);
        }
        return !MorphManager.isMobSubjectActive(id);
    }

    private double nextLaneOffset() {
        double[] pattern = largeBooth
                ? new double[]{0.0, -0.45, 0.45, -0.22, 0.22, -0.62, 0.62, 0.0}
                : new double[]{0.0, -0.28, 0.28, -0.14, 0.14, 0.0};
        return pattern[Math.floorMod(this.laneCursor++, pattern.length)];
    }

    private void startSequence(ServerLevel sl, LivingEntity subject, BlockPos gatePos, boolean alreadyInBooth) {
        ConveyorStage entryStage = alreadyInBooth ? ConveyorStage.BEAM : ConveyorStage.CONVEYING;
        int entryProgress = alreadyInBooth ? BEAM_START : 0;
        int entryYield = computeYield(subject);
        int entryColor;
        if (subject instanceof ServerPlayer) {
            entryColor = 0xFFEF4444;
        } else {
            Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(subject.getType());
            String variant = MobCompatRegistry.extractVariant(subject);
            CompoundTag extra = MobCompatRegistry.extractExtraData(subject);
            entryColor = MobCompatRegistry.resolveAccentColor(mobId, variant, extra);
        }
        BlockPos anchor = alreadyInBooth && this.boothCorePos != null ? this.boothCorePos : gatePos;
        ActiveSubject entry = new ActiveSubject(
                subject.getUUID(),
                entryStage,
                entryProgress,
                entryYield,
                entryColor,
                false,
                nextLaneOffset(),
                anchor.getX() + 0.5,
                anchor.getY() + 0.75,
                anchor.getZ() + 0.5
        );
        this.activeSubjects.add(entry);
        ACTIVE_CONTROLLERS.add(this);
        refreshLeadSubjectSnapshot();
        sl.playSound(null, anchor, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.75f, 1.35f);
        setChanged();
        syncUpdate();
    }

    private void refreshLeadSubjectSnapshot() {
        if (this.activeSubjects.isEmpty()) {
            this.stage = ConveyorStage.IDLE;
            this.progressTicks = 0;
            this.estimatedYield = 0;
            return;
        }
        ActiveSubject lead = this.activeSubjects.get(0);
        int totalYield = 0;
        for (ActiveSubject entry : this.activeSubjects) {
            totalYield += entry.estimatedYield;
            if (entry.progressTicks > lead.progressTicks) {
                lead = entry;
            }
        }
        this.stage = lead.stage;
        this.progressTicks = lead.progressTicks;
        this.estimatedYield = Math.min(OUTPUT_SLOTS, totalYield);
        this.accentColor = lead.accentColor;
        this.subjectX = lead.curX;
        this.subjectY = lead.curY;
        this.subjectZ = lead.curZ;
    }

    private void completeDissolution(ServerLevel sl, ActiveSubject entry, LivingEntity subject, BlockPos boothPos) {
        resetPehkui(subject);
        subject.setNoGravity(false);

        Identifier targetMobId = subject instanceof ServerPlayer
                ? DnaVialComponent.HUMAN_DNA_ID
                : BuiltInRegistries.ENTITY_TYPE.getKey(subject.getType());
        int targetYield = computeYield(subject);
        int freeOut = countFreeOutputSlots();
        int availableIn = countInputVials();
        int produceCount = Math.min(targetYield, Math.min(freeOut, availableIn));

        if (produceCount > 0 && targetMobId != null) {
            int consumed = consumeInputVials(produceCount, targetMobId);
            RandomSource random = sl.getRandom();
            for (int i = 0; i < consumed; i++) {
                DnaVialComponent component = buildDissolvedComponent(sl, subject, random);
                if (component != null) {
                    ItemStack vial = new ItemStack(BioSpliceRegistries.DNA_VIAL);
                    vial.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, component);
                    insertIntoOutput(vial);
                }
            }
        }

        DustParticleOptions dust = new DustParticleOptions(entry.accentColor & 0x00FFFFFF, 1.45f);
        BioSpliceParticles.send(sl, dust, entry.curX, boothPos.getY() + 0.9, entry.curZ, 36, 0.38, 0.55, 0.38, 0.05);
        BioSpliceParticles.send(sl, ParticleTypes.CLOUD, entry.curX, boothPos.getY() + 1.0, entry.curZ, 22, 0.35, 0.45, 0.35, 0.03);
        BioSpliceParticles.send(sl, ParticleTypes.END_ROD, entry.curX, boothPos.getY() + 0.9, entry.curZ, 18, 0.3, 0.5, 0.3, 0.06);
        sl.playSound(null, boothPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.85f, 1.35f);
        sl.playSound(null, worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.85f, 1.15f);

        if (subject instanceof ServerPlayer sp) {
            Optional<Holder.Reference<DamageType>> holder = sl.registryAccess()
                    .lookupOrThrow(Registries.DAMAGE_TYPE)
                    .get(BioSpliceRegistries.DNA_REJECTION_DAMAGE);
            DamageSource src = holder.map(DamageSource::new).orElse(sl.damageSources().magic());
            sp.hurtServer(sl, src, Float.MAX_VALUE);
        } else {
            subject.discard();
        }
    }

    private void abortActive(ServerLevel sl) {
        for (ActiveSubject entry : this.activeSubjects) {
            Entity e = sl.getEntity(entry.uuid);
            if (e != null) {
                resetPehkui(e);
                e.setNoGravity(false);
            }
        }
        clearActiveState();
    }

    private void clearActiveState() {
        ACTIVE_CONTROLLERS.remove(this);
        this.activeSubjects.clear();
        this.intakeCooldownTicks = 0;
        this.laneCursor = 0;
        this.stage = ConveyorStage.IDLE;
        this.progressTicks = 0;
        this.estimatedYield = 0;
        setChanged();
        syncUpdate();
    }

    private DnaVialComponent buildDissolvedComponent(ServerLevel sl, LivingEntity subject, RandomSource random) {
        int rolledPurity = PurityMath.rollDissolutionPurity(random);
        if (subject instanceof ServerPlayer sp) {
            double units = PurityMath.unitsForPurity(rolledPurity, DnaVialComponent.PLAYER_TARGET_90);
            return new DnaVialComponent(
                    DnaVialComponent.HUMAN_DNA_ID,
                    units,
                    rolledPurity,
                    sp.getStringUUID(),
                    DnaLifeStage.HUMAN,
                    sl.getGameTime(),
                    sp.getName().getString(),
                    new CompoundTag()
            );
        }
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(subject.getType());
        double target90 = MobCompatRegistry.resolveTarget90(mobId);
        double units = PurityMath.unitsForPurity(rolledPurity, target90);
        String variant = MobCompatRegistry.extractVariant(subject);
        CompoundTag extra = MobCompatRegistry.extractExtraData(subject);
        boolean supportsBaby = MobCompatRegistry.resolveSupportsBaby(mobId, subject) || subject.isBaby();
        DnaLifeStage stage = PurityMath.rollDissolutionBaby(supportsBaby, random)
                ? DnaLifeStage.BABY
                : DnaLifeStage.ADULT;
        return new DnaVialComponent(
                mobId,
                units,
                rolledPurity,
                variant == null ? "" : variant,
                stage,
                0L,
                "",
                extra == null ? new CompoundTag() : extra
        );
    }

    public static int computeYield(LivingEntity entity) {
        if (entity instanceof Player) {
            return 6;
        }
        double vol = Math.max(0.05, (double) entity.getBbWidth() * entity.getBbWidth() * entity.getBbHeight());
        double hp = Math.max(1.0, entity.getMaxHealth());
        int raw = (int) Math.round(Math.sqrt(vol) * 3.5 + Math.sqrt(hp) * 0.65);
        return Math.max(2, Math.min(OUTPUT_SLOTS, raw));
    }

    private int countInputVials() {
        int total = 0;
        for (int i = 0; i < INPUT_SLOTS; i++) {
            ItemStack s = items.get(i);
            if (isAcceptedInput(s)) {
                total += s.getCount();
            }
        }
        return total;
    }

    private int countFreeOutputSlots() {
        int free = 0;
        for (int i = INPUT_SLOTS; i < TOTAL_SLOTS; i++) {
            if (items.get(i).isEmpty()) {
                free++;
            }
        }
        return free;
    }

    private int consumeInputVials(int needed, Identifier targetMobId) {
        int consumed = 0;
        for (int i = 0; i < INPUT_SLOTS && consumed < needed; i++) {
            ItemStack s = items.get(i);
            if (s.is(BioSpliceRegistries.DNA_VIAL)) {
                DnaVialComponent comp = s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                if (comp != null && comp.purity() < 100 && comp.mobId().equals(targetMobId)) {
                    s.shrink(1);
                    consumed++;
                }
            }
        }
        for (int i = 0; i < INPUT_SLOTS && consumed < needed; i++) {
            ItemStack s = items.get(i);
            if (s.is(BioSpliceRegistries.EMPTY_VIAL) && !s.isEmpty()) {
                int take = Math.min(s.getCount(), needed - consumed);
                s.shrink(take);
                consumed += take;
            }
        }
        for (int i = 0; i < INPUT_SLOTS && consumed < needed; i++) {
            ItemStack s = items.get(i);
            if (isAcceptedInput(s) && !s.isEmpty()) {
                int take = Math.min(s.getCount(), needed - consumed);
                s.shrink(take);
                consumed += take;
            }
        }
        return consumed;
    }

    private void insertIntoOutput(ItemStack stack) {
        for (int i = INPUT_SLOTS; i < TOTAL_SLOTS; i++) {
            if (items.get(i).isEmpty()) {
                items.set(i, stack);
                return;
            }
        }
    }

    private static void applyPehkuiSqueeze(Entity entity, float widthScale, float heightScale, int tickDelay) {
        ScaleData w = ScaleTypes.WIDTH.getScaleData(entity);
        w.setScaleTickDelay(Math.max(1, tickDelay));
        w.setTargetScale(widthScale);
        ScaleData h = ScaleTypes.HEIGHT.getScaleData(entity);
        h.setScaleTickDelay(Math.max(1, tickDelay));
        h.setTargetScale(heightScale);
        ScaleData e = ScaleTypes.EYE_HEIGHT.getScaleData(entity);
        e.setScaleTickDelay(Math.max(1, tickDelay));
        e.setTargetScale(heightScale);
    }

    private static void applyPehkuiScale(Entity entity, float scale, int tickDelay) {
        for (var type : new virtuoel.pehkui.api.ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            ScaleData data = type.getScaleData(entity);
            data.setScaleTickDelay(Math.max(1, tickDelay));
            data.setTargetScale(scale);
        }
    }

    private static void resetPehkui(Entity entity) {
        for (var type : new virtuoel.pehkui.api.ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            type.getScaleData(entity).resetScale(true);
        }
    }

    private void syncUpdate() {
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isStructureValid() { return structureCode == STRUCT_VALID; }
    public boolean isLargeBooth() { return largeBooth; }
    public BlockPos getBoothCorePos() { return boothCorePos; }
    public BlockPos getGatePos() { return gatePos; }
    public Direction getTrackDirection() { return trackDirection; }
    public ConveyorStage getStage() { return stage; }
    public float getProgressRatio() { return Math.min(1.0f, (float) progressTicks / TOTAL_TICKS); }
    public float getSqueezeProgress() {
        if (stage == ConveyorStage.BEAM) {
            return Math.max(0.0f, Math.min(1.0f, (progressTicks - BEAM_START) / (float) Math.max(1, DISSOLVE_START - BEAM_START)));
        }
        if (stage == ConveyorStage.DISSOLVING) {
            float d = (progressTicks - DISSOLVE_START) / (float) Math.max(1, TOTAL_TICKS - DISSOLVE_START);
            return d > 0.75f ? Math.max(0.0f, 1.0f - (d - 0.75f) / 0.25f) : 1.0f;
        }
        return 0.0f;
    }
    public int getAccentColor() { return accentColor; }
    public double getClientSubjectX() { return subjectX; }
    public double getClientSubjectY() { return subjectY; }
    public double getClientSubjectZ() { return subjectZ; }
    public BlockPos getLeftArmPos() { return leftArmPos; }
    public BlockPos getRightArmPos() { return rightArmPos; }

    @Override public Component getDisplayName() { return Component.literal("Bio-Dissolution Conveyor"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) { return new BioConveyorControllerMenu(id, inv, this, this.data); }
    @Override public int getContainerSize() { return items.size(); }
    @Override public boolean isEmpty() { for (ItemStack s : items) if (!s.isEmpty()) return false; return true; }
    @Override public ItemStack getItem(int slot) { return items.get(slot); }
    @Override public ItemStack removeItem(int slot, int amount) { ItemStack o = ContainerHelper.removeItem(items, slot, amount); if (!o.isEmpty()) { setChanged(); syncUpdate(); } return o; }
    @Override public ItemStack removeItemNoUpdate(int slot) { return ContainerHelper.takeItem(items, slot); }
    @Override public void setItem(int slot, ItemStack stack) { items.set(slot, stack); setChanged(); syncUpdate(); }
    @Override public boolean stillValid(Player player) { return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0; }
    @Override public void clearContent() { items.clear(); setChanged(); syncUpdate(); }

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.UP) {
            return TOP_SLOTS;
        }
        return BOTTOM_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return direction == Direction.UP && slot >= 0 && slot < INPUT_SLOTS && isAcceptedInput(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return direction != Direction.UP && slot >= INPUT_SLOTS && slot < TOTAL_SLOTS;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot >= 0 && slot < INPUT_SLOTS && isAcceptedInput(stack);
    }

    @Override
    public void setRemoved() {
        ACTIVE_CONTROLLERS.remove(this);
        super.setRemoved();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel sl) {
            abortActive(sl);
        }
        if (this.level != null) {
            Containers.dropContents(this.level, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, items);
        output.putInt("structure_code", structureCode);
        output.putBoolean("large_booth", largeBooth);
        output.putInt("track_dir", trackDirection.get2DDataValue());
        if (boothCorePos != null) {
            output.putBoolean("has_booth_core", true);
            output.putLong("booth_core", boothCorePos.asLong());
        } else {
            output.putBoolean("has_booth_core", false);
        }
        if (gatePos != null) {
            output.putBoolean("has_gate_pos", true);
            output.putLong("gate_pos", gatePos.asLong());
        } else {
            output.putBoolean("has_gate_pos", false);
        }
        output.putInt("active_count", activeSubjects.size());
        for (int i = 0; i < activeSubjects.size(); i++) {
            ActiveSubject entry = activeSubjects.get(i);
            output.putString("subj_uuid_" + i, entry.uuid.toString());
            output.putInt("subj_stage_" + i, entry.stage.id());
            output.putInt("subj_prog_" + i, entry.progressTicks);
            output.putInt("subj_yield_" + i, entry.estimatedYield);
            output.putInt("subj_color_" + i, entry.accentColor);
            output.putBoolean("subj_shrink_" + i, entry.shrinkApplied);
            output.putDouble("subj_lane_" + i, entry.laneOffset);
        }
        output.putInt("stage", stage.id());
        output.putInt("progress", progressTicks);
        output.putInt("est_yield", estimatedYield);
        output.putInt("accent_color", accentColor);
        output.putDouble("subj_x", subjectX);
        output.putDouble("subj_y", subjectY);
        output.putDouble("subj_z", subjectZ);
        if (leftArmPos != null) {
            output.putBoolean("has_left_arm", true);
            output.putLong("left_arm", leftArmPos.asLong());
        } else {
            output.putBoolean("has_left_arm", false);
        }
        if (rightArmPos != null) {
            output.putBoolean("has_right_arm", true);
            output.putLong("right_arm", rightArmPos.asLong());
        } else {
            output.putBoolean("has_right_arm", false);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
        this.structureCode = input.getIntOr("structure_code", STRUCT_NO_BOOTH_CORE);
        this.largeBooth = input.getBooleanOr("large_booth", false);
        this.trackDirection = Direction.from2DDataValue(input.getIntOr("track_dir", Direction.SOUTH.get2DDataValue()));
        this.boothCorePos = input.getBooleanOr("has_booth_core", false) ? BlockPos.of(input.getLongOr("booth_core", 0L)) : null;
        this.gatePos = input.getBooleanOr("has_gate_pos", false) ? BlockPos.of(input.getLongOr("gate_pos", 0L)) : null;
        this.stage = ConveyorStage.fromId(input.getIntOr("stage", ConveyorStage.IDLE.id()));
        this.progressTicks = Math.max(0, Math.min(TOTAL_TICKS, input.getIntOr("progress", 0)));
        this.estimatedYield = Math.max(0, Math.min(OUTPUT_SLOTS, input.getIntOr("est_yield", 0)));
        this.accentColor = input.getIntOr("accent_color", 0xFF22D3EE);
        this.subjectX = sanitizeFinite(input.getDoubleOr("subj_x", worldPosition.getX() + 0.5), worldPosition.getX() + 0.5);
        this.subjectY = sanitizeFinite(input.getDoubleOr("subj_y", worldPosition.getY() + 0.75), worldPosition.getY() + 0.75);
        this.subjectZ = sanitizeFinite(input.getDoubleOr("subj_z", worldPosition.getZ() + 0.5), worldPosition.getZ() + 0.5);
        this.activeSubjects.clear();
        int count = Math.max(0, Math.min(LARGE_MAX_SUBJECTS, input.getIntOr("active_count", 0)));
        if (count > 0) {
            for (int i = 0; i < count; i++) {
                String rawUuid = input.getStringOr("subj_uuid_" + i, "");
                if (rawUuid.isEmpty()) {
                    continue;
                }
                try {
                    UUID uuid = UUID.fromString(rawUuid);
                    int subjProg = Math.max(0, Math.min(TOTAL_TICKS, input.getIntOr("subj_prog_" + i, 0)));
                    int subjYield = Math.max(1, Math.min(OUTPUT_SLOTS, input.getIntOr("subj_yield_" + i, 2)));
                    double rawLane = input.getDoubleOr("subj_lane_" + i, 0.0);
                    double subjLane = Double.isFinite(rawLane) ? Math.max(-2.0, Math.min(2.0, rawLane)) : 0.0;
                    this.activeSubjects.add(new ActiveSubject(
                            uuid,
                            ConveyorStage.fromId(input.getIntOr("subj_stage_" + i, ConveyorStage.CONVEYING.id())),
                            subjProg,
                            subjYield,
                            input.getIntOr("subj_color_" + i, 0xFF22D3EE),
                            input.getBooleanOr("subj_shrink_" + i, false),
                            subjLane,
                            this.subjectX,
                            this.subjectY,
                            this.subjectZ
                    ));
                } catch (IllegalArgumentException ignored) {
                }
            }
        } else if (input.getBooleanOr("has_subject_uuid", false)) {
            String rawUuid = input.getStringOr("subject_uuid", "");
            try {
                if (!rawUuid.isEmpty()) {
                    this.activeSubjects.add(new ActiveSubject(
                            UUID.fromString(rawUuid),
                            this.stage,
                            this.progressTicks,
                            Math.max(1, this.estimatedYield),
                            this.accentColor,
                            input.getBooleanOr("shrink_applied", false),
                            0.0,
                            this.subjectX,
                            this.subjectY,
                            this.subjectZ
                    ));
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        this.leftArmPos = input.getBooleanOr("has_left_arm", false) ? BlockPos.of(input.getLongOr("left_arm", 0L)) : null;
        this.rightArmPos = input.getBooleanOr("has_right_arm", false) ? BlockPos.of(input.getLongOr("right_arm", 0L)) : null;
    }

    private static double sanitizeFinite(double value, double fallback) {
        return Double.isFinite(value) ? value : fallback;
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
