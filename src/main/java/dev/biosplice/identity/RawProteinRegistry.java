package dev.biosplice.identity;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class RawProteinRegistry {
    public static final TagKey<Item> COMMON_RAW_MEAT = TagKey.create(
            Registries.ITEM, Identifier.fromNamespaceAndPath("c", "foods/raw_meat"));
    public static final TagKey<Item> COMMON_RAW_FISH = TagKey.create(
            Registries.ITEM, Identifier.fromNamespaceAndPath("c", "foods/raw_fish"));

    public static final int HIGH_YIELD_PERCENT = 12;
    public static final int AQUATIC_YIELD_PERCENT = 8;
    public static final int DECAYED_YIELD_PERCENT = 4;
    public static final int MODDED_TAG_YIELD_PERCENT = 10;

    public static final int HIGH_YIELD_COLOR = 0xFFDC2626;
    public static final int AQUATIC_YIELD_COLOR = 0xFFFB7185;
    public static final int DECAYED_YIELD_COLOR = 0xFF65A30D;
    public static final int MODDED_TAG_COLOR = 0xFFEF4444;

    public record ProteinEntry(int yieldPercent, int liquidColor) {}

    private static final Map<String, ProteinEntry> VANILLA_BY_PATH = buildVanillaMap();

    private RawProteinRegistry() {}

    private static Map<String, ProteinEntry> buildVanillaMap() {
        Map<String, ProteinEntry> map = new LinkedHashMap<>();
        map.put("beef", new ProteinEntry(HIGH_YIELD_PERCENT, HIGH_YIELD_COLOR));
        map.put("porkchop", new ProteinEntry(HIGH_YIELD_PERCENT, HIGH_YIELD_COLOR));
        map.put("mutton", new ProteinEntry(HIGH_YIELD_PERCENT, HIGH_YIELD_COLOR));
        map.put("rabbit", new ProteinEntry(HIGH_YIELD_PERCENT, HIGH_YIELD_COLOR));
        map.put("chicken", new ProteinEntry(HIGH_YIELD_PERCENT, HIGH_YIELD_COLOR));
        map.put("cod", new ProteinEntry(AQUATIC_YIELD_PERCENT, AQUATIC_YIELD_COLOR));
        map.put("salmon", new ProteinEntry(AQUATIC_YIELD_PERCENT, AQUATIC_YIELD_COLOR));
        map.put("tropical_fish", new ProteinEntry(AQUATIC_YIELD_PERCENT, AQUATIC_YIELD_COLOR));
        map.put("pufferfish", new ProteinEntry(AQUATIC_YIELD_PERCENT, AQUATIC_YIELD_COLOR));
        map.put("rotten_flesh", new ProteinEntry(DECAYED_YIELD_PERCENT, DECAYED_YIELD_COLOR));
        map.put("spider_eye", new ProteinEntry(DECAYED_YIELD_PERCENT, DECAYED_YIELD_COLOR));
        return Map.copyOf(map);
    }

    public static Map<String, ProteinEntry> vanillaEntries() {
        return VANILLA_BY_PATH;
    }

    public static int yieldForVanillaPath(String itemPath) {
        if (itemPath.isBlank()) {
            return 0;
        }
        ProteinEntry entry = VANILLA_BY_PATH.get(itemPath);
        return entry != null ? entry.yieldPercent() : 0;
    }

    public static boolean isRawProtein(ItemStack stack) {
        return yieldForStack(stack) > 0;
    }

    public static int yieldForStack(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        Item item = stack.getItem();
        if (item == Items.BEEF || item == Items.PORKCHOP || item == Items.MUTTON
                || item == Items.RABBIT || item == Items.CHICKEN) {
            return HIGH_YIELD_PERCENT;
        }
        if (item == Items.COD || item == Items.SALMON
                || item == Items.TROPICAL_FISH || item == Items.PUFFERFISH) {
            return AQUATIC_YIELD_PERCENT;
        }
        if (item == Items.ROTTEN_FLESH || item == Items.SPIDER_EYE) {
            return DECAYED_YIELD_PERCENT;
        }
        if (stack.is(COMMON_RAW_MEAT) || stack.is(COMMON_RAW_FISH)) {
            return MODDED_TAG_YIELD_PERCENT;
        }
        return 0;
    }

    public static int colorForStack(ItemStack stack) {
        if (stack.isEmpty()) {
            return HIGH_YIELD_COLOR;
        }
        Item item = stack.getItem();
        if (item == Items.BEEF || item == Items.PORKCHOP || item == Items.MUTTON
                || item == Items.RABBIT || item == Items.CHICKEN) {
            return HIGH_YIELD_COLOR;
        }
        if (item == Items.COD || item == Items.SALMON
                || item == Items.TROPICAL_FISH || item == Items.PUFFERFISH) {
            return AQUATIC_YIELD_COLOR;
        }
        if (item == Items.ROTTEN_FLESH || item == Items.SPIDER_EYE) {
            return DECAYED_YIELD_COLOR;
        }
        return MODDED_TAG_COLOR;
    }
}
