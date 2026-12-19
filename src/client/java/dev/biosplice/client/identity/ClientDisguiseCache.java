package dev.biosplice.client.identity;

import com.mojang.blaze3d.platform.NativeImage;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.PlayerDisguiseState;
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
    private static final Map<String, Identifier> SKIN_TEXTURES = new ConcurrentHashMap<>();
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> FAILED_URLS = new ConcurrentHashMap<>();

    private static volatile String lastFeedbackMessage = "";
    private static volatile boolean lastFeedbackSuccess = true;

    private ClientDisguiseCache() {}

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
        if (state.skinUrl() != null && !state.skinUrl().isBlank()) {
            FAILED_URLS.remove(state.skinUrl());
            ensureSkinDownloaded(state.skinUrl());
        }
    }

    public static void onFeedback(PlayerDisguiseFeedbackPayload payload) {
        lastFeedbackSuccess = payload.success();
        lastFeedbackMessage = payload.message() == null ? "" : payload.message();
    }

    public static String lastFeedbackMessage() {
        return lastFeedbackMessage;
    }

    public static boolean lastFeedbackSuccess() {
        return lastFeedbackSuccess;
    }

    public static void setLocalFeedback(boolean success, String message) {
        lastFeedbackSuccess = success;
        lastFeedbackMessage = message == null ? "" : message;
    }

    public static PlayerDisguiseState getActiveDisguise(UUID playerUuid) {
        return playerUuid == null ? null : ACTIVE.get(playerUuid);
    }

    public static String getOverrideName(UUID playerUuid) {
        PlayerDisguiseState state = getActiveDisguise(playerUuid);
        return state != null && state.hasOverrideName() ? state.displayName() : null;
    }

    public static Identifier getOrDownloadSkinTexture(String skinUrl) {
        if (skinUrl == null || skinUrl.isBlank()) {
            return null;
        }
        Identifier texId = SKIN_TEXTURES.get(skinUrl);
        if (texId == null && !FAILED_URLS.containsKey(skinUrl)) {
            ensureSkinDownloaded(skinUrl);
        }
        return texId;
    }

    public static void registerPreviewSkin(UUID previewUuid, String skinUrl, boolean slim) {
        if (previewUuid == null || skinUrl == null || skinUrl.isBlank()) {
            return;
        }
        PREVIEW_SKINS.put(previewUuid, new PlayerDisguiseState(previewUuid, "", skinUrl, slim, false));
        if (!FAILED_URLS.containsKey(skinUrl)) {
            ensureSkinDownloaded(skinUrl);
        }
    }

    public static PlayerSkin getCustomSkin(UUID playerUuid, PlayerSkin baseSkin) {
        PlayerDisguiseState state = getActiveDisguise(playerUuid);
        if (state == null && playerUuid != null) {
            state = PREVIEW_SKINS.get(playerUuid);
        }
        if (state == null || state.skinUrl() == null || state.skinUrl().isBlank()) {
            return null;
        }
        Identifier texId = SKIN_TEXTURES.get(state.skinUrl());
        if (texId == null) {
            if (!FAILED_URLS.containsKey(state.skinUrl())) {
                ensureSkinDownloaded(state.skinUrl());
            }
            return null;
        }
        ClientAsset.ResourceTexture body = new ClientAsset.ResourceTexture(texId, texId);
        ClientAsset.Texture cape = baseSkin != null ? baseSkin.cape() : null;
        ClientAsset.Texture elytra = baseSkin != null ? baseSkin.elytra() : null;
        PlayerModelType model = state.slim() ? PlayerModelType.SLIM : PlayerModelType.WIDE;
        return PlayerSkin.insecure(body, cape, elytra, model);
    }

    public static String getDownloadError(String skinUrl) {
        return skinUrl == null ? null : FAILED_URLS.get(skinUrl);
    }

    public static boolean isDownloading(String skinUrl) {
        return skinUrl != null && IN_FLIGHT.contains(skinUrl);
    }

    public static void reset() {
        ACTIVE.clear();
        PREVIEW_SKINS.clear();
        lastFeedbackMessage = "";
        lastFeedbackSuccess = true;
    }

    private static void ensureSkinDownloaded(String skinUrl) {
        if (SKIN_TEXTURES.containsKey(skinUrl) || !IN_FLIGHT.add(skinUrl)) {
            return;
        }
        DOWNLOAD_POOL.submit(() -> {
            try {
                String validated = MojangProfileResolver.validateSkinUrl(skinUrl);
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(validated))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "image/png,image/*;q=0.8")
                        .GET()
                        .build();
                HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
                if (resp.statusCode() != 200) {
                    throw new IllegalStateException("Skin download failed (HTTP " + resp.statusCode() + ").");
                }
                byte[] bytes;
                try (InputStream in = resp.body()) {
                    bytes = in.readNBytes(MAX_SKIN_BYTES + 1);
                }
                if (bytes.length == 0 || bytes.length > MAX_SKIN_BYTES) {
                    throw new IllegalArgumentException("Skin image is empty or exceeds 2 MB.");
                }
                NativeImage decoded = NativeImage.read(new ByteArrayInputStream(bytes));
                NativeImage normalized = normalizeSkinImage(decoded);
                if (normalized != decoded) {
                    decoded.close();
                }
                String hash = sha256Short(skinUrl);
                Identifier texId = Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "dynamic/disguise_" + hash);
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    mc.getTextureManager().register(texId, new DynamicTexture(() -> "biosplice_disguise_" + hash, normalized));
                    SKIN_TEXTURES.put(skinUrl, texId);
                    FAILED_URLS.remove(skinUrl);
                });
            } catch (Exception ex) {
                String err = ex.getMessage() != null ? ex.getMessage() : "Could not load skin image.";
                FAILED_URLS.put(skinUrl, err);
                BioSpliceMod.LOGGER.warn("Failed to load disguise skin from {}: {}", skinUrl, err);
                Minecraft mc = Minecraft.getInstance();
                mc.execute(() -> {
                    if (mc.player != null) {
                        PlayerDisguiseState mine = ACTIVE.get(mc.player.getUUID());
                        if (mine != null && skinUrl.equals(mine.skinUrl())) {
                            setLocalFeedback(false, "Skin load failed: " + err);
                        }
                    }
                });
            } finally {
                IN_FLIGHT.remove(skinUrl);
            }
        });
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
