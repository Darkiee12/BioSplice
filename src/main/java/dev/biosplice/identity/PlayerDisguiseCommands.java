package dev.biosplice.identity;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class PlayerDisguiseCommands {
    private PlayerDisguiseCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("biosplice")
                .then(Commands.literal("disguise")
                        .then(Commands.literal("name")
                                .then(Commands.argument("username", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            String username = StringArgumentType.getString(ctx, "username");
                                            PlayerDisguiseManager.applyByUsername(player, username);
                                            return 1;
                                        })))
                        .then(Commands.literal("url")
                                .then(Commands.argument("skin_url", StringArgumentType.string())
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            String url = StringArgumentType.getString(ctx, "skin_url");
                                            PlayerDisguiseManager.applyByUrl(player, url, false);
                                            return 1;
                                        })
                                        .then(Commands.literal("classic")
                                                .executes(ctx -> {
                                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                                    String url = StringArgumentType.getString(ctx, "skin_url");
                                                    PlayerDisguiseManager.applyByUrl(player, url, false);
                                                    return 1;
                                                }))
                                        .then(Commands.literal("slim")
                                                .executes(ctx -> {
                                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                                    String url = StringArgumentType.getString(ctx, "skin_url");
                                                    PlayerDisguiseManager.applyByUrl(player, url, true);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("clear")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    PlayerDisguiseManager.clearDisguise(player);
                                    return 1;
                                }))
                        .then(Commands.literal("restore")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    PlayerDisguiseManager.clearDisguise(player);
                                    return 1;
                                }))
                        .then(Commands.literal("status")
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    PlayerDisguiseState state = PlayerDisguiseManager.getDisguise(player.getUUID());
                                    if (state == null) {
                                        player.sendSystemMessage(Component.literal("[BioSplice] No active player disguise.")
                                                .withStyle(ChatFormatting.GRAY));
                                    } else if (state.hasOverrideName()) {
                                        player.sendSystemMessage(Component.literal("[BioSplice] Disguised as " + state.displayName() + " (" + (state.slim() ? "Slim" : "Classic") + ").")
                                                .withStyle(ChatFormatting.AQUA));
                                    } else {
                                        player.sendSystemMessage(Component.literal("[BioSplice] Custom skin URL active (" + (state.slim() ? "Slim" : "Classic") + ", original name kept).")
                                                .withStyle(ChatFormatting.AQUA));
                                    }
                                    return 1;
                                }))));
    }
}
