package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import dev.biosplice.block.BioFusionBlueprint;
import dev.biosplice.block.BlueprintHologramMath;
import dev.biosplice.client.BlueprintHologramRenderer;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class LabManualScreen extends Screen {
    private static final int PANEL_W = 352;
    private static final int PANEL_H = 224;
    private static final int SIDEBAR_W = 92;

    private static final int TAB_STEP = 18;
    private static final int TAB_HEIGHT = 16;

    private static final String[] TABS = {
            "Overview",
            "DNA Extractor",
            "Blood Rig",
            "Transform Pod",
            "Bio-Fusion",
            "Conveyor",
            "Water & Lab",
            "Bio-Replicator",
            "Drone Station",
            "Mob Samples"
    };

    private static int activeTab = 0;
    private static int activeLayer = 0;
    private static int samplePage = 0;

    private final Map<Character, LegendEntry> legend = new LinkedHashMap<>();
    private final List<Blueprint> blueprints = new ArrayList<>();
    private final List<MobSampleRow> sampleRows = new ArrayList<>();

    public LabManualScreen() {
        super(Component.literal("BioSplice Lab Manual"));
        initLegend();
        initBlueprints();
        initSamples();
    }

    private void initLegend() {
        legend.put('C', new LegendEntry(new ItemStack(BioSpliceRegistries.LAB_CASING_BLOCK), "Bio-Lab Casing", "Interchangeable with Lab Glass anywhere on the pod shell."));
        legend.put('G', new LegendEntry(new ItemStack(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK), "Lab Glass (Block / Pane)", "Use Lab Glass Panes for walls and Lab Glass Blocks for roofs/floors — both work anywhere."));
        legend.put('D', new LegendEntry(new ItemStack(BioSpliceRegistries.AIRLOCK_DOOR_BLOCK), "Containment Airlock Door", "Modular 1x1 connectable door. Tile any size (2x2, 3x3, 3x4) for large mobs."));
        legend.put('O', new LegendEntry(new ItemStack(BioSpliceRegistries.TRANSFORMATION_POD_BLOCK), "Pod Controller", "Place in any pod wall facing outward. Load Spliced Vial & click Start."));
        legend.put('A', new LegendEntry(new ItemStack(BioSpliceRegistries.RESTRAINT_ARM_BLOCK), "Robotic Restraint Arm", "4 required. Flush wall-mount blocks extending up to 10 blocks with DNA fluid pulses."));
        legend.put('H', new LegendEntry(new ItemStack(BioSpliceRegistries.STASIS_HELMET_RIG_BLOCK), "Stasis Helmet Rig", "1 required. Hang below ceiling center or embed inside the ceiling."));
        legend.put('P', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_PIPE_BLOCK), "Bio-Fluid Pipe", "Connects Pump to Pod/Purifier/Deionizer or Grinder to Extractor."));
        legend.put('U', new LegendEntry(new ItemStack(BioSpliceRegistries.FLUID_PUMP_BLOCK), "Bio-Fluid Pump", "Place directly touching Water. Floods the Pod chamber & feeds the Vial Purifier."));
        legend.put('E', new LegendEntry(new ItemStack(BioSpliceRegistries.DNA_ANALYZER_BLOCK), "DNA Extractor", "Base unit. Hoppers: Top/Side vials, Bottom finished DNA vial. Shift-click to insert/take."));
        legend.put('B', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_INTAKE_PORT_BLOCK), "Bio-Grinder Press", "Crushes mob samples into titration droplets for the DNA Extractor below."));
        legend.put('S', new LegendEntry(new ItemStack(BioSpliceRegistries.DNA_SPLICER_BLOCK), "DNA Splicer", "Splices Origin + Target DNA, or refines 2 matching low-purity DNA vials into 1 higher-purity vial."));
        legend.put('V', new LegendEntry(new ItemStack(BioSpliceRegistries.VIAL_PURIFIER_BLOCK), "Vial Purifier", "Top: Any Vial (recycles Dirty, Wasted, DNA & Spliced). Side: Water/Pipe or Bucket. Bottom: Clean Vials."));
        legend.put('X', new LegendEntry(new ItemStack(BioSpliceRegistries.BLOOD_EXTRACTOR_BLOCK), "Blood Extractor Station", "Standalone! Insert Empty Bio-Vial & press [V] for Human DNA, or pipe to a Perfusion Reservoir."));
        legend.put('t', new LegendEntry(new ItemStack(BioSpliceRegistries.PERFUSION_TUBING_BLOCK), "Perfusion Tubing", "Glass conduit carrying Saline, Blood, or Lysate between wet-lab blocks."));
        legend.put('r', new LegendEntry(new ItemStack(BioSpliceRegistries.PERFUSION_RESERVOIR_BLOCK), "Perfusion Reservoir", "Stores up to 16 units of Saline or Blood for the Bio-Replicator."));
        legend.put('F', new LegendEntry(new ItemStack(BioSpliceRegistries.CRYO_FREEZER_BLOCK), "Cryo-Freezer", "Freezes Human & Spliced Vials to stop decay. Hoppers: Top vials, Side ice, Bottom out."));
        legend.put('M', new LegendEntry(new ItemStack(BioSpliceRegistries.LAB_MONITOR_BLOCK), "Lab Console Monitor", "Shows machine status & telemetry (Shift+Click to view live CCTV camera feed)."));
        legend.put('K', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_BLOCK), "Bio-Conveyor Controller", "Side console on deck (Y+1) facing front. Load vials & collect random-purity DNA. Hopper-compatible."));
        legend.put('R', new LegendEntry(new ItemStack(BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK), "Dissolution Booth Core", "Center floor pad inside the 5x6x4 Booth. Hydraulic presses squeeze subjects above it."));
        legend.put('T', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK), "Bio-Conveyor Belt", "3x in line leading into Booth Core. Carries captured mobs or players into the booth."));
        legend.put('I', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_INTAKE_GATE_BLOCK), "Bio-Intake Gate", "Front entrance of the belt with stepped ramp. Mobs or players stepping in get pulled in."));
        legend.put('L', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_EMITTER_ARM_BLOCK), "Bio-Emitter Arm", "2 required (1 left, 1 right inside the booth at Y+1). Fires dissolution lasers into the subject."));
        legend.put('N', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_FUSION_CONTROLLER_BLOCK), "Bio-Fusion Controller", "Flush front-center of the 9x5x6 Twin-Chamber Bio-Fusion Assembly (2 isolated 3x3x3 bays)."));
        legend.put('Z', new LegendEntry(new ItemStack(BioSpliceRegistries.BIO_LINK_ROUTER_BLOCK), "Bio-Link Router", "Indoor uplink receiver. Bridges rooftop Uplink Dish to the Bio-Replicator Core."));
        legend.put('Y', new LegendEntry(new ItemStack(BioSpliceRegistries.UPLINK_DISH_BLOCK), "Phased-Array Uplink Dish", "Rooftop Starlink-style dish. Requires clear sky above; links within 12h / +32Y of Router."));
        legend.put('v', new LegendEntry(new ItemStack(BioSpliceRegistries.CLONE_VAT_CONTROLLER_BLOCK), "Bio-Replicator Core", "Front-center of the 5x6x5 Bio-Replicator base. Tap with Assembly Hammer to seal the curved glass cylinder."));
        legend.put('k', new LegendEntry(new ItemStack(BioSpliceRegistries.CLONE_VAT_INTAKE_BLOCK), "Bio-Replicator Port", "Place in the 5x5 base. Hopper-friendly input for Bones, Sterile Tissue, Blood, Saline, and Vials, and bottom output for DNA Vials."));
        legend.put('s', new LegendEntry(new ItemStack(BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK), "Lab Glass or Stained Glass", "Forms the 3-tall glass walls. Hammering the Bio-Replicator Core seals all 48 blocks into a curved cylinder."));
        legend.put('d', new LegendEntry(new ItemStack(BioSpliceRegistries.DRONE_STATION_CORE_BLOCK), "Drone Station Core", "Hammer-lock 3x1x3 pad. Click with Spliced Vial to task, empty hand for GUI, Shift+Click to cancel."));
        legend.put('y', new LegendEntry(new ItemStack(BioSpliceRegistries.DRONE_SUPPLY_BAY_BLOCK), "Drone Supply Bay", "Hoppers: Side/Top = Slowness Potions (any level), Bottom = recovered armor & empty bottles."));
        legend.put('W', new LegendEntry(new ItemStack(Items.WATER_BUCKET), "Water Source", "Place at least 1 Water block touching the Bio-Fluid Pump (2x2 recommended)."));
        legend.put('_', new LegendEntry(ItemStack.EMPTY, "Open Air Gap (Required)", "MUST stay empty air! The 3D glass vial, droplets, or growing clone render here."));
    }

    private void initBlueprints() {
        blueprints.add(new Blueprint(
                "DNA Extractor (3x2 Rig)",
                List.of(
                        new Layer("Layer 1 — Base & Pillar (Y+0)", new String[]{
                                "...",
                                "CEM",
                                "..."
                        }, new String[]{
                                "Place Bio-Lab Casing (C) beside DNA Extractor (E) to start the 3x2 frame.",
                                "Shift+Right-Click the Extractor with a Bio-Vial to quick-insert it."
                        }),
                        new Layer("Layer 2 — Pillar & Air Gap (Y+1)", new String[]{
                                "...",
                                "C_.",
                                "..."
                        }, new String[]{
                                "Stack Casing/Glass/Pipe (C) on the pillar; keep above Extractor OPEN AIR!",
                                "The 3D glass vial sits here and catches falling titration drops."
                        }),
                        new Layer("Layer 3 — Pillar & Grinder Press (Y+2)", new String[]{
                                "...",
                                "CB.",
                                "..."
                        }, new String[]{
                                "Finish the 3-high pillar (C) and place the glass Bio-Grinder Press (B) above air.",
                                "Right-click (Shift for stack) or toss samples into the Grinder to crush & drip."
                        })
                )
        ));

        blueprints.add(new Blueprint(
                "Blood Extraction Rig",
                List.of(
                        new Layer("Layer 1 — Standalone Station & Reservoir (Y+0)", new String[]{
                                "...",
                                "Xtr",
                                "..."
                        }, new String[]{
                                "Standalone: Load Empty Bio-Vial into Blood Extractor (X) & press [V] for Human DNA.",
                                "Optional: Pipe (t) to Perfusion Reservoir (r) with no vial loaded to bank Blood."
                        })
                )
        ));

        blueprints.add(new Blueprint(
                "Transformation Pod (5x5x5)",
                List.of(
                        new Layer("Layer 1 — Floor (Y+0)", new String[]{
                                "CCCCC",
                                "CCCCC",
                                "CCCCC",
                                "CCCCC",
                                "CCCCC"
                        }, new String[]{
                                "Starter 5x5 floor of Bio-Lab Casing or Lab Glass (fully interchangeable).",
                                "Any room size up to 9x9x9 interior (11x11 outer) and multiple Airlock Doors work."
                        }),
                        new Layer("Layer 2 — Lower Walls & Door (Y+1)", new String[]{
                                "CGGGC",
                                "G...G",
                                "O...P",
                                "G...G",
                                "CCDCC"
                        }, new String[]{
                                "Place Pod Controller (O) & modular 1x1 Airlock Doors (D) in any size (2x2, 3x3, 3x4).",
                                "Pipe (P) from a Water Pump so the chamber fills with fluid during transformation."
                        }),
                        new Layer("Layer 3 — Mid Walls & 4 Arms (Y+2)", new String[]{
                                "CGGGC",
                                "GA.AG",
                                "G...G",
                                "GA.AG",
                                "CCDCC"
                        }, new String[]{
                                "Mount 4 flush Restraint Arm blocks (A) in the walls — arms extend up to 10 blocks.",
                                "Glowing DNA fluid pulses flow through the 4 arms and helmet tether during transformation."
                        }),
                        new Layer("Layer 4 — Upper Walls & Helmet (Y+3)", new String[]{
                                "CGGGC",
                                "G...G",
                                "G.H.G",
                                "G...G",
                                "CGGGC"
                        }, new String[]{
                                "Hang 1 Stasis Helmet Rig (H) under the center ceiling (or embed in roof).",
                                "Keep the rest of the interior air so subjects can stand inside."
                        }),
                        new Layer("Layer 5 — Ceiling (Y+4)", new String[]{
                                "CCCCC",
                                "CGGGC",
                                "CGGGC",
                                "CGGGC",
                                "CCCCC"
                        }, new String[]{
                                "Seal the top completely with Bio-Lab Casing or Lab Glass.",
                                "Load a Spliced Vial in the Pod Controller, step inside, and start!"
                        })
                )
        ));

        List<Layer> fusionLayers = new ArrayList<>();
        for (BioFusionBlueprint.LayerSpec spec : BioFusionBlueprint.LAYERS) {
            fusionLayers.add(new Layer(spec.title(), spec.rows(), spec.notes()));
        }
        blueprints.add(new Blueprint(BioFusionBlueprint.TITLE, List.copyOf(fusionLayers)));

        blueprints.add(new Blueprint(
                "Bio-Dissolution Conveyor (5x6x4)",
                List.of(
                        new Layer("Layer 1 — 5x6 Solid Deck & Track (Y+0)", new String[]{
                                "CCCCC",
                                "CCRCC",
                                "CCTCC",
                                "CCTCC",
                                "CCTCC",
                                "CCICC"
                        }, new String[]{
                                "Build a solid 5x6 Bio-Lab Casing (C) deck with Booth Core (R), 3x Belt (T), and Intake Gate (I).",
                                "Compact 3x6x3 legacy layouts are also still supported automatically."
                        }),
                        new Layer("Layer 2 — Side Console, Windows & Emitters (Y+1)", new String[]{
                                "CCCCC",
                                "GL_LG",
                                "C___C",
                                "K....",
                                ".....",
                                "....."
                        }, new String[]{
                                "Place Controller (K) on the left deck facing forward (toward Gate I), and 2x Emitter Arms (L) inside.",
                                "Frame the booth with Casing (C) back wall/pillars and Lab Glass (G) side viewing bays."
                        }),
                        new Layer("Layer 3 — Upper Glass Bay & Portal Arch (Y+2)", new String[]{
                                "CCCCC",
                                "G___G",
                                "C___C",
                                ".....",
                                ".....",
                                "....."
                        }, new String[]{
                                "Extend the 2-tall Lab Glass (G) side windows and front Casing (C) portal pillars.",
                                "Keep the 3-wide booth interior and portal opening clear so mobs ride smoothly into the presses."
                        }),
                        new Layer("Layer 4 — Armored Booth Roof & Skylight (Y+3)", new String[]{
                                "CCCCC",
                                "CCGCC",
                                "CCCCC",
                                ".....",
                                ".....",
                                "....."
                        }, new String[]{
                                "Cap the 5x3 booth roof with Bio-Lab Casing (C) and a center Lab Glass (G) skylight.",
                                "Hydraulic presses slowly squeeze mobs or players (fatal) into random-purity DNA vials (25% baby variant if supported)."
                        })
                )
        ));

        blueprints.add(new Blueprint(
                "Water Supply & Lab Bench",
                List.of(
                        new Layer("Layer 1 — Pump & Stations (Y+0)", new String[]{
                                "WW...",
                                "WWU..",
                                ".....",
                                "V.SXF",
                                "....."
                        }, new String[]{
                                "Place Bio-Fluid Pump (U) touching Water (W) for infinite auto-refill.",
                                "Place Vial Purifier (V), Splicer (S), Blood Extractor (X), Cryo-Freezer (F)."
                        }),
                        new Layer("Layer 2 — Pipe Routing (Y+1)", new String[]{
                                ".....",
                                "..P..",
                                "PPP..",
                                "P....",
                                "....."
                        }, new String[]{
                                "Pipe Pump (U) to Purifier (V) & Pod, or pipe Blood Extractor (X) to DNA Extractor.",
                                "Hoppers: Freezer (Top vials, Side ice, Bottom out) | Purifier (Top dirty, Side water bucket, Bottom out)."
                        })
                )
        ));

        blueprints.add(new Blueprint(
                "Bio-Replicator (5x6x5)",
                List.of(
                        new Layer("Layer 1 — Base & Ports (Y+0)", new String[]{
                                "CCCCC",
                                "CkCkC",
                                "CCkCC",
                                "CkCkC",
                                "CCvCC"
                        }, new String[]{
                                "5x5 base: Core (v) front-center + Casing/Ports (k).",
                                "Pipe Autoclave, Deionizer, Reservoir, & Extractor to Ports."
                        }),
                        new Layer("Layer 2 — Lower Glass Wall (Y+1)", new String[]{
                                "sssss",
                                "s___s",
                                "s___s",
                                "s___s",
                                "sssss"
                        }, new String[]{
                                "Lab Glass or Stained Glass perimeter (48 total).",
                                "Keep the 3x3x3 interior (_) open for the clone."
                        }),
                        new Layer("Layer 3 — Mid Glass Wall (Y+2)", new String[]{
                                "sssss",
                                "s___s",
                                "s___s",
                                "s___s",
                                "sssss"
                        }, new String[]{
                                "Tap Core (v) with Assembly Hammer to seal",
                                "all 48 glass blocks into a curved cylinder."
                        }),
                        new Layer("Layer 4 — Upper Glass Wall (Y+3)", new String[]{
                                "sssss",
                                "s___s",
                                "s___s",
                                "s___s",
                                "sssss"
                        }, new String[]{
                                "Needs: 206 Bones, 100 Sterile Tissue, 4 Blood, 4000 mL Saline.",
                                "Lyse suspended clone to fill connected Sample Extractor vials."
                        }),
                        new Layer("Layer 5 — Suspension Rig Roof (Y+4)", new String[]{
                                "CCCCC",
                                "CACAC",
                                "CCHCC",
                                "CACAC",
                                "CCCCC"
                        }, new String[]{
                                "Center Helmet (H) + 4 inner-corner Arms (A) + 20 Casings.",
                                "Baby + Golden Dandelion = permanent baby."
                        }),
                        new Layer("Layer 6 — Roof Uplink Array (Y+5)", new String[]{
                                ".....",
                                "..Z..",
                                "..Y..",
                                ".....",
                                "....."
                        }, new String[]{
                                "Mount Uplink Dish (Y) on center & Router (Z) flush behind it.",
                                "Powers Player & Link tabs; File works offline."
                        })
                )
        ));

        blueprints.add(new Blueprint(
                "Drone Station & Construct (3x3x3)",
                List.of(
                        new Layer("Layer 1 — Drone Pad Base (Y+0)", new String[]{
                                "CCC",
                                "ydy",
                                "CCC"
                        }, new String[]{
                                "1+ Supply Bay + Casing. Hammer Core to lock.",
                                "Vial=task, Shift+Click=cancel, Hand=GUI."
                        }),
                        new Layer("Layer 2 — Drone Frame Body (Y+1)", new String[]{
                                "...",
                                "ACA",
                                "..."
                        }, new String[]{
                                "Place Bio-Lab Casing + 2 Restraint Arms (X or Z).",
                                "Can be built on top of the pad or anywhere nearby."
                        }),
                        new Layer("Layer 3 — Drone Frame Head (Y+2)", new String[]{
                                "...",
                                ".H.",
                                "..."
                        }, new String[]{
                                "Top with Stasis Helmet Rig to auto-assemble Drone.",
                                "Or tap the Rig with Assembly Hammer; auto-binds to pad."
                        })
                )
        ));
    }

    private void initSamples() {
        sampleRows.add(new MobSampleRow("Horse", new ItemStack(Items.LEATHER), "Leather"));
        sampleRows.add(new MobSampleRow("Cow", new ItemStack(Items.BEEF), "Raw Beef / Milk Bucket"));
        sampleRows.add(new MobSampleRow("Donkey", new ItemStack(BioSpliceRegistries.DONKEY_HAIR), "Donkey Hair Tuft"));
        sampleRows.add(new MobSampleRow("Camel", new ItemStack(BioSpliceRegistries.CAMEL_TUFT), "Camel Wool Tuft"));
        sampleRows.add(new MobSampleRow("Cat", new ItemStack(BioSpliceRegistries.CAT_WHISKER), "Cat Whisker"));
        sampleRows.add(new MobSampleRow("Wolf", new ItemStack(BioSpliceRegistries.WOLF_FUR), "Wolf Fur Tuft"));
        sampleRows.add(new MobSampleRow("Bat", new ItemStack(BioSpliceRegistries.BAT_WING), "Bat Wing Membrane"));
        sampleRows.add(new MobSampleRow("Allay", new ItemStack(BioSpliceRegistries.ALLAY_DUST), "Allay Stardust"));
        sampleRows.add(new MobSampleRow("Frog", new ItemStack(BioSpliceRegistries.FROG_MUCUS), "Frog Mucus / Froglight"));
        sampleRows.add(new MobSampleRow("Parrot", new ItemStack(BioSpliceRegistries.PARROT_FEATHER), "Parrot Feather"));
        sampleRows.add(new MobSampleRow("Dolphin", new ItemStack(BioSpliceRegistries.DOLPHIN_SCALE), "Dolphin Scale"));
        sampleRows.add(new MobSampleRow("Slime", new ItemStack(Items.SLIME_BALL), "Slimeball / Slime Block"));
        sampleRows.add(new MobSampleRow("Chicken", new ItemStack(Items.FEATHER), "Feather / Egg"));
        sampleRows.add(new MobSampleRow("Spider", new ItemStack(Items.STRING), "String / Spider Eye"));
        sampleRows.add(new MobSampleRow("Enderman", new ItemStack(Items.ENDER_PEARL), "Ender Pearl"));
        sampleRows.add(new MobSampleRow("Squid", new ItemStack(Items.INK_SAC), "Ink Sac"));
        sampleRows.add(new MobSampleRow("Salmon", new ItemStack(Items.SALMON), "Raw / Cooked Salmon / Bucket"));
        sampleRows.add(new MobSampleRow("Pufferfish", new ItemStack(Items.PUFFERFISH), "Pufferfish / Bucket"));
        sampleRows.add(new MobSampleRow("Polar Bear", new ItemStack(BioSpliceRegistries.POLAR_BEAR_FUR), "Polar Bear Fur"));
        sampleRows.add(new MobSampleRow("Panda", new ItemStack(BioSpliceRegistries.PANDA_FUR), "Panda Fur"));
        sampleRows.add(new MobSampleRow("Rabbit", new ItemStack(Items.RABBIT_HIDE), "Rabbit Hide"));
        sampleRows.add(new MobSampleRow("Llama", new ItemStack(BioSpliceRegistries.LLAMA_FUR), "Llama Fur"));
        sampleRows.add(new MobSampleRow("Copper Golem", new ItemStack(Items.COPPER_GOLEM_STATUE.weathering().unaffected()), "Copper Golem Statue / Copper Block (8 variants)"));
        sampleRows.add(new MobSampleRow("Snow Golem", new ItemStack(Items.SNOW_BLOCK), "Snow Block"));
        sampleRows.add(new MobSampleRow("Blaze", new ItemStack(Items.BLAZE_ROD), "Blaze Rod"));
        sampleRows.add(new MobSampleRow("Guardian", new ItemStack(BioSpliceRegistries.GUARDIAN_SPINE), "Guardian Spine"));
        sampleRows.add(new MobSampleRow("Elder Guardian", new ItemStack(BioSpliceRegistries.ELDER_GUARDIAN_EYE), "Elder Guardian Eye"));
        sampleRows.add(new MobSampleRow("Vex", new ItemStack(BioSpliceRegistries.VEX_ESSENCE), "Vex Ectoplasm"));
        sampleRows.add(new MobSampleRow("Endermite", new ItemStack(BioSpliceRegistries.ENDERMITE_SHELL), "Endermite Carapace"));
        sampleRows.add(new MobSampleRow("Silverfish", new ItemStack(Items.POTION), "Potion of Infestation"));
        sampleRows.add(new MobSampleRow("Armadillo", new ItemStack(Items.ARMADILLO_SCUTE), "Armadillo Scute"));
        sampleRows.add(new MobSampleRow("Axolotl", new ItemStack(BioSpliceRegistries.AXOLOTL_GILL), "Axolotl Gill Frill"));
        sampleRows.add(new MobSampleRow("Player", new ItemStack(BioSpliceRegistries.BLOOD_SAMPLE), "Blood Extractor / Syringe"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;

        g.fill(0, 0, this.width, this.height, 0x88020617);
        g.fill(x0, y0, x0 + PANEL_W, y0 + PANEL_H, 0xF20B1220);
        g.outline(x0, y0, PANEL_W, PANEL_H, 0xFF22D3EE);
        g.fill(x0 + 1, y0 + 1, x0 + PANEL_W - 1, y0 + 22, 0xFF0F1C2E);
        g.fill(x0 + 1, y0 + 22, x0 + PANEL_W - 1, y0 + 23, 0xFF164E63);

        g.item(new ItemStack(BioSpliceRegistries.LAB_MANUAL), x0 + 6, y0 + 3);
        g.text(this.font, "BioSplice Lab Manual", x0 + 26, y0 + 8, 0xFF67E8F9);

        int cfgX = x0 + PANEL_W - 46;
        int cfgY = y0 + 4;
        boolean cfgHover = inRect(mouseX, mouseY, cfgX, cfgY, 24, 14);
        g.fill(cfgX, cfgY, cfgX + 24, cfgY + 14, cfgHover ? 0xFF0E7490 : 0xFF1E293B);
        g.outline(cfgX, cfgY, 24, 14, cfgHover ? 0xFF67E8F9 : 0xFF475569);
        g.centeredText(this.font, "Cfg", cfgX + 12, cfgY + 3, 0xFFFFFFFF);

        int closeX = x0 + PANEL_W - 18;
        int closeY = y0 + 4;
        boolean closeHover = inRect(mouseX, mouseY, closeX, closeY, 14, 14);
        g.fill(closeX, closeY, closeX + 14, closeY + 14, closeHover ? 0xFF991B1B : 0xFF1E293B);
        g.outline(closeX, closeY, 14, 14, closeHover ? 0xFFF87171 : 0xFF475569);
        g.centeredText(this.font, "X", closeX + 7, closeY + 3, 0xFFFFFFFF);

        int sideX = x0 + 6;
        int sideY = y0 + 28;
        g.fill(sideX, sideY, sideX + SIDEBAR_W, y0 + PANEL_H - 6, 0xFF09101D);
        g.outline(sideX, sideY, SIDEBAR_W, PANEL_H - 34, 0xFF1E293B);

        for (int i = 0; i < TABS.length; i++) {
            int ty = sideY + 4 + i * TAB_STEP;
            boolean selected = (i == activeTab);
            boolean hover = inRect(mouseX, mouseY, sideX + 3, ty, SIDEBAR_W - 6, TAB_HEIGHT);
            int bg = selected ? 0xFF0E7490 : (hover ? 0xFF162436 : 0xFF0F172A);
            int border = selected ? 0xFF67E8F9 : 0xFF1E293B;
            g.fill(sideX + 3, ty, sideX + SIDEBAR_W - 3, ty + TAB_HEIGHT, bg);
            g.outline(sideX + 3, ty, SIDEBAR_W - 6, TAB_HEIGHT, border);
            if (selected) {
                g.fill(sideX + 3, ty + 2, sideX + 5, ty + TAB_HEIGHT - 2, 0xFF67E8F9);
            }
            g.text(this.font, TABS[i], sideX + 10, ty + 4, selected ? 0xFFFFFFFF : 0xFFCBD5E1);
        }

        int cx = sideX + SIDEBAR_W + 6;
        int cy = sideY;
        int cw = PANEL_W - SIDEBAR_W - 18;
        int ch = PANEL_H - 34;
        g.fill(cx, cy, cx + cw, cy + ch, 0xFF09101D);
        g.outline(cx, cy, cw, ch, 0xFF1E293B);

        if (activeTab == 0) {
            renderOverview(g, cx, cy, cw);
        } else if (activeTab >= 1 && activeTab <= blueprints.size()) {
            renderBlueprint(g, blueprints.get(activeTab - 1), cx, cy, cw, ch, mouseX, mouseY);
        } else {
            renderMobSamples(g, cx, cy, cw, ch, mouseX, mouseY);
        }
    }

    private void renderOverview(GuiGraphicsExtractor g, int cx, int cy, int cw) {
        g.text(this.font, "Lab Workflow — 5 Steps to Transform", cx + 8, cy + 7, 0xFF67E8F9);
        g.fill(cx + 8, cy + 18, cx + cw - 8, cy + 19, 0xFF164E63);

        Object[][] steps = {
                {new ItemStack(BioSpliceRegistries.BLOOD_EXTRACTOR_BLOCK), "1. Sample Your DNA", "Load Empty Bio-Vial into Blood Extractor & press [V] (no DNA Extractor needed)."},
                {new ItemStack(BioSpliceRegistries.DNA_ANALYZER_BLOCK), "2. Extract Mob DNA", "Grind mob samples at Y+2 above Extractor (keep Y+1 air!)."},
                {new ItemStack(BioSpliceRegistries.DNA_SPLICER_BLOCK), "3. Splice & Freeze", "Combine Origin + Target DNA. Freeze Spliced Vials in Cryo-Freezer to stop decay."},
                {new ItemStack(BioSpliceRegistries.TRANSFORMATION_POD_BLOCK), "4. Build Pod + Water", "Up to 11x11 shell, tileable Airlock Doors, 4 Arms, Helmet, Water Pump."},
                {new ItemStack(BioSpliceRegistries.SPLICED_DNA_VIAL), "5. Start Sequence", "Load Spliced Vial in Pod Controller, step inside, hit Start."}
        };

        for (int i = 0; i < steps.length; i++) {
            int ry = cy + 24 + i * 31;
            g.fill(cx + 8, ry, cx + cw - 8, ry + 27, 0xFF0F172A);
            g.outline(cx + 8, ry, cw - 16, 27, 0xFF1E293B);
            g.item((ItemStack) steps[i][0], cx + 12, ry + 5);
            g.text(this.font, (String) steps[i][1], cx + 33, ry + 4, 0xFF7DD3FC);
            g.text(this.font, fit((String) steps[i][2], cw - 44), cx + 33, ry + 15, 0xFFCBD5E1);
        }
    }

    private void renderBlueprint(GuiGraphicsExtractor g, Blueprint bp, int cx, int cy, int cw, int ch, int mouseX, int mouseY) {
        int layerCount = bp.layers().size();
        if (activeLayer >= layerCount) activeLayer = 0;
        Layer layer = bp.layers().get(activeLayer);

        g.text(this.font, fit(layer.title(), cw - 66), cx + 8, cy + 7, 0xFF67E8F9);

        int prevX = cx + cw - 52;
        int nextX = cx + cw - 28;
        int btnY = cy + 4;
        drawMiniBtn(g, prevX, btnY, 20, 14, "<", mouseX, mouseY, activeLayer > 0);
        drawMiniBtn(g, nextX, btnY, 20, 14, ">", mouseX, mouseY, activeLayer < layerCount - 1);

        int pillY = cy + 21;
        for (int i = 0; i < layerCount; i++) {
            int px = cx + 8 + i * 24;
            boolean sel = (i == activeLayer);
            boolean hov = inRect(mouseX, mouseY, px, pillY, 21, 13);
            g.fill(px, pillY, px + 21, pillY + 13, sel ? 0xFF0E7490 : (hov ? 0xFF1E293B : 0xFF0F172A));
            g.outline(px, pillY, 21, 13, sel ? 0xFF67E8F9 : 0xFF334155);
            g.centeredText(this.font, "L" + (i + 1), px + 11, pillY + 3, sel ? 0xFFFFFFFF : 0xFF94A3B8);
        }

        int projW = 68;
        int projX = cx + cw - projW - 8;
        boolean isThisProjected = BlueprintHologramRenderer.isActive() && BlueprintHologramRenderer.activeBlueprintIndex() == (activeTab - 1);
        boolean projHov = inRect(mouseX, mouseY, projX, pillY, projW, 13);
        int projBg = isThisProjected ? (projHov ? 0xFF991B1B : 0xFF7F1D1D) : (projHov ? 0xFF0E7490 : 0xFF164E63);
        int projBorder = isThisProjected ? 0xFFF87171 : 0xFF22D3EE;
        g.fill(projX, pillY, projX + projW, pillY + 13, projBg);
        g.outline(projX, pillY, projW, 13, projBorder);
        g.centeredText(this.font, isThisProjected ? "Clear Holo" : "Project 3D", projX + projW / 2, pillY + 3, 0xFFFFFFFF);

        String[] rows = layer.grid();
        int gridH = rows.length;
        int gridW = rows[0].length();
        int cell = BlueprintHologramMath.computeManualGridCellSize(gridW, gridH, 116, 106);
        int gridPxW = gridW * cell;
        int gridPxH = gridH * cell;
        int gx = cx + 10 + Math.max(0, (116 - gridPxW) / 2);
        int gy = cy + 40 + Math.max(0, (106 - gridPxH) / 2);

        g.fill(gx - 3, gy - 3, gx + gridPxW + 3, gy + gridPxH + 3, 0xFF060B14);
        g.outline(gx - 3, gy - 3, gridPxW + 6, gridPxH + 6, 0xFF1E293B);

        Map<Character, Integer> counts = new LinkedHashMap<>();
        LegendEntry hoveredEntry = null;

        for (int r = 0; r < gridH; r++) {
            for (int c = 0; c < gridW; c++) {
                char chCode = rows[r].charAt(c);
                int x = gx + c * cell;
                int y = gy + r * cell;
                boolean hov = inRect(mouseX, mouseY, x, y, cell, cell);

                int cellBg = 0xFF0F172A;
                int cellBorder = hov ? 0xFF67E8F9 : 0xFF1E293B;
                if (chCode == '_') {
                    cellBg = 0xFF0B2536;
                    cellBorder = hov ? 0xFF67E8F9 : 0xFF0EA5E9;
                } else if (chCode == 'W') {
                    cellBg = 0xFF0C3B66;
                }
                g.fill(x + 1, y + 1, x + cell - 1, y + cell - 1, cellBg);
                g.outline(x, y, cell, cell, cellBorder);

                LegendEntry entry = legend.get(chCode);
                if (entry != null) {
                    counts.merge(chCode, 1, Integer::sum);
                    if (!entry.icon().isEmpty()) {
                        if (cell >= 16) {
                            int off = (cell - 16) / 2;
                            g.item(entry.icon(), x + off, y + off);
                        } else {
                            g.centeredText(this.font, String.valueOf(chCode), x + cell / 2, y + Math.max(1, (cell - 8) / 2), 0xFFE2E8F0);
                        }
                    } else if (chCode == '_') {
                        g.centeredText(this.font, cell >= 16 ? "AIR" : "_", x + cell / 2, y + Math.max(1, (cell - 8) / 2), 0xFF38BDF8);
                    }
                    if (hov) {
                        hoveredEntry = entry;
                    }
                }
            }
        }

        int legX = cx + 132;
        int legY = cy + 39;
        int legW = cw - 138;
        g.text(this.font, "Layer Materials:", legX, legY, 0xFF94A3B8);
        int idx = 0;
        for (Map.Entry<Character, Integer> e : counts.entrySet()) {
            if (idx >= 5) break;
            LegendEntry le = legend.get(e.getKey());
            if (le == null) continue;
            int ly = legY + 12 + idx * 19;
            if (!le.icon().isEmpty()) {
                g.item(le.icon(), legX, ly);
            } else {
                g.fill(legX + 1, ly + 1, legX + 15, ly + 15, 0xFF0B2536);
                g.outline(legX + 1, ly + 1, 14, 14, 0xFF0EA5E9);
            }
            String label = e.getValue() + "x " + le.name();
            g.text(this.font, fit(label, legW - 20), legX + 19, ly + 4, 0xFFE2E8F0);
            if (inRect(mouseX, mouseY, legX, ly, legW, 18)) {
                hoveredEntry = le;
            }
            idx++;
        }

        int noteY = cy + ch - 34;
        g.fill(cx + 8, noteY - 3, cx + cw - 8, cy + ch - 5, 0xFF0F172A);
        g.outline(cx + 8, noteY - 3, cw - 16, 32, 0xFF1E293B);
        for (int i = 0; i < Math.min(2, layer.notes().length); i++) {
            g.text(this.font, fit(layer.notes()[i], cw - 24), cx + 13, noteY + 2 + i * 12, i == 0 ? 0xFFE2E8F0 : 0xFF94A3B8);
        }

        if (hoveredEntry != null) {
            List<Component> tip = List.of(
                    Component.literal(hoveredEntry.name()).withStyle(ChatFormatting.AQUA),
                    Component.literal(hoveredEntry.hint()).withStyle(ChatFormatting.GRAY)
            );
            g.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
        }
    }

    private void renderMobSamples(GuiGraphicsExtractor g, int cx, int cy, int cw, int ch, int mouseX, int mouseY) {
        int perPage = 10;
        int totalPages = (sampleRows.size() + perPage - 1) / perPage;
        if (samplePage >= totalPages) samplePage = 0;

        g.text(this.font, "Mob Bio-Samples (" + (samplePage + 1) + "/" + totalPages + ")", cx + 8, cy + 7, 0xFF67E8F9);
        drawMiniBtn(g, cx + cw - 52, cy + 4, 20, 14, "<", mouseX, mouseY, samplePage > 0);
        drawMiniBtn(g, cx + cw - 28, cy + 4, 20, 14, ">", mouseX, mouseY, samplePage < totalPages - 1);

        int start = samplePage * perPage;
        int colW = (cw - 22) / 2;
        for (int i = 0; i < perPage && start + i < sampleRows.size(); i++) {
            MobSampleRow row = sampleRows.get(start + i);
            int col = i % 2;
            int r = i / 2;
            int rx = cx + 8 + col * (colW + 6);
            int ry = cy + 24 + r * 28;
            g.fill(rx, ry, rx + colW, ry + 24, 0xFF0F172A);
            g.outline(rx, ry, colW, 24, 0xFF1E293B);
            g.item(row.icon(), rx + 3, ry + 4);
            g.text(this.font, row.mob(), rx + 22, ry + 3, 0xFF7DD3FC);
            g.text(this.font, fit(row.sample(), colW - 25), rx + 22, ry + 13, 0xFFCBD5E1);
        }

        g.text(this.font, fit("Tip: Use a Bio-Swab on any living mob, or collect drops/ambient shedding!", cw - 16),
                cx + 8, cy + ch - 15, 0xFF94A3B8);
    }

    private void drawMiniBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int mx, int my, boolean enabled) {
        boolean hov = enabled && inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, !enabled ? 0xFF0F172A : (hov ? 0xFF0E7490 : 0xFF1E293B));
        g.outline(x, y, w, h, !enabled ? 0xFF1E293B : (hov ? 0xFF67E8F9 : 0xFF334155));
        g.centeredText(this.font, label, x + w / 2, y + 3, enabled ? 0xFFFFFFFF : 0xFF475569);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;

        if (inRect(mx, my, x0 + PANEL_W - 46, y0 + 4, 24, 14)) {
            Minecraft.getInstance().setScreenAndShow(new BioSpliceConfigScreen(this));
            return true;
        }
        if (inRect(mx, my, x0 + PANEL_W - 18, y0 + 4, 14, 14)) {
            onClose();
            return true;
        }

        int sideX = x0 + 6;
        int sideY = y0 + 28;
        for (int i = 0; i < TABS.length; i++) {
            int ty = sideY + 4 + i * TAB_STEP;
            if (inRect(mx, my, sideX + 3, ty, SIDEBAR_W - 6, TAB_HEIGHT)) {
                activeTab = i;
                activeLayer = 0;
                return true;
            }
        }

        int cx = sideX + SIDEBAR_W + 6;
        int cy = sideY;
        int cw = PANEL_W - SIDEBAR_W - 18;

        if (activeTab >= 1 && activeTab <= blueprints.size()) {
            Blueprint bp = blueprints.get(activeTab - 1);
            int count = bp.layers().size();
            if (inRect(mx, my, cx + cw - 52, cy + 4, 20, 14) && activeLayer > 0) {
                activeLayer--;
                return true;
            }
            if (inRect(mx, my, cx + cw - 28, cy + 4, 20, 14) && activeLayer < count - 1) {
                activeLayer++;
                return true;
            }
            int pillY = cy + 21;
            int projW = 68;
            int projX = cx + cw - projW - 8;
            if (inRect(mx, my, projX, pillY, projW, 13)) {
                int bpIdx = activeTab - 1;
                if (BlueprintHologramRenderer.isActive() && BlueprintHologramRenderer.activeBlueprintIndex() == bpIdx) {
                    BlueprintHologramRenderer.clear();
                } else {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null) {
                        BlockPos anchor = mc.player.blockPosition().relative(mc.player.getDirection(), 3);
                        List<String[]> grids = new ArrayList<>();
                        for (Layer l : bp.layers()) {
                            grids.add(l.grid());
                        }
                        BlueprintHologramRenderer.project(bpIdx, bp.title(), grids, anchor, mc.player.getDirection());
                        onClose();
                    }
                }
                return true;
            }
            for (int i = 0; i < count; i++) {
                int px = cx + 8 + i * 24;
                if (inRect(mx, my, px, pillY, 21, 13)) {
                    activeLayer = i;
                    return true;
                }
            }
        } else if (activeTab == blueprints.size() + 1) {
            int totalPages = (sampleRows.size() + 9) / 10;
            if (inRect(mx, my, cx + cw - 52, cy + 4, 20, 14) && samplePage > 0) {
                samplePage--;
                return true;
            }
            if (inRect(mx, my, cx + cw - 28, cy + 4, 20, 14) && samplePage < totalPages - 1) {
                samplePage++;
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private String fit(String s, int maxW) {
        if (this.font.width(s) <= maxW) return s;
        return this.font.plainSubstrByWidth(s, Math.max(10, maxW - 6)) + "...";
    }

    private record LegendEntry(ItemStack icon, String name, String hint) {}
    private record Layer(String title, String[] grid, String[] notes) {}
    private record Blueprint(String title, List<Layer> layers) {}
    private record MobSampleRow(String mob, ItemStack icon, String sample) {}
}
