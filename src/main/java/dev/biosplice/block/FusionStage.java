package dev.biosplice.block;

import dev.biosplice.type.IndexedState;

public enum FusionStage implements IndexedState {
    IDLE(0, "IDLE"),
    DUAL_LOCK(1, "DUAL LOCK"),
    DONOR_DISSOLUTION(2, "DONOR DISSOLUTION"),
    CONDUIT_TRANSFER(3, "CONDUIT TRANSFER"),
    LIVE_GRAFTING(4, "LIVE GRAFTING");

    private final int id;
    private final String displayText;

    FusionStage(int id, String displayText) {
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

    public boolean isInjecting() {
        return id >= DONOR_DISSOLUTION.id;
    }

    public boolean isTransferringOrGrafting() {
        return id >= CONDUIT_TRANSFER.id;
    }

    public static FusionStage fromId(int id) {
        return switch (id) {
            case 0 -> IDLE;
            case 1 -> DUAL_LOCK;
            case 2 -> DONOR_DISSOLUTION;
            case 3 -> CONDUIT_TRANSFER;
            case 4 -> LIVE_GRAFTING;
            default -> IDLE;
        };
    }
}
