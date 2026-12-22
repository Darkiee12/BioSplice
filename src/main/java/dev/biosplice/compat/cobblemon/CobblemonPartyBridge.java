package dev.biosplice.compat.cobblemon;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

final class CobblemonPartyBridge {
    static final String CAPTURED_PLAYER_TAG = "biosplice_captured_player";

    private static final String COBBLEMON_CLASS = "com.cobblemon.mod.common.Cobblemon";
    private static final String POKEMON_CLASS = "com.cobblemon.mod.common.pokemon.Pokemon";
    private static final String POKEMON_SPECIES_CLASS = "com.cobblemon.mod.common.api.pokemon.PokemonSpecies";
    private static final String POKEBALL_CLASS = "com.cobblemon.mod.common.pokeball.PokeBall";
    private static final Class<?>[] NO_TYPES = new Class<?>[0];
    private static final Object[] NO_ARGS = new Object[0];

    private CobblemonPartyBridge() {}

    sealed interface ReflectedHandle permits ReflectedHandle.Absent, ReflectedHandle.Present {
        enum Absent implements ReflectedHandle { INSTANCE }
        record Present(Object value) implements ReflectedHandle {}

        static ReflectedHandle of(@Nullable Object raw) {
            return raw == null ? Absent.INSTANCE : new Present(raw);
        }

        static ReflectedHandle readStatic(Class<?> cls, String fieldName) throws ReflectiveOperationException {
            return of(cls.getField(fieldName).get(null));
        }

        static ReflectedHandle invokeStatic(Method method, Object... args) throws ReflectiveOperationException {
            return of(method.invoke(null, args));
        }

        default ReflectedHandle call(String name, Class<?>[] paramTypes, Object[] args) throws ReflectiveOperationException {
            return switch (this) {
                case Absent _ -> Absent.INSTANCE;
                case Present(Object target) -> of(target.getClass().getMethod(name, paramTypes).invoke(target, args));
            };
        }

        default ReflectedHandle callNoArg(String name) throws ReflectiveOperationException {
            return call(name, NO_TYPES, NO_ARGS);
        }

        default <T> Optional<T> as(Class<T> type) {
            return this instanceof Present(Object v) && type.isInstance(v)
                    ? Optional.of(type.cast(v))
                    : Optional.empty();
        }
    }

    sealed interface SavedPokemonData permits SavedPokemonData.Fresh, SavedPokemonData.Restored {
        enum Fresh implements SavedPokemonData { INSTANCE }
        record Restored(CompoundTag tag) implements SavedPokemonData {}
    }

    sealed interface PokeBallSource permits PokeBallSource.None, PokeBallSource.Thrown {
        enum None implements PokeBallSource { INSTANCE }
        record Thrown(Entity entity) implements PokeBallSource {}
    }

    sealed interface LiveProxyEntity permits LiveProxyEntity.InBall, LiveProxyEntity.Deployed {
        enum InBall implements LiveProxyEntity { INSTANCE }
        record Deployed(Entity entity) implements LiveProxyEntity {}
    }

    sealed interface PartyAddResult permits PartyAddResult.Added, PartyAddResult.Unavailable {
        enum Unavailable implements PartyAddResult { INSTANCE }
        record Added(UUID pokemonUuid, String speciesPath) implements PartyAddResult {}
    }

    sealed interface ProxyLookup permits ProxyLookup.Missing, ProxyLookup.Found {
        enum Missing implements ProxyLookup { INSTANCE }

        record Found(
                UUID ownerId,
                UUID pokemonUuid,
                String speciesPath,
                float healthRatio,
                boolean fainted,
                LiveProxyEntity liveEntity
        ) implements ProxyLookup {}
    }

    private sealed interface StoreMatch permits StoreMatch.Missing, StoreMatch.Found {
        enum Missing implements StoreMatch { INSTANCE }
        record Found(ReflectedHandle pokemon) implements StoreMatch {}
    }

    static PartyAddResult createAndAddToParty(
            ServerPlayer trainer,
            ServerPlayer capturedPlayer,
            String speciesToken,
            boolean shiny,
            SavedPokemonData savedPokemon,
            PokeBallSource pokeBallSource
    ) {
        try {
            ClassLoader cl = trainer.getClass().getClassLoader();
            ReflectedHandle storage = getStorageManager(cl);
            ReflectedHandle party = storage.call("getParty", new Class<?>[]{ServerPlayer.class}, new Object[]{trainer});
            if (party instanceof ReflectedHandle.Absent) {
                return PartyAddResult.Unavailable.INSTANCE;
            }

            ReflectedHandle pokemon = loadOrCreatePokemon(cl, trainer.level().registryAccess(), speciesToken, shiny, savedPokemon);
            if (!(pokemon instanceof ReflectedHandle.Present(Object pokemonObj))) {
                return PartyAddResult.Unavailable.INSTANCE;
            }

            pokemon.callNoArg("getPersistentData").as(CompoundTag.class)
                    .ifPresent(tag -> tag.putString(CAPTURED_PLAYER_TAG, capturedPlayer.getUUID().toString()));
            MutableComponent nick = Component.literal(capturedPlayer.getName().getString());
            pokemon.call("setNickname", new Class<?>[]{MutableComponent.class}, new Object[]{nick});

            if (pokeBallSource instanceof PokeBallSource.Thrown(Entity ballEntity)
                    && ReflectedHandle.of(ballEntity).callNoArg("getPokeBall") instanceof ReflectedHandle.Present(Object pokeBall)) {
                Class<?> pbCls = Class.forName(POKEBALL_CLASS, false, cl);
                pokemon.call("setCaughtBall", new Class<?>[]{pbCls}, new Object[]{pokeBall});
            }

            Class<?> pokemonCls = Class.forName(POKEMON_CLASS, false, cl);
            boolean added = party.call("add", new Class<?>[]{pokemonCls}, new Object[]{pokemonObj})
                    .as(Boolean.class)
                    .orElse(false);
            if (!added) {
                return PartyAddResult.Unavailable.INSTANCE;
            }
            Optional<UUID> uuidOpt = pokemon.callNoArg("getUuid").as(UUID.class);
            if (uuidOpt.isEmpty()) {
                return PartyAddResult.Unavailable.INSTANCE;
            }
            String resolvedSpecies = readSpeciesPath(pokemon);
            return new PartyAddResult.Added(uuidOpt.get(), resolvedSpecies.isEmpty() ? speciesToken : resolvedSpecies);
        } catch (ReflectiveOperationException ignored) {
            return PartyAddResult.Unavailable.INSTANCE;
        }
    }

    private static ReflectedHandle loadOrCreatePokemon(
            ClassLoader cl,
            RegistryAccess registryAccess,
            String speciesToken,
            boolean shiny,
            SavedPokemonData savedPokemon
    ) throws ReflectiveOperationException {
        if (savedPokemon instanceof SavedPokemonData.Restored(CompoundTag tag) && !tag.isEmpty()) {
            Class<?> pokemonCls = Class.forName(POKEMON_CLASS, false, cl);
            Object fresh = pokemonCls.getDeclaredConstructor().newInstance();
            Method load = pokemonCls.getMethod("loadFromNBT", RegistryAccess.class, CompoundTag.class);
            ReflectedHandle loaded = ReflectedHandle.of(load.invoke(fresh, registryAccess, tag.copy()));
            if (loaded instanceof ReflectedHandle.Present) {
                return loaded;
            }
        }
        ReflectedHandle species = resolveSpecies(cl, speciesToken);
        ReflectedHandle created = species.call("create", new Class<?>[]{int.class}, new Object[]{5});
        if (shiny && created instanceof ReflectedHandle.Present) {
            created.call("setShiny", new Class<?>[]{boolean.class}, new Object[]{true});
        }
        return created;
    }

    static ProxyLookup findProxyAcrossOnlineTrainers(MinecraftServer server, UUID ownerHint, UUID proxyPokemonUuid) {
        try {
            ClassLoader cl = server.getClass().getClassLoader();
            ReflectedHandle storage = getStorageManager(cl);
            if (storage instanceof ReflectedHandle.Absent) {
                return ProxyLookup.Missing.INSTANCE;
            }
            ServerPlayer hintPlayer = server.getPlayerList().getPlayer(ownerHint);
            if (hintPlayer != null
                    && findInPlayerStores(storage, hintPlayer, proxyPokemonUuid) instanceof ProxyLookup.Found direct) {
                return direct;
            }
            for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
                if (candidate.getUUID().equals(ownerHint)) {
                    continue;
                }
                if (findInPlayerStores(storage, candidate, proxyPokemonUuid) instanceof ProxyLookup.Found found) {
                    return found;
                }
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return ProxyLookup.Missing.INSTANCE;
    }

    static Optional<CompoundTag> snapshotAndRemoveProxy(MinecraftServer server, UUID ownerHint, UUID proxyPokemonUuid) {
        try {
            ClassLoader cl = server.getClass().getClassLoader();
            ReflectedHandle storage = getStorageManager(cl);
            if (storage instanceof ReflectedHandle.Absent) {
                return Optional.empty();
            }
            Class<?> pokemonCls = Class.forName(POKEMON_CLASS, false, cl);
            ServerPlayer hintPlayer = server.getPlayerList().getPlayer(ownerHint);
            if (hintPlayer != null) {
                Optional<CompoundTag> removed = snapshotAndRemoveFromPlayer(storage, hintPlayer, proxyPokemonUuid, pokemonCls);
                if (removed.isPresent()) {
                    return removed;
                }
            }
            for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
                if (candidate.getUUID().equals(ownerHint)) {
                    continue;
                }
                Optional<CompoundTag> removed = snapshotAndRemoveFromPlayer(storage, candidate, proxyPokemonUuid, pokemonCls);
                if (removed.isPresent()) {
                    return removed;
                }
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return Optional.empty();
    }

    private static ProxyLookup findInPlayerStores(ReflectedHandle storage, ServerPlayer owner, UUID targetUuid) throws ReflectiveOperationException {
        ReflectedHandle party = storage.call("getParty", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        if (scanStore(party, owner.getUUID(), targetUuid) instanceof ProxyLookup.Found inParty) {
            return inParty;
        }
        ReflectedHandle pc = storage.call("getPC", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        return scanStore(pc, owner.getUUID(), targetUuid);
    }

    private static ProxyLookup scanStore(ReflectedHandle store, UUID ownerId, UUID targetUuid) throws ReflectiveOperationException {
        if (!(findInStore(store, targetUuid) instanceof StoreMatch.Found(ReflectedHandle pokemon))) {
            return ProxyLookup.Missing.INSTANCE;
        }
        String speciesPath = readSpeciesPath(pokemon);
        int curHp = pokemon.callNoArg("getCurrentHealth").as(Integer.class).orElse(1);
        int maxHp = Math.max(1, pokemon.callNoArg("getMaxHealth").as(Integer.class).orElse(1));
        boolean fainted = pokemon.callNoArg("isFainted").as(Boolean.class).orElse(false);
        LiveProxyEntity live = pokemon.callNoArg("getEntity").as(Entity.class)
                .filter(Entity::isAlive)
                .<LiveProxyEntity>map(LiveProxyEntity.Deployed::new)
                .orElse(LiveProxyEntity.InBall.INSTANCE);
        float hpRatio = Math.max(0.0f, Math.min(1.0f, curHp / (float) maxHp));
        return new ProxyLookup.Found(ownerId, targetUuid, speciesPath, hpRatio, fainted, live);
    }

    private static Optional<CompoundTag> snapshotAndRemoveFromPlayer(
            ReflectedHandle storage,
            ServerPlayer owner,
            UUID targetUuid,
            Class<?> pokemonCls
    ) throws ReflectiveOperationException {
        ReflectedHandle party = storage.call("getParty", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        Optional<CompoundTag> fromParty = snapshotAndRemoveFromStore(party, owner.level().registryAccess(), targetUuid, pokemonCls);
        if (fromParty.isPresent()) {
            return fromParty;
        }
        ReflectedHandle pc = storage.call("getPC", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        return snapshotAndRemoveFromStore(pc, owner.level().registryAccess(), targetUuid, pokemonCls);
    }

    private static Optional<CompoundTag> snapshotAndRemoveFromStore(
            ReflectedHandle store,
            RegistryAccess registryAccess,
            UUID targetUuid,
            Class<?> pokemonCls
    ) throws ReflectiveOperationException {
        if (!(findInStore(store, targetUuid) instanceof StoreMatch.Found(ReflectedHandle pokemon))
                || !(pokemon instanceof ReflectedHandle.Present(Object pokemonObj))) {
            return Optional.empty();
        }
        CompoundTag snapshot = new CompoundTag();
        CompoundTag resultTag = pokemon.call(
                "saveToNBT",
                new Class<?>[]{RegistryAccess.class, CompoundTag.class},
                new Object[]{registryAccess, snapshot}
        ).as(CompoundTag.class).orElse(snapshot);
        pokemon.callNoArg("getEntity").as(Entity.class).filter(Entity::isAlive).ifPresent(Entity::discard);
        store.call("remove", new Class<?>[]{pokemonCls}, new Object[]{pokemonObj});
        return Optional.of(resultTag);
    }

    private static StoreMatch findInStore(ReflectedHandle store, UUID targetUuid) throws ReflectiveOperationException {
        if (!(store instanceof ReflectedHandle.Present(Object raw)) || !(raw instanceof Iterable<?> iterable)) {
            return StoreMatch.Missing.INSTANCE;
        }
        for (Object item : iterable) {
            ReflectedHandle handle = ReflectedHandle.of(item);
            if (handle.callNoArg("getUuid").as(UUID.class).filter(targetUuid::equals).isPresent()) {
                return new StoreMatch.Found(handle);
            }
        }
        return StoreMatch.Missing.INSTANCE;
    }

    private static ReflectedHandle getStorageManager(ClassLoader cl) throws ReflectiveOperationException {
        Class<?> cobblemonCls = Class.forName(COBBLEMON_CLASS, false, cl);
        return ReflectedHandle.readStatic(cobblemonCls, "INSTANCE").callNoArg("getStorage");
    }

    private static ReflectedHandle resolveSpecies(ClassLoader cl, String speciesToken) throws ReflectiveOperationException {
        String clean = PokeBallCaptureState.normalizeSpeciesPath(speciesToken);
        if (clean.isEmpty()) {
            return ReflectedHandle.Absent.INSTANCE;
        }
        Class<?> speciesRegistryCls = Class.forName(POKEMON_SPECIES_CLASS, false, cl);
        Method byName = speciesRegistryCls.getMethod("getByName", String.class);
        ReflectedHandle found = ReflectedHandle.invokeStatic(byName, clean);
        if (found instanceof ReflectedHandle.Present) {
            return found;
        }
        Method byId = speciesRegistryCls.getMethod("getByIdentifier", Identifier.class);
        return ReflectedHandle.invokeStatic(byId, Identifier.fromNamespaceAndPath("cobblemon", clean));
    }

    private static String readSpeciesPath(ReflectedHandle pokemon) throws ReflectiveOperationException {
        ReflectedHandle species = pokemon.callNoArg("getSpecies");
        Optional<Identifier> idOpt = species.callNoArg("getResourceIdentifier").as(Identifier.class);
        if (idOpt.isPresent()) {
            return idOpt.get().getPath();
        }
        return species.callNoArg("getName") instanceof ReflectedHandle.Present(Object nameObj)
                ? PokeBallCaptureState.normalizeSpeciesPath(nameObj.toString())
                : "";
    }
}
