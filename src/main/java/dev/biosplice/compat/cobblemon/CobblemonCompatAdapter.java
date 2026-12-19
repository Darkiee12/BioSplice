package dev.biosplice.compat.cobblemon;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatAdapter;
import dev.biosplice.compat.MobCompatRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

public final class CobblemonCompatAdapter implements MobCompatAdapter {
    private static final Identifier POKEMON_ID = Identifier.fromNamespaceAndPath("cobblemon", "pokemon");
    private static final String KEY_PROPS = "pokemon_props";
    private static final String KEY_SPECIES_ID = "species_id";
    private static final String KEY_DISPLAY_NAME = "display_name";
    private static final String KEY_TYPE_HUE = "type_hue";

    private final Class<?> pokemonEntityClass;
    private final Method entityGetPokemon;
    private final Method entitySetPokemon;
    private final Method entityGetSpeciesAccessor;
    private final Method entityGetAspectsAccessor;
    private final Method entityGetScaleAccessor;
    private final Method entityGetHideLabelAccessor;
    private final Method entityGetShouldRenderNameAccessor;
    private final Method entityGetMovingAccessor;
    private final Method entityGetPoseTypeAccessor;
    private final Method entityGetDelegate;

    private final Method pokemonGetSpecies;
    private final Method pokemonGetForm;
    private final Method pokemonGetShiny;
    private final Method pokemonGetAspects;
    private final Method pokemonGetScaleModifier;
    private final Method pokemonSetScaleModifier;
    private final Method pokemonCreateProperties;

    private final Object poseStand;
    private final Object poseWalk;
    private final Object poseSwim;
    private final Object poseFloat;
    private final Object poseFly;
    private final Object poseHover;
    private final Object poseSleep;
    private final Method delegateUpdateAge;
    private final Method delegateTick;

    private final Map<LivingEntity, CachedClientPokemon> clientCache = Collections.synchronizedMap(new WeakHashMap<>());

    private record CachedClientPokemon(String key, String speciesId, Object pokemon, Set<String> aspects) {}

    private final List<Object> visualExtractors;

    private final Object propsCompanion;
    private final Method propsParse;
    private final Method propsCreate;
    private final Method propsApplyEntity;
    private final Method propsAsString;

    private final Method speciesGetName;
    private final Method speciesGetTranslatedName;
    private final Method speciesGetResourceId;
    private final Method speciesGetStandardForm;
    private final Method speciesByName;
    private final Method speciesByIdentifier;

    private final Method formGetPrimaryType;
    private final Method formGetBehaviour;
    private final Method formGetHitbox;
    private final Method formGetBaseScale;
    private final Method typeGetHue;
    private final Method behaviourGetMoving;
    private final Method movingGetFly;
    private final Method movingGetSwim;
    private final Method movingGetWalk;
    private final Method flyGetCanFly;
    private final Method swimGetCanBreatheUnderwater;
    private final Method walkGetCanWalk;

    private CobblemonCompatAdapter() throws ReflectiveOperationException {
        this.pokemonEntityClass = Class.forName("com.cobblemon.mod.common.entity.pokemon.PokemonEntity");
        Class<?> pokemonClass = Class.forName("com.cobblemon.mod.common.pokemon.Pokemon");
        Class<?> propsClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonProperties");
        Class<?> propsCompanionClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonProperties$Companion");
        Class<?> extractorClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonPropertyExtractor");
        Class<?> speciesClass = Class.forName("com.cobblemon.mod.common.pokemon.Species");
        Class<?> speciesRegistryClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
        Class<?> formClass = Class.forName("com.cobblemon.mod.common.pokemon.FormData");
        Class<?> typeClass = Class.forName("com.cobblemon.mod.common.api.types.ElementalType");
        Class<?> behaviourClass = Class.forName("com.cobblemon.mod.common.pokemon.ai.FormPokemonBehaviour");
        Class<?> movingClass = Class.forName("com.cobblemon.mod.common.pokemon.ai.MoveBehaviour");
        Class<?> flyClass = Class.forName("com.cobblemon.mod.common.pokemon.ai.FlyBehaviour");
        Class<?> swimClass = Class.forName("com.cobblemon.mod.common.pokemon.ai.SwimBehaviour");
        Class<?> walkClass = Class.forName("com.cobblemon.mod.common.pokemon.ai.WalkBehaviour");
        Class<?> poseTypeClass = Class.forName("com.cobblemon.mod.common.entity.PoseType");
        Method updateAgeMethod = null;
        Method tickMethod = null;
        try {
            Class<?> posableStateClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableState");
            updateAgeMethod = posableStateClass.getMethod("updateAge", int.class);
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon PosableState.updateAge not available", ex);
        }
        try {
            Class<?> clientDelegateClass = Class.forName("com.cobblemon.mod.common.client.entity.PokemonClientDelegate");
            tickMethod = clientDelegateClass.getMethod("tick", pokemonEntityClass);
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon PokemonClientDelegate.tick lookup fallback", ex);
            try {
                Class<?> sideDelegateClass = Class.forName("com.cobblemon.mod.common.api.entity.EntitySideDelegate");
                for (Method m : sideDelegateClass.getMethods()) {
                    if ("tick".equals(m.getName()) && m.getParameterCount() == 1) {
                        tickMethod = m;
                        break;
                    }
                }
            } catch (Throwable ex2) {
                BioSpliceMod.LOGGER.debug("Cobblemon EntitySideDelegate.tick not available", ex2);
            }
        }

        this.entityGetPokemon = pokemonEntityClass.getMethod("getPokemon");
        this.entitySetPokemon = pokemonEntityClass.getMethod("setPokemon", pokemonClass);
        this.entityGetSpeciesAccessor = pokemonEntityClass.getMethod("getSPECIES");
        this.entityGetAspectsAccessor = pokemonEntityClass.getMethod("getASPECTS");
        this.entityGetScaleAccessor = pokemonEntityClass.getMethod("getSCALE_MODIFIER");
        this.entityGetHideLabelAccessor = pokemonEntityClass.getMethod("getHIDE_LABEL");
        this.entityGetShouldRenderNameAccessor = pokemonEntityClass.getMethod("getSHOULD_RENDER_NAME");
        this.entityGetMovingAccessor = pokemonEntityClass.getMethod("getMOVING");
        this.entityGetPoseTypeAccessor = pokemonEntityClass.getMethod("getPOSE_TYPE");
        this.entityGetDelegate = pokemonEntityClass.getMethod("getDelegate");

        this.pokemonGetSpecies = pokemonClass.getMethod("getSpecies");
        this.pokemonGetForm = pokemonClass.getMethod("getForm");
        this.pokemonGetShiny = pokemonClass.getMethod("getShiny");
        this.pokemonGetAspects = pokemonClass.getMethod("getAspects");
        this.pokemonGetScaleModifier = pokemonClass.getMethod("getScaleModifier");
        this.pokemonSetScaleModifier = pokemonClass.getMethod("setScaleModifier", float.class);
        this.pokemonCreateProperties = pokemonClass.getMethod("createPokemonProperties", List.class);

        this.poseStand = poseTypeClass.getField("STAND").get(null);
        this.poseWalk = poseTypeClass.getField("WALK").get(null);
        this.poseSwim = poseTypeClass.getField("SWIM").get(null);
        this.poseFloat = poseTypeClass.getField("FLOAT").get(null);
        this.poseFly = poseTypeClass.getField("FLY").get(null);
        this.poseHover = poseTypeClass.getField("HOVER").get(null);
        this.poseSleep = poseTypeClass.getField("SLEEP").get(null);
        this.delegateUpdateAge = updateAgeMethod;
        this.delegateTick = tickMethod;

        this.visualExtractors = List.of(
                extractorClass.getField("SPECIES").get(null),
                extractorClass.getField("FORM").get(null),
                extractorClass.getField("SHINY").get(null),
                extractorClass.getField("ASPECTS").get(null)
        );

        Field companionField = propsClass.getField("Companion");
        this.propsCompanion = companionField.get(null);
        this.propsParse = propsCompanionClass.getMethod("parse", String.class);
        this.propsCreate = propsClass.getMethod("create");
        this.propsApplyEntity = propsClass.getMethod("apply", pokemonEntityClass);
        this.propsAsString = propsClass.getMethod("asString", String.class);

        this.speciesGetName = speciesClass.getMethod("getName");
        this.speciesGetTranslatedName = speciesClass.getMethod("getTranslatedName");
        this.speciesGetResourceId = speciesClass.getMethod("getResourceIdentifier");
        this.speciesGetStandardForm = speciesClass.getMethod("getStandardForm");
        this.speciesByName = speciesRegistryClass.getMethod("getByName", String.class);
        this.speciesByIdentifier = speciesRegistryClass.getMethod("getByIdentifier", Identifier.class);

        this.formGetPrimaryType = formClass.getMethod("getPrimaryType");
        this.formGetBehaviour = formClass.getMethod("getBehaviour");
        this.formGetHitbox = formClass.getMethod("getHitbox");
        this.formGetBaseScale = formClass.getMethod("getBaseScale");
        this.typeGetHue = typeClass.getMethod("getHue");
        this.behaviourGetMoving = behaviourClass.getMethod("getMoving");
        this.movingGetFly = movingClass.getMethod("getFly");
        this.movingGetSwim = movingClass.getMethod("getSwim");
        this.movingGetWalk = movingClass.getMethod("getWalk");
        this.flyGetCanFly = flyClass.getMethod("getCanFly");
        this.swimGetCanBreatheUnderwater = swimClass.getMethod("getCanBreatheUnderwater");
        this.walkGetCanWalk = walkClass.getMethod("getCanWalk");
    }

    public static void registerIfLoaded() {
        if (!FabricLoader.getInstance().isModLoaded("cobblemon")) {
            return;
        }
        try {
            MobCompatRegistry.register(new CobblemonCompatAdapter());
            BioSpliceMod.LOGGER.info("BioSplice Cobblemon compatibility adapter enabled");
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.warn("BioSplice Cobblemon compatibility adapter could not be initialized: {}", t.getMessage());
        }
    }

    @Override
    public boolean supports(Identifier mobId) {
        return POKEMON_ID.equals(mobId);
    }

    @Override
    public Optional<String> extractVariant(LivingEntity entity) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return Optional.empty();
        }
        try {
            Object pokemon = entityGetPokemon.invoke(entity);
            if (pokemon == null) {
                return Optional.empty();
            }
            Object props = pokemonCreateProperties.invoke(pokemon, visualExtractors);
            String propString = (String) propsAsString.invoke(props, " ");
            if (propString != null && !propString.isBlank()) {
                return Optional.of(propString.trim());
            }
            Object species = pokemonGetSpecies.invoke(pokemon);
            if (species != null) {
                Identifier id = (Identifier) speciesGetResourceId.invoke(species);
                if (id != null) {
                    return Optional.of(id.getPath());
                }
            }
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Failed to extract Cobblemon variant", t);
        }
        return Optional.empty();
    }

    @Override
    public Optional<CompoundTag> extractExtraData(LivingEntity entity) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return Optional.empty();
        }
        try {
            Object pokemon = entityGetPokemon.invoke(entity);
            if (pokemon == null) {
                return Optional.empty();
            }
            CompoundTag tag = new CompoundTag();
            Object props = pokemonCreateProperties.invoke(pokemon, visualExtractors);
            String propString = (String) propsAsString.invoke(props, " ");
            if (propString != null && !propString.isBlank()) {
                tag.putString(KEY_PROPS, propString.trim());
            }
            Object species = pokemonGetSpecies.invoke(pokemon);
            boolean shiny = Boolean.TRUE.equals(pokemonGetShiny.invoke(pokemon));
            if (species != null) {
                Identifier speciesId = (Identifier) speciesGetResourceId.invoke(species);
                if (speciesId != null) {
                    tag.putString(KEY_SPECIES_ID, speciesId.toString());
                }
                String baseName = resolveSpeciesName(species);
                if (baseName != null && !baseName.isBlank()) {
                    tag.putString(KEY_DISPLAY_NAME, shiny ? "Shiny " + baseName : baseName);
                }
            }
            Object form = pokemonGetForm.invoke(pokemon);
            if (form != null) {
                Object primaryType = formGetPrimaryType.invoke(form);
                if (primaryType != null) {
                    int hue = (Integer) typeGetHue.invoke(primaryType);
                    tag.putInt(KEY_TYPE_HUE, hue);
                }
            }
            return tag.isEmpty() ? Optional.empty() : Optional.of(tag);
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Failed to extract Cobblemon extraData", t);
            return Optional.empty();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public void applyToEntity(Level level, LivingEntity entity, String variant, CompoundTag extraData) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return;
        }
        String propsString = "";
        if (extraData != null && extraData.contains(KEY_PROPS)) {
            propsString = extraData.getStringOr(KEY_PROPS, "");
        }
        if (propsString.isBlank() && variant != null) {
            propsString = variant.trim();
        }
        if (propsString.isBlank()) {
            return;
        }
        try {
            Object props = propsParse.invoke(propsCompanion, propsString);
            Object createdPokemon = propsCreate.invoke(props);
            if (createdPokemon != null) {
                pokemonSetScaleModifier.invoke(createdPokemon, 1.0f);
                entitySetPokemon.invoke(entity, createdPokemon);
                propsApplyEntity.invoke(props, entity);
                Object species = pokemonGetSpecies.invoke(createdPokemon);
                EntityDataAccessor<String> speciesAccessor = null;
                if (species != null) {
                    Identifier speciesId = (Identifier) speciesGetResourceId.invoke(species);
                    if (speciesId != null) {
                        speciesAccessor = (EntityDataAccessor<String>) entityGetSpeciesAccessor.invoke(null);
                        entity.getEntityData().set(speciesAccessor, speciesId.toString());
                    }
                }
                Set<String> aspects = (Set<String>) pokemonGetAspects.invoke(createdPokemon);
                EntityDataAccessor<Set<String>> aspectsAccessor = null;
                if (aspects != null) {
                    aspectsAccessor = (EntityDataAccessor<Set<String>>) entityGetAspectsAccessor.invoke(null);
                    entity.getEntityData().set(aspectsAccessor, aspects);
                }
                EntityDataAccessor<Float> scaleAccessor = (EntityDataAccessor<Float>) entityGetScaleAccessor.invoke(null);
                entity.getEntityData().set(scaleAccessor, 1.0f);
                if (level != null && level.isClientSide()) {
                    if (speciesAccessor != null) {
                        entity.onSyncedDataUpdated(speciesAccessor);
                    }
                    if (aspectsAccessor != null) {
                        entity.onSyncedDataUpdated(aspectsAccessor);
                    }
                }
                entity.refreshDimensions();
            }
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Failed to apply Cobblemon properties '{}'", propsString, t);
        }
    }

    @Override
    public void syncClientShape(Level level, LivingEntity entity, String variant, CompoundTag extraData) {
        syncClientShape(level, entity, null, variant, extraData);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void syncClientShape(Level level, LivingEntity entity, LivingEntity sourcePlayer, String variant, CompoundTag extraData) {
        if (!pokemonEntityClass.isInstance(entity) || variant == null || variant.isBlank()) {
            return;
        }
        String propsString = "";
        if (extraData != null && extraData.contains(KEY_PROPS)) {
            propsString = extraData.getStringOr(KEY_PROPS, "");
        }
        if (propsString.isBlank()) {
            propsString = variant.trim();
        }
        if (propsString.isBlank()) {
            return;
        }
        try {
            EntityDataAccessor<String> speciesAccessor = (EntityDataAccessor<String>) entityGetSpeciesAccessor.invoke(null);
            EntityDataAccessor<Set<String>> aspectsAccessor = (EntityDataAccessor<Set<String>>) entityGetAspectsAccessor.invoke(null);
            EntityDataAccessor<Float> scaleAccessor = (EntityDataAccessor<Float>) entityGetScaleAccessor.invoke(null);

            CachedClientPokemon cached = clientCache.get(entity);
            if (cached == null || !cached.key().equals(propsString)) {
                Object props = propsParse.invoke(propsCompanion, propsString);
                Object createdPokemon = propsCreate.invoke(props);
                if (createdPokemon != null) {
                    pokemonSetScaleModifier.invoke(createdPokemon, 1.0f);
                    entitySetPokemon.invoke(entity, createdPokemon);
                    propsApplyEntity.invoke(props, entity);
                    String speciesIdStr = "";
                    Object species = pokemonGetSpecies.invoke(createdPokemon);
                    if (species != null) {
                        Identifier speciesId = (Identifier) speciesGetResourceId.invoke(species);
                        if (speciesId != null) {
                            speciesIdStr = speciesId.toString();
                            entity.getEntityData().set(speciesAccessor, speciesIdStr);
                        }
                    }
                    Set<String> aspects = (Set<String>) pokemonGetAspects.invoke(createdPokemon);
                    if (aspects != null) {
                        entity.getEntityData().set(aspectsAccessor, aspects);
                    }
                    entity.getEntityData().set(scaleAccessor, 1.0f);
                    if (level != null && level.isClientSide()) {
                        if (!speciesIdStr.isEmpty()) {
                            entity.onSyncedDataUpdated(speciesAccessor);
                        }
                        if (aspects != null) {
                            entity.onSyncedDataUpdated(aspectsAccessor);
                        }
                    }
                    entity.refreshDimensions();
                    cached = new CachedClientPokemon(propsString, speciesIdStr, createdPokemon, aspects);
                    clientCache.put(entity, cached);
                }
            } else {
                Object currentPokemon = entityGetPokemon.invoke(entity);
                if (currentPokemon != cached.pokemon()) {
                    entitySetPokemon.invoke(entity, cached.pokemon());
                }
                String currentSpecies = entity.getEntityData().get(speciesAccessor);
                if (!cached.speciesId().isEmpty() && !cached.speciesId().equals(currentSpecies)) {
                    entity.getEntityData().set(speciesAccessor, cached.speciesId());
                    if (level != null && level.isClientSide()) {
                        entity.onSyncedDataUpdated(speciesAccessor);
                    }
                }
                if (cached.aspects() != null) {
                    Set<String> currentAspects = entity.getEntityData().get(aspectsAccessor);
                    if (!cached.aspects().equals(currentAspects)) {
                        entity.getEntityData().set(aspectsAccessor, cached.aspects());
                        if (level != null && level.isClientSide()) {
                            entity.onSyncedDataUpdated(aspectsAccessor);
                        }
                    }
                }
                Float currentScale = entity.getEntityData().get(scaleAccessor);
                if (currentScale == null || Math.abs(currentScale - 1.0f) > 0.001f) {
                    entity.getEntityData().set(scaleAccessor, 1.0f);
                }
            }

            EntityDataAccessor<Boolean> hideLabelAccessor = (EntityDataAccessor<Boolean>) entityGetHideLabelAccessor.invoke(null);
            if (!Boolean.TRUE.equals(entity.getEntityData().get(hideLabelAccessor))) {
                entity.getEntityData().set(hideLabelAccessor, true);
            }
            EntityDataAccessor<Boolean> renderNameAccessor = (EntityDataAccessor<Boolean>) entityGetShouldRenderNameAccessor.invoke(null);
            if (Boolean.TRUE.equals(entity.getEntityData().get(renderNameAccessor))) {
                entity.getEntityData().set(renderNameAccessor, false);
            }

            if (sourcePlayer != null) {
                boolean newTick = entity.tickCount != sourcePlayer.tickCount;
                double dx = sourcePlayer.getX() - sourcePlayer.xo;
                double dz = sourcePlayer.getZ() - sourcePlayer.zo;
                boolean moving = (dx * dx + dz * dz) > 0.0002 || sourcePlayer.walkAnimation.speed() > 0.04f;
                Object targetPose;
                if (sourcePlayer.isSleeping()) {
                    targetPose = poseSleep;
                } else if (sourcePlayer.isInWater()) {
                    targetPose = moving ? poseSwim : poseFloat;
                } else if (!sourcePlayer.onGround()
                        && (sourcePlayer.isFallFlying() || (sourcePlayer instanceof Player p && p.getAbilities().flying))) {
                    targetPose = moving ? poseFly : poseHover;
                } else {
                    targetPose = moving ? poseWalk : poseStand;
                }
                EntityDataAccessor<Boolean> movingAccessor = (EntityDataAccessor<Boolean>) entityGetMovingAccessor.invoke(null);
                if (!Boolean.valueOf(moving).equals(entity.getEntityData().get(movingAccessor))) {
                    entity.getEntityData().set(movingAccessor, moving);
                    if (level != null && level.isClientSide()) {
                        entity.onSyncedDataUpdated(movingAccessor);
                    }
                }
                EntityDataAccessor<Object> poseAccessor = (EntityDataAccessor<Object>) entityGetPoseTypeAccessor.invoke(null);
                if (targetPose != null && targetPose != entity.getEntityData().get(poseAccessor)) {
                    entity.getEntityData().set(poseAccessor, targetPose);
                    if (level != null && level.isClientSide()) {
                        entity.onSyncedDataUpdated(poseAccessor);
                    }
                }
                entity.xo = sourcePlayer.xo;
                entity.yo = sourcePlayer.yo;
                entity.zo = sourcePlayer.zo;
                entity.setPosRaw(sourcePlayer.getX(), sourcePlayer.getY(), sourcePlayer.getZ());
                entity.setDeltaMovement(sourcePlayer.getDeltaMovement());
                entity.setOnGround(sourcePlayer.onGround());
                entity.tickCount = sourcePlayer.tickCount;
                if (newTick) {
                    entity.walkAnimation.update(sourcePlayer.walkAnimation.speed(), 1.0f, 1.0f);
                    Object delegate = entityGetDelegate.invoke(entity);
                    if (delegate != null) {
                        if (delegateTick != null && delegateTick.getDeclaringClass().isInstance(delegate)) {
                            delegateTick.invoke(delegate, entity);
                        } else if (delegateUpdateAge != null && delegateUpdateAge.getDeclaringClass().isInstance(delegate)) {
                            delegateUpdateAge.invoke(delegate, sourcePlayer.tickCount);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Cobblemon client shape sync failed for '{}': {}", propsString, t.getMessage());
        }
    }

    @Override
    public Optional<MobArchetype> inferArchetype(LivingEntity entity) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return Optional.empty();
        }
        try {
            Object pokemon = entityGetPokemon.invoke(entity);
            if (pokemon == null) {
                return Optional.empty();
            }
            Object form = pokemonGetForm.invoke(pokemon);
            if (form == null) {
                return Optional.empty();
            }
            Object behaviour = formGetBehaviour.invoke(form);
            if (behaviour == null) {
                return Optional.empty();
            }
            Object moving = behaviourGetMoving.invoke(behaviour);
            if (moving == null) {
                return Optional.empty();
            }
            Object fly = movingGetFly.invoke(moving);
            if (fly != null && Boolean.TRUE.equals(flyGetCanFly.invoke(fly))) {
                return Optional.of(MobArchetype.WINGED);
            }
            Object swim = movingGetSwim.invoke(moving);
            Object walk = movingGetWalk.invoke(moving);
            boolean canSwim = swim != null && Boolean.TRUE.equals(swimGetCanBreatheUnderwater.invoke(swim));
            boolean canWalk = walk != null && Boolean.TRUE.equals(walkGetCanWalk.invoke(walk));
            if (canSwim && !canWalk) {
                return Optional.of(MobArchetype.AQUATIC);
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon archetype lookup failed", ex);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Float> targetScale(LivingEntity entity) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return Optional.empty();
        }
        try {
            Object pokemon = entityGetPokemon.invoke(entity);
            if (pokemon != null) {
                Object form = pokemonGetForm.invoke(pokemon);
                if (form != null) {
                    Object hitbox = formGetHitbox.invoke(form);
                    float baseScale = (Float) formGetBaseScale.invoke(form);
                    float scaleMod = (Float) pokemonGetScaleModifier.invoke(pokemon);
                    if (hitbox instanceof net.minecraft.world.entity.EntityDimensions dims) {
                        float realHeight = dims.height() * baseScale * scaleMod;
                        if (realHeight > 0.05f) {
                            return Optional.of(Math.max(0.35f, Math.min(2.5f, realHeight / 1.8f)));
                        }
                    }
                }
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon targetScale lookup failed", ex);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Integer> accentColor(Identifier mobId, String variant, CompoundTag extraData) {
        if (extraData != null && extraData.contains(KEY_TYPE_HUE)) {
            int hue = extraData.getIntOr(KEY_TYPE_HUE, -1);
            if (hue >= 0) {
                return Optional.of(0xFF000000 | (hue & 0xFFFFFF));
            }
        }
        Object species = lookupSpecies(variant, extraData);
        if (species != null) {
            try {
                Object form = speciesGetStandardForm.invoke(species);
                if (form != null) {
                    Object primaryType = formGetPrimaryType.invoke(form);
                    if (primaryType != null) {
                        int hue = (Integer) typeGetHue.invoke(primaryType);
                        return Optional.of(0xFF000000 | (hue & 0xFFFFFF));
                    }
                }
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("Cobblemon accentColor lookup failed", ex);
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<String> displayName(Identifier mobId, String variant, CompoundTag extraData) {
        if (extraData != null && extraData.contains(KEY_DISPLAY_NAME)) {
            String stored = extraData.getStringOr(KEY_DISPLAY_NAME, "");
            if (!stored.isBlank()) {
                return Optional.of(stored);
            }
        }
        Object species = lookupSpecies(variant, extraData);
        boolean shiny = isShinyVariant(variant);
        if (species != null) {
            String name = resolveSpeciesName(species);
            if (name != null && !name.isBlank()) {
                return Optional.of(shiny ? "Shiny " + name : name);
            }
        }
        String token = extractSpeciesToken(variant);
        if (!token.isEmpty()) {
            String pretty = prettifyToken(token);
            return Optional.of(shiny ? "Shiny " + pretty : pretty);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Boolean> supportsBabyForm(Identifier mobId) {
        return Optional.of(false);
    }

    private Object lookupSpecies(String variant, CompoundTag extraData) {
        try {
            if (extraData != null && extraData.contains(KEY_SPECIES_ID)) {
                Identifier id = Identifier.tryParse(extraData.getStringOr(KEY_SPECIES_ID, ""));
                if (id != null) {
                    Object s = speciesByIdentifier.invoke(null, id);
                    if (s != null) {
                        return s;
                    }
                }
            }
            String token = extractSpeciesToken(variant);
            if (!token.isEmpty()) {
                if (token.contains(":")) {
                    Identifier id = Identifier.tryParse(token);
                    if (id != null) {
                        Object s = speciesByIdentifier.invoke(null, id);
                        if (s != null) {
                            return s;
                        }
                    }
                }
                return speciesByName.invoke(null, token.toLowerCase(Locale.ROOT));
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon species lookup failed for variant {}", variant, ex);
        }
        return null;
    }

    private String resolveSpeciesName(Object species) {
        try {
            Object translated = speciesGetTranslatedName.invoke(species);
            if (translated instanceof Component comp) {
                String text = comp.getString();
                if (text != null && !text.isBlank() && !text.startsWith("cobblemon.species.")) {
                    return text;
                }
            }
            Object raw = speciesGetName.invoke(species);
            if (raw instanceof String str && !str.isBlank()) {
                return str;
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon species displayName lookup failed", ex);
        }
        return null;
    }

    private static String extractSpeciesToken(String variant) {
        if (variant == null || variant.isBlank()) {
            return "";
        }
        for (String part : variant.trim().split("\\s+")) {
            if (part.isEmpty()) {
                continue;
            }
            if (part.startsWith("species=")) {
                return part.substring("species=".length());
            }
            if (!part.contains("=")) {
                return part;
            }
        }
        return "";
    }

    private static boolean isShinyVariant(String variant) {
        if (variant == null || variant.isBlank()) {
            return false;
        }
        for (String part : variant.trim().split("\\s+")) {
            if ("shiny".equalsIgnoreCase(part) || "shiny=true".equalsIgnoreCase(part) || "shiny=yes".equalsIgnoreCase(part)) {
                return true;
            }
        }
        return false;
    }

    private static String prettifyToken(String token) {
        String clean = token.contains(":") ? token.substring(token.indexOf(':') + 1) : token;
        String[] parts = clean.split("[_-]");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) {
                sb.append(p.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.isEmpty() ? clean : sb.toString();
    }
}
