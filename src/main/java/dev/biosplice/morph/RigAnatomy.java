package dev.biosplice.morph;

import org.jspecify.annotations.NullMarked;

@NullMarked
public sealed interface RigAnatomy permits
        RigAnatomy.Biped,
        RigAnatomy.Quadruped,
        RigAnatomy.ArmlessBiped,
        RigAnatomy.Legless,
        RigAnatomy.Limbless {

    Biped STANDARD_BIPED = new Biped(false);
    Biped WINGED_BIPED = new Biped(true);
    Quadruped QUADRUPED = new Quadruped();
    ArmlessBiped ARMLESS_BIPED = new ArmlessBiped();
    Legless LEGLESS = new Legless();
    Limbless LIMBLESS = new Limbless();

    record Biped(boolean winged) implements RigAnatomy {}
    record Quadruped() implements RigAnatomy {}
    record ArmlessBiped() implements RigAnatomy {}
    record Legless() implements RigAnatomy {}
    record Limbless() implements RigAnatomy {}

    default boolean isQuadruped() {
        return this instanceof Quadruped;
    }

    default boolean isWinged() {
        return this instanceof Biped b && b.winged();
    }

    default boolean hasArms() {
        return switch (this) {
            case Biped b -> true;
            case Quadruped q -> true;
            case Legless l -> true;
            case ArmlessBiped a -> false;
            case Limbless li -> false;
        };
    }

    default boolean hasLegs() {
        return switch (this) {
            case Biped b -> true;
            case Quadruped q -> true;
            case ArmlessBiped a -> true;
            case Legless l -> false;
            case Limbless li -> false;
        };
    }

    default boolean isArmless() {
        return !hasArms();
    }

    default boolean isLegless() {
        return !hasLegs();
    }

    default boolean isLimbless() {
        return this instanceof Limbless;
    }

    static RigAnatomy classify(
            MorphProportionMath.TargetProportions props,
            boolean quadrupedHint,
            boolean wingedHint,
            boolean forceLimbless
    ) {
        if (forceLimbless) {
            return LIMBLESS;
        }
        if (!props.valid()) {
            if (quadrupedHint) {
                return QUADRUPED;
            }
            return wingedHint ? WINGED_BIPED : STANDARD_BIPED;
        }
        boolean hasArms = props.hasArmOrWingParts();
        boolean hasLegs = props.hasLegParts();
        boolean quad = quadrupedHint || props.quadrupedModel();
        if (quad && hasLegs) {
            return QUADRUPED;
        }
        if (hasArms && hasLegs) {
            return wingedHint ? WINGED_BIPED : STANDARD_BIPED;
        }
        if (!hasArms && hasLegs) {
            return ARMLESS_BIPED;
        }
        if (hasArms) {
            return LEGLESS;
        }
        return LIMBLESS;
    }
}
