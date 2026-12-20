package dev.biosplice.block;

import dev.biosplice.type.IndexedState;

public enum BioLinkStatus implements IndexedState {
    VALID(0, "Uplink Online"),
    MISSING_ROUTER(1, "Missing Bio-Link Router"),
    MISSING_DISH(2, "Missing Uplink Dish"),
    DISH_NO_SKY(3, "Uplink Dish Sky Blocked"),
    MISSING_ANALYZER(4, "Missing DNA Analyzer"),
    MISSING_GRINDER(5, "Missing Bio-Grinder Press");

    private final int id;
    private final String displayText;

    BioLinkStatus(int id, String displayText) {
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

    public boolean isValid() {
        return this == VALID;
    }

    public static BioLinkStatus fromId(int id) {
        return switch (id) {
            case 0 -> VALID;
            case 1 -> MISSING_ROUTER;
            case 2 -> MISSING_DISH;
            case 3 -> DISH_NO_SKY;
            case 4 -> MISSING_ANALYZER;
            case 5 -> MISSING_GRINDER;
            default -> MISSING_ROUTER;
        };
    }
}
