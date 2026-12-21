package dev.biosplice;

import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.RigAnatomy;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.type.UnitInterval;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrbitingTorsoMorphTest {
    private static MorphProportionMath.TargetProportions blazeProportions() {
        var head = new MorphProportionMath.PartBounds(-0.25f, -0.25f, -0.25f, 0.25f, 0.25f, 0.25f);
        var rods = new MorphProportionMath.PartBounds(-0.625f, -0.125f, -0.625f, 0.625f, 1.375f, 0.625f);
        var whole = head.union(rods);
        return MorphProportionMath.computeProportions(
                whole, head, rods,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, 0,
                head, MorphProportionMath.PartBounds.EMPTY
        );
    }

    private static BodySwapPlan blazePlanAt(float torsoProgress) {
        return BodySwapPlan.evaluate(
                blazeProportions(),
                RigAnatomy.LIMBLESS,
                new StageProgresses(
                        UnitInterval.ONE,
                        UnitInterval.ONE,
                        new UnitInterval(torsoProgress),
                        UnitInterval.ZERO,
                        UnitInterval.ZERO
                ),
                false
        );
    }

    @Test
    void detectsOrbitingOnlyTorsoWithoutBloatingPlayerTorso() {
        var blaze = blazeProportions();
        assertTrue(blaze.isOrbitingOnlyTorso());
        assertFalse(blaze.hasCoreTorso());
        assertEquals(1.0f, blaze.torsoX(), 1e-6f);
        assertEquals(1.0f, blaze.torsoY(), 1e-6f);
        assertEquals(1.0f, blaze.torsoZ(), 1e-6f);
        assertTrue(blaze.headX() > 0.9f);
        assertEquals(blaze.headY(), blaze.headX(), 1e-4f);
        assertFalse(blaze.horizontalTorso());

        var head = new MorphProportionMath.PartBounds(-0.25f, -0.25f, -0.25f, 0.25f, 0.25f, 0.25f);
        var windBody = new MorphProportionMath.PartBounds(-0.25f, 0.25f, -0.25f, 0.25f, 1.0f, 0.25f);
        var allTorso = new MorphProportionMath.PartBounds(-0.625f, 0.0f, -0.625f, 0.625f, 1.25f, 0.625f);
        var breeze = MorphProportionMath.computeProportions(
                head.union(allTorso), head, allTorso,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, 0,
                head.union(windBody), windBody
        );
        assertFalse(breeze.isOrbitingOnlyTorso());
        assertTrue(breeze.hasCoreTorso());
    }

    @Test
    void classifiesOrbitingRodPathsOnly() {
        assertTrue(MorphProportionMath.isOrbitingRodPath("part0"));
        assertTrue(MorphProportionMath.isOrbitingRodPath("part11"));
        assertTrue(MorphProportionMath.isOrbitingRodPath("body/rods/rod_1"));
        assertFalse(MorphProportionMath.isOrbitingRodPath("head"));
        assertFalse(MorphProportionMath.isOrbitingRodPath("body/wind_body"));
        assertFalse(MorphProportionMath.isOrbitingRodPath(""));
    }

    @Test
    void dissolvesTorsoThenEmergesRodsAndRetractsCuffAcrossTimeline() {
        var at15 = blazePlanAt(0.15f);
        assertInstanceOf(BodySwapPlan.RegionState.PlayerIntact.class, at15.torso());
        assertFalse(at15.hidePlayerTorso());
        assertTrue(MorphProportionMath.orbitingTorsoSkinSpreadProgress(0.15f) > 0.3f);
        assertTrue(MorphProportionMath.orbitingTorsoSkinSpreadProgress(0.24f) > 0.5f);

        var at35 = blazePlanAt(0.35f);
        var dissolve35 = assertInstanceOf(BodySwapPlan.RegionState.DissolvingToOrbit.class, at35.torso());
        assertTrue(at35.hidePlayerTorso());
        assertTrue(dissolve35.visibleFraction().value() > 0.0f && dissolve35.visibleFraction().value() < 1.0f);
        assertEquals(0.0f, dissolve35.orbitProgress().value(), 1e-6f);
        assertEquals(0.0f, dissolve35.cuffRetract().value(), 1e-6f);

        var at55 = blazePlanAt(0.55f);
        var dissolve55 = assertInstanceOf(BodySwapPlan.RegionState.DissolvingToOrbit.class, at55.torso());
        assertTrue(dissolve55.visibleFraction().value() < dissolve35.visibleFraction().value());
        assertTrue(dissolve55.orbitProgress().value() > 0.0f);
        assertTrue(dissolve55.cuffRetract().value() > 0.0f);

        var at68 = blazePlanAt(0.68f);
        var dissolve68 = assertInstanceOf(BodySwapPlan.RegionState.DissolvingToOrbit.class, at68.torso());
        assertEquals(0.0f, dissolve68.visibleFraction().value(), 1e-6f);
        assertTrue(dissolve68.orbitProgress().value() > 0.4f);
        assertTrue(dissolve68.cuffRetract().value() > 0.7f);

        var at98 = blazePlanAt(0.98f);
        assertInstanceOf(BodySwapPlan.RegionState.Replaced.class, at98.torso());
        assertTrue(at98.hidePlayerTorso());
        assertEquals(1.0f, at98.torso().targetSwapFactor(), 1e-6f);
    }

    @Test
    void staggersOrbitingRodsTopToBottomAndExpandsRadially() {
        float top = MorphProportionMath.orbitingRodGrowth(0.60f, 0.0f);
        float mid = MorphProportionMath.orbitingRodGrowth(0.60f, 0.5f);
        float bot = MorphProportionMath.orbitingRodGrowth(0.60f, 1.0f);
        assertTrue(top > mid);
        assertTrue(mid > bot);

        assertEquals(0.24f, MorphProportionMath.orbitingRodRadialScale(0.0f), 1e-6f);
        assertTrue(MorphProportionMath.orbitingRodRadialScale(0.5f) > 0.24f);
        assertTrue(MorphProportionMath.orbitingRodRadialScale(0.5f) < 1.0f);
        assertEquals(1.0f, MorphProportionMath.orbitingRodRadialScale(1.0f), 1e-6f);
    }

    @Test
    void coreRigRetractsWhenOrbitingTorsoDissolvesAndStaysStowedOnceReplaced() {
        var clamped = RestraintRigKinematics.evaluateLimblessCoreRig(
                true, 1.0f, MorphPhase.INJECTING, 0.0f, BodySwapPlan.RegionState.PLAYER_INTACT, true
        );
        assertInstanceOf(RestraintRigKinematics.RigPhase.Injecting.class, clamped.phase());

        var retractingState = new BodySwapPlan.RegionState.DissolvingToOrbit(
                new UnitInterval(0.2f), new UnitInterval(0.4f), new UnitInterval(0.5f)
        );
        var retracting = RestraintRigKinematics.evaluateLimblessCoreRig(
                true, 1.0f, MorphPhase.INJECTING, 0.0f, retractingState, true
        );
        assertTrue(retracting.retracting());

        var stowedState = new BodySwapPlan.RegionState.DissolvingToOrbit(
                UnitInterval.ZERO, new UnitInterval(0.6f), UnitInterval.ONE
        );
        assertEquals(
                RestraintRigKinematics.ArmRigState.IDLE,
                RestraintRigKinematics.evaluateLimblessCoreRig(true, 1.0f, MorphPhase.INJECTING, 0.0f, stowedState, true)
        );
        assertEquals(
                RestraintRigKinematics.ArmRigState.IDLE,
                RestraintRigKinematics.evaluateLimblessCoreRig(true, 1.0f, MorphPhase.INJECTING, 0.0f, BodySwapPlan.RegionState.REPLACED, true)
        );

        var normalLimbless = RestraintRigKinematics.evaluateLimblessCoreRig(
                true, 1.0f, MorphPhase.INJECTING, 0.0f, BodySwapPlan.RegionState.REPLACED, false
        );
        assertInstanceOf(RestraintRigKinematics.RigPhase.Injecting.class, normalLimbless.phase());
    }
}
