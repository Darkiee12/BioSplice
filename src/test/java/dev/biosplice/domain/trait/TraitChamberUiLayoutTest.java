package dev.biosplice.domain.trait;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitChamberUiLayoutTest {
    @Test
    void primaryRegionsFitScreenAndNeverOverlap() {
        List<TraitChamberUiLayout.Rect> regions = TraitChamberUiLayout.primaryNonOverlappingRegions();
        for (int i = 0; i < regions.size(); i++) {
            TraitChamberUiLayout.Rect a = regions.get(i);
            assertTrue(TraitChamberUiLayout.SCREEN_BOUNDS.containsRect(a));
            for (int j = i + 1; j < regions.size(); j++) {
                TraitChamberUiLayout.Rect b = regions.get(j);
                assertFalse(TraitChamberUiLayout.intersects(a, b));
            }
        }
    }

    @Test
    void slotAndActionButtonsSitCleanlyInsideParentPanels() {
        assertTrue(TraitChamberUiLayout.LEFT_MOB_REAGENT_BOX.containsRect(TraitChamberUiLayout.SLOT0_FRAME));
        assertTrue(TraitChamberUiLayout.LEFT_MOB_REAGENT_BOX.containsRect(TraitChamberUiLayout.MOB_PREVIEW_BOX));
        assertFalse(TraitChamberUiLayout.intersects(TraitChamberUiLayout.SLOT0_FRAME, TraitChamberUiLayout.MOB_PREVIEW_BOX));
        assertTrue(TraitChamberUiLayout.EXISTING_TRAITS_PANEL.containsRect(TraitChamberUiLayout.REMOVE_BUTTON));
        assertTrue(TraitChamberUiLayout.MOB_TRAITS_PANEL.containsRect(TraitChamberUiLayout.TRAIN_BUTTON));
        assertFalse(TraitChamberUiLayout.intersects(TraitChamberUiLayout.SLOT0_FRAME, TraitChamberUiLayout.PLAYER_INVENTORY_BOX));
        assertFalse(TraitChamberUiLayout.intersects(TraitChamberUiLayout.EJECT_BUTTON, TraitChamberUiLayout.PLAYER_INVENTORY_BOX));
    }
}
