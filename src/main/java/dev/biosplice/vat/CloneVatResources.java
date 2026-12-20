package dev.biosplice.vat;

import dev.biosplice.identity.RawProteinRegistry;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class CloneVatResources {
    public static final int REQUIRED_BONES = 206;
    public static final int REQUIRED_MEAT_UNITS = 100;
    public static final int STERILE_TISSUE_UNITS = 10;
    public static final int REQUIRED_BLOOD_SAMPLES = 4;
    public static final int REQUIRED_WATER_BUCKETS = 4;
    public static final int OUTPUT_VIAL_COUNT = 16;
    public static final int DEFAULT_DURATION_SECONDS = 60;
    public static final int MIN_DURATION_SECONDS = 10;
    public static final int MAX_DURATION_SECONDS = 300;
    public static final int DEFAULT_DURATION_TICKS = DEFAULT_DURATION_SECONDS * 20;

    private CloneVatResources() {}

    public static int boneUnitsForStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        if (stack.is(Items.BONE)) {
            return 1;
        }
        if (stack.is(Items.BONE_BLOCK)) {
            return 3;
        }
        if (stack.is(Items.SKELETON_SKULL)) {
            return 16;
        }
        return 0;
    }

    public static boolean isBoneItem(ItemStack stack) {
        return boneUnitsForStack(stack) > 0;
    }

    public static boolean isBloodItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(BioSpliceRegistries.BLOOD_SAMPLE);
    }

    public static boolean isRawMeatItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && RawProteinRegistry.isRawProtein(stack);
    }

    public static boolean isMeatItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(BioSpliceRegistries.STERILE_TISSUE);
    }

    public static int meatUnitsForStack(ItemStack stack) {
        return isMeatItem(stack) ? STERILE_TISSUE_UNITS : 0;
    }

    public static boolean isSalineFlask(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(BioSpliceRegistries.SALINE_FLASK);
    }

    public static boolean isWaterBucket(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(Items.WATER_BUCKET);
    }

    public static boolean isSalineInput(ItemStack stack) {
        return isSalineFlask(stack) || isWaterBucket(stack);
    }

    public static boolean isAnyVatIngredient(ItemStack stack) {
        return isBoneItem(stack) || isBloodItem(stack) || isMeatItem(stack) || isSalineInput(stack);
    }
}
