package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.identity.LocalSkinRegistry;
import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.RawProteinRegistry;
import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.menu.DnaReconfiguratorMenu;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.network.GlobalBioLinkSynthesizePayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;

public final class DnaReconfiguratorBlockEntity extends BioContainerBlockEntity implements LockedStructureController {
    private sealed interface Requester permits Requester.None, Requester.OnlinePlayer {
        enum None implements Requester { INSTANCE }
        record OnlinePlayer(UUID playerId) implements Requester {}
    }

    private sealed interface SynthesisJob permits SynthesisJob.Idle, SynthesisJob.Running {
        enum Idle implements SynthesisJob { INSTANCE }
        record Running(
                int triturationTicks,
                String subjectName,
                String skinSource,
                boolean slim,
                boolean overrideName,
                Requester requester
        ) implements SynthesisJob {
            Running nextTick() {
                return new Running(triturationTicks + 1, subjectName, skinSource, slim, overrideName, requester);
            }
        }
    }

    public static final int TRITURATION_TICKS_TOTAL = 100;
    private static final int[] INPUT_SLOTS = new int[]{0, 2};
    private static final int[] OUTPUT_SLOTS = new int[]{1};

    private int reconstructionPercent;
    private BioLinkStatus assemblyStatus = BioLinkStatus.MISSING_ROUTER;
    private static final long SYNTHESIZE_COOLDOWN_TICKS = 20L;
    private boolean lookupInFlight;
    private long lastLookupTick = Long.MIN_VALUE;
    private SynthesisJob synthesisJob = SynthesisJob.Idle.INSTANCE;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> reconstructionPercent;
                case 1 -> triturationPercent();
                case 2 -> assemblyStatus.id();
                case 3 -> isSynthesizing() ? 1 : 0;
                case 4 -> (worldPosition.getX() >>> 16) & 0xFFFF;
                case 5 -> worldPosition.getX() & 0xFFFF;
                case 6 -> worldPosition.getY();
                case 7 -> (worldPosition.getZ() >>> 16) & 0xFFFF;
                case 8 -> worldPosition.getZ() & 0xFFFF;
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {
        }

        @Override
        public int getCount() {
            return 9;
        }
    };

    public DnaReconfiguratorBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.DNA_RECONFIGURATOR_BE, pos, state, 3);
    }

    public int reconstructionPercent() {
        return reconstructionPercent;
    }

    public int triturationPercent() {
        return switch (synthesisJob) {
            case SynthesisJob.Idle _ -> 0;
            case SynthesisJob.Running running -> Math.min(100, (running.triturationTicks() * 100) / TRITURATION_TICKS_TOTAL);
        };
    }

    public BioLinkStatus assemblyStatus() {
        return assemblyStatus;
    }

    public boolean isSynthesizing() {
        return synthesisJob instanceof SynthesisJob.Running;
    }

    public boolean canAcceptProtein(ItemStack stack) {
        return !isSynthesizing() && reconstructionPercent < 100 && RawProteinRegistry.isRawProtein(stack);
    }

    private void playServerSound(ServerLevel sl, SoundEvent sound, float volume, float pitch) {
        WorldAudio.play(sl, this.worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
    }

    public boolean feedRawProtein(ItemStack stack) {
        if (!canAcceptProtein(stack)) {
            return false;
        }
        int yield = RawProteinRegistry.yieldForStack(stack);
        if (yield <= 0) {
            return false;
        }
        stack.shrink(1);
        reconstructionPercent = Math.min(100, reconstructionPercent + yield);
        setChanged();
        syncUpdate();
        if (this.level instanceof ServerLevel sl) {
            playServerSound(sl, SoundEvents.BREWING_STAND_BREW, 0.35f, 1.3f);
            BioSpliceParticles.send(sl, ParticleTypes.HAPPY_VILLAGER,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.05, this.worldPosition.getZ() + 0.5,
                    4, 0.2, 0.1, 0.2, 0.0);
        }
        return true;
    }

    private GlobalBioLinkValidator.NodeSlot cachedDishSlot = GlobalBioLinkValidator.NodeSlot.Missing.INSTANCE;

    public void refreshAssembly() {
        if (!(this.level instanceof Level)) {
            return;
        }
        if (isAssemblyLocked()
                && this.assemblyStatus.isValid()
                && this.cachedDishSlot instanceof GlobalBioLinkValidator.NodeSlot.Located(BlockPos dishPos)
                && this.level.isLoaded(dishPos)
                && this.level.getBlockState(dishPos).getBlock() instanceof UplinkDishBlock
                && UplinkDishBlock.hasSkyAccess(this.level, dishPos)) {
            return;
        }
        GlobalBioLinkValidator.ValidationResult result = GlobalBioLinkValidator.validate(this.level, this.worldPosition);
        this.cachedDishSlot = result.dish();
        if (this.assemblyStatus != result.status()) {
            this.assemblyStatus = result.status();
            setChanged();
            syncUpdate();
        }
    }

    public void serverTick() {
        if (!(this.level instanceof Level)) {
            return;
        }
        if ((this.level.getGameTime() + Math.floorMod(this.worldPosition.hashCode(), 60)) % 60 == 0) {
            refreshAssembly();
        }
        if (!(this.synthesisJob instanceof SynthesisJob.Running running)) {
            if (this.reconstructionPercent < 100 && this.level.getGameTime() % 10 == 0) {
                ItemStack protein = items.get(2);
                if (!protein.isEmpty() && canAcceptProtein(protein)) {
                    feedRawProtein(protein);
                    if (protein.isEmpty()) {
                        items.set(2, ItemStack.EMPTY);
                    }
                }
            }
            return;
        }
        if (!this.assemblyStatus.isValid() || !items.get(1).isEmpty()) {
            return;
        }
        SynthesisJob.Running next = running.nextTick();
        this.synthesisJob = next;
        if (this.level instanceof ServerLevel sl && next.triturationTicks() % 8 == 0) {
            BioSpliceParticles.send(sl, ParticleTypes.END_ROD,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.15, this.worldPosition.getZ() + 0.5,
                    3, 0.22, 0.12, 0.22, 0.01);
        }
        if (next.triturationTicks() >= TRITURATION_TICKS_TOTAL) {
            completeSynthesis(next);
        }
    }

    public void handleSynthesizeRequest(ServerPlayer player, GlobalBioLinkSynthesizePayload payload) {
        if (!(this.level instanceof Level)) {
            return;
        }
        refreshAssembly();
        if (!this.assemblyStatus.isValid()) {
            sendStatus(player, false, this.assemblyStatus.displayText(), "", "", false);
            return;
        }
        if (isSynthesizing() || this.lookupInFlight) {
            sendStatus(player, false, "Trituration already in progress.", "", "", false);
            return;
        }
        long nowTick = this.level.getGameTime();
        if (this.lastLookupTick != Long.MIN_VALUE && nowTick - this.lastLookupTick < SYNTHESIZE_COOLDOWN_TICKS) {
            sendStatus(player, false, "Uplink cooling down. Try again in a moment.", "", "", false);
            return;
        }
        if (this.reconstructionPercent < 100) {
            sendStatus(player, false, "DNA at " + this.reconstructionPercent + "%. Feed raw meat until 100%.", "", "", false);
            return;
        }
        ItemStack inputVial = items.get(0);
        if (!inputVial.is(BioSpliceRegistries.EMPTY_VIAL)) {
            sendStatus(player, false, "Insert an Empty Vial in the vial slot.", "", "", false);
            return;
        }
        if (!items.get(1).isEmpty()) {
            sendStatus(player, false, "Remove the DNA Vial from the output slot.", "", "", false);
            return;
        }

        this.lastLookupTick = nowTick;
        String cleanSubject = SubjectName.sanitize(payload.subjectName()).wireValue();

        switch (payload.mode()) {
            case MOJANG -> startMojangLookup(player, payload.input(), cleanSubject);
            case URL -> startUrlLookup(player, payload.input(), cleanSubject, payload.slim());
            case LOCAL -> startLocalSynthesis(player, payload.pngBytes(), cleanSubject, payload.slim());
            case AVATAR -> sendStatus(player, false, "Use Bio-Replicator for Avatar synthesis.", "", "", false);
        }
    }

    private <T> void dispatchAsyncLookup(
            ServerPlayer player,
            String statusMessage,
            CompletableFuture<T> future,
            BiConsumer<ServerPlayer, T> onSuccess
    ) {
        this.lookupInFlight = true;
        MinecraftServer server = player.level().getServer();
        UUID playerId = player.getUUID();
        sendStatus(player, true, statusMessage, "", "", false);

        future.whenComplete((result, throwable) -> {
            if (!(server instanceof MinecraftServer)) {
                this.lookupInFlight = false;
                return;
            }
            server.execute(() -> {
                this.lookupInFlight = false;
                if (this.isRemoved() || !(this.level instanceof Level) || !this.level.isLoaded(this.worldPosition)) {
                    return;
                }
                ServerPlayer live = server.getPlayerList().getPlayer(playerId);
                if (throwable instanceof Throwable) {
                    if (live instanceof ServerPlayer) {
                        sendStatus(live, false, SkinPngSanitizer.INVALID_DNA_MESSAGE + " (" + unwrapError(throwable) + ")", "", "", false);
                    }
                    return;
                }
                if (live instanceof ServerPlayer) {
                    onSuccess.accept(live, result);
                }
            });
        });
    }

    private void startMojangLookup(ServerPlayer player, String rawUsername, String customSubject) {
        if (!MojangProfileResolver.isValidUsername(rawUsername)) {
            sendStatus(player, false, SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Invalid Mojang username)", "", "", false);
            return;
        }
        var future = MojangProfileResolver.resolveByUsernameAsync(rawUsername.trim())
                .thenCompose(resolved -> downloadAndValidatePngAsync(resolved.skinUrl())
                        .thenApply(sanitized -> resolved));
        dispatchAsyncLookup(player, "Uplink querying Mojang database...", future, (live, resolved) -> {
            String finalName = customSubject.isEmpty() ? resolved.canonicalName() : customSubject;
            beginTrituration(live, finalName, resolved.skinUrl(), resolved.slim(), true);
        });
    }

    private void startUrlLookup(ServerPlayer player, String rawUrl, String customSubject, boolean slim) {
        String normalizedUrl;
        try {
            normalizedUrl = MojangProfileResolver.validateSkinUrl(rawUrl);
        } catch (IllegalArgumentException ex) {
            sendStatus(player, false, SkinPngSanitizer.INVALID_DNA_MESSAGE + " (" + ex.getMessage() + ")", "", "", false);
            return;
        }
        dispatchAsyncLookup(player, "Uplink validating remote skin PNG...", downloadAndValidatePngAsync(normalizedUrl), (live, sanitized) -> {
            String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
            beginTrituration(live, finalName, normalizedUrl, slim, false);
        });
    }

    private void startLocalSynthesis(ServerPlayer player, byte[] pngBytes, String customSubject, boolean slim) {
        if (pngBytes.length == 0 || pngBytes.length > SkinPngSanitizer.MAX_OUTPUT_BYTES) {
            sendStatus(player, false, SkinPngSanitizer.INVALID_DNA_MESSAGE, "", "", false);
            return;
        }
        byte[] copy = pngBytes.clone();
        CompletableFuture<SkinPngSanitizer.SanitizedSkin> future = CompletableFuture.supplyAsync(() -> SkinPngSanitizer.sanitize(copy));
        dispatchAsyncLookup(player, "Sanitizing local skin PNG...", future, (live, sanitized) -> {
            LocalSkinRegistry.storeAndBroadcastSanitized(live.level().getServer(), sanitized);
            String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
            beginTrituration(live, finalName, sanitized.localKey(), slim, false);
        });
    }

    private void beginTrituration(ServerPlayer player, String subjectName, String skinSource, boolean slim, boolean overrideName) {
        if (!(this.level instanceof Level)) {
            return;
        }
        refreshAssembly();
        if (!this.assemblyStatus.isValid()) {
            sendStatus(player, false, this.assemblyStatus.displayText(), "", "", false);
            return;
        }
        ItemStack inputVial = items.get(0);
        if (!inputVial.is(BioSpliceRegistries.EMPTY_VIAL) || !items.get(1).isEmpty()) {
            sendStatus(player, false, "Need Empty Vial and clear output slot.", "", "", false);
            return;
        }
        if (this.reconstructionPercent < 100) {
            sendStatus(player, false, "DNA must reach 100% before synthesis.", "", "", false);
            return;
        }
        this.reconstructionPercent = 0;
        inputVial.shrink(1);
        this.synthesisJob = new SynthesisJob.Running(
                1,
                subjectName,
                skinSource,
                slim,
                overrideName,
                new Requester.OnlinePlayer(player.getUUID())
        );
        setChanged();
        syncUpdate();
        if (this.level instanceof ServerLevel sl) {
            playServerSound(sl, SoundEvents.BEACON_ACTIVATE, 0.5f, 1.35f);
        }
        sendStatus(player, true, "Triturating DNA Vial for " + subjectName + "...", subjectName, skinSource, slim);
    }

    private void completeSynthesis(SynthesisJob.Running completed) {
        DnaVialComponent dna = DnaVialComponent.externalPlayer(
                completed.subjectName(),
                completed.skinSource(),
                completed.slim(),
                completed.overrideName()
        );
        ItemStack outVial = new ItemStack(BioSpliceRegistries.DNA_VIAL);
        outVial.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, dna);
        items.set(1, outVial);

        this.synthesisJob = SynthesisJob.Idle.INSTANCE;
        setChanged();
        syncUpdate();

        if (this.level instanceof ServerLevel sl) {
            playServerSound(sl, SoundEvents.BREWING_STAND_BREW, 0.75f, 1.25f);
            BioSpliceParticles.send(sl, ParticleTypes.GLOW,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.0, this.worldPosition.getZ() + 0.5,
                    12, 0.25, 0.25, 0.25, 0.02);
            if (completed.requester() instanceof Requester.OnlinePlayer(UUID notifyId)) {
                ServerPlayer player = sl.getServer().getPlayerList().getPlayer(notifyId);
                if (player instanceof ServerPlayer) {
                    sendStatus(player, true, "Synthesized DNA Vial: " + completed.subjectName(),
                            completed.subjectName(), completed.skinSource(), completed.slim());
                }
            }
        }
    }

    private static CompletableFuture<SkinPngSanitizer.SanitizedSkin> downloadAndValidatePngAsync(String url) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                byte[] raw = MojangProfileResolver.downloadValidatedSkinBytes(url, SkinPngSanitizer.MAX_INPUT_BYTES);
                return SkinPngSanitizer.sanitize(raw);
            } catch (SkinPngSanitizer.InvalidSkinException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IllegalStateException(ex.getMessage() != null ? ex.getMessage() : "Download failed");
            }
        });
    }

    private static String unwrapError(Throwable t) {
        Throwable cur = t;
        while (cur instanceof CompletionException ce && ce.getCause() != null) {
            cur = ce.getCause();
        }
        String msg = cur.getMessage();
        if (!(msg instanceof String) || msg.isBlank()) {
            return "Network or skin error";
        }
        String prefix = SkinPngSanitizer.INVALID_DNA_MESSAGE + " (";
        if (msg.startsWith(prefix) && msg.endsWith(")")) {
            return msg.substring(prefix.length(), msg.length() - 1);
        }
        return msg;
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
        return Component.literal("Global Bio-Link Sequencer");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new DnaReconfiguratorMenu(containerId, playerInventory, this, this.data);
    }

    @Override
    protected void beforeDropContents(BlockPos pos, BlockState state) {
        if (this.level instanceof Level && isSynthesizing()) {
            Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    new ItemStack(BioSpliceRegistries.EMPTY_VIAL));
            this.synthesisJob = SynthesisJob.Idle.INSTANCE;
        }
    }

    @Override
    protected void saveMachineData(ValueOutput output) {
        output.putInt("reconstruction_percent", reconstructionPercent);
        output.putInt("assembly_status", assemblyStatus.id());
        switch (synthesisJob) {
            case SynthesisJob.Idle _ -> {
                output.putBoolean("synthesizing", false);
                output.putInt("trituration_ticks", 0);
                output.putString("pending_subject", "");
                output.putString("pending_skin", "");
                output.putBoolean("pending_slim", false);
                output.putBoolean("pending_override", false);
            }
            case SynthesisJob.Running running -> {
                output.putBoolean("synthesizing", true);
                output.putInt("trituration_ticks", running.triturationTicks());
                output.putString("pending_subject", running.subjectName());
                output.putString("pending_skin", running.skinSource());
                output.putBoolean("pending_slim", running.slim());
                output.putBoolean("pending_override", running.overrideName());
            }
        }
    }

    @Override
    protected void loadMachineData(ValueInput input) {
        reconstructionPercent = Math.max(0, Math.min(100, input.getIntOr("reconstruction_percent", 0)));
        assemblyStatus = BioLinkStatus.fromId(input.getIntOr("assembly_status", BioLinkStatus.MISSING_ROUTER.id()));
        boolean synthesizing = input.getBooleanOr("synthesizing", false);
        int ticks = Math.max(0, input.getIntOr("trituration_ticks", 0));
        String subject = input.getStringOr("pending_subject", "");
        String skin = input.getStringOr("pending_skin", "");
        boolean slim = input.getBooleanOr("pending_slim", false);
        boolean overrideName = input.getBooleanOr("pending_override", false);
        this.synthesisJob = synthesizing
                ? new SynthesisJob.Running(ticks, subject, skin, slim, overrideName, Requester.None.INSTANCE)
                : SynthesisJob.Idle.INSTANCE;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return (index == 0 && stack.is(BioSpliceRegistries.EMPTY_VIAL))
                || (index == 2 && RawProteinRegistry.isRawProtein(stack));
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index == 1;
    }

    @Override
    public AssemblyKind assemblyKind() {
        return AssemblyKind.DNA_RECONFIGURATOR;
    }

    @Override
    public BlockPos structureControllerPos() {
        return this.worldPosition;
    }

    @Override
    public void onAssemblyUnlocked(ServerLevel level) {
        this.cachedDishSlot = GlobalBioLinkValidator.NodeSlot.Missing.INSTANCE;
    }

    @Override
    public LockValidation validateForLock(ServerLevel level) {
        return LockedStructureController.collectMachineNetwork(level, this.worldPosition);
    }
}
