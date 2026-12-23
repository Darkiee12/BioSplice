package dev.biosplice.identity;

import dev.biosplice.morph.MorphManager;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

public final class MorphDisplayNameResolver {
    public sealed interface ResolvedName permits ResolvedName.None, ResolvedName.Override {
        None NONE = new None();

        record None() implements ResolvedName {}

        record Override(String displayName) implements ResolvedName {}

        default Optional<String> asOptional() {
            return switch (this) {
                case None _ -> Optional.empty();
                case Override(String name) -> Optional.of(name);
            };
        }
    }

    private static volatile BiFunction<Integer, UUID, Optional<String>> clientLookup = (id, uuid) -> Optional.empty();

    private MorphDisplayNameResolver() {}

    public static void registerClientLookup(BiFunction<Integer, UUID, Optional<String>> lookup) {
        clientLookup = lookup != null ? lookup : (id, uuid) -> Optional.empty();
    }

    public static ResolvedName resolve(Player player) {
        if (player.level().isClientSide()) {
            return clientLookup.apply(player.getId(), player.getUUID())
                    .filter(s -> !s.isBlank())
                    .<ResolvedName>map(ResolvedName.Override::new)
                    .orElse(ResolvedName.NONE);
        }
        return resolveServer(player.getUUID());
    }

    public static ResolvedName resolveServer(UUID playerUuid) {
        Optional<String> morphName = MorphManager.activeDisplayName(playerUuid);
        if (MorphManager.hasCustomSubjectName(playerUuid) && morphName.isPresent()) {
            return new ResolvedName.Override(morphName.get());
        }
        if (PlayerDisguiseManager.getDisguise(playerUuid) instanceof PlayerDisguiseManager.DisguiseLookup.Active(PlayerDisguiseState disguise)
                && disguise.hasOverrideName()) {
            return new ResolvedName.Override(disguise.displayName());
        }
        return morphName
                .filter(s -> !s.isBlank())
                .<ResolvedName>map(ResolvedName.Override::new)
                .orElse(ResolvedName.NONE);
    }

    public static void refreshTabListName(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (!(server instanceof MinecraftServer)) {
            return;
        }
        server.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
                player
        ));
    }
}
