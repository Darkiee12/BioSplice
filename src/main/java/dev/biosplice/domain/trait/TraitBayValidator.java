package dev.biosplice.domain.trait;

public final class TraitBayValidator {
    public static final int MIN_INTERIOR_AIR = 4;
    public static final int MAX_INTERIOR_AIR = 2048;
    public static final int REQUIRED_RESTRAINT_ARMS = 4;
    public static final int MAX_PIPE_HOPS = 16;

    private TraitBayValidator() {}

    public record ChamberSummary(
            int interiorAirCount,
            int airlockCount,
            int restraintArmCount,
            int helmetRigCount,
            boolean hasFluidPortToPump,
            boolean sealedWall
    ) {}

    public sealed interface Verdict permits Verdict.Valid, Verdict.Invalid {
        enum Valid implements Verdict { INSTANCE }
        record Invalid(String reason) implements Verdict {}
    }

    public static Verdict validate(ChamberSummary summary) {
        if (summary.interiorAirCount() < MIN_INTERIOR_AIR) {
            return new Verdict.Invalid("Need enclosed air chamber");
        }
        if (summary.interiorAirCount() > MAX_INTERIOR_AIR) {
            return new Verdict.Invalid("Chamber too large");
        }
        if (!summary.sealedWall()) {
            return new Verdict.Invalid("Wall gap detected");
        }
        if (summary.airlockCount() < 1) {
            return new Verdict.Invalid("Need Sealed Airlock Door");
        }
        if (summary.restraintArmCount() < REQUIRED_RESTRAINT_ARMS) {
            return new Verdict.Invalid("Need 4 Articulated Arms");
        }
        if (summary.helmetRigCount() < 1) {
            return new Verdict.Invalid("Need Overhead Stasis Rig");
        }
        if (!summary.hasFluidPortToPump()) {
            return new Verdict.Invalid("Connect Modular Intake Port -> Fluid Conduit -> Intake Pump");
        }
        return Verdict.Valid.INSTANCE;
    }
}
