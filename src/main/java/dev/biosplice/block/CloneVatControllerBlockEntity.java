package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.dna.AvatarTarget;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.identity.SkinUplinkService;
import dev.biosplice.menu.CloneVatMenu;
import dev.biosplice.network.CloneVatActionPayload;
import dev.biosplice.network.CloneVatSynthesizePayload;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import dev.biosplice.vat.CloneVatResources;
import dev.biosplice.vat.CloneVatStage;
import dev.biosplice.vat.CloneVatState;
import dev.biosplice.vat.CloneVatStructureValidator;
import dev.biosplice.vat.CloneVatTimeline;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;


public final class CloneVatControllerBlockEntity extends BioContainerBlockEntity implements LockedStructureController {
    public sealed interface LysisTransferResult permits LysisTransferResult.Complete, LysisTransferResult.Partial, LysisTransferResult.Blocked {
        record Complete(int filledVials) implements LysisTransferResult {}
        record Partial(int filledVials, int remainingVials) implements LysisTransferResult {}
        record Blocked(String reason) implements LysisTransferResult {}
    }

    public static final int LYSIS_DURATION_TICKS = 80;
    private static final long SYNTHESIZE_COOLDOWN_TICKS = 20L;
    private static final int[] INPUT_SLOTS = new int[]{0, 2, 3};
    private static final int[] OUTPUT_SLOTS = new int[]{1, 3};

    private CloneVatState vatState = CloneVatState.AcceptingInput.EMPTY;

    private boolean formed;
    private CloneVatStructureValidator.Status structureStatus = CloneVatStructureValidator.Status.MISSING_BASE;
    private GlobalBioLinkValidator.NodeSlot cachedUplinkDish = GlobalBioLinkValidator.NodeSlot.Missing.INSTANCE;
    private BioLinkStatus uplinkStatus = BioLinkStatus.MISSING_ROUTER;
    private int glassTintRgb = 0x38BDF8;
    private final Map<BlockPos, String> savedGlassBlocks = new HashMap<>();

    private boolean babyMode;
    private boolean autoSpin;
    private int targetYawDegrees;

    private sealed interface RequesterRef permits RequesterRef.None, RequesterRef.PlayerRef {
        record None() implements RequesterRef {
            static final None INSTANCE = new None();
        }
        record PlayerRef(UUID playerId) implements RequesterRef {}
    }

    private sealed interface DnaExtraction permits DnaExtraction.Missing, DnaExtraction.Ready {
        record Missing() implements DnaExtraction {
            static final Missing INSTANCE = new Missing();
        }
        record Ready(DnaVialComponent component) implements DnaExtraction {}
    }

    private sealed interface ExtractorPath permits ExtractorPath.None, ExtractorPath.Found {
        record None() implements ExtractorPath {
            static final None INSTANCE = new None();
        }
        record Found(List<BlockPos> blocks) implements ExtractorPath {}
    }

    private RequesterRef requester = RequesterRef.None.INSTANCE;

    private boolean lookupInFlight;
    private long lookupToken;
    private long lastLookupTick = Long.MIN_VALUE;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> bones();
                case 1 -> meatUnits();
                case 2 -> bloodSamples();
                case 3 -> waterBuckets();
                case 4 -> stage().id();
                case 5 -> progressPercent();
                case 6 -> formed ? 1 : 0;
                case 7 -> structureStatus.ordinal();
                case 8 -> babyMode ? 1 : 0;
                case 9 -> autoSpin ? 1 : 0;
                case 10 -> targetYawDegrees;
                case 11 -> (worldPosition.getX() >>> 16) & 0xFFFF;
                case 12 -> worldPosition.getX() & 0xFFFF;
                case 13 -> worldPosition.getY();
                case 14 -> (worldPosition.getZ() >>> 16) & 0xFFFF;
                case 15 -> worldPosition.getZ() & 0xFFFF;
                case 16 -> uplinkStatus.id();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 17;
        }
    };

    public CloneVatControllerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.CLONE_VAT_CONTROLLER_BE, pos, state, 4);
    }

    public CloneVatState vatState() {
        return vatState;
    }

    public int bones() {
        return vatState instanceof CloneVatState.AcceptingInput input ? input.bones() : 0;
    }

    public int meatUnits() {
        return vatState instanceof CloneVatState.AcceptingInput input ? input.meatUnits() : 0;
    }

    public int bloodSamples() {
        return vatState instanceof CloneVatState.AcceptingInput input ? input.bloodSamples() : 0;
    }

    public boolean addPipedBlood(int amount) {
        if (amount <= 0 || !(this.vatState instanceof CloneVatState.AcceptingInput input)) {
            return false;
        }
        if (input.bloodSamples() >= CloneVatResources.REQUIRED_BLOOD_SAMPLES) {
            return false;
        }
        this.vatState = input.withBloodSamples(input.bloodSamples() + amount);
        setChanged();
        syncUpdate();
        return true;
    }

    public int waterBuckets() {
        return vatState instanceof CloneVatState.AcceptingInput input ? input.waterBuckets() : 0;
    }

    public boolean isFormed() {
        return formed;
    }

    public CloneVatStructureValidator.Status structureStatus() {
        return structureStatus;
    }

    public int glassTintRgb() {
        return glassTintRgb;
    }

    public CloneVatStage stage() {
        return vatState.stage();
    }

    public int progressTicks() {
        return vatState.progressTicks();
    }

    public int totalTicks() {
        return Math.max(1, vatState.totalTicks());
    }

    public int lysisTicks() {
        return vatState.lysisTicks();
    }

    public float lysisProgress() {
        if (!(vatState instanceof CloneVatState.Lysing lysing)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, lysing.lysisTicks() / (float) LYSIS_DURATION_TICKS));
    }

    public int progressPercent() {
        return switch (vatState) {
            case CloneVatState.AcceptingInput ignored -> 0;
            case CloneVatState.Synthesizing s -> Math.min(100, (s.progressTicks() * 100) / Math.max(1, s.totalTicks()));
            case CloneVatState.Suspended ignored -> 100;
            case CloneVatState.Lysing l -> Math.min(100, (l.lysisTicks() * 100) / LYSIS_DURATION_TICKS);
        };
    }

    public boolean isBabyMode() {
        return babyMode;
    }

    public boolean isAutoSpin() {
        return autoSpin;
    }

    public int targetYawDegrees() {
        return targetYawDegrees;
    }

    public String activeSubjectName() {
        return vatState.activeSubject().subjectName();
    }

    public String activeSkinSource() {
        return vatState.activeSubject().skinSource();
    }

    public CloneVatState.SubjectAppearance activeAppearance() {
        return vatState.activeSubject().appearance();
    }

    public boolean activeSlim() {
        return vatState.activeSubject().slim();
    }

    public boolean activeBabyMode() {
        return vatState instanceof CloneVatState.AcceptingInput ? babyMode : vatState.activeSubject().babyMode();
    }

    public Direction facing() {
        BlockState state = getBlockState();
        return state.hasProperty(CloneVatControllerBlock.FACING)
                ? state.getValue(CloneVatControllerBlock.FACING)
                : Direction.NORTH;
    }

    public BlockPos centerBasePos() {
        return CloneVatStructureValidator.computeCenterBase(this.worldPosition, facing());
    }

    public boolean hasAllResources() {
        return vatState instanceof CloneVatState.AcceptingInput input && input.hasAllResources();
    }

    public boolean insertEmptyVial(ItemStack source) {
        if (source.isEmpty() || !source.is(BioSpliceRegistries.EMPTY_VIAL)) {
            return false;
        }
        ItemStack slot = items.get(0);
        if (slot.isEmpty()) {
            int move = Math.min(source.getCount(), CloneVatResources.OUTPUT_VIAL_COUNT);
            items.set(0, source.split(move));
            setChanged();
            syncUpdate();
            return true;
        }
        if (slot.is(BioSpliceRegistries.EMPTY_VIAL) && slot.getCount() < CloneVatResources.OUTPUT_VIAL_COUNT) {
            int space = CloneVatResources.OUTPUT_VIAL_COUNT - slot.getCount();
            int move = Math.min(source.getCount(), space);
            slot.grow(move);
            source.shrink(move);
            setChanged();
            syncUpdate();
            return true;
        }
        return false;
    }

    public boolean insertGoldenDandelion(ItemStack source) {
        if (!(this.vatState instanceof CloneVatState.AcceptingInput) || !babyMode
                || source.isEmpty() || !source.is(Items.GOLDEN_DANDELION)) {
            return false;
        }
        if (!items.get(2).isEmpty()) {
            return false;
        }
        items.set(2, source.split(1));
        setChanged();
        syncUpdate();
        return true;
    }

    public boolean hasRoomForIngredient(ItemStack stack) {
        if (stack.isEmpty() || !(this.vatState instanceof CloneVatState.AcceptingInput input)) {
            return false;
        }
        if (CloneVatResources.boneUnitsForStack(stack) > 0) {
            return input.bones() < CloneVatResources.REQUIRED_BONES;
        }
        if (CloneVatResources.meatUnitsForStack(stack) > 0) {
            return input.meatUnits() < CloneVatResources.REQUIRED_MEAT_UNITS;
        }
        if (CloneVatResources.isBloodItem(stack)) {
            return input.bloodSamples() < CloneVatResources.REQUIRED_BLOOD_SAMPLES;
        }
        if (CloneVatResources.isSalineInput(stack)) {
            return input.waterBuckets() < CloneVatResources.REQUIRED_WATER_BUCKETS;
        }
        return false;
    }

    public boolean feedIngredient(ItemStack stack) {
        if (stack.isEmpty() || !(this.vatState instanceof CloneVatState.AcceptingInput input)) {
            return false;
        }
        int boneYield = CloneVatResources.boneUnitsForStack(stack);
        if (boneYield > 0 && input.bones() < CloneVatResources.REQUIRED_BONES) {
            stack.shrink(1);
            this.vatState = input.withBones(input.bones() + boneYield);
            onIngredientAccepted(SoundEvents.BONE_BLOCK_PLACE, 1.15f);
            return true;
        }
        int meatYield = CloneVatResources.meatUnitsForStack(stack);
        if (meatYield > 0 && input.meatUnits() < CloneVatResources.REQUIRED_MEAT_UNITS) {
            stack.shrink(1);
            this.vatState = input.withMeatUnits(input.meatUnits() + meatYield);
            onIngredientAccepted(SoundEvents.BREWING_STAND_BREW, 1.25f);
            return true;
        }
        if (CloneVatResources.isBloodItem(stack) && input.bloodSamples() < CloneVatResources.REQUIRED_BLOOD_SAMPLES) {
            stack.shrink(1);
            this.vatState = input.withBloodSamples(input.bloodSamples() + 1);
            onIngredientAccepted(SoundEvents.BOTTLE_EMPTY, 0.9f);
            return true;
        }
        if (CloneVatResources.isSalineInput(stack) && input.waterBuckets() < CloneVatResources.REQUIRED_WATER_BUCKETS) {
            boolean wasWaterBucket = CloneVatResources.isWaterBucket(stack);
            stack.shrink(1);
            this.vatState = input.withWaterBuckets(input.waterBuckets() + 1);
            onIngredientAccepted(wasWaterBucket ? SoundEvents.BUCKET_EMPTY : SoundEvents.BOTTLE_EMPTY, 1.05f);
            return true;
        }
        return false;
    }

    private void onIngredientAccepted(net.minecraft.sounds.SoundEvent sound, float pitch) {
        setChanged();
        syncUpdate();
        if (this.level instanceof ServerLevel sl) {
            BlockPos center = centerBasePos();
            playVatSound(sl, sound, 0.45f, pitch);
            BioSpliceParticles.send(sl, ParticleTypes.HAPPY_VILLAGER,
                    center.getX() + 0.5, center.getY() + 1.5, center.getZ() + 0.5,
                    4, 0.25, 0.25, 0.25, 0.01);
        }
    }

    public void refreshStructure() {
        if (!(this.level instanceof Level)) {
            return;
        }
        boolean changed = false;
        if (!(this.formed && this.structureStatus.isValid())) {
            CloneVatStructureValidator.ValidationResult result =
                    CloneVatStructureValidator.validateWorld(this.level, this.worldPosition, facing());
            if (this.structureStatus != result.status()) {
                this.structureStatus = result.status();
                changed = true;
            }
            if (result.isValid() && !this.formed) {
                this.glassTintRgb = result.glassTintRgb();
                changed = true;
            }
        }
        BioLinkStatus nextUplink;
        if (this.formed
                && this.uplinkStatus.isValid()
                && this.cachedUplinkDish instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos dishPos)
                && this.level.isLoaded(dishPos)
                && this.level.getBlockState(dishPos).getBlock() instanceof UplinkDishBlock
                && UplinkDishBlock.hasSkyAccess(this.level, dishPos)) {
            nextUplink = BioLinkStatus.VALID;
        } else {
            GlobalBioLinkValidator.ValidationResult uplinkResult =
                    GlobalBioLinkValidator.validateUplinkOnly(this.level, this.worldPosition);
            nextUplink = uplinkResult.status();
            this.cachedUplinkDish = uplinkResult.dish();
        }
        if (this.uplinkStatus != nextUplink) {
            this.uplinkStatus = nextUplink;
            changed = true;
        }
        if (changed) {
            setChanged();
            syncUpdate();
        }
    }

    @Override
    public AssemblyKind assemblyKind() {
        return AssemblyKind.CLONE_VAT;
    }

    @Override
    public BlockPos structureControllerPos() {
        return this.worldPosition;
    }

    @Override
    public UnlockCheck checkCanUnlock(ServerLevel serverLevel) {
        if (this.vatState instanceof CloneVatState.Synthesizing || this.vatState instanceof CloneVatState.Lysing || this.lookupInFlight) {
            return new UnlockCheck.Blocked("Wait for the active cycle to finish before unlocking.");
        }
        if (this.vatState instanceof CloneVatState.Suspended) {
            return new UnlockCheck.Blocked("Lyse the suspended clone before unlocking.", ChatFormatting.YELLOW);
        }
        return new UnlockCheck.Allowed();
    }

    @Override
    public LockValidation validateForLock(ServerLevel serverLevel) {
        CloneVatStructureValidator.ValidationResult validation =
                CloneVatStructureValidator.validateWorld(serverLevel, this.worldPosition, facing());
        if (!validation.isValid()) {
            return new LockValidation.Invalid(shortSealLabel(validation.status()), validation.errorPositions());
        }
        GlobalBioLinkValidator.ValidationResult uplink = GlobalBioLinkValidator.validateUplinkOnly(serverLevel, this.worldPosition);
        if (!uplink.valid()) {
            BlockPos errPos = uplink.dish() instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos dp) ? dp : this.worldPosition;
            return new LockValidation.Invalid(uplink.status().displayText(), List.of(errPos));
        }
        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> shell = new HashSet<>();
        exclusive.add(this.worldPosition.immutable());
        for (BlockPos intake : validation.intakeBlocks()) exclusive.add(intake.immutable());
        for (BlockPos glassPos : validation.glassWallBlocks()) exclusive.add(glassPos.immutable());
        for (BlockPos uplinkPos : validation.uplinkBlocks()) exclusive.add(uplinkPos.immutable());
        if (uplink.router() instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos rp)) exclusive.add(rp.immutable());
        if (uplink.dish() instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos dp)) exclusive.add(dp.immutable());
        for (BlockPos basePos : validation.baseBlocks()) {
            if (!exclusive.contains(basePos)) {
                Block b = serverLevel.getBlockState(basePos).getBlock();
                if (AssemblyLockManager.isSharedShellBlock(b)) shell.add(basePos.immutable());
                else exclusive.add(basePos.immutable());
            }
        }
        for (BlockPos capPos : validation.capBlocks()) {
            Block b = serverLevel.getBlockState(capPos).getBlock();
            if (AssemblyLockManager.isSharedShellBlock(b)) shell.add(capPos.immutable());
            else exclusive.add(capPos.immutable());
        }
        return new LockValidation.Ready(exclusive, shell);
    }

    @Override
    public InteractionResult toggleHammerLock(ServerLevel serverLevel, ServerPlayer player) {
        if (this.formed || AssemblyLockManager.isAssemblyLocked(serverLevel, this.worldPosition)) {
            if (this.vatState instanceof CloneVatState.Synthesizing || this.vatState instanceof CloneVatState.Lysing || this.lookupInFlight) {
                player.sendOverlayMessage(Component.literal("Wait for the active cycle to finish before unlocking.").withStyle(ChatFormatting.RED));
                playVatSound(serverLevel, SoundEvents.VILLAGER_NO, 0.8f, 0.9f);
                return InteractionResult.FAIL;
            }
            if (this.vatState instanceof CloneVatState.Suspended) {
                player.sendOverlayMessage(Component.literal("Lyse the suspended clone before unlocking.").withStyle(ChatFormatting.YELLOW));
                playVatSound(serverLevel, SoundEvents.VILLAGER_NO, 0.8f, 0.9f);
                return InteractionResult.FAIL;
            }
            restoreGlassWalls(serverLevel);
            AssemblyLockManager.unlock(serverLevel, this.worldPosition);
            this.formed = false;
            this.cachedUplinkDish = GlobalBioLinkValidator.NodeSlot.Missing.INSTANCE;
            refreshStructure();
            setChanged();
            syncUpdate();
            player.sendOverlayMessage(Component.literal("Bio-Replicator assembly unlocked").withStyle(ChatFormatting.AQUA));
            playVatSound(serverLevel, SoundEvents.IRON_TRAPDOOR_OPEN, 0.9f, 1.15f);
            BlockPos center = centerBasePos();
            BioSpliceParticles.send(serverLevel, ParticleTypes.CLOUD,
                    center.getX() + 0.5, center.getY() + 2.0, center.getZ() + 0.5,
                    16, 0.7, 0.9, 0.7, 0.02);
            return InteractionResult.SUCCESS;
        }

        CloneVatStructureValidator.ValidationResult validation =
                CloneVatStructureValidator.validateWorld(serverLevel, this.worldPosition, facing());
        this.structureStatus = validation.status();
        if (!validation.isValid()) {
            player.sendOverlayMessage(Component.literal("Cannot form Bio-Replicator: " + shortSealLabel(validation.status())).withStyle(ChatFormatting.RED));
            player.sendSystemMessage(Component.literal("[Bio-Replicator] " + validation.status().message()).withStyle(ChatFormatting.RED));
            playVatSound(serverLevel, SoundEvents.VILLAGER_NO, 0.85f, 0.8f);
            DustParticleOptions red = new DustParticleOptions(0xFF2222, 1.4f);
            for (BlockPos err : validation.errorPositions()) {
                BioSpliceParticles.send(serverLevel, red, err.getX() + 0.5, err.getY() + 0.5, err.getZ() + 0.5, 8, 0.25, 0.25, 0.25, 0.01);
            }
            setChanged();
            syncUpdate();
            return InteractionResult.FAIL;
        }

        GlobalBioLinkValidator.ValidationResult uplink = GlobalBioLinkValidator.validateUplinkOnly(serverLevel, this.worldPosition);
        this.uplinkStatus = uplink.status();
        if (!uplink.valid()) {
            player.sendOverlayMessage(Component.literal("Cannot form Bio-Replicator: " + uplink.status().displayText()).withStyle(ChatFormatting.RED));
            playVatSound(serverLevel, SoundEvents.VILLAGER_NO, 0.85f, 0.8f);
            BlockPos errPos = uplink.dish() instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos dp) ? dp : this.worldPosition;
            DustParticleOptions red = new DustParticleOptions(0xFF2222, 1.4f);
            BioSpliceParticles.send(serverLevel, red, errPos.getX() + 0.5, errPos.getY() + 0.5, errPos.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.01);
            setChanged();
            syncUpdate();
            return InteractionResult.FAIL;
        }

        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> shell = new HashSet<>();
        exclusive.add(this.worldPosition.immutable());
        for (BlockPos intake : validation.intakeBlocks()) {
            exclusive.add(intake.immutable());
        }
        for (BlockPos glassPos : validation.glassWallBlocks()) {
            exclusive.add(glassPos.immutable());
        }
        for (BlockPos uplinkPos : validation.uplinkBlocks()) {
            exclusive.add(uplinkPos.immutable());
        }
        if (uplink.router() instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos rp)) {
            exclusive.add(rp.immutable());
        }
        if (uplink.dish() instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos dp)) {
            exclusive.add(dp.immutable());
        }
        for (BlockPos basePos : validation.baseBlocks()) {
            if (!exclusive.contains(basePos)) {
                Block b = serverLevel.getBlockState(basePos).getBlock();
                if (AssemblyLockManager.isSharedShellBlock(b)) {
                    shell.add(basePos.immutable());
                } else {
                    exclusive.add(basePos.immutable());
                }
            }
        }
        for (BlockPos capPos : validation.capBlocks()) {
            Block b = serverLevel.getBlockState(capPos).getBlock();
            if (AssemblyLockManager.isSharedShellBlock(b)) {
                shell.add(capPos.immutable());
            } else {
                exclusive.add(capPos.immutable());
            }
        }

        AssemblyLockManager.LockResult lockResult = AssemblyLockManager.tryLock(
                serverLevel, "clone_vat", this.worldPosition, exclusive, shell);
        if (!lockResult.locked()) {
            player.sendOverlayMessage(Component.literal(lockResult.message()).withStyle(ChatFormatting.RED));
            playVatSound(serverLevel, SoundEvents.VILLAGER_NO, 0.85f, 0.8f);
            return InteractionResult.FAIL;
        }

        this.savedGlassBlocks.clear();
        this.glassTintRgb = validation.glassTintRgb();
        BlockState proxyState = BioSpliceRegistries.CLONE_VAT_GLASS_PROXY_BLOCK.defaultBlockState();
        for (BlockPos glassPos : validation.glassWallBlocks()) {
            Block currentBlock = serverLevel.getBlockState(glassPos).getBlock();
            Identifier blockId = BuiltInRegistries.BLOCK.getKey(currentBlock);
            this.savedGlassBlocks.put(glassPos.immutable(), blockId.toString());
            serverLevel.setBlock(glassPos, proxyState, Block.UPDATE_ALL);
        }

        this.formed = true;
        this.cachedUplinkDish = uplink.dish();
        setChanged();
        syncUpdate();
        player.sendOverlayMessage(Component.literal("Bio-Replicator assembly locked").withStyle(ChatFormatting.GREEN));
        playVatSound(serverLevel, SoundEvents.ANVIL_USE, 0.7f, 1.3f);
        BlockPos center = validation.centerBasePos();
        BioSpliceParticles.send(serverLevel, ParticleTypes.ELECTRIC_SPARK,
                center.getX() + 0.5, center.getY() + 2.0, center.getZ() + 0.5,
                24, 0.9, 1.1, 0.9, 0.04);
        return InteractionResult.SUCCESS;
    }

    private void restoreGlassWalls(ServerLevel serverLevel) {
        Iterator<Map.Entry<BlockPos, String>> it = this.savedGlassBlocks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, String> entry = it.next();
            BlockPos pos = entry.getKey();
            if (!serverLevel.isLoaded(pos)) {
                continue;
            }
            if (serverLevel.getBlockState(pos).is(BioSpliceRegistries.CLONE_VAT_GLASS_PROXY_BLOCK)) {
                Identifier id = Identifier.tryParse(entry.getValue());
                Block restored = id instanceof Identifier validId ? BuiltInRegistries.BLOCK.getValue(validId) : BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK;
                if (restored == Blocks.AIR) {
                    restored = BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK;
                }
                serverLevel.setBlock(pos, restored.defaultBlockState(), Block.UPDATE_ALL);
            }
            it.remove();
        }
    }

    public void handleAction(ServerPlayer player, CloneVatActionPayload payload) {
        switch (payload.action()) {
            case ROTATE_CW -> {
                this.targetYawDegrees = (this.targetYawDegrees + 45) % 360;
                setChanged();
                syncUpdate();
            }
            case ROTATE_CCW -> {
                this.targetYawDegrees = (this.targetYawDegrees + 315) % 360;
                setChanged();
                syncUpdate();
            }
            case TOGGLE_AUTO_SPIN -> {
                this.autoSpin = !this.autoSpin;
                setChanged();
                syncUpdate();
            }
            case TOGGLE_BABY_MODE -> {
                if (!(this.vatState instanceof CloneVatState.AcceptingInput) || this.lookupInFlight) {
                    return;
                }
                this.babyMode = !this.babyMode;
                if (!this.babyMode) {
                    ejectGoldenDandelion(player);
                }
                setChanged();
                syncUpdate();
            }
            case LYSE -> triggerLyse(player);
        }
    }

    private static String shortSealLabel(CloneVatStructureValidator.Status status) {
        return switch (status) {
            case VALID -> "Valid";
            case MISSING_BASE -> "Base incomplete";
            case MISSING_GLASS -> "Glass wall incomplete";
            case INTERIOR_BLOCKED -> "Interior blocked";
            case MISSING_CAP -> "Roof cap incomplete";
        };
    }

    private void playVatSound(ServerLevel sl, SoundEvent sound, float volume, float pitch) {
        WorldAudio.play(sl, this.worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private void refreshTubingNetwork() {
        if (this.level instanceof Level) {
            PerfusionTubingBlock.refreshConnectedNetwork(this.level, this.worldPosition);
        }
    }

    private void withRequester(ServerLevel sl, RequesterRef ref, Consumer<ServerPlayer> action) {
        if (ref instanceof RequesterRef.PlayerRef(UUID notifyId)) {
            ServerPlayer online = sl.getServer().getPlayerList().getPlayer(notifyId);
            if (online instanceof ServerPlayer) {
                action.accept(online);
            }
        }
    }

    private void triggerLyse(ServerPlayer player) {
        if (!this.formed || !(this.vatState instanceof CloneVatState.Suspended suspended)) {
            sendStatus(player, false, "No suspended clone ready to lyse.", "", "", false);
            return;
        }
        if (!(buildDnaComponent(suspended.subject()) instanceof DnaExtraction.Ready(DnaVialComponent probe))
                || !hasReadySampleExtractor(probe)) {
            sendStatus(player, false, "Connect a Sample Extractor loaded with Empty Bio-Vials via Perfusion Tubing first.", "", "", false);
            if (this.level instanceof ServerLevel sl) {
                playVatSound(sl, SoundEvents.VILLAGER_NO, 0.7f, 0.9f);
            }
            return;
        }
        this.vatState = suspended.beginLysis();
        this.requester = new RequesterRef.PlayerRef(player.getUUID());
        setChanged();
        syncUpdate();
        refreshTubingNetwork();
        if (this.level instanceof ServerLevel sl) {
            playVatSound(sl, SoundEvents.BEACON_DEACTIVATE, 0.7f, 1.35f);
        }
        CloneVatState.SubjectProfile subj = suspended.subject();
        sendStatus(player, true, "Lysing suspended clone...", subj.subjectName(), subj.skinSource(), subj.slim());
    }

    private void ejectGoldenDandelion(ServerPlayer player) {
        ItemStack dandelion = items.get(2);
        if (dandelion.isEmpty()) {
            return;
        }
        items.set(2, ItemStack.EMPTY);
        if (!player.getInventory().add(dandelion) && this.level instanceof Level) {
            Containers.dropItemStack(this.level, player.getX(), player.getY() + 0.5, player.getZ(), dandelion);
        }
    }

    public void serverTick() {
        if (!(this.level instanceof Level)) {
            return;
        }
        long gameTime = this.level.getGameTime();
        if (!this.formed && !this.savedGlassBlocks.isEmpty() && this.level instanceof ServerLevel sl && gameTime % 20 == 0) {
            int before = this.savedGlassBlocks.size();
            restoreGlassWalls(sl);
            if (this.savedGlassBlocks.size() != before) {
                setChanged();
            }
        }
        if ((gameTime + Math.floorMod(this.worldPosition.hashCode(), 60)) % 60 == 0) {
            refreshStructure();
        }
        switch (this.vatState) {
            case CloneVatState.Lysing lysing -> {
                if (!this.formed) {
                    resetActiveCycleState();
                    setChanged();
                    syncUpdate();
                    refreshTubingNetwork();
                    return;
                }
                CloneVatState.Lysing next = lysing.advance();
                this.vatState = next;
                if (this.level instanceof ServerLevel sl && next.lysisTicks() % 4 == 0) {
                    BlockPos center = centerBasePos();
                    double cx = center.getX() + 0.5;
                    double cy = center.getY() + 1.12 + lysisProgress() * 2.25;
                    double cz = center.getZ() + 0.5;
                    BioSpliceParticles.send(sl, new DustParticleOptions(0x22D3EE, 1.1f), cx, cy, cz, 8, 0.42, 0.08, 0.42, 0.03);
                    BioSpliceParticles.send(sl, ParticleTypes.GLOW, cx, cy, cz, 4, 0.32, 0.12, 0.32, 0.02);
                    setChanged();
                    syncUpdate();
                }
                if (next.lysisTicks() >= LYSIS_DURATION_TICKS) {
                    completeLysis(next);
                }
                return;
            }
            case CloneVatState.Suspended ignored -> {
                return;
            }
            case CloneVatState.AcceptingInput input -> {
                if (gameTime % 4 == 0) {
                    for (int n = 0; n < 4; n++) {
                        ItemStack feed = items.get(3);
                        if (feed.isEmpty()) {
                            break;
                        }
                        boolean wasWater = CloneVatResources.isWaterBucket(feed);
                        if (!feedIngredient(feed)) {
                            break;
                        }
                        if (feed.isEmpty()) {
                            items.set(3, wasWater ? new ItemStack(Items.BUCKET) : ItemStack.EMPTY);
                            break;
                        }
                        if (wasWater) {
                            break;
                        }
                    }
                }
                if (gameTime % 20 == 0 && this.vatState instanceof CloneVatState.AcceptingInput latest
                        && (latest.waterBuckets() < CloneVatResources.REQUIRED_WATER_BUCKETS
                        || latest.bloodSamples() < CloneVatResources.REQUIRED_BLOOD_SAMPLES)) {
                    pullConnectedSupplies(latest);
                }
                return;
            }
            case CloneVatState.Synthesizing synth -> {
                if (!this.formed) {
                    return;
                }
                int nextTicks = synth.progressTicks() + 1;
                CloneVatTimeline.Frame frame = CloneVatTimeline.evaluate(nextTicks, synth.totalTicks(), true, false);
                CloneVatStage nextPhase = frame.stage().isRunning() ? frame.stage() : synth.phase();
                boolean stageChanged = synth.phase() != nextPhase;
                CloneVatState.Synthesizing updated = synth.advance(nextTicks, nextPhase);
                this.vatState = updated;

                if (this.level instanceof ServerLevel sl) {
                    if (nextTicks % 10 == 0) {
                        BlockPos center = centerBasePos();
                        double cx = center.getX() + 0.5;
                        double cy = center.getY() + 1.1 + frame.printerRingHeight() * 2.4;
                        double cz = center.getZ() + 0.5;
                        if (nextPhase == CloneVatStage.FLESH_GROWTH) {
                            BioSpliceParticles.send(sl, new DustParticleOptions(0xC81E1E, 1.1f), cx, cy, cz, 5, 0.35, 0.2, 0.35, 0.01);
                        } else if (nextPhase == CloneVatStage.SKIN_SPREAD) {
                            BioSpliceParticles.send(sl, ParticleTypes.END_ROD, cx, cy, cz, 3, 0.3, 0.25, 0.3, 0.01);
                        } else {
                            BioSpliceParticles.send(sl, ParticleTypes.BUBBLE_POP, cx, cy, cz, 3, 0.3, 0.25, 0.3, 0.01);
                        }
                    }
                    if (stageChanged) {
                        playVatSound(sl, SoundEvents.BEACON_AMBIENT, 0.45f, nextPhase == CloneVatStage.SKIN_SPREAD ? 1.4f : 1.0f);
                        setChanged();
                        syncUpdate();
                    } else if (nextTicks % (nextPhase == CloneVatStage.SKIN_SPREAD ? 4 : 10) == 0) {
                        setChanged();
                        syncUpdate();
                    }
                }

                if (nextTicks >= updated.totalTicks()) {
                    completeSynthesis(updated);
                }
            }
        }
    }

    private void pullConnectedSupplies(CloneVatState.AcceptingInput input) {
        if (!(this.level instanceof Level)) {
            return;
        }
        BlockPos center = centerBasePos();
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> seeds = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        int radius = CloneVatStructureValidator.BASE_RADIUS;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                BlockPos base = center.offset(dx, 0, dz);
                visited.add(base);
                seeds.add(base);
                queue.add(base);
                BlockPos cap = center.offset(dx, CloneVatStructureValidator.CYLINDER_HEIGHT + 1, dz);
                visited.add(cap);
                seeds.add(cap);
                queue.add(cap);
            }
        }
        int pipeSteps = 0;
        while (!queue.isEmpty() && pipeSteps < 128) {
            BlockPos cur = queue.poll();
            if (!seeds.contains(cur)) {
                pipeSteps++;
            }
            for (Direction dir : Direction.values()) {
                if (!PipeNetwork.canTraverse(this.level, cur, dir)) {
                    continue;
                }
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !this.level.isLoaded(next)) {
                    continue;
                }
                if (input.waterBuckets() < CloneVatResources.REQUIRED_WATER_BUCKETS) {
                    if (this.level.getBlockEntity(next) instanceof PerfusionReservoirBlockEntity reservoir && reservoir.consumeSaline(1)) {
                        this.vatState = input.withWaterBuckets(input.waterBuckets() + 1);
                        setChanged();
                        syncUpdate();
                        return;
                    }
                    if (this.level.getBlockEntity(next) instanceof WaterDeionizerBlockEntity deionizer && deionizer.consumeSaline(1)) {
                        this.vatState = input.withWaterBuckets(input.waterBuckets() + 1);
                        setChanged();
                        syncUpdate();
                        return;
                    }
                    if (this.level.getBlockEntity(next) instanceof BioFluidPumpBlockEntity pump && pump.consumeWater(1)) {
                        this.vatState = input.withWaterBuckets(input.waterBuckets() + 1);
                        setChanged();
                        syncUpdate();
                        return;
                    }
                }
                if (input.bloodSamples() < CloneVatResources.REQUIRED_BLOOD_SAMPLES) {
                    if (this.level.getBlockEntity(next) instanceof PerfusionReservoirBlockEntity reservoir && reservoir.consumeBlood(1)) {
                        this.vatState = input.withBloodSamples(input.bloodSamples() + 1);
                        setChanged();
                        syncUpdate();
                        return;
                    }
                }
                Block b = this.level.getBlockState(next).getBlock();
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock
                        || b instanceof BioFluidPumpBlock || b instanceof WaterDeionizerBlock
                        || b instanceof PerfusionReservoirBlock) {
                    queue.add(next);
                }
            }
        }
    }

    public void handleSynthesizeRequest(ServerPlayer player, CloneVatSynthesizePayload payload) {
        if (!(this.level instanceof Level)) {
            return;
        }
        refreshStructure();
        if (!this.formed) {
            sendStatus(player, false, "Right-click this block with an Assembly Hammer to seal the vat.", "", "", false);
            return;
        }
        if (!(this.vatState instanceof CloneVatState.AcceptingInput input) || this.lookupInFlight) {
            sendStatus(player, false, this.vatState instanceof CloneVatState.Suspended
                    ? "Lyse the suspended clone before starting another."
                    : "A cycle is already active in this chamber.", "", "", false);
            return;
        }
        long nowTick = this.level.getGameTime();
        if (this.lastLookupTick != Long.MIN_VALUE && nowTick - this.lastLookupTick < SYNTHESIZE_COOLDOWN_TICKS) {
            sendStatus(player, false, "Please wait a second before trying again.", "", "", false);
            return;
        }
        if (input.bones() < CloneVatResources.REQUIRED_BONES) {
            sendStatus(player, false, "Need more Bones (" + input.bones() + "/" + CloneVatResources.REQUIRED_BONES + ").", "", "", false);
            return;
        }
        if (input.meatUnits() < CloneVatResources.REQUIRED_MEAT_UNITS) {
            sendStatus(player, false, "Need more Tissue (" + input.meatUnits() + "/" + CloneVatResources.REQUIRED_MEAT_UNITS + ").", "", "", false);
            return;
        }
        if (input.bloodSamples() < CloneVatResources.REQUIRED_BLOOD_SAMPLES) {
            sendStatus(player, false, "Need more Blood Samples (" + input.bloodSamples() + "/" + CloneVatResources.REQUIRED_BLOOD_SAMPLES + ").", "", "", false);
            return;
        }
        if (input.waterBuckets() < CloneVatResources.REQUIRED_WATER_BUCKETS) {
            sendStatus(player, false, "Need more Saline (" + (input.waterBuckets() * 1000) + "/" + (CloneVatResources.REQUIRED_WATER_BUCKETS * 1000) + " mL).", "", "", false);
            return;
        }

        this.lastLookupTick = nowTick;
        String cleanSubject = SubjectName.sanitize(payload.subjectName()).wireValue();
        MinecraftServer server = player.level().getServer();
        UUID playerId = player.getUUID();

        switch (payload.mode()) {
            case MOJANG -> {
                if (!this.uplinkStatus.isValid()) {
                    sendStatus(player, false, "Online skin lookup needs a Bio-Link Router and a sky-lit Uplink Dish (" + this.uplinkStatus.displayText() + ").", "", "", false);
                    return;
                }
                if (!MojangProfileResolver.isValidUsername(payload.input())) {
                    sendStatus(player, false, "That doesn't look like a valid Minecraft username.", "", "", false);
                    return;
                }
                this.lookupInFlight = true;
                long token = ++this.lookupToken;
                sendStatus(player, true, "Finding player skin...", "", "", false);
                SkinUplinkService.resolveMojangAsync(server, payload.input(), cleanSubject, outcome -> onSkinResolved(server, playerId, token, outcome));
            }
            case URL -> {
                if (!this.uplinkStatus.isValid()) {
                    sendStatus(player, false, "Link download needs a Bio-Link Router and a sky-lit Uplink Dish (" + this.uplinkStatus.displayText() + ").", "", "", false);
                    return;
                }
                String normalizedUrl;
                try {
                    normalizedUrl = MojangProfileResolver.validateSkinUrl(payload.input());
                } catch (IllegalArgumentException ex) {
                    sendStatus(player, false, "Invalid skin link: " + ex.getMessage(), "", "", false);
                    return;
                }
                this.lookupInFlight = true;
                long token = ++this.lookupToken;
                sendStatus(player, true, "Checking skin link...", "", "", false);
                SkinUplinkService.resolveUrlAsync(server, normalizedUrl, cleanSubject, payload.slim(), outcome -> onSkinResolved(server, playerId, token, outcome));
            }
            case LOCAL -> {
                if (payload.pngBytes().length == 0 || payload.pngBytes().length > SkinPngSanitizer.MAX_OUTPUT_BYTES) {
                    sendStatus(player, false, "Pick a valid PNG skin file first.", "", "", false);
                    return;
                }
                this.lookupInFlight = true;
                long token = ++this.lookupToken;
                sendStatus(player, true, "Loading skin file...", "", "", false);
                SkinUplinkService.resolveLocalAsync(server, payload.pngBytes(), cleanSubject, payload.slim(), outcome -> onSkinResolved(server, playerId, token, outcome));
            }
            case AVATAR -> {
                if (payload.avatarTarget().isEmpty()) {
                    sendStatus(player, false, "Select a local avatar first.", "", "", false);
                    return;
                }
                AvatarTarget target = payload.avatarTarget().get();
                String resolvedName = cleanSubject.isEmpty() ? target.ref().displayLabel() : cleanSubject;
                beginAvatarSynthesis(player, resolvedName, target, !cleanSubject.isEmpty());
            }
        }
    }

    private void onSkinResolved(MinecraftServer server, UUID playerId, long token, SkinUplinkService.Outcome outcome) {
        if (token != this.lookupToken) {
            return;
        }
        this.lookupInFlight = false;
        if (this.isRemoved() || !(this.level instanceof Level) || !this.level.isLoaded(this.worldPosition)) {
            return;
        }
        if (!(SkinUplinkService.findOnlinePlayer(server, playerId) instanceof SkinUplinkService.OnlinePlayerLookup.Online(ServerPlayer live))) {
            return;
        }
        switch (outcome) {
            case SkinUplinkService.Outcome.Failure(String err) ->
                    sendStatus(live, false, "Could not load skin: " + err, "", "", false);
            case SkinUplinkService.Outcome.Success(SkinUplinkService.ResolvedSkin r) ->
                    beginSynthesis(live, r.subjectName(), r.skinSource(), r.slim(), r.overrideName());
        }
    }

    private void beginSynthesis(ServerPlayer player, String subjectName, String skinSource, boolean slim, boolean overrideName) {
        beginSynthesisInternal(player, subjectName, new CloneVatState.SubjectAppearance.HumanSkin(skinSource, slim), overrideName);
    }

    private void beginAvatarSynthesis(ServerPlayer player, String subjectName, AvatarTarget avatarTarget, boolean overrideName) {
        beginSynthesisInternal(player, subjectName, new CloneVatState.SubjectAppearance.CustomAvatar(avatarTarget), overrideName);
    }

    private void beginSynthesisInternal(
            ServerPlayer player,
            String subjectName,
            CloneVatState.SubjectAppearance appearance,
            boolean overrideName
    ) {
        if (!(this.level instanceof Level) || !this.formed || !(this.vatState instanceof CloneVatState.AcceptingInput input) || !input.hasAllResources()) {
            return;
        }
        boolean lockBaby = false;
        if (this.babyMode) {
            ItemStack dandelion = items.get(2);
            if (dandelion.is(Items.GOLDEN_DANDELION)) {
                dandelion.shrink(1);
                if (dandelion.isEmpty()) {
                    items.set(2, ItemStack.EMPTY);
                }
                lockBaby = true;
            }
        }

        CloneVatState.SubjectProfile profile = new CloneVatState.SubjectProfile(
                subjectName, appearance, overrideName, this.babyMode, lockBaby);
        this.vatState = input.startSynthesis(profile, BioSpliceConfig.get().cloneVatDurationTicks());
        this.requester = new RequesterRef.PlayerRef(player.getUUID());
        setChanged();
        syncUpdate();

        if (this.level instanceof ServerLevel sl) {
            playVatSound(sl, SoundEvents.BEACON_ACTIVATE, 0.65f, 1.25f);
        }
        sendStatus(player, true, "Replicating " + subjectName + "...", subjectName, profile.skinSource(), profile.slim());
    }

    private void completeSynthesis(CloneVatState.Synthesizing synth) {
        CloneVatState.SubjectProfile subject = synth.subject();
        RequesterRef notifyRef = this.requester;

        this.vatState = synth.complete();
        this.requester = RequesterRef.None.INSTANCE;
        setChanged();
        syncUpdate();

        if (this.level instanceof ServerLevel sl) {
            playVatSound(sl, SoundEvents.BREWING_STAND_BREW, 0.85f, 1.2f);
            BlockPos center = centerBasePos();
            BioSpliceParticles.send(sl, ParticleTypes.GLOW,
                    center.getX() + 0.5, center.getY() + 2.0, center.getZ() + 0.5,
                    18, 0.45, 0.7, 0.45, 0.02);
            withRequester(sl, notifyRef, player -> sendStatus(player, true,
                    subject.subjectName() + " suspended in chamber — click Lyse to extract.",
                    subject.subjectName(), subject.skinSource(), subject.slim()));
        }
    }

    private static DnaExtraction buildDnaComponent(CloneVatState.SubjectProfile subject) {
        DnaLifeStage lifeStage = subject.babyMode()
                ? (subject.babyLocked() ? DnaLifeStage.BABY_LOCKED : DnaLifeStage.BABY)
                : DnaLifeStage.HUMAN;
        return switch (subject.appearance()) {
            case CloneVatState.SubjectAppearance.CustomAvatar custom -> new DnaExtraction.Ready(
                    DnaVialComponent.customAvatar(
                            custom.target(),
                            subject.subjectName(),
                            lifeStage
                    ));
            case CloneVatState.SubjectAppearance.HumanSkin human -> human.skinSource().isEmpty()
                    ? DnaExtraction.Missing.INSTANCE
                    : new DnaExtraction.Ready(DnaVialComponent.externalPlayer(
                            subject.subjectName().isEmpty() ? "Clone" : subject.subjectName(),
                            human.skinSource(),
                            human.slim(),
                            subject.overrideName(),
                            lifeStage
                    ));
        };
    }

    private void completeLysis(CloneVatState.Lysing lysing) {
        RequesterRef notifyRef = this.requester;
        CloneVatState.SubjectProfile subject = lysing.subject();
        String label = subject.subjectName().isEmpty() ? "clone" : subject.subjectName();
        int needed = lysing.remainingLysateVials();

        LysisTransferResult result = switch (buildDnaComponent(subject)) {
            case DnaExtraction.Missing _ -> new LysisTransferResult.Blocked("Clone genetic data missing.");
            case DnaExtraction.Ready(DnaVialComponent component) -> transferLysateToSampleExtractor(component, needed);
        };
        switch (result) {
            case LysisTransferResult.Complete(int filled) -> {
                this.vatState = lysing.finish();
                this.requester = RequesterRef.None.INSTANCE;
                setChanged();
                syncUpdate();
                refreshTubingNetwork();
                notifyLysisOutcome(notifyRef, true,
                        "Lysed " + label + " — filled " + filled + "x DNA Vials in Sample Extractor.",
                        SoundEvents.BREWING_STAND_BREW, 1.4f, true);
            }
            case LysisTransferResult.Partial(int filled, int remaining) -> {
                this.vatState = lysing.revertWithRemaining(remaining);
                this.requester = RequesterRef.None.INSTANCE;
                setChanged();
                syncUpdate();
                refreshTubingNetwork();
                notifyLysisOutcome(notifyRef, true,
                        "Filled " + filled + "x DNA Vials — " + remaining + "x lysate remaining. Load more Empty Bio-Vials and Lyse again.",
                        SoundEvents.BREWING_STAND_BREW, 1.15f, false);
            }
            case LysisTransferResult.Blocked(String reason) -> {
                this.vatState = lysing.revertWithRemaining(needed);
                this.requester = RequesterRef.None.INSTANCE;
                setChanged();
                syncUpdate();
                refreshTubingNetwork();
                notifyLysisOutcome(notifyRef, false, reason, SoundEvents.VILLAGER_NO, 0.9f, false);
            }
        }
    }

    private void resetActiveCycleState() {
        this.vatState = CloneVatState.AcceptingInput.EMPTY;
        this.requester = RequesterRef.None.INSTANCE;
    }

    private void notifyLysisOutcome(RequesterRef notifyRef, boolean success, String msg, net.minecraft.sounds.SoundEvent sound, float pitch, boolean emitEndRod) {
        if (this.level instanceof ServerLevel sl) {
            playVatSound(sl, sound, 0.85f, pitch);
            if (emitEndRod) {
                BlockPos center = centerBasePos();
                BioSpliceParticles.send(sl, ParticleTypes.END_ROD,
                        center.getX() + 0.5, center.getY() + 2.6, center.getZ() + 0.5,
                        14, 0.4, 0.35, 0.4, 0.02);
            }
            withRequester(sl, notifyRef, player -> sendStatus(player, success, msg, "", "", false));
        }
    }

    private boolean hasReadySampleExtractor(DnaVialComponent component) {
        return findReadySampleExtractorPath(component) instanceof ExtractorPath.Found;
    }

    private LysisTransferResult transferLysateToSampleExtractor(DnaVialComponent component, int maxVials) {
        if (!(this.level instanceof Level)) {
            return new LysisTransferResult.Blocked("Chamber level unavailable.");
        }
        int totalFilled = 0;
        int remaining = maxVials;
        while (remaining > 0) {
            if (!(findReadySampleExtractorPath(component) instanceof ExtractorPath.Found(List<BlockPos> path)) || path.isEmpty()) {
                break;
            }
            BlockPos extractorPos = path.get(path.size() - 1);
            if (!(this.level.getBlockEntity(extractorPos) instanceof SampleExtractorBlockEntity extractor)) {
                break;
            }
            int filled = extractor.receiveLysate(component, remaining);
            if (filled <= 0) {
                break;
            }
            totalFilled += filled;
            remaining -= filled;
            if (this.level instanceof ServerLevel sl) {
                BioSpliceParticles.send(sl, new DustParticleOptions(0x22D3EE, 1.15f),
                        extractorPos.getX() + 0.5, extractorPos.getY() + 0.85, extractorPos.getZ() + 0.5,
                        12, 0.25, 0.2, 0.25, 0.02);
            }
        }
        if (totalFilled <= 0) {
            return new LysisTransferResult.Blocked("Connect a Sample Extractor loaded with Empty Bio-Vials via Perfusion Tubing.");
        }
        if (remaining > 0) {
            return new LysisTransferResult.Partial(totalFilled, remaining);
        }
        return new LysisTransferResult.Complete(totalFilled);
    }

    private ExtractorPath findReadySampleExtractorPath(DnaVialComponent component) {
        if (!(this.level instanceof Level)) {
            return ExtractorPath.None.INSTANCE;
        }
        BlockPos center = centerBasePos();
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> seeds = new HashSet<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        int radius = CloneVatStructureValidator.BASE_RADIUS;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                BlockPos base = center.offset(dx, 0, dz);
                visited.add(base);
                seeds.add(base);
                queue.add(base);
            }
        }
        int pipeSteps = 0;
        while (!queue.isEmpty() && pipeSteps < 128) {
            BlockPos cur = queue.poll();
            if (!seeds.contains(cur)) {
                pipeSteps++;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !this.level.isLoaded(next)) {
                    continue;
                }
                if (this.level.getBlockEntity(next) instanceof SampleExtractorBlockEntity extractor
                        && extractor.canReceiveLysate(component)) {
                    parent.put(next, cur);
                    return new ExtractorPath.Found(reconstructPipePath(next, parent, seeds));
                }
                Block b = this.level.getBlockState(next).getBlock();
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock) {
                    parent.put(next, cur);
                    queue.add(next);
                }
            }
        }
        return ExtractorPath.None.INSTANCE;
    }

    private static List<BlockPos> reconstructPipePath(BlockPos target, Map<BlockPos, BlockPos> parent, Set<BlockPos> seeds) {
        List<BlockPos> reversed = new ArrayList<>();
        BlockPos cur = target;
        while (cur instanceof BlockPos && !seeds.contains(cur)) {
            reversed.add(cur);
            cur = parent.get(cur);
        }
        List<BlockPos> path = new ArrayList<>(reversed.size());
        for (int i = reversed.size() - 1; i >= 0; i--) {
            path.add(reversed.get(i));
        }
        return path;
    }

    private void sendStatus(ServerPlayer player, boolean success, String message, String resolvedName, String resolvedSkinSource, boolean resolvedSlim) {
        ServerPlayNetworking.send(player, new GlobalBioLinkStatusPayload(
                this.worldPosition, success, message, resolvedName, resolvedSkinSource, resolvedSlim));
    }

    @Override
    protected double stillValidDistanceSq() {
        return 256.0;
    }

    @Override
    public Component getDisplayName() {
        return Component.literal("Bio-Replicator");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new CloneVatMenu(containerId, playerInventory, this, this.data);
    }

    @Override
    protected void beforeDropContents(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel sl) {
            if (this.formed || !this.savedGlassBlocks.isEmpty()) {
                restoreGlassWalls(sl);
                this.formed = false;
                this.cachedUplinkDish = GlobalBioLinkValidator.NodeSlot.Missing.INSTANCE;
            }
            AssemblyLockManager.unlock(sl, pos);
        }
        if (this.level instanceof Level && this.vatState instanceof CloneVatState.Synthesizing) {
            this.vatState = CloneVatState.AcceptingInput.EMPTY;
        }
    }

    @Override
    protected void saveMachineData(ValueOutput output) {
        CloneVatState.SubjectProfile subj = vatState.activeSubject();
        output.putInt("bones", bones());
        output.putInt("meat_units", meatUnits());
        output.putInt("blood_samples", bloodSamples());
        output.putInt("water_buckets", waterBuckets());
        output.putBoolean("formed", formed);
        output.putString("structure_status_name", structureStatus.name());
        output.putInt("glass_tint", glassTintRgb);
        output.putInt("stage", stage().id());
        output.putInt("progress_ticks", progressTicks());
        output.putInt("total_ticks", totalTicks());
        output.putInt("lysis_ticks", lysisTicks());
        output.putInt("remaining_lysate_vials", vatState.remainingLysateVials());
        output.putBoolean("baby_mode", babyMode);
        output.putBoolean("auto_spin", autoSpin);
        output.putInt("target_yaw", targetYawDegrees);
        output.putString("active_subject", subj.subjectName());
        output.putString("active_skin", subj.skinSource());
        output.putBoolean("active_slim", subj.slim());
        output.putBoolean("active_override", subj.overrideName());
        output.putBoolean("active_baby_mode", subj.babyMode());
        output.putBoolean("active_baby_locked", subj.babyLocked());
        switch (subj.appearance()) {
            case CloneVatState.SubjectAppearance.CustomAvatar custom -> {
                AvatarTarget at = custom.target();
                output.putString("active_avatar_key", at.ref().canonicalKey());
                output.putString("active_avatar_source", at.ref().sourceKind().name());
                output.putString("active_avatar_hash", at.ref().contentHash().toHex());
                output.putString("active_avatar_label", at.ref().displayLabel());
                output.putFloat("active_avatar_scale", at.requestedScale().value());
                output.putString("active_avatar_policy", at.presentationPolicy().name());
            }
            case CloneVatState.SubjectAppearance.HumanSkin ignored -> output.putString("active_avatar_key", "");
        }
        output.putString("requester_uuid", requester instanceof RequesterRef.PlayerRef(UUID id) ? id.toString() : "");
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<BlockPos, String> entry : savedGlassBlocks.entrySet()) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            BlockPos p = entry.getKey();
            sb.append(p.getX()).append(',').append(p.getY()).append(',').append(p.getZ()).append('=').append(entry.getValue());
        }
        output.putString("saved_glass_blocks", sb.toString());
    }

    @Override
    protected void loadMachineData(ValueInput input) {
        int loadedBones = input.getIntOr("bones", 0);
        int loadedMeat = input.getIntOr("meat_units", 0);
        int loadedBlood = input.getIntOr("blood_samples", 0);
        int loadedWater = input.getIntOr("water_buckets", 0);
        formed = input.getBooleanOr("formed", false);
        String statusName = input.getStringOr("structure_status_name", "");
        if (!statusName.isEmpty()) {
            CloneVatStructureValidator.Status parsed = CloneVatStructureValidator.Status.MISSING_BASE;
            for (CloneVatStructureValidator.Status s : CloneVatStructureValidator.Status.values()) {
                if (s.name().equals(statusName)) {
                    parsed = s;
                    break;
                }
            }
            structureStatus = parsed;
        } else {
            int statusOrd = input.getIntOr("structure_status", 0);
            CloneVatStructureValidator.Status[] values = CloneVatStructureValidator.Status.values();
            structureStatus = (statusOrd >= 0 && statusOrd < values.length) ? values[statusOrd] : CloneVatStructureValidator.Status.MISSING_BASE;
        }
        glassTintRgb = input.getIntOr("glass_tint", 0x38BDF8) & 0xFFFFFF;
        CloneVatStage loadedStage = CloneVatStage.fromId(input.getIntOr("stage", 0));
        int loadedProgress = Math.max(0, input.getIntOr("progress_ticks", 0));
        int loadedTotal = Math.max(20, input.getIntOr("total_ticks", CloneVatResources.DEFAULT_DURATION_TICKS));
        int loadedLysis = Math.max(0, Math.min(LYSIS_DURATION_TICKS, input.getIntOr("lysis_ticks", 0)));
        int loadedRemaining = Math.max(0, Math.min(CloneVatResources.OUTPUT_VIAL_COUNT,
                input.getIntOr("remaining_lysate_vials", loadedStage == CloneVatStage.COMPLETE ? CloneVatResources.OUTPUT_VIAL_COUNT : 0)));
        babyMode = input.getBooleanOr("baby_mode", false);
        autoSpin = input.getBooleanOr("auto_spin", false);
        targetYawDegrees = Math.floorMod(input.getIntOr("target_yaw", 0), 360);
        Optional<AvatarTarget> loadedAvatar = loadAvatarTarget(input);
        CloneVatState.SubjectAppearance loadedAppearance = loadedAvatar
                .<CloneVatState.SubjectAppearance>map(CloneVatState.SubjectAppearance.CustomAvatar::new)
                .orElseGet(() -> new CloneVatState.SubjectAppearance.HumanSkin(
                        input.getStringOr("active_skin", ""),
                        input.getBooleanOr("active_slim", false)
                ));
        CloneVatState.SubjectProfile loadedProfile = new CloneVatState.SubjectProfile(
                input.getStringOr("active_subject", ""),
                loadedAppearance,
                input.getBooleanOr("active_override", false),
                input.getBooleanOr("active_baby_mode", false),
                input.getBooleanOr("active_baby_locked", false)
        );
        this.vatState = CloneVatState.restore(
                loadedStage,
                loadedBones,
                loadedMeat,
                loadedBlood,
                loadedWater,
                loadedProgress,
                loadedTotal,
                loadedLysis,
                loadedRemaining,
                loadedProfile
        );
        String rawRequester = input.getStringOr("requester_uuid", "");
        if (!rawRequester.isEmpty()) {
            try {
                requester = new RequesterRef.PlayerRef(UUID.fromString(rawRequester));
            } catch (IllegalArgumentException ignored) {
                requester = RequesterRef.None.INSTANCE;
            }
        } else {
            requester = RequesterRef.None.INSTANCE;
        }
        savedGlassBlocks.clear();
        String rawGlass = input.getStringOr("saved_glass_blocks", "");
        if (!rawGlass.isEmpty()) {
            for (String token : rawGlass.split(";")) {
                int eq = token.indexOf('=');
                if (eq <= 0 || eq >= token.length() - 1) {
                    continue;
                }
                String[] coords = token.substring(0, eq).split(",");
                if (coords.length != 3) {
                    continue;
                }
                try {
                    BlockPos p = new BlockPos(Integer.parseInt(coords[0]), Integer.parseInt(coords[1]), Integer.parseInt(coords[2]));
                    savedGlassBlocks.put(p, token.substring(eq + 1));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    private static Optional<AvatarTarget> loadAvatarTarget(ValueInput input) {
        String key = input.getStringOr("active_avatar_key", "");
        if (key.isEmpty()) {
            return Optional.empty();
        }
        try {
            AvatarSourceKind source = AvatarSourceKind.valueOf(
                    input.getStringOr("active_avatar_source", AvatarSourceKind.HOST_LOCAL_FOLDER.name())
            );
            AvatarContentHash hash = AvatarContentHash.parseHex(input.getStringOr("active_avatar_hash", ""));
            String label = input.getStringOr("active_avatar_label", "Avatar");
            ScaleRatio scale = ScaleRatio.clamp(input.getFloatOr("active_avatar_scale", 1.0f));
            MorphTarget.AvatarPresentationPolicy policy = MorphTarget.AvatarPresentationPolicy.valueOf(
                    input.getStringOr("active_avatar_policy", MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH.name())
            );
            return Optional.of(new AvatarTarget(new AvatarRef(key, source, hash, label), scale, policy));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return false;
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index == 1 || (index == 3 && stack.is(Items.BUCKET));
    }
}
