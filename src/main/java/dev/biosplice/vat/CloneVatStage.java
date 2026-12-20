package dev.biosplice.vat;

import dev.biosplice.type.IndexedState;

public enum CloneVatStage implements IndexedState {
    IDLE(0, "Ready"),
    SKELETON(1, "Building Skeleton"),
    FLESH_GROWTH(2, "Growing Tissue"),
    SKIN_SPREAD(3, "Forming Skin"),
    COMPLETE(4, "Suspended"),
    LYSING(5, "Lysing");

    private final int id;
    private final String displayText;

    CloneVatStage(int id, String displayText) {
        this.id = id;
        this.displayText = displayText;
    }

    @Override
    public int id() {
        return id;
    }

    @Override
    public String displayText() {
        return displayText;
    }

    public boolean isRunning() {
        return this == SKELETON || this == FLESH_GROWTH || this == SKIN_SPREAD;
    }

    public boolean isLysing() {
        return this == LYSING;
    }

    public boolean isBusy() {
        return isRunning() || isLysing();
    }

    public boolean acceptsResourceInput() {
        return switch (this) {
            case IDLE -> true;
            case SKELETON, FLESH_GROWTH, SKIN_SPREAD, COMPLETE, LYSING -> false;
        };
    }

    public boolean occupiesChamber() {
        return switch (this) {
            case IDLE -> false;
            case SKELETON, FLESH_GROWTH, SKIN_SPREAD, COMPLETE, LYSING -> true;
        };
    }

    public static CloneVatStage fromId(int id) {
        return switch (id) {
            case 1 -> SKELETON;
            case 2 -> FLESH_GROWTH;
            case 3 -> SKIN_SPREAD;
            case 4 -> COMPLETE;
            case 5 -> LYSING;
            default -> IDLE;
        };
    }
}
