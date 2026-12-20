package dev.biosplice.client.compat.figura;

import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public final class FiguraCompatBootstrap {
    private static final MorphTransactionCoordinator.NoOpAvatarRuntimePort NO_OP =
            new MorphTransactionCoordinator.NoOpAvatarRuntimePort();

    private static boolean initialized = false;
    private static FiguraAvatarRuntimePort livePort = null;

    private FiguraCompatBootstrap() {}

    public static boolean isAvatarRuntimeModLoaded() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("figura") || loader.isModLoaded("nofigura");
    }

    public static boolean isBridgeAvailable() {
        ensureInitialized();
        return livePort != null;
    }

    public static MorphTransactionCoordinator.AvatarRuntimePort activePort() {
        ensureInitialized();
        return livePort != null ? livePort : NO_OP;
    }

    public static Optional<FiguraAvatarRuntimePort> livePort() {
        ensureInitialized();
        return Optional.ofNullable(livePort);
    }

    public static List<LocalAvatarDiscovery.DiscoveredAvatar> discoverLocalAvatars() {
        ensureInitialized();
        Path dir = livePort != null
                ? livePort.localAvatarDirectory()
                : LocalAvatarDiscovery.resolveAvatarsDirectory(null);
        return LocalAvatarDiscovery.refresh(dir);
    }

    private static synchronized void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;
        if (!isAvatarRuntimeModLoaded()) {
            return;
        }
        livePort = FiguraReflectionBridge.tryCreate()
                .map(FiguraAvatarRuntimePort::new)
                .orElse(null);
    }
}
