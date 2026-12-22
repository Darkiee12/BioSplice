package dev.biosplice.dna;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.drone.LabAssistDroneEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class DnaEligibility {
    private static final String DRONE_PATH = "lab_assist_drone";

    private DnaEligibility() {}

    public enum RejectionReason {
        MECHANICAL_CONSTRUCT("Mechanical construct has no biological DNA"),
        UNSUPPORTED_ENTITY("Entity has no extractable DNA");

        private final String feedbackMessage;

        RejectionReason(String feedbackMessage) {
            this.feedbackMessage = feedbackMessage;
        }

        public String feedbackMessage() {
            return feedbackMessage;
        }
    }

    public sealed interface Verdict permits Verdict.Allowed, Verdict.Rejected {
        record Allowed() implements Verdict {}
        record Rejected(RejectionReason reason) implements Verdict {}
    }

    private static final Verdict ALLOWED = new Verdict.Allowed();

    public static Verdict evaluate(LivingEntity entity) {
        if (entity == null) {
            return new Verdict.Rejected(RejectionReason.UNSUPPORTED_ENTITY);
        }
        if (entity instanceof LabAssistDroneEntity) {
            return new Verdict.Rejected(RejectionReason.MECHANICAL_CONSTRUCT);
        }
        return evaluateId(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }

    public static Verdict evaluateId(Identifier mobId) {
        if (mobId.getPath().isEmpty()) {
            return new Verdict.Rejected(RejectionReason.UNSUPPORTED_ENTITY);
        }
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return ALLOWED;
        }
        if (BioSpliceMod.MOD_ID.equals(mobId.getNamespace()) && DRONE_PATH.equals(mobId.getPath())) {
            return new Verdict.Rejected(RejectionReason.MECHANICAL_CONSTRUCT);
        }
        return ALLOWED;
    }

    public static boolean isBiologicalSubject(LivingEntity entity) {
        return evaluate(entity) instanceof Verdict.Allowed;
    }

    public static boolean isBiologicalId(Identifier mobId) {
        return evaluateId(mobId) instanceof Verdict.Allowed;
    }
}
