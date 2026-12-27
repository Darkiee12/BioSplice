package dev.biosplice.block;

import java.util.List;

public final class BioFusionBlueprint {
    public static final String TITLE = "Synthesis Twin-Chamber (9x5x6)";
    public static final int WIDTH = 9;
    public static final int DEPTH = 5;
    public static final int HEIGHT = 6;

    public record LayerSpec(String title, String[] rows, String[] notes) {}

    public static final List<LayerSpec> LAYERS = List.of(
            new LayerSpec(
                    "Layer 1 — Twin-Bay Floor (Y+0)",
                    new String[]{
                            "CCCCCCCCC",
                            "CCCCCCCCC",
                            "CCCCCCCCC",
                            "CCCCCCCCC",
                            "CCCCCCCCC"
                    },
                    new String[]{
                            "9x5 solid Alloy Casing or Reinforced Glass floor.",
                            "Supports two isolated 3x3x3 bays (Bay A Left, Bay B Right) with a center divider."
                    }
            ),
            new LayerSpec(
                    "Layer 2 — Bays, Articulated Arms & Controller (Y+1)",
                    new String[]{
                            "CGGGCGGGC",
                            "G...G...G",
                            "GA.AGA.AG",
                            "G...G...G",
                            "CGDGNGDGC"
                    },
                    new String[]{
                            "Place Synthesis Controller (N) at front center with a Sealed Airlock Door (D) per bay.",
                            "Mount 2 Articulated Arms (A) flanking each bay center with a center partition wall."
                    }
            ),
            new LayerSpec(
                    "Layer 3 — Mid Walls & Center Conduit (Y+2)",
                    new String[]{
                            "CGGGCGGGC",
                            "G...G...G",
                            "G...G...G",
                            "G...G...G",
                            "CGDGPGDGC"
                    },
                    new String[]{
                            "Continue outer walls, center divider, Sealed Airlock Doors (D), and Fluid Conduit (P).",
                            "Keep both 3x3x3 bay interiors clear for players and large mobs."
                    }
            ),
            new LayerSpec(
                    "Layer 4 — Upper Walls & Overhead Stasis Rigs (Y+3)",
                    new String[]{
                            "CGGGCGGGC",
                            "G...G...G",
                            "G.H.G.H.G",
                            "G...G...G",
                            "CGDGPGDGC"
                    },
                    new String[]{
                            "Mount 1 Overhead Stasis Rig (H) at the ceiling center of Bay A and Bay B.",
                            "Continue center Fluid Conduit (P) up the front pillar to meet the roof conduit."
                    }
            ),
            new LayerSpec(
                    "Layer 5 — Sealed Roof & Conduit Ports (Y+4)",
                    new String[]{
                            "CCCCCCCCC",
                            "CGGGCGGGC",
                            "CGPGCGPGC",
                            "CGGGCGGGC",
                            "CCCCPCCCC"
                    },
                    new String[]{
                            "Seal the 9x5 roof with Alloy Casing or Reinforced Glass.",
                            "Place Fluid Conduits (P) above both Overhead Stasis Rigs (H) and the front center pillar."
                    }
            ),
            new LayerSpec(
                    "Layer 6 — Overhead Conduit Bridge (Y+5)",
                    new String[]{
                            ".........",
                            ".........",
                            "..PPPPP..",
                            "....P....",
                            "....P...."
                    },
                    new String[]{
                            "Link both bay roof ports with 5 Fluid Conduits (P) and T-branch into the front pillar.",
                            "Right-click Synthesis Controller (N) to start synthesis."
                    }
            )
    );

    private BioFusionBlueprint() {}
}
