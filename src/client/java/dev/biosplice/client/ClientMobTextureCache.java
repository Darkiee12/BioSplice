package dev.biosplice.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.rabbit.Rabbit;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class ClientMobTextureCache {
    private static final Map<String, LivingEntity> PREVIEW_CACHE = new HashMap<>();
    private static final Map<String, Identifier> TEXTURE_CACHE = new HashMap<>();
    private static final Map<String, Identifier> FILLED_SKIN_CACHE = new HashMap<>();
    private static int cachedLevelHash = 0;

    private ClientMobTextureCache() {}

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
            int levelHash = System.identityHashCode(mc.level);
            if (levelHash != cachedLevelHash) {
                PREVIEW_CACHE.clear();
                TEXTURE_CACHE.clear();
                cachedLevelHash = levelHash;
            }
            String skinRef = dna.hasCustomSkinUrl() ? dna.customSkinUrl() : dna.variant();
            return getHumanPreviewEntity(mc, skinRef, dna.isCustomSkinSlim());
        }
        return getPreviewEntity(dna.mobId(), dna.isBaby(), dna.variant());
    }

    public static LivingEntity getPreviewEntity(Identifier mobId, boolean isBaby, String variant) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        int levelHash = System.identityHashCode(mc.level);
        if (levelHash != cachedLevelHash) {
            PREVIEW_CACHE.clear();
            TEXTURE_CACHE.clear();
            cachedLevelHash = levelHash;
        }
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return getHumanPreviewEntity(mc, variant);
        }
        String normVar = variant == null ? "" : variant;
        String key = mobId.toString() + (isBaby ? "#baby" : "#adult") + "#" + normVar;
        if (PREVIEW_CACHE.containsKey(key)) {
            return PREVIEW_CACHE.get(key);
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (typeOpt.isEmpty()) {
            return null;
        }
        Entity created = typeOpt.get().create(mc.level, EntitySpawnReason.COMMAND);
        if (created instanceof LivingEntity living) {
            if (isBaby && living instanceof AgeableMob ageable) {
                ageable.setBaby(true);
            }
            applyVariant(mc.level, living, normVar);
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
        if (targetUuidStr != null && (targetUuidStr.startsWith("https://") || targetUuidStr.startsWith("http://"))) {
            String cacheKey = "human#url#" + (slim ? "slim#" : "wide#") + targetUuidStr;
            UUID previewUuid = UUID.nameUUIDFromBytes(("biosplice-preview:" + (slim ? "slim:" : "wide:") + targetUuidStr).getBytes(StandardCharsets.UTF_8));
            ClientDisguiseCache.registerPreviewSkin(previewUuid, targetUuidStr, slim);
            LivingEntity cached = PREVIEW_CACHE.get(cacheKey);
            if (cached != null) {
                return cached;
            }
            RemotePlayer dummy = new RemotePlayer(mc.level, new GameProfile(previewUuid, "Preview"));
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
        PREVIEW_CACHE.put(cacheKey, dummy);
        return dummy;
    }

    private static void applyVariant(net.minecraft.world.level.Level level, LivingEntity living, String variant) {
        MobCompatRegistry.applyToEntity(level, living, variant, new CompoundTag());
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        if (targetSkinUuid != null && (targetSkinUuid.startsWith("https://") || targetSkinUuid.startsWith("http://"))) {
            return ClientDisguiseCache.getOrDownloadSkinTexture(targetSkinUuid);
        }
        if (targetSkinUuid != null && !targetSkinUuid.isEmpty() && mc.getConnection() != null) {
            try {
                UUID uuid = UUID.fromString(targetSkinUuid);
                PlayerInfo info = mc.getConnection().getPlayerInfo(uuid);
                if (info != null) {
                    return info.getSkin().body().texturePath();
                }
            } catch (IllegalArgumentException ignored) {
            }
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
            List<int[]> patches = new ArrayList<>();
            List<Integer> opaquePixels = new ArrayList<>();
            for (int y = 0; y < sh; y++) {
                for (int x = 0; x < sw; x++) {
                    int px = src.getPixel(x, y);
                    if (((px >>> 24) & 0xFF) >= 160) {
                        opaquePixels.add(px | 0xFF000000);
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
                            if (((src.getPixel(x + dx, y + dy) >>> 24) & 0xFF) < 160) {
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
            NativeImage filled = new NativeImage(64, 64, false);
            int seed = key.hashCode();
            if (!patches.isEmpty()) {
                for (int by = 0; by < 16; by++) {
                    for (int bx = 0; bx < 16; bx++) {
                        int h = Math.abs((bx * 73856093) ^ (by * 19349663) ^ seed);
                        int[] patch = patches.get(h % patches.size());
                        for (int dy = 0; dy < 4; dy++) {
                            for (int dx = 0; dx < 4; dx++) {
                                int argb = src.getPixel(patch[0] + dx, patch[1] + dy) | 0xFF000000;
                                filled.setPixel(bx * 4 + dx, by * 4 + dy, argb);
                            }
                        }
                    }
                }
            } else {
                for (int y = 0; y < 64; y++) {
                    for (int x = 0; x < 64; x++) {
                        int h = Math.abs(((x / 2) * 73856093) ^ ((y / 2) * 19349663) ^ seed);
                        filled.setPixel(x, y, opaquePixels.get(h % opaquePixels.size()));
                    }
                }
            }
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
}
