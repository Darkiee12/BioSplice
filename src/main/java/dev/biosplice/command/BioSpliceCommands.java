package dev.biosplice.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.domain.containment.IncubationSpecies;
import dev.biosplice.domain.trait.AnatomySculpt;
import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.TraitConflictEngine;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.trait.PackInventoryHandler;
import net.minecraft.resources.Identifier;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.SpinePosture;
import dev.biosplice.morph.EggIncubationHandler;
import dev.biosplice.morph.MorphInteractionManager;
import dev.biosplice.trait.TraitAttachments;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class BioSpliceCommands {
    private static List<String> traitKeys() {
        return TraitRegistry.instance().allTraits().stream()
                .map(def -> def.id().getPath())
                .sorted()
                .toList();
    }
    private static final List<String> POSTURE_KEYS = List.of("upright", "horizontal");
    private static final List<String> INCUBATION_KEYS = Arrays.stream(IncubationSpecies.values())
            .map(species -> species.name().toLowerCase(Locale.ROOT))
            .toList();

    private BioSpliceCommands() {}

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("biosplice")
                        .then(Commands.literal("unfuse")
                                .executes(ctx -> unfuseSelf(ctx.getSource()))
                                .then(Commands.argument("targets", EntityArgument.entities())
                                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                        .executes(ctx -> unfuseTargets(
                                                ctx.getSource(),
                                                EntityArgument.getEntities(ctx, "targets")
                                        ))
                                )
                        )
                        .then(Commands.literal("stripgear")
                                .executes(ctx -> stripGearSelf(ctx.getSource()))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                        .executes(ctx -> stripGearTargets(
                                                ctx.getSource(),
                                                EntityArgument.getPlayers(ctx, "targets")
                                        ))
                                )
                        )
                        .then(Commands.literal("pack")
                                .executes(ctx -> openPackStorage(ctx.getSource()))
                        )
                        .then(Commands.literal("trait")
                                .executes(ctx -> traitStatus(ctx.getSource()))
                                .then(Commands.literal("status")
                                        .executes(ctx -> traitStatus(ctx.getSource()))
                                )
                                .then(Commands.literal("list")
                                        .executes(ctx -> traitList(ctx.getSource()))
                                )
                                .then(Commands.literal("clear")
                                        .executes(ctx -> traitClear(ctx.getSource()))
                                )
                                .then(Commands.literal("add")
                                        .then(Commands.argument("trait", StringArgumentType.word())
                                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(traitKeys(), builder))
                                                .executes(ctx -> traitAdd(ctx.getSource(), StringArgumentType.getString(ctx, "trait")))
                                        )
                                )
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("trait", StringArgumentType.word())
                                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(traitKeys(), builder))
                                                .executes(ctx -> traitRemove(ctx.getSource(), StringArgumentType.getString(ctx, "trait")))
                                        )
                                )
                                .then(Commands.literal("spine")
                                        .then(Commands.argument("posture", StringArgumentType.word())
                                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(POSTURE_KEYS, builder))
                                                .executes(ctx -> traitSpine(ctx.getSource(), StringArgumentType.getString(ctx, "posture")))
                                        )
                                )
                                .then(Commands.literal("saddle")
                                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                .executes(ctx -> traitSaddle(ctx.getSource(), BoolArgumentType.getBool(ctx, "enabled")))
                                        )
                                )
                                .then(Commands.literal("leash")
                                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                .executes(ctx -> traitLeash(ctx.getSource(), BoolArgumentType.getBool(ctx, "enabled")))
                                        )
                                )
                        )
                        .then(Commands.literal("incubate")
                                .executes(ctx -> incubateStatus(ctx.getSource()))
                                .then(Commands.literal("status")
                                        .executes(ctx -> incubateStatus(ctx.getSource()))
                                )
                                .then(Commands.literal("hatch")
                                        .executes(ctx -> incubateHatch(ctx.getSource()))
                                )
                                .then(Commands.literal("cancel")
                                        .executes(ctx -> incubateCancel(ctx.getSource()))
                                )
                                .then(Commands.argument("species", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(INCUBATION_KEYS, builder))
                                        .executes(ctx -> incubateStart(ctx.getSource(), StringArgumentType.getString(ctx, "species")))
                                )
                        )
                )
        );
    }

    private static int openPackStorage(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!PackInventoryHandler.openPack(player)) {
            source.sendFailure(Component.literal("You need the Pack Saddle Storage trait to open pack storage."));
            return 0;
        }
        return 1;
    }

    private static int traitStatus(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        PlayerTraitProfile profile = TraitAttachments.get(player);
        String activeList = profile.traits().isEmpty()
                ? "none"
                : profile.traits().stream().map(Identifier::toString).sorted().collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.literal(
                "Traits (" + profile.traits().size() + "): " + activeList
                        + " | spine=" + profile.sculpt().posture().name().toLowerCase(Locale.ROOT)
                        + " | saddle=" + profile.allowSaddleRiding()
                        + " | leash=" + profile.allowLeashing()
        ), false);
        return 1;
    }

    private static int traitList(CommandSourceStack source) {
        TraitRegistry registry = TraitRegistry.instance();
        String catalog = registry.allTraits().stream()
                .map(t -> t.id().getPath() + " [" + t.category().badge() + "/" + t.polarity().badge() + "]")
                .sorted()
                .collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.literal("Available traits (" + registry.allTraits().size() + "): " + catalog), false);
        return registry.allTraits().size();
    }

    private static int traitClear(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        TraitAttachments.set(player, PlayerTraitProfile.EMPTY);
        source.sendSuccess(() -> Component.literal("Cleared all removable traits and reset spine posture to upright."), false);
        return 1;
    }

    private static int traitAdd(CommandSourceStack source, String rawKey) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        TraitRegistry registry = TraitRegistry.instance();
        Optional<TraitDefinition> defOpt = registry.findByKeyOrId(rawKey);
        if (defOpt.isEmpty()) {
            source.sendFailure(Component.literal("Unknown trait: " + rawKey + ". Run /biosplice trait list."));
            return 0;
        }
        TraitDefinition def = defOpt.get();
        PlayerTraitProfile current = TraitAttachments.get(player);
        if (current.hasTrait(def.id())) {
            source.sendFailure(Component.literal("Trait already active: " + def.id()));
            return 0;
        }
        List<Identifier> replaced = TraitConflictEngine.conflictsFor(def.id(), current.traits(), registry);
        PlayerTraitProfile next = current.withTrainedTrait(def.id(), registry);
        TraitAttachments.set(player, next);
        String suffix = replaced.isEmpty() ? "" : " (replaced: " + replaced.stream().map(Identifier::getPath).collect(Collectors.joining(", ")) + ")";
        source.sendSuccess(() -> Component.literal("Added trait " + def.displayNameText() + suffix + "."), false);
        return 1;
    }

    private static int traitRemove(CommandSourceStack source, String rawKey) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        TraitRegistry registry = TraitRegistry.instance();
        Optional<TraitDefinition> defOpt = registry.findByKeyOrId(rawKey);
        if (defOpt.isEmpty()) {
            source.sendFailure(Component.literal("Unknown trait: " + rawKey));
            return 0;
        }
        TraitDefinition def = defOpt.get();
        PlayerTraitProfile current = TraitAttachments.get(player);
        if (!current.hasTrait(def.id())) {
            source.sendFailure(Component.literal("Trait not active: " + def.id()));
            return 0;
        }
        if (!TraitConflictEngine.canRemove(def.id(), registry)) {
            source.sendFailure(Component.literal(def.displayNameText() + " is an essential trait and cannot be removed; swap it with a conflicting trait instead."));
            return 0;
        }
        PlayerTraitProfile next = current.withRemovedTrait(def.id(), registry);
        TraitAttachments.set(player, next);
        source.sendSuccess(() -> Component.literal("Removed trait " + def.displayNameText() + "."), false);
        return 1;
    }

    private static int traitSpine(CommandSourceStack source, String rawPosture) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SpinePosture targetPosture = switch (rawPosture.toLowerCase(Locale.ROOT)) {
            case "upright" -> SpinePosture.UPRIGHT;
            case "horizontal" -> SpinePosture.HORIZONTAL;
            default -> null;
        };
        if (!(targetPosture instanceof SpinePosture posture)) {
            source.sendFailure(Component.literal("Invalid spine posture: " + rawPosture + " (use upright or horizontal)."));
            return 0;
        }
        PlayerTraitProfile current = TraitAttachments.get(player);
        AnatomySculpt prevSculpt = current.sculpt();
        AnatomySculpt nextSculpt = new AnatomySculpt(
                prevSculpt.headScale(),
                prevSculpt.torsoScale(),
                prevSculpt.armScale(),
                prevSculpt.legScale(),
                prevSculpt.spineScale(),
                posture
        );
        Identifier targetSpine = posture == SpinePosture.HORIZONTAL ? BuiltInTraits.HORIZONTAL_SPINE : BuiltInTraits.UPRIGHT_SPINE;
        PlayerTraitProfile candidate = current.withTrainedTrait(targetSpine, TraitRegistry.instance());
        return switch (candidate.validate()) {
            case PlayerTraitProfile.ValidationResult.Invalid invalid -> {
                source.sendFailure(Component.literal("Cannot switch spine posture: " + invalid.reason()));
                yield 0;
            }
            case PlayerTraitProfile.ValidationResult.Valid valid -> {
                TraitAttachments.set(player, valid.profile());
                source.sendSuccess(() -> Component.literal("Spine posture set to " + posture.name().toLowerCase(Locale.ROOT) + "."), false);
                yield 1;
            }
        };
    }

    private static int traitSaddle(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        PlayerTraitProfile current = TraitAttachments.get(player);
        PlayerTraitProfile next = new PlayerTraitProfile(current.sculpt(), current.traits(), enabled, current.allowLeashing());
        TraitAttachments.set(player, next);
        source.sendSuccess(() -> Component.literal("Saddle riding consent set to " + enabled + "."), false);
        return 1;
    }

    private static int traitLeash(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        PlayerTraitProfile current = TraitAttachments.get(player);
        PlayerTraitProfile next = new PlayerTraitProfile(current.sculpt(), current.traits(), current.allowSaddleRiding(), enabled);
        TraitAttachments.set(player, next);
        source.sendSuccess(() -> Component.literal("Leashing consent set to " + enabled + "."), false);
        return 1;
    }

    private static int incubateStatus(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        source.sendSuccess(() -> Component.literal(EggIncubationHandler.statusSummary(player)), false);
        return 1;
    }

    private static int incubateStart(CommandSourceStack source, String rawSpecies) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        String norm = rawSpecies.toLowerCase(Locale.ROOT);
        if (norm.contains("dragon")) {
            source.sendFailure(Component.literal("Ender Dragon egg incubation is explicitly excluded."));
            return 0;
        }
        IncubationSpecies species = switch (norm) {
            case "turtle", "turtle_egg" -> IncubationSpecies.TURTLE_EGG;
            case "sniffer", "sniffer_egg" -> IncubationSpecies.SNIFFER_EGG;
            case "ghast", "dried_ghast", "happy_ghast" -> IncubationSpecies.DRIED_GHAST;
            case "frog", "tadpole", "frogspawn" -> IncubationSpecies.FROGSPAWN;
            default -> null;
        };
        if (!(species instanceof IncubationSpecies resolved)) {
            source.sendFailure(Component.literal("Unknown incubation species: " + rawSpecies + " (use turtle_egg, sniffer_egg, dried_ghast, or frogspawn)."));
            return 0;
        }
        return switch (EggIncubationHandler.startIncubation(player, resolved)) {
            case EggIncubationHandler.StartResult.Started started -> {
                source.sendSuccess(() -> Component.literal(
                        "Started " + started.species().name().toLowerCase(Locale.ROOT)
                                + " incubation at " + started.pos().toShortString() + "."
                ), false);
                yield 1;
            }
            case EggIncubationHandler.StartResult.Rejected rejected -> {
                source.sendFailure(Component.literal(rejected.reason()));
                yield 0;
            }
        };
    }

    private static int incubateHatch(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!EggIncubationHandler.forceHatch(player)) {
            source.sendFailure(Component.literal("You are not currently incubating an egg."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Egg hatched immediately."), false);
        return 1;
    }

    private static int incubateCancel(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!EggIncubationHandler.cancelIncubation(player)) {
            source.sendFailure(Component.literal("You are not currently incubating an egg."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Cancelled egg incubation."), false);
        return 1;
    }

    private static int stripGearSelf(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        int removed = MorphInteractionManager.stripMobGear(source.getLevel(), player);
        if (removed == 0) {
            source.sendFailure(Component.literal("You have no attached mob gear to remove."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Removed attached mob gear and returned it to your inventory."), false);
        return removed;
    }

    private static int stripGearTargets(CommandSourceStack source, Collection<ServerPlayer> targets) {
        int clearedPlayers = 0;
        for (ServerPlayer target : targets) {
            if (MorphInteractionManager.stripMobGear(source.getLevel(), target) > 0) {
                clearedPlayers++;
            }
        }
        if (clearedPlayers == 0) {
            source.sendFailure(Component.literal("No targeted players had attached mob gear."));
            return 0;
        }
        int finalCleared = clearedPlayers;
        source.sendSuccess(() -> Component.literal("Removed attached mob gear from " + finalCleared + " player(s)."), true);
        return clearedPlayers;
    }

    private static int unfuseSelf(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!ChimeraAttachments.hasChimera(player)) {
            source.sendFailure(Component.literal("You have no fusion traits attached."));
            return 0;
        }
        ChimeraAttachments.clear(player);
        source.sendSuccess(() -> Component.literal("Cleared fusion traits."), true);
        return 1;
    }

    private static int unfuseTargets(CommandSourceStack source, Collection<? extends Entity> targets) {
        int cleared = 0;
        for (Entity entity : targets) {
            if (entity instanceof LivingEntity living && ChimeraAttachments.hasChimera(living)) {
                ChimeraAttachments.clear(living);
                cleared++;
            }
        }
        if (cleared == 0) {
            source.sendFailure(Component.literal("No targeted entities had fusion traits."));
            return 0;
        }
        int finalCleared = cleared;
        source.sendSuccess(() -> Component.literal("Cleared fusion traits from " + finalCleared + " target(s)."), true);
        return cleared;
    }
}
