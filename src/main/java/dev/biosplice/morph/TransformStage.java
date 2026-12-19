package dev.biosplice.morph;

public enum TransformStage {
    IDLE("Idle"),
    LOCKING("Engaging Restraints"),
    SCALE("Resizing Subject"),
    LIMBS("Infusing Limbs"),
    TORSO("Infusing Torso"),
    HEAD("Remapping Head"),
    FINALIZE("Stabilizing");

    private final String displayLabel;

    TransformStage(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    public String displayLabel() {
        return displayLabel;
    }

    public static TransformStage parseOrIdle(String name) {
        if (name == null || name.isEmpty()) {
            return IDLE;
        }
        try {
            return TransformStage.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return IDLE;
        }
    }
}
