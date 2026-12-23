package dev.biosplice.identity;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.network.PlayerDisguiseFeedbackPayload;
import dev.biosplice.network.PlayerDisguiseRequestPayload;
import dev.biosplice.network.PlayerDisguiseSyncPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

public final class PlayerDisguiseManager {
    private static final Map<UUID, PlayerDisguiseState> ACTIVE = new ConcurrentHashMap<>();

    private PlayerDisguiseManager() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ACTIVE.clear());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.player.getUUID();
            if (ACTIVE.remove(uuid) instanceof PlayerDisguiseState) {
                PlayerDisguiseSyncPayload clear = new PlayerDisguiseSyncPayload(uuid, false, "", "", false, false);
                for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                    if (!online.getUUID().equals(uuid)) {
                        ServerPlayNetworking.send(online, clear);
                    }
                }
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joining = handler.player;
            for (PlayerDisguiseState state : ACTIVE.values()) {
                ServerPlayNetworking.send(joining, toSyncPayload(state));
            }
        });
    }

    public static void handleClientRequest(ServerPlayer player, PlayerDisguiseRequestPayload payload) {
        sendFeedback(player, false, "Direct hotkey sequencing is disabled. Build a Bio-Replicator (Core + Port + Glass Cylinder + ACA/CHC/ACA Roof + Router & Dish).");
    }

    private static boolean hasValidVialContainer(ServerPlayer player) {
        if (player.isCreative()) {
            return true;
        }
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        return main.is(BioSpliceRegistries.EMPTY_VIAL)
                || main.is(BioSpliceRegistries.DNA_VIAL)
                || off.is(BioSpliceRegistries.EMPTY_VIAL)
                || off.is(BioSpliceRegistries.DNA_VIAL);
    }

    private static boolean deliverImprintedVial(ServerPlayer player, DnaVialComponent dna) {
        ItemStack vial = new ItemStack(BioSpliceRegistries.DNA_VIAL);
        vial.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, dna);

        if (!player.isCreative()) {
            ItemStack main = player.getMainHandItem();
            ItemStack off = player.getOffhandItem();
            if (main.is(BioSpliceRegistries.EMPTY_VIAL)) {
                main.shrink(1);
            } else if (main.is(BioSpliceRegistries.DNA_VIAL)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, vial);
                playImprintSound(player);
                return true;
            } else if (off.is(BioSpliceRegistries.EMPTY_VIAL)) {
                off.shrink(1);
            } else if (off.is(BioSpliceRegistries.DNA_VIAL)) {
                player.setItemInHand(InteractionHand.OFF_HAND, vial);
                playImprintSound(player);
                return true;
            } else {
                return false;
            }
        }

        if (!player.getInventory().add(vial) && player.level() instanceof ServerLevel sl) {
            player.spawnAtLocation(sl, vial);
        }
        playImprintSound(player);
        return true;
    }

    private static void playImprintSound(ServerPlayer player) {
        WorldAudio.play(player.level(), player.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.7f, 1.35f);
    }

    public static void imprintByUsername(ServerPlayer player, String username) {
        if (!MojangProfileResolver.isValidUsername(username)) {
            sendFeedback(player, false, "Invalid username. Use 3-16 letters, numbers, or underscores.");
            return;
        }
        if (!hasValidVialContainer(player)) {
            sendFeedback(player, false, "Hold an Empty Bio-Vial (or DNA Vial) to imprint Player DNA.");
            return;
        }
        String cleanName = username.trim();
        sendFeedback(player, true, "Sequencing Mojang DNA for " + cleanName + "...");
        MinecraftServer server = player.level().getServer();
        UUID playerUuid = player.getUUID();

        if (!(server instanceof MinecraftServer liveServer)) {
            return;
        }
        MojangProfileResolver.resolveByUsernameAsync(cleanName).whenComplete((resolved, throwable) -> {
            liveServer.execute(() -> {
                if (!(liveServer.getPlayerList().getPlayer(playerUuid) instanceof ServerPlayer livePlayer)) {
                    return;
                }
                if (throwable instanceof Throwable failed) {
                    Throwable cause = failed instanceof CompletionException && failed.getCause() instanceof Throwable inner
                            ? inner
                            : failed;
                    String err = cause.getMessage() instanceof String m ? m : "Could not resolve Mojang player.";
                    sendFeedback(livePlayer, false, err);
                    return;
                }
                DnaVialComponent dna = DnaVialComponent.externalPlayer(
                        resolved.canonicalName(),
                        resolved.skinUrl(),
                        resolved.slim(),
                        true
                );
                if (!deliverImprintedVial(livePlayer, dna)) {
                    sendFeedback(livePlayer, false, "Hold an Empty Bio-Vial (or DNA Vial) to imprint Player DNA.");
                    return;
                }
                String modelLabel = resolved.slim() ? "Slim" : "Classic";
                sendFeedback(livePlayer, true, "Imprinted DNA Vial: " + resolved.canonicalName() + " (" + modelLabel + ", Skin + Name). Splice & use in Pod!");
            });
        });
    }

    public static void imprintByUrl(ServerPlayer player, String rawUrl, boolean slim) {
        String normalizedUrl;
        try {
            normalizedUrl = MojangProfileResolver.validateSkinUrl(rawUrl);
        } catch (IllegalArgumentException ex) {
            sendFeedback(player, false, ex.getMessage() instanceof String msg ? msg : "Invalid skin URL");
            return;
        }
        if (!hasValidVialContainer(player)) {
            sendFeedback(player, false, "Hold an Empty Bio-Vial (or DNA Vial) to imprint Skin DNA.");
            return;
        }
        DnaVialComponent dna = DnaVialComponent.externalPlayer("", normalizedUrl, slim, false);
        if (!deliverImprintedVial(player, dna)) {
            sendFeedback(player, false, "Hold an Empty Bio-Vial (or DNA Vial) to imprint Skin DNA.");
            return;
        }
        String modelLabel = slim ? "Slim" : "Classic";
        sendFeedback(player, true, "Imprinted Custom Skin Vial (" + modelLabel + ", Name Kept). Splice & use in Pod!");
    }

    public static void imprintSelfVial(ServerPlayer player) {
        if (!hasValidVialContainer(player)) {
            sendFeedback(player, false, "Hold an Empty Bio-Vial (or DNA Vial) to imprint your own DNA.");
            return;
        }
        DnaVialComponent selfDna = DnaVialComponent.playerBlood(
                player.getStringUUID(),
                player.getName().getString(),
                DnaVialComponent.PLAYER_TARGET_90 * 2.0,
                0L
        );
        if (!deliverImprintedVial(player, selfDna)) {
            sendFeedback(player, false, "Hold an Empty Bio-Vial (or DNA Vial) to imprint your own DNA.");
            return;
        }
        sendFeedback(player, true, "Imprinted Original Identity Vial. Splice & run in Pod to restore!");
    }

    public static void applyFromTransformation(ServerPlayer player, DnaVialComponent targetDna) {
        if (!(player.level().getServer() instanceof MinecraftServer server) || !targetDna.hasCustomSkinUrl()) {
            return;
        }
        PlayerDisguiseState state = new PlayerDisguiseState(
                player.getUUID(),
                targetDna.overridesPlayerName() ? targetDna.ownerName() : "",
                targetDna.customSkinUrl(),
                targetDna.isCustomSkinSlim(),
                targetDna.overridesPlayerName()
        );
        ACTIVE.put(player.getUUID(), state);
        broadcast(server, toSyncPayload(state));
        MorphDisplayNameResolver.refreshTabListName(player);
    }

    public static void clearFromTransformation(ServerPlayer player) {
        if (!(player.level().getServer() instanceof MinecraftServer server)) {
            return;
        }
        if (ACTIVE.remove(player.getUUID()) instanceof PlayerDisguiseState) {
            broadcast(server, new PlayerDisguiseSyncPayload(player.getUUID(), false, "", "", false, false));
            MorphDisplayNameResolver.refreshTabListName(player);
        }
    }

    public sealed interface DisguiseLookup permits DisguiseLookup.None, DisguiseLookup.Active {
        enum None implements DisguiseLookup { INSTANCE }

        record Active(PlayerDisguiseState state) implements DisguiseLookup {}
    }

    public static DisguiseLookup getDisguise(UUID playerUuid) {
        return ACTIVE.get(playerUuid) instanceof PlayerDisguiseState state
                ? new DisguiseLookup.Active(state)
                : DisguiseLookup.None.INSTANCE;
    }

    private static PlayerDisguiseSyncPayload toSyncPayload(PlayerDisguiseState state) {
        return new PlayerDisguiseSyncPayload(
                state.playerUuid(),
                true,
                state.displayName(),
                state.skinUrl(),
                state.slim(),
                state.overrideName()
        );
    }

    private static void broadcast(MinecraftServer server, PlayerDisguiseSyncPayload payload) {
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            ServerPlayNetworking.send(online, payload);
        }
    }

    private static void sendFeedback(ServerPlayer player, boolean success, String message) {
        ServerPlayNetworking.send(player, new PlayerDisguiseFeedbackPayload(success, message));
        player.sendSystemMessage(Component.literal("[BioSplice] " + message)
                .withStyle(success ? ChatFormatting.AQUA : ChatFormatting.RED));
    }
}
