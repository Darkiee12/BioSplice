package dev.biosplice.block;

import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.identity.LocalSkinRegistry;
import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.RawProteinRegistry;
import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.menu.DnaReconfiguratorMenu;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.network.GlobalBioLinkSynthesizePayload;
import dev.biosplice.network.SynthesizeMode;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public class DnaReconfiguratorBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int TRITURATION_TICKS_TOTAL = 100;
    private static final int[] INPUT_SLOTS = new int[]{0, 2};
    private static final int[] OUTPUT_SLOTS = new int[]{1};

    private final NonNullList<ItemStack> items = NonNullList.withSize(3, ItemStack.EMPTY);

    private int reconstructionPercent;
    private BioLinkStatus assemblyStatus = BioLinkStatus.MISSING_ROUTER;
    private static final long SYNTHESIZE_COOLDOWN_TICKS = 20L;
    private boolean synthesizing;
    private boolean lookupInFlight;
    private long lastLookupTick = Long.MIN_VALUE;
    private int triturationTicks;

    private String pendingSubjectName = "";
    private String pendingSkinSource = "";
    private boolean pendingSlim;
    private boolean pendingOverrideName;
    private UUID requesterUuid;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> reconstructionPercent;
                case 1 -> synthesizing ? Math.min(100, (triturationTicks * 100) / TRITURATION_TICKS_TOTAL) : 0;
                case 2 -> assemblyStatus.id();
                case 3 -> synthesizing ? 1 : 0;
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
        super(BioSpliceRegistries.DNA_RECONFIGURATOR_BE, pos, state);
    }

    public int reconstructionPercent() {
        return reconstructionPercent;
    }

    public int triturationPercent() {
        return synthesizing ? Math.min(100, (triturationTicks * 100) / TRITURATION_TICKS_TOTAL) : 0;
    }

    public BioLinkStatus assemblyStatus() {
        return assemblyStatus;
    }

    public boolean isSynthesizing() {
        return synthesizing;
    }

    public boolean canAcceptProtein(ItemStack stack) {
        return !synthesizing && reconstructionPercent < 100 && RawProteinRegistry.isRawProtein(stack);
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
            sl.playSound(null, this.worldPosition, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.35f, 1.3f);
            BioSpliceParticles.send(sl, ParticleTypes.HAPPY_VILLAGER,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.05, this.worldPosition.getZ() + 0.5,
                    4, 0.2, 0.1, 0.2, 0.0);
        }
        return true;
    }

    public void refreshAssembly() {
        if (this.level == null) {
            return;
        }
        GlobalBioLinkValidator.ValidationResult result = GlobalBioLinkValidator.validate(this.level, this.worldPosition);
        if (this.assemblyStatus != result.status()) {
            this.assemblyStatus = result.status();
            setChanged();
            syncUpdate();
        }
    }

    public void serverTick() {
        if (this.level == null) {
            return;
        }
        if (this.level.getGameTime() % 60 == 0) {
            refreshAssembly();
        }
        if (!this.synthesizing) {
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
        this.triturationTicks++;
        if (this.level instanceof ServerLevel sl && this.triturationTicks % 8 == 0) {
            BioSpliceParticles.send(sl, ParticleTypes.END_ROD,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.15, this.worldPosition.getZ() + 0.5,
                    3, 0.22, 0.12, 0.22, 0.01);
        }
        if (this.triturationTicks >= TRITURATION_TICKS_TOTAL) {
            completeSynthesis();
        }
    }

    public void handleSynthesizeRequest(ServerPlayer player, GlobalBioLinkSynthesizePayload payload) {
        if (this.level == null) {
            return;
        }
        refreshAssembly();
        if (!this.assemblyStatus.isValid()) {
            sendStatus(player, false, this.assemblyStatus.displayText(), "", "", false);
            return;
        }
        if (this.synthesizing || this.lookupInFlight) {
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
        String cleanSubject = sanitizeSubjectName(payload.subjectName());

        switch (payload.mode()) {
            case MOJANG -> startMojangLookup(player, payload.input(), cleanSubject);
            case URL -> startUrlLookup(player, payload.input(), cleanSubject, payload.slim());
            case LOCAL -> startLocalSynthesis(player, payload.pngBytes(), cleanSubject, payload.slim());
        }
    }

    private void startMojangLookup(ServerPlayer player, String rawUsername, String customSubject) {
        if (!MojangProfileResolver.isValidUsername(rawUsername)) {
            sendStatus(player, false, SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Invalid Mojang username)", "", "", false);
            return;
        }
        this.lookupInFlight = true;
        MinecraftServer server = player.level().getServer();
        UUID playerId = player.getUUID();
        sendStatus(player, true, "Uplink querying Mojang database...", "", "", false);

        MojangProfileResolver.resolveByUsernameAsync(rawUsername.trim())
                .thenCompose(resolved -> downloadAndValidatePngAsync(resolved.skinUrl())
                        .thenApply(sanitized -> resolved))
                .whenComplete((resolved, throwable) -> {
                    if (server == null) {
                        this.lookupInFlight = false;
                        return;
                    }
                    server.execute(() -> {
                        this.lookupInFlight = false;
                        if (this.isRemoved() || this.level == null || !this.level.isLoaded(this.worldPosition)) {
                            return;
                        }
                        ServerPlayer live = server.getPlayerList().getPlayer(playerId);
                        if (throwable != null) {
                            String err = unwrapError(throwable);
                            if (live != null) {
                                sendStatus(live, false, SkinPngSanitizer.INVALID_DNA_MESSAGE + " (" + err + ")", "", "", false);
                            }
                            return;
                        }
                        String finalName = customSubject.isEmpty() ? resolved.canonicalName() : customSubject;
                        beginTrituration(live, finalName, resolved.skinUrl(), resolved.slim(), true);
                    });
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
        this.lookupInFlight = true;
        MinecraftServer server = player.level().getServer();
        UUID playerId = player.getUUID();
        sendStatus(player, true, "Uplink validating remote skin PNG...", "", "", false);

        downloadAndValidatePngAsync(normalizedUrl).whenComplete((sanitized, throwable) -> {
            if (server == null) {
                this.lookupInFlight = false;
                return;
            }
            server.execute(() -> {
                this.lookupInFlight = false;
                if (this.isRemoved() || this.level == null || !this.level.isLoaded(this.worldPosition)) {
                    return;
                }
                ServerPlayer live = server.getPlayerList().getPlayer(playerId);
                if (throwable != null) {
                    String err = unwrapError(throwable);
                    if (live != null) {
                        sendStatus(live, false, SkinPngSanitizer.INVALID_DNA_MESSAGE + " (" + err + ")", "", "", false);
                    }
                    return;
                }
                String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
                beginTrituration(live, finalName, normalizedUrl, slim, false);
            });
        });
    }

    private void startLocalSynthesis(ServerPlayer player, byte[] pngBytes, String customSubject, boolean slim) {
        if (pngBytes == null || pngBytes.length == 0 || pngBytes.length > SkinPngSanitizer.MAX_OUTPUT_BYTES) {
            sendStatus(player, false, SkinPngSanitizer.INVALID_DNA_MESSAGE, "", "", false);
            return;
        }
        byte[] copy = pngBytes.clone();
        this.lookupInFlight = true;
        MinecraftServer server = player.level().getServer();
        UUID playerId = player.getUUID();
        sendStatus(player, true, "Sanitizing local skin PNG...", "", "", false);

        CompletableFuture.supplyAsync(() -> SkinPngSanitizer.sanitize(copy)).whenComplete((sanitized, throwable) -> {
            if (server == null) {
                this.lookupInFlight = false;
                return;
            }
            server.execute(() -> {
                this.lookupInFlight = false;
                if (this.isRemoved() || this.level == null || !this.level.isLoaded(this.worldPosition)) {
                    return;
                }
                ServerPlayer live = server.getPlayerList().getPlayer(playerId);
                if (throwable != null) {
                    String err = unwrapError(throwable);
                    if (live != null) {
                        sendStatus(live, false, SkinPngSanitizer.INVALID_DNA_MESSAGE + " (" + err + ")", "", "", false);
                    }
                    return;
                }
                LocalSkinRegistry.storeAndBroadcastSanitized(server, sanitized);
                String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
                beginTrituration(live, finalName, sanitized.localKey(), slim, false);
            });
        });
    }

    private void beginTrituration(ServerPlayer player, String subjectName, String skinSource, boolean slim, boolean overrideName) {
        if (this.level == null) {
            return;
        }
        refreshAssembly();
        if (!this.assemblyStatus.isValid()) {
            if (player != null) {
                sendStatus(player, false, this.assemblyStatus.displayText(), "", "", false);
            }
            return;
        }
        ItemStack inputVial = items.get(0);
        if (!inputVial.is(BioSpliceRegistries.EMPTY_VIAL) || !items.get(1).isEmpty()) {
            if (player != null) {
                sendStatus(player, false, "Need Empty Vial and clear output slot.", "", "", false);
            }
            return;
        }
        if (this.reconstructionPercent < 100) {
            if (player != null) {
                sendStatus(player, false, "DNA must reach 100% before synthesis.", "", "", false);
            }
            return;
        }
        this.reconstructionPercent = 0;
        inputVial.shrink(1);
        this.pendingSubjectName = subjectName;
        this.pendingSkinSource = skinSource;
        this.pendingSlim = slim;
        this.pendingOverrideName = overrideName;
        this.requesterUuid = player != null ? player.getUUID() : null;
        this.triturationTicks = 1;
        this.synthesizing = true;
        setChanged();
        syncUpdate();
        if (this.level instanceof ServerLevel sl) {
            sl.playSound(null, this.worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.5f, 1.35f);
        }
        if (player != null) {
            sendStatus(player, true, "Triturating DNA Vial for " + subjectName + "...", subjectName, skinSource, slim);
        }
    }

    private void completeSynthesis() {
        DnaVialComponent dna = DnaVialComponent.externalPlayer(
                this.pendingSubjectName,
                this.pendingSkinSource,
                this.pendingSlim,
                this.pendingOverrideName
        );
        ItemStack outVial = new ItemStack(BioSpliceRegistries.DNA_VIAL);
        outVial.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, dna);
        items.set(1, outVial);

        String doneName = this.pendingSubjectName;
        String doneSource = this.pendingSkinSource;
        boolean doneSlim = this.pendingSlim;
        UUID notifyId = this.requesterUuid;

        this.synthesizing = false;
        this.triturationTicks = 0;
        this.pendingSubjectName = "";
        this.pendingSkinSource = "";
        this.pendingSlim = false;
        this.pendingOverrideName = false;
        this.requesterUuid = null;
        setChanged();
        syncUpdate();

        if (this.level instanceof ServerLevel sl) {
            sl.playSound(null, this.worldPosition, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 0.75f, 1.25f);
            BioSpliceParticles.send(sl, ParticleTypes.GLOW,
                    this.worldPosition.getX() + 0.5, this.worldPosition.getY() + 1.0, this.worldPosition.getZ() + 0.5,
                    12, 0.25, 0.25, 0.25, 0.02);
            if (notifyId != null && sl.getServer() != null) {
                ServerPlayer player = sl.getServer().getPlayerList().getPlayer(notifyId);
                if (player != null) {
                    sendStatus(player, true, "Synthesized DNA Vial: " + doneName, doneName, doneSource, doneSlim);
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
        while (cur instanceof CompletionException && cur.getCause() != null) {
            cur = cur.getCause();
        }
        String msg = cur.getMessage();
        if (msg == null || msg.isBlank()) {
            return "Network or skin error";
        }
        String prefix = SkinPngSanitizer.INVALID_DNA_MESSAGE + " (";
        if (msg.startsWith(prefix) && msg.endsWith(")")) {
            return msg.substring(prefix.length(), msg.length() - 1);
        }
        return msg;
    }

    private static String sanitizeSubjectName(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().replaceAll("[\\p{Cntrl}§]", "");
        if (trimmed.length() > 32) {
            trimmed = trimmed.substring(0, 32).trim();
        }
        return trimmed;
    }

    private void sendStatus(ServerPlayer player, boolean success, String message, String resolvedName, String resolvedSkinSource, boolean resolvedSlim) {
        ServerPlayNetworking.send(player, new GlobalBioLinkStatusPayload(
                this.worldPosition, success, message, resolvedName, resolvedSkinSource, resolvedSlim));
    }

    private void syncUpdate() {
        if (this.level != null) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.literal("Global Bio-Link Sequencer");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new DnaReconfiguratorMenu(containerId, playerInventory, this, this.data);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level != null) {
            if (this.synthesizing) {
                Containers.dropItemStack(this.level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        new ItemStack(BioSpliceRegistries.EMPTY_VIAL));
                this.synthesizing = false;
            }
            Containers.dropContents(this.level, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, items);
        output.putInt("reconstruction_percent", reconstructionPercent);
        output.putInt("assembly_status", assemblyStatus.id());
        output.putBoolean("synthesizing", synthesizing);
        output.putInt("trituration_ticks", triturationTicks);
        output.putString("pending_subject", pendingSubjectName);
        output.putString("pending_skin", pendingSkinSource);
        output.putBoolean("pending_slim", pendingSlim);
        output.putBoolean("pending_override", pendingOverrideName);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
        reconstructionPercent = Math.max(0, Math.min(100, input.getIntOr("reconstruction_percent", 0)));
        assemblyStatus = BioLinkStatus.fromId(input.getIntOr("assembly_status", BioLinkStatus.MISSING_ROUTER.id()));
        synthesizing = input.getBooleanOr("synthesizing", false);
        triturationTicks = Math.max(0, input.getIntOr("trituration_ticks", 0));
        pendingSubjectName = input.getStringOr("pending_subject", "");
        pendingSkinSource = input.getStringOr("pending_skin", "");
        pendingSlim = input.getBooleanOr("pending_slim", false);
        pendingOverrideName = input.getBooleanOr("pending_override", false);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, Direction direction) {
        return (index == 0 && stack.is(BioSpliceRegistries.EMPTY_VIAL))
                || (index == 2 && RawProteinRegistry.isRawProtein(stack));
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction direction) {
        return index == 1;
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
            syncUpdate();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
        syncUpdate();
    }

    @Override
    public boolean stillValid(Player player) {
        return this.level != null && player.distanceToSqr(
                this.worldPosition.getX() + 0.5,
                this.worldPosition.getY() + 0.5,
                this.worldPosition.getZ() + 0.5
        ) <= 256.0;
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
        syncUpdate();
    }
}
