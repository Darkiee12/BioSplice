package dev.biosplice;

import dev.biosplice.morph.CreeperMorphLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class CreeperMorphLogicTest {
    @Test
    void ignitionRequiresUnignitedCreeperAndCreeperIgniter() {
        assertEquals(
                CreeperMorphLogic.IgnitionDecision.Ignite.INSTANCE,
                CreeperMorphLogic.evaluateIgnition(true, false, true)
        );
        assertEquals(
                CreeperMorphLogic.IgnitionDecision.Ignored.INSTANCE,
                CreeperMorphLogic.evaluateIgnition(false, false, true)
        );
        assertEquals(
                CreeperMorphLogic.IgnitionDecision.Ignored.INSTANCE,
                CreeperMorphLogic.evaluateIgnition(true, true, true)
        );
        assertEquals(
                CreeperMorphLogic.IgnitionDecision.Ignored.INSTANCE,
                CreeperMorphLogic.evaluateIgnition(true, false, false)
        );
    }

    @Test
    void fuseSwellsForTwentyNineTicksThenDetonatesAtThirty() {
        int ticks = 0;
        for (int i = 1; i < CreeperMorphLogic.FUSE_TICKS; i++) {
            CreeperMorphLogic.FuseStep step = CreeperMorphLogic.advanceFuse(ticks, false);
            CreeperMorphLogic.FuseStep.Swelling swelling = assertInstanceOf(CreeperMorphLogic.FuseStep.Swelling.class, step);
            assertEquals(i, swelling.nextTicks());
            ticks = swelling.nextTicks();
        }
        CreeperMorphLogic.FuseStep normalBoom = CreeperMorphLogic.advanceFuse(ticks, false);
        assertEquals(
                new CreeperMorphLogic.FuseStep.Detonate(CreeperMorphLogic.NORMAL_BLAST_RADIUS, false),
                normalBoom
        );
        CreeperMorphLogic.FuseStep chargedBoom = CreeperMorphLogic.advanceFuse(ticks, true);
        assertEquals(
                new CreeperMorphLogic.FuseStep.Detonate(CreeperMorphLogic.CHARGED_BLAST_RADIUS, true),
                chargedBoom
        );
    }

    @Test
    void chargedBlastDropsAtMostOneVanillaMobHeadAcrossMultipleZombies() {
        boolean alreadyDropped = false;
        int headsDropped = 0;
        for (int i = 0; i < 5; i++) {
            CreeperMorphLogic.SkullDrop drop = CreeperMorphLogic.resolveSkullDrop("zombie", true, alreadyDropped);
            if (drop instanceof CreeperMorphLogic.SkullDrop.Head(CreeperMorphLogic.HeadKind kind)) {
                assertEquals(CreeperMorphLogic.HeadKind.ZOMBIE, kind);
                alreadyDropped = true;
                headsDropped++;
            }
        }
        assertEquals(1, headsDropped);
    }

    @Test
    void chargedBlastMatchesVanillaHeadSpeciesAndExcludesVariantsAndNormalBlasts() {
        assertEquals(
                new CreeperMorphLogic.SkullDrop.Head(CreeperMorphLogic.HeadKind.SKELETON),
                CreeperMorphLogic.resolveSkullDrop("skeleton", true, false)
        );
        assertEquals(
                new CreeperMorphLogic.SkullDrop.Head(CreeperMorphLogic.HeadKind.WITHER_SKELETON),
                CreeperMorphLogic.resolveSkullDrop("wither_skeleton", true, false)
        );
        assertEquals(
                new CreeperMorphLogic.SkullDrop.Head(CreeperMorphLogic.HeadKind.CREEPER),
                CreeperMorphLogic.resolveSkullDrop("creeper", true, false)
        );
        assertEquals(
                new CreeperMorphLogic.SkullDrop.Head(CreeperMorphLogic.HeadKind.PIGLIN),
                CreeperMorphLogic.resolveSkullDrop("piglin", true, false)
        );
        assertEquals(
                CreeperMorphLogic.SkullDrop.None.INSTANCE,
                CreeperMorphLogic.resolveSkullDrop("zombie", false, false)
        );
        assertEquals(
                CreeperMorphLogic.SkullDrop.None.INSTANCE,
                CreeperMorphLogic.resolveSkullDrop("husk", true, false)
        );
        assertEquals(
                CreeperMorphLogic.SkullDrop.None.INSTANCE,
                CreeperMorphLogic.resolveSkullDrop("drowned", true, false)
        );
        assertEquals(
                CreeperMorphLogic.SkullDrop.None.INSTANCE,
                CreeperMorphLogic.resolveSkullDrop("zombie_villager", true, false)
        );
    }
}
