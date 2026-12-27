package dev.biosplice.client;

import net.minecraft.client.player.LocalPlayer;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.identity.MorphDisplayNameResolver;
import dev.biosplice.client.screen.BioConveyorControllerScreen;
import dev.biosplice.client.screen.CloneVatScreen;
import dev.biosplice.client.screen.CryoFreezerScreen;
import dev.biosplice.client.screen.DnaAnalyzerScreen;
import dev.biosplice.client.screen.DnaSplicerScreen;
import dev.biosplice.client.screen.GlobalBioLinkScreen;
import dev.biosplice.client.screen.LabManualScreen;
import dev.biosplice.client.screen.LabMonitorScreen;
import dev.biosplice.client.screen.CreativePodControllerScreen;
import dev.biosplice.client.screen.CreativeTraitControllerScreen;
import dev.biosplice.client.screen.PodControllerScreen;
import dev.biosplice.client.screen.TraitSplicerScreen;
import dev.biosplice.network.EggCrackExertionPayload;
import dev.biosplice.network.EggStageSyncPayload;
import dev.biosplice.client.screen.VialPurifierScreen;
import dev.biosplice.item.DnaVialItem;
import dev.biosplice.item.LabManualItem;
import dev.biosplice.network.AvatarMorphSyncPayload;
import dev.biosplice.network.AvatarRigProbeRequestPayload;
import dev.biosplice.network.BloodExtractorStatePayload;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.network.LabMonitorOpenPayload;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.LocalSkinSyncPayload;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.PlayerDisguiseFeedbackPayload;
import dev.biosplice.network.PlayerDisguiseSyncPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

public final class BioSpliceClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MorphDisplayNameResolver.registerClientLookup((entityId, uuid) -> {
            if (entityId <= -30000 || ClientDisguiseCache.isDisguiseSuppressed()) {
                return java.util.Optional.empty();
            }
            java.util.Optional<String> morphName = ClientMorphState.activeOverheadNameForEntity(entityId, uuid);
            if (ClientMorphState.hasCustomSubjectNameForEntity(entityId, uuid) && morphName.isPresent()) {
                return morphName;
            }
            if (uuid instanceof java.util.UUID resolvedUuid
                    && ClientDisguiseCache.getOverrideName(resolvedUuid) instanceof ClientDisguiseCache.OverrideName.Named(String disguiseName)
                    && !disguiseName.isBlank()) {
                return java.util.Optional.of(disguiseName);
            }
            if (morphName.isPresent()) {
                return morphName;
            }
            return ClientAvatarMorphController.activeDisplayLabel(entityId);
        });
        ClientPlayNetworking.registerGlobalReceiver(MorphSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientMorphState.update(payload)));
        ClientPlayNetworking.registerGlobalReceiver(AvatarRigProbeRequestPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientAvatarMorphController.handleProbeRequest(payload)));
        ClientPlayNetworking.registerGlobalReceiver(AvatarMorphSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientAvatarMorphController.handleMorphSync(payload)));
        ClientPlayNetworking.registerGlobalReceiver(dev.biosplice.network.AvatarBundleChunkS2CPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientAvatarMorphController.handleRemoteBundleChunk(payload)));
        ClientPlayNetworking.registerGlobalReceiver(MobMorphSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientMorphState.updateMobMorph(payload)));
        ClientPlayNetworking.registerGlobalReceiver(BloodExtractorStatePayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientMorphState.updateBloodExtractor(payload)));
        ClientPlayNetworking.registerGlobalReceiver(LeashSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientMorphState.updateLeashes(payload)));
        ClientPlayNetworking.registerGlobalReceiver(PlayerDisguiseSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientDisguiseCache.onSync(payload)));
        ClientPlayNetworking.registerGlobalReceiver(PlayerDisguiseFeedbackPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientDisguiseCache.onFeedback(payload)));
        ClientPlayNetworking.registerGlobalReceiver(LabMonitorOpenPayload.TYPE, (payload, context) ->
                context.client().execute(() -> context.client().setScreenAndShow(new LabMonitorScreen(payload.monitorPos(), payload.cameras()))));
        ClientPlayNetworking.registerGlobalReceiver(LocalSkinSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientDisguiseCache.registerLocalSkinBytes(payload.localKey(), payload.pngBytes())));
        ClientPlayNetworking.registerGlobalReceiver(GlobalBioLinkStatusPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientDisguiseCache.onBioLinkStatus(payload)));
        ClientPlayNetworking.registerGlobalReceiver(MountSteerApplyPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientMountSteering.onApply(payload)));
        ClientPlayNetworking.registerGlobalReceiver(dev.biosplice.network.ChamberStateSyncS2CPayload.TYPE, (payload, context) ->
                context.client().execute(() -> dev.biosplice.client.trait.ClientChamberCache.putState(payload)));
        ClientPlayNetworking.registerGlobalReceiver(dev.biosplice.network.ForceCloseChamberGuiS2CPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().gui.screen() instanceof TraitSplicerScreen ts && ts.controllerPos().equals(payload.pos())) {
                        ts.onClose();
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(dev.biosplice.network.ChamberLogSnapshotS2CPayload.TYPE, (payload, context) ->
                context.client().execute(() -> dev.biosplice.client.trait.ClientChamberCache.putLogSnapshot(payload.pos(), payload.entries())));
        ClientPlayNetworking.registerGlobalReceiver(dev.biosplice.network.ChamberLogAppendS2CPayload.TYPE, (payload, context) ->
                context.client().execute(() -> dev.biosplice.client.trait.ClientChamberCache.appendLog(payload.pos(), payload.entry())));
        ClientPlayNetworking.registerGlobalReceiver(dev.biosplice.network.TraitRegistrySyncS2CPayload.TYPE, (payload, context) ->
                context.client().execute(() -> dev.biosplice.domain.trait.TraitRegistry.instance().applySyncedSnapshot(payload.traits(), payload.profiles())));
        ClientPlayNetworking.registerGlobalReceiver(dev.biosplice.network.TraitAbilityCooldownS2CPayload.TYPE, (payload, context) ->
                context.client().execute(() -> dev.biosplice.client.trait.ClientTraitAbilityWheel.onCooldownSync(payload)));
        ClientPlayNetworking.registerGlobalReceiver(EggStageSyncPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientEggState.update(payload)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(() -> {
                    ClientMorphState.reset(client);
                    ClientEggState.reset();
                    ClientAvatarMorphController.reset();
                    ClientDisguiseCache.reset();
                    ClientCctvController.exitFeed(client);
                    ClientMountSteering.reset();
                    dev.biosplice.client.trait.ClientChamberCache.clearAll();
                    dev.biosplice.client.trait.ClientTraitAbilityWheel.reset();
                    BlueprintHologramRenderer.resetCaches();
                    BioSpliceMorphLayer.resetCaches();
                    MobMorphRigLayer.reset();
                    ClientMobTextureCache.reset();
                    DirectionalMorphSkinCache.reset();
                    BfsFeatureTextureCache.reset();
                    CloneVatScreen.clearDrafts();
                    dev.biosplice.util.ScopedCacheRegistry.clearScope(dev.biosplice.util.CacheScope.CLIENT_SESSION);
                }));

        final int[] eggCrackTickCounter = {0};
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean canExertEgg = client.player != null
                    && client.mouseHandler.isMouseGrabbed()
                    && (ClientEggState.isIncubating()
                    || (!ClientEggState.isActive() && client.player.isInvisible() && client.player.isNoGravity()));
            if (canExertEgg) {
                eggCrackTickCounter[0]++;
                if (eggCrackTickCounter[0] >= 4) {
                    boolean movePressed = client.options.keyUp.isDown()
                            || client.options.keyDown.isDown()
                            || client.options.keyLeft.isDown()
                            || client.options.keyRight.isDown()
                            || client.options.keyJump.isDown();
                    boolean hitPressed = client.options.keyAttack.isDown() || client.options.keyUse.isDown();
                    if (hitPressed) {
                        eggCrackTickCounter[0] = 0;
                        ClientEggState.triggerLocalExertion(true);
                        ClientPlayNetworking.send(new EggCrackExertionPayload(EggCrackExertionPayload.ACTION_HIT));
                    } else if (movePressed) {
                        eggCrackTickCounter[0] = 0;
                        ClientEggState.triggerLocalExertion(false);
                        ClientPlayNetworking.send(new EggCrackExertionPayload(EggCrackExertionPayload.ACTION_MOVE));
                    }
                }
            } else {
                eggCrackTickCounter[0] = 0;
            }
            if (!(client.player instanceof LocalPlayer)) {
                return;
            }
            ClientMorphState.clientTick(client);
            ClientEggState.clientTick(client);
            ClientAvatarMorphController.clientTick(client);
            ClientCctvController.clientTick(client);
            ClientMountSteering.clientTick(client);
            ClientDroneCarryController.clientTick(client);
            dev.biosplice.client.trait.ClientTraitAbilityWheel.clientTick(client);
        });

        dev.biosplice.client.trait.ClientTraitAbilityWheel.init();
        HudElementRegistry.addLast(BioSpliceRegistries.id("morph_visor"), new BioSpliceHudOverlay());
        HudElementRegistry.addLast(BioSpliceRegistries.id("trait_ability_hud"), dev.biosplice.client.trait.ClientTraitAbilityWheel::renderHud);
        LevelRenderEvents.COLLECT_SUBMITS.register(BlueprintHologramRenderer::collectSubmits);
        BlockEntityRenderers.register(BioSpliceRegistries.LAB_MONITOR_BE, LabMonitorRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.DNA_ANALYZER_BE, DnaAnalyzerRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.BIO_INTAKE_PORT_BE, BioIntakePortRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.DNA_SPLICER_BE, DnaSplicerRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.CRYO_FREEZER_BE, CryoFreezerRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.BLOOD_EXTRACTOR_BE, BloodExtractorRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_BE, BioConveyorControllerRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BE, BioFusionControllerRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.CLONE_VAT_CONTROLLER_BE, CloneVatControllerRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.TISSUE_AUTOCLAVE_BE, TissueAutoclaveRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.SAMPLE_EXTRACTOR_BE, SampleExtractorRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.VIAL_PURIFIER_BE, VialPurifierRenderer::new);
        BlockEntityRenderers.register(BioSpliceRegistries.GENE_SCULPTOR_BE, dev.biosplice.client.trait.GeneSculptorBlockEntityRenderer::new);

        MenuScreens.register(BioSpliceRegistries.CRYO_FREEZER_MENU, CryoFreezerScreen::new);
        MenuScreens.register(BioSpliceRegistries.DNA_ANALYZER_MENU, DnaAnalyzerScreen::new);
        MenuScreens.register(BioSpliceRegistries.DNA_SPLICER_MENU, DnaSplicerScreen::new);
        MenuScreens.register(BioSpliceRegistries.VIAL_PURIFIER_MENU, VialPurifierScreen::new);
        MenuScreens.register(BioSpliceRegistries.POD_CONTROLLER_MENU, PodControllerScreen::new);
        MenuScreens.register(BioSpliceRegistries.TRAIT_SPLICER_MENU, TraitSplicerScreen::new);
        MenuScreens.register(BioSpliceRegistries.CREATIVE_POD_CONTROLLER_MENU, CreativePodControllerScreen::new);
        MenuScreens.register(BioSpliceRegistries.CREATIVE_TRAIT_CONTROLLER_MENU, CreativeTraitControllerScreen::new);
        MenuScreens.register(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_MENU, BioConveyorControllerScreen::new);
        MenuScreens.register(BioSpliceRegistries.DNA_RECONFIGURATOR_MENU, GlobalBioLinkScreen::new);
        MenuScreens.register(BioSpliceRegistries.CLONE_VAT_MENU, CloneVatScreen::new);
        MenuScreens.register(BioSpliceRegistries.DRONE_INVENTORY_MENU, dev.biosplice.client.screen.DroneInventoryScreen::new);
        net.minecraft.client.renderer.entity.EntityRenderers.register(BioSpliceRegistries.LAB_ASSIST_DRONE_ENTITY, LabAssistDroneRenderer::new);
        LabManualItem.clientOpener = () -> Minecraft.getInstance().setScreenAndShow(new LabManualScreen());
        LabManualItem.clientBlockUseHandler = BlueprintHologramRenderer::handleManualBlockUse;
        LabManualItem.clientShiftAirUseHandler = BlueprintHologramRenderer::handleManualShiftAirUse;
        dev.biosplice.item.CreativeBioHammerItem.clientHologramUseHandler = BlueprintHologramRenderer::handleCreativeHammerUse;
        dev.biosplice.item.CreativeBioHammerItem.clientShiftAirUseHandler = BlueprintHologramRenderer::handleManualShiftAirUse;
        DnaVialItem.clientGameTimeSupplier = () -> Minecraft.getInstance().level instanceof net.minecraft.client.multiplayer.ClientLevel clientLevel
                ? clientLevel.getGameTime()
                : 0L;

        LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, registrationHelper, context) -> {
            if (entityRenderer instanceof AvatarRenderer<?> avatarRenderer) {
                registrationHelper.register(new BioSpliceMorphLayer(avatarRenderer));
                registrationHelper.register(new ChimeraRenderLayer<>(avatarRenderer));
            } else {
                registerMobRigLayer(entityRenderer, registrationHelper);
            }
        });

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            registerNoOpSquidUpdater("squid");
            registerNoOpSquidUpdater("glow_squid");
        });

        BioSpliceMod.LOGGER.info("BioSplice client initialized");
    }

    @SuppressWarnings("unchecked")
    private static void registerNoOpSquidUpdater(String entityPath) {
        net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                .getOptional(net.minecraft.resources.Identifier.withDefaultNamespace(entityPath))
                .ifPresent(type -> dev.tocraft.walkers.api.model.EntityUpdaters.register(
                        (net.minecraft.world.entity.EntityType<net.minecraft.world.entity.LivingEntity>) type,
                        (player, entity) -> {}
                ));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void registerMobRigLayer(
            net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> renderer,
            LivingEntityRenderLayerRegistrationCallback.RegistrationHelper helper
    ) {
        helper.register(new MobMorphRigLayer(renderer));
        helper.register(new ChimeraRenderLayer(renderer));
    }
}
