package dev.biosplice.compat.cobblemon;

import org.jspecify.annotations.Nullable;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatAdapter;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.util.WeakIdentityCache;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class CobblemonCompatAdapter implements MobCompatAdapter {
    private sealed interface ReflectedValue permits ReflectedValue.Empty, ReflectedValue.Present {
        enum Empty implements ReflectedValue { INSTANCE }
        record Present(Object value) implements ReflectedValue {}

        static ReflectedValue of(@Nullable Object value) {
            return value == null ? Empty.INSTANCE : new Present(value);
        }

        default ReflectedValue call(Method method, Object... args) throws ReflectiveOperationException {
            return switch (this) {
                case Empty _ -> Empty.INSTANCE;
                case Present(Object v) -> of(method.invoke(v, args));
            };
        }

        default ReflectedValue callIfInstance(OptionalMethod binding, Object... args) throws ReflectiveOperationException {
            return switch (this) {
                case Empty _ -> Empty.INSTANCE;
                case Present(Object v) -> binding.invokeIfInstance(v, args);
            };
        }

        default ReflectedValue orElse(ReflectedValue fallback) {
            return this instanceof Present ? this : fallback;
        }

        default boolean isTrue() {
            return this instanceof Present(Object v) && Boolean.TRUE.equals(v);
        }
    }

    private sealed interface OptionalMethod permits OptionalMethod.Absent, OptionalMethod.Bound {
        enum Absent implements OptionalMethod { INSTANCE }
        record Bound(Method method) implements OptionalMethod {}

        static OptionalMethod find(Class<?> owner, String name, Class<?>... params) {
            try {
                return new Bound(owner.getMethod(name, params));
            } catch (Throwable ignored) {
                return Absent.INSTANCE;
            }
        }

        default boolean supports(Object target) {
            return this instanceof Bound(Method m) && m.getDeclaringClass().isInstance(target);
        }

        default ReflectedValue invokeIfInstance(Object target, Object... args) throws ReflectiveOperationException {
            if (this instanceof Bound(Method m) && m.getDeclaringClass().isInstance(target)) {
                return ReflectedValue.of(m.invoke(target, args));
            }
            return ReflectedValue.Empty.INSTANCE;
        }

        default ReflectedValue invokeStatic(Object... args) throws ReflectiveOperationException {
            if (this instanceof Bound(Method m)) {
                return CobblemonCompatAdapter.invokeStatic(m, args);
            }
            return ReflectedValue.Empty.INSTANCE;
        }
    }

    private sealed interface SpeciesName permits SpeciesName.Unknown, SpeciesName.Resolved {
        enum Unknown implements SpeciesName { INSTANCE }
        record Resolved(String text) implements SpeciesName {}
    }

    private sealed interface SyncedAspects permits SyncedAspects.Missing, SyncedAspects.Present {
        enum Missing implements SyncedAspects { INSTANCE }
        record Present(Set<String> aspects) implements SyncedAspects {}
    }

    private sealed interface PoseName permits PoseName.Unknown, PoseName.Named {
        enum Unknown implements PoseName { INSTANCE }
        record Named(String name) implements PoseName {}
    }

    private sealed interface CreatedPokemon permits CreatedPokemon.Failed, CreatedPokemon.Ready {
        enum Failed implements CreatedPokemon { INSTANCE }
        record Ready(Object pokemon, Object appliedProps) implements CreatedPokemon {}
    }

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
    private final OptionalMethod entityGetNicknameVisibleAccessor;
    private final Method entityGetMovingAccessor;
    private final Method entityGetPoseTypeAccessor;
    private final OptionalMethod entityGetBeamModeAccessor;
    private final OptionalMethod entityGetDyingAccessor;
    private final Method entityGetDelegate;
    private final OptionalMethod entitySetEnablePoseRecalc;
    private final OptionalMethod entitySetBehaviourFlag;

    private final Constructor<?> pokemonNoArgCtor;
    private final Method pokemonGetSpecies;
    private final Method pokemonSetSpecies;
    private final Method pokemonGetForm;
    private final Method pokemonGetShiny;
    private final OptionalMethod pokemonSetShiny;
    private final Method pokemonGetAspects;
    private final Method pokemonGetScaleModifier;
    private final Method pokemonSetScaleModifier;
    private final Method pokemonCreateProperties;
    private final OptionalMethod pokemonInitialize;
    private final OptionalMethod pokemonUpdateAspects;
    private final OptionalMethod pokemonSetClient;

    private final Object poseStand;
    private final Object poseWalk;
    private final Object poseSwim;
    private final Object poseFloat;
    private final Object poseFly;
    private final Object poseHover;
    private final Object poseGlide;
    private final Object poseSleep;
    private final ReflectedValue flagFlying;
    private final ReflectedValue flagLooking;
    private final OptionalMethod delegateUpdateAge;
    private final OptionalMethod delegateUpdatePartialTicks;
    private final OptionalMethod delegateSetCurrentAspects;
    private final OptionalMethod delegateIncrementAge;
    private final OptionalMethod delegateGetAnimationSeconds;
    private final OptionalMethod delegateGetPrimaryAnimation;
    private final OptionalMethod delegateSetPrimaryAnimation;
    private final OptionalMethod delegateGetCurrentEntity;
    private final OptionalMethod delegateInitialize;
    private final OptionalMethod delegateGetCurrentModel;
    private final OptionalMethod delegateGetCurrentPose;
    private final OptionalMethod delegateSetPoseToFirstSuitable;
    private final OptionalMethod posableModelGetPose;
    private final OptionalMethod posableModelGetFirstSuitablePose;
    private final OptionalMethod poseGetName;
    private final OptionalMethod primaryAnimGetStarted;
    private final OptionalMethod primaryAnimGetDuration;
    private final OptionalMethod primaryAnimIsTransition;
    private final OptionalMethod primaryAnimGetAfterAction;
    private final ReflectedValue kotlinUnitInstance;
    private final OptionalMethod delegateTick;

    private final WeakIdentityCache<LivingEntity, CachedClientPokemon> clientCache = new WeakIdentityCache<>();
    private final WeakIdentityCache<LivingEntity, Integer> lastTickedMap = new WeakIdentityCache<>();
    private final Set<String> warnedKeys = ConcurrentHashMap.newKeySet();

    private record CachedClientPokemon(String key, String speciesId, Object pokemon, SyncedAspects aspects, float scaleModifier) {}

    private final List<Object> visualExtractors;

    private final Object propsCompanion;
    private final Method propsParse;
    private final Method propsCreate;
    private final Method propsApplyPokemon;
    private final Method propsApplyEntity;
    private final Method propsAsString;
    private final OptionalMethod propsGetAspects;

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
    private final OptionalMethod formGetAspects;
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

        OptionalMethod updateAgeMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod updatePartialMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod setAspectsMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod incrementAgeMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod getAnimationSecondsMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod getPrimaryAnimMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod setPrimaryAnimMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod getCurrentEntityMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod initializeDelegateMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod getCurrentModelMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod getCurrentPoseMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod setPoseToFirstSuitableMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod modelGetPoseMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod modelGetFirstSuitablePoseMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod getPoseNameMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod animGetStartedMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod animGetDurationMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod animIsTransitionMethod = OptionalMethod.Absent.INSTANCE;
        OptionalMethod animGetAfterActionMethod = OptionalMethod.Absent.INSTANCE;
        ReflectedValue unitInstanceObj = ReflectedValue.Empty.INSTANCE;
        OptionalMethod tickMethod = OptionalMethod.Absent.INSTANCE;
        try {
            Class<?> posableStateClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableState");
            updateAgeMethod = OptionalMethod.find(posableStateClass, "updateAge", int.class);
            updatePartialMethod = OptionalMethod.find(posableStateClass, "updatePartialTicks", float.class);
            setAspectsMethod = OptionalMethod.find(posableStateClass, "setCurrentAspects", Set.class);
            incrementAgeMethod = OptionalMethod.find(posableStateClass, "incrementAge", Entity.class);
            getAnimationSecondsMethod = OptionalMethod.find(posableStateClass, "getAnimationSeconds");
            getPrimaryAnimMethod = OptionalMethod.find(posableStateClass, "getPrimaryAnimation");
            getCurrentModelMethod = OptionalMethod.find(posableStateClass, "getCurrentModel");
            getCurrentPoseMethod = OptionalMethod.find(posableStateClass, "getCurrentPose");
            setPoseToFirstSuitableMethod = OptionalMethod.find(posableStateClass, "setPoseToFirstSuitable", poseTypeClass);
            try {
                Class<?> posableModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableModel");
                modelGetPoseMethod = OptionalMethod.find(posableModelClass, "getPose", poseTypeClass);
                modelGetFirstSuitablePoseMethod = OptionalMethod.find(posableModelClass, "getFirstSuitablePose", posableStateClass, poseTypeClass);
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("Cobblemon PosableModel methods not available", ex);
            }
            try {
                Class<?> poseClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.pose.Pose");
                getPoseNameMethod = OptionalMethod.find(poseClass, "getPoseName");
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("Cobblemon Pose methods not available", ex);
            }
            try {
                Class<?> primaryAnimClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.animation.PrimaryAnimation");
                setPrimaryAnimMethod = OptionalMethod.find(posableStateClass, "setPrimaryAnimation", primaryAnimClass);
                animGetStartedMethod = OptionalMethod.find(primaryAnimClass, "getStarted");
                animGetDurationMethod = OptionalMethod.find(primaryAnimClass, "getDuration");
                animIsTransitionMethod = OptionalMethod.find(primaryAnimClass, "isTransition");
                animGetAfterActionMethod = OptionalMethod.find(primaryAnimClass, "getAfterAction");
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("Cobblemon PrimaryAnimation methods not available", ex);
            }
            try {
                unitInstanceObj = optionalStaticField(Class.forName("kotlin.Unit"), "INSTANCE");
            } catch (Throwable ex) {
                BioSpliceMod.LOGGER.debug("kotlin.Unit.INSTANCE not available", ex);
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon PosableState methods not available", ex);
        }
        try {
            Class<?> clientDelegateClass = Class.forName("com.cobblemon.mod.common.client.entity.PokemonClientDelegate");
            tickMethod = OptionalMethod.find(clientDelegateClass, "tick", pokemonEntityClass);
            getCurrentEntityMethod = OptionalMethod.find(clientDelegateClass, "getCurrentEntity");
            initializeDelegateMethod = OptionalMethod.find(clientDelegateClass, "initialize", pokemonEntityClass);
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon PokemonClientDelegate.tick lookup fallback", ex);
            try {
                Class<?> sideDelegateClass = Class.forName("com.cobblemon.mod.common.api.entity.EntitySideDelegate");
                for (Method m : sideDelegateClass.getMethods()) {
                    if ("tick".equals(m.getName()) && m.getParameterCount() == 1) {
                        tickMethod = new OptionalMethod.Bound(m);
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
        this.entityGetNicknameVisibleAccessor = OptionalMethod.find(pokemonEntityClass, "getNICKNAME_VISIBLE");
        this.entityGetMovingAccessor = pokemonEntityClass.getMethod("getMOVING");
        this.entityGetPoseTypeAccessor = pokemonEntityClass.getMethod("getPOSE_TYPE");
        this.entityGetBeamModeAccessor = OptionalMethod.find(pokemonEntityClass, "getBEAM_MODE");
        this.entityGetDyingAccessor = OptionalMethod.find(pokemonEntityClass, "getDYING_EFFECTS_STARTED");
        this.entityGetDelegate = pokemonEntityClass.getMethod("getDelegate");
        this.entitySetEnablePoseRecalc = OptionalMethod.find(pokemonEntityClass, "setEnablePoseTypeRecalculation", boolean.class);

        OptionalMethod setFlagMethod = OptionalMethod.Absent.INSTANCE;
        ReflectedValue flyingFlagObj = ReflectedValue.Empty.INSTANCE;
        ReflectedValue lookingFlagObj = ReflectedValue.Empty.INSTANCE;
        try {
            Class<?> flagClass = Class.forName("com.cobblemon.mod.common.entity.pokemon.PokemonBehaviourFlag");
            setFlagMethod = OptionalMethod.find(pokemonEntityClass, "setBehaviourFlag", flagClass, boolean.class);
            flyingFlagObj = optionalStaticField(flagClass, "FLYING");
            lookingFlagObj = optionalStaticField(flagClass, "LOOKING");
        } catch (Throwable ignored) {
        }
        this.entitySetBehaviourFlag = setFlagMethod;
        this.flagFlying = flyingFlagObj;
        this.flagLooking = lookingFlagObj;

        this.pokemonNoArgCtor = pokemonClass.getConstructor();
        this.pokemonGetSpecies = pokemonClass.getMethod("getSpecies");
        this.pokemonSetSpecies = pokemonClass.getMethod("setSpecies", speciesClass);
        this.pokemonGetForm = pokemonClass.getMethod("getForm");
        this.pokemonGetShiny = pokemonClass.getMethod("getShiny");
        this.pokemonSetShiny = OptionalMethod.find(pokemonClass, "setShiny", boolean.class);
        this.pokemonGetAspects = pokemonClass.getMethod("getAspects");
        this.pokemonGetScaleModifier = pokemonClass.getMethod("getScaleModifier");
        this.pokemonSetScaleModifier = pokemonClass.getMethod("setScaleModifier", float.class);
        this.pokemonCreateProperties = pokemonClass.getMethod("createPokemonProperties", List.class);
        this.pokemonInitialize = OptionalMethod.find(pokemonClass, "initialize");
        this.pokemonUpdateAspects = OptionalMethod.find(pokemonClass, "updateAspects");
        this.pokemonSetClient = OptionalMethod.find(pokemonClass, "setClient$com_cobblemon_mod_common", boolean.class);

        this.poseStand = requireStaticField(poseTypeClass, "STAND");
        this.poseWalk = requireStaticField(poseTypeClass, "WALK");
        this.poseSwim = requireStaticField(poseTypeClass, "SWIM");
        this.poseFloat = requireStaticField(poseTypeClass, "FLOAT");
        this.poseFly = requireStaticField(poseTypeClass, "FLY");
        this.poseHover = requireStaticField(poseTypeClass, "HOVER");
        this.poseGlide = switch (optionalStaticField(poseTypeClass, "GLIDE")) {
            case ReflectedValue.Present(Object v) -> v;
            case ReflectedValue.Empty _ -> this.poseFly;
        };
        this.poseSleep = requireStaticField(poseTypeClass, "SLEEP");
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
        extractors.add(requireStaticField(extractorClass, "SPECIES"));
        extractors.add(requireStaticField(extractorClass, "FORM"));
        extractors.add(requireStaticField(extractorClass, "SHINY"));
        extractors.add(requireStaticField(extractorClass, "ASPECTS"));
        if (optionalStaticField(extractorClass, "GENDER") instanceof ReflectedValue.Present(Object genderExt)) {
            extractors.add(genderExt);
        }
        this.visualExtractors = List.copyOf(extractors);

        this.propsCompanion = requireStaticField(propsClass, "Companion");
        this.propsParse = propsCompanionClass.getMethod("parse", String.class);
        this.propsCreate = propsClass.getMethod("create");
        this.propsApplyPokemon = propsClass.getMethod("apply", pokemonClass);
        this.propsApplyEntity = propsClass.getMethod("apply", pokemonEntityClass);
        this.propsAsString = propsClass.getMethod("asString", String.class);
        this.propsGetAspects = OptionalMethod.find(propsClass, "getAspects");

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
        this.formGetAspects = OptionalMethod.find(formClass, "getAspects");
        this.typeGetHue = typeClass.getMethod("getHue");
        this.behaviourGetMoving = behaviourClass.getMethod("getMoving");
        this.movingGetFly = movingClass.getMethod("getFly");
        this.movingGetSwim = movingClass.getMethod("getSwim");
        this.movingGetWalk = movingClass.getMethod("getWalk");
        this.flyGetCanFly = flyClass.getMethod("getCanFly");
        this.swimGetCanBreatheUnderwater = swimClass.getMethod("getCanBreatheUnderwater");
        this.walkGetCanWalk = walkClass.getMethod("getCanWalk");
    }

    private static Object requireStaticField(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getField(name);
        Object value = field.get(null);
        if (value == null) {
            throw new NoSuchFieldException(owner.getName() + "." + name + " evaluated to null");
        }
        return value;
    }

    private static ReflectedValue optionalStaticField(Class<?> owner, String name) {
        try {
            return ReflectedValue.of(owner.getField(name).get(null));
        } catch (Throwable ignored) {
            return ReflectedValue.Empty.INSTANCE;
        }
    }

    private static ReflectedValue invokeStatic(Method method, Object... args) throws ReflectiveOperationException {
        return ReflectedValue.of(method.invoke(null, args));
    }

    @SuppressWarnings("unchecked")
    private static <T> EntityDataAccessor<T> requireStaticAccessor(Method getter) throws ReflectiveOperationException {
        if (invokeStatic(getter) instanceof ReflectedValue.Present(Object acc)) {
            return (EntityDataAccessor<T>) acc;
        }
        throw new IllegalStateException("Missing EntityDataAccessor from " + getter.getName());
    }

    private static void invokeWithSingleNull(OptionalMethod binding, Object target) throws ReflectiveOperationException {
        if (binding instanceof OptionalMethod.Bound(Method m) && m.getDeclaringClass().isInstance(target)) {
            m.invoke(target, new Object[]{null});
        }
    }

    private static final CompoundTag EMPTY_TAG = new CompoundTag();

    private static CompoundTag safeTag(@Nullable CompoundTag tag) {
        return tag != null ? tag : EMPTY_TAG;
    }

    private static String resolvePropsString(String variant, @Nullable CompoundTag extraData) {
        CompoundTag tag = safeTag(extraData);
        String propsString = tag.contains(KEY_PROPS) ? tag.getStringOr(KEY_PROPS, "") : "";
        if (propsString.isBlank() && !variant.isBlank()) {
            propsString = variant.trim();
        }
        return propsString;
    }

    private static float resolveScaleModifier(@Nullable CompoundTag extraData) {
        CompoundTag tag = safeTag(extraData);
        if (tag.contains(KEY_SCALE_MODIFIER)) {
            float raw = tag.getFloatOr(KEY_SCALE_MODIFIER, 1.0f);
            if (raw > 0.05f) {
                return Math.max(0.5f, Math.min(2.0f, raw));
            }
        }
        return 1.0f;
    }

    public record SpeciesEntry(Identifier speciesId, String speciesKey, String displayName) {}

    public static List<SpeciesEntry> listImplementedSpecies() {
        if (!FabricLoader.getInstance().isModLoaded("cobblemon")) {
            return List.of();
        }
        try {
            Class<?> registryClass = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            ReflectedValue instance = optionalStaticField(registryClass, "INSTANCE");
            OptionalMethod listMethod = OptionalMethod.find(registryClass, "getImplemented");
            if (listMethod instanceof OptionalMethod.Absent) {
                listMethod = OptionalMethod.find(registryClass, "getSpecies");
            }
            if (!(listMethod instanceof OptionalMethod.Bound(Method lm))) {
                return List.of();
            }
            ReflectedValue raw = Modifier.isStatic(lm.getModifiers())
                    ? invokeStatic(lm)
                    : instance.call(lm);
            if (!(raw instanceof ReflectedValue.Present(Object rawObj)) || !(rawObj instanceof Iterable<?> iterable)) {
                return List.of();
            }
            Class<?> speciesClass = Class.forName("com.cobblemon.mod.common.pokemon.Species");
            Method getResId = speciesClass.getMethod("getResourceIdentifier");
            Method getName = speciesClass.getMethod("getName");
            OptionalMethod getTranslated = OptionalMethod.find(speciesClass, "getTranslatedName");
            java.util.ArrayList<SpeciesEntry> result = new java.util.ArrayList<>();
            for (Object species : iterable) {
                if (species == null) {
                    continue;
                }
                if (!(getResId.invoke(species) instanceof Identifier speciesId)) {
                    continue;
                }
                SpeciesName display = SpeciesName.Unknown.INSTANCE;
                if (getTranslated.invokeIfInstance(species) instanceof ReflectedValue.Present(Object tr)
                        && tr instanceof Component comp) {
                    String s = comp.getString();
                    if (!s.isBlank() && !s.startsWith("cobblemon.species.")) {
                        display = new SpeciesName.Resolved(s);
                    }
                }
                String resolvedDisplay = switch (display) {
                    case SpeciesName.Resolved(String text) -> text;
                    case SpeciesName.Unknown _ -> (getName.invoke(species) instanceof String s && !s.isBlank())
                            ? s
                            : prettifyToken(speciesId.getPath());
                };
                result.add(new SpeciesEntry(speciesId, speciesId.getPath(), resolvedDisplay));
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
            ReflectedValue pokemon = ReflectedValue.of(entityGetPokemon.invoke(entity));
            if (pokemon instanceof ReflectedValue.Empty) {
                return Optional.empty();
            }
            if (pokemon.call(pokemonCreateProperties, visualExtractors).call(propsAsString, " ")
                    instanceof ReflectedValue.Present(Object rawProps)
                    && rawProps instanceof String propString
                    && !propString.isBlank()) {
                return Optional.of(propString.trim());
            }
            if (pokemon.call(pokemonGetSpecies).call(speciesGetResourceId)
                    instanceof ReflectedValue.Present(Object rawId)
                    && rawId instanceof Identifier id) {
                return Optional.of(id.getPath());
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
            ReflectedValue pokemon = ReflectedValue.of(entityGetPokemon.invoke(entity));
            if (pokemon instanceof ReflectedValue.Empty) {
                return Optional.empty();
            }
            CompoundTag tag = new CompoundTag();
            if (pokemon.call(pokemonCreateProperties, visualExtractors).call(propsAsString, " ")
                    instanceof ReflectedValue.Present(Object rawProps)
                    && rawProps instanceof String propString
                    && !propString.isBlank()) {
                tag.putString(KEY_PROPS, propString.trim());
            }
            boolean shiny = pokemon.call(pokemonGetShiny).isTrue();
            if (pokemon.call(pokemonGetSpecies) instanceof ReflectedValue.Present(Object species)) {
                if (speciesGetResourceId.invoke(species) instanceof Identifier speciesId) {
                    tag.putString(KEY_SPECIES_ID, speciesId.toString());
                }
                if (resolveSpeciesName(species) instanceof SpeciesName.Resolved(String baseName)) {
                    tag.putString(KEY_DISPLAY_NAME, shiny ? "Shiny " + baseName : baseName);
                }
            }
            if (pokemon.call(pokemonGetForm).call(formGetPrimaryType).call(typeGetHue)
                    instanceof ReflectedValue.Present(Object hueObj)
                    && hueObj instanceof Integer hue) {
                tag.putInt(KEY_TYPE_HUE, hue);
            }
            if (pokemon.call(pokemonGetScaleModifier) instanceof ReflectedValue.Present(Object rawScale)
                    && rawScale instanceof Float f && f > 0.05f) {
                tag.putFloat(KEY_SCALE_MODIFIER, Math.max(0.5f, Math.min(2.0f, f)));
            }
            return tag.isEmpty() ? Optional.empty() : Optional.of(tag);
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Failed to extract Cobblemon extraData", t);
            return Optional.empty();
        }
    }

    @Override
    public void applyToEntity(Level level, LivingEntity entity, String variant, @Nullable CompoundTag extraData) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return;
        }
        String propsString = resolvePropsString(variant, extraData);
        if (propsString.isBlank()) {
            return;
        }
        float scaleMod = resolveScaleModifier(extraData);
        try {
            Object parsedProps = propsParse.invoke(propsCompanion, propsString);
            if (!(createPokemonForProps(level, parsedProps, propsString, extraData)
                    instanceof CreatedPokemon.Ready(Object createdPokemon, Object appliedProps))) {
                return;
            }
            pokemonSetScaleModifier.invoke(createdPokemon, scaleMod);
            entitySetPokemon.invoke(entity, createdPokemon);
            if (!level.isClientSide()) {
                propsApplyEntity.invoke(appliedProps, entity);
            }
            if (level.isClientSide()) {
                ensureClientDelegateInitialized(entity);
            }
            boolean updatedSpecies = false;
            EntityDataAccessor<String> speciesAccessor = requireStaticAccessor(entityGetSpeciesAccessor);
            ReflectedValue desiredSpeciesRef = lookupSpecies(propsString, extraData);
            if (ReflectedValue.of(createdPokemon).call(pokemonGetSpecies).orElse(desiredSpeciesRef).call(speciesGetResourceId)
                    instanceof ReflectedValue.Present(Object rawId)
                    && rawId instanceof Identifier speciesId) {
                entity.getEntityData().set(speciesAccessor, speciesId.toString());
                updatedSpecies = true;
            }
            SyncedAspects syncedAspects = resolveClientSafeAspects(createdPokemon, appliedProps, propsString);
            EntityDataAccessor<Set<String>> aspectsAccessor = requireStaticAccessor(entityGetAspectsAccessor);
            if (syncedAspects instanceof SyncedAspects.Present(Set<String> aspects)) {
                entity.getEntityData().set(aspectsAccessor, aspects);
            }
            EntityDataAccessor<Float> scaleAccessor = requireStaticAccessor(entityGetScaleAccessor);
            entity.getEntityData().set(scaleAccessor, scaleMod);
            if (level.isClientSide()) {
                if (updatedSpecies) {
                    entity.onSyncedDataUpdated(speciesAccessor);
                }
                if (syncedAspects instanceof SyncedAspects.Present(Set<String> aspects)) {
                    entity.onSyncedDataUpdated(aspectsAccessor);
                    applyDelegateAspects(entity, aspects);
                }
            }
            entity.refreshDimensions();
        } catch (Throwable t) {
            warnOnce("apply_entity_" + propsString, "Failed to apply Cobblemon properties '" + propsString + "'", t);
        }
    }

    private CreatedPokemon createPokemonForProps(
            Level level,
            Object parsedProps,
            String propsString,
            @Nullable CompoundTag extraData
    ) throws ReflectiveOperationException {
        ReflectedValue desiredSpeciesRef = lookupSpecies(propsString, extraData);
        if (level.isClientSide()) {
            Object pokemon = pokemonNoArgCtor.newInstance();
            pokemonSetClient.invokeIfInstance(pokemon, true);
            propsApplyPokemon.invoke(parsedProps, pokemon);
            Object appliedProps = parsedProps;
            if (desiredSpeciesRef instanceof ReflectedValue.Present(Object desiredSpecies)) {
                Object currentSpecies = pokemonGetSpecies.invoke(pokemon);
                if (!desiredSpecies.equals(currentSpecies)) {
                    String fallbackProps = (speciesGetResourceId.invoke(desiredSpecies) instanceof Identifier desiredId)
                            ? desiredId.getPath()
                            : extractSpeciesToken(propsString);
                    if (isShinyVariant(propsString)) {
                        fallbackProps = fallbackProps + " shiny";
                    }
                    Object fallbackParsed = propsParse.invoke(propsCompanion, fallbackProps);
                    propsApplyPokemon.invoke(fallbackParsed, pokemon);
                    appliedProps = fallbackParsed;
                    if (!desiredSpecies.equals(pokemonGetSpecies.invoke(pokemon))) {
                        pokemonSetSpecies.invoke(pokemon, desiredSpecies);
                        if (isShinyVariant(propsString)) {
                            pokemonSetShiny.invokeIfInstance(pokemon, true);
                        }
                    }
                }
            }
            pokemonInitialize.invokeIfInstance(pokemon);
            try {
                pokemonSetClient.invokeIfInstance(pokemon, false);
                pokemonUpdateAspects.invokeIfInstance(pokemon);
            } catch (Throwable ignored) {
            } finally {
                try {
                    pokemonSetClient.invokeIfInstance(pokemon, true);
                } catch (Throwable ignored) {
                }
            }
            return new CreatedPokemon.Ready(pokemon, appliedProps);
        }

        Object activeProps = parsedProps;
        ReflectedValue createdRef = ReflectedValue.of(propsCreate.invoke(activeProps));
        if (createdRef instanceof ReflectedValue.Present(Object created)
                && desiredSpeciesRef instanceof ReflectedValue.Present(Object desiredSpecies)) {
            Object createdSpecies = pokemonGetSpecies.invoke(created);
            if (!desiredSpecies.equals(createdSpecies)) {
                String fallbackProps = (speciesGetResourceId.invoke(desiredSpecies) instanceof Identifier desiredId)
                        ? desiredId.getPath()
                        : extractSpeciesToken(propsString);
                if (isShinyVariant(propsString)) {
                    fallbackProps = fallbackProps + " shiny";
                }
                Object fallbackParsed = propsParse.invoke(propsCompanion, fallbackProps);
                ReflectedValue fallbackCreated = ReflectedValue.of(propsCreate.invoke(fallbackParsed));
                if (fallbackCreated instanceof ReflectedValue.Present) {
                    activeProps = fallbackParsed;
                    createdRef = fallbackCreated;
                }
            }
        }
        return switch (createdRef) {
            case ReflectedValue.Empty _ -> CreatedPokemon.Failed.INSTANCE;
            case ReflectedValue.Present(Object createdPokemon) -> new CreatedPokemon.Ready(createdPokemon, activeProps);
        };
    }

    private SyncedAspects resolveClientSafeAspects(Object pokemon, Object appliedProps, String propsString) {
        Set<String> merged = new LinkedHashSet<>();
        try {
            if (pokemonGetAspects.invoke(pokemon) instanceof Set<?> rawAspects) {
                for (Object entry : rawAspects) {
                    if (entry instanceof String s && !s.isBlank()) {
                        merged.add(s);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (propsGetAspects.invokeIfInstance(appliedProps) instanceof ReflectedValue.Present(Object rawObj)
                    && rawObj instanceof Set<?> propAspects) {
                for (Object entry : propAspects) {
                    if (entry instanceof String s && !s.isBlank()) {
                        merged.add(s);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (ReflectedValue.of(pokemon).call(pokemonGetForm).callIfInstance(formGetAspects)
                    instanceof ReflectedValue.Present(Object rawFormAspects)
                    && rawFormAspects instanceof Iterable<?> formAspects) {
                for (Object entry : formAspects) {
                    if (entry instanceof String s && !s.isBlank()) {
                        merged.add(s);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (ReflectedValue.of(pokemon).call(pokemonGetShiny).isTrue() || isShinyVariant(propsString)) {
                merged.add("shiny");
            }
        } catch (Throwable ignored) {
            if (isShinyVariant(propsString)) {
                merged.add("shiny");
            }
        }
        return merged.isEmpty() ? SyncedAspects.Missing.INSTANCE : new SyncedAspects.Present(Set.copyOf(merged));
    }

    private void ensureClientDelegateInitialized(LivingEntity entity) {
        try {
            if (!(ReflectedValue.of(entityGetDelegate.invoke(entity)) instanceof ReflectedValue.Present(Object delegate))) {
                return;
            }
            if (delegateGetCurrentEntity.supports(delegate) && delegateInitialize.supports(delegate)) {
                boolean needsInit;
                try {
                    needsInit = delegateGetCurrentEntity.invokeIfInstance(delegate) instanceof ReflectedValue.Empty;
                } catch (Throwable ignored) {
                    needsInit = true;
                }
                if (needsInit) {
                    try {
                        delegateInitialize.invokeIfInstance(delegate, entity);
                    } catch (Throwable t) {
                        warnOnce("delegate_init", "Cobblemon delegate.initialize failed", t);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void syncClientShape(Level level, LivingEntity entity, String variant, @Nullable CompoundTag extraData) {
        syncClientShapeInternal(level, entity, ReflectedValue.Empty.INSTANCE, variant, extraData, 1.0f);
    }

    @Override
    public void syncClientShape(Level level, LivingEntity entity, SyncSource source, String variant, @Nullable CompoundTag extraData) {
        ReflectedValue sourceRef = switch (source) {
            case SyncSource.Standalone _ -> ReflectedValue.Empty.INSTANCE;
            case SyncSource.FromPlayer(LivingEntity player) -> ReflectedValue.of(player);
        };
        syncClientShapeInternal(level, entity, sourceRef, variant, extraData, 1.0f);
    }

    @Override
    public void syncClientShape(Level level, LivingEntity entity, SyncSource source, String variant, @Nullable CompoundTag extraData, float partialTicks) {
        ReflectedValue sourceRef = switch (source) {
            case SyncSource.Standalone _ -> ReflectedValue.Empty.INSTANCE;
            case SyncSource.FromPlayer(LivingEntity player) -> ReflectedValue.of(player);
        };
        syncClientShapeInternal(level, entity, sourceRef, variant, extraData, partialTicks);
    }

    private void syncClientShapeInternal(Level level, LivingEntity entity, ReflectedValue sourcePlayerRef, String variant, @Nullable CompoundTag extraData, float partialTicks) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return;
        }
        String propsString = resolvePropsString(variant, extraData);
        float scaleMod = resolveScaleModifier(extraData);
        try {
            if (!propsString.isBlank()) {
                EntityDataAccessor<String> speciesAccessor = requireStaticAccessor(entityGetSpeciesAccessor);
                EntityDataAccessor<Set<String>> aspectsAccessor = requireStaticAccessor(entityGetAspectsAccessor);
                EntityDataAccessor<Float> scaleAccessor = requireStaticAccessor(entityGetScaleAccessor);

                WeakIdentityCache.Lookup<CachedClientPokemon> lookup = clientCache.lookup(entity);
                boolean needsRebuild = switch (lookup) {
                    case WeakIdentityCache.Lookup.Miss<CachedClientPokemon> _ -> true;
                    case WeakIdentityCache.Lookup.Hit<CachedClientPokemon>(CachedClientPokemon hit) ->
                            !hit.key().equals(propsString) || Math.abs(hit.scaleModifier() - scaleMod) > 0.001f;
                };
                if (needsRebuild) {
                    Object parsedProps = propsParse.invoke(propsCompanion, propsString);
                    ReflectedValue desiredSpeciesRef = lookupSpecies(propsString, extraData);
                    if (createPokemonForProps(level, parsedProps, propsString, extraData)
                            instanceof CreatedPokemon.Ready(Object createdPokemon, Object appliedProps)) {
                        try {
                            pokemonSetScaleModifier.invoke(createdPokemon, scaleMod);
                        } catch (Throwable ignored) {
                        }
                        try {
                            entitySetPokemon.invoke(entity, createdPokemon);
                        } catch (Throwable ignored) {
                        }
                        if (!level.isClientSide()) {
                            try {
                                propsApplyEntity.invoke(appliedProps, entity);
                            } catch (Throwable ignored) {
                            }
                        } else {
                            ensureClientDelegateInitialized(entity);
                        }
                        String speciesIdStr = "";
                        ReflectedValue speciesRef = ReflectedValue.of(pokemonGetSpecies.invoke(createdPokemon)).orElse(desiredSpeciesRef);
                        if (speciesRef.call(speciesGetResourceId) instanceof ReflectedValue.Present(Object rawId)
                                && rawId instanceof Identifier speciesId) {
                            speciesIdStr = speciesId.toString();
                            entity.getEntityData().set(speciesAccessor, speciesIdStr);
                        }
                        SyncedAspects syncedAspects = resolveClientSafeAspects(createdPokemon, appliedProps, propsString);
                        if (syncedAspects instanceof SyncedAspects.Present(Set<String> aspects)) {
                            entity.getEntityData().set(aspectsAccessor, aspects);
                        }
                        entity.getEntityData().set(scaleAccessor, scaleMod);
                        CachedClientPokemon cached = new CachedClientPokemon(propsString, speciesIdStr, createdPokemon, syncedAspects, scaleMod);
                        clientCache.put(entity, cached);
                        if (level.isClientSide()) {
                            try {
                                if (!speciesIdStr.isEmpty()) {
                                    entity.onSyncedDataUpdated(speciesAccessor);
                                }
                                if (syncedAspects instanceof SyncedAspects.Present(Set<String> aspects)) {
                                    entity.onSyncedDataUpdated(aspectsAccessor);
                                    applyDelegateAspects(entity, aspects);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                        try {
                            entity.refreshDimensions();
                        } catch (Throwable ignored) {
                        }
                    }
                } else if (lookup instanceof WeakIdentityCache.Lookup.Hit<CachedClientPokemon>(CachedClientPokemon cached)) {
                    boolean replacedPokemon = false;
                    try {
                        Object currentPokemon = entityGetPokemon.invoke(entity);
                        if (currentPokemon != cached.pokemon()) {
                            entitySetPokemon.invoke(entity, cached.pokemon());
                            replacedPokemon = true;
                        }
                    } catch (Throwable ignored) {
                    }
                    if (level.isClientSide()) {
                        ensureClientDelegateInitialized(entity);
                    }
                    String currentSpecies = entity.getEntityData().get(speciesAccessor);
                    if (!cached.speciesId().isEmpty() && (replacedPokemon || !cached.speciesId().equals(currentSpecies))) {
                        entity.getEntityData().set(speciesAccessor, cached.speciesId());
                        if (level.isClientSide()) {
                            try {
                                entity.onSyncedDataUpdated(speciesAccessor);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    if (cached.aspects() instanceof SyncedAspects.Present(Set<String> aspects)) {
                        Set<String> currentAspects = entity.getEntityData().get(aspectsAccessor);
                        if (replacedPokemon || !aspects.equals(currentAspects)) {
                            entity.getEntityData().set(aspectsAccessor, aspects);
                            if (level.isClientSide()) {
                                try {
                                    entity.onSyncedDataUpdated(aspectsAccessor);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                        applyDelegateAspects(entity, aspects);
                    }
                    Float currentScale = entity.getEntityData().get(scaleAccessor);
                    if (Math.abs(currentScale - cached.scaleModifier()) > 0.001f) {
                        entity.getEntityData().set(scaleAccessor, cached.scaleModifier());
                    }
                }
            }
        } catch (Throwable t) {
            warnOnce("sync_species_" + propsString, "Cobblemon species sync failed for '" + propsString + "'", t);
        }

        syncDisplayFlags(entity);

        if (sourcePlayerRef instanceof ReflectedValue.Present(Object spObj) && spObj instanceof LivingEntity sourcePlayer) {
            syncClientDelegate(entity, sourcePlayer, partialTicks);
            syncMotionPose(entity, sourcePlayer, partialTicks);
        }
    }

    @SuppressWarnings("unchecked")
    private void syncDisplayFlags(LivingEntity entity) {
        try {
            entitySetEnablePoseRecalc.invokeIfInstance(entity, false);
        } catch (Throwable ignored) {
        }
        try {
            EntityDataAccessor<Boolean> hideLabelAccessor = requireStaticAccessor(entityGetHideLabelAccessor);
            if (!Boolean.TRUE.equals(entity.getEntityData().get(hideLabelAccessor))) {
                entity.getEntityData().set(hideLabelAccessor, true);
            }
        } catch (Throwable ignored) {
        }
        try {
            EntityDataAccessor<Boolean> renderNameAccessor = requireStaticAccessor(entityGetShouldRenderNameAccessor);
            if (Boolean.TRUE.equals(entity.getEntityData().get(renderNameAccessor))) {
                entity.getEntityData().set(renderNameAccessor, false);
            }
        } catch (Throwable ignored) {
        }
        try {
            if (entityGetNicknameVisibleAccessor.invokeStatic() instanceof ReflectedValue.Present(Object acc)) {
                EntityDataAccessor<Boolean> nickVisAccessor = (EntityDataAccessor<Boolean>) acc;
                if (Boolean.TRUE.equals(entity.getEntityData().get(nickVisAccessor))) {
                    entity.getEntityData().set(nickVisAccessor, false);
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (entityGetBeamModeAccessor.invokeStatic() instanceof ReflectedValue.Present(Object acc)) {
                EntityDataAccessor<Byte> beamAccessor = (EntityDataAccessor<Byte>) acc;
                if (entity.getEntityData().get(beamAccessor) != 0) {
                    entity.getEntityData().set(beamAccessor, (byte) 0);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private void syncMotionPose(LivingEntity entity, LivingEntity sourcePlayer, float partialTicks) {
        try {
            if (entityGetDyingAccessor.invokeStatic() instanceof ReflectedValue.Present(Object acc)) {
                EntityDataAccessor<Boolean> dyingAccessor = (EntityDataAccessor<Boolean>) acc;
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
        ReflectedValue delegateRef = ReflectedValue.Empty.INSTANCE;
        ReflectedValue modelRef = ReflectedValue.Empty.INSTANCE;
        try {
            delegateRef = ReflectedValue.of(entityGetDelegate.invoke(entity));
            modelRef = delegateRef.callIfInstance(delegateGetCurrentModel);
        } catch (Throwable ignored) {
        }
        final ReflectedValue resolvedModelRef = modelRef;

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
                candidate -> isPoseSupported(entity, resolvedModelRef, candidate)
        );
        Object targetPose = toCobblemonPose(effectivePose);
        boolean effectiveFlying = resolution.flying()
                && (effectivePose == CobblemonMotionPose.FLY
                || effectivePose == CobblemonMotionPose.HOVER
                || effectivePose == CobblemonMotionPose.GLIDE);

        try {
            EntityDataAccessor<Boolean> movingAccessor = requireStaticAccessor(entityGetMovingAccessor);
            if (!Boolean.valueOf(resolution.moving()).equals(entity.getEntityData().get(movingAccessor))) {
                entity.getEntityData().set(movingAccessor, resolution.moving());
            }
        } catch (Throwable t) {
            warnOnce("sync_moving_flag", "Cobblemon moving flag sync failed", t);
        }

        try {
            EntityDataAccessor<Object> poseAccessor = requireStaticAccessor(entityGetPoseTypeAccessor);
            if (targetPose != entity.getEntityData().get(poseAccessor)) {
                entity.getEntityData().set(poseAccessor, targetPose);
            }
        } catch (Throwable t) {
            warnOnce("sync_pose_type", "Cobblemon pose type sync failed", t);
        }

        if (delegateRef instanceof ReflectedValue.Present(Object delegate)
                && resolvedModelRef instanceof ReflectedValue.Present(Object currentModel)) {
            applyImmediateLocomotionPose(delegate, currentModel, targetPose);
        }

        try {
            if (flagFlying instanceof ReflectedValue.Present(Object flyingFlag)) {
                entitySetBehaviourFlag.invokeIfInstance(entity, flyingFlag, effectiveFlying);
            }
            if (flagLooking instanceof ReflectedValue.Present(Object lookingFlag)) {
                float headDelta = Math.abs(net.minecraft.util.Mth.wrapDegrees(sourcePlayer.yHeadRot - sourcePlayer.yBodyRot));
                entitySetBehaviourFlag.invokeIfInstance(entity, lookingFlag, headDelta > 8.0f);
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean isPoseSupported(LivingEntity entity, ReflectedValue currentModelRef, CobblemonMotionPose candidate) {
        if (currentModelRef instanceof ReflectedValue.Present(Object currentModel)
                && posableModelGetPose.supports(currentModel)) {
            try {
                return posableModelGetPose.invokeIfInstance(currentModel, toCobblemonPose(candidate)) instanceof ReflectedValue.Present;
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
            return ReflectedValue.of(entityGetPokemon.invoke(entity))
                    .call(pokemonGetForm)
                    .call(formGetBehaviour)
                    .call(behaviourGetMoving)
                    .call(movingGetFly)
                    .call(flyGetCanFly)
                    .isTrue();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void applyImmediateLocomotionPose(Object delegate, Object currentModel, Object targetPose) {
        if (!delegateSetPoseToFirstSuitable.supports(delegate)) {
            return;
        }
        try {
            ReflectedValue primaryRef = delegateGetPrimaryAnimation.invokeIfInstance(delegate);
            if (primaryRef instanceof ReflectedValue.Present(Object primary) && !isTransitionPrimaryAnimation(primary)) {
                return;
            }
            PoseName desiredPose = PoseName.Unknown.INSTANCE;
            if (posableModelGetFirstSuitablePose.invokeIfInstance(currentModel, delegate, targetPose)
                    .callIfInstance(poseGetName) instanceof ReflectedValue.Present(Object nameObj)
                    && nameObj instanceof String s) {
                desiredPose = new PoseName.Named(s);
            }
            PoseName currentPose = PoseName.Unknown.INSTANCE;
            if (delegateGetCurrentPose.invokeIfInstance(delegate) instanceof ReflectedValue.Present(Object curObj)
                    && curObj instanceof String s) {
                currentPose = new PoseName.Named(s);
            }
            boolean poseChanged = desiredPose instanceof PoseName.Named(String desired)
                    && !(currentPose instanceof PoseName.Named(String cur) && desired.equals(cur));
            if (poseChanged) {
                if (primaryRef instanceof ReflectedValue.Present) {
                    invokeWithSingleNull(delegateSetPrimaryAnimation, delegate);
                }
                delegateSetPoseToFirstSuitable.invokeIfInstance(delegate, targetPose);
            } else if (primaryRef instanceof ReflectedValue.Present) {
                invokeWithSingleNull(delegateSetPrimaryAnimation, delegate);
            }
        } catch (Throwable t) {
            warnOnce("delegate_immediate_pose", "Cobblemon immediate locomotion pose switch failed", t);
        }
    }

    private boolean isTransitionPrimaryAnimation(Object primary) {
        try {
            return primaryAnimIsTransition.invokeIfInstance(primary).isTrue();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private void invokePrimaryAfterAction(Object primary) {
        try {
            if (primaryAnimGetAfterAction.invokeIfInstance(primary) instanceof ReflectedValue.Present(Object consumerObj)
                    && consumerObj instanceof Consumer<?> rawConsumer
                    && kotlinUnitInstance instanceof ReflectedValue.Present(Object unit)) {
                ((Consumer<Object>) rawConsumer).accept(unit);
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
            case GLIDE -> poseGlide;
            case SLEEP -> poseSleep;
        };
    }

    private void syncClientDelegate(LivingEntity entity, LivingEntity sourcePlayer, float partialTicks) {
        try {
            if (!(ReflectedValue.of(entityGetDelegate.invoke(entity)) instanceof ReflectedValue.Present(Object delegate))) {
                return;
            }
            ensureClientDelegateInitialized(entity);
            float clampedPt = Math.max(0.0f, Math.min(1.0f, partialTicks));
            boolean needsTick = switch (lastTickedMap.lookup(entity)) {
                case WeakIdentityCache.Lookup.Miss<Integer> _ -> true;
                case WeakIdentityCache.Lookup.Hit<Integer>(Integer prevTick) -> prevTick != sourcePlayer.tickCount;
            };
            if (needsTick) {
                lastTickedMap.put(entity, sourcePlayer.tickCount);
                invokeUpdatePartialTicks(delegate, 0.0f);
                boolean ticked = false;
                if (delegateIncrementAge.supports(delegate)) {
                    try {
                        delegateIncrementAge.invokeIfInstance(delegate, entity);
                        ticked = true;
                    } catch (Throwable t) {
                        warnOnce("delegate_increment_age", "Cobblemon PosableState.incrementAge failed", t);
                    }
                }
                if (!ticked && delegateTick.supports(delegate)) {
                    try {
                        delegateTick.invokeIfInstance(delegate, entity);
                        ticked = true;
                    } catch (Throwable t) {
                        warnOnce("delegate_tick", "Cobblemon delegate.tick failed", t);
                    }
                }
                if (!ticked && delegateUpdateAge.supports(delegate)) {
                    try {
                        delegateUpdateAge.invokeIfInstance(delegate, sourcePlayer.tickCount);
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
        try {
            delegateUpdatePartialTicks.invokeIfInstance(delegate, partialTicks);
        } catch (Throwable t) {
            warnOnce("delegate_partial_ticks", "Cobblemon delegate.updatePartialTicks failed", t);
        }
    }

    private void clearStuckPrimaryAnimation(Object delegate) {
        if (!delegateGetPrimaryAnimation.supports(delegate)
                || delegateSetPrimaryAnimation instanceof OptionalMethod.Absent
                || delegateGetAnimationSeconds instanceof OptionalMethod.Absent
                || primaryAnimGetStarted instanceof OptionalMethod.Absent
                || primaryAnimGetDuration instanceof OptionalMethod.Absent) {
            return;
        }
        try {
            if (!(delegateGetPrimaryAnimation.invokeIfInstance(delegate) instanceof ReflectedValue.Present(Object primary))) {
                return;
            }
            if (!(delegateGetAnimationSeconds.invokeIfInstance(delegate) instanceof ReflectedValue.Present(Object sObj))
                    || !(sObj instanceof Float animSeconds)
                    || !(primaryAnimGetStarted.invokeIfInstance(primary) instanceof ReflectedValue.Present(Object stObj))
                    || !(stObj instanceof Float started)
                    || !(primaryAnimGetDuration.invokeIfInstance(primary) instanceof ReflectedValue.Present(Object dObj))
                    || !(dObj instanceof Float duration)) {
                return;
            }
            if (!Float.isFinite(animSeconds) || !Float.isFinite(started) || !Float.isFinite(duration)
                    || started > animSeconds + 0.50f
                    || started + duration <= animSeconds) {
                invokePrimaryAfterAction(primary);
                invokeWithSingleNull(delegateSetPrimaryAnimation, delegate);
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
        if (delegateSetCurrentAspects instanceof OptionalMethod.Absent) {
            return;
        }
        try {
            ReflectedValue.of(entityGetDelegate.invoke(entity)).callIfInstance(delegateSetCurrentAspects, aspects);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public Optional<MobArchetype> inferArchetype(LivingEntity entity) {
        if (!pokemonEntityClass.isInstance(entity)) {
            return Optional.empty();
        }
        try {
            ReflectedValue pokemon = ReflectedValue.of(entityGetPokemon.invoke(entity));
            ReflectedValue form = pokemon.call(pokemonGetForm);
            if (form instanceof ReflectedValue.Empty) {
                return Optional.empty();
            }
            ReflectedValue moving = form.call(formGetBehaviour).call(behaviourGetMoving);
            if (moving.call(movingGetFly).call(flyGetCanFly).isTrue()) {
                return Optional.of(MobArchetype.WINGED);
            }
            boolean canSwim = moving.call(movingGetSwim).call(swimGetCanBreatheUnderwater).isTrue();
            boolean canWalk = moving.call(movingGetWalk).call(walkGetCanWalk).isTrue();
            if (canSwim && !canWalk) {
                return Optional.of(MobArchetype.AQUATIC);
            }
            if (pokemon.call(pokemonGetSpecies).call(speciesGetName) instanceof ReflectedValue.Present(Object rawName)
                    && rawName instanceof String name) {
                String normalized = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
                if (QUADRUPED_POKEMON.contains(normalized)) {
                    return Optional.of(MobArchetype.QUADRUPED);
                }
            }
            if (form.call(formGetHitbox) instanceof ReflectedValue.Present(Object hitbox)
                    && hitbox instanceof net.minecraft.world.entity.EntityDimensions dims) {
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
            ReflectedValue pokemon = ReflectedValue.of(entityGetPokemon.invoke(entity));
            ReflectedValue form = pokemon.call(pokemonGetForm);
            if (form.call(formGetHitbox) instanceof ReflectedValue.Present(Object hitbox)
                    && hitbox instanceof net.minecraft.world.entity.EntityDimensions dims
                    && form.call(formGetBaseScale) instanceof ReflectedValue.Present(Object bsObj)
                    && bsObj instanceof Float baseScale
                    && pokemon.call(pokemonGetScaleModifier) instanceof ReflectedValue.Present(Object smObj)
                    && smObj instanceof Float scaleMod) {
                float realHeight = dims.height() * baseScale * scaleMod;
                if (realHeight > 0.05f) {
                    return Optional.of(Math.max(0.35f, Math.min(2.5f, realHeight / 1.8f)));
                }
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon targetScale lookup failed", ex);
        }
        return Optional.empty();
    }

    @Override
    public Optional<Integer> accentColor(Identifier mobId, String variant, @Nullable CompoundTag extraData) {
        CompoundTag tag = safeTag(extraData);
        if (tag.contains(KEY_TYPE_HUE)) {
            int hue = tag.getIntOr(KEY_TYPE_HUE, -1);
            if (hue >= 0) {
                return Optional.of(0xFF000000 | (hue & 0xFFFFFF));
            }
        }
        try {
            if (lookupSpecies(variant, extraData)
                    .call(speciesGetStandardForm)
                    .call(formGetPrimaryType)
                    .call(typeGetHue) instanceof ReflectedValue.Present(Object hueObj)
                    && hueObj instanceof Integer hue) {
                return Optional.of(0xFF000000 | (hue & 0xFFFFFF));
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon accentColor lookup failed", ex);
        }
        return Optional.empty();
    }

    @Override
    public Optional<String> displayName(Identifier mobId, String variant, @Nullable CompoundTag extraData) {
        CompoundTag tag = safeTag(extraData);
        if (tag.contains(KEY_DISPLAY_NAME)) {
            String stored = tag.getStringOr(KEY_DISPLAY_NAME, "");
            if (!stored.isBlank()) {
                return Optional.of(stored);
            }
        }
        boolean shiny = isShinyVariant(variant);
        if (lookupSpecies(variant, extraData) instanceof ReflectedValue.Present(Object species)
                && resolveSpeciesName(species) instanceof SpeciesName.Resolved(String name)) {
            return Optional.of(shiny ? "Shiny " + name : name);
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

    private ReflectedValue lookupSpecies(String variant, @Nullable CompoundTag extraData) {
        try {
            CompoundTag tag = safeTag(extraData);
            if (tag.contains(KEY_SPECIES_ID)) {
                Identifier id = Identifier.tryParse(tag.getStringOr(KEY_SPECIES_ID, ""));
                if (id != null && invokeStatic(speciesByIdentifier, id) instanceof ReflectedValue.Present found) {
                    return found;
                }
            }
            String token = extractSpeciesToken(variant);
            if (!token.isEmpty()) {
                if (token.contains(":")) {
                    Identifier id = Identifier.tryParse(token);
                    if (id != null && invokeStatic(speciesByIdentifier, id) instanceof ReflectedValue.Present found) {
                        return found;
                    }
                }
                return invokeStatic(speciesByName, token.toLowerCase(Locale.ROOT));
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon species lookup failed for variant {}", variant, ex);
        }
        return ReflectedValue.Empty.INSTANCE;
    }

    private SpeciesName resolveSpeciesName(Object species) {
        try {
            if (speciesGetTranslatedName.invoke(species) instanceof Component comp) {
                String text = comp.getString();
                if (!text.isBlank() && !text.startsWith("cobblemon.species.")) {
                    return new SpeciesName.Resolved(text);
                }
            }
            if (speciesGetName.invoke(species) instanceof String str && !str.isBlank()) {
                return new SpeciesName.Resolved(str);
            }
        } catch (Throwable ex) {
            BioSpliceMod.LOGGER.debug("Cobblemon species displayName lookup failed", ex);
        }
        return SpeciesName.Unknown.INSTANCE;
    }

    private static String extractSpeciesToken(String variant) {
        if (variant.isBlank()) {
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
        if (variant.isBlank()) {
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
