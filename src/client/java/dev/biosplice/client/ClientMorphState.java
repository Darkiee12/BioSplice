package dev.biosplice.client;

import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.morph.AcclimationState;
import dev.biosplice.morph.AcousticPlan;
import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.MorphTopology;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.RigAnatomy;
import dev.biosplice.morph.StageCommentary;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TopologyMorphPolicy;
import dev.biosplice.morph.TransformProgressEngine;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.network.BloodExtractorStatePayload;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import dev.biosplice.type.SubjectName;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    private static final class PlayerMorphState {
        MorphPhase phase = MorphPhase.IDLE;
        String sourceMobId = "";
        String sourceName = "";
        String mobId = "";
        String targetName = "";
        String targetSkinUuid = "";
        String targetVariant = "";
        String activeShapeVariant = "";
        boolean targetBaby = false;
        int purity = 0;
        int elapsedTicks = 0;
        int totalTicks = MorphPhase.TOTAL_DURATION_TICKS;
        float stability = 0.0f;
        boolean imperfect = false;
        double chamberX = 0.0;
        double chamberY = 0.0;
        double chamberZ = 0.0;
        double helmetY = 0.0;
        TransformStage stage = TransformStage.IDLE;
        float scaleProgress = 0.0f;
        float limbsProgress = 0.0f;
        float torsoProgress = 0.0f;
        float bodyFeaturesProgress = 0.0f;
        float headProgress = 0.0f;
        float headFeaturesProgress = 0.0f;
        float overallProgress = 0.0f;
        SubjectName subjectName = SubjectName.DEFAULT;
        java.util.List<BlockPos> restraintArms = java.util.List.of();

        void reset() {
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
            stage = TransformStage.IDLE;
            scaleProgress = 0.0f;
            limbsProgress = 0.0f;
            torsoProgress = 0.0f;
            bodyFeaturesProgress = 0.0f;
            headProgress = 0.0f;
            headFeaturesProgress = 0.0f;
            overallProgress = 0.0f;
            subjectName = SubjectName.DEFAULT;
            restraintArms = java.util.List.of();
        }
    }

    private sealed interface RenderFocus permits RenderFocus.Local, RenderFocus.Override {
        enum Local implements RenderFocus { INSTANCE }
        record Override(int entityId, PlayerMorphState state) implements RenderFocus {}
    }

    private sealed interface SavedCamera permits SavedCamera.None, SavedCamera.Stored {
        enum None implements SavedCamera { INSTANCE }
        record Stored(CameraType type) implements SavedCamera {}
    }

    private sealed interface MorphStateLookup permits MorphStateLookup.Missing, MorphStateLookup.Found {
        enum Missing implements MorphStateLookup { INSTANCE }
        record Found(PlayerMorphState state) implements MorphStateLookup {}
    }

    private static final PlayerMorphState LOCAL_STATE = new PlayerMorphState();
    private static final Map<Integer, PlayerMorphState> REMOTE_PLAYER_STATES = new HashMap<>();
    private static RenderFocus renderFocus = RenderFocus.Local.INSTANCE;

    private static boolean bloodExtractorLocked = false;
    private static int bloodExtractorPurity = 0;
    private static double bloodExtractorAnchorX = 0.0;
    private static double bloodExtractorAnchorY = 0.0;
    private static double bloodExtractorAnchorZ = 0.0;
    private static float bloodExtractorBodyYaw = 0.0f;
    private static AcclimationState acclimationState = AcclimationState.INACTIVE;
    private static boolean acclimationBeatTriggered = false;
    private static int abortTicksRemaining = 0;
    private static int lastHeartbeatTick = -1;
    private static SavedCamera savedCamera = SavedCamera.None.INSTANCE;
    private static String lastVisionKey = "";
    private static List<LeashSyncPayload.LeashLink> activeLeashes = Collections.emptyList();
    private static final Map<BlockPos, MobMorphVisual> ACTIVE_MOB_MORPHS = new HashMap<>();

    private ClientMorphState() {}

    private static PlayerMorphState current() {
        return switch (renderFocus) {
            case RenderFocus.Local _ -> LOCAL_STATE;
            case RenderFocus.Override(_, PlayerMorphState s) -> s;
        };
    }

    public static int currentRenderEntityId() {
        return switch (renderFocus) {
            case RenderFocus.Override(int id, _) -> id;
            case RenderFocus.Local _ -> Minecraft.getInstance().player instanceof net.minecraft.client.player.LocalPlayer lp
                    ? lp.getId()
                    : -1;
        };
    }

    public static boolean pushRenderSubject(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && entityId == lp.getId()) {
            renderFocus = RenderFocus.Local.INSTANCE;
            return true;
        }
        if (REMOTE_PLAYER_STATES.get(entityId) instanceof PlayerMorphState remote) {
            renderFocus = new RenderFocus.Override(entityId, remote);
            return true;
        }
        return false;
    }

    public static void popRenderSubject() {
        renderFocus = RenderFocus.Local.INSTANCE;
    }

    public static boolean isLocalRenderSubject() {
        return renderFocus instanceof RenderFocus.Local
                || (renderFocus instanceof RenderFocus.Override(_, PlayerMorphState s) && s == LOCAL_STATE);
    }

    public static void update(MorphSyncPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc.player instanceof net.minecraft.client.player.LocalPlayer lp && payload.entityId() == lp.getId();
        PlayerMorphState target = isLocal
                ? LOCAL_STATE
                : REMOTE_PLAYER_STATES.computeIfAbsent(payload.entityId(), k -> new PlayerMorphState());

        MorphPhase prev = target.phase;
        target.phase = payload.phase();
        target.sourceMobId = payload.sourceMobId();
        target.sourceName = payload.sourceName();
        target.mobId = payload.mobId();
        target.targetName = payload.targetName();
        target.targetSkinUuid = payload.targetSkinUuid();
        if (target.targetSkinUuid.startsWith("https://") || target.targetSkinUuid.startsWith("http://")) {
            ClientDisguiseCache.getOrDownloadSkinTexture(target.targetSkinUuid);
        }
        target.targetVariant = payload.targetVariant();
        target.targetBaby = payload.targetBaby();
        target.purity = payload.purity().value();
        target.elapsedTicks = payload.elapsedTicks();
        target.totalTicks = Math.max(200, payload.totalTicks());
        target.stability = payload.stability().value();
        target.imperfect = payload.imperfect();
        target.chamberX = payload.chamberX();
        target.chamberY = payload.chamberY();
        target.chamberZ = payload.chamberZ();
        target.helmetY = payload.helmetY();
        target.stage = payload.stage();
        target.scaleProgress = payload.progresses().scale().value();
        target.limbsProgress = payload.progresses().limbs().value();
        target.torsoProgress = payload.progresses().torso().value();
        target.bodyFeaturesProgress = payload.progresses().bodyFeatures().value();
        target.headProgress = payload.progresses().head().value();
        target.headFeaturesProgress = payload.progresses().headFeatures().value();
        target.overallProgress = payload.progresses().overall().value();
        target.subjectName = payload.subjectName();
        target.restraintArms = payload.restraintArms();

        String path = mobPathFor(target.mobId);
        if (target.phase == MorphPhase.MORPHED || target.phase == MorphPhase.NEURAL_LOCK || target.phase == MorphPhase.STABILIZING) {
            if (!target.targetVariant.isEmpty()) {
                target.activeShapeVariant = target.targetVariant;
            } else if ("human".equals(path)) {
                target.activeShapeVariant = "";
            }
        } else if ((target.phase == MorphPhase.LOCKING || target.phase == MorphPhase.INJECTING || target.phase == MorphPhase.PARTIAL_MORPH)
                && target.activeShapeVariant.isEmpty()
                && "cobblemon:pokemon".equals(target.sourceMobId)
                && !target.sourceName.isEmpty()) {
            String low = target.sourceName.toLowerCase(java.util.Locale.ROOT).trim();
            if (low.startsWith("shiny ")) {
                target.activeShapeVariant = low.substring(6).replace(" ", "") + " shiny";
            } else {
                target.activeShapeVariant = low.replace(" ", "");
            }
        }

        if (isLocal) {
            if (target.phase == MorphPhase.MORPHED && prev != MorphPhase.MORPHED && !path.isEmpty() && !"human".equals(path)) {
                acclimationState = AcclimationState.start(path, target.targetName);
                acclimationBeatTriggered = false;
                lastHeartbeatTick = -1;
                if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp) DirectionalMorphSkinCache.release(lp.getUUID());
            } else if (target.phase == MorphPhase.IDLE || target.phase == MorphPhase.FAILED) {
                if (target.phase == MorphPhase.FAILED && prev.isTransforming()) {
                    abortTicksRemaining = dev.biosplice.morph.PodTransformationFxPlan.ABORT_DURATION_TICKS;
                }
                acclimationState = AcclimationState.INACTIVE;
                acclimationBeatTriggered = false;
                lastHeartbeatTick = -1;
                if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp) DirectionalMorphSkinCache.release(lp.getUUID());
            }
        } else if (target.phase == MorphPhase.IDLE || target.phase == MorphPhase.FAILED) {
            REMOTE_PLAYER_STATES.remove(payload.entityId());
            if (mc.level instanceof net.minecraft.client.multiplayer.ClientLevel lvl && lvl.getEntity(payload.entityId()) instanceof net.minecraft.world.entity.player.Player p) {
                DirectionalMorphSkinCache.release(p.getUUID());
            }
        } else if (target.phase == MorphPhase.MORPHED && prev != MorphPhase.MORPHED) {
            if (mc.level instanceof net.minecraft.client.multiplayer.ClientLevel lvl && lvl.getEntity(payload.entityId()) instanceof net.minecraft.world.entity.player.Player p) {
                DirectionalMorphSkinCache.release(p.getUUID());
            }
        }
    }

    public static void clientTick(Minecraft mc) {
        if (bloodExtractorLocked && mc.player instanceof net.minecraft.client.player.LocalPlayer lp) {
            lp.setPos(bloodExtractorAnchorX, bloodExtractorAnchorY, bloodExtractorAnchorZ);
            lp.setDeltaMovement(Vec3.ZERO);
            lp.yBodyRot = bloodExtractorBodyYaw;
            lp.yBodyRotO = bloodExtractorBodyYaw;
        }
        if (abortTicksRemaining > 0) {
            abortTicksRemaining--;
        }
        if (acclimationState.isActive()) {
            applyPostMorphAcclimationTick(mc, acclimationState);
            acclimationState = acclimationState.tick();
            if (!acclimationState.isActive()) {
                acclimationBeatTriggered = false;
            }
        }
        ensureClientShapeSynced(mc);
        if (mc.level instanceof net.minecraft.client.multiplayer.ClientLevel lvl) {
            for (net.minecraft.world.entity.player.Player p : lvl.players()) {
                if (p != mc.player) {
                    ensureClientShapeSynced(mc, p, 0.0f);
                }
            }
            if (!REMOTE_PLAYER_STATES.isEmpty()) {
                REMOTE_PLAYER_STATES.keySet().removeIf(id -> !(lvl.getEntity(id) instanceof Entity));
            }
            if (!ACTIVE_MOB_MORPHS.isEmpty()) {
                ACTIVE_MOB_MORPHS.values().removeIf(v -> !(lvl.getEntity(v.entityId()) instanceof Entity));
            }
        }
        if (isInsideChamberFor(LOCAL_STATE)) {
            if (savedCamera instanceof SavedCamera.None && dev.biosplice.config.BioSpliceConfig.get().autoThirdPersonInPod) {
                CameraType currentCam = mc.options.getCameraType();
                savedCamera = new SavedCamera.Stored(currentCam);
                if (currentCam.isFirstPerson()) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                }
            }
        } else if (savedCamera instanceof SavedCamera.Stored(CameraType previousCam)) {
            mc.options.setCameraType(previousCam);
            savedCamera = SavedCamera.None.INSTANCE;
        }
        syncMobEyesight(mc);
        tickLocalAcoustics(mc);
        ClientPodCommentaryTracker.tick(mc);
    }

    private static void applyPostMorphAcclimationTick(Minecraft mc, AcclimationState acc) {
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer) || isInsideChamberFor(LOCAL_STATE)) {
            return;
        }
        var cfg = dev.biosplice.config.BioSpliceConfig.get();
        boolean enabled = cfg.enableAcclimationEffect && cfg.preset != dev.biosplice.config.BioSpliceConfig.Preset.COMFORT;
        if (!enabled) {
            return;
        }
        float ramp = acc.movementRampMultiplier(true);
        if (ramp < 0.99f && mc.player.onGround()) {
            var vel = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(vel.x * ramp, vel.y, vel.z * ramp);
        }
        float impulse = acc.motorBeatImpulse(0.0f, true);
        if (impulse > 0.02f) {
            switch (acc.motorBeat()) {
                case SLIME_BOUNCE -> {
                    if (!acclimationBeatTriggered && impulse >= 0.65f && mc.player.onGround()) {
                        acclimationBeatTriggered = true;
                        var vel = mc.player.getDeltaMovement();
                        mc.player.setDeltaMovement(vel.x, Math.max(vel.y, 0.24), vel.z);
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SLIME_SQUISH_SMALL, 1.05f, 0.45f));
                    }
                }
                case WING_FLUTTER -> {
                    if (!acclimationBeatTriggered && impulse >= 0.55f) {
                        acclimationBeatTriggered = true;
                        var vel = mc.player.getDeltaMovement();
                        mc.player.setDeltaMovement(vel.x, Math.max(vel.y, 0.12), vel.z);
                        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PHANTOM_FLAP, 1.35f, 0.35f));
                    }
                }
                case TAIL_WAG, QUADRUPED_STRIDE -> {
                    float sway = (float) Math.sin(acc.elapsedTicks() * 0.75) * 0.9f * impulse;
                    mc.player.setYRot(mc.player.getYRot() + sway);
                }
                case NONE -> {
                }
            }
        }
    }

    private static void tickLocalAcoustics(Minecraft mc) {
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer) || !isInsideChamberFor(LOCAL_STATE)) {
            lastHeartbeatTick = -1;
            return;
        }
        int tick = LOCAL_STATE.elapsedTicks;
        if (tick == lastHeartbeatTick) {
            return;
        }
        Optional<AcousticPlan.SubjectCue> cueOpt = AcousticPlan.evaluateClientHeartbeat(
                LOCAL_STATE.phase,
                LOCAL_STATE.stage,
                LOCAL_STATE.scaleProgress,
                LOCAL_STATE.overallProgress,
                tick,
                BioSpliceConfig.get().enablePodAcoustics
        );
        if (cueOpt.isPresent()) {
            lastHeartbeatTick = tick;
            AcousticPlan.SubjectCue cue = cueOpt.get();
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, cue.pitch(), cue.volume()));
        }
    }

    public static dev.biosplice.morph.VisionRemapSequence.VisionPhase currentVisionRemap(Minecraft mc) {
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        BioSpliceConfig cfg = BioSpliceConfig.get();
        float headSpeed = (float) Math.max(0.05, Math.min(12.0, cfg.overallSpeedMultiplier * cfg.headStageSpeed));
        int headDurationTicks = Math.max(1, Math.round(dev.biosplice.morph.TransformProgressEngine.HEAD_BASE_TICKS / headSpeed));
        return dev.biosplice.morph.VisionRemapSequence.evaluate(
                LOCAL_STATE.phase,
                LOCAL_STATE.stage,
                LOCAL_STATE.headProgress,
                mobPath(),
                LOCAL_STATE.mobId,
                firstPerson,
                cfg.enableVisionTransitions,
                cfg.preset == BioSpliceConfig.Preset.COMFORT,
                headDurationTicks
        );
    }

    public static boolean shouldApplyTargetMobVision(Minecraft mc) {
        return currentVisionRemap(mc).shaderSource() == dev.biosplice.morph.VisionRemapSequence.VisionShaderSource.TARGET_MOB;
    }

    private static void syncMobEyesight(Minecraft mc) {

        boolean useTargetVision = shouldApplyTargetMobVision(mc);
        String key;
        if (useTargetVision && mc.player instanceof net.minecraft.client.player.LocalPlayer lp) {
            if (dev.tocraft.walkers.api.PlayerShape.getCurrentShape(lp) instanceof LivingEntity shape) {
                key = LOCAL_STATE.mobId + ":fp:shape:" + lp.getId() + ":" + System.identityHashCode(shape);
            } else if (!LOCAL_STATE.mobId.isBlank()) {
                key = LOCAL_STATE.mobId + ":fp:remap:" + mc.player.getId();
            } else {
                key = "none";
            }
        } else {
            key = "none";
        }
        if (!key.equals(lastVisionKey)) {
            lastVisionKey = key;
            mc.gameRenderer.checkEntityPostEffect(mc.getCameraEntity());
        }
    }

    public static void ensureClientShapeSynced(Minecraft mc) {
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer)) {
            return;
        }
        ensureClientShapeSynced(mc, mc.player, 0.0f);
    }

    public static void ensureClientShapeSynced(Minecraft mc, net.minecraft.world.entity.player.Player targetPlayer, float partialTicks) {
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
            return;
        }
        boolean isLocal = targetPlayer == mc.player;
        if (!(dev.tocraft.walkers.api.PlayerShape.getCurrentShape(targetPlayer) instanceof LivingEntity shape)) {
            if (isLocal && (LOCAL_STATE.phase == MorphPhase.IDLE || LOCAL_STATE.phase == MorphPhase.FAILED)) {
                LOCAL_STATE.activeShapeVariant = "";
            }
            return;
        }
        MobCompatRegistry.syncUniversalEntityState(shape, targetPlayer, partialTicks);
        PlayerMorphState st = isLocal ? LOCAL_STATE : REMOTE_PLAYER_STATES.get(targetPlayer.getId());
        String variantToSync = "";
        if (st instanceof PlayerMorphState) {
            boolean preSwapPhase = st.phase == MorphPhase.LOCKING
                    || st.phase == MorphPhase.INJECTING
                    || st.phase == MorphPhase.PARTIAL_MORPH;
            variantToSync = preSwapPhase
                    ? st.activeShapeVariant
                    : (!st.targetVariant.isEmpty() ? st.targetVariant : st.activeShapeVariant);
        }
        MobCompatRegistry.syncClientShape(mc.level, shape, new dev.biosplice.compat.MobCompatAdapter.SyncSource.FromPlayer(targetPlayer), variantToSync, new net.minecraft.nbt.CompoundTag(), partialTicks);
        if (st instanceof PlayerMorphState
                && st.phase != MorphPhase.IDLE
                && st.phase != MorphPhase.FAILED
                && st.subjectName instanceof SubjectName.Custom(String customName)
                && !customName.isBlank()) {
            net.minecraft.network.chat.Component desired = net.minecraft.network.chat.Component.literal(customName);
            if (!desired.equals(shape.getCustomName())) {
                shape.setCustomName(desired);
            }
        } else if (shape.hasCustomName()) {
            shape.setCustomName(null);
        }
    }

    public static void updateLeashes(LeashSyncPayload payload) {
        activeLeashes = payload.links();
    }

    public static void updateMobMorph(MobMorphSyncPayload payload) {
        BlockPos key = payload.podPos().immutable();
        MorphPhase parsed = payload.phase();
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
                payload.helmetY(),
                payload.restraintArms()
        ));
    }

    public record PlayerShapeMatch(net.minecraft.world.entity.player.Player player, LivingEntity shape) {}

    public static int findShapeOwnerPlayerId(LivingEntity entity, Minecraft mc) {
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
            return -1;
        }
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && isInsideChamberFor(LOCAL_STATE)) {
            if (dev.tocraft.walkers.api.PlayerShape.getCurrentShape(lp) == entity) {
                return lp.getId();
            }
        }
        if (!REMOTE_PLAYER_STATES.isEmpty()) {
            for (var entry : REMOTE_PLAYER_STATES.entrySet()) {
                if (!isInsideChamberFor(entry.getValue())) {
                    continue;
                }
                Entity raw = mc.level.getEntity(entry.getKey());
                if (raw instanceof net.minecraft.world.entity.player.Player p
                        && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(p) == entity) {
                    return p.getId();
                }
            }
        }
        return -1;
    }

    public static Optional<net.minecraft.world.entity.player.Player> findShapeOwnerPlayer(LivingEntity entity, Minecraft mc) {
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
            return Optional.empty();
        }
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(lp) == entity) {
            return Optional.of(lp);
        }
        for (net.minecraft.world.entity.player.Player p : mc.level.players()) {
            if (p != mc.player && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(p) == entity) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    public static boolean isAnyPlayerShape(LivingEntity entity, Minecraft mc) {
        return findShapeOwnerPlayer(entity, mc).isPresent();
    }

    public static java.util.List<Integer> chamberPlayerIds(Minecraft mc) {
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
            return ids;
        }
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && isInsideChamberFor(LOCAL_STATE)) {
            ids.add(lp.getId());
        }
        if (!REMOTE_PLAYER_STATES.isEmpty()) {
            for (var entry : REMOTE_PLAYER_STATES.entrySet()) {
                if (isInsideChamberFor(entry.getValue())) {
                    ids.add(entry.getKey());
                }
            }
        }
        return ids;
    }

    public sealed interface PlayerShapeLookup permits PlayerShapeLookup.Missing, PlayerShapeLookup.Found {
        enum Missing implements PlayerShapeLookup { INSTANCE }

        record Found(net.minecraft.world.entity.player.Player player, LivingEntity shape) implements PlayerShapeLookup {}
    }

    public sealed interface MobMorphLookup permits MobMorphLookup.Missing, MobMorphLookup.Found {
        enum Missing implements MobMorphLookup { INSTANCE }

        record Found(LivingEntity entity, MobMorphVisual visual) implements MobMorphLookup {}
    }

    public static PlayerShapeLookup matchAnyPlayerShapeForRenderState(LivingEntityRenderState state, Minecraft mc) {
        if (!(mc.level instanceof ClientLevel)) {
            return PlayerShapeLookup.Missing.INSTANCE;
        }
        if (state instanceof ChimeraRenderStateAccess access) {
            int ownerId = access.biosplice$getShapeOwnerId();
            if (ownerId >= 0) {
                if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && lp.getId() == ownerId) {
                    if ((isInsideChamberFor(LOCAL_STATE) || ClientEggState.isSubject(lp.getUUID()))
                            && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(lp) instanceof LivingEntity shape) {
                        return new PlayerShapeLookup.Found(lp, shape);
                    }
                } else if (mc.level.getEntity(ownerId) instanceof net.minecraft.world.entity.player.Player p
                        && ((REMOTE_PLAYER_STATES.get(ownerId) instanceof PlayerMorphState ownerState && isInsideChamberFor(ownerState))
                                || ClientEggState.isSubject(p.getUUID()))
                        && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(p) instanceof LivingEntity shape) {
                    return new PlayerShapeLookup.Found(p, shape);
                }
            }
        }
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp
                && (isInsideChamberFor(LOCAL_STATE) || ClientEggState.isSubject(lp.getUUID()))) {
            if (dev.tocraft.walkers.api.PlayerShape.getCurrentShape(lp) instanceof LivingEntity shape && matchesShapeState(state, lp, shape)) {
                return new PlayerShapeLookup.Found(lp, shape);
            }
        }
        if (mc.level instanceof ClientLevel) {
            for (var p : mc.level.players()) {
                if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && p.getId() == lp.getId()) {
                    continue;
                }
                boolean relevant = (REMOTE_PLAYER_STATES.get(p.getId()) instanceof PlayerMorphState st && isInsideChamberFor(st))
                        || ClientEggState.isSubject(p.getUUID());
                if (!relevant) {
                    continue;
                }
                if (dev.tocraft.walkers.api.PlayerShape.getCurrentShape(p) instanceof LivingEntity shape && matchesShapeState(state, p, shape)) {
                    return new PlayerShapeLookup.Found(p, shape);
                }
            }
        }
        return PlayerShapeLookup.Missing.INSTANCE;
    }

    private static boolean matchesShapeState(LivingEntityRenderState state, net.minecraft.world.entity.player.Player player, LivingEntity shape) {
        double dx = state.x - player.getX();
        double dy = state.y - player.getY();
        double dz = state.z - player.getZ();
        return dx * dx + dy * dy + dz * dz <= 0.64;
    }

    public static MobMorphLookup findMobMorphForRenderState(LivingEntityRenderState state, Minecraft mc) {
        if (ACTIVE_MOB_MORPHS.isEmpty() || !(mc.level instanceof ClientLevel)) {
            return MobMorphLookup.Missing.INSTANCE;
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
            return new MobMorphLookup.Found(living, visual);
        }
        return MobMorphLookup.Missing.INSTANCE;
    }

    public record MobMorphVisual(
            int entityId,
            BlockPos podPos,
            MorphPhase phase,
            String targetMobId,
            String targetVariant,
            boolean targetBaby,
            int elapsedTicks,
            int totalTicks,
            double helmetY,
            java.util.List<BlockPos> restraintArms
    ) {
        public boolean isRestrained() {
            return phase.isRestrained();
        }

        public float stabilizeProgress() {
            if (phase != MorphPhase.STABILIZING) {
                return 0.0f;
            }
            int start = MorphPhase.neuralEnd(totalTicks);
            return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, totalTicks - start)));
        }

        public RestraintRigKinematics.ArmRigState rigState() {
            TransformStage inferred = phase == MorphPhase.LOCKING ? TransformStage.LOCKING : TransformStage.IDLE;
            return RestraintRigKinematics.evaluatePodRig(phase, inferred, elapsedTicks, stabilizeProgress());
        }

        public float restraintProgress() {
            return rigState().boxExtend();
        }

        public float ankleRestraintProgress() {
            return rigState().boxExtend();
        }

        public float wristRestraintProgress() {
            return rigState().boxExtend();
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
            if (phase != MorphPhase.PARTIAL_MORPH) {
                return 0.0f;
            }
            return anatomyGrowthProgress();
        }

        public float anatomyGrowthProgress() {
            if (phase != MorphPhase.PARTIAL_MORPH && phase != MorphPhase.NEURAL_LOCK) {
                return 0.0f;
            }
            int start = MorphPhase.injectingEnd(totalTicks);
            int end = MorphPhase.partialEnd(totalTicks);
            return Math.max(0.0f, Math.min(1.0f, (elapsedTicks - start) / (float) Math.max(1, end - start)));
        }

        public float limbsProgress() {
            if (phase == MorphPhase.NEURAL_LOCK || phase == MorphPhase.STABILIZING || phase == MorphPhase.MORPHED) {
                return 1.0f;
            }
            if (phase != MorphPhase.PARTIAL_MORPH) {
                return 0.0f;
            }
            float g = anatomyGrowthProgress();
            return Math.max(0.0f, Math.min(1.0f, g / 0.38f));
        }

        public float torsoProgress() {
            if (phase == MorphPhase.NEURAL_LOCK || phase == MorphPhase.STABILIZING || phase == MorphPhase.MORPHED) {
                return 1.0f;
            }
            if (phase != MorphPhase.PARTIAL_MORPH) {
                return 0.0f;
            }
            float g = anatomyGrowthProgress();
            return Math.max(0.0f, Math.min(1.0f, (g - 0.36f) / 0.36f));
        }

        public float headProgress() {
            if (phase == MorphPhase.NEURAL_LOCK || phase == MorphPhase.STABILIZING || phase == MorphPhase.MORPHED) {
                return 1.0f;
            }
            if (phase != MorphPhase.PARTIAL_MORPH) {
                return 0.0f;
            }
            float g = anatomyGrowthProgress();
            return Math.max(0.0f, Math.min(1.0f, (g - 0.70f) / 0.30f));
        }

        public float spineTiltProgress() {
            if (phase == MorphPhase.NEURAL_LOCK || phase == MorphPhase.STABILIZING || phase == MorphPhase.MORPHED) {
                return 1.0f;
            }
            if (phase != MorphPhase.PARTIAL_MORPH) {
                return 0.0f;
            }
            return MorphProportionMath.spineTiltProgress(limbsProgress(), torsoProgress());
        }

        public ClientMobTextureCache.TextureLookup dissolveTexture() {
            ClientMobTextureCache.TextureLookup filled = ClientMobTextureCache.resolveFilledMobSkin(targetMobId, targetBaby, targetVariant);
            if (filled instanceof ClientMobTextureCache.TextureLookup.Resolved) {
                return filled;
            }
            return ClientMobTextureCache.resolveMobTexture(targetMobId, targetBaby, targetVariant);
        }
    }

    public static void reset(Minecraft mc) {
        if (savedCamera instanceof SavedCamera.Stored(CameraType previousCam)) {
            mc.options.setCameraType(previousCam);
        }
        savedCamera = SavedCamera.None.INSTANCE;
        renderFocus = RenderFocus.Local.INSTANCE;
        LOCAL_STATE.reset();
        REMOTE_PLAYER_STATES.clear();
        bloodExtractorLocked = false;
        bloodExtractorPurity = 0;
        bloodExtractorAnchorX = 0.0;
        bloodExtractorAnchorY = 0.0;
        bloodExtractorAnchorZ = 0.0;
        bloodExtractorBodyYaw = 0.0f;
        acclimationState = AcclimationState.INACTIVE;
        abortTicksRemaining = 0;
        lastHeartbeatTick = -1;
        activeLeashes = Collections.emptyList();
        ACTIVE_MOB_MORPHS.clear();
        ClientPodCommentaryTracker.reset();
        DirectionalMorphSkinCache.reset();
        BfsFeatureTextureCache.reset();
        ClientMobModelMorpher.reset();
        dev.biosplice.client.screen.PodControllerScreen.clearCachedNames();
        dev.biosplice.client.screen.GlobalBioLinkScreen.clearCachedState();
        dev.biosplice.block.TransformationPodBlockEntity.clearActiveFluidPods();
    }

    public static List<LeashSyncPayload.LeashLink> activeLeashes() {
        return activeLeashes;
    }

    public static int acclimationTicks() {
        return acclimationState.remainingTicks();
    }

    public static AcclimationState acclimationState() {
        return acclimationState;
    }

    public static int abortTicksRemaining() {
        return abortTicksRemaining;
    }

    public record CommentaryObservation(String sessionKey, StageCommentary.TransitionSnapshot snapshot) {}

    public static Optional<CommentaryObservation> resolveObservedCommentary(Minecraft mc) {
        if (!(mc.player instanceof net.minecraft.client.player.LocalPlayer)) {
            return Optional.empty();
        }
        if (isInsideChamberFor(LOCAL_STATE)) {
            String subject = resolveSubjectLabel(LOCAL_STATE, mc.player.getName().getString());
            return Optional.of(buildPlayerObservation("local:" + LOCAL_STATE.mobId + ":" + LOCAL_STATE.targetVariant, LOCAL_STATE, subject));
        }
        if (!ClientCctvController.isActive() || !(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel)) {
            return Optional.empty();
        }
        Vec3 camPos = ClientCctvController.currentLensPos();
        double bestDistSq = 24.0 * 24.0;
        Optional<CommentaryObservation> best = Optional.empty();

        for (var entry : REMOTE_PLAYER_STATES.entrySet()) {
            PlayerMorphState st = entry.getValue();
            if (!isInsideChamberFor(st)) {
                continue;
            }
            double distSq = camPos.distanceToSqr(st.chamberX, st.chamberY, st.chamberZ);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                String fallbackName = mc.level.getEntity(entry.getKey()) instanceof Entity ent ? ent.getName().getString() : "Subject";
                String subject = resolveSubjectLabel(st, fallbackName);
                best = Optional.of(buildPlayerObservation("remote:" + entry.getKey() + ":" + st.mobId + ":" + st.targetVariant, st, subject));
            }
        }

        for (MobMorphVisual mob : ACTIVE_MOB_MORPHS.values()) {
            if (!mob.isRestrained()) {
                continue;
            }
            double distSq = camPos.distanceToSqr(mob.podPos().getX() + 0.5, mob.podPos().getY() + 0.5, mob.podPos().getZ() + 0.5);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = Optional.of(buildMobObservation(mc, mob));
            }
        }
        return best;
    }

    private static String resolveSubjectLabel(PlayerMorphState st, String fallback) {
        if (st.subjectName instanceof SubjectName.Custom(String customName) && !customName.isBlank()) {
            return customName;
        }
        return !fallback.isBlank() ? fallback : "Subject";
    }

    private static CommentaryObservation buildPlayerObservation(String sessionKey, PlayerMorphState st, String subject) {
        String dstPath = mobPathFor(st.mobId);
        MorphProportionMath.TargetProportions dstProps = ClientMobModelMorpher.getProportions(st.mobId, st.targetBaby, st.targetVariant);
        MorphTopology topology = MorphTopology.classify(
                dstPath,
                dstProps,
                isQuadrupedMobId(st.mobId, st.targetBaby, st.targetVariant),
                MorphProportionMath.isLimblessSpecies(dstPath),
                MorphProportionMath.isFusedBodySpecies(dstPath)
        );
        float scaleRatio = 1.0f;
        if (!st.mobId.isEmpty()) {
            if (Identifier.tryParse(st.mobId) instanceof Identifier targetId) {
                scaleRatio = MobCompatRegistry.resolveTargetScale(targetId) * (st.targetBaby ? 0.58f : 1.0f);
                if (dstProps.valid() && !topology.isProceduralCube()) {
                    scaleRatio *= dstProps.visualHitboxRatio();
                }
            }
        }
        float stageProg = switch (st.stage) {
            case LOCKING -> Math.min(1.0f, st.elapsedTicks / TransformProgressEngine.LOCK_BASE_TICKS);
            case SCALE -> st.scaleProgress;
            case LIMBS -> st.limbsProgress;
            case TORSO -> st.torsoProgress;
            case BODY_FEATURES -> st.bodyFeaturesProgress;
            case HEAD -> st.headProgress;
            case HEAD_FEATURES -> st.headFeaturesProgress;
            case FINALIZE -> st.overallProgress;
            case IDLE -> 0.0f;
        };
        int estTicks = estimateStageTicks(st.stage, topology.isLimbless(), BioSpliceConfig.get());
        StageCommentary.SubjectProportions sourceProps = (st.sourceMobId.isEmpty() || "human".equals(mobPathFor(st.sourceMobId)))
                ? StageCommentary.SubjectProportions.HUMAN
                : StageCommentary.SubjectProportions.fromMeasured(ClientMobModelMorpher.getProportions(st.sourceMobId, false, st.activeShapeVariant));
        StageCommentary.SubjectProportions targetProps = (st.mobId.isEmpty() || "human".equals(dstPath))
                ? StageCommentary.SubjectProportions.HUMAN
                : StageCommentary.SubjectProportions.fromMeasured(dstProps);
        StageCommentary.FeatureProfile sourceFeatures = StageCommentary.FeatureProfile.from(sourceProps, false);
        StageCommentary.FeatureProfile targetFeatures = StageCommentary.FeatureProfile.from(targetProps, WINGED_MOBS.contains(dstPath));

        StageCommentary.TransitionSnapshot snap = new StageCommentary.TransitionSnapshot(
                st.stage,
                st.phase,
                stageProg,
                estTicks,
                subject,
                scaleRatio,
                topology,
                sourceProps,
                targetProps,
                sourceFeatures,
                targetFeatures
        );
        return new CommentaryObservation(sessionKey, snap);
    }

    private static CommentaryObservation buildMobObservation(Minecraft mc, MobMorphVisual mob) {
        String subject = mc.level instanceof net.minecraft.client.multiplayer.ClientLevel lvl && lvl.getEntity(mob.entityId()) instanceof Entity ent ? ent.getDisplayName().getString() : "Subject";
        String dstPath = mobPathFor(mob.targetMobId());
        MorphProportionMath.TargetProportions dstProps = ClientMobModelMorpher.getProportions(mob.targetMobId(), mob.targetBaby(), mob.targetVariant());
        MorphTopology topology = MorphTopology.classify(
                dstPath,
                dstProps,
                isQuadrupedMobId(mob.targetMobId(), mob.targetBaby(), mob.targetVariant()),
                MorphProportionMath.isLimblessSpecies(dstPath),
                MorphProportionMath.isFusedBodySpecies(dstPath)
        );
        TransformStage inferredStage;
        float stageProg;
        if (mob.phase() == MorphPhase.LOCKING) {
            inferredStage = TransformStage.LOCKING;
            stageProg = Math.min(1.0f, mob.elapsedTicks() / Math.max(1.0f, MorphPhase.lockingEnd(mob.totalTicks())));
        } else if (mob.phase() == MorphPhase.INJECTING) {
            inferredStage = TransformStage.SCALE;
            stageProg = Math.min(1.0f, Math.max(0.0f, (mob.elapsedTicks() - MorphPhase.lockingEnd(mob.totalTicks())) / Math.max(1.0f, MorphPhase.injectingEnd(mob.totalTicks()) - MorphPhase.lockingEnd(mob.totalTicks()))));
        } else if (mob.phase() == MorphPhase.PARTIAL_MORPH) {
            float g = mob.anatomyGrowthProgress();
            if (g < 0.36f) {
                inferredStage = TransformStage.LIMBS;
                stageProg = mob.limbsProgress();
            } else if (g < 0.70f) {
                inferredStage = TransformStage.TORSO;
                stageProg = mob.torsoProgress();
            } else {
                inferredStage = TransformStage.HEAD;
                stageProg = mob.headProgress();
            }
        } else {
            inferredStage = TransformStage.FINALIZE;
            stageProg = mob.stabilizeProgress();
        }
        int estTicks = estimateStageTicks(inferredStage, topology.isLimbless(), BioSpliceConfig.get());
        StageCommentary.SubjectProportions targetProps = StageCommentary.SubjectProportions.fromMeasured(dstProps);
        StageCommentary.FeatureProfile targetFeatures = StageCommentary.FeatureProfile.from(targetProps, WINGED_MOBS.contains(dstPath));

        StageCommentary.TransitionSnapshot snap = new StageCommentary.TransitionSnapshot(
                inferredStage,
                mob.phase(),
                stageProg,
                estTicks,
                subject,
                1.0f,
                topology,
                StageCommentary.SubjectProportions.UNMEASURED,
                targetProps,
                StageCommentary.FeatureProfile.NONE,
                targetFeatures
        );
        return new CommentaryObservation("mob:" + mob.podPos().asLong() + ":" + mob.targetMobId(), snap);
    }

    private static int estimateStageTicks(TransformStage stage, boolean limbless, BioSpliceConfig cfg) {
        double overall = Math.max(0.10, cfg.overallSpeedMultiplier);
        double paint = Math.max(0.25, cfg.paintSubPhaseSpeed);
        double resize = Math.max(0.25, cfg.resizeSubPhaseSpeed);
        double carve = Math.max(0.25, cfg.carveSubPhaseSpeed);
        return switch (stage) {
            case IDLE -> 0;
            case LOCKING -> (int) Math.round(TransformProgressEngine.LOCK_BASE_TICKS / (overall * Math.max(0.25, cfg.lockingStageSpeed)));
            case SCALE -> (int) Math.round(TransformProgressEngine.SCALE_BASE_TICKS / (overall * Math.max(0.25, cfg.scaleStageSpeed)));
            case LIMBS -> {
                double base = limbless ? TransformProgressEngine.LIMBS_LIMBLESS_BASE_TICKS : TransformProgressEngine.LIMBS_BASE_TICKS;
                double stageSpeed = overall * Math.max(0.25, cfg.limbsStageSpeed);
                yield (int) Math.round(base * (0.36 / paint + 0.32 / resize + 0.32 / carve) / stageSpeed);
            }
            case TORSO -> {
                double stageSpeed = overall * Math.max(0.25, cfg.torsoStageSpeed);
                yield (int) Math.round(TransformProgressEngine.TORSO_BASE_TICKS * (0.36 / paint + 0.36 / resize + 0.28 / carve) / stageSpeed);
            }
            case BODY_FEATURES -> (int) Math.round(TransformProgressEngine.BODY_FEATURES_BASE_TICKS / (overall * Math.max(0.25, cfg.bodyFeaturesStageSpeed)));
            case HEAD -> {
                double stageSpeed = overall * Math.max(0.25, cfg.headStageSpeed);
                yield (int) Math.round(TransformProgressEngine.HEAD_BASE_TICKS * (0.44 / paint + 0.30 / resize + 0.26 / carve) / stageSpeed);
            }
            case HEAD_FEATURES -> (int) Math.round(TransformProgressEngine.HEAD_FEATURES_BASE_TICKS / (overall * Math.max(0.25, cfg.headFeaturesStageSpeed)));
            case FINALIZE -> (int) Math.round(TransformProgressEngine.FINALIZE_BASE_TICKS / (overall * Math.max(0.25, cfg.finalizeStageSpeed)));
        };
    }

    public static void updateBloodExtractor(BloodExtractorStatePayload payload) {
        bloodExtractorLocked = payload.locked();
        bloodExtractorPurity = payload.purity();
        if (payload.locked()) {
            bloodExtractorAnchorX = payload.anchorX();
            bloodExtractorAnchorY = payload.anchorY();
            bloodExtractorAnchorZ = payload.anchorZ();
            bloodExtractorBodyYaw = payload.bodyYaw();
        }
    }

    public static MorphPhase phase() { return current().phase; }
    public static String sourceMobId() { return current().sourceMobId; }
    public static String sourceName() { return current().sourceName; }
    public static String mobId() { return current().mobId; }
    public static String targetName() { return current().targetName; }
    public static SubjectName subjectName() { return current().subjectName; }

    public static java.util.Optional<String> activeOverheadName() {
        return activeOverheadNameForState(current());
    }

    private static MorphStateLookup lookupPlayerState(int entityId, java.util.UUID playerUuid) {
        if (entityId <= -30000) {
            return MorphStateLookup.Missing.INSTANCE;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && lp.getId() == entityId) {
            return new MorphStateLookup.Found(LOCAL_STATE);
        }
        if (entityId >= 0 && REMOTE_PLAYER_STATES.get(entityId) instanceof PlayerMorphState remote) {
            return new MorphStateLookup.Found(remote);
        }
        if (mc.level instanceof net.minecraft.client.multiplayer.ClientLevel lvl
                && lvl.getPlayerByUUID(playerUuid) instanceof net.minecraft.world.entity.player.Player matched) {
            if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && matched.getId() == lp.getId()) {
                return new MorphStateLookup.Found(LOCAL_STATE);
            }
            if (REMOTE_PLAYER_STATES.get(matched.getId()) instanceof PlayerMorphState remote) {
                return new MorphStateLookup.Found(remote);
            }
        }
        return MorphStateLookup.Missing.INSTANCE;
    }

    public static java.util.Optional<String> activeOverheadNameForEntity(int entityId, java.util.UUID playerUuid) {
        return switch (lookupPlayerState(entityId, playerUuid)) {
            case MorphStateLookup.Missing _ -> java.util.Optional.empty();
            case MorphStateLookup.Found(PlayerMorphState st) -> activeOverheadNameForState(st);
        };
    }

    public static boolean hasCustomSubjectNameForEntity(int entityId, java.util.UUID playerUuid) {
        return lookupPlayerState(entityId, playerUuid) instanceof MorphStateLookup.Found(PlayerMorphState st)
                && st.phase != MorphPhase.IDLE
                && st.phase != MorphPhase.FAILED
                && st.subjectName.isCustom();
    }

    private static java.util.Optional<String> activeOverheadNameForState(PlayerMorphState st) {
        if (st.phase == MorphPhase.IDLE || st.phase == MorphPhase.FAILED) {
            return java.util.Optional.empty();
        }
        boolean ready = st.phase == MorphPhase.MORPHED
                || st.phase == MorphPhase.STABILIZING
                || st.phase == MorphPhase.NEURAL_LOCK
                || st.headProgress >= 0.5f;
        if (!ready) {
            return java.util.Optional.empty();
        }
        String resolved = st.subjectName.resolveDisplayName(st.targetName);
        if (resolved.isBlank()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(resolved);
    }

    public static ClientMobTextureCache.TextureLookup resolveTargetSkinTexture() {
        PlayerMorphState st = current();
        if ("human".equals(mobPathFor(st.mobId))) {
            return ClientMobTextureCache.resolveHumanSkin(st.targetSkinUuid);
        }
        ClientMobTextureCache.TextureLookup filled = ClientMobTextureCache.resolveFilledMobSkin(st.mobId, st.targetBaby, st.targetVariant);
        return filled instanceof ClientMobTextureCache.TextureLookup.Resolved ? filled : dissolveTexture();
    }

    public static String targetSkinUuid() { return current().targetSkinUuid; }
    public static String targetVariant() { return current().targetVariant; }
    public static boolean targetBaby() { return current().targetBaby; }
    public static int purity() { return current().purity; }
    public static int elapsedTicks() { return current().elapsedTicks; }
    public static int totalTicks() { return current().totalTicks; }
    public static float stability() { return current().stability; }
    public static boolean imperfect() { return current().imperfect; }
    public static double chamberX() { return current().chamberX; }
    public static double chamberY() { return current().chamberY; }
    public static double chamberZ() { return current().chamberZ; }
    public static double helmetY() { return current().helmetY; }
    public static java.util.List<BlockPos> restraintArms() { return current().restraintArms; }
    public static java.util.List<BlockPos> restraintArmsForEntity(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && lp.getId() == entityId) {
            return LOCAL_STATE.restraintArms;
        }
        if (REMOTE_PLAYER_STATES.get(entityId) instanceof PlayerMorphState remote && !remote.restraintArms.isEmpty()) {
            return remote.restraintArms;
        }
        for (MobMorphVisual visual : ACTIVE_MOB_MORPHS.values()) {
            if (visual.entityId() == entityId && !visual.restraintArms().isEmpty()) {
                return visual.restraintArms();
            }
        }
        return java.util.List.of();
    }
    public static TransformStage stage() { return current().stage; }
    public static float scaleProgress() { return current().scaleProgress; }
    public static float limbsProgress() { return current().limbsProgress; }
    public static float torsoProgress() { return current().torsoProgress; }
    public static float headProgress() { return current().headProgress; }
    public static float overallProgress() { return current().overallProgress; }
    public static boolean isBloodExtractorLocked() { return isLocalRenderSubject() && bloodExtractorLocked; }
    public static int bloodExtractorPurity() { return bloodExtractorPurity; }
    public static float bloodExtractorBodyYaw() { return bloodExtractorBodyYaw; }

    public static boolean hasTargetPlayerSkin() {
        PlayerMorphState st = current();
        return !st.targetSkinUuid.isEmpty() && (st.phase == MorphPhase.MORPHED || st.phase == MorphPhase.STABILIZING || st.phase == MorphPhase.NEURAL_LOCK);
    }

    private static String mobPathFor(String idStr) {
        return Identifier.tryParse(idStr) instanceof Identifier parsed ? parsed.getPath() : "";
    }

    public static String mobPath() {
        return mobPathFor(current().mobId);
    }

    public static boolean isQuadrupedMobId(String idStr, boolean baby, String variant) {
        if (idStr.isEmpty()) {
            return false;
        }
        Identifier parsed = Identifier.tryParse(idStr);
        String path = parsed instanceof Identifier id ? id.getPath() : "";
        if ("human".equals(path)) {
            return false;
        }
        if (QUADRUPED_MOBS.contains(path)) {
            return true;
        }
        if (!(parsed instanceof Identifier id) || MobDnaProfile.byId(id).isPresent()) {
            return false;
        }
        if (ClientMobTextureCache.getPreviewEntity(parsed, baby, variant) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity preview)) {
            MobArchetype arch = MobCompatRegistry.inferArchetype(preview);
            if (arch == MobArchetype.QUADRUPED || arch == MobArchetype.AQUATIC) {
                return true;
            }
        }
        return ClientMobModelMorpher.getProportions(idStr, baby, variant).quadrupedModel();
    }

    public static boolean isQuadrupedTarget() {
        PlayerMorphState st = current();
        return isQuadrupedMobId(st.mobId, st.targetBaby, st.targetVariant);
    }

    public static boolean hasHorizontalSpineTarget() {
        return isQuadrupedTarget() || targetMorphPolicy().topology().isHorizontal();
    }

    public static boolean isQuadrupedSource() {
        PlayerMorphState st = current();
        return isQuadrupedMobId(st.sourceMobId, false, st.activeShapeVariant);
    }

    public static boolean isWingedTarget() {
        PlayerMorphState st = current();
        String path = mobPathFor(st.mobId);
        if (WINGED_MOBS.contains(path)) {
            return true;
        }
        if (!(Identifier.tryParse(st.mobId) instanceof Identifier parsed) || MobDnaProfile.byId(parsed).isPresent()) {
            return false;
        }
        return ClientMobTextureCache.getPreviewEntity(parsed, st.targetBaby, st.targetVariant) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity preview)
                && MobCompatRegistry.inferArchetype(preview) == MobArchetype.WINGED;
    }

    private static boolean isInsideChamberFor(PlayerMorphState st) {
        return st.phase.isTransforming();
    }

    public static boolean isInsideChamber() {
        return isInsideChamberFor(current());
    }

    public static boolean isRestrained() {
        return current().phase.isRestrained();
    }

    public static boolean isTransforming() {
        return current().phase.isActivelyMorphing();
    }

    public static float stabilizeProgress() {
        PlayerMorphState st = current();
        if (st.phase != MorphPhase.STABILIZING) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, (st.overallProgress - 0.945f) / 0.055f));
    }

    public static RestraintRigKinematics.ArmRigState rigState() {
        PlayerMorphState st = current();
        return RestraintRigKinematics.evaluatePodRig(st.phase, st.stage, st.elapsedTicks, stabilizeProgress());
    }

    public static boolean shouldStripClothes() {
        return rigState().stripClothes();
    }

    public static float restraintProgress() {
        return rigState().boxExtend();
    }

    public static float ankleRestraintProgress() {
        return rigState().boxExtend();
    }

    public static float wristRestraintProgress() {
        return rigState().boxExtend();
    }

    public static float helmetProgress() {
        PlayerMorphState st = current();
        if (st.phase == MorphPhase.STABILIZING) {
            return Math.max(0.0f, 1.0f - Math.max(0.0f, stabilizeProgress() - 0.55f) / 0.45f);
        }
        if (!isRestrained()) return 0.0f;
        if (st.stage != TransformStage.LOCKING) {
            return 1.0f;
        }
        float start = TransformProgressEngine.LOCK_BASE_TICKS * 0.20f;
        float span = TransformProgressEngine.LOCK_BASE_TICKS * 0.45f;
        return Math.max(0.0f, Math.min(1.0f, (st.elapsedTicks - start) / span));
    }

    public static float dissolveProgress() {
        PlayerMorphState st = current();
        if (!isTransforming()) return 0.0f;
        return Math.max(0.0f, Math.min(1.0f, (st.limbsProgress + st.torsoProgress + st.headProgress) / 3.0f));
    }

    public static float limbDissolveAlpha(float startFrac, float endFrac) {
        float d = dissolveProgress();
        if (d <= startFrac) return 0.0f;
        if (d >= endFrac) return 1.0f;
        return (d - startFrac) / Math.max(0.01f, endFrac - startFrac);
    }

    public static float anatomyGrowthProgress() {
        PlayerMorphState st = current();
        if (st.phase != MorphPhase.PARTIAL_MORPH && st.phase != MorphPhase.NEURAL_LOCK) {
            return 0.0f;
        }
        if (st.phase == MorphPhase.NEURAL_LOCK || st.stage == TransformStage.FINALIZE) {
            return 1.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, (st.limbsProgress + st.torsoProgress + st.headProgress) / 3.0f));
    }

    public static float spineTiltProgress() {
        PlayerMorphState st = current();
        if (st.phase == MorphPhase.NEURAL_LOCK || st.stage == TransformStage.FINALIZE) {
            return 1.0f;
        }
        if (st.phase != MorphPhase.PARTIAL_MORPH) {
            return 0.0f;
        }
        return MorphProportionMath.spineTiltProgress(st.limbsProgress, st.torsoProgress);
    }

    public static float babyScaleProgress() {
        return scaleStageProgress();
    }

    public static float scaleStageProgress() {
        PlayerMorphState st = current();
        if (!isTransforming()) {
            return 0.0f;
        }
        if (st.stage == TransformStage.SCALE) {
            return MorphProportionMath.babyScaleProgress(st.scaleProgress, false);
        }
        if (st.stage == TransformStage.LIMBS
                || st.stage == TransformStage.TORSO
                || st.stage == TransformStage.BODY_FEATURES
                || st.stage == TransformStage.HEAD
                || st.stage == TransformStage.HEAD_FEATURES
                || st.stage == TransformStage.FINALIZE
                || st.phase == MorphPhase.NEURAL_LOCK) {
            return 1.0f;
        }
        return 0.0f;
    }

    public static float visualHitboxFitScale() {
        if (!isTransforming() || "human".equals(mobPath()) || targetTopology().isProceduralCube()) {
            return 1.0f;
        }
        MorphProportionMath.TargetProportions props = ClientMobModelMorpher.getProportions(mobId(), targetBaby(), targetVariant());
        if (!props.valid()) {
            return 1.0f;
        }
        return MorphProportionMath.lerpVisualFitScale(props.visualHitboxRatio(), scaleStageProgress());
    }

    public static StageProgresses stageProgresses() {
        return stageProgressesOf(current());
    }

    public static StageProgresses stageProgressesFor(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof net.minecraft.client.player.LocalPlayer lp && lp.getId() == entityId) {
            return stageProgressesOf(LOCAL_STATE);
        }
        if (REMOTE_PLAYER_STATES.get(entityId) instanceof PlayerMorphState remote) {
            return stageProgressesOf(remote);
        }
        return StageProgresses.ofClamped(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static StageProgresses stageProgressesOf(PlayerMorphState st) {
        return StageProgresses.ofClamped(
                st.scaleProgress,
                st.limbsProgress,
                st.torsoProgress,
                st.bodyFeaturesProgress,
                st.headProgress,
                st.headFeaturesProgress,
                st.overallProgress
        );
    }

    public static MorphTopology targetTopology() {
        if (!isInsideChamber()) {
            return MorphTopology.STANDARD_BIPED;
        }
        String path = mobPath();
        MorphProportionMath.TargetProportions props = ClientMobModelMorpher.getProportions(mobId(), targetBaby(), targetVariant());
        return MorphTopology.classify(
                path,
                props,
                isQuadrupedTarget(),
                MorphProportionMath.isLimblessSpecies(path),
                MorphProportionMath.isFusedBodySpecies(path)
        );
    }

    public static TopologyMorphPolicy targetMorphPolicy() {
        return TopologyMorphPolicy.derive(targetTopology());
    }

    public static RigAnatomy targetAnatomy() {
        if (!isInsideChamber()) {
            return RigAnatomy.STANDARD_BIPED;
        }
        return targetTopology().toRigAnatomy(WINGED_MOBS.contains(mobPath()));
    }

    public static BodySwapPlan bodySwapPlan() {
        if (!isInsideChamber()) {
            return BodySwapPlan.INTACT;
        }
        MorphProportionMath.TargetProportions props = ClientMobModelMorpher.getProportions(mobId(), targetBaby(), targetVariant());
        MorphTopology topology = targetTopology();
        return BodySwapPlan.evaluate(props, topology.toRigAnatomy(WINGED_MOBS.contains(mobPath())), stageProgresses(), topology.isFusedHead());
    }

    public static BodySwapPlan mobBodySwapPlan(MobMorphVisual vis) {
        String id = vis.targetMobId();
        String path = mobPathFor(id);
        if (id.isEmpty() || "human".equals(path) || dev.biosplice.dna.DnaVialComponent.HUMAN_DNA_ID.toString().equals(id)) {
            return BodySwapPlan.INTACT;
        }
        MorphProportionMath.TargetProportions props = ClientMobModelMorpher.getProportions(id, vis.targetBaby(), vis.targetVariant());
        if (!props.valid()) {
            return BodySwapPlan.INTACT;
        }
        MorphTopology topology = MorphTopology.classify(
                path,
                props,
                isQuadrupedMobId(id, vis.targetBaby(), vis.targetVariant()),
                MorphProportionMath.isLimblessSpecies(path),
                MorphProportionMath.isFusedBodySpecies(path)
        );
        float limbsP = vis.limbsProgress();
        float torsoP = vis.torsoProgress();
        float headP = vis.headProgress();
        float overallP = vis.totalTicks() > 0 ? Math.max(0.0f, Math.min(1.0f, vis.elapsedTicks() / (float) vis.totalTicks())) : 0.0f;
        StageProgresses progresses = StageProgresses.ofClamped(
                Math.min(1.0f, limbsP),
                limbsP,
                torsoP,
                torsoP,
                headP,
                headP,
                overallP
        );
        return BodySwapPlan.evaluate(props, topology.toRigAnatomy(WINGED_MOBS.contains(path)), progresses, topology.isFusedHead());
    }

    public static boolean isLimblessTarget() {
        return targetAnatomy().isLimbless();
    }

    public static boolean isArmlessTarget() {
        return targetAnatomy().isArmless();
    }

    public static boolean isLeglessTarget() {
        return targetAnatomy().isLegless();
    }

    public static ClientMobTextureCache.TextureLookup dissolveTexture() {
        return dissolveTexture(ClientMobTextureCache.HumanSkinFallback.LocalPlayer.INSTANCE);
    }

    public static ClientMobTextureCache.TextureLookup dissolveTexture(Entity subjectEntity) {
        return dissolveTexture(new ClientMobTextureCache.HumanSkinFallback.SubjectEntity(subjectEntity));
    }

    private static ClientMobTextureCache.TextureLookup dissolveTexture(ClientMobTextureCache.HumanSkinFallback fallback) {
        PlayerMorphState st = current();
        if ("human".equals(mobPathFor(st.mobId)) || dev.biosplice.dna.DnaVialComponent.HUMAN_DNA_ID.toString().equals(st.mobId)) {
            return ClientMobTextureCache.resolveHumanSkin(st.targetSkinUuid, fallback);
        }
        ClientMobTextureCache.TextureLookup filled = ClientMobTextureCache.resolveFilledMobSkin(st.mobId, st.targetBaby, st.targetVariant);
        if (filled instanceof ClientMobTextureCache.TextureLookup.Resolved) {
            return filled;
        }
        return ClientMobTextureCache.resolveMobTexture(st.mobId, st.targetBaby, st.targetVariant);
    }
}
