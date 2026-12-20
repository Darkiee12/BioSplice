package dev.biosplice.identity;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

public final class SkinUplinkService {
    public record ResolvedSkin(String subjectName, String skinSource, boolean slim, boolean overrideName) {
    }

    public record Outcome(ResolvedSkin resolved, String errorMessage) {
        public boolean isSuccess() {
            return resolved != null && errorMessage == null;
        }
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
                throw new IllegalStateException(ex.getMessage() != null ? ex.getMessage() : "Could not download skin");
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
                    if (throwable != null) {
                        onMainThread.accept(new Outcome(null, unwrapError(throwable)));
                        return;
                    }
                    String finalName = customSubject.isEmpty() ? resolved.canonicalName() : customSubject;
                    onMainThread.accept(new Outcome(new ResolvedSkin(finalName, resolved.skinUrl(), resolved.slim(), true), null));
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
            if (throwable != null) {
                onMainThread.accept(new Outcome(null, unwrapError(throwable)));
                return;
            }
            String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
            onMainThread.accept(new Outcome(new ResolvedSkin(finalName, normalizedUrl, slim, false), null));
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
                    if (throwable != null) {
                        onMainThread.accept(new Outcome(null, unwrapError(throwable)));
                        return;
                    }
                    if (server != null) {
                        LocalSkinRegistry.storeAndBroadcastSanitized(server, sanitized);
                    }
                    String finalName = customSubject.isEmpty() ? "Subject" : customSubject;
                    onMainThread.accept(new Outcome(new ResolvedSkin(finalName, sanitized.localKey(), slim, false), null));
                }));
    }

    public static ServerPlayer findOnlinePlayer(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return null;
        }
        return server.getPlayerList().getPlayer(playerId);
    }

    public static String unwrapError(Throwable t) {
        Throwable cur = t;
        while (cur instanceof CompletionException && cur.getCause() != null) {
            cur = cur.getCause();
        }
        String msg = cur.getMessage();
        if (msg == null || msg.isBlank()) {
            return "Skin lookup failed";
        }
        String prefix = SkinPngSanitizer.INVALID_DNA_MESSAGE + " (";
        if (msg.startsWith(prefix) && msg.endsWith(")")) {
            return msg.substring(prefix.length(), msg.length() - 1);
        }
        return msg;
    }

    private static void dispatch(MinecraftServer server, Runnable task) {
        if (server != null) {
            server.execute(task);
        }
    }
}
