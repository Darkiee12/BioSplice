package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.TraitIcon;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class TraitIconRenderer {
    private TraitIconRenderer() {}

    public static void render(GuiGraphicsExtractor g, TraitIcon icon, int x, int y, int size) {
        switch (icon) {
            case TraitIcon.ItemStackIcon itemIcon -> {
                var item = BuiltInRegistries.ITEM.getOptional(itemIcon.itemId()).orElse(Items.NETHER_STAR);
                g.pose().pushMatrix();
                g.pose().translate(x, y);
                float scale = size / 16.0f;
                g.pose().scale(scale, scale);
                g.item(new ItemStack(item), 0, 0);
                g.pose().popMatrix();
            }
            case TraitIcon.GlyphShape glyph -> renderGlyph(g, glyph.shape(), glyph.colorArgb(), x, y, size);
            case TraitIcon.Sprite sprite -> {
                g.fill(x + 1, y + 1, x + size - 1, y + size - 1, sprite.colorTint());
                g.outline(x, y, size, size, 0xCCFFFFFF);
            }
            case TraitIcon.MobHeadIcon _ -> renderGlyph(g, TraitIcon.Shape.HEX, 0xFF38BDF8, x, y, size);
        }
    }

    private static void renderGlyph(GuiGraphicsExtractor g, TraitIcon.Shape shape, int argb, int x, int y, int size) {
        int pad = Math.max(1, size / 6);
        int cx = x + size / 2;
        int cy = y + size / 2;
        switch (shape) {
            case EYE -> {
                g.fill(x + 1, cy - 3, x + size - 1, cy + 3, 0xFF0F172A);
                g.outline(x + 1, cy - 3, size - 2, 6, argb);
                g.fill(cx - 2, cy - 2, cx + 2, cy + 2, argb);
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFF0A0F18);
            }
            case SPINE -> {
                for (int i = 0; i < 4; i++) {
                    int vy = y + 1 + i * Math.max(2, (size - 2) / 4);
                    g.fill(cx - 3, vy, cx + 3, vy + 2, argb);
                }
                g.fill(cx - 1, y + 1, cx + 1, y + size - 1, 0xFFE2E8F0);
            }
            case SCALE -> {
                g.fill(x + pad, cy, cx - 1, y + size - pad, argb);
                g.fill(cx + 1, y + pad, x + size - pad, y + size - pad, argb);
            }
            case DIAMOND -> {
                g.fill(cx - 3, cy - 1, cx + 3, cy + 1, argb);
                g.fill(cx - 1, cy - 3, cx + 1, cy + 3, argb);
                g.fill(cx - 2, cy - 2, cx + 2, cy + 2, argb);
            }
            case TRIANGLE -> {
                g.fill(cx - 1, y + pad, cx + 1, y + pad + 2, argb);
                g.fill(cx - 2, cy - 1, cx + 2, cy + 1, argb);
                g.fill(x + pad, cy + 1, x + size - pad, y + size - pad, argb);
            }
            case HEX, CIRCLE -> {
                g.fill(x + pad, y + pad, x + size - pad, y + size - pad, argb);
                g.outline(x + pad, y + pad, size - pad * 2, size - pad * 2, 0x88FFFFFF);
            }
        }
    }
}
