package dev.biosplice.block;

import java.util.List;

public final class BioFusionBlueprint {
    public static final String TITLE = "Bio-Fusion Twin-Chamber (9x5x6)";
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
                            "9x5 solid Bio-Lab Casing or Containment Glass Block floor.",
                            "Supports two isolated 3x3x3 bays (Bay A Left, Bay B Right) with a center divider."
                    }
            ),
            new LayerSpec(
                    "Layer 2 — Bays, Restraint Arms & Controller (Y+1)",
                    new String[]{
                            "CGGGCGGGC",
                            "G...G...G",
                            "GA.AGA.AG",
                            "G...G...G",
                            "CGDGNGDGC"
                    },
                    new String[]{
                            "Place Bio-Fusion Controller (N) flush at front center, with an Airlock Door (D) per bay (1x3 or 3x3).",
                            "Mount 2x Restraint Arms (A) flanking each bay center and a center Glass/Casing partition wall."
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
                            "Continue outer walls, center divider wall, both Airlock Doors (D), and Bio-Pipe (P) above Controller (N).",
                            "Keep both 3x3x3 bay interiors clear for players and large mobs."
                    }
            ),
            new LayerSpec(
                    "Layer 4 — Upper Walls & Stasis Helmets (Y+3)",
                    new String[]{
                            "CGGGCGGGC",
                            "G...G...G",
                            "G.H.G.H.G",
                            "G...G...G",
                            "CGDGPGDGC"
                    },
                    new String[]{
                            "Mount 1x Stasis Helmet Rig (H) at the ceiling center of Bay A and 1x in Bay B.",
                            "Continue center Bio-Pipe (P) up the front pillar to meet the roof conduit."
                    }
            ),
            new LayerSpec(
                    "Layer 5 — Sealed Roof & Pipe Ports (Y+4)",
                    new String[]{
                            "CCCCCCCCC",
                            "CGGGCGGGC",
                            "CGPGCGPGC",
                            "CGGGCGGGC",
                            "CCCCPCCCC"
                    },
                    new String[]{
                            "Seal the 9x5 roof with Bio-Lab Casing or Containment Glass Blocks.",
                            "Place Bio-Pipes (P) directly above both Stasis Helmets (H) and the front center pillar."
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
                            "Link both bay roof ports with 5x Bio-Pipes (P) and T-branch forward into the front pillar pipe.",
                            "Right-click Controller (N) to run zero-clipping Conduit-Transfer Fusion!"
                    }
            )
    );

    private BioFusionBlueprint() {}
}
