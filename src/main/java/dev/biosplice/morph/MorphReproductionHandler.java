package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.type.SubjectName;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MorphReproductionHandler {
    private static final int IN_LOVE_DURATION_TICKS = 600;
    private static final int ANIMAL_BREED_COOLDOWN_TICKS = 6000;
    private static final int ALLAY_DUPLICATION_COOLDOWN_TICKS = 3000;
    private static final int JUKEBOX_SEARCH_RADIUS = 9;
    private static final double MATE_SEARCH_RADIUS = 3.5;
    private static final double DENSITY_CHECK_RADIUS = 16.0;
    private static final int MAX_NEARBY_SAME_SPECIES = 24;

    public sealed interface ReproductionCapability permits
            ReproductionCapability.None,
            ReproductionCapability.AnimalBreeder,
            ReproductionCapability.AllayDuplicator {
        enum None implements ReproductionCapability { INSTANCE }
        record AnimalBreeder(Animal shadowAnimal) implements ReproductionCapability {}
        record AllayDuplicator(Allay shadowAllay) implements ReproductionCapability {}
    }

    private sealed interface FeederRef permits FeederRef.None, FeederRef.PlayerRef {
        enum None implements FeederRef { INSTANCE }
        record PlayerRef(UUID playerUuid) implements FeederRef {}
    }

    private sealed interface BreedingState permits
            BreedingState.Ready,
            BreedingState.InLove,
            BreedingState.Cooldown {
        enum Ready implements BreedingState { INSTANCE }
        record InLove(long expiresAtTick, FeederRef feeder) implements BreedingState {}
        record Cooldown(long readyAtTick) implements BreedingState {}
    }

    private static final Map<UUID, BreedingState> STATES = new ConcurrentHashMap<>();

    private MorphReproductionHandler() {}

    public static void init() {
        UseEntityCallback.EVENT.register(MorphReproductionHandler::onUseEntity);
        UseItemCallback.EVENT.register(MorphReproductionHandler::onUseItem);
        ServerTickEvents.END_SERVER_TICK.register(MorphReproductionHandler::onServerTick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() instanceof ServerPlayer player) {
                STATES.remove(player.getUUID());
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
    }

    public static void onPlayerUnmorphed(ServerPlayer player) {
        STATES.remove(player.getUUID());
    }

    public static ReproductionCapability resolveCapability(Player player) {
        if (!(PlayerShape.getCurrentShape(player) instanceof LivingEntity shape)) {
            return ReproductionCapability.None.INSTANCE;
        }
        if (shape instanceof Animal animal) {
            return new ReproductionCapability.AnimalBreeder(animal);
        }
        if (shape instanceof Allay allay) {
            return new ReproductionCapability.AllayDuplicator(allay);
        }
        return ReproductionCapability.None.INSTANCE;
    }

    private static InteractionResult onUseEntity(
            Player actor,
            Level level,
            InteractionHand hand,
            net.minecraft.world.entity.Entity target,
            net.minecraft.world.phys.EntityHitResult hitResult
    ) {
        if (actor.isSpectator() || level.isClientSide() || !(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }
        ItemStack stack = actor.getItemInHand(hand);
        if (stack.isEmpty()) {
            return InteractionResult.PASS;
        }

        if (target instanceof ServerPlayer targetPlayer && targetPlayer != actor) {
            InteractionResult nameTagResult = tryApplyNameTag(actor, targetPlayer, stack, serverLevel);
            if (nameTagResult != InteractionResult.PASS) {
                return nameTagResult;
            }
            return tryFeedMorphedPlayer(actor, targetPlayer, stack, serverLevel);
        }

        if (actor instanceof ServerPlayer morphedActor && target instanceof Animal partnerAnimal) {
            return tryPairWithVanillaAnimal(morphedActor, partnerAnimal, stack, serverLevel);
        }

        return InteractionResult.PASS;
    }

    private static InteractionResult onUseItem(Player actor, Level level, InteractionHand hand) {
        if (actor.isSpectator() || level.isClientSide() || !(level instanceof ServerLevel serverLevel) || !(actor instanceof ServerPlayer player)) {
            return InteractionResult.PASS;
        }
        ItemStack stack = actor.getItemInHand(hand);
        if (!stack.is(Items.AMETHYST_SHARD)) {
            return InteractionResult.PASS;
        }
        if (resolveCapability(player) instanceof ReproductionCapability.AllayDuplicator(Allay shadowAllay)) {
            return tryDuplicateAllay(actor, player, shadowAllay, stack, serverLevel);
        }
        return InteractionResult.PASS;
    }

    private static InteractionResult tryApplyNameTag(
            Player actor,
            ServerPlayer target,
            ItemStack stack,
            ServerLevel level
    ) {
        if (!stack.is(Items.NAME_TAG) || !(stack.get(DataComponents.CUSTOM_NAME) instanceof Component customName)) {
            return InteractionResult.PASS;
        }
        String rawText = customName.getString();
        if (rawText.isBlank()) {
            return InteractionResult.PASS;
        }
        SubjectName sanitized = SubjectName.sanitize(rawText);
        if (!(sanitized instanceof SubjectName.Custom)) {
            return InteractionResult.PASS;
        }
        if (!MorphManager.applySubjectName(target, sanitized)) {
            return InteractionResult.PASS;
        }
        if (!actor.hasInfiniteMaterials()) {
            stack.shrink(1);
        }
        WorldAudio.play(level,
                target.blockPosition(),
                SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS,
                0.6f,
                1.25f
        );
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult tryFeedMorphedPlayer(
            Player actor,
            ServerPlayer target,
            ItemStack stack,
            ServerLevel level
    ) {
        long now = level.getGameTime();
        BreedingState current = currentState(target.getUUID(), now);
        return switch (resolveCapability(target)) {
            case ReproductionCapability.None _ -> InteractionResult.PASS;
            case ReproductionCapability.AnimalBreeder(Animal shadowAnimal) -> {
                if (shadowAnimal.isBaby() || !shadowAnimal.isFood(stack) || !(current instanceof BreedingState.Ready)) {
                    yield InteractionResult.PASS;
                }
                if (!actor.hasInfiniteMaterials()) {
                    stack.shrink(1);
                }
                STATES.put(target.getUUID(), new BreedingState.InLove(now + IN_LOVE_DURATION_TICKS, new FeederRef.PlayerRef(actor.getUUID())));
                spawnHearts(level, target, 7);
                yield InteractionResult.SUCCESS;
            }
            case ReproductionCapability.AllayDuplicator(Allay shadowAllay) -> tryDuplicateAllay(actor, target, shadowAllay, stack, level);
        };
    }

    private static InteractionResult tryPairWithVanillaAnimal(
            ServerPlayer morphedActor,
            Animal partner,
            ItemStack stack,
            ServerLevel level
    ) {
        if (!(resolveCapability(morphedActor) instanceof ReproductionCapability.AnimalBreeder(Animal shadowAnimal))) {
            return InteractionResult.PASS;
        }
        if (shadowAnimal.getType() != partner.getType()
                || shadowAnimal.isBaby()
                || partner.isBaby()
                || partner.getAge() != 0
                || !partner.isFood(stack)) {
            return InteractionResult.PASS;
        }
        long now = level.getGameTime();
        BreedingState current = currentState(morphedActor.getUUID(), now);
        if (!(current instanceof BreedingState.Ready) || !partner.canFallInLove()) {
            return InteractionResult.PASS;
        }
        if (!morphedActor.hasInfiniteMaterials()) {
            stack.shrink(1);
        }
        partner.setInLove(morphedActor);
        STATES.put(morphedActor.getUUID(), new BreedingState.InLove(now + IN_LOVE_DURATION_TICKS, new FeederRef.PlayerRef(morphedActor.getUUID())));
        spawnHearts(level, morphedActor, 7);
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult tryDuplicateAllay(
            Player actor,
            ServerPlayer target,
            Allay shadowAllay,
            ItemStack stack,
            ServerLevel level
    ) {
        if (!stack.is(Items.AMETHYST_SHARD)) {
            return InteractionResult.PASS;
        }
        long now = level.getGameTime();
        if (!(currentState(target.getUUID(), now) instanceof BreedingState.Ready)) {
            return InteractionResult.PASS;
        }
        if (!hasNearbyPlayingJukebox(level, target.blockPosition())) {
            return InteractionResult.PASS;
        }
        EntityType<?> allayType = shadowAllay.getType();
        if (exceedsDensityCap(level, target, allayType)) {
            return InteractionResult.PASS;
        }
        if (!(allayType.create(level, EntitySpawnReason.BREEDING) instanceof Allay spawned)) {
            return InteractionResult.PASS;
        }
        spawned.snapTo(target.getX(), target.getY() + 0.1, target.getZ(), target.getYRot(), target.getXRot());
        spawned.setPersistenceRequired();
        level.addFreshEntity(spawned);
        if (!actor.hasInfiniteMaterials()) {
            stack.shrink(1);
        }
        STATES.put(target.getUUID(), new BreedingState.Cooldown(now + ALLAY_DUPLICATION_COOLDOWN_TICKS));
        WorldAudio.play(level,
                target.blockPosition(),
                SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.NEUTRAL,
                2.0f,
                1.0f
        );
        spawnHearts(level, target, 10);
        return InteractionResult.SUCCESS;
    }

    private static void onServerTick(MinecraftServer server) {
        if (STATES.isEmpty()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.level();
            long now = level.getGameTime();
            BreedingState state = currentState(player.getUUID(), now);
            if (!(state instanceof BreedingState.InLove)) {
                continue;
            }
            if (!(resolveCapability(player) instanceof ReproductionCapability.AnimalBreeder(Animal shadowAnimal))) {
                STATES.remove(player.getUUID());
                continue;
            }
            if (now % 10L == 0L) {
                spawnHearts(level, player, 2);
            }
            if (now % 4L != 0L) {
                continue;
            }
            tryCompleteAnimalBreeding(level, player, shadowAnimal, now);
        }
    }

    private static void tryCompleteAnimalBreeding(
            ServerLevel level,
            ServerPlayer player,
            Animal shadowAnimal,
            long now
    ) {
        if (exceedsDensityCap(level, player, shadowAnimal.getType())) {
            return;
        }
        AABB box = player.getBoundingBox().inflate(MATE_SEARCH_RADIUS);
        for (Animal partner : level.getEntitiesOfClass(
                Animal.class,
                box,
                a -> a.isAlive() && !a.isBaby() && a.isInLove() && a.getType() == shadowAnimal.getType()
        )) {
            if (spawnChildSafely(level, player, shadowAnimal, partner)) {
                STATES.put(player.getUUID(), new BreedingState.Cooldown(now + ANIMAL_BREED_COOLDOWN_TICKS));
                spawnHearts(level, player, 7);
                return;
            }
        }

        for (ServerPlayer other : level.getEntitiesOfClass(
                ServerPlayer.class,
                box,
                p -> p != player && p.isAlive() && !p.isSpectator()
        )) {
            if (!(currentState(other.getUUID(), now) instanceof BreedingState.InLove)) {
                continue;
            }
            if (!(resolveCapability(other) instanceof ReproductionCapability.AnimalBreeder(Animal otherShadow))) {
                continue;
            }
            if (otherShadow.getType() != shadowAnimal.getType() || otherShadow.isBaby()) {
                continue;
            }
            otherShadow.setPos(other.position());
            otherShadow.setAge(0);
            otherShadow.setInLoveTime(IN_LOVE_DURATION_TICKS);
            boolean spawned = spawnChildSafely(level, player, shadowAnimal, otherShadow);
            otherShadow.resetLove();
            if (spawned) {
                STATES.put(player.getUUID(), new BreedingState.Cooldown(now + ANIMAL_BREED_COOLDOWN_TICKS));
                STATES.put(other.getUUID(), new BreedingState.Cooldown(now + ANIMAL_BREED_COOLDOWN_TICKS));
                spawnHearts(level, player, 7);
                spawnHearts(level, other, 7);
                return;
            }
        }
    }

    private static boolean spawnChildSafely(
            ServerLevel level,
            ServerPlayer player,
            Animal shadowAnimal,
            Animal partner
    ) {
        shadowAnimal.setPos(player.position());
        shadowAnimal.setAge(0);
        shadowAnimal.setInLoveTime(IN_LOVE_DURATION_TICKS);
        try {
            if (!shadowAnimal.canMate(partner)) {
                return false;
            }
            shadowAnimal.spawnChildFromBreeding(level, partner);
            return true;
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Skipping morph breeding for {}: {}", shadowAnimal.getType(), ex.toString());
            return false;
        } finally {
            shadowAnimal.resetLove();
        }
    }

    private static BreedingState currentState(UUID playerId, long now) {
        BreedingState state = STATES.getOrDefault(playerId, BreedingState.Ready.INSTANCE);
        if (state instanceof BreedingState.InLove(long expiresAt, _) && now >= expiresAt) {
            STATES.remove(playerId);
            return BreedingState.Ready.INSTANCE;
        }
        if (state instanceof BreedingState.Cooldown(long readyAt) && now >= readyAt) {
            STATES.remove(playerId);
            return BreedingState.Ready.INSTANCE;
        }
        return state;
    }

    private static boolean hasNearbyPlayingJukebox(ServerLevel level, BlockPos center) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = -JUKEBOX_SEARCH_RADIUS; dy <= JUKEBOX_SEARCH_RADIUS; dy++) {
            for (int dx = -JUKEBOX_SEARCH_RADIUS; dx <= JUKEBOX_SEARCH_RADIUS; dx++) {
                for (int dz = -JUKEBOX_SEARCH_RADIUS; dz <= JUKEBOX_SEARCH_RADIUS; dz++) {
                    if (dx * dx + dy * dy + dz * dz > JUKEBOX_SEARCH_RADIUS * JUKEBOX_SEARCH_RADIUS) {
                        continue;
                    }
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (level.getBlockEntity(cursor) instanceof JukeboxBlockEntity jukebox
                            && jukebox.getSongPlayer().isPlaying()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean exceedsDensityCap(ServerLevel level, ServerPlayer center, EntityType<?> entityType) {
        AABB area = center.getBoundingBox().inflate(DENSITY_CHECK_RADIUS);
        int count = level.getEntitiesOfClass(
                LivingEntity.class,
                area,
                e -> e.isAlive() && e.getType() == entityType
        ).size();
        return count >= MAX_NEARBY_SAME_SPECIES;
    }

    private static void spawnHearts(ServerLevel level, ServerPlayer target, int count) {
        level.sendParticles(
                ParticleTypes.HEART,
                target.getX(),
                target.getY() + target.getBbHeight() * 0.65,
                target.getZ(),
                count,
                0.35,
                0.35,
                0.35,
                0.02
        );
    }
}
