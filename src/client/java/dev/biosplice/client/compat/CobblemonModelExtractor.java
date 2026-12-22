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
    private sealed interface BindingState permits BindingState.Uninitialized, BindingState.Unavailable, BindingState.Ready {
        enum Uninitialized implements BindingState { INSTANCE }
        enum Unavailable implements BindingState { INSTANCE }
        record Ready(Bindings bindings) implements BindingState {}
    }

    private record Bindings(
            Class<?> posableRendererClass,
            Class<?> pokemonEntityClass,
            Class<?> posablePokemonModelClass,
            Class<?> posableStateClass,
            Object modelRepoInstance,
            Method repoGetPoser,
            Method rendererGetModel,
            Method entityGetPokemon,
            Method entityGetDelegate,
            Method pokemonGetSpecies,
            Method speciesGetResourceId,
            Method entityModelGetPosableModel,
            Method entityModelSetPosableModel,
            Method entityModelGetContext,
            Method entityModelSetupEntityTypeContext,
            Method entityModelSetupAnim,
            Method posableModelSetContext,
            Method posableModelSetDefault,
            Method posableModelGetRootPart
    ) {}

    private static BindingState state = BindingState.Uninitialized.INSTANCE;

    private CobblemonModelExtractor() {}

    public record PosedCobblemonModel(
            Object entityModel,
            Object posableModel,
            LivingEntity entity,
            ModelPart root
    ) {
        public ModelPart resetAndPose() {
            if (!(state instanceof BindingState.Ready(Bindings b))) {
                return root;
            }
            try {
                if (b.posablePokemonModelClass().isInstance(entityModel)) {
                    b.entityModelSetPosableModel().invoke(entityModel, posableModel);
                }
                Object ctx = b.entityModelGetContext().invoke(entityModel);
                if (ctx != null) {
                    b.posableModelSetContext().invoke(posableModel, ctx);
                }
                b.entityModelSetupEntityTypeContext().invoke(entityModel, entity);
                b.posableModelSetDefault().invoke(posableModel);
                b.entityModelSetupAnim().invoke(entityModel, entity, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
                Object rawRoot = b.posableModelGetRootPart().invoke(posableModel);
                if (rawRoot instanceof ModelPart refreshed) {
                    return refreshed;
                }
            } catch (Throwable t) {
                BioSpliceMod.LOGGER.debug("Cobblemon model pose reset failed: {}", t.getMessage());
            }
            return root;
        }
    }

    private static BindingState ensureBindings() {
        if (!(state instanceof BindingState.Uninitialized)) {
            return state;
        }
        try {
            Class<?> posableRendererClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableLivingEntityRenderer");
            Class<?> pokemonEntityClass = Class.forName("com.cobblemon.mod.common.entity.pokemon.PokemonEntity");
            Class<?> posableEntityModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel");
            Class<?> posablePokemonModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.pokemon.PosablePokemonEntityModel");
            Class<?> posableModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableModel");
            Class<?> posableStateClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableState");
            Class<?> renderContextClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext");
            Class<?> repoClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository");
            Class<?> pokemonClass = Class.forName("com.cobblemon.mod.common.pokemon.Pokemon");
            Class<?> speciesClass = Class.forName("com.cobblemon.mod.common.pokemon.Species");

            Field instanceField = repoClass.getField("INSTANCE");
            Object modelRepoInstance = instanceField.get(null);
            if (modelRepoInstance == null) {
                state = BindingState.Unavailable.INSTANCE;
                return state;
            }
            Bindings bindings = new Bindings(
                    posableRendererClass,
                    pokemonEntityClass,
                    posablePokemonModelClass,
                    posableStateClass,
                    modelRepoInstance,
                    repoClass.getMethod("getPoser", Identifier.class, posableStateClass),
                    posableRendererClass.getMethod("getModel"),
                    pokemonEntityClass.getMethod("getPokemon"),
                    pokemonEntityClass.getMethod("getDelegate"),
                    pokemonClass.getMethod("getSpecies"),
                    speciesClass.getMethod("getResourceIdentifier"),
                    posableEntityModelClass.getMethod("getPosableModel"),
                    posablePokemonModelClass.getMethod("setPosableModel", posableModelClass),
                    posableEntityModelClass.getMethod("getContext"),
                    posableEntityModelClass.getMethod("setupEntityTypeContext", Entity.class),
                    posableEntityModelClass.getMethod("setupAnim", Entity.class, float.class, float.class, float.class, float.class, float.class),
                    posableModelClass.getMethod("setContext", renderContextClass),
                    posableModelClass.getMethod("setDefault"),
                    posableModelClass.getMethod("getRootPart")
            );
            state = new BindingState.Ready(bindings);
        } catch (Throwable t) {
            state = BindingState.Unavailable.INSTANCE;
        }
        return state;
    }

    public static Optional<PosedCobblemonModel> extract(EntityRenderer<?, ?> renderer, LivingEntity entity) {
        if (!(ensureBindings() instanceof BindingState.Ready(Bindings b))) {
            return Optional.empty();
        }
        if (!b.posableRendererClass().isInstance(renderer) || !b.pokemonEntityClass().isInstance(entity)) {
            return Optional.empty();
        }
        try {
            Object entityModel = b.rendererGetModel().invoke(renderer);
            if (entityModel == null) {
                return Optional.empty();
            }
            Object pokemon = b.entityGetPokemon().invoke(entity);
            Object delegate = b.entityGetDelegate().invoke(entity);
            Optional<Object> posableOpt = Optional.empty();
            if (pokemon != null && delegate != null && b.posableStateClass().isInstance(delegate)) {
                Object species = b.pokemonGetSpecies().invoke(pokemon);
                if (species != null) {
                    Object speciesId = b.speciesGetResourceId().invoke(species);
                    if (speciesId instanceof Identifier id) {
                        posableOpt = Optional.ofNullable(b.repoGetPoser().invoke(b.modelRepoInstance(), id, delegate));
                    }
                }
            }
            if (posableOpt.isEmpty()) {
                posableOpt = Optional.ofNullable(b.entityModelGetPosableModel().invoke(entityModel));
            }
            if (posableOpt.isEmpty()) {
                return Optional.empty();
            }
            Object posableModel = posableOpt.get();
            if (b.posablePokemonModelClass().isInstance(entityModel)) {
                b.entityModelSetPosableModel().invoke(entityModel, posableModel);
            }
            Object ctx = b.entityModelGetContext().invoke(entityModel);
            if (ctx != null) {
                b.posableModelSetContext().invoke(posableModel, ctx);
            }
            b.entityModelSetupEntityTypeContext().invoke(entityModel, entity);
            b.posableModelSetDefault().invoke(posableModel);
            b.entityModelSetupAnim().invoke(entityModel, entity, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
            Object rawRoot = b.posableModelGetRootPart().invoke(posableModel);
            if (rawRoot instanceof ModelPart root) {
                return Optional.of(new PosedCobblemonModel(entityModel, posableModel, entity, root));
            }
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Cobblemon model extraction failed: {}", t.getMessage());
        }
        return Optional.empty();
    }
}
