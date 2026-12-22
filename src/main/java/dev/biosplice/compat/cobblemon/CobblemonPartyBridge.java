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

    private CobblemonPartyBridge() {}

    sealed interface PartyAddResult permits PartyAddResult.Added, PartyAddResult.Unavailable {
        enum Unavailable implements PartyAddResult {
            INSTANCE
        }

        record Added(UUID pokemonUuid, String speciesPath) implements PartyAddResult {}
    }

    sealed interface ProxyLookup permits ProxyLookup.Missing, ProxyLookup.Found {
        enum Missing implements ProxyLookup {
            INSTANCE
        }

        record Found(
                UUID ownerId,
                UUID pokemonUuid,
                String speciesPath,
                float healthRatio,
                boolean fainted,
                @Nullable Entity liveEntity
        ) implements ProxyLookup {}
    }

    static PartyAddResult createAndAddToParty(
            ServerPlayer trainer,
            ServerPlayer capturedPlayer,
            String speciesToken,
            boolean shiny,
            @Nullable CompoundTag savedPokemonNbt,
            @Nullable Entity pokeBallEntity
    ) {
        try {
            ClassLoader cl = trainer.getClass().getClassLoader();
            Object storage = getStorageManager(cl);
            if (storage == null) {
                return PartyAddResult.Unavailable.INSTANCE;
            }
            Object party = invokeMethod(storage, "getParty", new Class<?>[]{ServerPlayer.class}, new Object[]{trainer});
            if (party == null) {
                return PartyAddResult.Unavailable.INSTANCE;
            }

            Object pokemon = null;
            RegistryAccess registryAccess = trainer.level().registryAccess();
            if (savedPokemonNbt != null && !savedPokemonNbt.isEmpty()) {
                Class<?> pokemonCls = Class.forName(POKEMON_CLASS, false, cl);
                Object fresh = pokemonCls.getDeclaredConstructor().newInstance();
                Method load = pokemonCls.getMethod("loadFromNBT", RegistryAccess.class, CompoundTag.class);
                pokemon = load.invoke(fresh, registryAccess, savedPokemonNbt.copy());
            }
            if (pokemon == null) {
                Object species = resolveSpecies(cl, speciesToken);
                if (species == null) {
                    return PartyAddResult.Unavailable.INSTANCE;
                }
                Method create = species.getClass().getMethod("create", int.class);
                pokemon = create.invoke(species, 5);
                if (pokemon == null) {
                    return PartyAddResult.Unavailable.INSTANCE;
                }
                if (shiny) {
                    invokeMethod(pokemon, "setShiny", new Class<?>[]{boolean.class}, new Object[]{true});
                }
            }

            Object pdata = invokeMethod(pokemon, "getPersistentData", new Class<?>[0], new Object[0]);
            if (pdata instanceof CompoundTag tag) {
                tag.putString(CAPTURED_PLAYER_TAG, capturedPlayer.getUUID().toString());
            }
            MutableComponent nick = Component.literal(capturedPlayer.getName().getString());
            invokeMethod(pokemon, "setNickname", new Class<?>[]{MutableComponent.class}, new Object[]{nick});

            if (pokeBallEntity != null) {
                Object pokeBall = invokeMethod(pokeBallEntity, "getPokeBall", new Class<?>[0], new Object[0]);
                if (pokeBall != null) {
                    Class<?> pbCls = Class.forName(POKEBALL_CLASS, false, cl);
                    invokeMethod(pokemon, "setCaughtBall", new Class<?>[]{pbCls}, new Object[]{pokeBall});
                }
            }

            Class<?> pokemonCls = Class.forName(POKEMON_CLASS, false, cl);
            Object addedObj = invokeMethod(party, "add", new Class<?>[]{pokemonCls}, new Object[]{pokemon});
            boolean added = addedObj instanceof Boolean b && b;
            if (!added) {
                return PartyAddResult.Unavailable.INSTANCE;
            }
            Object uuidObj = invokeMethod(pokemon, "getUuid", new Class<?>[0], new Object[0]);
            if (!(uuidObj instanceof UUID pokemonUuid)) {
                return PartyAddResult.Unavailable.INSTANCE;
            }
            String resolvedSpecies = readSpeciesPath(pokemon);
            return new PartyAddResult.Added(pokemonUuid, resolvedSpecies.isEmpty() ? speciesToken : resolvedSpecies);
        } catch (ReflectiveOperationException ignored) {
            return PartyAddResult.Unavailable.INSTANCE;
        }
    }

    static ProxyLookup findProxyAcrossOnlineTrainers(MinecraftServer server, UUID ownerHint, UUID proxyPokemonUuid) {
        try {
            ClassLoader cl = server.getClass().getClassLoader();
            Object storage = getStorageManager(cl);
            if (storage == null) {
                return ProxyLookup.Missing.INSTANCE;
            }
            ServerPlayer hintPlayer = server.getPlayerList().getPlayer(ownerHint);
            if (hintPlayer != null) {
                ProxyLookup direct = findInPlayerStores(storage, hintPlayer, proxyPokemonUuid);
                if (direct instanceof ProxyLookup.Found) {
                    return direct;
                }
            }
            for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
                if (candidate.getUUID().equals(ownerHint)) {
                    continue;
                }
                ProxyLookup found = findInPlayerStores(storage, candidate, proxyPokemonUuid);
                if (found instanceof ProxyLookup.Found) {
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
            Object storage = getStorageManager(cl);
            if (storage == null) {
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

    private static ProxyLookup findInPlayerStores(Object storage, ServerPlayer owner, UUID targetUuid) throws ReflectiveOperationException {
        Object party = invokeMethod(storage, "getParty", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        ProxyLookup inParty = scanStore(party, owner.getUUID(), targetUuid);
        if (inParty instanceof ProxyLookup.Found) {
            return inParty;
        }
        Object pc = invokeMethod(storage, "getPC", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        return scanStore(pc, owner.getUUID(), targetUuid);
    }

    private static ProxyLookup scanStore(@Nullable Object store, UUID ownerId, UUID targetUuid) throws ReflectiveOperationException {
        if (!(store instanceof Iterable<?> iterable)) {
            return ProxyLookup.Missing.INSTANCE;
        }
        for (Object pokemon : iterable) {
            if (pokemon == null) {
                continue;
            }
            Object uuidObj = invokeMethod(pokemon, "getUuid", new Class<?>[0], new Object[0]);
            if (targetUuid.equals(uuidObj)) {
                String speciesPath = readSpeciesPath(pokemon);
                int curHp = invokeMethod(pokemon, "getCurrentHealth", new Class<?>[0], new Object[0]) instanceof Integer i ? i : 1;
                int maxHp = invokeMethod(pokemon, "getMaxHealth", new Class<?>[0], new Object[0]) instanceof Integer m ? Math.max(1, m) : 1;
                boolean fainted = invokeMethod(pokemon, "isFainted", new Class<?>[0], new Object[0]) instanceof Boolean b && b;
                Object entObj = invokeMethod(pokemon, "getEntity", new Class<?>[0], new Object[0]);
                Entity live = entObj instanceof Entity e && e.isAlive() ? e : null;
                float hpRatio = Math.max(0.0f, Math.min(1.0f, curHp / (float) maxHp));
                return new ProxyLookup.Found(ownerId, targetUuid, speciesPath, hpRatio, fainted, live);
            }
        }
        return ProxyLookup.Missing.INSTANCE;
    }

    private static Optional<CompoundTag> snapshotAndRemoveFromPlayer(
            Object storage,
            ServerPlayer owner,
            UUID targetUuid,
            Class<?> pokemonCls
    ) throws ReflectiveOperationException {
        Object party = invokeMethod(storage, "getParty", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        Optional<CompoundTag> fromParty = snapshotAndRemoveFromStore(party, owner.level().registryAccess(), targetUuid, pokemonCls);
        if (fromParty.isPresent()) {
            return fromParty;
        }
        Object pc = invokeMethod(storage, "getPC", new Class<?>[]{ServerPlayer.class}, new Object[]{owner});
        return snapshotAndRemoveFromStore(pc, owner.level().registryAccess(), targetUuid, pokemonCls);
    }

    private static Optional<CompoundTag> snapshotAndRemoveFromStore(
            @Nullable Object store,
            RegistryAccess registryAccess,
            UUID targetUuid,
            Class<?> pokemonCls
    ) throws ReflectiveOperationException {
        if (!(store instanceof Iterable<?> iterable)) {
            return Optional.empty();
        }
        Object matched = null;
        for (Object pokemon : iterable) {
            if (pokemon == null) {
                continue;
            }
            Object uuidObj = invokeMethod(pokemon, "getUuid", new Class<?>[0], new Object[0]);
            if (targetUuid.equals(uuidObj)) {
                matched = pokemon;
                break;
            }
        }
        if (matched == null) {
            return Optional.empty();
        }
        CompoundTag snapshot = new CompoundTag();
        Object saved = invokeMethod(matched, "saveToNBT", new Class<?>[]{RegistryAccess.class, CompoundTag.class}, new Object[]{registryAccess, snapshot});
        CompoundTag resultTag = saved instanceof CompoundTag ct ? ct : snapshot;
        Object entObj = invokeMethod(matched, "getEntity", new Class<?>[0], new Object[0]);
        if (entObj instanceof Entity live && live.isAlive()) {
            live.discard();
        }
        invokeMethod(store, "remove", new Class<?>[]{pokemonCls}, new Object[]{matched});
        return Optional.of(resultTag);
    }

    private static @Nullable Object getStorageManager(ClassLoader cl) throws ReflectiveOperationException {
        Class<?> cobblemonCls = Class.forName(COBBLEMON_CLASS, false, cl);
        Object instance = cobblemonCls.getField("INSTANCE").get(null);
        if (instance == null) {
            return null;
        }
        return invokeMethod(instance, "getStorage", new Class<?>[0], new Object[0]);
    }

    private static @Nullable Object resolveSpecies(ClassLoader cl, String speciesToken) throws ReflectiveOperationException {
        String clean = PokeBallCaptureState.normalizeSpeciesPath(speciesToken);
        if (clean.isEmpty()) {
            return null;
        }
        Class<?> speciesRegistryCls = Class.forName(POKEMON_SPECIES_CLASS, false, cl);
        Method byName = speciesRegistryCls.getMethod("getByName", String.class);
        Object found = byName.invoke(null, clean);
        if (found != null) {
            return found;
        }
        Method byId = speciesRegistryCls.getMethod("getByIdentifier", Identifier.class);
        return byId.invoke(null, Identifier.fromNamespaceAndPath("cobblemon", clean));
    }

    private static String readSpeciesPath(Object pokemon) throws ReflectiveOperationException {
        Object species = invokeMethod(pokemon, "getSpecies", new Class<?>[0], new Object[0]);
        if (species == null) {
            return "";
        }
        Object idObj = invokeMethod(species, "getResourceIdentifier", new Class<?>[0], new Object[0]);
        if (idObj instanceof Identifier id) {
            return id.getPath();
        }
        Object nameObj = invokeMethod(species, "getName", new Class<?>[0], new Object[0]);
        return nameObj == null ? "" : PokeBallCaptureState.normalizeSpeciesPath(nameObj.toString());
    }

    private static @Nullable Object invokeMethod(Object target, String name, Class<?>[] paramTypes, Object[] args) throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name, paramTypes);
        return method.invoke(target, args);
    }
}
