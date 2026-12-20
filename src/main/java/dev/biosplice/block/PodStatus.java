package dev.biosplice.block;

import dev.biosplice.type.IndexedState;

public enum PodStatus implements IndexedState {
    STANDBY(0, "Standby"),
    READY(1, "Ready"),
    NEED_SPLICED_VIAL(2, "Insert Spliced Vial"),
    NEED_AIR_CHAMBER(3, "Need Air Chamber"),
    CHAMBER_TOO_LARGE(4, "Chamber Too Large"),
    WALL_GAP_DETECTED(5, "Wall Gap Detected"),
    NEED_AIRLOCK_DOOR(6, "Need Airlock Door"),
    NO_WATER_PUMP(7, "No Water Pump"),
    ENGAGING_RESTRAINTS(8, "Engaging Restraints"),
    INJECTING(9, "Injecting"),
    TRANSFORMING(10, "Transforming"),
    NEURAL_REMAP(11, "Neural Remap"),
    STABILIZING(12, "Stabilizing"),
    NO_SUBJECT_INSIDE(13, "No Subject Inside"),
    DNA_MISMATCH(14, "DNA Mismatch"),
    NEED_RESTRAINT_ARMS(15, "Need 4 Restraint Arms"),
    NEED_HELMET_RIG(16, "Need Helmet Rig"),
    REMOVE_ARMOR(17, "Remove Armor"),
    REMOVE_SADDLE(18, "Remove Saddle"),
    REMOVE_WOLF_ARMOR(19, "Remove Wolf Armor"),
    REMOVE_HORSE_ARMOR(20, "Remove Horse Armor"),
    EMPTY_SADDLEBAG(21, "Empty Saddlebag"),
    DISMOUNT_UNLEASH(22, "Dismount / Unleash"),
    MULTIPLE_SUBJECTS(23, "Multiple Subjects Inside"),
    CHAMBER_TOO_SMALL(24, "Chamber Too Small");

    private final int id;
    private final String displayText;

    PodStatus(int id, String displayText) {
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

    public boolean isIdleOrReady() {
        return this == STANDBY || this == READY;
    }

    public boolean isActiveOperation() {
        return id >= ENGAGING_RESTRAINTS.id && id <= STABILIZING.id;
    }

    public int hudColor() {
        if (this == READY) {
            return 0xFF4ADE80;
        }
        if (isActiveOperation()) {
            return 0xFF38BDF8;
        }
        if (this == STANDBY) {
            return 0xFF94A3B8;
        }
        return 0xFFF87171;
    }

    public static PodStatus fromId(int id) {
        return switch (id) {
            case 0 -> STANDBY;
            case 1 -> READY;
            case 2 -> NEED_SPLICED_VIAL;
            case 3 -> NEED_AIR_CHAMBER;
            case 4 -> CHAMBER_TOO_LARGE;
            case 5 -> WALL_GAP_DETECTED;
            case 6 -> NEED_AIRLOCK_DOOR;
            case 7 -> NO_WATER_PUMP;
            case 8 -> ENGAGING_RESTRAINTS;
            case 9 -> INJECTING;
            case 10 -> TRANSFORMING;
            case 11 -> NEURAL_REMAP;
            case 12 -> STABILIZING;
            case 13 -> NO_SUBJECT_INSIDE;
            case 14 -> DNA_MISMATCH;
            case 15 -> NEED_RESTRAINT_ARMS;
            case 16 -> NEED_HELMET_RIG;
            case 17 -> REMOVE_ARMOR;
            case 18 -> REMOVE_SADDLE;
            case 19 -> REMOVE_WOLF_ARMOR;
            case 20 -> REMOVE_HORSE_ARMOR;
            case 21 -> EMPTY_SADDLEBAG;
            case 22 -> DISMOUNT_UNLEASH;
            case 23 -> MULTIPLE_SUBJECTS;
            case 24 -> CHAMBER_TOO_SMALL;
            default -> STANDBY;
        };
    }
}
