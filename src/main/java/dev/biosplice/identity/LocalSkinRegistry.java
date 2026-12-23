package dev.biosplice.identity;

import dev.biosplice.network.LocalSkinSyncPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class LocalSkinRegistry {
    private static final int MAX_ENTRIES = 64;

    private static final Map<String, byte[]> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
                    return size() > MAX_ENTRIES;
                }
            }
    );

    private LocalSkinRegistry() {}

    public static void init() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joining = handler.player;
            synchronized (CACHE) {
                for (Map.Entry<String, byte[]> entry : CACHE.entrySet()) {
                    ServerPlayNetworking.send(joining, new LocalSkinSyncPayload(entry.getKey(), entry.getValue()));
                }
            }
        });
    }

    public static SkinPngSanitizer.SanitizedSkin registerAndBroadcast(MinecraftServer server, byte[] rawBytes) {
        SkinPngSanitizer.SanitizedSkin sanitized = SkinPngSanitizer.sanitize(rawBytes);
        storeAndBroadcastSanitized(server, sanitized);
        return sanitized;
    }

    public static void storeAndBroadcastSanitized(MinecraftServer server, SkinPngSanitizer.SanitizedSkin sanitized) {
        boolean alreadyCached;
        synchronized (CACHE) {
            alreadyCached = CACHE.containsKey(sanitized.localKey());
            CACHE.put(sanitized.localKey(), sanitized.cleanPng().clone());
        }
        if (server instanceof MinecraftServer && !alreadyCached) {
            LocalSkinSyncPayload payload = new LocalSkinSyncPayload(sanitized.localKey(), sanitized.cleanPng().clone());
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                ServerPlayNetworking.send(online, payload);
            }
        }
    }

    public sealed interface SkinBytesLookup permits SkinBytesLookup.Missing, SkinBytesLookup.Present {
        enum Missing implements SkinBytesLookup { INSTANCE }

        record Present(byte[] pngBytes) implements SkinBytesLookup {}
    }

    public static SkinBytesLookup get(String localKey) {
        return CACHE.get(localKey) instanceof byte[] bytes
                ? new SkinBytesLookup.Present(bytes.clone())
                : SkinBytesLookup.Missing.INSTANCE;
    }

    public static void clear() {
        CACHE.clear();
    }
}
