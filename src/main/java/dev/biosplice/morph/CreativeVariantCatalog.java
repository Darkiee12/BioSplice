package dev.biosplice.morph;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;

public final class CreativeVariantCatalog {
    public record VariantOption(String id, String displayLabel) {
        public VariantOption {
            id = id.trim().toLowerCase(Locale.ROOT);
            displayLabel = displayLabel.isBlank() ? formatLabel(id) : displayLabel.trim();
        }
    }

    private static final List<VariantOption> DYE_COLORS = options(
            "white", "orange", "magenta", "light_blue",
            "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue",
            "brown", "green", "red", "black"
    );

    private static final List<VariantOption> CLIMATE_VARIANTS = options("temperate", "warm", "cold");

    private static final List<VariantOption> CUBE_SIZES = List.of(
            new VariantOption("small", "Small"),
            new VariantOption("medium", "Medium"),
            new VariantOption("large", "Large")
    );

    private static final List<VariantOption> SHULKER_COLORS = buildShulkerColors();

    private static final Map<String, List<VariantOption>> CATALOG = Map.ofEntries(
            Map.entry("sheep", DYE_COLORS),
            Map.entry("horse", options("white", "creamy", "chestnut", "brown", "black", "gray", "dark_brown")),
            Map.entry("frog", CLIMATE_VARIANTS),
            Map.entry("cow", CLIMATE_VARIANTS),
            Map.entry("chicken", CLIMATE_VARIANTS),
            Map.entry("pig", CLIMATE_VARIANTS),
            Map.entry("slime", CUBE_SIZES),
            Map.entry("magma_cube", CUBE_SIZES),
            Map.entry("sulfur_cube", CUBE_SIZES),
            Map.entry("wolf", options("pale", "spotted", "snowy", "black", "ashen", "rusty", "woods", "chestnut", "striped")),
            Map.entry("cat", options("tabby", "black", "red", "siamese", "british_shorthair", "calico", "persian", "ragdoll", "white", "jellie", "all_black")),
            Map.entry("rabbit", options("brown", "white", "black", "white_splotched", "gold", "salt", "evil")),
            Map.entry("axolotl", options("lucy", "wild", "gold", "cyan", "blue")),
            Map.entry("fox", options("red", "snow")),
            Map.entry("mooshroom", options("red", "brown")),
            Map.entry("llama", options("creamy", "white", "brown", "gray")),
            Map.entry("trader_llama", options("creamy", "white", "brown", "gray")),
            Map.entry("parrot", options("red_blue", "blue", "green", "yellow_blue", "gray")),
            Map.entry("panda", options("normal", "lazy", "worried", "playful", "brown", "weak", "aggressive")),
            Map.entry("copper_golem", options("unaffected", "exposed", "weathered", "oxidized")),
            Map.entry("salmon", options("small", "medium", "large")),
            Map.entry("shulker", SHULKER_COLORS),
            Map.entry("villager", options("plains", "desert", "jungle", "savanna", "snow", "swamp", "taiga")),
            Map.entry("zombie_villager", options("plains", "desert", "jungle", "savanna", "snow", "swamp", "taiga"))
    );

    private CreativeVariantCatalog() {}

    public static List<VariantOption> variantsFor(String mobIdOrPath) {
        String path = extractPath(mobIdOrPath);
        return CATALOG.getOrDefault(path, List.of());
    }

    public static boolean supportsVariants(String mobIdOrPath) {
        return variantsFor(mobIdOrPath).size() >= 2;
    }

    public static String stepVariant(String mobIdOrPath, String currentVariant, int delta) {
        List<VariantOption> list = variantsFor(mobIdOrPath);
        if (list.isEmpty()) {
            return "";
        }
        String norm = normalizeVariantId(currentVariant);
        int idx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(norm)) {
                idx = i;
                break;
            }
        }
        int base = idx >= 0 ? idx : 0;
        int next = Math.floorMod(base + delta, list.size());
        return list.get(next).id();
    }

    public static String displayLabelFor(String mobIdOrPath, String currentVariant) {
        List<VariantOption> list = variantsFor(mobIdOrPath);
        if (list.isEmpty()) {
            return "Default";
        }
        String norm = normalizeVariantId(currentVariant);
        for (VariantOption opt : list) {
            if (opt.id().equals(norm)) {
                return opt.displayLabel();
            }
        }
        return list.get(0).displayLabel();
    }

    public static OptionalInt parseCubeSize(String variant) {
        String norm = normalizeVariantId(variant);
        return switch (norm) {
            case "small", "1" -> OptionalInt.of(1);
            case "medium", "2" -> OptionalInt.of(2);
            case "large", "4" -> OptionalInt.of(4);
            default -> OptionalInt.empty();
        };
    }

    private static String extractPath(String mobIdOrPath) {
        String trimmed = mobIdOrPath.trim().toLowerCase(Locale.ROOT);
        int colon = trimmed.indexOf(':');
        return colon >= 0 ? trimmed.substring(colon + 1) : trimmed;
    }

    private static String normalizeVariantId(String raw) {
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.startsWith("minecraft:")) {
            return trimmed.substring("minecraft:".length());
        }
        return trimmed;
    }

    private static List<VariantOption> buildShulkerColors() {
        List<VariantOption> out = new ArrayList<>();
        out.add(new VariantOption("", "Default"));
        out.addAll(DYE_COLORS);
        return List.copyOf(out);
    }

    private static List<VariantOption> options(String... ids) {
        List<VariantOption> out = new ArrayList<>(ids.length);
        for (String id : ids) {
            out.add(new VariantOption(id, formatLabel(id)));
        }
        return List.copyOf(out);
    }

    private static String formatLabel(String id) {
        if (id.isEmpty()) {
            return "Default";
        }
        String[] parts = id.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        return sb.toString();
    }
}
