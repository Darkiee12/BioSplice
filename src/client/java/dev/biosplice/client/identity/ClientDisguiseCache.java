package dev.biosplice.client.identity;

import dev.biosplice.util.BoundedResourceCache;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.NativeImage;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.PlayerDisguiseState;
import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.network.PlayerDisguiseFeedbackPayload;
import dev.biosplice.network.PlayerDisguiseSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ClientDisguiseCache {
    private static final int MAX_SKIN_BYTES = 2 * 1024 * 1024;
    private static final String USER_AGENT = "BioSplice-Identity/1.0";

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static final ExecutorService DOWNLOAD_POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "biosplice-skin-loader");
        t.setDaemon(true);
        return t;
    });

    private static final Map<UUID, PlayerDisguiseState> ACTIVE = new ConcurrentHashMap<>();
    private static final Map<UUID, PlayerDisguiseState> PREVIEW_SKINS = new ConcurrentHashMap<>();
    private static final dev.biosplice.util.BoundedResourceCache<String, Identifier> SKIN_TEXTURES =
            new dev.biosplice.util.BoundedResourceCache<>(128, dev.biosplice.util.CacheScope.CLIENT_SESSION, ClientDisguiseCache::releaseSkinTexture);
    private static final dev.biosplice.util.BoundedResourceCache<String, int[]> SKIN_PIXELS =
            new dev.biosplice.util.BoundedResourceCache<>(128, dev.biosplice.util.CacheScope.CLIENT_SESSION, dev.biosplice.util.BoundedResourceCache.noOpDisposer());
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final dev.biosplice.util.BoundedResourceCache<String, String> FAILED_URLS =
            new dev.biosplice.util.BoundedResourceCache<>(256, dev.biosplice.util.CacheScope.CLIENT_SESSION, dev.biosplice.util.BoundedResourceCache.noOpDisposer());

    private static final ThreadLocal<Boolean> SUPPRESS_DISGUISE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile String lastFeedbackMessage = "";
    private static volatile boolean lastFeedbackSuccess = true;
    public sealed interface BioLinkStatusSlot permits BioLinkStatusSlot.Empty, BioLinkStatusSlot.Received {
        enum Empty implements BioLinkStatusSlot { INSTANCE }
        record Received(GlobalBioLinkStatusPayload payload) implements BioLinkStatusSlot {}
    }

    private static volatile BioLinkStatusSlot lastBioLinkStatus = BioLinkStatusSlot.Empty.INSTANCE;

    private ClientDisguiseCache() {}

    public static boolean isDisguiseSuppressed() {
        return Boolean.TRUE.equals(SUPPRESS_DISGUISE.get());
    }

    public static void setDisguiseSuppressed(boolean suppressed) {
        SUPPRESS_DISGUISE.set(suppressed);
    }

    public static PlayerSkin getOriginalSkin(net.minecraft.client.multiplayer.PlayerInfo info) {
        boolean prev = isDisguiseSuppressed();
        SUPPRESS_DISGUISE.set(true);
        try {
            return info.getSkin();
        } finally {
            SUPPRESS_DISGUISE.set(prev);
        }
    }

    public static void onSync(PlayerDisguiseSyncPayload payload) {
        if (!payload.active()) {
            ACTIVE.remove(payload.playerUuid());
            return;
        }
        PlayerDisguiseState state = new PlayerDisguiseState(
                payload.playerUuid(),
                payload.displayName(),
                payload.skinUrl(),
                payload.slim(),
                payload.overrideName()
        );
        ACTIVE.put(payload.playerUuid(), state);
        if (!state.skinUrl().isBlank()) {
            FAILED_URLS.remove(state.skinUrl());
            ensureSkinDownloaded(state.skinUrl());
        }
    }

    public static void onFeedback(PlayerDisguiseFeedbackPayload payload) {
        lastFeedbackSuccess = payload.success();
        lastFeedbackMessage = payload.message();
    }

    public static String lastFeedbackMessage() {
        return lastFeedbackMessage;
    }

    public static boolean lastFeedbackSuccess() {
        return lastFeedbackSuccess;
    }

    public static void setLocalFeedback(boolean success, String message) {
        lastFeedbackSuccess = success;
        lastFeedbackMessage = message;
    }

    public sealed interface DisguiseLookup permits DisguiseLookup.None, DisguiseLookup.Active {
        enum None implements DisguiseLookup { INSTANCE }
        record Active(PlayerDisguiseState state) implements DisguiseLookup {}
    }

    public sealed interface OverrideName permits OverrideName.None, OverrideName.Named {
        enum None implements OverrideName { INSTANCE }
        record Named(String name) implements OverrideName {}
    }

    public sealed interface SkinTextureResult permits SkinTextureResult.Pending, SkinTextureResult.Ready {
        enum Pending implements SkinTextureResult { INSTANCE }
        record Ready(Identifier texture) implements SkinTextureResult {}
    }

    public sealed interface SkinPixelsResult permits SkinPixelsResult.Pending, SkinPixelsResult.Ready {
        enum Pending implements SkinPixelsResult { INSTANCE }
        record Ready(int[] pixels) implements SkinPixelsResult {}
    }

    public sealed interface CustomSkinResult permits CustomSkinResult.Unchanged, CustomSkinResult.Custom {
        enum Unchanged implements CustomSkinResult { INSTANCE }
        record Custom(PlayerSkin skin) implements CustomSkinResult {}
    }

    public sealed interface DownloadError permits DownloadError.None, DownloadError.Failed {
        enum None implements DownloadError { INSTANCE }
        record Failed(String message) implements DownloadError {}
    }

    public static DisguiseLookup getActiveDisguise(UUID playerUuid) {
        return ACTIVE.get(playerUuid) instanceof PlayerDisguiseState state
                ? new DisguiseLookup.Active(state)
                : DisguiseLookup.None.INSTANCE;
    }

    public static OverrideName getOverrideName(UUID playerUuid) {
        return getActiveDisguise(playerUuid) instanceof DisguiseLookup.Active(PlayerDisguiseState state)
                && state.hasOverrideName()
                ? new OverrideName.Named(state.displayName())
                : OverrideName.None.INSTANCE;
    }

    public static SkinTextureResult getOrDownloadSkinTexture(String skinUrl) {
        if (skinUrl.isBlank()) {
            return SkinTextureResult.Pending.INSTANCE;
        }
        if (SKIN_TEXTURES.lookup(skinUrl) instanceof BoundedResourceCache.Lookup.Hit<Identifier>(Identifier texId)) {
            return new SkinTextureResult.Ready(texId);
        }
        if (!FAILED_URLS.containsKey(skinUrl)) {
            ensureSkinDownloaded(skinUrl);
        }
        return SkinTextureResult.Pending.INSTANCE;
    }

    public static SkinPixelsResult getSkinPixels(String skinUrl) {
        if (skinUrl.isBlank()) {
            return SkinPixelsResult.Pending.INSTANCE;
        }
        if (SKIN_PIXELS.lookup(skinUrl) instanceof BoundedResourceCache.Lookup.Hit<int[]>(int[] pixels)) {
            return new SkinPixelsResult.Ready(pixels);
        }
        if (!FAILED_URLS.containsKey(skinUrl)) {
            ensureSkinDownloaded(skinUrl);
        }
        return SkinPixelsResult.Pending.INSTANCE;
    }

    public static void registerPreviewSkin(UUID previewUuid, String skinUrl, boolean slim) {
        if (skinUrl.isBlank()) {
            return;
        }
        PREVIEW_SKINS.put(previewUuid, new PlayerDisguiseState(previewUuid, "", skinUrl, slim, false));
        if (!FAILED_URLS.containsKey(skinUrl)) {
            ensureSkinDownloaded(skinUrl);
        }
    }

    public static CustomSkinResult getCustomSkin(UUID playerUuid, PlayerSkin baseSkin) {
        PlayerDisguiseState state = switch (getActiveDisguise(playerUuid)) {
            case DisguiseLookup.Active(PlayerDisguiseState active) -> active;
            case DisguiseLookup.None _ -> PREVIEW_SKINS.get(playerUuid);
        };
        if (!(state instanceof PlayerDisguiseState resolved) || resolved.skinUrl().isBlank()) {
            return CustomSkinResult.Unchanged.INSTANCE;
        }
        if (!(SKIN_TEXTURES.lookup(resolved.skinUrl()) instanceof BoundedResourceCache.Lookup.Hit<Identifier>(Identifier texId))) {
            if (!FAILED_URLS.containsKey(resolved.skinUrl())) {
                ensureSkinDownloaded(resolved.skinUrl());
            }
            return CustomSkinResult.Unchanged.INSTANCE;
        }
        ClientAsset.ResourceTexture body = new ClientAsset.ResourceTexture(texId, texId);
        PlayerModelType model = resolved.slim() ? PlayerModelType.SLIM : PlayerModelType.WIDE;
        return new CustomSkinResult.Custom(PlayerSkin.insecure(body, baseSkin.cape(), baseSkin.elytra(), model));
    }

    public static DownloadError getDownloadError(String skinUrl) {
        return FAILED_URLS.lookup(skinUrl) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<String>(String err)
                ? new DownloadError.Failed(err)
                : DownloadError.None.INSTANCE;
    }

    public static boolean isDownloading(String skinUrl) {
        return IN_FLIGHT.contains(skinUrl);
    }

    public static void onBioLinkStatus(GlobalBioLinkStatusPayload payload) {
        lastBioLinkStatus = new BioLinkStatusSlot.Received(payload);
        if (!payload.resolvedSkinSource().isBlank()) {
            FAILED_URLS.remove(payload.resolvedSkinSource());
            if (!payload.resolvedSkinSource().startsWith("local:")) {
                ensureSkinDownloaded(payload.resolvedSkinSource());
            }
        }
    }

    public static BioLinkStatusSlot lastBioLinkStatus() {
        return lastBioLinkStatus;
    }

    public static void clearBioLinkStatus() {
        lastBioLinkStatus = BioLinkStatusSlot.Empty.INSTANCE;
    }

    public static void registerLocalSkinBytes(String localKey, byte[] rawOrSanitizedPng) {
        if (localKey.isBlank() || rawOrSanitizedPng.length == 0) {
            return;
        }
        try {
            SkinPngSanitizer.SanitizedSkin sanitized = SkinPngSanitizer.sanitize(rawOrSanitizedPng);
            NativeImage decoded = NativeImage.read(new ByteArrayInputStream(sanitized.cleanPng()));
            NativeImage normalized = normalizeSkinImage(decoded);
            if (normalized != decoded) {
                decoded.close();
            }
            int[] pixels = extract64x64Pixels(normalized);
            String hash = sha256Short(localKey);
            Identifier texId = Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "dynamic/disguise_" + hash);
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                mc.getTextureManager().register(texId, new DynamicTexture(() -> "biosplice_disguise_" + hash, normalized));
                SKIN_TEXTURES.put(localKey, texId);
                SKIN_PIXELS.put(localKey, pixels);
                FAILED_URLS.remove(localKey);
            });
        } catch (Exception ex) {
            String err = Objects.requireNonNullElse(ex.getMessage(), SkinPngSanitizer.INVALID_DNA_MESSAGE);
            FAILED_URLS.put(localKey, err);
            BioSpliceMod.LOGGER.warn("Rejected local skin {}: {}", localKey, err);
        }
    }

    public static void reset() {
        ACTIVE.clear();
        PREVIEW_SKINS.clear();
        SKIN_TEXTURES.clear();
        SKIN_PIXELS.clear();
        FAILED_URLS.clear();
        IN_FLIGHT.clear();
        lastFeedbackMessage = "";
        lastFeedbackSuccess = true;
        lastBioLinkStatus = BioLinkStatusSlot.Empty.INSTANCE;
    }

    private static void releaseSkinTexture(Identifier id) {
        Minecraft mc = Minecraft.getInstance();
        Runnable releaseTask = () -> {
            try {
                mc.getTextureManager().release(id);
            } catch (Throwable ignored) {
            }
        };
        if (mc.isSameThread()) {
            releaseTask.run();
        } else {
            mc.execute(releaseTask);
        }
    }

    private static void ensureSkinDownloaded(String skinUrl) {
        if (skinUrl.startsWith("local:") || SKIN_TEXTURES.containsKey(skinUrl) || !IN_FLIGHT.add(skinUrl)) {
            return;
        }
        DOWNLOAD_POOL.submit(() -> {
            try {
                byte[] bytes = MojangProfileResolver.downloadValidatedSkinBytes(skinUrl, SkinPngSanitizer.MAX_INPUT_BYTES);
                SkinPngSanitizer.SanitizedSkin sanitized = SkinPngSanitizer.sanitize(bytes);
                NativeImage decoded = NativeImage.read(new ByteArrayInputStream(sanitized.cleanPng()));
                NativeImage normalized = normalizeSkinImage(decoded);
                if (normalized != decoded) {
                    decoded.close();
                }
                int[] pixels = extract64x64Pixels(normalized);
                String hash = sha256Short(skinUrl);
                Identifier texId = Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "dynamic/disguise_" + hash);
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    mc.getTextureManager().register(texId, new DynamicTexture(() -> "biosplice_disguise_" + hash, normalized));
                    SKIN_TEXTURES.put(skinUrl, texId);
                    SKIN_PIXELS.put(skinUrl, pixels);
                    FAILED_URLS.remove(skinUrl);
                });
            } catch (Exception ex) {
                String err = Objects.requireNonNullElse(ex.getMessage(), "Could not load skin image.");
                FAILED_URLS.put(skinUrl, err);
                BioSpliceMod.LOGGER.warn("Failed to load disguise skin from {}: {}", skinUrl, err);
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp
                            && getActiveDisguise(lp.getUUID()) instanceof DisguiseLookup.Active(PlayerDisguiseState mine)
                            && skinUrl.equals(mine.skinUrl())) {
                        setLocalFeedback(false, "Skin load failed: " + err);
                    }
                });
            } finally {
                IN_FLIGHT.remove(skinUrl);
            }
        });
    }

    private static int[] extract64x64Pixels(NativeImage img) {
        int sw = img.getWidth();
        int sh = img.getHeight();
        int[] out = new int[64 * 64];
        for (int y = 0; y < 64; y++) {
            int sy = Math.min(sh - 1, (y * sh) / 64);
            for (int x = 0; x < 64; x++) {
                int sx = Math.min(sw - 1, (x * sw) / 64);
                out[y * 64 + x] = img.getPixel(sx, sy);
            }
        }
        return out;
    }

    private static NativeImage normalizeSkinImage(NativeImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w < 64 || h < 32 || (w != h && w != h * 2)) {
            src.close();
            throw new IllegalArgumentException("Unsupported skin dimensions (" + w + "x" + h + "). Expected 64x64 or 64x32 PNG.");
        }
        if (w == 64 && h == 32) {
            NativeImage upgraded = new NativeImage(64, 64, true);
            upgraded.copyFrom(src);
            copyRect(src, upgraded, 4, 16, 16, 32, 4, 4, true, false);
            copyRect(src, upgraded, 8, 16, 16, 32, 4, 4, true, false);
            copyRect(src, upgraded, 0, 20, 24, 32, 4, 12, true, false);
            copyRect(src, upgraded, 4, 20, 16, 32, 4, 12, true, false);
            copyRect(src, upgraded, 8, 20, 8, 32, 4, 12, true, false);
            copyRect(src, upgraded, 12, 20, 16, 32, 4, 12, true, false);
            copyRect(src, upgraded, 44, 16, -8, 32, 4, 4, true, false);
            copyRect(src, upgraded, 48, 16, -8, 32, 4, 4, true, false);
            copyRect(src, upgraded, 40, 20, 0, 32, 4, 12, true, false);
            copyRect(src, upgraded, 44, 20, -8, 32, 4, 12, true, false);
            copyRect(src, upgraded, 48, 20, -16, 32, 4, 12, true, false);
            copyRect(src, upgraded, 52, 20, -8, 32, 4, 12, true, false);
            setNoAlpha(upgraded, 0, 0, 32, 16);
            setNoAlpha(upgraded, 0, 16, 64, 32);
            setNoAlpha(upgraded, 16, 48, 48, 64);
            return upgraded;
        }
        return src;
    }

    private static void copyRect(NativeImage src, NativeImage dst, int x, int y, int dx, int dy, int w, int h, boolean flipX, boolean flipY) {
        for (int ix = 0; ix < w; ix++) {
            for (int iy = 0; iy < h; iy++) {
                int sx = x + ix;
                int sy = y + iy;
                int tx = x + dx + (flipX ? (w - 1 - ix) : ix);
                int ty = y + dy + (flipY ? (h - 1 - iy) : iy);
                dst.setPixel(tx, ty, src.getPixel(sx, sy));
            }
        }
    }

    private static void setNoAlpha(NativeImage img, int x0, int y0, int x1, int y1) {
        for (int x = x0; x < x1; x++) {
            for (int y = y0; y < y1; y++) {
                img.setPixel(x, y, img.getPixel(x, y) | 0xFF000000);
            }
        }
    }

    private static String sha256Short(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception ex) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
