package dev.biosplice;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.biosplice.blueprint.LabBlueprintCatalog;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaxonomyAndManualSyncTest {
    @Test
    void blockDisplayNamesHaveNoBioPrefix() throws Exception {
        String raw = Files.readString(Path.of("src/main/resources/assets/biosplice/lang/en_us.json"));
        JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
        int blockCount = 0;
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            if (!entry.getKey().startsWith("block.biosplice.")) {
                continue;
            }
            blockCount++;
            String value = entry.getValue().getAsString();
            assertFalse(
                    value.toLowerCase().contains("bio-"),
                    "Block display name still contains Bio- prefix: " + entry.getKey() + " -> " + value
            );
        }
        assertTrue(blockCount >= 38, "Expected at least 38 block lang entries");
    }

    @Test
    void traitChamberBlueprintCompliesWithManualConstraintsAndIncubatorRetired() {
        assertTrue(LabBlueprintCatalog.byId("bio_incubator").isEmpty());
        LabBlueprintCatalog.BlueprintEntry traitEntry = LabBlueprintCatalog.byId("gene_sculptor").orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(4, traitEntry.variants().size(), "Expected 4 size variants (5x5x5 to 11x11x11)");
        for (LabBlueprintCatalog.BlueprintVariant variant : traitEntry.variants()) {
            int arms = 0;
            int rigs = 0;
            int controllers = 0;
            int monitors = 0;
            int intakes = 0;
            int doors = 0;
            for (LabBlueprintCatalog.BlueprintLayer layer : variant.layers()) {
                Set<Character> codes = new HashSet<>();
                for (String row : layer.grid()) {
                    for (int i = 0; i < row.length(); i++) {
                        char ch = row.charAt(i);
                        if (ch != '_' && ch != '.') {
                            codes.add(ch);
                        }
                        if (ch == 'A') arms++;
                        if (ch == 'H') rigs++;
                        if (ch == 'g') controllers++;
                        if (ch == 'M') monitors++;
                        if (ch == 'k') intakes++;
                        if (ch == 'D') doors++;
                    }
                }
                assertTrue(
                        codes.size() <= 5,
                        "Layer " + layer.title() + " has " + codes.size() + " distinct non-air codes (> 5)"
                );
                for (String note : layer.notes()) {
                    assertTrue(
                            note.length() <= 46,
                            "Manual note exceeds 46 chars (" + note.length() + "): " + note
                    );
                }
            }
            org.junit.jupiter.api.Assertions.assertEquals(4, arms, "Variant " + variant.sizeLabel() + " must have 4 Articulated Arms");
            org.junit.jupiter.api.Assertions.assertEquals(1, rigs, "Variant " + variant.sizeLabel() + " must have 1 Overhead Stasis Rig");
            org.junit.jupiter.api.Assertions.assertEquals(1, controllers, "Variant " + variant.sizeLabel() + " must have 1 Trait Controller");
            org.junit.jupiter.api.Assertions.assertEquals(1, monitors, "Variant " + variant.sizeLabel() + " must have 1 Telemetry Monitor");
            org.junit.jupiter.api.Assertions.assertEquals(1, intakes, "Variant " + variant.sizeLabel() + " must have 1 Modular Intake Port");
            assertTrue(doors >= 1, "Variant " + variant.sizeLabel() + " must have Sealed Airlock Door");
        }
    }

    @Test
    void manualAndCatalogHaveNoLegacyBioNames() throws Exception {
        String manual = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/client/java/dev/biosplice/client/screen/LabManualScreen.java")
        );
        String catalog = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/dev/biosplice/blueprint/LabBlueprintCatalog.java")
        );
        String fusion = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/dev/biosplice/block/BioFusionBlueprint.java")
        );
        String[] forbidden = {
                "Bio-",
                "Pod Controller",
                "Sterile Vial",
                "Specimen Swab",
                "Lab Glass",
                "Restraint Arms",
                "Stasis Helmet",
                "Litematica"
        };
        for (String term : forbidden) {
            org.junit.jupiter.api.Assertions.assertFalse(manual.contains(term), "LabManualScreen still contains '" + term + "'");
            org.junit.jupiter.api.Assertions.assertFalse(catalog.contains(term), "LabBlueprintCatalog still contains '" + term + "'");
            org.junit.jupiter.api.Assertions.assertFalse(fusion.contains(term), "BioFusionBlueprint still contains '" + term + "'");
        }
    }

    @Test
    void allRegisteredBlocksBlockRainInHeightmapTags() throws Exception {
        String reg = Files.readString(Path.of("src/main/java/dev/biosplice/registry/BioSpliceRegistries.java"));
        var matcher = java.util.regex.Pattern.compile("registerBlock\\(\"([a-z0-9_]+)\"").matcher(reg);
        Set<String> registered = new HashSet<>();
        while (matcher.find()) {
            registered.add("biosplice:" + matcher.group(1));
        }
        assertTrue(registered.size() >= 38, "Expected at least 38 registered blocks");
        for (String tagFile : new String[]{
                "src/main/resources/data/minecraft/tags/block/blocks_motion_in_heightmap.json",
                "src/main/resources/data/minecraft/tags/block/blocks_motion_no_leaves.json"
        }) {
            JsonObject obj = JsonParser.parseString(Files.readString(Path.of(tagFile))).getAsJsonObject();
            Set<String> tagged = new HashSet<>();
            for (JsonElement el : obj.getAsJsonArray("values")) {
                tagged.add(el.getAsString());
            }
            for (String blockId : registered) {
                assertTrue(tagged.contains(blockId), blockId + " is missing from " + tagFile + " (rain will pass through it)");
            }
        }
    }
}
