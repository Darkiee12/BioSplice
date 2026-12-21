package dev.biosplice;

import dev.biosplice.dna.DnaEligibility;
import dev.biosplice.dna.DnaVialComponent;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DnaEligibilityTest {
    @Test
    void rejectsLabAssistDroneAsMechanicalConstruct() {
        Identifier droneId = Identifier.fromNamespaceAndPath("biosplice", "lab_assist_drone");
        DnaEligibility.Verdict verdict = DnaEligibility.evaluateId(droneId);
        DnaEligibility.Verdict.Rejected rejected = assertInstanceOf(DnaEligibility.Verdict.Rejected.class, verdict);
        assertEquals(DnaEligibility.RejectionReason.MECHANICAL_CONSTRUCT, rejected.reason());
        assertFalse(DnaEligibility.isBiologicalId(droneId));
    }

    @Test
    void allowsArmorStandEasterEgg() {
        Identifier armorStandId = Identifier.withDefaultNamespace("armor_stand");
        assertInstanceOf(DnaEligibility.Verdict.Allowed.class, DnaEligibility.evaluateId(armorStandId));
        assertTrue(DnaEligibility.isBiologicalId(armorStandId));
    }

    @Test
    void rejectsNullEntityAndNullId() {
        assertInstanceOf(DnaEligibility.Verdict.Rejected.class, DnaEligibility.evaluate(null));
        assertInstanceOf(DnaEligibility.Verdict.Rejected.class, DnaEligibility.evaluateId(null));
        assertFalse(DnaEligibility.isBiologicalSubject(null));
        assertFalse(DnaEligibility.isBiologicalId(null));
    }

    @Test
    void allowsHumanAndBiologicalMobs() {
        assertTrue(DnaEligibility.isBiologicalId(DnaVialComponent.HUMAN_DNA_ID));
        assertTrue(DnaEligibility.isBiologicalId(Identifier.withDefaultNamespace("salmon")));
        assertTrue(DnaEligibility.isBiologicalId(Identifier.withDefaultNamespace("axolotl")));
        assertInstanceOf(DnaEligibility.Verdict.Allowed.class, DnaEligibility.evaluateId(Identifier.withDefaultNamespace("wolf")));
    }
}
