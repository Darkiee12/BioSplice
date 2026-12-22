package dev.biosplice.compat.cobblemon;

import org.jspecify.annotations.Nullable;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatAdapter;
import dev.biosplice.compat.MobCompatRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class CobblemonCompatAdapter implements MobCompatAdapter {
    private static final Identifier POKEMON_ID = Identifier.fromNamespaceAndPath("cobblemon", "pokemon");
    private static final String KEY_PROPS = "pokemon_props";
    private static final String KEY_SPECIES_ID = "species_id";
    private static final String KEY_DISPLAY_NAME = "display_name";
    private static final String KEY_TYPE_HUE = "type_hue";
    private static final String KEY_SCALE_MODIFIER = "scale_modifier";
    private static final Set<String> QUADRUPED_POKEMON = Set.of(
            "eevee", "vaporeon", "jolteon", "flareon", "espeon", "umbreon", "leafeon", "glaceon", "sylveon",
            "vulpix", "ninetales", "growlithe", "arcanine", "ponyta", "rapidash", "persian", "rhyhorn",
            "bulbasaur", "ivysaur", "venusaur", "chikorita", "bayleef", "meganium", "cyndaquil", "quilava",
            "houndour", "houndoom", "phanpy", "donphan", "stantler", "raikou", "entei", "suicune",
            "poochyena", "mightyena", "zigzagoon", "linoone", "electrike", "manectric", "skitty", "delcatty",
            "numel", "camerupt", "torkoal", "absol", "turtwig", "grotle", "torterra", "shinx", "luxio", "luxray",
            "glameow", "purugly", "stunky", "skuntank", "hippopotas", "hippowdon", "swinub", "piloswine", "mamoswine",
            "heatran", "lillipup", "herdier", "stoutland", "purrloin", "liepard", "blitzle", "zebstrika",
            "deerling", "sawsbuck", "cobalion", "terrakion", "virizion", "keldeo", "fennekin", "litleo", "pyroar",
            "skiddo", "gogoat", "furfrou", "espurr", "xerneas", "litten", "torracat", "rockruff", "lycanroc",
            "mudbray", "mudsdale", "solgaleo", "yamper", "boltund", "wooloo", "dubwool", "nickit", "thievul",
            "zacian", "zamazenta", "glastrier", "spectrier", "wyrdeer", "sprigatito", "lechonk", "oinkologne",
            "fidough", "dachsbun", "maschiff", "mabosstiff", "greavard", "houndstone", "clodsire", "cyclizar",
            "koraidon", "miraidon", "chienpao", "tinglu", "wochien", "gougingfire", "ragingbolt", "ironboulder",
            "ironcrown", "ironleaves", "tauros", "miltank", "mareep", "girafarig", "farigiraf", "zorua"
    );

    private final Class<?> pokemonEntityClass;
    private final Method entityGetPokemon;
    private final Method entitySetPokemon;
    private final Method entityGetSpeciesAccessor;
    private final Method entityGetAspectsAccessor;
    private final Method entityGetScaleAccessor;
    private final Method entityGetHideLabelAccessor;
    private final Method entityGetShouldRenderNameAccessor;
    private final @Nullable Method entityGetNicknameVisibleAccessor;
    private final Method entityGetMovingAccessor;
    private final Method entityGetPoseTypeAccessor;
    private final @Nullable Method entityGetBeamModeAccessor;
    private final @Nullable Method entityGetDyingAccessor;
    private final Method entityGetDelegate;
    private final @Nullable Method entitySetEnablePoseRecalc;
    private final @Nullable Method entitySetBehaviourFlag;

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
    private final @Nullable Object poseGlide;
    private final Object poseSleep;
    private final @Nullable Object flagFlying;
    private final @Nullable Object flagLooking;
    private final @Nullable Method delegateUpdateAge;
    private final @Nullable Method delegateUpdatePartialTicks;
    private final @Nullable Method delegateSetCurrentAspects;
    private final @Nullable Method delegateIncrementAge;
    private final @Nullable Method delegateGetAnimationSeconds;
    private final @Nullable Method delegateGetPrimaryAnimation;
    private final @Nullable Method delegateSetPrimaryAnimation;
    private final @Nullable Method delegateGetCurrentEntity;
    private final @Nullable Method delegateInitialize;
    private final @Nullable Method delegateGetCurrentModel;
    private final @Nullable Method delegateGetCurrentPose;
    private final @Nullable Method delegateSetPoseToFirstSuitable;
    private final @Nullable Method posableModelGetPose;
    private final @Nullable Method posableModelGetFirstSuitablePose;
    private final @Nullable Method poseGetName;
    private final @Nullable Method primaryAnimGetStarted;
    private final @Nullable Method primaryAnimGetDuration;
    private final @Nullable Method primaryAnimIsTransition;
    private final @Nullable Method primaryAnimGetAfterAction;
    private final @Nullable Object kotlinUnitInstance;
    private final @Nullable Method delegateTick;

    private final Map<LivingEntity, CachedClientPokemon> clientCache = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<LivingEntity, Integer> lastTickedMap = Collections.synchronizedMap(new WeakHashMap<>());
    private final Set<String> warnedKeys = ConcurrentHashMap.newKeySet();

    private record CachedClientPokemon(String key, String speciesId, Object pokemon, Set<String> aspects, float scaleModifier) {}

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
        Method updatePartialMethod = null;
        Method setAspectsMethod = null;
        Method incrementAgeMethod = null;
        Method getAnimationSecondsMethod = null;
        Method getPrimaryAnimMethod = null;
        Method setPrimaryAnimMethod = null;
        Method getCurrentEntityMethod = null;
        Method initializeDelegateMethod = null;
        Method getCurrentModelMethod = null;
        Method getCurrentPoseMethod = null;
        Method setPoseToFirstSuitableMethod = null;
        Method modelGetPoseMethod = null;
        Method modelGetFirstSuitablePoseMethod = null;
        Method getPoseNameMethod = null;
        Method animGetStartedMethod = null;
        Method animGetDurationMethod = null;
        Method animIsTransitionMethod = null;
        Method animGetAfterActionMethod = null;
        Object unitInstanceObj = null;
        Method tickMethod = null;
        try {
            Class<?> posableStateClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableState");
            updateAgeMethod = findOptionalMethod(posableStateClass, "updateAge", int.class);
            updatePartialMethod = findOptionalMethod(posableStateClass, "updatePartialTicks", float.class);
            setAspectsMethod = findOptionalMethod(posableStateClass, "setCurrentAspects", Set.class);
            incrementAgeMethod = findOptionalMethod(posableStateClass, "incrementAge", Entity.class);
            getAnimationSecondsMethod = findOptionalMethod(posableStateClass, "getAnimationSeconds");
            getPrimaryAnimMethod = findOptionalMethod(posableStateClass, "getPrimaryAnimation");
            getCurrentModelMethod = findOptionalMethod(posableStateClass, "getCurrentModel");
            getCurrentPoseMethod = findOptionalMethod(posableStateClass, "getCurrentPose");
            setPoseToFirstSuitableMethod = findOptionalMethod(posableStateClass, "setPoseToFirstSuitable", poseTypeClass);
            try {
                Class<?> posableModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableModel");
                modelGetPoseMethod = findOptionalMethod(posableModelClass, "getPose", poseTypeClass);
                modelGetFirstSuitablePoseMethod = findOptionalMethod(posableModelClass, "getFirstSuitablePose", posableStateClass, poseTypeClass);
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("Cobblemon PosableModel methods not available", ex);
            }
            try {
                Class<?> poseClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose");
                getPoseNameMethod = findOptionalMethod(poseClass, "getPoseName");
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("Cobblemon Pose methods not available", ex);
            }
            try {
                Class<?> primaryAnimClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation");
                setPrimaryAnimMethod = findOptionalMethod(posableStateClass, "setPrimaryAnimation", primaryAnimClass);
                animGetStartedMethod = findOptionalMethod(primaryAnimClass, "getStarted");
                animGetDurationMethod = findOptionalMethod(primaryAnimClass, "getDuration");
                animIsTransitionMethod = findOptionalMethod(primaryAnimClass, "isTransition");
                animGetAfterActionMethod = findOptionalMethod(primaryAnimClass, "getAfterAction");
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("Cobblemon PrimaryAnimation methods not available", ex);
            }
            try {
                unitInstanceObj = Class.forName("kotlin.Unit").getField("INSTANCE").get(null);
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("kotlin.Unit.INSTANCE not available", ex);
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon PosableState methods not available", ex);
        }
        try {
            Class<?> clientDelegateClass = Class.forName("com.cobblemon.mod.common.client.entity.PokemonClientDelegate");
            tickMethod = findOptionalMethod(clientDelegateClass, "tick", pokemonEntityClass);
            getCurrentEntityMethod = findOptionalMethod(clientDelegateClass, "getCurrentEntity");
            initializeDelegateMethod = findOptionalMethod(clientDelegateClass, "initialize", pokemonEntityClass);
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
        this.entityGetNicknameVisibleAccessor = findOptionalMethod(pokemonEntityClass, "getNICKNAME_VISIBLE");
        this.entityGetMovingAccessor = pokemonEntityClass.getMethod("getMOVING");
        this.entityGetPoseTypeAccessor = pokemonEntityClass.getMethod("getPOSE_TYPE");
        this.entityGetBeamModeAccessor = findOptionalMethod(pokemonEntityClass, "getBEAM_MODE");
        this.entityGetDyingAccessor = findOptionalMethod(pokemonEntityClass, "getDYING_EFFECTS_STARTED");
        this.entityGetDelegate = pokemonEntityClass.getMethod("getDelegate");
        this.entitySetEnablePoseRecalc = findOptionalMethod(pokemonEntityClass, "setEnablePoseTypeRecalculation", boolean.class);

        Method setFlagMethod = null;
        Object flyingFlagObj = null;
        Object lookingFlagObj = null;
        try {
            Class<?> flagClass = Class.forName("com.cobblemon.mod.common.entity.pokemon.PokemonBehaviourFlag");
            setFlagMethod = pokemonEntityClass.getMethod("setBehaviourFlag", flagClass, boolean.class);
            flyingFlagObj = flagClass.getField("FLYING").get(null);
            lookingFlagObj = flagClass.getField("LOOKING").get(null);
        } catch (Throwable ignored) {
        }
        this.entitySetBehaviourFlag = setFlagMethod;
        this.flagFlying = flyingFlagObj;
        this.flagLooking = lookingFlagObj;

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
        this.poseGlide = findOptionalStaticField(poseTypeClass, "GLIDE", this.poseFly);
        this.poseSleep = poseTypeClass.getField("SLEEP").get(null);
        this.delegateUpdateAge = updateAgeMethod;
        this.delegateUpdatePartialTicks = updatePartialMethod;
        this.delegateSetCurrentAspects = setAspectsMethod;
        this.delegateIncrementAge = incrementAgeMethod;
        this.delegateGetAnimationSeconds = getAnimationSecondsMethod;
        this.delegateGetPrimaryAnimation = getPrimaryAnimMethod;
        this.delegateSetPrimaryAnimation = setPrimaryAnimMethod;
        this.delegateGetCurrentEntity = getCurrentEntityMethod;
        this.delegateInitialize = initializeDelegateMethod;
        this.delegateGetCurrentModel = getCurrentModelMethod;
        this.delegateGetCurrentPose = getCurrentPoseMethod;
        this.delegateSetPoseToFirstSuitable = setPoseToFirstSuitableMethod;
        this.posableModelGetPose = modelGetPoseMethod;
        this.posableModelGetFirstSuitablePose = modelGetFirstSuitablePoseMethod;
        this.poseGetName = getPoseNameMethod;
        this.primaryAnimGetStarted = animGetStartedMethod;
        this.primaryAnimGetDuration = animGetDurationMethod;
        this.primaryAnimIsTransition = animIsTransitionMethod;
        this.primaryAnimGetAfterAction = animGetAfterActionMethod;
        this.kotlinUnitInstance = unitInstanceObj;
        this.delegateTick = tickMethod;

        java.util.ArrayList<Object> extractors = new java.util.ArrayList<>();
        extractors.add(extractorClass.getField("SPECIES").get(null));
        extractors.add(extractorClass.getField("FORM").get(null));
        extractors.add(extractorClass.getField("SHINY").get(null));
        extractors.add(extractorClass.getField("ASPECTS").get(null));
        Object genderExt = findOptionalStaticField(extractorClass, "GENDER", null);
        if (genderExt != null) {
            extractors.add(genderExt);
        }
        this.visualExtractors = List.copyOf(extractors);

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

    private static @Nullable Method findOptionalMethod(Class<?> owner, String name, Class<?>... params) {
        try {
            return owner.getMethod(name, params);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static @Nullable Object findOptionalStaticField(Class<?> owner, String name, @Nullable Object fallback) {
        try {
            return owner.getField(name).get(null);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public record SpeciesEntry(Identifier speciesId, String speciesKey, String displayName) {}

    public static List<SpeciesEntry> listImplementedSpecies() {
        if (!FabricLoader.getInstance().isModLoaded("cobblemon")) {
            return List.of();
        }
        try {
            Class<?> registryClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Object instance = null;
            try {
                instance = registryClass.getField("INSTANCE").get(null);
            } catch (Throwable ignored) {
            }
            Method listMethod = findOptionalMethod(registryClass, "getImplemented");
            if (listMethod == null) {
                listMethod = findOptionalMethod(registryClass, "getSpecies");
            }
            if (listMethod == null) {
                return List.of();
            }
            Object raw = listMethod.invoke(java.lang.reflect.Modifier.isStatic(listMethod.getModifiers()) ? null : instance);
            if (!(raw instanceof Iterable<?> iterable)) {
                return List.of();
            }
            Class<?> speciesClass = Class.forName("com.cobblemon.mod.common.pokemon.Species");
            Method getResId = speciesClass.getMethod("getResourceIdentifier");
            Method getName = speciesClass.getMethod("getName");
            Method getTranslated = findOptionalMethod(speciesClass, "getTranslatedName");
            java.util.ArrayList<SpeciesEntry> result = new java.util.ArrayList<>();
            for (Object species : iterable) {
                if (species == null) {
                    continue;
                }
                Object idObj = getResId.invoke(species);
                if (!(idObj instanceof Identifier speciesId)) {
                    continue;
                }
                String display = null;
                if (getTranslated != null) {
                    Object tr = getTranslated.invoke(species);
                    if (tr instanceof Component comp) {
                        String s = comp.getString();
                        if (s != null && !s.isBlank() && !s.startsWith("cobblemon.species.")) {
                            display = s;
                        }
                    }
                }
                if (display == null) {
                    Object rawName = getName.invoke(species);
                    if (rawName instanceof String s && !s.isBlank()) {
                        display = s;
                    } else {
                        display = prettifyToken(speciesId.getPath());
                    }
                }
                result.add(new SpeciesEntry(speciesId, speciesId.getPath(), display));
            }
            result.sort(java.util.Comparator.comparing(SpeciesEntry::displayName, String.CASE_INSENSITIVE_ORDER));
            return List.copyOf(result);
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Failed to list Cobblemon species", t);
            return List.of();
        }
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
            Object rawScale = pokemonGetScaleModifier.invoke(pokemon);
            if (rawScale instanceof Float f && f > 0.05f) {
                tag.putFloat(KEY_SCALE_MODIFIER, Math.max(0.5f, Math.min(2.0f, f)));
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
        float scaleMod = 1.0f;
        if (extraData != null && extraData.contains(KEY_SCALE_MODIFIER)) {
            float raw = extraData.getFloatOr(KEY_SCALE_MODIFIER, 1.0f);
            if (raw > 0.05f) {
                scaleMod = Math.max(0.5f, Math.min(2.0f, raw));
            }
        }
        try {
            Object props = propsParse.invoke(propsCompanion, propsString);
            Object createdPokemon = propsCreate.invoke(props);
            if (createdPokemon != null) {
                pokemonSetScaleModifier.invoke(createdPokemon, scaleMod);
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
                entity.getEntityData().set(scaleAccessor, scaleMod);
                if (level != null && level.isClientSide()) {
                    if (speciesAccessor != null) {
                        entity.onSyncedDataUpdated(speciesAccessor);
                    }
                    if (aspectsAccessor != null) {
                        entity.onSyncedDataUpdated(aspectsAccessor);
                    }
                    applyDelegateAspects(entity, aspects);
                }
                entity.refreshDimensions();
            }
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Failed to apply Cobblemon properties '{}'", propsString, t);
        }
    }

    @Override
    public void syncClientShape(Level level, LivingEntity entity, String variant, CompoundTag extraData) {
        syncClientShape(level, entity, null, variant, extraData, 1.0f);
    }

    @Override
    public void syncClientShape(Level level, LivingEntity entity, @Nullable LivingEntity sourcePlayer, String variant, CompoundTag extraData) {
        syncClientShape(level, entity, sourcePlayer, variant, extraData, 1.0f);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void syncClientShape(Level level, LivingEntity entity, @Nullable LivingEntity sourcePlayer, String variant, CompoundTag extraData, float partialTicks) {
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
        float scaleMod = 1.0f;
        if (extraData != null && extraData.contains(KEY_SCALE_MODIFIER)) {
            float raw = extraData.getFloatOr(KEY_SCALE_MODIFIER, 1.0f);
            if (raw > 0.05f) {
                scaleMod = Math.max(0.5f, Math.min(2.0f, raw));
            }
        }
        try {
            if (!propsString.isBlank()) {
                EntityDataAccessor<String> speciesAccessor = (EntityDataAccessor<String>) entityGetSpeciesAccessor.invoke(null);
                EntityDataAccessor<Set<String>> aspectsAccessor = (EntityDataAccessor<Set<String>>) entityGetAspectsAccessor.invoke(null);
                EntityDataAccessor<Float> scaleAccessor = (EntityDataAccessor<Float>) entityGetScaleAccessor.invoke(null);

                CachedClientPokemon cached = clientCache.get(entity);
                if (cached == null || !cached.key().equals(propsString) || Math.abs(cached.scaleModifier() - scaleMod) > 0.001f) {
                    Object props = propsParse.invoke(propsCompanion, propsString);
                    Object createdPokemon = propsCreate.invoke(props);
                    Object desiredSpecies = lookupSpecies(propsString, extraData);
                    if (createdPokemon != null && desiredSpecies != null) {
                        Object createdSpecies = pokemonGetSpecies.invoke(createdPokemon);
                        if (!desiredSpecies.equals(createdSpecies)) {
                            Identifier desiredId = (Identifier) speciesGetResourceId.invoke(desiredSpecies);
                            String fallbackProps = desiredId != null ? desiredId.getPath() : extractSpeciesToken(propsString);
                            if (isShinyVariant(propsString)) {
                                fallbackProps = fallbackProps + " shiny";
                            }
                            Object fallbackParsed = propsParse.invoke(propsCompanion, fallbackProps);
                            Object fallbackCreated = propsCreate.invoke(fallbackParsed);
                            if (fallbackCreated != null) {
                                props = fallbackParsed;
                                createdPokemon = fallbackCreated;
                            }
                        }
                    }
                    if (createdPokemon != null) {
                        try {
                            pokemonSetScaleModifier.invoke(createdPokemon, scaleMod);
                        } catch (Throwable ignored) {
                        }
                        try {
                            entitySetPokemon.invoke(entity, createdPokemon);
                        } catch (Throwable ignored) {
                        }
                        try {
                            propsApplyEntity.invoke(props, entity);
                        } catch (Throwable ignored) {
                        }
                        String speciesIdStr = "";
                        Object species = pokemonGetSpecies.invoke(createdPokemon);
                        if (species == null) {
                            species = desiredSpecies;
                        }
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
                        entity.getEntityData().set(scaleAccessor, scaleMod);
                        cached = new CachedClientPokemon(propsString, speciesIdStr, createdPokemon, aspects, scaleMod);
                        clientCache.put(entity, cached);
                        if (level != null && level.isClientSide()) {
                            try {
                                if (!speciesIdStr.isEmpty()) {
                                    entity.onSyncedDataUpdated(speciesAccessor);
                                }
                                if (aspects != null) {
                                    entity.onSyncedDataUpdated(aspectsAccessor);
                                }
                                applyDelegateAspects(entity, aspects);
                            } catch (Throwable ignored) {
                            }
                        }
                        try {
                            entity.refreshDimensions();
                        } catch (Throwable ignored) {
                        }
                    }
                } else {
                    try {
                        Object currentPokemon = entityGetPokemon.invoke(entity);
                        if (currentPokemon != cached.pokemon()) {
                            entitySetPokemon.invoke(entity, cached.pokemon());
                        }
                    } catch (Throwable ignored) {
                    }
                    String currentSpecies = entity.getEntityData().get(speciesAccessor);
                    if (!cached.speciesId().isEmpty() && !cached.speciesId().equals(currentSpecies)) {
                        entity.getEntityData().set(speciesAccessor, cached.speciesId());
                        if (level != null && level.isClientSide()) {
                            try {
                                entity.onSyncedDataUpdated(speciesAccessor);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    if (cached.aspects() != null) {
                        Set<String> currentAspects = entity.getEntityData().get(aspectsAccessor);
                        if (!cached.aspects().equals(currentAspects)) {
                            entity.getEntityData().set(aspectsAccessor, cached.aspects());
                            if (level != null && level.isClientSide()) {
                                try {
                                    entity.onSyncedDataUpdated(aspectsAccessor);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                        applyDelegateAspects(entity, cached.aspects());
                    }
                    Float currentScale = entity.getEntityData().get(scaleAccessor);
                    if (currentScale == null || Math.abs(currentScale - cached.scaleModifier()) > 0.001f) {
                        entity.getEntityData().set(scaleAccessor, cached.scaleModifier());
                    }
                }
            }
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Cobblemon species sync failed for '{}': {}", propsString, t.getMessage());
        }

        syncDisplayFlags(entity);

        if (sourcePlayer != null) {
            syncClientDelegate(entity, sourcePlayer, partialTicks);
            syncMotionPose(level, entity, sourcePlayer, partialTicks);
        }
    }

    @SuppressWarnings("unchecked")
    private void syncDisplayFlags(LivingEntity entity) {
        try {
            if (entitySetEnablePoseRecalc != null) {
                entitySetEnablePoseRecalc.invoke(entity, false);
            }
        } catch (Throwable ignored) {
        }
        try {
            EntityDataAccessor<Boolean> hideLabelAccessor = (EntityDataAccessor<Boolean>) entityGetHideLabelAccessor.invoke(null);
            if (!Boolean.TRUE.equals(entity.getEntityData().get(hideLabelAccessor))) {
                entity.getEntityData().set(hideLabelAccessor, true);
            }
        } catch (Throwable ignored) {
        }
        try {
            EntityDataAccessor<Boolean> renderNameAccessor = (EntityDataAccessor<Boolean>) entityGetShouldRenderNameAccessor.invoke(null);
            if (Boolean.TRUE.equals(entity.getEntityData().get(renderNameAccessor))) {
                entity.getEntityData().set(renderNameAccessor, false);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (entityGetNicknameVisibleAccessor != null) {
                EntityDataAccessor<Boolean> nickVisAccessor = (EntityDataAccessor<Boolean>) entityGetNicknameVisibleAccessor.invoke(null);
                if (Boolean.TRUE.equals(entity.getEntityData().get(nickVisAccessor))) {
                    entity.getEntityData().set(nickVisAccessor, false);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (entityGetBeamModeAccessor != null) {
                EntityDataAccessor<Byte> beamAccessor = (EntityDataAccessor<Byte>) entityGetBeamModeAccessor.invoke(null);
                Byte beamMode = entity.getEntityData().get(beamAccessor);
                if (beamMode != null && beamMode != 0) {
                    entity.getEntityData().set(beamAccessor, (byte) 0);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private void syncMotionPose(Level level, LivingEntity entity, LivingEntity sourcePlayer, float partialTicks) {
        try {
            if (entityGetDyingAccessor != null) {
                EntityDataAccessor<Boolean> dyingAccessor = (EntityDataAccessor<Boolean>) entityGetDyingAccessor.invoke(null);
                boolean dead = sourcePlayer.isDeadOrDying();
                if (!Boolean.valueOf(dead).equals(entity.getEntityData().get(dyingAccessor))) {
                    entity.getEntityData().set(dyingAccessor, dead);
                }
            }
        } catch (Throwable ignored) {
        }

        float pt = Math.max(0.0f, Math.min(1.0f, partialTicks));
        double dx = sourcePlayer.getX() - sourcePlayer.xo;
        double dz = sourcePlayer.getZ() - sourcePlayer.zo;
        boolean creativeAirborne = !sourcePlayer.onGround()
                && (sourcePlayer instanceof Player p && p.getAbilities().flying);
        Object delegate = null;
        Object currentModel = null;
        try {
            delegate = entityGetDelegate.invoke(entity);
            if (delegate != null && delegateGetCurrentModel != null
                    && delegateGetCurrentModel.getDeclaringClass().isInstance(delegate)) {
                currentModel = delegateGetCurrentModel.invoke(delegate);
            }
        } catch (Throwable ignored) {
        }
        final Object resolvedModel = currentModel;

        CobblemonMotionPose.Resolution resolution = CobblemonMotionPose.resolve(
                new CobblemonMotionPose.MotionSnapshot(
                        sourcePlayer.isSleeping(),
                        sourcePlayer.isInWater(),
                        sourcePlayer.isFallFlying(),
                        creativeAirborne,
                        dx * dx + dz * dz,
                        sourcePlayer.getDeltaMovement().horizontalDistanceSqr(),
                        Math.max(sourcePlayer.walkAnimation.speed(), sourcePlayer.walkAnimation.speed(pt))
                )
        );
        CobblemonMotionPose effectivePose = CobblemonMotionPose.resolveSupported(
                resolution.pose(),
                candidate -> isPoseSupported(entity, resolvedModel, candidate)
        );
        Object targetPose = toCobblemonPose(effectivePose);
        boolean effectiveFlying = resolution.flying()
                && (effectivePose == CobblemonMotionPose.FLY
                || effectivePose == CobblemonMotionPose.HOVER
                || effectivePose == CobblemonMotionPose.GLIDE);

        try {
            EntityDataAccessor<Boolean> movingAccessor = (EntityDataAccessor<Boolean>) entityGetMovingAccessor.invoke(null);
            if (!Boolean.valueOf(resolution.moving()).equals(entity.getEntityData().get(movingAccessor))) {
                entity.getEntityData().set(movingAccessor, resolution.moving());
            }
        } catch (Throwable t) {
            warnOnce("sync_moving_flag", "Cobblemon moving flag sync failed", t);
        }

        try {
            EntityDataAccessor<Object> poseAccessor = (EntityDataAccessor<Object>) entityGetPoseTypeAccessor.invoke(null);
            if (targetPose != null && targetPose != entity.getEntityData().get(poseAccessor)) {
                entity.getEntityData().set(poseAccessor, targetPose);
            }
        } catch (Throwable t) {
            warnOnce("sync_pose_type", "Cobblemon pose type sync failed", t);
        }

        applyImmediateLocomotionPose(delegate, resolvedModel, targetPose);

        try {
            if (entitySetBehaviourFlag != null) {
                if (flagFlying != null) {
                    entitySetBehaviourFlag.invoke(entity, flagFlying, effectiveFlying);
                }
                if (flagLooking != null) {
                    float headDelta = Math.abs(net.minecraft.util.Mth.wrapDegrees(sourcePlayer.yHeadRot - sourcePlayer.yBodyRot));
                    entitySetBehaviourFlag.invoke(entity, flagLooking, headDelta > 8.0f);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean isPoseSupported(LivingEntity entity, @Nullable Object currentModel, CobblemonMotionPose candidate) {
        if (currentModel != null && posableModelGetPose != null
                && posableModelGetPose.getDeclaringClass().isInstance(currentModel)) {
            Object cobblePose = toCobblemonPose(candidate);
            if (cobblePose == null) {
                return false;
            }
            try {
                return posableModelGetPose.invoke(currentModel, cobblePose) != null;
            } catch (Throwable ignored) {
                return false;
            }
        }
        return switch (candidate) {
            case FLY, HOVER, GLIDE -> canFormFly(entity);
            case STAND, WALK, SWIM, FLOAT, SLEEP -> true;
        };
    }

    private boolean canFormFly(LivingEntity entity) {
        try {
            Object pokemon = entityGetPokemon.invoke(entity);
            if (pokemon == null) {
                return false;
            }
            Object form = pokemonGetForm.invoke(pokemon);
            if (form == null) {
                return false;
            }
            Object behaviour = formGetBehaviour.invoke(form);
            if (behaviour == null) {
                return false;
            }
            Object moving = behaviourGetMoving.invoke(behaviour);
            if (moving == null) {
                return false;
            }
            Object fly = movingGetFly.invoke(moving);
            return fly != null && Boolean.TRUE.equals(flyGetCanFly.invoke(fly));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void applyImmediateLocomotionPose(@Nullable Object delegate, @Nullable Object currentModel, @Nullable Object targetPose) {
        if (delegate == null || currentModel == null || targetPose == null
                || delegateSetPoseToFirstSuitable == null
                || !delegateSetPoseToFirstSuitable.getDeclaringClass().isInstance(delegate)) {
            return;
        }
        try {
            Object primary = (delegateGetPrimaryAnimation != null
                    && delegateGetPrimaryAnimation.getDeclaringClass().isInstance(delegate))
                    ? delegateGetPrimaryAnimation.invoke(delegate)
                    : null;
            if (primary != null && !isTransitionPrimaryAnimation(primary)) {
                return;
            }
            String desiredPoseName = null;
            if (posableModelGetFirstSuitablePose != null && poseGetName != null
                    && posableModelGetFirstSuitablePose.getDeclaringClass().isInstance(currentModel)) {
                Object suitable = posableModelGetFirstSuitablePose.invoke(currentModel, delegate, targetPose);
                if (suitable != null && poseGetName.getDeclaringClass().isInstance(suitable)) {
                    Object nameObj = poseGetName.invoke(suitable);
                    if (nameObj instanceof String s) {
                        desiredPoseName = s;
                    }
                }
            }
            String currentPoseName = null;
            if (delegateGetCurrentPose != null && delegateGetCurrentPose.getDeclaringClass().isInstance(delegate)) {
                Object curObj = delegateGetCurrentPose.invoke(delegate);
                if (curObj instanceof String s) {
                    currentPoseName = s;
                }
            }
            if (desiredPoseName != null && !desiredPoseName.equals(currentPoseName)) {
                if (primary != null && delegateSetPrimaryAnimation != null
                        && delegateSetPrimaryAnimation.getDeclaringClass().isInstance(delegate)) {
                    delegateSetPrimaryAnimation.invoke(delegate, new Object[]{null});
                }
                delegateSetPoseToFirstSuitable.invoke(delegate, targetPose);
            } else if (primary != null && delegateSetPrimaryAnimation != null
                    && delegateSetPrimaryAnimation.getDeclaringClass().isInstance(delegate)) {
                delegateSetPrimaryAnimation.invoke(delegate, new Object[]{null});
            }
        } catch (Throwable t) {
            warnOnce("delegate_immediate_pose", "Cobblemon immediate locomotion pose switch failed", t);
        }
    }

    private boolean isTransitionPrimaryAnimation(Object primary) {
        if (primaryAnimIsTransition == null || !primaryAnimIsTransition.getDeclaringClass().isInstance(primary)) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(primaryAnimIsTransition.invoke(primary));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private void invokePrimaryAfterAction(Object primary) {
        if (primary == null || primaryAnimGetAfterAction == null
                || !primaryAnimGetAfterAction.getDeclaringClass().isInstance(primary)) {
            return;
        }
        try {
            Object consumerObj = primaryAnimGetAfterAction.invoke(primary);
            if (consumerObj instanceof Consumer<?> rawConsumer) {
                ((Consumer<Object>) rawConsumer).accept(kotlinUnitInstance);
            }
        } catch (Throwable t) {
            warnOnce("delegate_primary_after_action", "Cobblemon primary animation afterAction failed", t);
        }
    }

    private Object toCobblemonPose(CobblemonMotionPose pose) {
        return switch (pose) {
            case STAND -> poseStand;
            case WALK -> poseWalk;
            case SWIM -> poseSwim;
            case FLOAT -> poseFloat;
            case FLY -> poseFly;
            case HOVER -> poseHover;
            case GLIDE -> poseGlide != null ? poseGlide : poseFly;
            case SLEEP -> poseSleep;
        };
    }

    private void syncClientDelegate(LivingEntity entity, LivingEntity sourcePlayer, float partialTicks) {
        try {
            Object delegate = entityGetDelegate.invoke(entity);
            if (delegate == null) {
                return;
            }
            if (delegateGetCurrentEntity != null && delegateInitialize != null
                    && delegateGetCurrentEntity.getDeclaringClass().isInstance(delegate)
                    && delegateInitialize.getDeclaringClass().isInstance(delegate)) {
                boolean needsInit;
                try {
                    needsInit = delegateGetCurrentEntity.invoke(delegate) == null;
                } catch (Throwable ignored) {
                    needsInit = true;
                }
                if (needsInit) {
                    try {
                        delegateInitialize.invoke(delegate, entity);
                    } catch (Throwable t) {
                        warnOnce("delegate_init", "Cobblemon delegate.initialize failed", t);
                    }
                }
            }
            float clampedPt = Math.max(0.0f, Math.min(1.0f, partialTicks));
            Integer prevTick = lastTickedMap.get(entity);
            if (prevTick == null || prevTick != sourcePlayer.tickCount) {
                lastTickedMap.put(entity, sourcePlayer.tickCount);
                invokeUpdatePartialTicks(delegate, 0.0f);
                boolean ticked = false;
                if (delegateIncrementAge != null && delegateIncrementAge.getDeclaringClass().isInstance(delegate)) {
                    try {
                        delegateIncrementAge.invoke(delegate, entity);
                        ticked = true;
                    } catch (Throwable t) {
                        warnOnce("delegate_increment_age", "Cobblemon PosableState.incrementAge failed", t);
                    }
                }
                if (!ticked && delegateTick != null && delegateTick.getDeclaringClass().isInstance(delegate)) {
                    try {
                        delegateTick.invoke(delegate, entity);
                        ticked = true;
                    } catch (Throwable t) {
                        warnOnce("delegate_tick", "Cobblemon delegate.tick failed", t);
                    }
                }
                if (!ticked && delegateUpdateAge != null && delegateUpdateAge.getDeclaringClass().isInstance(delegate)) {
                    try {
                        delegateUpdateAge.invoke(delegate, sourcePlayer.tickCount);
                    } catch (Throwable t) {
                        warnOnce("delegate_update_age", "Cobblemon delegate.updateAge failed", t);
                    }
                }
                clearStuckPrimaryAnimation(delegate);
            }
            invokeUpdatePartialTicks(delegate, clampedPt);
        } catch (Throwable t) {
            warnOnce("delegate_sync", "Cobblemon delegate sync failed", t);
        }
    }

    private void invokeUpdatePartialTicks(Object delegate, float partialTicks) {
        if (delegateUpdatePartialTicks == null || !delegateUpdatePartialTicks.getDeclaringClass().isInstance(delegate)) {
            return;
        }
        try {
            delegateUpdatePartialTicks.invoke(delegate, partialTicks);
        } catch (Throwable t) {
            warnOnce("delegate_partial_ticks", "Cobblemon delegate.updatePartialTicks failed", t);
        }
    }

    private void clearStuckPrimaryAnimation(Object delegate) {
        if (delegateGetPrimaryAnimation == null
                || delegateSetPrimaryAnimation == null
                || delegateGetAnimationSeconds == null
                || primaryAnimGetStarted == null
                || primaryAnimGetDuration == null
                || !delegateGetPrimaryAnimation.getDeclaringClass().isInstance(delegate)) {
            return;
        }
        try {
            Object primary = delegateGetPrimaryAnimation.invoke(delegate);
            if (primary == null) {
                return;
            }
            float animSeconds = (Float) delegateGetAnimationSeconds.invoke(delegate);
            float started = (Float) primaryAnimGetStarted.invoke(primary);
            float duration = (Float) primaryAnimGetDuration.invoke(primary);
            if (!Float.isFinite(animSeconds) || !Float.isFinite(started) || !Float.isFinite(duration)
                    || started > animSeconds + 0.50f
                    || started + duration <= animSeconds) {
                invokePrimaryAfterAction(primary);
                delegateSetPrimaryAnimation.invoke(delegate, new Object[]{null});
            }
        } catch (Throwable t) {
            warnOnce("delegate_clear_primary", "Cobblemon primary animation expiry check failed", t);
        }
    }

    private void warnOnce(String key, String message, Throwable t) {
        if (warnedKeys.add(key)) {
            BioSpliceMod.LOGGER.warn("{}: {}", message, t.getMessage());
        }
    }

    private void applyDelegateAspects(LivingEntity entity, Set<String> aspects) {
        if (aspects == null || delegateSetCurrentAspects == null) {
            return;
        }
        try {
            Object delegate = entityGetDelegate.invoke(entity);
            if (delegate != null && delegateSetCurrentAspects.getDeclaringClass().isInstance(delegate)) {
                delegateSetCurrentAspects.invoke(delegate, aspects);
            }
        } catch (Throwable ignored) {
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
            if (behaviour != null) {
                Object moving = behaviourGetMoving.invoke(behaviour);
                if (moving != null) {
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
                }
            }
            Object species = pokemonGetSpecies.invoke(pokemon);
            if (species != null) {
                Object rawName = speciesGetName.invoke(species);
                if (rawName instanceof String name) {
                    String normalized = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                    if (QUADRUPED_POKEMON.contains(normalized)) {
                        return Optional.of(MobArchetype.QUADRUPED);
                    }
                }
            }
            Object hitbox = formGetHitbox.invoke(form);
            if (hitbox instanceof net.minecraft.world.entity.EntityDimensions dims) {
                if (dims.width() >= dims.height() * 1.05f) {
                    return Optional.of(MobArchetype.QUADRUPED);
                }
                return Optional.of(MobArchetype.BIPED);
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

    private @Nullable Object lookupSpecies(String variant, CompoundTag extraData) {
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

    private @Nullable String resolveSpeciesName(Object species) {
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
