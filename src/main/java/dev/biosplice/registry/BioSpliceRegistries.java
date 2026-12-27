package dev.biosplice.registry;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.block.BioConveyorBeltBlock;
import dev.biosplice.block.BioConveyorControllerBlock;
import dev.biosplice.block.BioConveyorControllerBlockEntity;
import dev.biosplice.block.BioFusionControllerBlock;
import dev.biosplice.block.BioFusionControllerBlockEntity;
import dev.biosplice.block.BioEmitterArmBlock;
import dev.biosplice.block.BioFluidPumpBlock;
import dev.biosplice.block.BioFluidPumpBlockEntity;
import dev.biosplice.block.BioIntakeGateBlock;
import dev.biosplice.block.BioIntakePortBlock;
import dev.biosplice.block.BioIntakePortBlockEntity;
import dev.biosplice.block.BioPipeBlock;
import dev.biosplice.block.BloodExtractorBlock;
import dev.biosplice.block.BloodExtractorBlockEntity;
import dev.biosplice.block.CloneVatControllerBlock;
import dev.biosplice.block.CloneVatControllerBlockEntity;
import dev.biosplice.block.CloneVatGlassProxyBlock;
import dev.biosplice.block.CloneVatIntakeBlock;
import dev.biosplice.block.CloneVatIntakeBlockEntity;
import dev.biosplice.block.ContainmentGlassBlock;
import dev.biosplice.block.ContainmentGlassCubeBlock;
import dev.biosplice.block.CreativePodControllerBlock;
import dev.biosplice.block.CreativeTraitControllerBlock;
import dev.biosplice.block.CryoFreezerBlock;
import dev.biosplice.block.CryoFreezerBlockEntity;
import dev.biosplice.block.DissolutionBoothCoreBlock;
import dev.biosplice.block.BioLinkRouterBlock;
import dev.biosplice.block.DnaAnalyzerBlock;
import dev.biosplice.block.DnaAnalyzerBlockEntity;
import dev.biosplice.block.DnaReconfiguratorBlock;
import dev.biosplice.block.DnaReconfiguratorBlockEntity;
import dev.biosplice.block.DnaSplicerBlock;
import dev.biosplice.block.DnaSplicerBlockEntity;
import dev.biosplice.block.BioIncubatorBlock;
import dev.biosplice.block.GeneSculptorBlock;
import dev.biosplice.block.DroneStationCoreBlock;
import dev.biosplice.block.DroneStationCoreBlockEntity;
import dev.biosplice.block.DroneSupplyBayBlock;
import dev.biosplice.block.DroneSupplyBayBlockEntity;
import dev.biosplice.drone.LabAssistDroneEntity;
import dev.biosplice.drone.StasisParalyzeEffect;
import dev.biosplice.block.UplinkDishBlock;
import dev.biosplice.block.LabCameraBlock;
import dev.biosplice.block.LabCasingBlock;
import dev.biosplice.block.LabMonitorBlock;
import dev.biosplice.block.LabMonitorBlockEntity;
import dev.biosplice.block.PerfusionReservoirBlock;
import dev.biosplice.block.PerfusionReservoirBlockEntity;
import dev.biosplice.block.PerfusionTubingBlock;
import dev.biosplice.block.RestraintArmBlock;
import dev.biosplice.block.SampleExtractorBlock;
import dev.biosplice.block.SampleExtractorBlockEntity;
import dev.biosplice.block.StasisHelmetRigBlock;
import dev.biosplice.block.TissueAutoclaveBlock;
import dev.biosplice.block.TissueAutoclaveBlockEntity;
import dev.biosplice.block.TransformationPodBlock;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.block.VialPurifierBlock;
import dev.biosplice.block.VialPurifierBlockEntity;
import dev.biosplice.block.WaterDeionizerBlock;
import dev.biosplice.block.WaterDeionizerBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.item.BioHammerItem;
import dev.biosplice.item.BioMaterialItem;
import dev.biosplice.item.PurifiableMaterialItem;
import dev.biosplice.item.BioSwabItem;
import dev.biosplice.item.BloodSampleItem;
import dev.biosplice.item.BloodSyringeItem;
import dev.biosplice.item.CreativeBioSwabItem;
import dev.biosplice.item.DnaVialItem;
import dev.biosplice.item.LabManualItem;
import dev.biosplice.item.SplicedVialItem;
import dev.biosplice.menu.BioConveyorControllerMenu;
import dev.biosplice.menu.CloneVatMenu;
import dev.biosplice.menu.CryoFreezerMenu;
import dev.biosplice.menu.DnaAnalyzerMenu;
import dev.biosplice.menu.DnaReconfiguratorMenu;
import dev.biosplice.menu.DnaSplicerMenu;
import dev.biosplice.menu.DroneInventoryMenu;
import dev.biosplice.menu.CreativePodControllerMenu;
import dev.biosplice.menu.CreativeTraitControllerMenu;
import dev.biosplice.menu.PodControllerMenu;
import dev.biosplice.menu.VialPurifierMenu;
import dev.biosplice.identity.PlayerDisguiseManager;
import dev.biosplice.network.AvatarMorphSyncPayload;
import dev.biosplice.network.AvatarRigProbeRequestPayload;
import dev.biosplice.network.AvatarRigReportPayload;
import dev.biosplice.network.BloodExtractorStatePayload;
import dev.biosplice.network.BlueprintInstantBuildPayload;
import dev.biosplice.network.CloneVatActionPayload;
import dev.biosplice.network.CloneVatSynthesizePayload;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.network.GlobalBioLinkSynthesizePayload;
import dev.biosplice.network.LabMonitorOpenPayload;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.LocalSkinSyncPayload;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.MountSteerInputPayload;
import dev.biosplice.network.PlayerDisguiseFeedbackPayload;
import dev.biosplice.network.PlayerDisguiseRequestPayload;
import dev.biosplice.network.PlayerDisguiseSyncPayload;
import dev.biosplice.blueprint.LabBlueprintCatalog;
import dev.biosplice.network.BlueprintInstantBuildPayload;
import dev.biosplice.network.CreativePodSelectPayload;
import dev.biosplice.network.CreativeTraitActionPayload;
import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.menu.TraitSplicerMenu;
import dev.biosplice.morph.EggIncubationHandler;
import dev.biosplice.morph.IncubatingEggComponent;
import dev.biosplice.network.EggCrackExertionPayload;
import dev.biosplice.network.PodStartPayload;
import dev.biosplice.network.ChamberAbortC2SPayload;
import dev.biosplice.network.ChamberLogAppendS2CPayload;
import dev.biosplice.network.ChamberLogSnapshotS2CPayload;
import dev.biosplice.network.ChamberRemoveTraitC2SPayload;
import dev.biosplice.network.ChamberStartAnalyzeC2SPayload;
import dev.biosplice.network.ChamberStartTrainC2SPayload;
import dev.biosplice.network.ChamberStateSyncS2CPayload;
import dev.biosplice.network.ForceCloseChamberGuiS2CPayload;
import dev.biosplice.network.TraitRegistrySyncS2CPayload;
import dev.biosplice.network.TraitSplicerActionPayload;
import dev.biosplice.network.UseMobAbilityPayload;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.providers.number.ints.ConstantValue;

public final class BioSpliceRegistries {
    public static final ResourceKey<DamageType> DNA_REJECTION_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, id("dna_rejection"));
    public static final ResourceKey<DamageType> CONTAINMENT_BREACH_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, id("containment_breach"));
    public static final ResourceKey<DamageType> ARMOR_STAND_DESPAWN_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, id("armor_stand_despawn"));

    public static final DataComponentType<DnaVialComponent> DNA_VIAL_COMPONENT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("dna_vial"),
            DataComponentType.<DnaVialComponent>builder().persistent(DnaVialComponent.CODEC).networkSynchronized(DnaVialComponent.STREAM_CODEC).build()
    );

    public static final DataComponentType<SplicedVialComponent> SPLICED_VIAL_COMPONENT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("spliced_vial"),
            DataComponentType.<SplicedVialComponent>builder().persistent(SplicedVialComponent.CODEC).networkSynchronized(SplicedVialComponent.STREAM_CODEC).build()
    );

    public static final DataComponentType<CreativeBioSwabItem.SwabMode> CREATIVE_SWAB_MODE_COMPONENT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("creative_swab_mode"),
            DataComponentType.<CreativeBioSwabItem.SwabMode>builder().persistent(CreativeBioSwabItem.SwabMode.CODEC).networkSynchronized(CreativeBioSwabItem.SwabMode.STREAM_CODEC).build()
    );

    public static final DataComponentType<dev.biosplice.morph.ArmorStandPlayerComponent> ARMOR_STAND_PLAYER_COMPONENT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("armor_stand_player"),
            DataComponentType.<dev.biosplice.morph.ArmorStandPlayerComponent>builder()
                    .persistent(dev.biosplice.morph.ArmorStandPlayerComponent.CODEC)
                    .networkSynchronized(dev.biosplice.morph.ArmorStandPlayerComponent.STREAM_CODEC)
                    .build()
    );

    public static final DataComponentType<dev.biosplice.morph.BucketedPlayerComponent> BUCKETED_PLAYER_COMPONENT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("bucketed_player"),
            DataComponentType.<dev.biosplice.morph.BucketedPlayerComponent>builder()
                    .persistent(dev.biosplice.morph.BucketedPlayerComponent.CODEC)
                    .networkSynchronized(dev.biosplice.morph.BucketedPlayerComponent.STREAM_CODEC)
                    .build()
    );

    public static final DataComponentType<IncubatingEggComponent> INCUBATING_EGG_COMPONENT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, id("incubating_egg"),
            DataComponentType.<IncubatingEggComponent>builder()
                    .persistent(IncubatingEggComponent.CODEC)
                    .networkSynchronized(IncubatingEggComponent.STREAM_CODEC)
                    .build()
    );

    public static final Item LAB_MANUAL = registerItem("lab_manual", p -> new LabManualItem(p.stacksTo(1)));
    public static final Item EMPTY_VIAL = registerItem("empty_vial", p -> new BioMaterialItem(p.stacksTo(16), "Sterile container for biological DNA sequencing"));
    public static final Item DIRTY_VIAL = registerItem("dirty_vial", p -> new PurifiableMaterialItem(p.stacksTo(16), "Contaminated vial — sterilize in a Vial Purifier"));
    public static final Item WASTED_VIAL = registerItem("wasted_vial", p -> new PurifiableMaterialItem(p.stacksTo(16), "Ruined splice residue — wash in a Vial Purifier to recover an Empty Bio-Vial"));
    public static final Item DNA_VIAL = registerItem("dna_vial", p -> new DnaVialItem(p.stacksTo(16)));
    public static final Item SPLICED_DNA_VIAL = registerItem("spliced_dna_vial", p -> new SplicedVialItem(p.stacksTo(1)));
    public static final Item BLOOD_SAMPLE = registerItem("blood_sample", p -> new BloodSampleItem(p.stacksTo(16)));
    public static final Item STERILE_TISSUE = registerItem("sterile_tissue", p -> new BioMaterialItem(p.stacksTo(64), "Autoclaved sterile tissue culture for Bio-Replicator synthesis"));
    public static final Item SALINE_FLASK = registerItem("saline_flask", p -> new BioMaterialItem(p.stacksTo(16), "1000 mL deionized lab-grade saline for Bio-Replicator perfusion"));
    public static final Item BIO_SWAB = registerItem("bio_swab", p -> new BioSwabItem(p.stacksTo(1)));
    public static final Item CREATIVE_BIO_SWAB = registerItem("creative_bio_swab", p -> new CreativeBioSwabItem(p.stacksTo(1)));
    public static final Item BLOOD_SYRINGE = registerItem("blood_syringe", p -> new BloodSyringeItem(p.stacksTo(1)));
    public static final Item BIO_HAMMER = registerItem("bio_hammer", p -> new BioHammerItem(p.stacksTo(1)));
    public static final Item CREATIVE_BIO_HAMMER = registerItem("creative_bio_hammer", p -> new dev.biosplice.item.CreativeBioHammerItem(p.stacksTo(1)));
    public static final Item PARROT_FEATHER = registerItem("parrot_feather", p -> new BioMaterialItem(p.stacksTo(64), "Vibrant tropical plumage suitable for DNA analysis"));
    public static final Item DOLPHIN_SCALE = registerItem("dolphin_scale", p -> new BioMaterialItem(p.stacksTo(64), "Iridescent marine sample suitable for DNA analysis"));
    public static final Item HORSE_HAIR = registerItem("horse_hair", p -> new BioMaterialItem(p.stacksTo(64), "Coarse equine mane tuft suitable for DNA analysis"));
    public static final Item DONKEY_HAIR = registerItem("donkey_hair", p -> new BioMaterialItem(p.stacksTo(64), "Dense donkey hair tuft suitable for DNA analysis"));
    public static final Item CAMEL_TUFT = registerItem("camel_tuft", p -> new BioMaterialItem(p.stacksTo(64), "Sandy desert camel wool suitable for DNA analysis"));
    public static final Item CAT_WHISKER = registerItem("cat_whisker", p -> new BioMaterialItem(p.stacksTo(64), "Delicate feline whisker suitable for DNA analysis"));
    public static final Item WOLF_FUR = registerItem("wolf_fur", p -> new BioMaterialItem(p.stacksTo(64), "Silver-grey wolf fur tuft suitable for DNA analysis"));
    public static final Item BAT_WING = registerItem("bat_wing", p -> new BioMaterialItem(p.stacksTo(64), "Leathery nocturnal wing sample suitable for DNA analysis"));
    public static final Item ALLAY_DUST = registerItem("allay_dust", p -> new BioMaterialItem(p.stacksTo(64), "Shimmering allay stardust suitable for DNA analysis"));
    public static final Item FROG_MUCUS = registerItem("frog_mucus", p -> new BioMaterialItem(p.stacksTo(64), "Bioluminescent amphibian sample suitable for DNA analysis"));
    public static final Item POLAR_BEAR_FUR = registerItem("polar_bear_fur", p -> new BioMaterialItem(p.stacksTo(64), "Thick arctic bear fur tuft suitable for DNA analysis"));
    public static final Item PANDA_FUR = registerItem("panda_fur", p -> new BioMaterialItem(p.stacksTo(64), "Monochrome bamboo bear fur tuft suitable for DNA analysis"));
    public static final Item LLAMA_FUR = registerItem("llama_fur", p -> new BioMaterialItem(p.stacksTo(64), "Coarse highland llama fleece suitable for DNA analysis"));
    public static final Item GUARDIAN_SPINE = registerItem("guardian_spine", p -> new BioMaterialItem(p.stacksTo(64), "Sharp prismarine guardian spine suitable for DNA analysis"));
    public static final Item ELDER_GUARDIAN_EYE = registerItem("elder_guardian_eye", p -> new BioMaterialItem(p.stacksTo(64), "Ancient abyssal guardian optic tissue suitable for DNA analysis"));
    public static final Item VEX_ESSENCE = registerItem("vex_essence", p -> new BioMaterialItem(p.stacksTo(64), "Condensed spectral vex ectoplasm suitable for DNA analysis"));
    public static final Item ENDERMITE_SHELL = registerItem("endermite_shell", p -> new BioMaterialItem(p.stacksTo(64), "Void-touched endermite carapace suitable for DNA analysis"));
    public static final Item AXOLOTL_GILL = registerItem("axolotl_gill", p -> new BioMaterialItem(p.stacksTo(64), "Regenerative axolotl gill frill suitable for DNA analysis"));

    public static final Block LAB_CASING_BLOCK = registerBlock("lab_casing", p -> new LabCasingBlock(p.strength(4.0f)));
    public static final Block CONTAINMENT_GLASS_BLOCK = registerBlock("containment_glass", p -> new ContainmentGlassBlock(p.strength(3.5f).noOcclusion().dynamicShape().isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, box) -> false)));
    public static final Block CONTAINMENT_GLASS_CUBE_BLOCK = registerBlock("containment_glass_cube", p -> new ContainmentGlassCubeBlock(p.strength(3.5f).noOcclusion().isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, box) -> false)));
    public static final Block AIRLOCK_DOOR_BLOCK = registerBlock("airlock_door", p -> new AirlockDoorBlock(p.strength(4.0f).noOcclusion().dynamicShape().isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, box) -> false)));
    public static final Block RESTRAINT_ARM_BLOCK = registerBlock("restraint_arm", p -> new RestraintArmBlock(p.strength(4.0f).noOcclusion().isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, box) -> false)));
    public static final Block STASIS_HELMET_RIG_BLOCK = registerBlock("stasis_helmet_rig", p -> new StasisHelmetRigBlock(p.strength(4.0f).noOcclusion().isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, box) -> false)));
    public static final Block BIO_PIPE_BLOCK = registerBlock("bio_pipe", p -> new BioPipeBlock(p.strength(2.5f).noOcclusion().dynamicShape()));
    public static final Block FLUID_PUMP_BLOCK = registerBlock("fluid_pump", p -> new BioFluidPumpBlock(p.strength(3.5f)));
    public static final Block LAB_MONITOR_BLOCK = registerBlock("lab_monitor", p -> new LabMonitorBlock(p.strength(3.0f)));
    public static final Block LAB_CAMERA_BLOCK = registerBlock("lab_camera", p -> new LabCameraBlock(p.strength(3.0f)));
    public static final Block BIO_INTAKE_PORT_BLOCK = registerBlock("bio_intake_port", p -> new BioIntakePortBlock(p.strength(3.5f).noOcclusion()));
    public static final Block CRYO_FREEZER_BLOCK = registerBlock("cryo_freezer", p -> new CryoFreezerBlock(p.strength(3.5f).noOcclusion()));
    public static final Block DNA_ANALYZER_BLOCK = registerBlock("dna_analyzer", p -> new DnaAnalyzerBlock(p.strength(3.5f).noOcclusion()));
    public static final Block DNA_SPLICER_BLOCK = registerBlock("dna_splicer", p -> new DnaSplicerBlock(p.strength(3.5f).noOcclusion()));
    public static final Block VIAL_PURIFIER_BLOCK = registerBlock("vial_purifier", p -> new VialPurifierBlock(p.strength(3.5f)));
    public static final Block BLOOD_EXTRACTOR_BLOCK = registerBlock("blood_extractor", p -> new BloodExtractorBlock(p.strength(3.5f)));
    public static final Block TRANSFORMATION_POD_BLOCK = registerBlock("transformation_pod", p -> new TransformationPodBlock(p.strength(4.0f)));
    public static final Block CREATIVE_POD_CONTROLLER_BLOCK = registerBlock("creative_pod_controller", p -> new CreativePodControllerBlock(p.strength(4.0f)));
    public static final Block BIO_INTAKE_GATE_BLOCK = registerBlock("bio_intake_gate", p -> new BioIntakeGateBlock(p.strength(3.5f).noOcclusion()));
    public static final Block BIO_CONVEYOR_BELT_BLOCK = registerBlock("bio_conveyor_belt", p -> new BioConveyorBeltBlock(p.strength(3.5f).noOcclusion()));
    public static final Block BIO_EMITTER_ARM_BLOCK = registerBlock("bio_emitter_arm", p -> new BioEmitterArmBlock(p.strength(3.5f).noOcclusion()));
    public static final Block DISSOLUTION_BOOTH_CORE_BLOCK = registerBlock("dissolution_booth_core", p -> new DissolutionBoothCoreBlock(p.strength(4.0f).noOcclusion()));
    public static final Block BIO_CONVEYOR_CONTROLLER_BLOCK = registerBlock("bio_conveyor_controller", p -> new BioConveyorControllerBlock(p.strength(4.0f)));
    public static final Block BIO_FUSION_CONTROLLER_BLOCK = registerBlock("bio_fusion_controller", p -> new BioFusionControllerBlock(p.strength(4.0f)));
    public static final Block UPLINK_DISH_BLOCK = registerBlock("uplink_dish", p -> new UplinkDishBlock(p.strength(3.5f).noOcclusion()));
    public static final Block BIO_LINK_ROUTER_BLOCK = registerBlock("bio_link_router", p -> new BioLinkRouterBlock(p.strength(3.5f).noOcclusion()));
    public static final Block DNA_RECONFIGURATOR_BLOCK = registerBlock("dna_reconfigurator", p -> new DnaReconfiguratorBlock(p.strength(4.0f).noOcclusion()));
    public static final Block CLONE_VAT_CONTROLLER_BLOCK = registerBlock("clone_vat_controller", p -> new CloneVatControllerBlock(p.strength(4.0f)));
    public static final Block CLONE_VAT_INTAKE_BLOCK = registerBlock("clone_vat_intake", p -> new CloneVatIntakeBlock(p.strength(3.5f).noOcclusion()));
    public static final Block CLONE_VAT_GLASS_PROXY_BLOCK = registerBlock("clone_vat_glass_proxy", p -> new CloneVatGlassProxyBlock(p.strength(3.5f).noOcclusion().isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, box) -> false)));
    public static final Block PERFUSION_TUBING_BLOCK = registerBlock("perfusion_tubing", p -> new PerfusionTubingBlock(p.strength(2.0f).noOcclusion().dynamicShape().isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, box) -> false)));
    public static final Block TISSUE_AUTOCLAVE_BLOCK = registerBlock("tissue_autoclave", p -> new TissueAutoclaveBlock(p.strength(3.5f).noOcclusion()));
    public static final Block WATER_DEIONIZER_BLOCK = registerBlock("water_deionizer", p -> new WaterDeionizerBlock(p.strength(3.5f).noOcclusion()));
    public static final Block PERFUSION_RESERVOIR_BLOCK = registerBlock("perfusion_reservoir", p -> new PerfusionReservoirBlock(p.strength(3.5f).noOcclusion()));
    public static final Block SAMPLE_EXTRACTOR_BLOCK = registerBlock("sample_extractor", p -> new SampleExtractorBlock(p.strength(3.5f).noOcclusion()));
    public static final Block DRONE_STATION_CORE_BLOCK = registerBlock("drone_station_core", p -> new DroneStationCoreBlock(p.strength(4.0f)));
    public static final Block DRONE_SUPPLY_BAY_BLOCK = registerBlock("drone_supply_bay", p -> new DroneSupplyBayBlock(p.strength(3.5f)));
    public static final Block GENE_SCULPTOR_BLOCK = registerBlock("gene_sculptor", p -> new GeneSculptorBlock(p.strength(3.5f).noOcclusion()));
    public static final Block CREATIVE_TRAIT_CONTROLLER_BLOCK = registerBlock("creative_trait_controller", p -> new CreativeTraitControllerBlock(p.strength(3.5f).noOcclusion()));
    public static final Block BIO_INCUBATOR_BLOCK = registerBlock("bio_incubator", p -> new BioIncubatorBlock(p.strength(3.5f).noOcclusion()));

    public static final Holder<MobEffect> STASIS_PARALYZE_EFFECT = Registry.registerForHolder(
            BuiltInRegistries.MOB_EFFECT, id("stasis_paralyze"), new StasisParalyzeEffect());

    public static final EntityType<LabAssistDroneEntity> LAB_ASSIST_DRONE_ENTITY = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            id("lab_assist_drone"),
            EntityType.Builder.of(LabAssistDroneEntity::new, MobCategory.MISC)
                    .sized(0.9f, 1.05f)
                    .clientTrackingRange(10)
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id("lab_assist_drone"))));

    public static final Item LAB_ASSIST_DRONE_SPAWN_EGG = registerItem(
            "lab_assist_drone_spawn_egg",
            p -> new SpawnEggItem(p.spawnEgg(LAB_ASSIST_DRONE_ENTITY)));

    public static final BlockEntityType<DnaAnalyzerBlockEntity> DNA_ANALYZER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("dna_analyzer"), FabricBlockEntityTypeBuilder.create(DnaAnalyzerBlockEntity::new, DNA_ANALYZER_BLOCK).build());
    public static final BlockEntityType<DnaSplicerBlockEntity> DNA_SPLICER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("dna_splicer"), FabricBlockEntityTypeBuilder.create(DnaSplicerBlockEntity::new, DNA_SPLICER_BLOCK).build());
    public static final BlockEntityType<VialPurifierBlockEntity> VIAL_PURIFIER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("vial_purifier"), FabricBlockEntityTypeBuilder.create(VialPurifierBlockEntity::new, VIAL_PURIFIER_BLOCK).build());
    public static final BlockEntityType<BloodExtractorBlockEntity> BLOOD_EXTRACTOR_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("blood_extractor"), FabricBlockEntityTypeBuilder.create(BloodExtractorBlockEntity::new, BLOOD_EXTRACTOR_BLOCK).build());
    public static final BlockEntityType<TransformationPodBlockEntity> TRANSFORMATION_POD_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("transformation_pod"), FabricBlockEntityTypeBuilder.create(TransformationPodBlockEntity::new, TRANSFORMATION_POD_BLOCK, CREATIVE_POD_CONTROLLER_BLOCK).build());
    public static final BlockEntityType<BioFluidPumpBlockEntity> FLUID_PUMP_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("fluid_pump"), FabricBlockEntityTypeBuilder.create(BioFluidPumpBlockEntity::new, FLUID_PUMP_BLOCK).build());
    public static final BlockEntityType<LabMonitorBlockEntity> LAB_MONITOR_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("lab_monitor"), FabricBlockEntityTypeBuilder.create(LabMonitorBlockEntity::new, LAB_MONITOR_BLOCK).build());
    public static final BlockEntityType<BioIntakePortBlockEntity> BIO_INTAKE_PORT_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("bio_intake_port"), FabricBlockEntityTypeBuilder.create(BioIntakePortBlockEntity::new, BIO_INTAKE_PORT_BLOCK).build());
    public static final BlockEntityType<CryoFreezerBlockEntity> CRYO_FREEZER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("cryo_freezer"), FabricBlockEntityTypeBuilder.create(CryoFreezerBlockEntity::new, CRYO_FREEZER_BLOCK).build());
    public static final BlockEntityType<BioConveyorControllerBlockEntity> BIO_CONVEYOR_CONTROLLER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("bio_conveyor_controller"), FabricBlockEntityTypeBuilder.create(BioConveyorControllerBlockEntity::new, BIO_CONVEYOR_CONTROLLER_BLOCK).build());
    public static final BlockEntityType<BioFusionControllerBlockEntity> BIO_FUSION_CONTROLLER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("bio_fusion_controller"), FabricBlockEntityTypeBuilder.create(BioFusionControllerBlockEntity::new, BIO_FUSION_CONTROLLER_BLOCK).build());
    public static final BlockEntityType<DnaReconfiguratorBlockEntity> DNA_RECONFIGURATOR_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("dna_reconfigurator"), FabricBlockEntityTypeBuilder.create(DnaReconfiguratorBlockEntity::new, DNA_RECONFIGURATOR_BLOCK).build());
    public static final BlockEntityType<CloneVatControllerBlockEntity> CLONE_VAT_CONTROLLER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("clone_vat_controller"), FabricBlockEntityTypeBuilder.create(CloneVatControllerBlockEntity::new, CLONE_VAT_CONTROLLER_BLOCK).build());
    public static final BlockEntityType<CloneVatIntakeBlockEntity> CLONE_VAT_INTAKE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("clone_vat_intake"), FabricBlockEntityTypeBuilder.create(CloneVatIntakeBlockEntity::new, CLONE_VAT_INTAKE_BLOCK).build());
    public static final BlockEntityType<TissueAutoclaveBlockEntity> TISSUE_AUTOCLAVE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("tissue_autoclave"), FabricBlockEntityTypeBuilder.create(TissueAutoclaveBlockEntity::new, TISSUE_AUTOCLAVE_BLOCK).build());
    public static final BlockEntityType<WaterDeionizerBlockEntity> WATER_DEIONIZER_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("water_deionizer"), FabricBlockEntityTypeBuilder.create(WaterDeionizerBlockEntity::new, WATER_DEIONIZER_BLOCK).build());
    public static final BlockEntityType<PerfusionReservoirBlockEntity> PERFUSION_RESERVOIR_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("perfusion_reservoir"), FabricBlockEntityTypeBuilder.create(PerfusionReservoirBlockEntity::new, PERFUSION_RESERVOIR_BLOCK).build());
    public static final BlockEntityType<SampleExtractorBlockEntity> SAMPLE_EXTRACTOR_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("sample_extractor"), FabricBlockEntityTypeBuilder.create(SampleExtractorBlockEntity::new, SAMPLE_EXTRACTOR_BLOCK).build());
    public static final BlockEntityType<DroneStationCoreBlockEntity> DRONE_STATION_CORE_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("drone_station_core"), FabricBlockEntityTypeBuilder.create(DroneStationCoreBlockEntity::new, DRONE_STATION_CORE_BLOCK).build());
    public static final BlockEntityType<DroneSupplyBayBlockEntity> DRONE_SUPPLY_BAY_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("drone_supply_bay"), FabricBlockEntityTypeBuilder.create(DroneSupplyBayBlockEntity::new, DRONE_SUPPLY_BAY_BLOCK).build());
    public static final BlockEntityType<GeneSculptorBlockEntity> GENE_SCULPTOR_BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("gene_sculptor"), FabricBlockEntityTypeBuilder.create(GeneSculptorBlockEntity::new, GENE_SCULPTOR_BLOCK).build());

    public static final net.minecraft.stats.StatType<net.minecraft.world.entity.EntityType<?>> ENTITY_TRANSFORMED = Registry.register(
            BuiltInRegistries.STAT_TYPE,
            id("transformed_into"),
            new net.minecraft.stats.StatType<>(BuiltInRegistries.ENTITY_TYPE, Component.translatable("stat_type.biosplice.transformed_into"))
    );

    public static final MenuType<CryoFreezerMenu> CRYO_FREEZER_MENU = Registry.register(BuiltInRegistries.MENU, id("cryo_freezer"), new MenuType<>(CryoFreezerMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<DnaAnalyzerMenu> DNA_ANALYZER_MENU = Registry.register(BuiltInRegistries.MENU, id("dna_analyzer"), new MenuType<>(DnaAnalyzerMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<DnaSplicerMenu> DNA_SPLICER_MENU = Registry.register(BuiltInRegistries.MENU, id("dna_splicer"), new MenuType<>(DnaSplicerMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<VialPurifierMenu> VIAL_PURIFIER_MENU = Registry.register(BuiltInRegistries.MENU, id("vial_purifier"), new MenuType<>(VialPurifierMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<PodControllerMenu> POD_CONTROLLER_MENU = Registry.register(BuiltInRegistries.MENU, id("pod_controller"), new MenuType<>(PodControllerMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<CreativePodControllerMenu> CREATIVE_POD_CONTROLLER_MENU = Registry.register(BuiltInRegistries.MENU, id("creative_pod_controller"), new MenuType<>(CreativePodControllerMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<CreativeTraitControllerMenu> CREATIVE_TRAIT_CONTROLLER_MENU = Registry.register(BuiltInRegistries.MENU, id("creative_trait_controller"), new MenuType<>(CreativeTraitControllerMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<BioConveyorControllerMenu> BIO_CONVEYOR_CONTROLLER_MENU = Registry.register(BuiltInRegistries.MENU, id("bio_conveyor_controller"), new MenuType<>(BioConveyorControllerMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<DnaReconfiguratorMenu> DNA_RECONFIGURATOR_MENU = Registry.register(BuiltInRegistries.MENU, id("dna_reconfigurator"), new MenuType<>(DnaReconfiguratorMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<CloneVatMenu> CLONE_VAT_MENU = Registry.register(BuiltInRegistries.MENU, id("clone_vat"), new MenuType<>(CloneVatMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<DroneInventoryMenu> DRONE_INVENTORY_MENU = Registry.register(BuiltInRegistries.MENU, id("drone_inventory"), new MenuType<>(DroneInventoryMenu::new, FeatureFlags.VANILLA_SET));
    public static final MenuType<TraitSplicerMenu> TRAIT_SPLICER_MENU = Registry.register(BuiltInRegistries.MENU, id("trait_splicer"), new MenuType<>(TraitSplicerMenu::new, FeatureFlags.VANILLA_SET));

    public static final CreativeModeTab BIOSPLICE_TAB = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB, id("main"),
            FabricCreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.biosplice.main"))
                    .icon(() -> new ItemStack(DNA_SPLICER_BLOCK))
                    .displayItems((params, output) -> {
                        output.accept(LAB_MANUAL);
                        output.accept(LAB_CASING_BLOCK);
                        output.accept(CONTAINMENT_GLASS_BLOCK);
                        output.accept(CONTAINMENT_GLASS_CUBE_BLOCK);
                        output.accept(AIRLOCK_DOOR_BLOCK);
                        output.accept(RESTRAINT_ARM_BLOCK);
                        output.accept(STASIS_HELMET_RIG_BLOCK);
                        output.accept(BIO_PIPE_BLOCK);
                        output.accept(FLUID_PUMP_BLOCK);
                        output.accept(LAB_MONITOR_BLOCK);
                        output.accept(LAB_CAMERA_BLOCK);
                        output.accept(BIO_INTAKE_PORT_BLOCK);
                        output.accept(CRYO_FREEZER_BLOCK);
                        output.accept(BLOOD_EXTRACTOR_BLOCK);
                        output.accept(DNA_ANALYZER_BLOCK);
                        output.accept(DNA_SPLICER_BLOCK);
                        output.accept(VIAL_PURIFIER_BLOCK);
                        output.accept(TRANSFORMATION_POD_BLOCK);
                        output.accept(CREATIVE_POD_CONTROLLER_BLOCK);
                        output.accept(BIO_CONVEYOR_CONTROLLER_BLOCK);
                        output.accept(BIO_FUSION_CONTROLLER_BLOCK);
                        output.accept(UPLINK_DISH_BLOCK);
                        output.accept(BIO_LINK_ROUTER_BLOCK);
                        output.accept(DNA_RECONFIGURATOR_BLOCK);
                        output.accept(CLONE_VAT_CONTROLLER_BLOCK);
                        output.accept(CLONE_VAT_INTAKE_BLOCK);
                        output.accept(PERFUSION_TUBING_BLOCK);
                        output.accept(TISSUE_AUTOCLAVE_BLOCK);
                        output.accept(WATER_DEIONIZER_BLOCK);
                        output.accept(PERFUSION_RESERVOIR_BLOCK);
                        output.accept(SAMPLE_EXTRACTOR_BLOCK);
                        output.accept(DRONE_STATION_CORE_BLOCK);
                        output.accept(DRONE_SUPPLY_BAY_BLOCK);
                        output.accept(GENE_SCULPTOR_BLOCK);
        output.accept(CREATIVE_TRAIT_CONTROLLER_BLOCK);
                        output.accept(BIO_INCUBATOR_BLOCK);
                        output.accept(LAB_ASSIST_DRONE_SPAWN_EGG);
                        output.accept(DISSOLUTION_BOOTH_CORE_BLOCK);
                        output.accept(BIO_CONVEYOR_BELT_BLOCK);
                        output.accept(BIO_EMITTER_ARM_BLOCK);
                        output.accept(BIO_INTAKE_GATE_BLOCK);
                        output.accept(EMPTY_VIAL);
                        output.accept(DIRTY_VIAL);
                        output.accept(WASTED_VIAL);
                        output.accept(STERILE_TISSUE);
                        output.accept(SALINE_FLASK);
                        output.accept(BIO_SWAB);
                        output.accept(CREATIVE_BIO_SWAB);
                        output.accept(BLOOD_SYRINGE);
                        output.accept(BIO_HAMMER);
                        output.accept(CREATIVE_BIO_HAMMER);
                        output.accept(PARROT_FEATHER);
                        output.accept(DOLPHIN_SCALE);
                        output.accept(DONKEY_HAIR);
                        output.accept(CAMEL_TUFT);
                        output.accept(CAT_WHISKER);
                        output.accept(WOLF_FUR);
                        output.accept(BAT_WING);
                        output.accept(ALLAY_DUST);
                        output.accept(FROG_MUCUS);
                        output.accept(POLAR_BEAR_FUR);
                        output.accept(PANDA_FUR);
                        output.accept(LLAMA_FUR);
                        output.accept(GUARDIAN_SPINE);
                        output.accept(ELDER_GUARDIAN_EYE);
                        output.accept(VEX_ESSENCE);
                        output.accept(ENDERMITE_SHELL);
                        output.accept(AXOLOTL_GILL);
                        for (dev.biosplice.dna.MobDnaProfile profile : dev.biosplice.dna.MobDnaProfile.all().values()) {
                            double pureUnits = profile.target90() * 2.0;
                            String path = profile.mobId().getPath();
                            if ("frog".equals(path)) {
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "temperate"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "warm"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "cold"));
                            } else if ("parrot".equals(path)) {
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "red_blue"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "blue"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "green"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "yellow_blue"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "gray"));
                            } else if ("copper_golem".equals(path)) {
                                for (String v : dev.biosplice.dna.MobDnaProfile.COPPER_GOLEM_VARIANTS) {
                                    output.accept(DnaVialItem.createVial(profile, pureUnits, v));
                                }
                            } else if ("axolotl".equals(path)) {
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "lucy"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "wild"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "gold"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "cyan"));
                                output.accept(DnaVialItem.createVial(profile, pureUnits, "blue"));
                            } else {
                                output.accept(DnaVialItem.createVial(profile, pureUnits, ""));
                            }
                        }
                    })
                    .build()
    );

    private BioSpliceRegistries() {}

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, path); }

    private static <T extends Item> T registerItem(String name, java.util.function.Function<Item.Properties, T> factory) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    private static <T extends Block> T registerBlock(String name, java.util.function.Function<BlockBehaviour.Properties, T> factory) {
        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id(name));
        T block = Registry.register(BuiltInRegistries.BLOCK, blockKey, factory.apply(BlockBehaviour.Properties.of().setId(blockKey)));
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id(name));
        Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
        return block;
    }

    public static void init() {
        FabricDefaultAttributeRegistry.register(LAB_ASSIST_DRONE_ENTITY, LabAssistDroneEntity.createAttributes());
        PayloadTypeRegistry.clientboundPlay().register(MorphSyncPayload.TYPE, MorphSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MobMorphSyncPayload.TYPE, MobMorphSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BloodExtractorStatePayload.TYPE, BloodExtractorStatePayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(LeashSyncPayload.TYPE, LeashSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PlayerDisguiseSyncPayload.TYPE, PlayerDisguiseSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PlayerDisguiseFeedbackPayload.TYPE, PlayerDisguiseFeedbackPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(LabMonitorOpenPayload.TYPE, LabMonitorOpenPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(LocalSkinSyncPayload.TYPE, LocalSkinSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GlobalBioLinkStatusPayload.TYPE, GlobalBioLinkStatusPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MountSteerApplyPayload.TYPE, MountSteerApplyPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AvatarRigProbeRequestPayload.TYPE, AvatarRigProbeRequestPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AvatarMorphSyncPayload.TYPE, AvatarMorphSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(dev.biosplice.network.AvatarBundleChunkS2CPayload.TYPE, dev.biosplice.network.AvatarBundleChunkS2CPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PodStartPayload.TYPE, PodStartPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EggCrackExertionPayload.TYPE, EggCrackExertionPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(dev.biosplice.network.EggStageSyncPayload.TYPE, dev.biosplice.network.EggStageSyncPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ChamberStateSyncS2CPayload.TYPE, ChamberStateSyncS2CPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ForceCloseChamberGuiS2CPayload.TYPE, ForceCloseChamberGuiS2CPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ChamberLogSnapshotS2CPayload.TYPE, ChamberLogSnapshotS2CPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ChamberLogAppendS2CPayload.TYPE, ChamberLogAppendS2CPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TraitRegistrySyncS2CPayload.TYPE, TraitRegistrySyncS2CPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(dev.biosplice.network.TraitAbilityCooldownS2CPayload.TYPE, dev.biosplice.network.TraitAbilityCooldownS2CPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TraitSplicerActionPayload.TYPE, TraitSplicerActionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ChamberStartAnalyzeC2SPayload.TYPE, ChamberStartAnalyzeC2SPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ChamberStartTrainC2SPayload.TYPE, ChamberStartTrainC2SPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ChamberRemoveTraitC2SPayload.TYPE, ChamberRemoveTraitC2SPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ChamberAbortC2SPayload.TYPE, ChamberAbortC2SPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(dev.biosplice.network.TriggerTraitActiveC2SPayload.TYPE, dev.biosplice.network.TriggerTraitActiveC2SPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CreativePodSelectPayload.TYPE, CreativePodSelectPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CreativeTraitActionPayload.TYPE, CreativeTraitActionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(UseMobAbilityPayload.TYPE, UseMobAbilityPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlayerDisguiseRequestPayload.TYPE, PlayerDisguiseRequestPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(GlobalBioLinkSynthesizePayload.TYPE, GlobalBioLinkSynthesizePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CloneVatSynthesizePayload.TYPE, CloneVatSynthesizePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CloneVatActionPayload.TYPE, CloneVatActionPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MountSteerInputPayload.TYPE, MountSteerInputPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(BlueprintInstantBuildPayload.TYPE, BlueprintInstantBuildPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AvatarRigReportPayload.TYPE, AvatarRigReportPayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(dev.biosplice.network.AvatarBundleChunkC2SPayload.TYPE, dev.biosplice.network.AvatarBundleChunkC2SPayload.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(PodStartPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    var level = player.level();
                    var pos = payload.pos();
                    if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                            && level.isLoaded(pos)
                            && level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod) {
                        pod.startSequence(new TransformationPodBlockEntity.PodOperator.PlayerOperator(player), payload.subjectName(), payload.eggStageMode());
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(CreativePodSelectPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    var level = player.level();
                    var pos = payload.pos();
                    if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                            && level.isLoaded(pos)
                            && level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod
                            && pod.isCreativeController()) {
                        pod.setCreativeSelection(
                                TransformationPodBlockEntity.CreativeDnaChoice.fromOptional(payload.source()),
                                TransformationPodBlockEntity.CreativeDnaChoice.fromOptional(payload.target())
                        );
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(CreativeTraitActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> CreativeTraitControllerBlock.handleAction(context.player(), payload))
        );

        ServerPlayNetworking.registerGlobalReceiver(PlayerDisguiseRequestPayload.TYPE, (payload, context) ->
                context.server().execute(() -> PlayerDisguiseManager.handleClientRequest(context.player(), payload))
        );

        ServerPlayNetworking.registerGlobalReceiver(GlobalBioLinkSynthesizePayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    var level = player.level();
                    var pos = payload.pos();
                    if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 256.0
                            && level.isLoaded(pos)
                            && level.getBlockEntity(pos) instanceof DnaReconfiguratorBlockEntity be) {
                        be.handleSynthesizeRequest(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(CloneVatSynthesizePayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    var level = player.level();
                    var pos = payload.pos();
                    if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 256.0
                            && level.isLoaded(pos)
                            && level.getBlockEntity(pos) instanceof CloneVatControllerBlockEntity vat) {
                        vat.handleSynthesizeRequest(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(CloneVatActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    var level = player.level();
                    var pos = payload.pos();
                    if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 256.0
                            && level.isLoaded(pos)
                            && level.getBlockEntity(pos) instanceof CloneVatControllerBlockEntity vat) {
                        vat.handleAction(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(EggCrackExertionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    EggIncubationHandler.handleCrackExertion(player, payload.actionKind());
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(TraitSplicerActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) return;
                    var level = player.level();
                    var pos = payload.pos();
                    if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                            && level.isLoaded(pos)
                            && level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity sculptor) {
                        sculptor.handleAction(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(ChamberStartAnalyzeC2SPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) return;
                    var level = player.level();
                    var pos = payload.pos();
                    if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity sculptor) {
                        sculptor.handleStartAnalyze(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(ChamberStartTrainC2SPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) return;
                    var level = player.level();
                    var pos = payload.pos();
                    if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity sculptor) {
                        sculptor.handleStartTrain(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(ChamberRemoveTraitC2SPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) return;
                    var level = player.level();
                    var pos = payload.pos();
                    if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity sculptor) {
                        sculptor.handleRemoveTrait(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(ChamberAbortC2SPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) return;
                    var level = player.level();
                    var pos = payload.pos();
                    if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity sculptor) {
                        sculptor.handleAbort(player, payload);
                    }
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(MountSteerInputPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    dev.biosplice.morph.MorphInteractionManager.handleMountSteerInput(player, payload);
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(BlueprintInstantBuildPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    net.minecraft.server.level.ServerPlayer player = context.player();
                    if (player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                        LabBlueprintCatalog.placeInWorld(sl, player, payload.blueprintId(), payload.variantIndex(), payload.origin(), payload.facing());
                    }
                }));

        ServerPlayNetworking.registerGlobalReceiver(AvatarRigReportPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    dev.biosplice.morph.MorphManager.handleAvatarRigReport(player, payload);
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(dev.biosplice.network.AvatarBundleChunkC2SPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    dev.biosplice.identity.AvatarBundleRegistry.onChunkFromClient(player, payload);
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(UseMobAbilityPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    if (dev.biosplice.morph.MorphManager.isSubjectActive(player.getUUID())) {
                        return;
                    }
                    var shape = dev.tocraft.walkers.api.PlayerShape.getCurrentShape(player);
                    if (shape != null
                            && dev.tocraft.walkers.ability.AbilityRegistry.has(shape)
                            && dev.tocraft.walkers.api.PlayerAbilities.canUseAbility(player)) {
                        dev.tocraft.walkers.api.PlayerAbilities.useAbility(player);
                        return;
                    }
                    dev.biosplice.trait.TraitActiveAbilityHandler.triggerPrimaryActive(player);
                })
        );

        ServerPlayNetworking.registerGlobalReceiver(dev.biosplice.network.TriggerTraitActiveC2SPayload.TYPE, (payload, context) ->
                context.server().execute(() -> {
                    var player = context.player();
                    if (!player.isAlive() || player.isSpectator()) {
                        return;
                    }
                    if (dev.biosplice.morph.MorphManager.isSubjectActive(player.getUUID())) {
                        return;
                    }
                    dev.biosplice.trait.TraitActiveAbilityHandler.triggerTraitActive(player, payload.traitId());
                })
        );

        LootTableEvents.MODIFY.register((key, tableBuilder, source, registries) -> {
            Identifier tableId = key.identifier();
            Item drop = switch (tableId.getPath()) {
                case "entities/parrot" -> PARROT_FEATHER;
                case "entities/dolphin" -> DOLPHIN_SCALE;
                case "entities/donkey" -> DONKEY_HAIR;
                case "entities/camel" -> CAMEL_TUFT;
                case "entities/cat" -> CAT_WHISKER;
                case "entities/wolf" -> WOLF_FUR;
                case "entities/bat" -> BAT_WING;
                case "entities/allay" -> ALLAY_DUST;
                case "entities/frog" -> FROG_MUCUS;
                case "entities/polar_bear" -> POLAR_BEAR_FUR;
                case "entities/panda" -> PANDA_FUR;
                case "entities/llama", "entities/trader_llama" -> LLAMA_FUR;
                case "entities/guardian" -> GUARDIAN_SPINE;
                case "entities/elder_guardian" -> ELDER_GUARDIAN_EYE;
                case "entities/vex" -> VEX_ESSENCE;
                case "entities/endermite" -> ENDERMITE_SHELL;
                case "entities/axolotl" -> AXOLOTL_GILL;
                default -> null;
            };
            if (drop != null && "minecraft".equals(tableId.getNamespace())) {
                tableBuilder.withPool(LootPool.lootPool()
                        .setRolls(Holder.direct(new ConstantValue(1)))
                        .add(LootItem.lootTableItem(drop)));
            }
        });
    }
}
