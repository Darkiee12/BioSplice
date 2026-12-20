package dev.biosplice;

import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.command.BioSpliceCommands;
import dev.biosplice.compat.cobblemon.CobblemonCompatAdapter;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.identity.LocalSkinRegistry;
import dev.biosplice.identity.PlayerDisguiseManager;
import dev.biosplice.morph.MorphConversionHandler;
import dev.biosplice.morph.MorphEcologyHandler;
import dev.biosplice.morph.MorphInteractionManager;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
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
        BioSpliceCommands.init();
        CobblemonCompatAdapter.registerIfLoaded();
        MorphManager.init();
        MorphInteractionManager.init();
        MorphEcologyHandler.init();
        MorphConversionHandler.init();
        AssemblyLockManager.init();
        PlayerDisguiseManager.init();
        LocalSkinRegistry.init();
        ServerTickEvents.END_LEVEL_TICK.register(AirlockDoorBlock::tickProximitySensors);
        LOGGER.info("BioSplice initialized for Minecraft 26.3");
    }
}
