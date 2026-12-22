package dev.biosplice.client.compat.figura;

import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public final class FiguraCompatBootstrap {
    private sealed interface BridgeState permits BridgeState.Uninitialized, BridgeState.Unavailable, BridgeState.Ready {
        record Uninitialized() implements BridgeState {
            static final Uninitialized INSTANCE = new Uninitialized();
        }

        record Unavailable() implements BridgeState {
            static final Unavailable INSTANCE = new Unavailable();
        }

        record Ready(FiguraAvatarRuntimePort port) implements BridgeState {}
    }

    private static final MorphTransactionCoordinator.NoOpAvatarRuntimePort NO_OP =
            new MorphTransactionCoordinator.NoOpAvatarRuntimePort();

    private static BridgeState state = BridgeState.Uninitialized.INSTANCE;

    private FiguraCompatBootstrap() {}

    public static boolean isAvatarRuntimeModLoaded() {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.isModLoaded("figura") || loader.isModLoaded("nofigura");
    }

    public static boolean isBridgeAvailable() {
        return ensureInitialized() instanceof BridgeState.Ready;
    }

    public static MorphTransactionCoordinator.AvatarRuntimePort activePort() {
        return switch (ensureInitialized()) {
            case BridgeState.Ready ready -> ready.port();
            case BridgeState.Uninitialized ignored -> NO_OP;
            case BridgeState.Unavailable ignored -> NO_OP;
        };
    }

    public static Optional<FiguraAvatarRuntimePort> livePort() {
        return switch (ensureInitialized()) {
            case BridgeState.Ready ready -> Optional.of(ready.port());
            case BridgeState.Uninitialized ignored -> Optional.empty();
            case BridgeState.Unavailable ignored -> Optional.empty();
        };
    }

    public static List<LocalAvatarDiscovery.DiscoveredAvatar> discoverLocalAvatars() {
        Path dir = switch (ensureInitialized()) {
            case BridgeState.Ready ready -> ready.port().localAvatarDirectory();
            case BridgeState.Uninitialized ignored -> LocalAvatarDiscovery.resolveDefaultAvatarsDirectory();
            case BridgeState.Unavailable ignored -> LocalAvatarDiscovery.resolveDefaultAvatarsDirectory();
        };
        return LocalAvatarDiscovery.refresh(dir);
    }

    private static synchronized BridgeState ensureInitialized() {
        if (!(state instanceof BridgeState.Uninitialized)) {
            return state;
        }
        if (!isAvatarRuntimeModLoaded()) {
            state = BridgeState.Unavailable.INSTANCE;
            return state;
        }
        state = FiguraReflectionBridge.tryCreate()
                .<BridgeState>map(bridge -> new BridgeState.Ready(new FiguraAvatarRuntimePort(bridge)))
                .orElse(BridgeState.Unavailable.INSTANCE);
        return state;
    }
}
