package dev.biosplice.client.compat;

import dev.biosplice.BioSpliceMod;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;

public final class CobblemonModelExtractor {
    private static boolean initialized = false;
    private static boolean available = false;

    private static Class<?> posableRendererClass;
    private static Class<?> pokemonEntityClass;
    private static Class<?> posablePokemonModelClass;
    private static Class<?> posableStateClass;
    private static Object modelRepoInstance;
    private static Method repoGetPoser;
    private static Method rendererGetModel;
    private static Method entityGetPokemon;
    private static Method entityGetDelegate;
    private static Method pokemonGetSpecies;
    private static Method speciesGetResourceId;
    private static Method entityModelGetPosableModel;
    private static Method entityModelSetPosableModel;
    private static Method entityModelGetContext;
    private static Method entityModelSetupEntityTypeContext;
    private static Method entityModelSetupAnim;
    private static Method posableModelSetContext;
    private static Method posableModelSetDefault;
    private static Method posableModelGetRootPart;

    private CobblemonModelExtractor() {}

    public record PosedCobblemonModel(
            Object entityModel,
            Object posableModel,
            LivingEntity entity,
            ModelPart root
    ) {
        public ModelPart resetAndPose() {
            try {
                if (entityModelSetPosableModel != null && posablePokemonModelClass.isInstance(entityModel)) {
                    entityModelSetPosableModel.invoke(entityModel, posableModel);
                }
                Object ctx = entityModelGetContext.invoke(entityModel);
                if (ctx != null) {
                    posableModelSetContext.invoke(posableModel, ctx);
                }
                entityModelSetupEntityTypeContext.invoke(entityModel, entity);
                posableModelSetDefault.invoke(posableModel);
                entityModelSetupAnim.invoke(entityModel, entity, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
                Object rawRoot = posableModelGetRootPart.invoke(posableModel);
                if (rawRoot instanceof ModelPart refreshed) {
                    return refreshed;
                }
            } catch (Throwable t) {
                BioSpliceMod.LOGGER.debug("Cobblemon model pose reset failed: {}", t.getMessage());
            }
            return root;
        }
    }

    private static void initIfNeeded() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            posableRendererClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableLivingEntityRenderer");
            pokemonEntityClass = Class.forName("com.cobblemon.mod.common.entity.pokemon.PokemonEntity");
            Class<?> posableEntityModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel");
            posablePokemonModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.pokemon.PosablePokemonEntityModel");
            Class<?> posableModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableModel");
            posableStateClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableState");
            Class<?> renderContextClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext");
            Class<?> repoClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository");
            Class<?> pokemonClass = Class.forName("com.cobblemon.mod.common.pokemon.Pokemon");
            Class<?> speciesClass = Class.forName("com.cobblemon.mod.common.pokemon.Species");

            Field instanceField = repoClass.getField("INSTANCE");
            modelRepoInstance = instanceField.get(null);
            repoGetPoser = repoClass.getMethod("getPoser", Identifier.class, posableStateClass);
            rendererGetModel = posableRendererClass.getMethod("getModel");
            entityGetPokemon = pokemonEntityClass.getMethod("getPokemon");
            entityGetDelegate = pokemonEntityClass.getMethod("getDelegate");
            pokemonGetSpecies = pokemonClass.getMethod("getSpecies");
            speciesGetResourceId = speciesClass.getMethod("getResourceIdentifier");
            entityModelGetPosableModel = posableEntityModelClass.getMethod("getPosableModel");
            entityModelSetPosableModel = posablePokemonModelClass.getMethod("setPosableModel", posableModelClass);
            entityModelGetContext = posableEntityModelClass.getMethod("getContext");
            entityModelSetupEntityTypeContext = posableEntityModelClass.getMethod("setupEntityTypeContext", Entity.class);
            entityModelSetupAnim = posableEntityModelClass.getMethod("setupAnim", Entity.class, float.class, float.class, float.class, float.class, float.class);
            posableModelSetContext = posableModelClass.getMethod("setContext", renderContextClass);
            posableModelSetDefault = posableModelClass.getMethod("setDefault");
            posableModelGetRootPart = posableModelClass.getMethod("getRootPart");
            available = true;
        } catch (Throwable t) {
            available = false;
        }
    }

    public static Optional<PosedCobblemonModel> extract(EntityRenderer<?, ?> renderer, LivingEntity entity) {
        initIfNeeded();
        if (!available || renderer == null || entity == null) {
            return Optional.empty();
        }
        if (!posableRendererClass.isInstance(renderer) || !pokemonEntityClass.isInstance(entity)) {
            return Optional.empty();
        }
        try {
            Object entityModel = rendererGetModel.invoke(renderer);
            if (entityModel == null) {
                return Optional.empty();
            }
            Object pokemon = entityGetPokemon.invoke(entity);
            Object delegate = entityGetDelegate.invoke(entity);
            Object posableModel = null;
            if (pokemon != null && delegate != null && posableStateClass.isInstance(delegate)) {
                Object species = pokemonGetSpecies.invoke(pokemon);
                if (species != null) {
                    Identifier speciesId = (Identifier) speciesGetResourceId.invoke(species);
                    if (speciesId != null) {
                        posableModel = repoGetPoser.invoke(modelRepoInstance, speciesId, delegate);
                    }
                }
            }
            if (posableModel == null) {
                posableModel = entityModelGetPosableModel.invoke(entityModel);
            }
            if (posableModel == null) {
                return Optional.empty();
            }
            if (posablePokemonModelClass.isInstance(entityModel)) {
                entityModelSetPosableModel.invoke(entityModel, posableModel);
            }
            Object ctx = entityModelGetContext.invoke(entityModel);
            if (ctx != null) {
                posableModelSetContext.invoke(posableModel, ctx);
            }
            entityModelSetupEntityTypeContext.invoke(entityModel, entity);
            posableModelSetDefault.invoke(posableModel);
            entityModelSetupAnim.invoke(entityModel, entity, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
            Object rawRoot = posableModelGetRootPart.invoke(posableModel);
            if (rawRoot instanceof ModelPart root) {
                return Optional.of(new PosedCobblemonModel(entityModel, posableModel, entity, root));
            }
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Cobblemon model extraction failed: {}", t.getMessage());
        }
        return Optional.empty();
    }
}
