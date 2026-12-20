package dev.biosplice.block;

import dev.biosplice.type.IndexedState;

public enum ConveyorStage implements IndexedState {
    IDLE(0, "IDLE"),
    CONVEYING(1, "CONVEYING"),
    BEAM(2, "BEAM LOCK"),
    DISSOLVING(3, "DISSOLVING");

    private final int id;
    private final String displayText;

    ConveyorStage(int id, String displayText) {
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

    public boolean isActive() {
        return this != IDLE;
    }

    public boolean isInBooth() {
        return this == BEAM || this == DISSOLVING;
    }

    public static ConveyorStage fromId(int id) {
        return switch (id) {
            case 0 -> IDLE;
            case 1 -> CONVEYING;
            case 2 -> BEAM;
            case 3 -> DISSOLVING;
            default -> IDLE;
        };
    }
}
