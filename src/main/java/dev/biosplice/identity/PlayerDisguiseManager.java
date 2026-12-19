package dev.biosplice.identity;

import dev.biosplice.network.PlayerDisguiseFeedbackPayload;
import dev.biosplice.network.PlayerDisguiseRequestPayload;
import dev.biosplice.network.PlayerDisguiseSyncPayload;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerDisguiseManager {
    private static final Map<UUID, PlayerDisguiseState> ACTIVE = new ConcurrentHashMap<>();

    private PlayerDisguiseManager() {}

    public static void init() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joining = handler.player;
            for (PlayerDisguiseState state : ACTIVE.values()) {
                ServerPlayNetworking.send(joining, toSyncPayload(state));
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                PlayerDisguiseCommands.register(dispatcher)
        );
    }

    public static void handleClientRequest(ServerPlayer player, PlayerDisguiseRequestPayload payload) {
        String mode = payload.mode() == null ? "" : payload.mode().trim().toUpperCase();
        switch (mode) {
            case "NAME" -> applyByUsername(player, payload.input());
            case "URL" -> applyByUrl(player, payload.input(), payload.slim());
            case "CLEAR" -> clearDisguise(player);
            default -> sendFeedback(player, false, "Unknown disguise mode: " + mode);
        }
    }

    public static void applyByUsername(ServerPlayer player, String username) {
        if (!MojangProfileResolver.isValidUsername(username)) {
            sendFeedback(player, false, "Invalid username. Use 3-16 letters, numbers, or underscores.");
            return;
        }
        String cleanName = username.trim();
        sendFeedback(player, true, "Searching Mojang profile for " + cleanName + "...");
        MinecraftServer server = player.level().getServer();
        UUID playerUuid = player.getUUID();

        MojangProfileResolver.resolveByUsernameAsync(cleanName).whenComplete((resolved, throwable) -> {
            if (server == null) {
                return;
            }
            server.execute(() -> {
                ServerPlayer livePlayer = server.getPlayerList().getPlayer(playerUuid);
                if (livePlayer == null) {
                    return;
                }
                if (throwable != null) {
                    Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null
                            ? throwable.getCause()
                            : throwable;
                    String err = cause.getMessage() != null ? cause.getMessage() : "Could not resolve Mojang player.";
                    sendFeedback(livePlayer, false, err);
                    return;
                }
                if (PlayerShape.getCurrentShape(livePlayer) != null) {
                    PlayerShape.updateShapes(livePlayer, null);
                }
                PlayerDisguiseState state = new PlayerDisguiseState(
                        playerUuid,
                        resolved.canonicalName(),
                        resolved.skinUrl(),
                        resolved.slim(),
                        true
                );
                ACTIVE.put(playerUuid, state);
                broadcast(server, toSyncPayload(state));
                String modelLabel = resolved.slim() ? "Slim" : "Classic";
                sendFeedback(livePlayer, true, "Disguised as " + resolved.canonicalName() + " (" + modelLabel + ", skin + name).");
            });
        });
    }

    public static void applyByUrl(ServerPlayer player, String rawUrl, boolean slim) {
        String normalizedUrl;
        try {
            normalizedUrl = MojangProfileResolver.validateSkinUrl(rawUrl);
        } catch (IllegalArgumentException ex) {
            sendFeedback(player, false, ex.getMessage());
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        if (PlayerShape.getCurrentShape(player) != null) {
            PlayerShape.updateShapes(player, null);
        }
        PlayerDisguiseState state = new PlayerDisguiseState(
                player.getUUID(),
                "",
                normalizedUrl,
                slim,
                false
        );
        ACTIVE.put(player.getUUID(), state);
        broadcast(server, toSyncPayload(state));
        String modelLabel = slim ? "Slim" : "Classic";
        sendFeedback(player, true, "Applied custom skin URL (" + modelLabel + ", original name kept).");
    }

    public static void clearDisguise(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        PlayerDisguiseState removed = ACTIVE.remove(player.getUUID());
        broadcast(server, new PlayerDisguiseSyncPayload(player.getUUID(), false, "", "", false, false));
        if (removed != null) {
            sendFeedback(player, true, "Restored your original skin and name.");
        } else {
            sendFeedback(player, true, "You are already using your original skin and name.");
        }
    }

    public static PlayerDisguiseState getDisguise(UUID playerUuid) {
        return ACTIVE.get(playerUuid);
    }

    private static PlayerDisguiseSyncPayload toSyncPayload(PlayerDisguiseState state) {
        return new PlayerDisguiseSyncPayload(
                state.playerUuid(),
                true,
                state.displayName() == null ? "" : state.displayName(),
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
