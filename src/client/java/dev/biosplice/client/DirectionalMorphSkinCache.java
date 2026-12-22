package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.NativeImage;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.util.BoundedResourceCache;
import dev.biosplice.util.CacheScope;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class DirectionalMorphSkinCache {
    private static final BoundedResourceCache<UUID, CachedOverlay> OVERLAYS =
            new BoundedResourceCache<>(32, CacheScope.CLIENT_SESSION, DirectionalMorphSkinCache::dispose);

    private DirectionalMorphSkinCache() {}

    public static @Nullable Identifier getOverlayTexture(
            UUID entityId,
            String targetKey,
            int[] targetPixels,
            int frontierArgb,
            float limbsProgress,
            float torsoProgress,
            float headProgress
    ) {
        return getOverlayTexture(
                entityId, targetKey, targetPixels, frontierArgb,
                limbsProgress, torsoProgress, headProgress,
                DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS
        );
    }

    public static @Nullable Identifier getOverlayTexture(
            UUID entityId,
            String targetKey,
            int[] targetPixels,
            int frontierArgb,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            DirectionalSkinMath.TorsoSpreadOrigin torsoOrigin
    ) {
        return getOverlayTexture(
                entityId, targetKey, targetPixels, frontierArgb,
                limbsProgress, torsoProgress, headProgress,
                torsoOrigin, DirectionalSkinMath.HeadSpreadOrigin.NECK_UP
        );
    }

    public static @Nullable Identifier getOverlayTexture(
            UUID entityId,
            String targetKey,
            int[] targetPixels,
            int frontierArgb,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            DirectionalSkinMath.TorsoSpreadOrigin torsoOrigin,
            DirectionalSkinMath.HeadSpreadOrigin headOrigin
    ) {
        if (entityId == null || targetPixels == null || targetPixels.length < 64 * 64) {
            return null;
        }
        DirectionalSkinMath.TorsoSpreadOrigin resolvedOrigin = torsoOrigin != null
                ? torsoOrigin
                : DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS;
        DirectionalSkinMath.HeadSpreadOrigin resolvedHeadOrigin = headOrigin != null
                ? headOrigin
                : DirectionalSkinMath.HeadSpreadOrigin.NECK_UP;
        int qL = Math.max(0, Math.min(32, Math.round(limbsProgress * 32.0f)));
        int qT = Math.max(0, Math.min(32, Math.round(torsoProgress * 32.0f)));
        int qH = Math.max(0, Math.min(32, Math.round(headProgress * 32.0f)));
        long packedState = packStateKey(qL, qT, qH, resolvedOrigin.ordinal(), resolvedHeadOrigin.ordinal(), frontierArgb);

        CachedOverlay entry = OVERLAYS.computeIfAbsent(entityId, DirectionalMorphSkinCache::allocate);
        if (entry == null) return null;
        if (entry.lastPackedState != packedState || !Objects.equals(targetKey, entry.lastTargetKey)) {
            int fr = (frontierArgb >>> 16) & 0xFF;
            int fg = (frontierArgb >>> 8) & 0xFF;
            int fb = frontierArgb & 0xFF;
            for (int y = 0; y < 64; y++) {
                int row = y * 64;
                for (int x = 0; x < 64; x++) {
                    if (DirectionalSkinMath.isPixelConverted(x, y, limbsProgress, torsoProgress, headProgress, resolvedOrigin, resolvedHeadOrigin)) {
                        int base = targetPixels[row + x] | 0xFF000000;
                        if (DirectionalSkinMath.isFrontierPixel(x, y, limbsProgress, torsoProgress, headProgress, resolvedOrigin, resolvedHeadOrigin)) {
                            int r = (((base >>> 16) & 0xFF) * 55 + fr * 45) / 100;
                            int g = (((base >>> 8) & 0xFF) * 55 + fg * 45) / 100;
                            int b = ((base & 0xFF) * 55 + fb * 45) / 100;
                            entry.image.setPixel(x, y, 0xFF000000 | (r << 16) | (g << 8) | b);
                        } else {
                            entry.image.setPixel(x, y, base);
                        }
                    } else {
                        entry.image.setPixel(x, y, 0x00000000);
                    }
                }
            }
            entry.texture.upload();
            entry.lastPackedState = packedState;
            entry.lastTargetKey = targetKey;
        }
        return entry.id;
    }

    static long packStateKey(int qL, int qT, int qH, int torsoOriginOrd, int headOriginOrd, int frontierArgb) {
        return ((long) (qL & 0x3F))
                | (((long) (qT & 0x3F)) << 6)
                | (((long) (qH & 0x3F)) << 12)
                | (((long) (torsoOriginOrd & 0xF)) << 18)
                | (((long) (headOriginOrd & 0xF)) << 22)
                | (((long) (frontierArgb & 0x00FFFFFF)) << 26);
    }

    public static void release(UUID entityId) {
        if (entityId == null) {
            return;
        }
        OVERLAYS.remove(entityId);
    }

    public static void reset() {
        OVERLAYS.clear();
    }

    private static CachedOverlay allocate(UUID entityId) {
        NativeImage image = new NativeImage(64, 64, false);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                image.setPixel(x, y, 0x00000000);
            }
        }
        String suffix = entityId.toString().toLowerCase(Locale.ROOT).replace("-", "");
        Identifier id = BioSpliceRegistries.id("dynamic/morph_overlay_" + suffix);
        DynamicTexture texture = new DynamicTexture(() -> "biosplice_morph_overlay_" + suffix, image);
        Minecraft.getInstance().getTextureManager().register(id, texture);
        return new CachedOverlay(id, texture, image);
    }

    private static void dispose(CachedOverlay entry) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(entry.id);
            }
        } catch (Throwable ignored) {
        }
        try {
            entry.texture.close();
        } catch (Throwable ignored) {
        }
    }

    private static final class CachedOverlay {
        final Identifier id;
        final DynamicTexture texture;
        final NativeImage image;
        long lastPackedState = Long.MIN_VALUE;
        @Nullable String lastTargetKey = null;

        CachedOverlay(Identifier id, DynamicTexture texture, NativeImage image) {
            this.id = id;
            this.texture = texture;
            this.image = image;
        }
    }
}
