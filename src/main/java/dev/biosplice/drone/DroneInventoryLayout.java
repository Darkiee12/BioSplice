package dev.biosplice.drone;

import dev.biosplice.block.DroneSupplyBayBlockEntity;
import dev.biosplice.item.SplicedVialItem;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class DroneInventoryLayout {
    public static final int TOTAL_SLOTS =
            SlotSection.VIAL.slotCount() + SlotSection.POTION.slotCount() + SlotSection.CARGO_HOLD.slotCount();

    private DroneInventoryLayout() {
    }

    public enum SlotAccess {
        READ_WRITE(true),
        TAKE_ONLY(false);

        private final boolean playerInsertable;

        SlotAccess(boolean playerInsertable) {
            this.playerInsertable = playerInsertable;
        }

        public boolean allowsPlayerInsertion() {
            return playerInsertable;
        }
    }

    public enum SlotSection {
        VIAL(0, 1, 1, SlotAccess.READ_WRITE),
        POTION(1, 8, 1, SlotAccess.READ_WRITE),
        CARGO_HOLD(9, 9, 64, SlotAccess.TAKE_ONLY);

        private final int startIndex;
        private final int slotCount;
        private final int maxStackSize;
        private final SlotAccess access;

        SlotSection(int startIndex, int slotCount, int maxStackSize, SlotAccess access) {
            this.startIndex = startIndex;
            this.slotCount = slotCount;
            this.maxStackSize = maxStackSize;
            this.access = access;
        }

        public int startIndex() {
            return startIndex;
        }

        public int slotCount() {
            return slotCount;
        }

        public int endExclusive() {
            return startIndex + slotCount;
        }

        public int maxStackSize() {
            return maxStackSize;
        }

        public SlotAccess access() {
            return access;
        }

        public boolean contains(int slotIndex) {
            return slotIndex >= startIndex && slotIndex < endExclusive();
        }
    }

    public static SlotSection sectionFor(int slotIndex) {
        if (SlotSection.VIAL.contains(slotIndex)) {
            return SlotSection.VIAL;
        }
        if (SlotSection.POTION.contains(slotIndex)) {
            return SlotSection.POTION;
        }
        if (SlotSection.CARGO_HOLD.contains(slotIndex)) {
            return SlotSection.CARGO_HOLD;
        }
        throw new IndexOutOfBoundsException("Invalid drone slot index: " + slotIndex);
    }

    public static boolean isValidMissionVial(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.getItem() instanceof SplicedVialItem
                && stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT) != null;
    }

    public static boolean mayPlayerPlace(int slotIndex, ItemStack stack) {
        SlotSection section = sectionFor(slotIndex);
        if (!section.access().allowsPlayerInsertion()) {
            return false;
        }
        return switch (section) {
            case VIAL -> isValidMissionVial(stack);
            case POTION -> DroneSupplyBayBlockEntity.isSlownessPotion(stack);
            case CARGO_HOLD -> false;
        };
    }
}
