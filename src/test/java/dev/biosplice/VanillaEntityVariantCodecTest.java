package dev.biosplice;

import dev.biosplice.compat.VanillaEntityVariantCodec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaEntityVariantCodecTest {
    @Test
    void biologicalComponentFilterIncludesVariantsAndExcludesEquipment() {
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("fox/variant")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("wolf/variant")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("wolf/sound_variant")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("sheep/color")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("salmon/size")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("tropical_fish/pattern")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("tropical_fish/base_color")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("tropical_fish/pattern_color")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("zombie_nautilus/variant")));
        assertTrue(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.fromNamespaceAndPath("somemod", "wyvern/variant")));

        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("wolf/collar")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("cat/collar")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("painting/variant")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("custom_name")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("custom_data")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("dyed_color")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("base_color")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("dye")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(Identifier.withDefaultNamespace("cushion_color")));
        assertFalse(VanillaEntityVariantCodec.isBiologicalComponent(null));
    }

    @Test
    void primaryLabelPriorityAndNormalizationWork() {
        assertTrue(VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("fox/variant"))
                < VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("sheep/color")));
        assertTrue(VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("sheep/color"))
                < VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("salmon/size")));
        assertTrue(VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("salmon/size"))
                < VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("tropical_fish/pattern")));
        assertTrue(VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("tropical_fish/pattern"))
                < VanillaEntityVariantCodec.primaryLabelPriority(Identifier.withDefaultNamespace("wolf/sound_variant")));

        assertEquals("snow", VanillaEntityVariantCodec.normalizeVariantLabel("minecraft:snow"));
        assertEquals("snow", VanillaEntityVariantCodec.normalizeVariantLabel("snow"));
        assertEquals("mod:ice", VanillaEntityVariantCodec.normalizeVariantLabel("mod:ice"));
        assertEquals("", VanillaEntityVariantCodec.normalizeVariantLabel(""));
        assertEquals("", VanillaEntityVariantCodec.normalizeVariantLabel(null));
    }
}
