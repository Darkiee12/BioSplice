package dev.biosplice.client;

import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.network.BloodExtractorStatePayload;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ClientMorphState {
    private static final Set<String> QUADRUPED_MOBS = Set.of(
            "spider", "cave_spider", "wolf", "cat", "ocelot", "fox",
            "pig", "cow", "mooshroom", "sheep", "goat", "horse",
            "donkey", "mule", "llama", "camel", "panda", "polar_bear",
            "dolphin", "salmon", "axolotl", "turtle", "hoglin", "ravager", "frog",
            "rabbit", "armadillo"
    );
    private static final Set<String> WINGED_MOBS = Set.of(
            "parrot", "chicken", "bee", "bat", "allay", "phantom", "vex"
    );

    private static MorphPhase phase = MorphPhase.IDLE;
    private static String sourceMobId = "";
    private static String sourceName = "";
    private static String mobId = "";
    private static String targetName = "";
    private static String targetSkinUuid = "";
    private static String targetVariant = "";
    private static String activeShapeVariant = "";
    private static boolean targetBaby = false;
    private static int purity = 0;
    private static int elapsedTicks = 0;
    private static int totalTicks = MorphPhase.TOTAL_DURATION_TICKS;
    private static float stability = 0.0f;
    private static boolean imperfect = false;
    private static double chamberX = 0.0;
    private static double chamberY = 0.0;
    private static double chamberZ = 0.0;
    private static double helmetY = 0.0;

    private static boolean bloodExtractorLocked = false;
    private static int bloodExtractorPurity = 0;
    private static int acclimationTicks = 0;
    private static CameraType savedCameraType = null;
    private static boolean cameraAutoSwitched = false;
    private static List<LeashSyncPayload.LeashLink> activeLeashes = Collections.emptyList();
    private static final Map<BlockPos, MobMorphVisual> ACTIVE_MOB_MORPHS = new HashMap<>();

    private ClientMorphState() {}

    public static void update(MorphSyncPayload payload) {
        MorphPhase prev = phase;
        try {
            phase = MorphPhase.valueOf(payload.phaseName());
        } catch (IllegalArgumentException ignored) {
            phase = MorphPhase.IDLE;
        }
        sourceMobId = payload.sourceMobId();
        sourceName = payload.sourceName();
        mobId = payload.mobId();
        targetName = payload.targetName();
        targetSkinUuid = payload.targetSkinUuid();
        if (targetSkinUuid != null && (targetSkinUuid.startsWith("https://") || targetSkinUuid.startsWith("http://"))) {
            ClientDisguiseCache.getOrDownloadSkinTexture(targetSkinUuid);
        }
        targetVariant = payload.targetVariant();
        targetBaby = payload.targetBaby();
        purity = payload.purity();
        elapsedTicks = payload.elapsedTicks();
        totalTicks = Math.max(200, payload.totalTicks());
        stability = payload.stability();
        imperfect = payload.imperfect();
        chamberX = payload.chamberX();
        chamberY = payload.chamberY();
        chamberZ = payload.chamberZ();
        helmetY = payload.helmetY();

        if (phase == MorphPhase.MORPHED || phase == MorphPhase.NEURAL_LOCK || phase == MorphPhase.STABILIZING) {
            if (!targetVariant.isEmpty()) {
                activeShapeVariant = targetVariant;
            } else if ("human".equals(mobPath())) {
                activeShapeVariant = "";
            }
        } else if ((phase == MorphPhase.LOCKING || phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH)
                && activeShapeVariant.isEmpty()
                && "cobblemon:pokemon".equals(sourceMobId)
                && !sourceName.isEmpty()) {
            String low = sourceName.toLowerCase(java.util.Locale.ROOT).trim();
            if (low.startsWith("shiny ")) {
                activeShapeVariant = low.substring(6).replace(" ", "") + " shiny";
            } else {
                activeShapeVariant = low.replace(" ", "");
            }
        }

        if (phase == MorphPhase.MORPHED && prev != MorphPhase.MORPHED && !mobPath().isEmpty() && !"human".equals(mobPath())) {
            acclimationTicks = 140;
        } else if (phase == MorphPhase.IDLE || phase == MorphPhase.FAILED) {
            acclimationTicks = 0;
        }
    }

    public static void clientTick(Minecraft mc) {
        if (acclimationTicks > 0) {
            acclimationTicks--;
        }
        ensureClientShapeSynced(mc);
        if (isInsideChamber()) {
            if (!cameraAutoSwitched && mc.options != null) {
                savedCameraType = mc.options.getCameraType();
                if (savedCameraType.isFirstPerson()) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
                cameraAutoSwitched = true;
            }
        } else if (cameraAutoSwitched) {
            if (savedCameraType != null && mc.options != null) {
                mc.options.setCameraType(savedCameraType);
            }
            savedCameraType = null;
            cameraAutoSwitched = false;
        }
    }

    public static void ensureClientShapeSynced(Minecraft mc) {
        if (mc == null || mc.player == null) {
            return;
        }
        ensureClientShapeSynced(mc, mc.player, 1.0f);
    }

    public static void ensureClientShapeSynced(Minecraft mc, net.minecraft.world.entity.player.Player targetPlayer, float partialTicks) {
        if (mc == null || mc.level == null || targetPlayer == null) {
            return;
        }
        boolean isLocal = mc.player != null && targetPlayer.getId() == mc.player.getId();
        LivingEntity shape = dev.tocraft.walkers.api.PlayerShape.getCurrentShape(targetPlayer);
        if (shape == null) {
            if (isLocal && (phase == MorphPhase.IDLE || phase == MorphPhase.FAILED)) {
                activeShapeVariant = "";
            }
            return;
        }
        MobCompatRegistry.syncUniversalEntityState(shape, targetPlayer, partialTicks);
        String variantToSync = "";
        if (isLocal) {
            boolean preSwapPhase = phase == MorphPhase.LOCKING
                    || phase == MorphPhase.INJECTING
                    || phase == MorphPhase.PARTIAL_MORPH;
            variantToSync = preSwapPhase
                    ? activeShapeVariant
                    : (!targetVariant.isEmpty() ? targetVariant : activeShapeVariant);
        }
        MobCompatRegistry.syncClientShape(mc.level, shape, targetPlayer, variantToSync, null, partialTicks);
    }

    public static void updateLeashes(LeashSyncPayload payload) {
        activeLeashes = payload.links();
    }

    public static void updateMobMorph(MobMorphSyncPayload payload) {
        BlockPos key = payload.podPos().immutable();
        MorphPhase parsed;
        try {
            parsed = MorphPhase.valueOf(payload.phaseName());
        } catch (IllegalArgumentException ignored) {
            parsed = MorphPhase.IDLE;
        }
        if (parsed == MorphPhase.IDLE || parsed == MorphPhase.FAILED || payload.entityId() < 0) {
            ACTIVE_MOB_MORPHS.remove(key);
            return;
        }
        ACTIVE_MOB_MORPHS.put(key, new MobMorphVisual(
                payload.entityId(),
                key,
                parsed,
                payload.targetMobId(),
                payload.targetVariant(),
                payload.targetBaby(),
                payload.elapsedTicks(),
                Math.max(200, payload.totalTicks()),
                payload.helmetY()
        ));
    }

    public static LivingEntity matchPlayerShapeForRenderState(LivingEntityRenderState state, Minecraft mc) {
        if (mc == null || mc.player == null || !isInsideChamber()) {
            return null;
        }
        LivingEntity shape = dev.tocraft.walkers.api.PlayerShape.getCurrentShape(mc.player);
        if (shape == null) {
            return null;
        }
        double dx = state.x - mc.player.getX();
        double dy = state.y - mc.player.getY();
        double dz = state.z - mc.player.getZ();
        if (dx * dx + dy * dy + dz * dz <= 0.16
                && Math.abs(state.boundingBoxHeight - shape.getBbHeight()) <= 0.25f
                && Math.abs(state.boundingBoxWidth - shape.getBbWidth()) <= 0.25f) {
            return shape;
        }
        return null;
    }

    public static MobMorphMatch findMobMorphForRenderState(LivingEntityRenderState state, Minecraft mc) {
        if (ACTIVE_MOB_MORPHS.isEmpty() || mc.level == null) {
            return null;
        }
        for (MobMorphVisual visual : ACTIVE_MOB_MORPHS.values()) {
            Entity raw = mc.level.getEntity(visual.entityId());
            if (!(raw instanceof LivingEntity living)) {
                continue;
            }
            double dx = state.x - living.getX();
            double dy = state.y - living.getY();
            double dz = state.z - living.getZ();
            if (dx * dx + dy * dy + dz * dz > 0.25) {
                continue;
            }
            if (Math.abs(state.boundingBoxHeight - living.getBbHeight()) > 0.35f
                    || Math.abs(state.boundingBoxWidth - living.getBbWidth()) > 0.35f) {
                continue;
            }
            return new MobMorphMatch(living, visual);
        }
        return null;
    }

    public record MobMorphMatch(LivingEntity entity, MobMorphVisual visual) {}

    public record MobMorphVisual(
            int entityId,
            BlockPos podPos,
            MorphPhase phase,
            String targetMobId,
            String targetVariant,
            boolean targetBaby,
            int elapsedTicks,
            int totalTicks,
            double helmetY
    ) {
        public boolean isRestrained() {
            return phase == MorphPhase.LOCKING
                    || phase == MorphPhase.INJECTING
                    || phase == MorphPhase.PARTIAL_MORPH
                    || phase == MorphPhase.NEURAL_LOCK;
        }

        public float stabilizeProgress() {
            if (phase != MorphPhase.STABILIZING) {
                return 0.0f;
            }
            int start = MorphPhase.neuralEnd(totalTicks);
            return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, totalTicks - start)));
        }

        public float restraintProgress() {
            if (phase == MorphPhase.STABILIZING) {
                return Math.max(0.0f, 1.0f - stabilizeProgress() / 0.65f);
            }
            if (!isRestrained()) return 0.0f;
            float lockEnd = Math.max(30.0f, MorphPhase.lockingEnd(totalTicks) * 0.55f);
            return Math.max(0.0f, Math.min(1.0f, elapsedTicks / lockEnd));
        }

        public float ankleRestraintProgress() {
            if (phase == MorphPhase.STABILIZING) {
                return Math.max(0.0f, 1.0f - stabilizeProgress() / 0.35f);
            }
            return restraintProgress();
        }

        public float wristRestraintProgress() {
            if (phase == MorphPhase.STABILIZING) {
                return Math.max(0.0f, 1.0f - Math.max(0.0f, stabilizeProgress() - 0.30f) / 0.35f);
            }
            return restraintProgress();
        }

        public float helmetProgress() {
            if (phase == MorphPhase.STABILIZING) {
                return Math.max(0.0f, 1.0f - Math.max(0.0f, stabilizeProgress() - 0.55f) / 0.45f);
            }
            if (!isRestrained()) return 0.0f;
            float start = Math.max(12.0f, MorphPhase.lockingEnd(totalTicks) * 0.20f);
            float span = Math.max(20.0f, MorphPhase.lockingEnd(totalTicks) * 0.45f);
            return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / span));
        }

        public float dissolveProgress() {
            if (phase != MorphPhase.INJECTING && phase != MorphPhase.PARTIAL_MORPH) {
                return 0.0f;
            }
            int start = MorphPhase.lockingEnd(totalTicks);
            int end = MorphPhase.partialEnd(totalTicks);
            return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, end - start)));
        }

        public float anatomyGrowthProgress() {
            if (phase != MorphPhase.PARTIAL_MORPH && phase != MorphPhase.NEURAL_LOCK) {
                return 0.0f;
            }
            int start = MorphPhase.injectingEnd(totalTicks);
            int end = MorphPhase.partialEnd(totalTicks);
            return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, end - start)));
        }

        public Identifier dissolveTexture() {
            Identifier filled = ClientMobTextureCache.resolveFilledMobSkin(targetMobId, targetBaby, targetVariant);
            if (filled != null) {
                return filled;
            }
            return ClientMobTextureCache.resolveMobTexture(targetMobId, targetBaby, targetVariant);
        }
    }

    public static void reset(Minecraft mc) {
        if (cameraAutoSwitched && savedCameraType != null && mc != null && mc.options != null) {
            mc.options.setCameraType(savedCameraType);
        }
        savedCameraType = null;
        cameraAutoSwitched = false;
        phase = MorphPhase.IDLE;
        sourceMobId = "";
        sourceName = "";
        mobId = "";
        targetName = "";
        targetSkinUuid = "";
        targetVariant = "";
        activeShapeVariant = "";
        targetBaby = false;
        purity = 0;
        elapsedTicks = 0;
        totalTicks = MorphPhase.TOTAL_DURATION_TICKS;
        stability = 0.0f;
        imperfect = false;
        chamberX = 0.0;
        chamberY = 0.0;
        chamberZ = 0.0;
        helmetY = 0.0;
        bloodExtractorLocked = false;
        bloodExtractorPurity = 0;
        acclimationTicks = 0;
        activeLeashes = Collections.emptyList();
        ACTIVE_MOB_MORPHS.clear();
        dev.biosplice.block.TransformationPodBlockEntity.clearActiveFluidPods();
    }

    public static List<LeashSyncPayload.LeashLink> activeLeashes() {
        return activeLeashes;
    }

    public static int acclimationTicks() {
        return acclimationTicks;
    }

    public static void updateBloodExtractor(BloodExtractorStatePayload payload) {
        bloodExtractorLocked = payload.locked();
        bloodExtractorPurity = payload.purity();
    }

    public static MorphPhase phase() { return phase; }
    public static String sourceMobId() { return sourceMobId; }
    public static String sourceName() { return sourceName; }
    public static String mobId() { return mobId; }
    public static String targetName() { return targetName; }
    public static Identifier resolveTargetSkinTexture() {
        if ("human".equals(mobPath())) {
            return ClientMobTextureCache.resolveHumanSkin(targetSkinUuid);
        }
        Identifier live = ClientMobTextureCache.resolveFilledMobSkin(mobId, targetBaby, targetVariant);
        return live != null ? live : dissolveTexture();
    }

    public static String targetSkinUuid() { return targetSkinUuid; }
    public static String targetVariant() { return targetVariant; }
    public static boolean targetBaby() { return targetBaby; }
    public static int purity() { return purity; }
    public static int elapsedTicks() { return elapsedTicks; }
    public static int totalTicks() { return totalTicks; }
    public static float stability() { return stability; }
    public static boolean imperfect() { return imperfect; }
    public static double chamberX() { return chamberX; }
    public static double chamberY() { return chamberY; }
    public static double chamberZ() { return chamberZ; }
    public static double helmetY() { return helmetY; }
    public static boolean isBloodExtractorLocked() { return bloodExtractorLocked; }
    public static int bloodExtractorPurity() { return bloodExtractorPurity; }

    public static boolean hasTargetPlayerSkin() {
        return !targetSkinUuid.isEmpty() && (phase == MorphPhase.MORPHED || phase == MorphPhase.STABILIZING || phase == MorphPhase.NEURAL_LOCK);
    }

    public static String mobPath() {
        Identifier parsed = Identifier.tryParse(mobId);
        return parsed == null ? "" : parsed.getPath();
    }

    public static boolean isQuadrupedMobId(String idStr, boolean baby, String variant) {
        if (idStr == null || idStr.isEmpty()) {
            return false;
        }
        Identifier parsed = Identifier.tryParse(idStr);
        String path = parsed == null ? "" : parsed.getPath();
        if ("human".equals(path)) {
            return false;
        }
        if (QUADRUPED_MOBS.contains(path)) {
            return true;
        }
        if (parsed == null || MobDnaProfile.byId(parsed).isPresent()) {
            return false;
        }
        MobArchetype arch = MobCompatRegistry.inferArchetype(ClientMobTextureCache.getPreviewEntity(parsed, baby, variant));
        return arch == MobArchetype.QUADRUPED || arch == MobArchetype.AQUATIC;
    }

    public static boolean isQuadrupedTarget() {
        return isQuadrupedMobId(mobId, targetBaby, targetVariant);
    }

    public static boolean isQuadrupedSource() {
        return isQuadrupedMobId(sourceMobId, false, activeShapeVariant);
    }

    public static boolean isWingedTarget() {
        String path = mobPath();
        if (WINGED_MOBS.contains(path)) {
            return true;
        }
        Identifier parsed = Identifier.tryParse(mobId);
        if (parsed == null || MobDnaProfile.byId(parsed).isPresent()) {
            return false;
        }
        MobArchetype arch = MobCompatRegistry.inferArchetype(ClientMobTextureCache.getPreviewEntity(parsed, targetBaby, targetVariant));
        return arch == MobArchetype.WINGED;
    }

    public static boolean isInsideChamber() {
        return phase == MorphPhase.LOCKING
                || phase == MorphPhase.INJECTING
                || phase == MorphPhase.PARTIAL_MORPH
                || phase == MorphPhase.NEURAL_LOCK
                || phase == MorphPhase.STABILIZING;
    }

    public static boolean isRestrained() {
        return phase == MorphPhase.LOCKING
                || phase == MorphPhase.INJECTING
                || phase == MorphPhase.PARTIAL_MORPH
                || phase == MorphPhase.NEURAL_LOCK;
    }

    public static boolean isTransforming() {
        return phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH || phase == MorphPhase.NEURAL_LOCK;
    }

    public static float stabilizeProgress() {
        if (phase != MorphPhase.STABILIZING) {
            return 0.0f;
        }
        int start = MorphPhase.neuralEnd(totalTicks);
        return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, totalTicks - start)));
    }

    public static float restraintProgress() {
        if (phase == MorphPhase.STABILIZING) {
            return Math.max(0.0f, 1.0f - stabilizeProgress() / 0.65f);
        }
        if (!isRestrained()) return 0.0f;
        float lockEnd = Math.max(30.0f, MorphPhase.lockingEnd(totalTicks) * 0.55f);
        return Math.max(0.0f, Math.min(1.0f, elapsedTicks / lockEnd));
    }

    public static float ankleRestraintProgress() {
        if (phase == MorphPhase.STABILIZING) {
            return Math.max(0.0f, 1.0f - stabilizeProgress() / 0.35f);
        }
        return restraintProgress();
    }

    public static float wristRestraintProgress() {
        if (phase == MorphPhase.STABILIZING) {
            return Math.max(0.0f, 1.0f - Math.max(0.0f, stabilizeProgress() - 0.30f) / 0.35f);
        }
        return restraintProgress();
    }

    public static float helmetProgress() {
        if (phase == MorphPhase.STABILIZING) {
            return Math.max(0.0f, 1.0f - Math.max(0.0f, stabilizeProgress() - 0.55f) / 0.45f);
        }
        if (!isRestrained()) return 0.0f;
        float start = Math.max(12.0f, MorphPhase.lockingEnd(totalTicks) * 0.20f);
        float span = Math.max(20.0f, MorphPhase.lockingEnd(totalTicks) * 0.45f);
        return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / span));
    }

    public static float dissolveProgress() {
        if (!isTransforming()) return 0.0f;
        int start = MorphPhase.lockingEnd(totalTicks);
        int end = MorphPhase.partialEnd(totalTicks);
        return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, end - start)));
    }

    public static float limbDissolveAlpha(float startFrac, float endFrac) {
        float d = dissolveProgress();
        if (d <= startFrac) return 0.0f;
        if (d >= endFrac) return 1.0f;
        return (d - startFrac) / Math.max(0.01f, endFrac - startFrac);
    }

    public static float anatomyGrowthProgress() {
        if (phase != MorphPhase.PARTIAL_MORPH && phase != MorphPhase.NEURAL_LOCK) {
            return 0.0f;
        }
        int start = MorphPhase.injectingEnd(totalTicks);
        int end = MorphPhase.partialEnd(totalTicks);
        return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, end - start)));
    }

    public static Identifier dissolveTexture() {
        if ("human".equals(mobPath()) || dev.biosplice.dna.DnaVialComponent.HUMAN_DNA_ID.toString().equals(mobId)) {
            return ClientMobTextureCache.resolveHumanSkin(targetSkinUuid);
        }
        Identifier filled = ClientMobTextureCache.resolveFilledMobSkin(mobId, targetBaby, targetVariant);
        if (filled != null) {
            return filled;
        }
        return ClientMobTextureCache.resolveMobTexture(mobId, targetBaby, targetVariant);
    }
}
