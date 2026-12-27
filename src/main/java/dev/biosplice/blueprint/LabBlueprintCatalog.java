package dev.biosplice.blueprint;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.block.BioFusionBlueprint;
import dev.biosplice.block.BlueprintHologramMath;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class LabBlueprintCatalog {
    public record BlueprintLayer(String title, String[] grid, String[] notes) {}

    public record BlueprintVariant(String sizeLabel, String title, List<BlueprintLayer> layers, boolean clearInteriorAir) {}

    public record BlueprintEntry(String id, String tabLabel, List<BlueprintVariant> variants) {
        public BlueprintVariant variantAt(int idx) {
            if (variants.isEmpty()) {
                throw new IllegalStateException("Blueprint has no variants: " + id);
            }
            int safe = Math.floorMod(idx, variants.size());
            return variants.get(safe);
        }

        public boolean hasMultipleSizes() {
            return variants.size() > 1;
        }
    }

    public record BlueprintCell(int dx, int dy, int dz, char code) {}

    private static final List<BlueprintEntry> ENTRIES = buildEntries();

    private LabBlueprintCatalog() {}

    public static List<BlueprintEntry> all() {
        return ENTRIES;
    }

    public static Optional<BlueprintEntry> byId(String id) {
        for (BlueprintEntry entry : ENTRIES) {
            if (entry.id().equals(id)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    public static int indexOf(String id) {
        for (int i = 0; i < ENTRIES.size(); i++) {
            if (ENTRIES.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    public static List<BlueprintCell> buildPlacementCells(BlueprintVariant variant, Direction facing) {
        List<BlueprintCell> cells = new ArrayList<>();
        List<BlueprintLayer> layers = variant.layers();
        if (layers.isEmpty()) {
            return List.of();
        }
        int gridH = layers.get(0).grid().length;
        int gridW = layers.get(0).grid()[0].length();
        int offX = gridW / 2;
        int offZ = gridH / 2;
        for (int y = 0; y < layers.size(); y++) {
            String[] rows = layers.get(y).grid();
            for (int r = 0; r < rows.length; r++) {
                String row = rows[r];
                for (int c = 0; c < row.length(); c++) {
                    char code = row.charAt(c);
                    if (code == '.') {
                        continue;
                    }
                    int[] rot = BlueprintHologramMath.rotateOffset(c - offX, r - offZ, facing);
                    cells.add(new BlueprintCell(rot[0], y, rot[1], code));
                }
            }
        }
        return List.copyOf(cells);
    }

    public static int maxHorizontalRadius(BlueprintVariant variant) {
        if (variant.layers().isEmpty()) {
            return 2;
        }
        String[] first = variant.layers().get(0).grid();
        int h = first.length;
        int w = first[0].length();
        return Math.max(w, h) / 2 + 1;
    }

    public static void placeInWorld(
            ServerLevel level,
            ServerPlayer player,
            String blueprintId,
            int variantIndex,
            BlockPos origin,
            Direction facing
    ) {
        if (!player.isCreative()) {
            player.sendOverlayMessage(Component.literal("Instant Build requires Creative Mode").withStyle(ChatFormatting.RED));
            return;
        }
        Optional<BlueprintEntry> entryOpt = byId(blueprintId);
        if (entryOpt.isEmpty()) {
            player.sendOverlayMessage(Component.literal("Unknown blueprint").withStyle(ChatFormatting.RED));
            return;
        }
        if (origin.distSqr(player.blockPosition()) > 128.0 * 128.0) {
            player.sendOverlayMessage(Component.literal("Blueprint origin is too far away").withStyle(ChatFormatting.RED));
            return;
        }
        Direction safeFacing = facing.getAxis().isHorizontal() ? facing : Direction.NORTH;
        BlueprintVariant variant = entryOpt.get().variantAt(variantIndex);
        List<BlueprintCell> cells = buildPlacementCells(variant, safeFacing);
        if (cells.isEmpty()) {
            return;
        }
        int placed = 0;
        for (BlueprintCell cell : cells) {
            BlockPos worldPos = origin.offset(cell.dx(), cell.dy(), cell.dz());
            if (!level.isInWorldBounds(worldPos)) {
                continue;
            }
            if (cell.code() == '_') {
                if (variant.clearInteriorAir()) {
                    level.setBlock(worldPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                continue;
            }
            BlockState state = resolveBlockState(cell.code(), safeFacing);
            level.setBlock(worldPos, state, Block.UPDATE_ALL);
            placed++;
        }
        WorldAudio.play(level, origin, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.9f, 1.25f);
        WorldAudio.play(level, origin, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 1.35f);
        level.sendParticles(ParticleTypes.END_ROD, origin.getX() + 0.5, origin.getY() + 1.5, origin.getZ() + 0.5, 24, 1.5, 1.5, 1.5, 0.04);
        player.sendOverlayMessage(Component.literal("Built " + variant.title() + " (" + placed + " blocks)").withStyle(ChatFormatting.AQUA));
    }

    public static BlockState resolveBlockState(char code, Direction facing) {
        Direction outward = facing.getOpposite();
        BlockState base = switch (code) {
            case 'C' -> BioSpliceRegistries.LAB_CASING_BLOCK.defaultBlockState();
            case 'G', 's' -> BioSpliceRegistries.CONTAINMENT_GLASS_CUBE_BLOCK.defaultBlockState();
            case 'D' -> BioSpliceRegistries.AIRLOCK_DOOR_BLOCK.defaultBlockState();
            case 'O' -> BioSpliceRegistries.TRANSFORMATION_POD_BLOCK.defaultBlockState();
            case 'A' -> BioSpliceRegistries.RESTRAINT_ARM_BLOCK.defaultBlockState();
            case 'H' -> BioSpliceRegistries.STASIS_HELMET_RIG_BLOCK.defaultBlockState();
            case 'P' -> BioSpliceRegistries.BIO_PIPE_BLOCK.defaultBlockState();
            case 'U' -> BioSpliceRegistries.FLUID_PUMP_BLOCK.defaultBlockState();
            case 'E' -> BioSpliceRegistries.DNA_ANALYZER_BLOCK.defaultBlockState();
            case 'B' -> BioSpliceRegistries.BIO_INTAKE_PORT_BLOCK.defaultBlockState();
            case 'S' -> BioSpliceRegistries.DNA_SPLICER_BLOCK.defaultBlockState();
            case 'V' -> BioSpliceRegistries.VIAL_PURIFIER_BLOCK.defaultBlockState();
            case 'X' -> BioSpliceRegistries.BLOOD_EXTRACTOR_BLOCK.defaultBlockState();
            case 'F' -> BioSpliceRegistries.CRYO_FREEZER_BLOCK.defaultBlockState();
            case 'M' -> BioSpliceRegistries.LAB_MONITOR_BLOCK.defaultBlockState();
            case 'K' -> BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_BLOCK.defaultBlockState();
            case 'N' -> BioSpliceRegistries.BIO_FUSION_CONTROLLER_BLOCK.defaultBlockState();
            case 'R' -> BioSpliceRegistries.DISSOLUTION_BOOTH_CORE_BLOCK.defaultBlockState();
            case 'T' -> BioSpliceRegistries.BIO_CONVEYOR_BELT_BLOCK.defaultBlockState();
            case 'I' -> BioSpliceRegistries.BIO_INTAKE_GATE_BLOCK.defaultBlockState();
            case 'L' -> BioSpliceRegistries.BIO_EMITTER_ARM_BLOCK.defaultBlockState();
            case 'Q' -> BioSpliceRegistries.DNA_RECONFIGURATOR_BLOCK.defaultBlockState();
            case 'Z' -> BioSpliceRegistries.BIO_LINK_ROUTER_BLOCK.defaultBlockState();
            case 'Y' -> BioSpliceRegistries.UPLINK_DISH_BLOCK.defaultBlockState();
            case 'v' -> BioSpliceRegistries.CLONE_VAT_CONTROLLER_BLOCK.defaultBlockState();
            case 'k' -> BioSpliceRegistries.CLONE_VAT_INTAKE_BLOCK.defaultBlockState();
            case 'd' -> BioSpliceRegistries.DRONE_STATION_CORE_BLOCK.defaultBlockState();
            case 'y' -> BioSpliceRegistries.DRONE_SUPPLY_BAY_BLOCK.defaultBlockState();
            case 't' -> BioSpliceRegistries.PERFUSION_TUBING_BLOCK.defaultBlockState();
            case 'r' -> BioSpliceRegistries.PERFUSION_RESERVOIR_BLOCK.defaultBlockState();
            case 'g' -> BioSpliceRegistries.GENE_SCULPTOR_BLOCK.defaultBlockState();
            case 'W' -> Blocks.WATER.defaultBlockState();
            case '_' -> Blocks.AIR.defaultBlockState();
            default -> BioSpliceRegistries.LAB_CASING_BLOCK.defaultBlockState();
        };
        if (base.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            Direction targetFacing = switch (code) {
                case 'T', 'I' -> facing;
                case 'O' -> facing.getCounterClockWise();
                default -> outward;
            };
            return base.setValue(BlockStateProperties.HORIZONTAL_FACING, targetFacing);
        }
        return base;
    }

    private static List<BlueprintEntry> buildEntries() {
        List<BlueprintEntry> list = new ArrayList<>();

        list.add(new BlueprintEntry(
                "dna_extractor",
                "Genome Extractor",
                List.of(new BlueprintVariant(
                        "3x2",
                        "Genome Extractor (3x2)",
                        List.of(
                                new BlueprintLayer("Layer 1 — Base & Pillar (Y+0)", new String[]{
                                        "...",
                                        "CEM",
                                        "..."
                                }, new String[]{
                                        "Place Alloy Casing (C) beside Genome Extractor (E) to start the 3x2 frame.",
                                        "Shift+Right-Click the Genome Extractor with an Empty Sample Vial to insert it."
                                }),
                                new BlueprintLayer("Layer 2 — Pillar & Air Gap (Y+1)", new String[]{
                                        "...",
                                        "C_.",
                                        "..."
                                }, new String[]{
                                        "Stack Alloy Casing, Reinforced Glass, or Fluid Conduit on the pillar; keep above Extractor open air.",
                                        "The glass vial sits here and catches falling titration drops."
                                }),
                                new BlueprintLayer("Layer 3 — Pillar & Intake Press Port (Y+2)", new String[]{
                                        "...",
                                        "CB.",
                                        "..."
                                }, new String[]{
                                        "Finish the 3-high pillar (C) and place Intake Press Port (B) above the air gap.",
                                        "Right-click (Shift for stack) or drop samples into Intake Press Port to crush and drip."
                                })
                        ),
                        true
                ))
        ));

        list.add(new BlueprintEntry(
                "blood_rig",
                "Heme Sampling Rig",
                List.of(new BlueprintVariant(
                        "3x1",
                        "Heme Sampling Rig (3x1)",
                        List.of(
                                new BlueprintLayer("Layer 1 — Station & Reservoir (Y+0)", new String[]{
                                        "...",
                                        "Xtr",
                                        "..."
                                }, new String[]{
                                        "Standalone: Load Empty Sample Vial into Heme Sampling Rig (X) and Shift+Right-Click for Human DNA.",
                                        "Optional: Connect Perfusion Line (t) to Coolant Reservoir (r) with no vial loaded to store Blood."
                                })
                        ),
                        false
                ))
        ));

        list.add(new BlueprintEntry(
                "transform_pod",
                "Morph Chamber",
                List.of(
                        buildTransformationPodVariant(5),
                        buildTransformationPodVariant(7),
                        buildTransformationPodVariant(9),
                        buildTransformationPodVariant(11)
                )
        ));

        List<BlueprintLayer> fusionLayers = new ArrayList<>();
        for (BioFusionBlueprint.LayerSpec spec : BioFusionBlueprint.LAYERS) {
            fusionLayers.add(new BlueprintLayer(spec.title(), spec.rows(), spec.notes()));
        }
        list.add(new BlueprintEntry(
                "bio_fusion",
                "Synthesis",
                List.of(new BlueprintVariant("9x5x6", BioFusionBlueprint.TITLE, List.copyOf(fusionLayers), true))
        ));

        list.add(new BlueprintEntry(
                "conveyor",
                "Conveyor",
                List.of(new BlueprintVariant(
                        "5x6x4",
                        "Dissolution Conveyor (5x6x4)",
                        List.of(
                                new BlueprintLayer("Layer 1 — 5x6 Solid Deck & Track (Y+0)", new String[]{
                                        "CCCCC",
                                        "CCRCC",
                                        "CCTCC",
                                        "CCTCC",
                                        "CCTCC",
                                        "CCICC"
                                }, new String[]{
                                        "Build a 5x6 Alloy Casing (C) deck with Dissolution Core (R), 3 Transfer Conveyors (T), and Specimen Intake Gate (I).",
                                        "Compact 3x6x3 layouts are also supported."
                                }),
                                new BlueprintLayer("Layer 2 — Side Console, Windows & Emitters (Y+1)", new String[]{
                                        "CCCCC",
                                        "GL_LG",
                                        "C___C",
                                        "K....",
                                        ".....",
                                        "....."
                                }, new String[]{
                                        "Place Conveyor Controller (K) on the left deck facing the gate, with 2 Emitter Arms (L) inside.",
                                        "Frame the booth with Alloy Casing (C) pillars and Reinforced Glass (G) viewing bays."
                                }),
                                new BlueprintLayer("Layer 3 — Upper Glass Bay & Portal Arch (Y+2)", new String[]{
                                        "CCCCC",
                                        "G___G",
                                        "C___C",
                                        ".....",
                                        ".....",
                                        "....."
                                }, new String[]{
                                        "Extend the 2-tall Reinforced Glass (G) side windows and front Alloy Casing (C) portal pillars.",
                                        "Keep the 3-wide booth interior and portal opening clear."
                                }),
                                new BlueprintLayer("Layer 4 — Armored Booth Roof & Skylight (Y+3)", new String[]{
                                        "CCCCC",
                                        "CCGCC",
                                        "CCCCC",
                                        ".....",
                                        ".....",
                                        "....."
                                }, new String[]{
                                        "Cap the 5x3 booth roof with Alloy Casing (C) and a Reinforced Glass (G) skylight.",
                                        "Hydraulic presses slowly squeeze mobs or players (fatal) into random-purity DNA vials (25% baby variant if supported)."
                                })
                        ),
                        true
                ))
        ));

        list.add(new BlueprintEntry(
                "water_lab",
                "Water & Lab",
                List.of(new BlueprintVariant(
                        "5x5x2",
                        "Water Supply & Lab Bench",
                        List.of(
                                new BlueprintLayer("Layer 1 — Pump & Stations (Y+0)", new String[]{
                                        "WW...",
                                        "WWU..",
                                        ".....",
                                        "V.SXF",
                                        "....."
                                }, new String[]{
                                        "Place Intake Pump (U) touching Water (W) for continuous water supply.",
                                        "Place Vessel Sterilizer (V), Sequence Splicer (S), Heme Sampling Rig (X), and Cryo-Storage Unit (F)."
                                }),
                                new BlueprintLayer("Layer 2 — Conduit Routing (Y+1)", new String[]{
                                        ".....",
                                        "..P..",
                                        "PPP..",
                                        "P....",
                                        "....."
                                }, new String[]{
                                        "Route Intake Pump (U) to Vessel Sterilizer (V) and Chamber, or Heme Sampling Rig (X) to Genome Extractor.",
                                        "Hoppers: Cryo-Storage Unit (top vials, side ice) and Vessel Sterilizer (top vials, side water)."
                                })
                        ),
                        false
                ))
        ));

        list.add(new BlueprintEntry(
                "bio_replicator",
                "Replicator",
                List.of(new BlueprintVariant(
                        "5x6x5",
                        "Replicator Core (5x6x5)",
                        List.of(
                                new BlueprintLayer("Layer 1 — Base & Ports (Y+0)", new String[]{
                                        "CCCCC",
                                        "CkCkC",
                                        "CCkCC",
                                        "CkCkC",
                                        "CCvCC"
                                }, new String[]{
                                        "5x5 base: Replicator Core (v) front-center with Alloy Casing and Modular Intake Ports (k).",
                                        "Connect Thermal Autoclave, Water Deionizer, Coolant Reservoir, and Core Sample Extractor to ports."
                                }),
                                new BlueprintLayer("Layer 2 — Lower Glass Wall (Y+1)", new String[]{
                                        "sssss",
                                        "s___s",
                                        "s___s",
                                        "s___s",
                                        "sssss"
                                }, new String[]{
                                        "Reinforced Glass or Stained Glass perimeter (48 total).",
                                        "Keep the 3x3x3 interior (_) open for the subject."
                                }),
                                new BlueprintLayer("Layer 3 — Mid Glass Wall (Y+2)", new String[]{
                                        "sssss",
                                        "s___s",
                                        "s___s",
                                        "s___s",
                                        "sssss"
                                }, new String[]{
                                        "Right-click Replicator Core (v) with Assembly Hammer to seal",
                                        "all 48 glass blocks into a curved cylinder."
                                }),
                                new BlueprintLayer("Layer 4 — Upper Glass Wall (Y+3)", new String[]{
                                        "sssss",
                                        "s___s",
                                        "s___s",
                                        "s___s",
                                        "sssss"
                                }, new String[]{
                                        "Needs 206 Bones, 100 Sterile Tissue Culture, 4 Blood, and 4000 mL Saline.",
                                        "Lyse suspended subject to fill connected Core Sample Extractor vials."
                                }),
                                new BlueprintLayer("Layer 5 — Suspension Rig Roof (Y+4)", new String[]{
                                        "CCCCC",
                                        "CACAC",
                                        "CCHCC",
                                        "CACAC",
                                        "CCCCC"
                                }, new String[]{
                                        "Center Overhead Stasis Rig (H), 4 inner-corner Articulated Arms (A), and 20 Alloy Casings.",
                                        "Baby with Golden Dandelion stays permanently baby."
                                }),
                                new BlueprintLayer("Layer 6 — Roof Uplink Array (Y+5)", new String[]{
                                        ".....",
                                        "..Z..",
                                        "..Y..",
                                        ".....",
                                        "....."
                                }, new String[]{
                                        "Mount Phased-Array Uplink (Y) on center with Signal Link Router (Z) behind it.",
                                        "Powers Player and Link tabs; File works offline."
                                })
                        ),
                        true
                ))
        ));

        list.add(new BlueprintEntry(
                "drone_station",
                "Drone Dock",
                List.of(new BlueprintVariant(
                        "3x3x3",
                        "Drone Dock & Construct (3x3x3)",
                        List.of(
                                new BlueprintLayer("Layer 1 — Drone Pad Base (Y+0)", new String[]{
                                        "CCC",
                                        "ydy",
                                        "CCC"
                                }, new String[]{
                                        "1+ Cargo Supply Bay + Casing. Hammer to lock.",
                                        "Vial=task, Shift+Click=cancel, Hand=GUI."
                                }),
                                new BlueprintLayer("Layer 2 — Drone Frame Body (Y+1)", new String[]{
                                        "...",
                                        "ACA",
                                        "..."
                                }, new String[]{
                                        "Place Alloy Casing + 2 Articulated Arms.",
                                        "Can be built on top of the pad or anywhere nearby."
                                }),
                                new BlueprintLayer("Layer 3 — Drone Frame Head (Y+2)", new String[]{
                                        "...",
                                        ".H.",
                                        "..."
                                }, new String[]{
                                        "Top with Overhead Stasis Rig to assemble Drone.",
                                        "Or tap the Rig with Assembly Hammer; auto-binds to pad."
                                })
                        ),
                        false
                ))
        ));

        list.add(new BlueprintEntry(
                "gene_sculptor",
                "Trait Chamber",
                List.of(
                        buildTraitChamberVariant(5),
                        buildTraitChamberVariant(7),
                        buildTraitChamberVariant(9),
                        buildTraitChamberVariant(11)
                )
        ));

        return List.copyOf(list);
    }

    public static BlueprintVariant buildTransformationPodVariant(int size) {
        int mid = size / 2;
        int armY = Math.max(2, size / 2);
        int helmetY = size - 2;
        int doorHalfW = size >= 7 ? 1 : 0;
        int doorMaxY = size >= 9 ? 4 : (size >= 7 ? 3 : 2);
        int inner = size - 2;
        String sizeLabel = size + "x" + size + "x" + size;
        List<BlueprintLayer> layers = new ArrayList<>(size);

        for (int y = 0; y < size; y++) {
            String[] rows = new String[size];
            for (int r = 0; r < size; r++) {
                StringBuilder sb = new StringBuilder(size);
                for (int c = 0; c < size; c++) {
                    boolean borderR = r == 0 || r == size - 1;
                    boolean borderC = c == 0 || c == size - 1;
                    boolean corner = borderR && borderC;
                    if (y == 0) {
                        sb.append('C');
                    } else if (y == size - 1) {
                        sb.append((borderR || borderC) ? 'C' : 'G');
                    } else if (corner) {
                        sb.append('C');
                    } else if (r == size - 1) {
                        boolean inDoorX = c >= mid - doorHalfW && c <= mid + doorHalfW;
                        if (inDoorX && y <= doorMaxY) {
                            sb.append('D');
                        } else if (y <= doorMaxY && (c == mid - doorHalfW - 1 || c == mid + doorHalfW + 1)) {
                            sb.append('C');
                        } else {
                            sb.append('G');
                        }
                    } else if (c == 0 && r == mid && y == 1) {
                        sb.append('O');
                    } else if (c == size - 1 && r == mid && y == 1) {
                        sb.append('P');
                    } else if (borderR || borderC) {
                        sb.append('G');
                    } else if (y == armY && (r == 1 || r == size - 2) && (c == 1 || c == size - 2)) {
                        sb.append('A');
                    } else if (y == helmetY && r == mid && c == mid) {
                        sb.append('H');
                    } else {
                        sb.append('_');
                    }
                }
                rows[r] = sb.toString();
            }

            String title;
            String[] notes;
            if (y == 0) {
                title = "Layer 1 — Floor (Y+0)";
                notes = new String[]{
                        sizeLabel + " Chamber (" + inner + "x" + inner + "x" + inner + " interior). Alloy Casing & Reinforced Glass are interchangeable.",
                        "Shift+Right-Click in air with Field Manual to cycle 5x5x5, 7x7x7, 9x9x9, and 11x11x11 sizes."
                };
            } else if (y == 1) {
                title = "Layer 2 — Lower Walls, Controller & Door (Y+1)";
                notes = new String[]{
                        "Chamber Controller (O) on left, Fluid Conduit (P) on right, Sealed Airlock Doors (D) in front.",
                        "Connect Fluid Conduit (P) to an Intake Pump touching water so fluid fills the chamber."
                };
            } else if (y == armY) {
                title = "Layer " + (y + 1) + " — Mid Walls & 4 Articulated Arms (Y+" + y + ")";
                notes = new String[]{
                        "Mount 4 Articulated Arms (A) at the inner corners — arms extend up to 10 blocks.",
                        "Keep the interior (_) open air so subjects fit cleanly inside."
                };
            } else if (y == helmetY) {
                title = "Layer " + (y + 1) + " — Upper Walls & Overhead Stasis Rig (Y+" + y + ")";
                notes = new String[]{
                        "Hang 1 Overhead Stasis Rig (H) at the center below the ceiling (or embedded in the roof).",
                        "All interior air cells (_) stay clear for morphing."
                };
            } else if (y == size - 1) {
                title = "Layer " + (y + 1) + " — Sealed Ceiling (Y+" + y + ")";
                notes = new String[]{
                        "Seal the roof completely with Alloy Casing (C) and Reinforced Glass (G).",
                        "Load a Spliced DNA Vial in the Chamber Controller, step inside, and press Start."
                };
            } else {
                title = "Layer " + (y + 1) + " — Containment Walls (Y+" + y + ")";
                notes = new String[]{
                        "Continue Alloy Casing (C) corners, Reinforced Glass (G) walls, and Sealed Airlock Door (D).",
                        "Larger chambers fit tall or wide mobs without clipping."
                };
            }
            layers.add(new BlueprintLayer(title, rows, notes));
        }

        return new BlueprintVariant(sizeLabel, "Modular Chamber (" + sizeLabel + ")", List.copyOf(layers), true);
    }

    public static BlueprintVariant buildTraitChamberVariant(int size) {
        int mid = size / 2;
        int armY = Math.max(2, size / 2);
        int helmetY = size - 2;
        int doorHalfW = size >= 7 ? 1 : 0;
        int doorMaxY = size >= 9 ? 4 : (size >= 7 ? 3 : 2);
        int inner = size - 2;
        String sizeLabel = size + "x" + size + "x" + size;
        List<BlueprintLayer> layers = new ArrayList<>(size);

        for (int y = 0; y < size; y++) {
            String[] rows = new String[size];
            for (int r = 0; r < size; r++) {
                StringBuilder sb = new StringBuilder(size);
                for (int c = 0; c < size; c++) {
                    boolean borderR = r == 0 || r == size - 1;
                    boolean borderC = c == 0 || c == size - 1;
                    boolean corner = borderR && borderC;
                    if (y == 0) {
                        sb.append('C');
                    } else if (y == size - 1) {
                        sb.append((borderR || borderC) ? 'C' : 'G');
                    } else if (corner) {
                        sb.append('C');
                    } else if (r == size - 1) {
                        boolean inDoorX = c >= mid - doorHalfW && c <= mid + doorHalfW;
                        if (inDoorX && y <= doorMaxY) {
                            sb.append('D');
                        } else if (y == 1 || (y <= doorMaxY && (c == mid - doorHalfW - 1 || c == mid + doorHalfW + 1))) {
                            sb.append('C');
                        } else {
                            sb.append('G');
                        }
                    } else if (y == 1 && r == 0 && c == mid) {
                        sb.append('g');
                    } else if (y == 1 && c == 0 && r == mid) {
                        sb.append('k');
                    } else if (y == 1 && c == size - 1 && r == mid) {
                        sb.append('y');
                    } else if (y == 1 && (borderR || borderC)) {
                        sb.append('C');
                    } else if (y >= 2 && y <= size - 2 && r == 0 && c == mid) {
                        sb.append('P');
                    } else if (y == helmetY && r == 0 && c == mid - 1) {
                        sb.append('M');
                    } else if (borderR || borderC) {
                        sb.append('G');
                    } else if (y == armY && (r == 1 || r == size - 2) && (c == 1 || c == size - 2)) {
                        sb.append('A');
                    } else if (y == helmetY && r == mid && c == mid) {
                        sb.append('H');
                    } else {
                        sb.append('_');
                    }
                }
                rows[r] = sb.toString();
            }

            String title;
            String[] notes;
            if (y == 0) {
                title = "Layer 1 — Alloy Floor (Y+0)";
                notes = new String[]{
                        sizeLabel + " Alloy Casing floor (" + inner + "x" + inner + " interior).",
                        "Shift+R-Click holo to cycle 5x5 to 11x11."
                };
            } else if (y == 1) {
                title = "Layer 2 — Core, Port & Door (Y+1)";
                notes = new String[]{
                        "Trait Ctrl (g), Intake (k), Supply Bay (y).",
                        "Conduit (P) rises above (g) for reagent feed."
                };
            } else if (y == armY) {
                title = "Layer " + (y + 1) + " — Arms & Glass (Y+" + y + ")";
                notes = new String[]{
                        "4 Articulated Arms (A) at inner corners.",
                        "Conduit (P) links reagent dock to rig."
                };
            } else if (y == helmetY) {
                title = "Layer " + (y + 1) + " — Upper Glass & Rig (Y+" + y + ")";
                notes = new String[]{
                        "Overhead Stasis Rig (H) centers over pad.",
                        "Telemetry Monitor (M) sits beside Conduit (P)."
                };
            } else if (y == size - 1) {
                title = "Layer " + (y + 1) + " — Sealed Roof (Y+" + y + ")";
                notes = new String[]{
                        "Hammer (g) to lock shell & feed pipes.",
                        "Open GUI to stage traits & press Start."
                };
            } else {
                title = "Layer " + (y + 1) + " — Containment Walls (Y+" + y + ")";
                notes = new String[]{
                        "Continue Casing (C) corners & Glass (G).",
                        "Conduit (P) rises above Trait Ctrl (g)."
                };
            }
            layers.add(new BlueprintLayer(title, rows, notes));
        }

        return new BlueprintVariant(sizeLabel, "Trait Chamber (" + sizeLabel + ")", List.copyOf(layers), true);
    }
}
