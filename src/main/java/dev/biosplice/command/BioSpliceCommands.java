package dev.biosplice.command;

import dev.biosplice.chimera.ChimeraAttachments;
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
                )
        );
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
