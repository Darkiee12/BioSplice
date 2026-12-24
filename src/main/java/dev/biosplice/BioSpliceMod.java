package dev.biosplice;

import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.block.BloodExtractorBlockEntity;
import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.command.BioSpliceCommands;
import dev.biosplice.compat.cobblemon.CobblemonCompatAdapter;
import dev.biosplice.compat.cobblemon.CobblemonPokeBallHandler;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.identity.AvatarBundleRegistry;
import dev.biosplice.identity.LocalSkinRegistry;
import dev.biosplice.identity.PlayerDisguiseManager;
import dev.biosplice.item.BioSwabItem;
import dev.biosplice.item.CreativeBioSwabItem;
import dev.biosplice.morph.ArmorStandMorphHandler;
import dev.biosplice.morph.BucketedPlayerHandler;
import dev.biosplice.morph.BeeNestShelterHandler;
import dev.biosplice.morph.CreeperMorphHandler;
import dev.biosplice.morph.EggIncubationHandler;
import dev.biosplice.morph.MorphBehaviorGapsHandler;
import dev.biosplice.morph.MorphConversionHandler;
import dev.biosplice.morph.MorphEcologyHandler;
import dev.biosplice.morph.MorphReproductionHandler;
import dev.biosplice.morph.MorphInteractionManager;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.trait.TraitAttachments;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.network.TraitRegistrySyncS2CPayload;
import dev.biosplice.trait.TraitRuntimeHandler;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import dev.biosplice.util.CacheScope;
import dev.biosplice.util.ScopedCacheRegistry;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BioSpliceMod implements ModInitializer {
    public static final String MOD_ID = "biosplice";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        BioSpliceConfig.load();
        BioSpliceRegistries.init();
        ChimeraAttachments.init();
        TraitAttachments.init();
        BioSpliceCommands.init();
        CobblemonCompatAdapter.registerIfLoaded();
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (player.isSpectator() || !(entity instanceof LivingEntity living)) {
                return InteractionResult.PASS;
            }
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof BioSwabItem || stack.getItem() instanceof CreativeBioSwabItem) {
                return stack.getItem().interactLivingEntity(stack, player, living, hand);
            }
            return InteractionResult.PASS;
        });
        MorphManager.init();
        MorphInteractionManager.init();
        BeeNestShelterHandler.init();
        CobblemonPokeBallHandler.init();
        ArmorStandMorphHandler.init();
        BucketedPlayerHandler.init();
        CreeperMorphHandler.init();
        MorphEcologyHandler.init();
        MorphReproductionHandler.init();
        MorphConversionHandler.init();
        MorphBehaviorGapsHandler.init();
        EggIncubationHandler.init();
        TraitRuntimeHandler.init();
        AssemblyLockManager.init();
        PlayerDisguiseManager.init();
        LocalSkinRegistry.init();
        AvatarBundleRegistry.init();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> TraitRegistry.instance().reloadFromResourceManager(server.getResourceManager()));
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (success) {
                TraitRegistry.instance().reloadFromResourceManager(resourceManager);
                TraitRegistrySyncS2CPayload sync = new TraitRegistrySyncS2CPayload(
                        TraitRegistry.instance().snapshotTraits(),
                        TraitRegistry.instance().snapshotProfiles()
                );
                for (var p : server.getPlayerList().getPlayers()) {
                    ServerPlayNetworking.send(p, sync);
                }
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                ServerPlayNetworking.send(handler.getPlayer(), new TraitRegistrySyncS2CPayload(
                        TraitRegistry.instance().snapshotTraits(),
                        TraitRegistry.instance().snapshotProfiles()
                ))
        );
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ScopedCacheRegistry.clearScope(CacheScope.SERVER_LIFECYCLE));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() instanceof net.minecraft.server.level.ServerPlayer disconnected) {
                BloodExtractorBlockEntity.onPlayerDisconnect(disconnected.getUUID());
            }
        });
        ServerTickEvents.END_LEVEL_TICK.register(AirlockDoorBlock::tickProximitySensors);
        LOGGER.info("BioSplice initialized for Minecraft 26.3");
    }
}
