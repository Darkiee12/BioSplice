package dev.biosplice.morph;

import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.domain.containment.ContainmentLedger;
import dev.biosplice.domain.faithfulness.AllayTetherState;
import dev.biosplice.domain.faithfulness.ArmorStandLockRules;
import dev.biosplice.domain.faithfulness.DeathDropCooldownLedger;
import dev.biosplice.domain.faithfulness.IronGolemRepairRules;
import dev.biosplice.domain.faithfulness.JockeyMountingRegistry;
import dev.biosplice.domain.faithfulness.NameTagEasterEgg;
import dev.biosplice.domain.faithfulness.ShulkerMorphRules;
import dev.biosplice.domain.faithfulness.WardenBurrowState;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class MorphBehaviorGapsHandler {
    private static final Identifier IRON_GOLEM_ID = Identifier.withDefaultNamespace("iron_golem");
    private static final Identifier ALLAY_ID = Identifier.withDefaultNamespace("allay");
    private static final Identifier WARDEN_ID = Identifier.withDefaultNamespace("warden");
    private static final Identifier NAUTILUS_ID = Identifier.withDefaultNamespace("nautilus");
    private static final Identifier ZOMBIE_NAUTILUS_ID = Identifier.withDefaultNamespace("zombie_nautilus");
    private static final Identifier ARMOR_STAND_ID = Identifier.withDefaultNamespace("armor_stand");
    private static final Identifier SHULKER_ID = Identifier.withDefaultNamespace("shulker");
    private static final Identifier COPPER_GOLEM_ID = Identifier.withDefaultNamespace("copper_golem");
    private static final Identifier SHULKER_IMMOBILE_MODIFIER_ID = BioSpliceRegistries.id("shulker_immobile");

    private record ShulkerAnchor(ResourceKey<Level> dimension, BlockPos pos, ShulkerMorphRules.BlockFace attachFace) {}

    private static final long SHULKER_INVOLUNTARY_BACKOFF_TICKS = 10L;

    private static final ThreadLocal<BlockPos.MutableBlockPos> SCRATCH_POS = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private static final ContainmentLedger CONTAINMENT_LEDGER = new ContainmentLedger();
    private static final DeathDropCooldownLedger DEATH_DROP_LEDGER = new DeathDropCooldownLedger();
    private static final Map<UUID, AllayTetherState> ALLAY_TETHERS = new HashMap<>();
    private static final Map<UUID, WardenBurrowState> WARDEN_STATES = new HashMap<>();
    private static final Map<UUID, ShulkerAnchor> SHULKER_ANCHORS = new HashMap<>();
    private static final Map<UUID, Long> SHULKER_TELEPORT_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> SHULKER_INVOLUNTARY_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> SHULKER_BULLET_COOLDOWNS = new HashMap<>();

    private MorphBehaviorGapsHandler() {}

    public static ContainmentLedger containmentLedger() { return CONTAINMENT_LEDGER; }

    public static void onPlayerUnmorphed(ServerPlayer player) {
        UUID playerId = player.getUUID();
        DEATH_DROP_LEDGER.onMorphSessionEnded(playerId);
        ALLAY_TETHERS.remove(playerId);
        WARDEN_STATES.remove(playerId);
        clearShulkerImmobility(player);
        SHULKER_TELEPORT_COOLDOWNS.remove(playerId);
        SHULKER_INVOLUNTARY_COOLDOWNS.remove(playerId);
        SHULKER_BULLET_COOLDOWNS.remove(playerId);
    }

    private static void clearShulkerImmobility(ServerPlayer player) {
        clearShulkerAnchor(player);
        removeShulkerImmobilityModifiers(player);
    }

    private static void clearShulkerAnchor(ServerPlayer player) {
        if (SHULKER_ANCHORS.remove(player.getUUID()) instanceof ShulkerAnchor) {
            player.setNoGravity(false);
        }
    }

    private static void applyShulkerImmobilityModifiers(ServerPlayer player) {
        if (player.getAttribute(Attributes.MOVEMENT_SPEED) instanceof AttributeInstance speed
                && !speed.hasModifier(SHULKER_IMMOBILE_MODIFIER_ID)) {
            speed.addTransientModifier(new AttributeModifier(
                    SHULKER_IMMOBILE_MODIFIER_ID,
                    -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
        if (player.getAttribute(Attributes.JUMP_STRENGTH) instanceof AttributeInstance jump
                && !jump.hasModifier(SHULKER_IMMOBILE_MODIFIER_ID)) {
            jump.addTransientModifier(new AttributeModifier(
                    SHULKER_IMMOBILE_MODIFIER_ID,
                    -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
    }

    private static void removeShulkerImmobilityModifiers(ServerPlayer player) {
        if (player.getAttribute(Attributes.MOVEMENT_SPEED) instanceof AttributeInstance speed
                && speed.hasModifier(SHULKER_IMMOBILE_MODIFIER_ID)) {
            speed.removeModifier(SHULKER_IMMOBILE_MODIFIER_ID);
        }
        if (player.getAttribute(Attributes.JUMP_STRENGTH) instanceof AttributeInstance jump
                && jump.hasModifier(SHULKER_IMMOBILE_MODIFIER_ID)) {
            jump.removeModifier(SHULKER_IMMOBILE_MODIFIER_ID);
        }
    }

    public static void init() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            CONTAINMENT_LEDGER.clear();
            DEATH_DROP_LEDGER.clear();
            ALLAY_TETHERS.clear();
            WARDEN_STATES.clear();
            SHULKER_ANCHORS.clear();
            SHULKER_TELEPORT_COOLDOWNS.clear();
            SHULKER_INVOLUNTARY_COOLDOWNS.clear();
            SHULKER_BULLET_COOLDOWNS.clear();
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer actor)) {
                return InteractionResult.PASS;
            }
            if (!actor.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
            Optional<DnaVialComponent> actorDnaOpt = MorphManager.activeMorphDna(actor.getUUID());
            if (actorDnaOpt.isEmpty() || !SHULKER_ID.equals(actorDnaOpt.get().mobId())) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.PASS;
            long now = serverLevel.getGameTime();
            if (actor.isShiftKeyDown()) {
                return tryShulkerTeleport(actor, serverLevel, now, true) ? InteractionResult.SUCCESS : InteractionResult.PASS;
            }
            Optional<LivingEntity> found = findTargetedLivingEntity(actor, serverLevel);
            if (found.isPresent()) {
                return tryFireShulkerBullet(actor, serverLevel, found.get(), now) ? InteractionResult.SUCCESS : InteractionResult.PASS;
            }
            return InteractionResult.PASS;
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer actor)) return InteractionResult.PASS;
            ItemStack held = actor.getItemInHand(hand);

            Optional<DnaVialComponent> actorDnaOpt = MorphManager.activeMorphDna(actor.getUUID());
            if (actorDnaOpt.isPresent()
                    && SHULKER_ID.equals(actorDnaOpt.get().mobId())
                    && hand == InteractionHand.MAIN_HAND
                    && held.isEmpty()
                    && level instanceof ServerLevel serverLevel) {
                if (actor.isShiftKeyDown()) {
                    return tryShulkerTeleport(actor, serverLevel, serverLevel.getGameTime(), true)
                            ? InteractionResult.SUCCESS
                            : InteractionResult.PASS;
                }
                if (entity instanceof LivingEntity livingTarget && !livingTarget.equals(actor)) {
                    return tryFireShulkerBullet(actor, serverLevel, livingTarget, serverLevel.getGameTime())
                            ? InteractionResult.SUCCESS
                            : InteractionResult.PASS;
                }
                return InteractionResult.PASS;
            }

            if (!(entity instanceof ServerPlayer target)) return InteractionResult.PASS;
            Optional<DnaVialComponent> targetDnaOpt = MorphManager.activeMorphDna(target.getUUID());
            if (targetDnaOpt.isEmpty()) return InteractionResult.PASS;
            Identifier targetMobId = targetDnaOpt.get().mobId();

            if (COPPER_GOLEM_ID.equals(targetMobId)
                    && hand == InteractionHand.MAIN_HAND
                    && held.isEmpty()
                    && level instanceof ServerLevel serverLevel) {
                if (MorphManager.tryCycleCopperStatuePose(serverLevel, actor, target)) {
                    return InteractionResult.SUCCESS;
                }
            }

            if (WARDEN_ID.equals(targetMobId)
                    && hand == InteractionHand.MAIN_HAND
                    && level instanceof ServerLevel serverLevel
                    && WARDEN_STATES.get(target.getUUID()) instanceof WardenBurrowState burrowedState
                    && burrowedState.burrowed()) {
                if (recordWardenShriek(target, serverLevel)) {
                    return InteractionResult.SUCCESS;
                }
            }

            if (IRON_GOLEM_ID.equals(targetMobId) && held.is(Items.IRON_INGOT)) {
                IronGolemRepairRules.RepairOutcome outcome = IronGolemRepairRules.applyIronIngot(target.getHealth(), target.getMaxHealth());
                if (outcome instanceof IronGolemRepairRules.RepairOutcome.Healed healed) {
                    target.setHealth(healed.newHealth());
                    if (!actor.getAbilities().instabuild) held.shrink(1);
                    if (level instanceof ServerLevel serverLevel) {
                        serverLevel.playSound(null, target.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.PLAYERS, 1.0f, 1.0f);
                    }
                    return InteractionResult.SUCCESS;
                }
            }

            if (ALLAY_ID.equals(targetMobId) && !held.isEmpty()) {
                long now = level.getGameTime();
                if (ALLAY_TETHERS.get(target.getUUID()) instanceof AllayTetherState existing
                        && !existing.bondedPlayerId().equals(actor.getUUID())
                        && !existing.isExpired(now, 0.0)) {
                    return InteractionResult.PASS;
                }
                String itemKey = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
                AllayTetherState tether = AllayTetherState.bind(actor.getUUID(), itemKey, now);
                ALLAY_TETHERS.put(target.getUUID(), tether);
                target.sendOverlayMessage(Component.literal("Bonded to " + actor.getName().getString() + " — sneak to release").withStyle(ChatFormatting.AQUA));
                return InteractionResult.SUCCESS;
            }

            if (actorDnaOpt.isPresent() && held.isEmpty()) {
                String riderMobId = actorDnaOpt.get().mobId().toString();
                boolean riderIsBaby = MorphManager.isActiveMorphBaby(actor.getUUID());
                Optional<JockeyMountingRegistry.JockeyRule> jockeyRule = JockeyMountingRegistry.match(targetMobId.toString(), riderMobId, riderIsBaby, target.getPassengers().size());
                if (jockeyRule.isPresent()) {
                    return actor.startRiding(target) ? InteractionResult.SUCCESS : InteractionResult.PASS;
                }
            }

            return InteractionResult.PASS;
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!(source.getEntity() instanceof ServerPlayer attacker)) return true;
            Entity vehicle = attacker.getVehicle();
            if (!(vehicle instanceof ServerPlayer mountPlayer)) return true;
            Optional<DnaVialComponent> mountDna = MorphManager.activeMorphDna(mountPlayer.getUUID());
            if (mountDna.isEmpty()) return true;
            if (!JockeyMountingRegistry.blocksRearPassengerFriendlyFire(mountDna.get().mobId().toString())) return true;
            int seatIndex = mountPlayer.getPassengers().indexOf(attacker);
            if (seatIndex >= 1 && (entity.equals(mountPlayer) || mountPlayer.getPassengers().contains(entity))) return false;
            return true;
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (!(entity instanceof ServerPlayer morphedPlayer)) return;
            if (!morphedPlayer.isAlive() || morphedPlayer.isSpectator()) return;
            Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(morphedPlayer.getUUID());
            if (dnaOpt.isEmpty()) return;
            if (!(morphedPlayer.level() instanceof ServerLevel serverLevel)) return;
            Identifier mobId = dnaOpt.get().mobId();
            if (SHULKER_ID.equals(mobId)) {
                if (ShulkerMorphRules.shouldTeleportOnDamage(
                        damageTaken,
                        blocked,
                        morphedPlayer.getHealth(),
                        morphedPlayer.getMaxHealth(),
                        morphedPlayer.getRandom().nextFloat()
                )) {
                    tryShulkerTeleport(morphedPlayer, serverLevel, serverLevel.getGameTime(), false);
                }
            } else if (WARDEN_ID.equals(mobId)) {
                recordWardenShriek(morphedPlayer, serverLevel);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (!(entity instanceof ServerPlayer deadPlayer)) return;
            Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(deadPlayer.getUUID());
            Optional<UUID> sessionIdOpt = MorphManager.activeMorphSessionId(deadPlayer.getUUID());
            if (dnaOpt.isEmpty() || sessionIdOpt.isEmpty()) return;
            String mobId = dnaOpt.get().mobId().toString();
            boolean isBaby = MorphManager.isActiveMorphBaby(deadPlayer.getUUID());
            boolean selfInflicted = !(damageSource.getEntity() instanceof Entity killer) || deadPlayer.equals(killer);
            long worldClock = deadPlayer.level().getServer() instanceof MinecraftServer srv
                    ? srv.overworld().getGameTime()
                    : deadPlayer.level().getGameTime();
            DeathDropCooldownLedger.DropVerdict verdict = DEATH_DROP_LEDGER.evaluateAndConsume(
                    deadPlayer.getUUID(),
                    sessionIdOpt.get(),
                    mobId,
                    isBaby,
                    selfInflicted,
                    worldClock
            );
            if (verdict instanceof DeathDropCooldownLedger.DropVerdict.Allowed allowed && allowed.guaranteedNetherStar()) {
                if (deadPlayer.level() instanceof ServerLevel serverLevel) {
                    ItemEntity star = new ItemEntity(serverLevel, deadPlayer.getX(), deadPlayer.getY() + 0.5, deadPlayer.getZ(), new ItemStack(Items.NETHER_STAR));
                    serverLevel.addFreshEntity(star);
                }
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            UUID playerId = player.getUUID();
            CONTAINMENT_LEDGER.onPlayerDisconnect(playerId);
            ALLAY_TETHERS.remove(playerId);
            WARDEN_STATES.remove(playerId);
            clearShulkerImmobility(player);
            SHULKER_TELEPORT_COOLDOWNS.remove(playerId);
            SHULKER_INVOLUNTARY_COOLDOWNS.remove(playerId);
            SHULKER_BULLET_COOLDOWNS.remove(playerId);
        });

        ServerTickEvents.END_SERVER_TICK.register(MorphBehaviorGapsHandler::onServerTick);
    }

    public static boolean recordWardenShriek(ServerPlayer wardenPlayer, ServerLevel level) {
        UUID playerId = wardenPlayer.getUUID();
        WardenBurrowState current = WARDEN_STATES.get(playerId);
        if (!(current instanceof WardenBurrowState) || !current.burrowed()) {
            return false;
        }
        WardenBurrowState next = current.onSculkShriek(level.getGameTime());
        if (next.equals(current)) {
            return false;
        }
        WARDEN_STATES.put(playerId, next);
        if (!next.burrowed()) {
            level.playSound(null, wardenPlayer.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 1.0f, 1.0f);
            wardenPlayer.sendOverlayMessage(Component.literal("Warden awakened from burrow!").withStyle(ChatFormatting.DARK_AQUA));
        } else {
            level.playSound(null, wardenPlayer.blockPosition(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.PLAYERS, 0.8f, 1.0f);
            wardenPlayer.sendOverlayMessage(
                    Component.literal("Burrowed Warden shriek " + next.shriekCount() + "/" + WardenBurrowState.SHRIEKS_TO_AWAKEN)
                            .withStyle(ChatFormatting.DARK_AQUA)
            );
        }
        return true;
    }

    public static boolean canModifyArmorSlot(ServerPlayer target, ServerPlayer actor) {
        boolean isArmorStand = MorphManager.activeMorphDna(target.getUUID())
                .map(dna -> ARMOR_STAND_ID.equals(dna.mobId()))
                .orElse(false);
        return ArmorStandLockRules.canPlayerModify(isArmorStand, target.getUUID(), actor.getUUID());
    }

    public static boolean preventsUnderwaterDismount(Entity entity) {
        if (!(entity instanceof ServerPlayer mountPlayer)) return false;
        return MorphManager.activeMorphDna(mountPlayer.getUUID())
                .map(dna -> JockeyMountingRegistry.canRideUnderwaterWithoutDismount(dna.mobId().toString()))
                .orElse(false);
    }

    public static boolean pausesAirDrain(LivingEntity entity) {
        if (entity instanceof ServerPlayer selfPlayer && isNautilusMorph(selfPlayer.getUUID())) {
            return true;
        }
        if (entity.getVehicle() instanceof ServerPlayer mountPlayer && isNautilusMorph(mountPlayer.getUUID())) {
            return true;
        }
        return false;
    }

    private static boolean isNautilusMorph(UUID playerId) {
        Optional<DnaVialComponent> dna = MorphManager.activeMorphDna(playerId);
        if (dna.isEmpty()) return false;
        Identifier mobId = dna.get().mobId();
        return NAUTILUS_ID.equals(mobId) || ZOMBIE_NAUTILUS_ID.equals(mobId);
    }

    public static NameTagEasterEgg activeEasterEgg(UUID playerId) {
        Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(playerId);
        Optional<String> nameOpt = MorphManager.activeDisplayName(playerId);
        if (dnaOpt.isEmpty() || nameOpt.isEmpty()) return NameTagEasterEgg.NONE;
        return NameTagEasterEgg.resolve(dnaOpt.get().mobId().toString(), nameOpt.get());
    }

    private static void onServerTick(MinecraftServer server) {
        long tick = server.getTickCount();
        List<ServerPlayer> players = server.getPlayerList().getPlayers();

        for (ServerPlayer player : players) {
            UUID playerId = player.getUUID();
            Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(playerId);
            if (dnaOpt.isPresent() && SHULKER_ID.equals(dnaOpt.get().mobId())) {
                tickShulkerImmobility(player);
            } else {
                clearShulkerImmobility(player);
            }
        }

        if (tick % 20L != 0L) return;

        if (tick % 1200L == 0L) {
            DEATH_DROP_LEDGER.pruneExpired(server.overworld().getGameTime());
        }

        Iterator<Map.Entry<UUID, AllayTetherState>> iter = ALLAY_TETHERS.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<UUID, AllayTetherState> entry = iter.next();
            ServerPlayer allay = server.getPlayerList().getPlayer(entry.getKey());
            if (!(allay instanceof ServerPlayer) || allay.isShiftKeyDown()) { iter.remove(); continue; }
            ServerPlayer bonded = server.getPlayerList().getPlayer(entry.getValue().bondedPlayerId());
            if (!(bonded instanceof ServerPlayer) || allay.level() != bonded.level()) { iter.remove(); continue; }
            if (entry.getValue().isExpired(allay.level().getGameTime(), allay.distanceTo(bonded))) iter.remove();
        }

        for (ServerPlayer player : players) {
            UUID playerId = player.getUUID();
            Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(playerId);
            if (dnaOpt.isEmpty()) { WARDEN_STATES.remove(playerId); continue; }
            Identifier mobId = dnaOpt.get().mobId();
            if (WARDEN_ID.equals(mobId)) {
                WardenBurrowState prev = WARDEN_STATES.getOrDefault(playerId, WardenBurrowState.INITIAL);
                WardenBurrowState next = prev.tickCalm(20, MorphManager.hasCustomSubjectName(playerId));
                if (player.isShiftKeyDown() && next.burrowed()) next = WardenBurrowState.INITIAL;
                if (!next.equals(prev)) WARDEN_STATES.put(playerId, next);
            }
        }
    }

    private static void tickShulkerImmobility(ServerPlayer player) {
        if (!ShulkerMorphRules.isMovementLocked(true, player.isSpectator()) || !player.isAlive()) {
            clearShulkerImmobility(player);
            return;
        }
        applyShulkerImmobilityModifiers(player);
        if (player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        if (player.isPassenger()) {
            player.stopRiding();
        }
        if (!(player.level() instanceof ServerLevel serverLevel)) return;
        UUID playerId = player.getUUID();
        boolean tall = player.getBbHeight() > 1.0f;
        BlockPos.MutableBlockPos cursor = SCRATCH_POS.get();
        ShulkerAnchor anchor = SHULKER_ANCHORS.get(playerId);
        ShulkerAnchor current;
        if (anchor instanceof ShulkerAnchor existing && isAnchorValid(serverLevel, existing, tall, cursor)) {
            current = existing;
        } else {
            BlockPos pos = player.blockPosition();
            ShulkerMorphRules.AttachResult attach = ShulkerMorphRules.findAttachFace(
                    pos.getX(),
                    pos.getY(),
                    pos.getZ(),
                    (x, y, z) -> isSpaceEmpty(serverLevel, x, y, z, tall, cursor),
                    (x, y, z) -> isSolidSupport(serverLevel, x, y, z, cursor)
            );
            if (attach instanceof ShulkerMorphRules.AttachResult.Attached(ShulkerMorphRules.BlockFace face)) {
                current = new ShulkerAnchor(serverLevel.dimension(), pos.immutable(), face);
                SHULKER_ANCHORS.put(playerId, current);
            } else {
                if (!tryShulkerTeleport(player, serverLevel, serverLevel.getGameTime(), false)) {
                    clearShulkerAnchor(player);
                    Vec3 vel = player.getDeltaMovement();
                    player.setDeltaMovement(0.0, Math.min(0.0, vel.y), 0.0);
                }
                return;
            }
        }

        boolean wallOrCeiling = current.attachFace().isWallOrCeiling();
        player.setNoGravity(wallOrCeiling);
        Vec3 vel = player.getDeltaMovement();
        player.setDeltaMovement(0.0, wallOrCeiling ? 0.0 : Math.min(0.0, vel.y), 0.0);
        double anchorX = current.pos().getX() + 0.5;
        double anchorY = current.pos().getY();
        double anchorZ = current.pos().getZ() + 0.5;
        double dx = player.getX() - anchorX;
        double dy = player.getY() - anchorY;
        double dz = player.getZ() - anchorZ;
        if ((dx * dx + dz * dz) > 0.0025 || Math.abs(dy) > 0.05) {
            player.teleportTo(anchorX, anchorY, anchorZ);
        }
    }

    private static boolean tryShulkerTeleport(ServerPlayer player, ServerLevel level, long now, boolean voluntary) {
        if (!player.isAlive() || player.isSpectator()) return false;
        UUID playerId = player.getUUID();
        if (voluntary) {
            long lastTeleport = SHULKER_TELEPORT_COOLDOWNS.getOrDefault(playerId, -1L);
            if (!ShulkerMorphRules.canVoluntaryTeleport(lastTeleport, now)) return false;
        } else {
            long lastInvoluntary = SHULKER_INVOLUNTARY_COOLDOWNS.getOrDefault(playerId, -1L);
            if (lastInvoluntary >= 0L && now >= lastInvoluntary && (now - lastInvoluntary) < SHULKER_INVOLUNTARY_BACKOFF_TICKS) {
                return false;
            }
            SHULKER_INVOLUNTARY_COOLDOWNS.put(playerId, now);
        }
        BlockPos origin = player.blockPosition();
        boolean tall = player.getBbHeight() > 1.0f;
        BlockPos.MutableBlockPos cursor = SCRATCH_POS.get();
        ShulkerMorphRules.TeleportTarget result = ShulkerMorphRules.findRandomTeleport(
                origin.getX(),
                origin.getY(),
                origin.getZ(),
                bound -> player.getRandom().nextInt(bound),
                (x, y, z) -> isSpaceEmpty(level, x, y, z, tall, cursor),
                (x, y, z) -> isSolidSupport(level, x, y, z, cursor)
        );
        if (result instanceof ShulkerMorphRules.TeleportTarget.Found(int tx, int ty, int tz, ShulkerMorphRules.BlockFace attachFace)) {
            BlockPos dest = new BlockPos(tx, ty, tz);
            if (player.isPassenger()) player.stopRiding();
            player.setDeltaMovement(Vec3.ZERO);
            player.teleportTo(tx + 0.5, ty, tz + 0.5);
            player.setNoGravity(attachFace.isWallOrCeiling());
            SHULKER_ANCHORS.put(playerId, new ShulkerAnchor(level.dimension(), dest, attachFace));
            SHULKER_TELEPORT_COOLDOWNS.put(playerId, now);
            level.playSound(null, dest, SoundEvents.SHULKER_TELEPORT, SoundSource.PLAYERS, 1.0f, 1.0f);
            return true;
        }
        return false;
    }

    private static boolean tryFireShulkerBullet(ServerPlayer shooter, ServerLevel level, LivingEntity target, long now) {
        if (!shooter.isAlive() || shooter.isSpectator()) return false;
        if (!target.isAlive() || target.isSpectator() || target.isInvulnerable() || target.equals(shooter)) return false;
        if (target.level() != level) return false;
        if (shooter.distanceToSqr(target) > (ShulkerMorphRules.BULLET_MAX_RANGE * ShulkerMorphRules.BULLET_MAX_RANGE)) return false;
        if (target instanceof Player targetPlayer && (targetPlayer.isCreative() || targetPlayer.isSpectator())) return false;
        UUID shooterId = shooter.getUUID();
        long lastShot = SHULKER_BULLET_COOLDOWNS.getOrDefault(shooterId, -1L);
        if (!ShulkerMorphRules.canFireBullet(lastShot, now)) return false;
        ShulkerAnchor anchor = SHULKER_ANCHORS.get(shooterId);
        Direction.Axis axis = (anchor instanceof ShulkerAnchor current && current.dimension().equals(level.dimension()))
                ? toMcAxis(current.attachFace().axis())
                : Direction.Axis.Y;
        ShulkerBullet bullet = new ShulkerBullet(level, shooter, target, axis);
        level.addFreshEntity(bullet);
        level.playSound(null, shooter.blockPosition(), SoundEvents.SHULKER_SHOOT, SoundSource.PLAYERS, 2.0f, (shooter.getRandom().nextFloat() - shooter.getRandom().nextFloat()) * 0.2f + 1.0f);
        SHULKER_BULLET_COOLDOWNS.put(shooterId, now);
        return true;
    }

    private static Optional<LivingEntity> findTargetedLivingEntity(ServerPlayer shooter, ServerLevel level) {
        Vec3 eye = shooter.getEyePosition();
        Vec3 look = shooter.getLookAngle();
        AABB searchBox = shooter.getBoundingBox().expandTowards(look.scale(ShulkerMorphRules.BULLET_MAX_RANGE)).inflate(2.0);
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, searchBox)) {
            if (candidate.equals(shooter) || !candidate.isAlive() || candidate.isSpectator() || candidate.isInvulnerable()) continue;
            if (candidate instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            Vec3 toTarget = candidate.getEyePosition().subtract(eye);
            double dist = toTarget.length();
            if (dist > ShulkerMorphRules.BULLET_MAX_RANGE || dist < 0.001) continue;
            double dot = look.dot(toTarget.scale(1.0 / dist));
            if (dot < 0.85) continue;
            if (!shooter.hasLineOfSight(candidate)) continue;
            double score = dist * (1.5 - dot);
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return Optional.ofNullable(best);
    }

    private static boolean isAnchorValid(ServerLevel level, ShulkerAnchor anchor, boolean tall, BlockPos.MutableBlockPos cursor) {
        if (!anchor.dimension().equals(level.dimension())) return false;
        BlockPos pos = anchor.pos();
        ShulkerMorphRules.BlockFace face = anchor.attachFace();
        return isSpaceEmpty(level, pos.getX(), pos.getY(), pos.getZ(), tall, cursor)
                && isSolidSupport(level, pos.getX() + face.dx(), pos.getY() + face.dy(), pos.getZ() + face.dz(), cursor);
    }

    private static boolean isSpaceEmpty(ServerLevel level, int x, int y, int z, boolean tall, BlockPos.MutableBlockPos cursor) {
        if (!isSingleCellSafeEmpty(level, x, y, z, cursor)) return false;
        return !tall || isSingleCellSafeEmpty(level, x, y + 1, z, cursor);
    }

    private static boolean isSingleCellSafeEmpty(ServerLevel level, int x, int y, int z, BlockPos.MutableBlockPos cursor) {
        cursor.set(x, y, z);
        if (!level.isInWorldBounds(cursor) || !level.isLoaded(cursor)) return false;
        BlockState state = level.getBlockState(cursor);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, cursor).isEmpty();
    }

    private static boolean isSolidSupport(ServerLevel level, int x, int y, int z, BlockPos.MutableBlockPos cursor) {
        cursor.set(x, y, z);
        if (!level.isInWorldBounds(cursor) || !level.isLoaded(cursor)) return false;
        BlockState state = level.getBlockState(cursor);
        return !state.getCollisionShape(level, cursor).isEmpty() && state.isSolidRender();
    }

    private static Direction.Axis toMcAxis(ShulkerMorphRules.Axis axis) {
        return switch (axis) {
            case X -> Direction.Axis.X;
            case Y -> Direction.Axis.Y;
            case Z -> Direction.Axis.Z;
        };
    }
}
