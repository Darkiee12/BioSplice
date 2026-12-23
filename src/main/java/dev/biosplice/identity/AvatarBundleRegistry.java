package dev.biosplice.identity;

import dev.biosplice.domain.avatar.AvatarBundleArchive;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.network.AvatarBundleChunkC2SPayload;
import dev.biosplice.network.AvatarBundleChunkS2CPayload;
import dev.biosplice.util.CacheScope;
import dev.biosplice.util.ScopedCacheRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AvatarBundleRegistry {
    private static final int MAX_CACHED_BUNDLES = 24;

    private static final Map<String, byte[]> COMPLETED_BUNDLES = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
                    return size() > MAX_CACHED_BUNDLES;
                }
            }
    );

    private static final Map<UUID, AvatarBundleArchive.ChunkAccumulator> PENDING_UPLOADS = new HashMap<>();
    private static final Map<UUID, String> ACTIVE_OWNER_HASH = new HashMap<>();
    private static final Map<UUID, Set<String>> SENT_TO_WATCHER = new HashMap<>();

    private AvatarBundleRegistry() {}

    public static void init() {
        ScopedCacheRegistry.register(CacheScope.SERVER_LIFECYCLE, AvatarBundleRegistry::clearAll);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joining = handler.player;
            SENT_TO_WATCHER.remove(joining.getUUID());
            for (Map.Entry<UUID, String> entry : ACTIVE_OWNER_HASH.entrySet()) {
                if (!entry.getKey().equals(joining.getUUID())) {
                    syncToWatcherIfCached(joining, entry.getKey(), entry.getValue());
                }
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.player.getUUID();
            PENDING_UPLOADS.remove(id);
            SENT_TO_WATCHER.remove(id);
            ACTIVE_OWNER_HASH.remove(id);
        });
    }

    public static void onChunkFromClient(ServerPlayer sender, AvatarBundleChunkC2SPayload payload) {
        UUID senderId = sender.getUUID();
        String hash = payload.contentHash();
        if (!MorphManager.hasActiveCustomAvatarHash(senderId, hash)) {
            PENDING_UPLOADS.remove(senderId);
            return;
        }
        AvatarBundleArchive.ChunkAccumulator acc;
        if (PENDING_UPLOADS.get(senderId) instanceof AvatarBundleArchive.ChunkAccumulator existing
                && existing.contentHash().equals(hash)
                && existing.totalChunks() == payload.totalChunks()) {
            acc = existing;
        } else {
            acc = new AvatarBundleArchive.ChunkAccumulator(hash, payload.totalChunks());
            PENDING_UPLOADS.put(senderId, acc);
        }
        switch (acc.accept(payload.chunkIndex(), payload.data())) {
            case AvatarBundleArchive.ChunkAcceptResult.Incomplete _ -> {}
            case AvatarBundleArchive.ChunkAcceptResult.Invalid _ -> PENDING_UPLOADS.remove(senderId);
            case AvatarBundleArchive.ChunkAcceptResult.Complete(String completedHash, byte[] fullBytes) -> {
                PENDING_UPLOADS.remove(senderId);
                if (!AvatarBundleArchive.verifyZipDigest(fullBytes, completedHash)) {
                    return;
                }
                COMPLETED_BUNDLES.put(completedHash, fullBytes);
                ACTIVE_OWNER_HASH.put(senderId, completedHash);
                if (sender.level().getServer() instanceof MinecraftServer server) {
                    for (ServerPlayer watcher : server.getPlayerList().getPlayers()) {
                        if (!watcher.getUUID().equals(senderId)) {
                            syncToWatcherIfCached(watcher, senderId, completedHash);
                        }
                    }
                }
            }
        }
    }

    public static void syncToWatcherIfCached(ServerPlayer watcher, UUID ownerUuid, String contentHash) {
        if (watcher.getUUID().equals(ownerUuid)) {
            return;
        }
        if (!(COMPLETED_BUNDLES.get(contentHash) instanceof byte[] archiveBytes)) {
            return;
        }
        Set<String> sent = SENT_TO_WATCHER.computeIfAbsent(watcher.getUUID(), ignored -> new HashSet<>());
        if (!sent.add(contentHash)) {
            return;
        }
        List<byte[]> chunks = AvatarBundleArchive.splitChunks(archiveBytes);
        int total = chunks.size();
        for (int i = 0; i < total; i++) {
            ServerPlayNetworking.send(watcher, new AvatarBundleChunkS2CPayload(ownerUuid, contentHash, i, total, chunks.get(i)));
        }
    }

    public static void clearOwner(UUID ownerUuid) {
        ACTIVE_OWNER_HASH.remove(ownerUuid);
        PENDING_UPLOADS.remove(ownerUuid);
    }

    public static void clearAll() {
        COMPLETED_BUNDLES.clear();
        PENDING_UPLOADS.clear();
        ACTIVE_OWNER_HASH.clear();
        SENT_TO_WATCHER.clear();
    }
}
