package dev.biosplice.block;

import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaVialComponent;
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
import net.minecraft.world.ContainerHelper;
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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class BioConveyorControllerBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int INPUT_SLOTS = 4;
    public static final int OUTPUT_SLOTS = 12;
    public static final int TOTAL_SLOTS = INPUT_SLOTS + OUTPUT_SLOTS;

    public static final int STAGE_IDLE = 0;
    public static final int STAGE_CONVEYING = 1;
    public static final int STAGE_BEAM = 2;
    public static final int STAGE_DISSOLVING = 3;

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

    private static final int[] TOP_SLOTS = {0, 1, 2, 3};
    private static final int[] BOTTOM_SLOTS = {4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};

    private final NonNullList<ItemStack> items = NonNullList.withSize(TOTAL_SLOTS, ItemStack.EMPTY);

    private int structureCode = STRUCT_NO_BOOTH_CORE;
    private boolean largeBooth;
    private BlockPos boothCorePos;
    private BlockPos gatePos;
    private Direction trackDirection = Direction.SOUTH;
    private BlockPos leftArmPos;
    private BlockPos rightArmPos;

    private UUID activeSubjectUuid;
    private int stage = STAGE_IDLE;
    private int progressTicks;
    private int estimatedYield;
    private int accentColor = 0xFF22D3EE;
    private double subjectX;
    private double subjectY;
    private double subjectZ;
    private boolean shrinkApplied;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> Math.min(100, (int) Math.round((progressTicks * 100.0) / TOTAL_TICKS));
                case 1 -> stage;
                case 2 -> structureCode;
                case 3 -> countInputVials();
                case 4 -> estimatedYield;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return 5;
        }
    };

    public BioConveyorControllerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_BE, pos, state);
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

    private record LayoutMatch(
            int code,
            boolean largeBooth,
            BlockPos boothCore,
            BlockPos gatePos,
            Direction trackToIntake,
            BlockPos leftArm,
            BlockPos rightArm
    ) {}

    public void revalidateStructure() {
        if (this.level == null) {
            return;
        }
        Direction front = getBlockState().hasProperty(BioConveyorControllerBlock.FACING)
                ? getBlockState().getValue(BioConveyorControllerBlock.FACING)
                : Direction.NORTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();

        int prevCode = this.structureCode;
        boolean prevLarge = this.largeBooth;
        BlockPos prevBooth = this.boothCorePos;
        BlockPos prevGate = this.gatePos;
        Direction prevTrack = this.trackDirection;
        BlockPos prevLeft = this.leftArmPos;
        BlockPos prevRight = this.rightArmPos;

        LayoutMatch largeLeft = evaluateLargeBooth(front, back, left);
        LayoutMatch largeRight = evaluateLargeBooth(front, back, right);
        LayoutMatch compact = evaluateCompactBooth(back, left, right);

        LayoutMatch chosen;
        if (largeLeft.code() == STRUCT_VALID) {
            chosen = largeLeft;
        } else if (largeRight.code() == STRUCT_VALID) {
            chosen = largeRight;
        } else if (compact.code() == STRUCT_VALID) {
            chosen = compact;
        } else {
            chosen = pickBestIncomplete(largeLeft, largeRight, compact);
        }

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

    private static LayoutMatch pickBestIncomplete(LayoutMatch a, LayoutMatch b, LayoutMatch c) {
        LayoutMatch best = a;
        if (b.code() > best.code()) {
            best = b;
        }
        if (c.code() > best.code()) {
            best = c;
        }
        return best;
    }

    private LayoutMatch evaluateLargeBooth(Direction front, Direction back, Direction centerSide) {
        BlockPos boothCore = worldPosition.below().relative(centerSide, 2).relative(back, 2);
        BlockPos gate = boothCore.relative(front, 4);
        if (!level.getBlockState(boothCore).is(BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK)) {
            return new LayoutMatch(STRUCT_NO_BOOTH_CORE, true, boothCore, gate, front, null, null);
        }
        Direction sideA = front.getCounterClockWise();
        Direction sideB = front.getClockWise();
        if (!isLargeBoothEnclosed(boothCore, front, back, sideA, sideB)) {
            return new LayoutMatch(STRUCT_NO_BOOTH_WALLS, true, boothCore, gate, front, null, null);
        }
        if (!level.getBlockState(boothCore.relative(front, 1)).is(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK)
                || !level.getBlockState(boothCore.relative(front, 2)).is(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK)
                || !level.getBlockState(boothCore.relative(front, 3)).is(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK)) {
            return new LayoutMatch(STRUCT_NO_BELT, true, boothCore, gate, front, null, null);
        }
        if (!level.getBlockState(gate).is(BioSpliceRegistries.BIO_INTAKE_GATE_BLOCK)) {
            return new LayoutMatch(STRUCT_NO_GATE, true, boothCore, gate, front, null, null);
        }
        BlockPos foundLeft = findArmRelative(boothCore, front, sideA, 0, 3);
        BlockPos foundRight = findArmRelative(boothCore, front, sideB, 0, 3);
        if (foundLeft == null || foundRight == null) {
            return new LayoutMatch(STRUCT_NO_ARMS, true, boothCore, gate, front, foundLeft, foundRight);
        }
        return new LayoutMatch(STRUCT_VALID, true, boothCore, gate, front, foundLeft, foundRight);
    }

    private boolean isLargeBoothEnclosed(BlockPos boothCore, Direction front, Direction back, Direction sideA, Direction sideB) {
        for (int s = -2; s <= 2; s++) {
            BlockPos backBase = shiftSide(boothCore.relative(back, 1), sideA, sideB, s);
            if (!isBoothEnclosure(backBase.above(1)) || !isBoothEnclosure(backBase.above(2))) {
                return false;
            }
            for (int r = -1; r <= 1; r++) {
                BlockPos roofBase = shiftSide(r < 0 ? boothCore.relative(back, 1) : (r > 0 ? boothCore.relative(front, 1) : boothCore), sideA, sideB, s);
                if (!isBoothEnclosure(roofBase.above(3))) {
                    return false;
                }
            }
        }
        for (int r = 0; r <= 1; r++) {
            BlockPos rowBase = r == 0 ? boothCore : boothCore.relative(front, 1);
            for (int dy = 1; dy <= 2; dy++) {
                if (!isBoothEnclosure(rowBase.relative(sideA, 2).above(dy))
                        || !isBoothEnclosure(rowBase.relative(sideB, 2).above(dy))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static BlockPos shiftSide(BlockPos base, Direction negDir, Direction posDir, int offset) {
        if (offset < 0) {
            return base.relative(negDir, -offset);
        }
        if (offset > 0) {
            return base.relative(posDir, offset);
        }
        return base;
    }

    private LayoutMatch evaluateCompactBooth(Direction back, Direction left, Direction right) {
        BlockPos boothCore = worldPosition.relative(back, 1);
        BlockPos gate = worldPosition.relative(back, 5);
        if (!level.getBlockState(boothCore).is(BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK)) {
            return new LayoutMatch(STRUCT_NO_BOOTH_CORE, false, boothCore, gate, back, null, null);
        }
        if (!isBoothEnclosure(boothCore.relative(left).above())
                || !isBoothEnclosure(boothCore.relative(right).above())
                || !isBoothEnclosure(worldPosition.above())
                || !isBoothEnclosure(boothCore.above(2))) {
            return new LayoutMatch(STRUCT_NO_BOOTH_WALLS, false, boothCore, gate, back, null, null);
        }
        if (!level.getBlockState(worldPosition.relative(back, 2)).is(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK)
                || !level.getBlockState(worldPosition.relative(back, 3)).is(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK)
                || !level.getBlockState(worldPosition.relative(back, 4)).is(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK)) {
            return new LayoutMatch(STRUCT_NO_BELT, false, boothCore, gate, back, null, null);
        }
        if (!level.getBlockState(gate).is(BioSpliceRegistries.BIO_INTAKE_GATE_BLOCK)) {
            return new LayoutMatch(STRUCT_NO_GATE, false, boothCore, gate, back, null, null);
        }
        BlockPos foundLeft = findArmRelative(boothCore, back, left, 0, 3);
        BlockPos foundRight = findArmRelative(boothCore, back, right, 0, 3);
        if (foundLeft == null || foundRight == null) {
            return new LayoutMatch(STRUCT_NO_ARMS, false, boothCore, gate, back, foundLeft, foundRight);
        }
        return new LayoutMatch(STRUCT_VALID, false, boothCore, gate, back, foundLeft, foundRight);
    }

    private boolean isBoothEnclosure(BlockPos pos) {
        Block block = level.getBlockState(pos).getBlock();
        return block == BioSpliceRegistries.CONTAINMENT_GLASS_BLOCK || block == BioSpliceRegistries.LAB_CASING_BLOCK;
    }

    private BlockPos findArmRelative(BlockPos boothCore, Direction trackDir, Direction side, int minDist, int maxDist) {
        for (int dist = minDist; dist <= maxDist; dist++) {
            for (int dy = 1; dy >= 0; dy--) {
                BlockPos candidate = boothCore.relative(trackDir, dist).relative(side, 1).above(dy);
                if (level.getBlockState(candidate).is(BioSpliceRegistries.BIO_EMITTER_ARM_BLOCK)) {
                    return candidate;
                }
            }
        }
        return null;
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

    public void serverTick() {
        if (!(this.level instanceof ServerLevel sl)) {
            return;
        }
        if (sl.getGameTime() % 10L == 0L) {
            revalidateStructure();
        }
        if (this.structureCode != STRUCT_VALID || this.boothCorePos == null || this.gatePos == null) {
            if (this.stage != STAGE_IDLE) {
                abortActive(sl);
            }
            return;
        }

        BlockPos boothPos = this.boothCorePos;
        BlockPos intakePos = this.gatePos;

        if (this.stage == STAGE_IDLE) {
            if (sl.getGameTime() % 4L != 0L) {
                return;
            }
            if (countInputVials() <= 0 || countFreeOutputSlots() <= 0) {
                return;
            }
            AABB scanBox = new AABB(intakePos).inflate(0.35, 0.9, 0.35);
            List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class, scanBox, this::canAcceptSubject);
            if (!candidates.isEmpty()) {
                LivingEntity chosen = candidates.get(0);
                startSequence(sl, chosen, intakePos);
            }
            return;
        }

        Entity found = activeSubjectUuid == null ? null : sl.getEntity(activeSubjectUuid);
        if (!(found instanceof LivingEntity subject) || !subject.isAlive() || subject.isRemoved()) {
            abortActive(sl);
            return;
        }
        if (subject instanceof ServerPlayer sp && (sp.isCreative() || sp.isSpectator())) {
            abortActive(sl);
            return;
        }

        this.progressTicks++;
        Vec3 startPos = new Vec3(intakePos.getX() + 0.5, intakePos.getY() + 0.26, intakePos.getZ() + 0.5);
        Vec3 endPos = new Vec3(boothPos.getX() + 0.5, boothPos.getY() + 0.26, boothPos.getZ() + 0.5);

        double tMove = Math.min(1.0, (double) this.progressTicks / CONVEY_END);
        double curX = startPos.x + (endPos.x - startPos.x) * tMove;
        double curY = startPos.y + (endPos.y - startPos.y) * tMove;
        double curZ = startPos.z + (endPos.z - startPos.z) * tMove;

        subject.setDeltaMovement(Vec3.ZERO);
        subject.setNoGravity(true);
        subject.fallDistance = 0.0f;
        subject.teleportTo(curX, curY, curZ);

        this.subjectX = curX;
        this.subjectY = curY + Math.max(0.45, subject.getBbHeight() * 0.5);
        this.subjectZ = curZ;

        if (this.progressTicks < BEAM_START) {
            this.stage = STAGE_CONVEYING;
            if (this.progressTicks % 8 == 0) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, curX, curY + 0.1, curZ, 3, 0.2, 0.05, 0.2, 0.02);
                sl.playSound(null, BlockPos.containing(curX, curY, curZ), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.25f, 1.8f);
            }
        } else if (this.progressTicks < DISSOLVE_START) {
            this.stage = STAGE_BEAM;
            float squeezeT = Math.min(1.0f, (this.progressTicks - BEAM_START) / (float) Math.max(1, DISSOLVE_START - BEAM_START));
            double jitterX = Math.sin(this.progressTicks * 2.4) * 0.028 * squeezeT;
            double jitterZ = Math.cos(this.progressTicks * 2.1) * 0.028 * squeezeT;
            subject.teleportTo(curX + jitterX, curY, curZ + jitterZ);
            if (this.progressTicks % 4 == 0) {
                float widthScale = Math.max(0.18f, 1.0f - 0.82f * squeezeT);
                float heightScale = squeezeT < 0.55f
                        ? (1.0f + 0.10f * (squeezeT / 0.55f))
                        : (1.10f - 0.45f * ((squeezeT - 0.55f) / 0.45f));
                applyPehkuiSqueeze(subject, widthScale, heightScale, 5);
                DustParticleOptions dust = new DustParticleOptions(this.accentColor & 0x00FFFFFF, 1.05f);
                sl.sendParticles(dust, this.subjectX, this.subjectY, this.subjectZ, 7, 0.26, 0.35, 0.26, 0.02);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.subjectX, this.subjectY, this.subjectZ, 4, 0.22, 0.32, 0.22, 0.04);
            }
            if (this.progressTicks == BEAM_START) {
                sl.playSound(null, boothPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.75f, 1.35f);
            } else if ((this.progressTicks - BEAM_START) % 14 == 0) {
                float pitch = 0.65f + squeezeT * 0.65f;
                sl.playSound(null, boothPos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.55f, pitch);
            }
        } else {
            this.stage = STAGE_DISSOLVING;
            if (!this.shrinkApplied) {
                this.shrinkApplied = true;
                applyPehkuiScale(subject, 0.06f, TOTAL_TICKS - DISSOLVE_START - 3);
                sl.playSound(null, boothPos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.9f, 1.6f);
            }
            if (this.progressTicks % 3 == 0) {
                DustParticleOptions dust = new DustParticleOptions(this.accentColor & 0x00FFFFFF, 1.25f);
                sl.sendParticles(dust, boothPos.getX() + 0.5, boothPos.getY() + 0.9, boothPos.getZ() + 0.5, 14, 0.32, 0.55, 0.32, 0.03);
                sl.sendParticles(ParticleTypes.END_ROD, boothPos.getX() + 0.5, boothPos.getY() + 0.5, boothPos.getZ() + 0.5, 4, 0.25, 0.45, 0.25, 0.04);
                sl.sendParticles(ParticleTypes.CLOUD, boothPos.getX() + 0.5, boothPos.getY() + 1.2, boothPos.getZ() + 0.5, 2, 0.22, 0.25, 0.22, 0.01);
            }
        }

        if (this.progressTicks % 2 == 0) {
            syncUpdate();
        }

        if (this.progressTicks >= TOTAL_TICKS) {
            completeDissolution(sl, subject, boothPos);
        }
    }

    private boolean canAcceptSubject(LivingEntity entity) {
        if (!entity.isAlive() || entity.isRemoved()) {
            return false;
        }
        if (entity instanceof ServerPlayer sp) {
            return !sp.isCreative() && !sp.isSpectator() && !MorphManager.isSubjectActive(sp.getUUID());
        }
        return !MorphManager.isSubjectActive(entity.getUUID());
    }

    private void startSequence(ServerLevel sl, LivingEntity subject, BlockPos gatePos) {
        this.activeSubjectUuid = subject.getUUID();
        this.stage = STAGE_CONVEYING;
        this.progressTicks = 0;
        this.shrinkApplied = false;
        this.estimatedYield = computeYield(subject);
        if (subject instanceof ServerPlayer) {
            this.accentColor = 0xFFEF4444;
        } else {
            Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(subject.getType());
            String variant = MobCompatRegistry.extractVariant(subject);
            CompoundTag extra = MobCompatRegistry.extractExtraData(subject);
            this.accentColor = MobCompatRegistry.resolveAccentColor(mobId, variant, extra);
        }
        this.subjectX = gatePos.getX() + 0.5;
        this.subjectY = gatePos.getY() + 0.75;
        this.subjectZ = gatePos.getZ() + 0.5;
        sl.playSound(null, gatePos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.75f, 1.35f);
        setChanged();
        syncUpdate();
    }

    private void completeDissolution(ServerLevel sl, LivingEntity subject, BlockPos boothPos) {
        resetPehkui(subject);
        subject.setNoGravity(false);

        DnaVialComponent pureComponent = buildPureComponent(sl, subject);
        int targetYield = computeYield(subject);
        int freeOut = countFreeOutputSlots();
        int availableIn = countInputVials();
        int produceCount = Math.min(targetYield, Math.min(freeOut, availableIn));

        if (produceCount > 0 && pureComponent != null) {
            int consumed = consumeInputVials(produceCount, pureComponent);
            for (int i = 0; i < consumed; i++) {
                ItemStack pureVial = new ItemStack(BioSpliceRegistries.DNA_VIAL);
                pureVial.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, pureComponent);
                insertIntoOutput(pureVial);
            }
        }

        DustParticleOptions dust = new DustParticleOptions(this.accentColor & 0x00FFFFFF, 1.45f);
        sl.sendParticles(dust, boothPos.getX() + 0.5, boothPos.getY() + 0.9, boothPos.getZ() + 0.5, 36, 0.38, 0.55, 0.38, 0.05);
        sl.sendParticles(ParticleTypes.CLOUD, boothPos.getX() + 0.5, boothPos.getY() + 1.0, boothPos.getZ() + 0.5, 22, 0.35, 0.45, 0.35, 0.03);
        sl.sendParticles(ParticleTypes.END_ROD, boothPos.getX() + 0.5, boothPos.getY() + 0.9, boothPos.getZ() + 0.5, 18, 0.3, 0.5, 0.3, 0.06);
        sl.playSound(null, boothPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.85f, 1.35f);
        sl.playSound(null, worldPosition, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.85f, 1.15f);

        clearActiveState();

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
        if (this.activeSubjectUuid != null) {
            Entity e = sl.getEntity(this.activeSubjectUuid);
            if (e != null) {
                resetPehkui(e);
                e.setNoGravity(false);
            }
        }
        clearActiveState();
    }

    private void clearActiveState() {
        this.activeSubjectUuid = null;
        this.stage = STAGE_IDLE;
        this.progressTicks = 0;
        this.estimatedYield = 0;
        this.shrinkApplied = false;
        setChanged();
        syncUpdate();
    }

    private DnaVialComponent buildPureComponent(ServerLevel sl, LivingEntity subject) {
        if (subject instanceof ServerPlayer sp) {
            return DnaVialComponent.playerBlood(
                    sp.getStringUUID(),
                    sp.getName().getString(),
                    DnaVialComponent.PLAYER_TARGET_90 * 3.0,
                    sl.getGameTime()
            );
        }
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(subject.getType());
        double target90 = MobCompatRegistry.resolveTarget90(mobId);
        String variant = MobCompatRegistry.extractVariant(subject);
        CompoundTag extra = MobCompatRegistry.extractExtraData(subject);
        return DnaVialComponent.fromEntity(subject, target90 * 3.0, variant, extra);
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

    private int consumeInputVials(int needed, DnaVialComponent targetComp) {
        int consumed = 0;
        for (int i = 0; i < INPUT_SLOTS && consumed < needed; i++) {
            ItemStack s = items.get(i);
            if (s.is(BioSpliceRegistries.DNA_VIAL)) {
                DnaVialComponent comp = s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                if (comp != null && comp.purity() < 100 && comp.mobId().equals(targetComp.mobId())) {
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
    public int getStage() { return stage; }
    public float getProgressRatio() { return Math.min(1.0f, (float) progressTicks / TOTAL_TICKS); }
    public float getSqueezeProgress() {
        if (stage == STAGE_BEAM) {
            return Math.max(0.0f, Math.min(1.0f, (progressTicks - BEAM_START) / (float) Math.max(1, DISSOLVE_START - BEAM_START)));
        }
        if (stage == STAGE_DISSOLVING) {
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
        output.putInt("stage", stage);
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
        this.stage = input.getIntOr("stage", STAGE_IDLE);
        this.progressTicks = input.getIntOr("progress", 0);
        this.estimatedYield = input.getIntOr("est_yield", 0);
        this.accentColor = input.getIntOr("accent_color", 0xFF22D3EE);
        this.subjectX = input.getDoubleOr("subj_x", worldPosition.getX() + 0.5);
        this.subjectY = input.getDoubleOr("subj_y", worldPosition.getY() + 0.75);
        this.subjectZ = input.getDoubleOr("subj_z", worldPosition.getZ() + 0.5);
        this.leftArmPos = input.getBooleanOr("has_left_arm", false) ? BlockPos.of(input.getLongOr("left_arm", 0L)) : null;
        this.rightArmPos = input.getBooleanOr("has_right_arm", false) ? BlockPos.of(input.getLongOr("right_arm", 0L)) : null;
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
