package dev.biosplice.client.compat.figura;

import dev.biosplice.domain.avatar.AvatarBundleArchive;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.network.AvatarBundleChunkC2SPayload;
import dev.biosplice.network.AvatarBundleChunkS2CPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

final class ClientAvatarBundleStore {
    private static final String CACHE_DIR_NAME = "biosplice_remote_avatars";
    private static final int MAX_CACHED_DISK_BUNDLES = 32;

    private static final Set<String> UPLOADED_HASHES = ConcurrentHashMap.newKeySet();
    private static final Set<String> IN_FLIGHT_UNPACKS = ConcurrentHashMap.newKeySet();
    private static final Map<String, AvatarBundleArchive.ChunkAccumulator> INCOMING_BUNDLES = new HashMap<>();
    private static final Map<String, Path> CACHED_REMOTE_BUNDLES = new ConcurrentHashMap<>();

    private ClientAvatarBundleStore() {}

    static Optional<Path> resolveCachedDirectory(Minecraft mc, String contentHash) {
        if (CACHED_REMOTE_BUNDLES.get(contentHash) instanceof Path cached) {
            if (Files.isDirectory(cached)) {
                return Optional.of(cached);
            }
            CACHED_REMOTE_BUNDLES.remove(contentHash, cached);
        }
        Optional<Path> onDisk = AvatarBundleArchive.findCachedDirectory(cacheRoot(mc), contentHash);
        onDisk.ifPresent(dir -> CACHED_REMOTE_BUNDLES.put(contentHash, dir));
        return onDisk;
    }

    static void uploadLocalBundleIfNeeded(Minecraft mc, FiguraAvatarRuntimePort port, AvatarRef avatarRef) {
        if (!ClientPlayNetworking.canSend(AvatarBundleChunkC2SPayload.TYPE)) {
            return;
        }
        String hash = avatarRef.contentHash().toHex();
        if (!UPLOADED_HASHES.add(hash)) {
            return;
        }
        Optional<Path> sourcePath = port.resolveLocalSourcePath(avatarRef);
        if (sourcePath.isEmpty()) {
            UPLOADED_HASHES.remove(hash);
            return;
        }
        Path source = sourcePath.get();
        Util.ioPool().execute(() -> {
            if (AvatarBundleArchive.pack(source) instanceof AvatarBundleArchive.PackResult.Packed(byte[] zipBytes)) {
                List<byte[]> chunks = AvatarBundleArchive.splitChunks(zipBytes);
                mc.execute(() -> {
                    if (!ClientPlayNetworking.canSend(AvatarBundleChunkC2SPayload.TYPE)) {
                        UPLOADED_HASHES.remove(hash);
                        return;
                    }
                    int total = chunks.size();
                    for (int i = 0; i < total; i++) {
                        ClientPlayNetworking.send(new AvatarBundleChunkC2SPayload(hash, i, total, chunks.get(i)));
                    }
                });
            } else {
                UPLOADED_HASHES.remove(hash);
            }
        });
    }

    static void handleRemoteBundleChunk(
            Minecraft mc,
            AvatarBundleChunkS2CPayload payload,
            BiConsumer<UUID, Path> onReady
    ) {
        if (mc.player instanceof LocalPlayer lp && lp.getUUID().equals(payload.ownerUuid())) {
            return;
        }
        Optional<Path> alreadyCached = resolveCachedDirectory(mc, payload.contentHash());
        if (alreadyCached.isPresent()) {
            onReady.accept(payload.ownerUuid(), alreadyCached.get());
            return;
        }
        String key = payload.ownerUuid() + ":" + payload.contentHash();
        AvatarBundleArchive.ChunkAccumulator acc;
        if (INCOMING_BUNDLES.get(key) instanceof AvatarBundleArchive.ChunkAccumulator existing
                && existing.contentHash().equals(payload.contentHash())
                && existing.totalChunks() == payload.totalChunks()) {
            acc = existing;
        } else {
            acc = new AvatarBundleArchive.ChunkAccumulator(payload.contentHash(), payload.totalChunks());
            INCOMING_BUNDLES.put(key, acc);
        }
        switch (acc.accept(payload.chunkIndex(), payload.data())) {
            case AvatarBundleArchive.ChunkAcceptResult.Incomplete _ -> {}
            case AvatarBundleArchive.ChunkAcceptResult.Invalid _ -> INCOMING_BUNDLES.remove(key);
            case AvatarBundleArchive.ChunkAcceptResult.Complete(String completedHash, byte[] fullBytes) -> {
                INCOMING_BUNDLES.remove(key);
                if (!IN_FLIGHT_UNPACKS.add(completedHash)) {
                    return;
                }
                Path cacheRoot = cacheRoot(mc);
                UUID ownerUuid = payload.ownerUuid();
                Util.ioPool().execute(() -> {
                    try {
                        if (AvatarBundleArchive.unpackToCache(cacheRoot, completedHash, fullBytes)
                                instanceof AvatarBundleArchive.UnpackResult.Ready(Path dir)) {
                            AvatarBundleArchive.pruneCache(cacheRoot, MAX_CACHED_DISK_BUNDLES);
                            CACHED_REMOTE_BUNDLES.put(completedHash, dir);
                            mc.execute(() -> onReady.accept(ownerUuid, dir));
                        }
                    } finally {
                        IN_FLIGHT_UNPACKS.remove(completedHash);
                    }
                });
            }
        }
    }

    static void reset() {
        UPLOADED_HASHES.clear();
        INCOMING_BUNDLES.clear();
        IN_FLIGHT_UNPACKS.clear();
        CACHED_REMOTE_BUNDLES.clear();
    }

    private static Path cacheRoot(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve(CACHE_DIR_NAME);
    }
}
