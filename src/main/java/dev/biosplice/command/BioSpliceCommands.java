package dev.biosplice.command;

import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.morph.MorphInteractionManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collection;

public final class BioSpliceCommands {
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
                )
        );
    }

    private static int stripGearSelf(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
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

    private static int unfuseSelf(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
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
