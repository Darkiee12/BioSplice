package dev.biosplice.block;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlobalBioLinkValidatorTest {

    @Test
    void validWhenAllComponentsPresentAndDishHasSky() {
        GlobalBioLinkValidator.ValidationResult res = GlobalBioLinkValidator.evaluate(true, true, true, true, true);
        assertTrue(res.valid());
        assertEquals(BioLinkStatus.VALID, res.status());
        assertEquals("Uplink Online", res.statusText());
    }

    @Test
    void reportsEachMissingComponentDeterministically() {
        assertEquals(BioLinkStatus.MISSING_ROUTER,
                GlobalBioLinkValidator.evaluate(false, true, true, true, true).status());
        assertEquals(BioLinkStatus.MISSING_DISH,
                GlobalBioLinkValidator.evaluate(true, false, false, true, true).status());
        assertEquals(BioLinkStatus.DISH_NO_SKY,
                GlobalBioLinkValidator.evaluate(true, true, false, true, true).status());
        assertEquals(BioLinkStatus.MISSING_ANALYZER,
                GlobalBioLinkValidator.evaluate(true, true, true, false, true).status());
        assertEquals(BioLinkStatus.MISSING_GRINDER,
                GlobalBioLinkValidator.evaluate(true, true, true, true, false).status());
        assertFalse(GlobalBioLinkValidator.evaluate(true, true, false, true, true).valid());
    }
}
