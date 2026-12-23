package dev.biosplice.identity;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

public final class SkinUplinkService {
    public record ResolvedSkin(String subjectName, String skinSource, boolean slim, boolean overrideName) {
    }

    public sealed interface Outcome permits Outcome.Success, Outcome.Failure {
        record Success(ResolvedSkin resolved) implements Outcome {}
        record Failure(String errorMessage) implements Outcome {}
    }

    private SkinUplinkService() {
    }

    public static CompletableFuture<SkinPngSanitizer.SanitizedSkin> downloadAndValidatePngAsync(String url) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                byte[] raw = MojangProfileResolver.downloadValidatedSkinBytes(url, SkinPngSanitizer.MAX_INPUT_BYTES);
                return SkinPngSanitizer.sanitize(raw);
            } catch (SkinPngSanitizer.InvalidSkinException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IllegalStateException(ex.getMessage() instanceof String msg ? msg : "Could not download skin");
            }
        });
    }

    public static void resolveMojangAsync(
            MinecraftServer server,
            String rawUsername,
            String customSubject,
            Consumer<Outcome> onMainThread
    ) {
        MojangProfileResolver.resolveByUsernameAsync(rawUsername.trim())
                .thenCompose(resolved -> downloadAndValidatePngAsync(resolved.skinUrl()).thenApply(sanitized -> resolved))
                .whenComplete((resolved, throwable) -> dispatch(server, () -> {
                    if (throwable instanceof Throwable err) {
                        onMainThread.accept(new Outcome.Failure(unwrapError(err)));
                        return;
                    }
                    String finalName = customSubject.isEmpty() ? resolved.canonicalName() : customSubject;
                    onMainThread.accept(new Outcome.Success(new ResolvedSkin(finalName, resolved.skinUrl(), resolved.slim(), true)));
                }));
    }

    public static void resolveUrlAsync(
            MinecraftServer server,
            String normalizedUrl,
            String customSubject,
            boolean slim,
            Consumer<Outcome> onMainThread
    ) {
        downloadAndValidatePngAsync(normalizedUrl).whenComplete((sanitized, throwable) -> dispatch(server, () -> {
            if (throwable instanceof Throwable err) {
                onMainThread.accept(new Outcome.Failure(unwrapError(err)));
                return;
            }
            String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
            onMainThread.accept(new Outcome.Success(new ResolvedSkin(finalName, normalizedUrl, slim, false)));
        }));
    }

    public static void resolveLocalAsync(
            MinecraftServer server,
            byte[] pngBytes,
            String customSubject,
            boolean slim,
            Consumer<Outcome> onMainThread
    ) {
        byte[] copy = pngBytes.clone();
        CompletableFuture.supplyAsync(() -> SkinPngSanitizer.sanitize(copy))
                .whenComplete((sanitized, throwable) -> dispatch(server, () -> {
                    if (throwable instanceof Throwable err) {
                        onMainThread.accept(new Outcome.Failure(unwrapError(err)));
                        return;
                    }
                    LocalSkinRegistry.storeAndBroadcastSanitized(server, sanitized);
                    String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
                    onMainThread.accept(new Outcome.Success(new ResolvedSkin(finalName, sanitized.localKey(), slim, false)));
                }));
    }

    public sealed interface OnlinePlayerLookup permits OnlinePlayerLookup.Offline, OnlinePlayerLookup.Online {
        enum Offline implements OnlinePlayerLookup { INSTANCE }

        record Online(ServerPlayer player) implements OnlinePlayerLookup {}
    }

    public static OnlinePlayerLookup findOnlinePlayer(MinecraftServer server, UUID playerId) {
        return server.getPlayerList().getPlayer(playerId) instanceof ServerPlayer live
                ? new OnlinePlayerLookup.Online(live)
                : OnlinePlayerLookup.Offline.INSTANCE;
    }

    public static String unwrapError(Throwable t) {
        Throwable cur = t;
        while (cur instanceof CompletionException ce && ce.getCause() instanceof Throwable cause) {
            cur = cause;
        }
        String msg = cur.getMessage();
        if (!(msg instanceof String) || msg.isBlank()) {
            return "Skin lookup failed";
        }
        String prefix = SkinPngSanitizer.INVALID_DNA_MESSAGE + " (";
        if (msg.startsWith(prefix) && msg.endsWith(")")) {
            return msg.substring(prefix.length(), msg.length() - 1);
        }
        return msg;
    }

    private static void dispatch(MinecraftServer server, Runnable task) {
        if (server instanceof MinecraftServer) {
            server.execute(task);
        }
    }
}
