package dev.biosplice.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.morph.TargetPaletteExtractor;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.lang.ref.WeakReference;
import java.util.UUID;

public final class ClientMobTextureCache {
    private static final dev.biosplice.util.BoundedResourceCache<String, LivingEntity> PREVIEW_CACHE =
            new dev.biosplice.util.BoundedResourceCache<>(96, dev.biosplice.util.CacheScope.CLIENT_SESSION, dev.biosplice.util.BoundedResourceCache.noOpDisposer());
    private static final dev.biosplice.util.BoundedResourceCache<String, Identifier> TEXTURE_CACHE =
            new dev.biosplice.util.BoundedResourceCache<>(256, dev.biosplice.util.CacheScope.CLIENT_SESSION, dev.biosplice.util.BoundedResourceCache.noOpDisposer());
    private static final dev.biosplice.util.BoundedResourceCache<String, Identifier> FILLED_SKIN_CACHE =
            new dev.biosplice.util.BoundedResourceCache<>(96, dev.biosplice.util.CacheScope.CLIENT_SESSION, ClientMobTextureCache::releaseDynamicTexture);
    private static final dev.biosplice.util.BoundedResourceCache<String, int[]> FILLED_PIXELS_CACHE =
            new dev.biosplice.util.BoundedResourceCache<>(96, dev.biosplice.util.CacheScope.CLIENT_SESSION, dev.biosplice.util.BoundedResourceCache.noOpDisposer());
    private static final dev.biosplice.util.BoundedResourceCache<String, int[]> PALETTE_CACHE =
            new dev.biosplice.util.BoundedResourceCache<>(256, dev.biosplice.util.CacheScope.CLIENT_SESSION, dev.biosplice.util.BoundedResourceCache.noOpDisposer());
    private static WeakReference<net.minecraft.client.multiplayer.ClientLevel> cachedLevelRef = new WeakReference<>(null);

    private ClientMobTextureCache() {}

    public static void reset() {
        PREVIEW_CACHE.clear();
        TEXTURE_CACHE.clear();
        FILLED_SKIN_CACHE.clear();
        FILLED_PIXELS_CACHE.clear();
        PALETTE_CACHE.clear();
        cachedLevelRef = new WeakReference<>(null);
    }

    private static void releaseDynamicTexture(Identifier id) {
        if (id == null || !id.getPath().startsWith("dynamic/")) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) {
            return;
        }
        try {
            mc.getTextureManager().release(id);
        } catch (Throwable ignored) {
        }
    }

    private static void syncCachedLevel(net.minecraft.client.multiplayer.ClientLevel level) {
        if (cachedLevelRef.get() != level) {
            reset();
            cachedLevelRef = new WeakReference<>(level);
        }
    }

    public static LivingEntity getPreviewEntity(Identifier mobId) {
        return getPreviewEntity(mobId, false, "");
    }

    public static LivingEntity getPreviewEntity(Identifier mobId, boolean isBaby) {
        return getPreviewEntity(mobId, isBaby, "");
    }

    public static LivingEntity getPreviewEntity(DnaVialComponent dna) {
        if (dna == null) {
            return null;
        }
        if (dna.isHuman()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return null;
            }
            syncCachedLevel(mc.level);
            String skinRef = dna.hasCustomSkinUrl() ? dna.customSkinUrl() : dna.variant();
            return getHumanPreviewEntity(mc, skinRef, dna.isCustomSkinSlim());
        }
        return getPreviewEntity(dna.mobId(), dna.isBaby(), dna.variant(), dna.extraData());
    }

    public static LivingEntity getPreviewEntity(Identifier mobId, boolean isBaby, String variant) {
        return getPreviewEntity(mobId, isBaby, variant, new CompoundTag());
    }

    public static LivingEntity getPreviewEntity(Identifier mobId, boolean isBaby, String variant, CompoundTag extraData) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        syncCachedLevel(mc.level);
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return getHumanPreviewEntity(mc, variant);
        }
        String normVar = variant == null ? "" : variant;
        CompoundTag safeExtra = extraData == null ? new CompoundTag() : extraData;
        String extraKey = safeExtra.isEmpty() ? "" : "#" + safeExtra;
        String key = mobId.toString() + (isBaby ? "#baby" : "#adult") + "#" + normVar + extraKey;
        if (PREVIEW_CACHE.containsKey(key)) {
            return PREVIEW_CACHE.get(key);
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (typeOpt.isEmpty()) {
            return null;
        }
        Entity created = typeOpt.get().create(mc.level, EntitySpawnReason.COMMAND);
        if (created instanceof LivingEntity living) {
            living.setId(-10000 - PREVIEW_CACHE.size());
            if (isBaby && living instanceof AgeableMob ageable) {
                ageable.setBaby(true);
            }
            if (living instanceof net.minecraft.world.entity.monster.cubemob.AbstractCubeMob cubeMob) {
                cubeMob.setSize(isBaby ? 1 : 2, true);
            }
            applyVariant(mc.level, living, normVar, safeExtra);
            PREVIEW_CACHE.put(key, living);
            return living;
        }
        return null;
    }

    private static LivingEntity getHumanPreviewEntity(Minecraft mc, String targetUuidStr) {
        return getHumanPreviewEntity(mc, targetUuidStr, false);
    }

    private static LivingEntity getHumanPreviewEntity(Minecraft mc, String targetUuidStr, boolean slim) {
        if (mc.level == null || mc.player == null) {
            return null;
        }
        if (targetUuidStr != null && (targetUuidStr.startsWith("https://")
                || targetUuidStr.startsWith("http://")
                || targetUuidStr.startsWith("local:"))) {
            String cacheKey = "human#url#" + (slim ? "slim#" : "wide#") + targetUuidStr;
            UUID previewUuid = UUID.nameUUIDFromBytes(("biosplice-preview:" + (slim ? "slim:" : "wide:") + targetUuidStr).getBytes(StandardCharsets.UTF_8));
            ClientDisguiseCache.registerPreviewSkin(previewUuid, targetUuidStr, slim);
            LivingEntity cached = PREVIEW_CACHE.get(cacheKey);
            if (cached != null) {
                return cached;
            }
            RemotePlayer dummy = new RemotePlayer(mc.level, new GameProfile(previewUuid, "Preview"));
            dummy.setId(-20000 - PREVIEW_CACHE.size());
            PREVIEW_CACHE.put(cacheKey, dummy);
            return dummy;
        }
        GameProfile profile = mc.player.getGameProfile();
        String cacheKey = "human#" + profile.id();
        if (targetUuidStr != null && !targetUuidStr.isEmpty() && mc.getConnection() != null) {
            try {
                UUID targetUuid = UUID.fromString(targetUuidStr);
                PlayerInfo info = mc.getConnection().getPlayerInfo(targetUuid);
                if (info != null) {
                    profile = info.getProfile();
                    cacheKey = "human#" + profile.id();
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        LivingEntity cached = PREVIEW_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        RemotePlayer dummy = new RemotePlayer(mc.level, profile);
        dummy.setId(-30000 - PREVIEW_CACHE.size());
        PREVIEW_CACHE.put(cacheKey, dummy);
        return dummy;
    }

    private static void applyVariant(net.minecraft.world.level.Level level, LivingEntity living, String variant, CompoundTag extraData) {
        MobCompatRegistry.applyToEntity(level, living, variant, extraData);
    }

    public static Identifier resolveMobTexture(String mobIdStr, boolean isBaby) {
        return resolveMobTexture(mobIdStr, isBaby, "");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Identifier resolveMobTexture(String mobIdStr, boolean isBaby, String variant) {
        if (mobIdStr == null || mobIdStr.isEmpty()) {
            return null;
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return null;
        }
        String normVar = variant == null ? "" : variant;
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + normVar;
        if (TEXTURE_CACHE.containsKey(key)) {
            return TEXTURE_CACHE.get(key);
        }
        LivingEntity living = getPreviewEntity(mobId, isBaby, normVar);
        if (living == null) {
            return null;
        }
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            Identifier tex = null;
            if (renderer instanceof LivingEntityRenderer livingRenderer) {
                EntityRenderState state = dispatcher.extractEntity(living, 0.0f);
                if (state instanceof LivingEntityRenderState livingState) {
                    tex = livingRenderer.getTextureLocation(livingState);
                }
            }
            if (tex == null && renderer != null) {
                try {
                    java.lang.reflect.Method m = renderer.getClass().getMethod("getTextureLocation", LivingEntity.class);
                    Object res = m.invoke(renderer, living);
                    if (res instanceof Identifier id) {
                        tex = id;
                    }
                } catch (Throwable ex) {
                    dev.biosplice.BioSpliceMod.LOGGER.debug("Reflective getTextureLocation failed for {}", mobIdStr, ex);
                }
            }
            if (tex != null) {
                TEXTURE_CACHE.put(key, tex);
                return tex;
            }
        } catch (Throwable ex) {
            dev.biosplice.BioSpliceMod.LOGGER.debug("Mob texture resolution failed for {}", mobIdStr, ex);
        }
        return null;
    }

    public static Identifier resolveHumanSkin(String targetSkinUuid) {
        return resolveHumanSkin(targetSkinUuid, null);
    }

    public static Identifier resolveHumanSkin(String targetSkinUuid, Entity subjectEntity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        if (targetSkinUuid != null && (targetSkinUuid.startsWith("https://")
                || targetSkinUuid.startsWith("http://")
                || targetSkinUuid.startsWith("local:"))) {
            return ClientDisguiseCache.getOrDownloadSkinTexture(targetSkinUuid);
        }
        if (targetSkinUuid != null && !targetSkinUuid.isEmpty() && mc.getConnection() != null) {
            try {
                UUID uuid = UUID.fromString(targetSkinUuid);
                PlayerInfo info = mc.getConnection().getPlayerInfo(uuid);
                if (info != null) {
                    net.minecraft.world.entity.player.PlayerSkin orig = ClientDisguiseCache.getOriginalSkin(info);
                    if (orig != null) {
                        return orig.body().texturePath();
                    }
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (mc.getConnection() != null) {
            UUID fallbackUuid = subjectEntity != null ? subjectEntity.getUUID() : mc.player.getUUID();
            PlayerInfo info = mc.getConnection().getPlayerInfo(fallbackUuid);
            if (info != null) {
                net.minecraft.world.entity.player.PlayerSkin orig = ClientDisguiseCache.getOriginalSkin(info);
                if (orig != null) {
                    return orig.body().texturePath();
                }
            }
        }
        if (subjectEntity instanceof net.minecraft.client.player.AbstractClientPlayer clientPlayer) {
            return clientPlayer.getSkin().body().texturePath();
        }
        return mc.player.getSkin().body().texturePath();
    }

    public static Identifier resolveFilledMobSkin(String mobIdStr, boolean isBaby, String variant) {
        if (mobIdStr == null || mobIdStr.isEmpty()) {
            return null;
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return resolveHumanSkin(variant);
        }
        String normVar = variant == null ? "" : variant;
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + normVar;
        if (FILLED_SKIN_CACHE.containsKey(key)) {
            return FILLED_SKIN_CACHE.get(key);
        }
        Identifier rawTex = resolveMobTexture(mobIdStr, isBaby, normVar);
        if (rawTex == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        Optional<Resource> resOpt = mc.getResourceManager().getResource(rawTex);
        if (resOpt.isEmpty()) {
            FILLED_SKIN_CACHE.put(key, rawTex);
            return rawTex;
        }
        try (InputStream in = resOpt.get().open(); NativeImage src = NativeImage.read(in)) {
            int sw = src.getWidth();
            int sh = src.getHeight();
            boolean[] usedUvMask = buildModelUvMask(mobId, isBaby, normVar, sw, sh);
            int[] rawArgb = new int[sw * sh];
            List<int[]> patches = new ArrayList<>();
            List<Integer> opaquePixels = new ArrayList<>();
            for (int y = 0; y < sh; y++) {
                for (int x = 0; x < sw; x++) {
                    int idx = y * sw + x;
                    int px = src.getPixel(x, y);
                    rawArgb[idx] = px;
                    if (((px >>> 24) & 0xFF) >= 160 && (usedUvMask == null || usedUvMask[idx])) {
                        opaquePixels.add(px | 0xFF000000);
                    }
                }
            }
            int[] paletteInput = TargetPaletteExtractor.maskPixelsByUv(rawArgb, usedUvMask);
            PALETTE_CACHE.put(key, TargetPaletteExtractor.extractPalette(paletteInput));
            if (opaquePixels.isEmpty()) {
                for (int y = 0; y < sh; y++) {
                    for (int x = 0; x < sw; x++) {
                        int px = src.getPixel(x, y);
                        if (((px >>> 24) & 0xFF) >= 160) {
                            opaquePixels.add(px | 0xFF000000);
                        }
                    }
                }
            }
            if (opaquePixels.isEmpty()) {
                FILLED_SKIN_CACHE.put(key, rawTex);
                return rawTex;
            }
            for (int y = 0; y <= sh - 4; y += 2) {
                for (int x = 0; x <= sw - 4; x += 2) {
                    boolean allOpaque = true;
                    for (int dy = 0; dy < 4 && allOpaque; dy++) {
                        for (int dx = 0; dx < 4; dx++) {
                            int pxIdx = (y + dy) * sw + (x + dx);
                            if (((src.getPixel(x + dx, y + dy) >>> 24) & 0xFF) < 160
                                    || (usedUvMask != null && !usedUvMask[pxIdx])) {
                                allOpaque = false;
                                break;
                            }
                        }
                    }
                    if (allOpaque) {
                        patches.add(new int[]{x, y});
                    }
                }
            }
            int patchSize = 4;
            if (patches.size() < 4) {
                List<int[]> smallPatches = new ArrayList<>();
                for (int y = 0; y <= sh - 2; y++) {
                    for (int x = 0; x <= sw - 2; x++) {
                        boolean allOpaque = true;
                        for (int dy = 0; dy < 2 && allOpaque; dy++) {
                            for (int dx = 0; dx < 2; dx++) {
                                int pxIdx = (y + dy) * sw + (x + dx);
                                if (((src.getPixel(x + dx, y + dy) >>> 24) & 0xFF) < 160
                                        || (usedUvMask != null && !usedUvMask[pxIdx])) {
                                    allOpaque = false;
                                    break;
                                }
                            }
                        }
                        if (allOpaque) {
                            smallPatches.add(new int[]{x, y});
                        }
                    }
                }
                if (!smallPatches.isEmpty()) {
                    patches = smallPatches;
                    patchSize = 2;
                }
            }
            NativeImage filled = new NativeImage(64, 64, false);
            int[] filledPixels = new int[64 * 64];
            int seed = key.hashCode();
            if (!patches.isEmpty()) {
                int blocks = 64 / patchSize;
                for (int by = 0; by < blocks; by++) {
                    for (int bx = 0; bx < blocks; bx++) {
                        int h = Math.abs((bx * 73856093) ^ (by * 19349663) ^ seed);
                        int[] patch = patches.get(h % patches.size());
                        for (int dy = 0; dy < patchSize; dy++) {
                            for (int dx = 0; dx < patchSize; dx++) {
                                int argb = src.getPixel(patch[0] + dx, patch[1] + dy) | 0xFF000000;
                                int fx = bx * patchSize + dx;
                                int fy = by * patchSize + dy;
                                filled.setPixel(fx, fy, argb);
                                filledPixels[fy * 64 + fx] = argb;
                            }
                        }
                    }
                }
            } else {
                for (int y = 0; y < 64; y++) {
                    for (int x = 0; x < 64; x++) {
                        int h = Math.abs(((x / 2) * 73856093) ^ ((y / 2) * 19349663) ^ seed);
                        int argb = opaquePixels.get(h % opaquePixels.size());
                        filled.setPixel(x, y, argb);
                        filledPixels[y * 64 + x] = argb;
                    }
                }
            }
            FILLED_PIXELS_CACHE.put(key, filledPixels);
            String safeHash = Integer.toHexString(key.hashCode());
            Identifier filledId = BioSpliceRegistries.id("dynamic/mob_skin_" + safeHash);
            mc.getTextureManager().register(filledId, new DynamicTexture(() -> "biosplice_mob_skin_" + safeHash, filled));
            FILLED_SKIN_CACHE.put(key, filledId);
            return filledId;
        } catch (Throwable ex) {
            dev.biosplice.BioSpliceMod.LOGGER.debug("Dynamic filled mob skin generation failed for {}", key, ex);
            FILLED_SKIN_CACHE.put(key, rawTex);
            return rawTex;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean[] buildModelUvMask(Identifier mobId, boolean isBaby, String variant, int sw, int sh) {
        if (mobId == null || sw <= 0 || sh <= 0) {
            return null;
        }
        LivingEntity living = getPreviewEntity(mobId, isBaby, variant);
        if (living == null) {
            return null;
        }
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            if (!(renderer instanceof LivingEntityRenderer livingRenderer)) {
                return null;
            }
            EntityModel model = livingRenderer.getModel();
            if (model == null || model.root() == null) {
                return null;
            }
            boolean[] mask = new boolean[sw * sh];
            boolean[] marked = {false};
            model.root().visit(new PoseStack(), (pose, path, idx, cube) -> {
                if (cube.polygons == null) {
                    return;
                }
                for (ModelPart.Polygon poly : cube.polygons) {
                    ModelPart.Vertex[] verts = poly.vertices();
                    if (verts == null || verts.length == 0) {
                        continue;
                    }
                    float minU = Float.POSITIVE_INFINITY;
                    float minV = Float.POSITIVE_INFINITY;
                    float maxU = Float.NEGATIVE_INFINITY;
                    float maxV = Float.NEGATIVE_INFINITY;
                    for (ModelPart.Vertex v : verts) {
                        if (v.u() < minU) minU = v.u();
                        if (v.v() < minV) minV = v.v();
                        if (v.u() > maxU) maxU = v.u();
                        if (v.v() > maxV) maxV = v.v();
                    }
                    if (Float.isFinite(minU) && Float.isFinite(minV)) {
                        TargetPaletteExtractor.markUvQuad(mask, sw, sh, minU, minV, maxU, maxV);
                        marked[0] = true;
                    }
                }
            });
            return marked[0] ? mask : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int[] resolveFilledMobPixels(String mobIdStr, boolean isBaby, String variant, String humanSkinUuid) {
        if (mobIdStr == null || mobIdStr.isEmpty()) {
            return null;
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        String normVar = variant == null ? "" : variant;
        if (mobId != null && DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            String hKey = "human#" + (humanSkinUuid == null ? "" : humanSkinUuid);
            int[] cached = FILLED_PIXELS_CACHE.get(hKey);
            if (cached != null) {
                return cached;
            }
            int[] loaded = null;
            if (humanSkinUuid != null && (humanSkinUuid.startsWith("https://")
                    || humanSkinUuid.startsWith("http://")
                    || humanSkinUuid.startsWith("local:"))) {
                int[] raw = ClientDisguiseCache.getSkinPixels(humanSkinUuid);
                if (raw != null && raw.length >= 64 * 64) {
                    loaded = compositeHumanOuterLayer(raw);
                    PALETTE_CACHE.put(hKey, TargetPaletteExtractor.extractPalette(loaded));
                }
            }
            if (loaded == null) {
                Identifier skin = resolveHumanSkin(humanSkinUuid);
                int[] read = tryRead64x64Pixels(skin, hKey);
                if (read != null) {
                    loaded = compositeHumanOuterLayer(read);
                    PALETTE_CACHE.put(hKey, TargetPaletteExtractor.extractPalette(loaded));
                }
            }
            if (loaded != null) {
                FILLED_PIXELS_CACHE.put(hKey, loaded);
                return loaded;
            }
            return null;
        }
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + normVar;
        if (!FILLED_PIXELS_CACHE.containsKey(key)) {
            resolveFilledMobSkin(mobIdStr, isBaby, normVar);
        }
        return FILLED_PIXELS_CACHE.get(key);
    }

    public static int[] resolveTargetPalette(String mobIdStr, boolean isBaby, String variant, String humanSkinUuid) {
        if (mobIdStr == null || mobIdStr.isEmpty()) {
            return new int[]{TargetPaletteExtractor.FALLBACK_COLOR};
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        String normVar = variant == null ? "" : variant;
        if (mobId != null && DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            String hKey = "human#" + (humanSkinUuid == null ? "" : humanSkinUuid);
            if (!PALETTE_CACHE.containsKey(hKey)) {
                resolveFilledMobPixels(mobIdStr, isBaby, normVar, humanSkinUuid);
            }
            return PALETTE_CACHE.getOrDefault(hKey, new int[]{TargetPaletteExtractor.FALLBACK_COLOR});
        }
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + normVar;
        if (!PALETTE_CACHE.containsKey(key)) {
            resolveFilledMobSkin(mobIdStr, isBaby, normVar);
        }
        int[] pal = PALETTE_CACHE.get(key);
        if (pal != null && pal.length > 0) {
            return pal;
        }
        int accent = mobId != null
                ? MobDnaProfile.byId(mobId).map(MobDnaProfile::accentColor).orElse(TargetPaletteExtractor.FALLBACK_COLOR)
                : TargetPaletteExtractor.FALLBACK_COLOR;
        return new int[]{accent | 0xFF000000};
    }

    private static int[] compositeHumanOuterLayer(int[] src) {
        int[] out = src.clone();
        if (isRectEmpty(out, 32, 48, 16, 16)) {
            copyRectPixels(out, 40, 16, 32, 48, 16, 16);
        }
        if (isRectEmpty(out, 16, 48, 16, 16)) {
            copyRectPixels(out, 0, 16, 16, 48, 16, 16);
        }
        overlayRectPixels(out, 32, 0, 0, 0, 32, 16);
        overlayRectPixels(out, 16, 32, 16, 16, 24, 16);
        overlayRectPixels(out, 0, 32, 0, 16, 16, 16);
        overlayRectPixels(out, 40, 32, 40, 16, 16, 16);
        overlayRectPixels(out, 0, 48, 16, 48, 16, 16);
        overlayRectPixels(out, 48, 48, 32, 48, 16, 16);
        return out;
    }

    private static boolean isRectEmpty(int[] pixels, int x0, int y0, int w, int h) {
        for (int dy = 0; dy < h; dy++) {
            int row = (y0 + dy) * 64;
            for (int dx = 0; dx < w; dx++) {
                if (((pixels[row + x0 + dx] >>> 24) & 0xFF) >= 16) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void copyRectPixels(int[] pixels, int sx, int sy, int dx, int dy, int w, int h) {
        for (int y = 0; y < h; y++) {
            int sRow = (sy + y) * 64;
            int dRow = (dy + y) * 64;
            for (int x = 0; x < w; x++) {
                pixels[dRow + dx + x] = pixels[sRow + sx + x];
            }
        }
    }

    private static void overlayRectPixels(int[] pixels, int sx, int sy, int dx, int dy, int w, int h) {
        for (int y = 0; y < h; y++) {
            int sRow = (sy + y) * 64;
            int dRow = (dy + y) * 64;
            for (int x = 0; x < w; x++) {
                int top = pixels[sRow + sx + x];
                int a = (top >>> 24) & 0xFF;
                if (a >= 128) {
                    pixels[dRow + dx + x] = top | 0xFF000000;
                }
            }
        }
    }

    private static int[] extractFromNativeImage(NativeImage src, String cacheKey) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        int[] raw = new int[sw * sh];
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                raw[y * sw + x] = src.getPixel(x, y);
            }
        }
        PALETTE_CACHE.put(cacheKey, TargetPaletteExtractor.extractPalette(raw));
        int[] out = new int[64 * 64];
        for (int y = 0; y < 64; y++) {
            int sy = Math.min(sh - 1, (y * sh) / 64);
            for (int x = 0; x < 64; x++) {
                int sx = Math.min(sw - 1, (x * sw) / 64);
                out[y * 64 + x] = src.getPixel(sx, sy);
            }
        }
        return out;
    }

    private static int[] tryRead64x64Pixels(Identifier tex, String cacheKey) {
        if (tex == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            var loadedTex = mc.getTextureManager().getTexture(tex);
            if (loadedTex instanceof DynamicTexture dt) {
                NativeImage pixels = dt.getPixels();
                if (pixels != null) {
                    return extractFromNativeImage(pixels, cacheKey);
                }
            }
        } catch (Throwable ignored) {
        }
        Optional<Resource> resOpt = mc.getResourceManager().getResource(tex);
        if (resOpt.isEmpty()) {
            return null;
        }
        try (InputStream in = resOpt.get().open(); NativeImage src = NativeImage.read(in)) {
            return extractFromNativeImage(src, cacheKey);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
