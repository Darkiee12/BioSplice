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
        assertEquals(GlobalBioLinkValidator.STATUS_VALID, res.statusCode());
        assertEquals("Uplink Online", res.statusText());
    }

    @Test
    void reportsEachMissingComponentDeterministically() {
        assertEquals(GlobalBioLinkValidator.STATUS_MISSING_ROUTER,
                GlobalBioLinkValidator.evaluate(false, true, true, true, true).statusCode());
        assertEquals(GlobalBioLinkValidator.STATUS_MISSING_DISH,
                GlobalBioLinkValidator.evaluate(true, false, false, true, true).statusCode());
        assertEquals(GlobalBioLinkValidator.STATUS_DISH_NO_SKY,
                GlobalBioLinkValidator.evaluate(true, true, false, true, true).statusCode());
        assertEquals(GlobalBioLinkValidator.STATUS_MISSING_ANALYZER,
                GlobalBioLinkValidator.evaluate(true, true, true, false, true).statusCode());
        assertEquals(GlobalBioLinkValidator.STATUS_MISSING_GRINDER,
                GlobalBioLinkValidator.evaluate(true, true, true, true, false).statusCode());
        assertFalse(GlobalBioLinkValidator.evaluate(true, true, false, true, true).valid());
    }
}
