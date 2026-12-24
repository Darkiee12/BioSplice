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
    public sealed interface PreviewEntityResult permits PreviewEntityResult.Unavailable, PreviewEntityResult.Ready {
        enum Unavailable implements PreviewEntityResult {
            INSTANCE
        }

        record Ready(LivingEntity entity) implements PreviewEntityResult {
        }
    }

    public sealed interface TextureLookup permits TextureLookup.Unavailable, TextureLookup.Resolved {
        enum Unavailable implements TextureLookup {
            INSTANCE
        }

        record Resolved(Identifier texture) implements TextureLookup {
        }
    }

    public sealed interface FilledPixelsResult permits FilledPixelsResult.Unavailable, FilledPixelsResult.Ready {
        enum Unavailable implements FilledPixelsResult {
            INSTANCE
        }

        record Ready(int[] pixels) implements FilledPixelsResult {
        }
    }

    public sealed interface HumanSkinFallback permits HumanSkinFallback.LocalPlayer, HumanSkinFallback.SubjectEntity {
        enum LocalPlayer implements HumanSkinFallback {
            INSTANCE
        }

        record SubjectEntity(Entity entity) implements HumanSkinFallback {
        }
    }

    private sealed interface UvMaskResult permits UvMaskResult.Unmasked, UvMaskResult.Masked {
        enum Unmasked implements UvMaskResult {
            INSTANCE
        }

        record Masked(boolean[] mask) implements UvMaskResult {
        }
    }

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
        if (!id.getPath().startsWith("dynamic/")) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();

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

    public static PreviewEntityResult getPreviewEntity(Identifier mobId) {
        return getPreviewEntity(mobId, false, "");
    }

    public static PreviewEntityResult getPreviewEntity(Identifier mobId, boolean isBaby) {
        return getPreviewEntity(mobId, isBaby, "");
    }

    public static PreviewEntityResult getPreviewEntity(DnaVialComponent dna) {
        if (dna.isCustomAvatar()) {
            return PreviewEntityResult.Unavailable.INSTANCE;
        }
        if (dna.isHuman()) {
            Minecraft mc = Minecraft.getInstance();
            if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
                return PreviewEntityResult.Unavailable.INSTANCE;
            }
            syncCachedLevel(mc.level);
            String skinRef = dna.hasCustomSkinUrl() ? dna.customSkinUrl() : dna.variant();
            return getHumanPreviewEntity(mc, skinRef, dna.isCustomSkinSlim());
        }
        return getPreviewEntity(dna.mobId(), dna.isBaby(), dna.variant(), dna.extraData());
    }

    public static PreviewEntityResult getPreviewEntity(Identifier mobId, boolean isBaby, String variant) {
        return getPreviewEntity(mobId, isBaby, variant, new CompoundTag());
    }

    public static PreviewEntityResult getPreviewEntity(Identifier mobId, boolean isBaby, String variant, CompoundTag extraData) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
            return PreviewEntityResult.Unavailable.INSTANCE;
        }
        syncCachedLevel(mc.level);
        if (!(mobId instanceof Identifier) || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return getHumanPreviewEntity(mc, variant);
        }
        String extraKey = extraData.isEmpty() ? "" : "#" + extraData;
        String key = mobId.toString() + (isBaby ? "#baby" : "#adult") + "#" + variant + extraKey;
        if (PREVIEW_CACHE.lookup(key) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<LivingEntity>(LivingEntity existing)) {
            return new PreviewEntityResult.Ready(existing);
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (typeOpt.isEmpty()) {
            return PreviewEntityResult.Unavailable.INSTANCE;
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
            applyVariant(mc.level, living, variant, extraData);
            PREVIEW_CACHE.put(key, living);
            return new PreviewEntityResult.Ready(living);
        }
        return PreviewEntityResult.Unavailable.INSTANCE;
    }

    private static PreviewEntityResult getHumanPreviewEntity(Minecraft mc, String targetUuidStr) {
        return getHumanPreviewEntity(mc, targetUuidStr, false);
    }

    private static PreviewEntityResult getHumanPreviewEntity(Minecraft mc, String targetUuidStr, boolean slim) {
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel) || !(mc.player instanceof net.minecraft.client.player.LocalPlayer)) {
            return PreviewEntityResult.Unavailable.INSTANCE;
        }
        if (targetUuidStr.startsWith("https://")
                || targetUuidStr.startsWith("http://")
                || targetUuidStr.startsWith("local:")) {
            String cacheKey = "human#url#" + (slim ? "slim#" : "wide#") + targetUuidStr;
            UUID previewUuid = UUID.nameUUIDFromBytes(("biosplice-preview:" + (slim ? "slim:" : "wide:") + targetUuidStr).getBytes(StandardCharsets.UTF_8));
            ClientDisguiseCache.registerPreviewSkin(previewUuid, targetUuidStr, slim);
            if (PREVIEW_CACHE.lookup(cacheKey) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<LivingEntity>(LivingEntity cached)) {
                return new PreviewEntityResult.Ready(cached);
            }
            RemotePlayer dummy = new RemotePlayer(mc.level, new GameProfile(previewUuid, "Preview"));
            dummy.setId(-20000 - PREVIEW_CACHE.size());
            PREVIEW_CACHE.put(cacheKey, dummy);
            return new PreviewEntityResult.Ready(dummy);
        }
        GameProfile profile = mc.player.getGameProfile();
        String cacheKey = "human#" + profile.id();
        if (!targetUuidStr.isEmpty() && mc.getConnection() instanceof net.minecraft.client.multiplayer.ClientPacketListener conn) {
            try {
                UUID targetUuid = UUID.fromString(targetUuidStr);
                if (conn.getPlayerInfo(targetUuid) instanceof PlayerInfo info) {
                    profile = info.getProfile();
                    cacheKey = "human#" + profile.id();
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (PREVIEW_CACHE.lookup(cacheKey) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<LivingEntity>(LivingEntity cached)) {
            return new PreviewEntityResult.Ready(cached);
        }
        RemotePlayer dummy = new RemotePlayer(mc.level, profile);
        dummy.setId(-30000 - PREVIEW_CACHE.size());
        PREVIEW_CACHE.put(cacheKey, dummy);
        return new PreviewEntityResult.Ready(dummy);
    }

    private static void applyVariant(net.minecraft.world.level.Level level, LivingEntity living, String variant, CompoundTag extraData) {
        MobCompatRegistry.applyToEntity(level, living, variant, extraData);
    }

    public static TextureLookup resolveMobTexture(String mobIdStr, boolean isBaby) {
        return resolveMobTexture(mobIdStr, isBaby, "");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static TextureLookup resolveMobTexture(String mobIdStr, boolean isBaby, String variant) {
        if (mobIdStr.isEmpty()) {
            return TextureLookup.Unavailable.INSTANCE;
        }
        if (!(Identifier.tryParse(mobIdStr) instanceof Identifier mobId) || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return TextureLookup.Unavailable.INSTANCE;
        }
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + variant;
        if (TEXTURE_CACHE.lookup(key) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<Identifier>(Identifier existing)) {
            return new TextureLookup.Resolved(existing);
        }
        if (!(getPreviewEntity(mobId, isBaby, variant) instanceof PreviewEntityResult.Ready(LivingEntity living))) {
            return TextureLookup.Unavailable.INSTANCE;
        }
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            TextureLookup resolved = TextureLookup.Unavailable.INSTANCE;
            if (renderer instanceof LivingEntityRenderer livingRenderer) {
                EntityRenderState state = dispatcher.extractEntity(living, 0.0f);
                if (state instanceof LivingEntityRenderState livingState) {
                    if (livingRenderer.getTextureLocation(livingState) instanceof Identifier tex) {
                        resolved = new TextureLookup.Resolved(tex);
                    }
                }
            }
            if (resolved instanceof TextureLookup.Unavailable && renderer instanceof EntityRenderer<?, ?>) {
                try {
                    java.lang.reflect.Method m = renderer.getClass().getMethod("getTextureLocation", LivingEntity.class);
                    Object res = m.invoke(renderer, living);
                    if (res instanceof Identifier id) {
                        resolved = new TextureLookup.Resolved(id);
                    }
                } catch (Throwable ex) {
                    dev.biosplice.BioSpliceMod.LOGGER.debug("Reflective getTextureLocation failed for {}", mobIdStr, ex);
                }
            }
            if (resolved instanceof TextureLookup.Resolved(Identifier tex)) {
                TEXTURE_CACHE.put(key, tex);
                return resolved;
            }
        } catch (Throwable ex) {
            dev.biosplice.BioSpliceMod.LOGGER.debug("Mob texture resolution failed for {}", mobIdStr, ex);
        }
        return TextureLookup.Unavailable.INSTANCE;
    }

    public static TextureLookup resolveHumanSkin(String targetSkinUuid) {
        return resolveHumanSkin(targetSkinUuid, HumanSkinFallback.LocalPlayer.INSTANCE);
    }

    public static TextureLookup resolveHumanSkin(String targetSkinUuid, HumanSkinFallback fallback) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer)) {
            return TextureLookup.Unavailable.INSTANCE;
        }
        if (targetSkinUuid.startsWith("https://")
                || targetSkinUuid.startsWith("http://")
                || targetSkinUuid.startsWith("local:")) {
            return switch (ClientDisguiseCache.getOrDownloadSkinTexture(targetSkinUuid)) {
                case ClientDisguiseCache.SkinTextureResult.Ready(Identifier downloaded) -> new TextureLookup.Resolved(downloaded);
                case ClientDisguiseCache.SkinTextureResult.Pending _ -> TextureLookup.Unavailable.INSTANCE;
            };
        }
        if (!targetSkinUuid.isEmpty() && mc.getConnection() instanceof net.minecraft.client.multiplayer.ClientPacketListener conn) {
            try {
                UUID uuid = UUID.fromString(targetSkinUuid);
                if (conn.getPlayerInfo(uuid) instanceof PlayerInfo info
                        && ClientDisguiseCache.getOriginalSkin(info) instanceof net.minecraft.world.entity.player.PlayerSkin orig) {
                    return new TextureLookup.Resolved(orig.body().texturePath());
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (mc.getConnection() instanceof net.minecraft.client.multiplayer.ClientPacketListener conn) {
            UUID fallbackUuid = switch (fallback) {
                case HumanSkinFallback.SubjectEntity(Entity subjectEntity) -> subjectEntity.getUUID();
                case HumanSkinFallback.LocalPlayer _ -> mc.player.getUUID();
            };
            if (conn.getPlayerInfo(fallbackUuid) instanceof PlayerInfo info
                    && ClientDisguiseCache.getOriginalSkin(info) instanceof net.minecraft.world.entity.player.PlayerSkin orig) {
                return new TextureLookup.Resolved(orig.body().texturePath());
            }
        }
        if (fallback instanceof HumanSkinFallback.SubjectEntity(Entity subjectEntity)
                && subjectEntity instanceof net.minecraft.client.player.AbstractClientPlayer clientPlayer) {
            return new TextureLookup.Resolved(clientPlayer.getSkin().body().texturePath());
        }
        return new TextureLookup.Resolved(mc.player.getSkin().body().texturePath());
    }

    public static TextureLookup resolveFilledMobSkin(String mobIdStr, boolean isBaby, String variant) {
        if (mobIdStr.isEmpty()) {
            return TextureLookup.Unavailable.INSTANCE;
        }
        if (!(Identifier.tryParse(mobIdStr) instanceof Identifier mobId) || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return resolveHumanSkin(variant);
        }
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + variant;
        if (FILLED_SKIN_CACHE.lookup(key) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<Identifier>(Identifier existing)) {
            return new TextureLookup.Resolved(existing);
        }
        if (!(resolveMobTexture(mobIdStr, isBaby, variant) instanceof TextureLookup.Resolved(Identifier rawTex))) {
            return TextureLookup.Unavailable.INSTANCE;
        }
        Minecraft mc = Minecraft.getInstance();
        Identifier sourceTex = rawTex;
        int sourceTintRgb = 0xFFFFFF;
        boolean useModelUvMask = true;
        if (getPreviewEntity(mobId, isBaby, variant) instanceof PreviewEntityResult.Ready(LivingEntity previewLiving)
                && previewLiving instanceof net.minecraft.world.entity.animal.sheep.Sheep sheep
                && !sheep.isSheared()) {
            sourceTex = Identifier.withDefaultNamespace(
                    isBaby ? "textures/entity/sheep/sheep_wool_baby.png" : "textures/entity/sheep/sheep_wool.png"
            );
            sourceTintRgb = sheep.getColor().getTextureDiffuseColor() & 0xFFFFFF;
            useModelUvMask = false;
        }
        Optional<Resource> resOpt = mc.getResourceManager().getResource(sourceTex);
        if (resOpt.isEmpty() && !sourceTex.equals(rawTex)) {
            sourceTex = rawTex;
            sourceTintRgb = 0xFFFFFF;
            useModelUvMask = true;
            resOpt = mc.getResourceManager().getResource(rawTex);
        }
        if (resOpt.isEmpty()) {
            FILLED_SKIN_CACHE.put(key, rawTex);
            return new TextureLookup.Resolved(rawTex);
        }
        try (InputStream in = resOpt.get().open(); NativeImage src = NativeImage.read(in)) {
            int sw = src.getWidth();
            int sh = src.getHeight();
            UvMaskResult uvMaskResult = useModelUvMask
                    ? buildModelUvMask(mobId, isBaby, variant, sw, sh)
                    : UvMaskResult.Unmasked.INSTANCE;
            int[] rawArgb = new int[sw * sh];
            List<int[]> patches = new ArrayList<>();
            List<Integer> opaquePixels = new ArrayList<>();
            for (int y = 0; y < sh; y++) {
                for (int x = 0; x < sw; x++) {
                    int idx = y * sw + x;
                    int px = tintArgb(src.getPixel(x, y), sourceTintRgb);
                    rawArgb[idx] = px;
                    if (((px >>> 24) & 0xFF) >= 160 && isUvPixelIncluded(uvMaskResult, idx)) {
                        opaquePixels.add(px | 0xFF000000);
                    }
                }
            }
            int[] paletteInput = switch (uvMaskResult) {
                case UvMaskResult.Masked(boolean[] mask) -> TargetPaletteExtractor.maskPixelsByUv(rawArgb, mask);
                case UvMaskResult.Unmasked _ -> rawArgb;
            };
            PALETTE_CACHE.put(key, TargetPaletteExtractor.extractPalette(paletteInput));
            if (opaquePixels.isEmpty()) {
                for (int y = 0; y < sh; y++) {
                    for (int x = 0; x < sw; x++) {
                        int px = tintArgb(src.getPixel(x, y), sourceTintRgb);
                        if (((px >>> 24) & 0xFF) >= 160) {
                            opaquePixels.add(px | 0xFF000000);
                        }
                    }
                }
            }
            if (opaquePixels.isEmpty()) {
                FILLED_SKIN_CACHE.put(key, rawTex);
                return new TextureLookup.Resolved(rawTex);
            }
            for (int y = 0; y <= sh - 4; y += 2) {
                for (int x = 0; x <= sw - 4; x += 2) {
                    boolean allOpaque = true;
                    for (int dy = 0; dy < 4 && allOpaque; dy++) {
                        for (int dx = 0; dx < 4; dx++) {
                            int pxIdx = (y + dy) * sw + (x + dx);
                            if (((src.getPixel(x + dx, y + dy) >>> 24) & 0xFF) < 160
                                    || !isUvPixelIncluded(uvMaskResult, pxIdx)) {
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
                                        || !isUvPixelIncluded(uvMaskResult, pxIdx)) {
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
                                int argb = tintArgb(src.getPixel(patch[0] + dx, patch[1] + dy), sourceTintRgb) | 0xFF000000;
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
            return new TextureLookup.Resolved(filledId);
        } catch (Throwable ex) {
            dev.biosplice.BioSpliceMod.LOGGER.debug("Dynamic filled mob skin generation failed for {}", key, ex);
            FILLED_SKIN_CACHE.put(key, rawTex);
            return new TextureLookup.Resolved(rawTex);
        }
    }

    private static boolean isUvPixelIncluded(UvMaskResult uvMaskResult, int idx) {
        return switch (uvMaskResult) {
            case UvMaskResult.Unmasked _ -> true;
            case UvMaskResult.Masked(boolean[] mask) -> mask[idx];
        };
    }

    private static int tintArgb(int argb, int tintRgb) {
        if ((tintRgb & 0xFFFFFF) == 0xFFFFFF) {
            return argb;
        }
        int a = argb & 0xFF000000;
        int r = (((argb >>> 16) & 0xFF) * ((tintRgb >>> 16) & 0xFF)) / 255;
        int g = (((argb >>> 8) & 0xFF) * ((tintRgb >>> 8) & 0xFF)) / 255;
        int b = ((argb & 0xFF) * (tintRgb & 0xFF)) / 255;
        return a | (r << 16) | (g << 8) | b;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static UvMaskResult buildModelUvMask(Identifier mobId, boolean isBaby, String variant, int sw, int sh) {
        if (sw <= 0 || sh <= 0) {
            return UvMaskResult.Unmasked.INSTANCE;
        }
        if (!(getPreviewEntity(mobId, isBaby, variant) instanceof PreviewEntityResult.Ready(LivingEntity living))) {
            return UvMaskResult.Unmasked.INSTANCE;
        }
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            EntityRenderer renderer = dispatcher.getRenderer(living);
            if (!(renderer instanceof LivingEntityRenderer livingRenderer)) {
                return UvMaskResult.Unmasked.INSTANCE;
            }
            EntityModel<?> resolvedRawModel = livingRenderer instanceof dev.biosplice.client.mixin.AgeableMobRendererAccessor ageable
                    ? (living.isBaby() ? ageable.biosplice$babyModel() : ageable.biosplice$adultModel())
                    : livingRenderer.getModel();
            if (!(resolvedRawModel instanceof EntityModel model)
                    || !(model.root() instanceof ModelPart rootPart)) {
                return UvMaskResult.Unmasked.INSTANCE;
            }
            boolean[] mask = new boolean[sw * sh];
            boolean[] marked = {false};
            rootPart.visit(new PoseStack(), (pose, path, idx, cube) -> {
                if (!(cube.polygons instanceof ModelPart.Polygon[])) {
                    return;
                }
                for (ModelPart.Polygon poly : cube.polygons) {
                    ModelPart.Vertex[] verts = poly.vertices();
                    if (verts.length == 0) {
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
            return marked[0] ? new UvMaskResult.Masked(mask) : UvMaskResult.Unmasked.INSTANCE;
        } catch (Throwable ignored) {
            return UvMaskResult.Unmasked.INSTANCE;
        }
    }

    public static FilledPixelsResult resolveFilledMobPixels(String mobIdStr, boolean isBaby, String variant, String humanSkinUuid) {
        if (mobIdStr.isEmpty()) {
            return FilledPixelsResult.Unavailable.INSTANCE;
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (DnaVialComponent.AVATAR_DNA_ID.equals(mobId)) {
            return dev.biosplice.client.compat.figura.ClientAvatarMorphController.activeFilledSkinPixels();
        }
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            String hKey = "human#" + humanSkinUuid;
            if (FILLED_PIXELS_CACHE.lookup(hKey) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<int[]>(int[] cached)) {
                return new FilledPixelsResult.Ready(cached);
            }
            FilledPixelsResult loaded = FilledPixelsResult.Unavailable.INSTANCE;
            if (humanSkinUuid.startsWith("https://")
                    || humanSkinUuid.startsWith("http://")
                    || humanSkinUuid.startsWith("local:")) {
                if (ClientDisguiseCache.getSkinPixels(humanSkinUuid) instanceof ClientDisguiseCache.SkinPixelsResult.Ready(int[] raw) && raw.length >= 64 * 64) {
                    int[] composited = compositeHumanOuterLayer(raw);
                    PALETTE_CACHE.put(hKey, TargetPaletteExtractor.extractPalette(composited));
                    loaded = new FilledPixelsResult.Ready(composited);
                }
            }
            if (loaded instanceof FilledPixelsResult.Unavailable
                    && resolveHumanSkin(humanSkinUuid) instanceof TextureLookup.Resolved(Identifier skin)
                    && tryRead64x64Pixels(skin, hKey) instanceof FilledPixelsResult.Ready(int[] read)) {
                int[] composited = compositeHumanOuterLayer(read);
                PALETTE_CACHE.put(hKey, TargetPaletteExtractor.extractPalette(composited));
                loaded = new FilledPixelsResult.Ready(composited);
            }
            if (loaded instanceof FilledPixelsResult.Ready(int[] readyPixels)) {
                FILLED_PIXELS_CACHE.put(hKey, readyPixels);
                return loaded;
            }
            return FilledPixelsResult.Unavailable.INSTANCE;
        }
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + variant;
        if (!FILLED_PIXELS_CACHE.containsKey(key)) {
            resolveFilledMobSkin(mobIdStr, isBaby, variant);
        }
        return switch (FILLED_PIXELS_CACHE.lookup(key)) {
            case dev.biosplice.util.BoundedResourceCache.Lookup.Hit<int[]>(int[] cached) -> new FilledPixelsResult.Ready(cached);
            case dev.biosplice.util.BoundedResourceCache.Lookup.Miss<int[]> _ -> FilledPixelsResult.Unavailable.INSTANCE;
        };
    }

    public static int[] resolveTargetPalette(String mobIdStr, boolean isBaby, String variant, String humanSkinUuid) {
        if (mobIdStr.isEmpty()) {
            return new int[]{TargetPaletteExtractor.FALLBACK_COLOR};
        }
        Identifier mobId = Identifier.tryParse(mobIdStr);
        if (DnaVialComponent.AVATAR_DNA_ID.equals(mobId)) {
            return dev.biosplice.client.compat.figura.ClientAvatarMorphController.activePalette()
                    .orElseGet(() -> new int[]{TargetPaletteExtractor.FALLBACK_COLOR});
        }
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            String hKey = "human#" + humanSkinUuid;
            if (!PALETTE_CACHE.containsKey(hKey)) {
                resolveFilledMobPixels(mobIdStr, isBaby, variant, humanSkinUuid);
            }
            return PALETTE_CACHE.getOrDefault(hKey, new int[]{TargetPaletteExtractor.FALLBACK_COLOR});
        }
        String key = mobIdStr + (isBaby ? "#baby" : "#adult") + "#" + variant;
        if (!PALETTE_CACHE.containsKey(key)) {
            resolveFilledMobSkin(mobIdStr, isBaby, variant);
        }
        if (PALETTE_CACHE.lookup(key) instanceof dev.biosplice.util.BoundedResourceCache.Lookup.Hit<int[]>(int[] pal) && pal.length > 0) {
            return pal;
        }
        int accent = mobId instanceof Identifier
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

    private static FilledPixelsResult tryRead64x64Pixels(Identifier tex, String cacheKey) {
        Minecraft mc = Minecraft.getInstance();
        try {
            var loadedTex = mc.getTextureManager().getTexture(tex);
            if (loadedTex instanceof DynamicTexture dt) {
                if (dt.getPixels() instanceof NativeImage pixels) {
                    return new FilledPixelsResult.Ready(extractFromNativeImage(pixels, cacheKey));
                }
            }
        } catch (Throwable ignored) {
        }
        Optional<Resource> resOpt = mc.getResourceManager().getResource(tex);
        if (resOpt.isEmpty()) {
            return FilledPixelsResult.Unavailable.INSTANCE;
        }
        try (InputStream in = resOpt.get().open(); NativeImage src = NativeImage.read(in)) {
            return new FilledPixelsResult.Ready(extractFromNativeImage(src, cacheKey));
        } catch (Throwable ignored) {
            return FilledPixelsResult.Unavailable.INSTANCE;
        }
    }
}
