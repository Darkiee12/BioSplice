package dev.biosplice;

import dev.biosplice.compat.cobblemon.PokeBallCaptureState;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PokeBallCaptureStateTest {
    @Test
    void evaluateHitAndCatchRatesRespectBallTierAndGuards() {
        assertEquals(
                PokeBallCaptureState.CaptureEligibility.Allowed.INSTANCE,
                PokeBallCaptureState.evaluateHit(true, false, false, true, false)
        );
        assertEquals(
                new PokeBallCaptureState.CaptureEligibility.Denied(PokeBallCaptureState.DeniedReason.NOT_POKEMON_MORPH),
                PokeBallCaptureState.evaluateHit(false, false, false, true, false)
        );
        assertEquals(
                new PokeBallCaptureState.CaptureEligibility.Denied(PokeBallCaptureState.DeniedReason.SELF_THROW),
                PokeBallCaptureState.evaluateHit(true, false, true, true, false)
        );
        assertEquals(
                new PokeBallCaptureState.CaptureEligibility.Denied(PokeBallCaptureState.DeniedReason.COOLDOWN),
                PokeBallCaptureState.evaluateHit(true, false, false, true, true)
        );
        assertEquals(1.0, PokeBallCaptureState.computeCatchChance("cobblemon:master_ball", 1.0f), 1e-6);
        assertTrue(PokeBallCaptureState.computeCatchChance("ultra_ball", 1.0f) > PokeBallCaptureState.computeCatchChance("poke_ball", 1.0f));
        assertTrue(PokeBallCaptureState.computeCatchChance("poke_ball", 0.15f) > PokeBallCaptureState.computeCatchChance("poke_ball", 1.0f));
        assertEquals("Ultra Ball", PokeBallCaptureState.formatBallName("cobblemon:ultra_ball"));
    }

    @Test
    void shakingClicksIntoCapturedAndSupportsBreakFreeOrTrainerRelease() {
        UUID thrower = UUID.randomUUID();
        UUID ball = UUID.randomUUID();
        Vec3 pos = new Vec3(4.0, 64.0, 8.0);
        PokeBallCaptureState.CapturePhase.Shaking shaking = new PokeBallCaptureState.CapturePhase.Shaking(
                thrower, ball, "cobblemon:master_ball", ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")), pos,
                PokeBallCaptureState.TICKS_PER_SHAKE - 1, 0, PokeBallCaptureState.SHAKES_TO_CAPTURE, 1.0
        );

        PokeBallCaptureState.CaptureTickOutcome firstShake = PokeBallCaptureState.stepShaking(shaking, true, true, true, 0.99);
        PokeBallCaptureState.CaptureTickOutcome.ContinueShaking cont1 =
                assertInstanceOf(PokeBallCaptureState.CaptureTickOutcome.ContinueShaking.class, firstShake);
        assertTrue(cont1.shakeJustTriggered());
        assertEquals(1, cont1.next().shakesCompleted());

        PokeBallCaptureState.CapturePhase.Shaking finalShake = new PokeBallCaptureState.CapturePhase.Shaking(
                thrower, ball, "cobblemon:master_ball", ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")), pos,
                PokeBallCaptureState.TICKS_PER_SHAKE * 3 - 1, 2, PokeBallCaptureState.SHAKES_TO_CAPTURE, 1.0
        );
        PokeBallCaptureState.CaptureTickOutcome click = PokeBallCaptureState.stepShaking(finalShake, true, true, true, 0.5);
        PokeBallCaptureState.CaptureTickOutcome.ClickCaptured captured =
                assertInstanceOf(PokeBallCaptureState.CaptureTickOutcome.ClickCaptured.class, click);

        PokeBallCaptureState.CaptureTickOutcome trainerOut = PokeBallCaptureState.stepCaptured(
                captured.captured(), true, true, true, false, true
        );
        PokeBallCaptureState.CaptureTickOutcome.Release trainerRel =
                assertInstanceOf(PokeBallCaptureState.CaptureTickOutcome.Release.class, trainerOut);
        assertEquals(PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED, trainerRel.reason());

        PokeBallCaptureState.CapturePhase.Captured almostFree = new PokeBallCaptureState.CapturePhase.Captured(
                thrower, ball, "cobblemon:ultra_ball", ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")), pos, 50, PokeBallCaptureState.BREAKOUT_SNEAK_TICKS - 1
        );
        PokeBallCaptureState.CaptureTickOutcome selfOut = PokeBallCaptureState.stepCaptured(
                almostFree, true, true, true, true, false
        );
        PokeBallCaptureState.CaptureTickOutcome.Release selfRel =
                assertInstanceOf(PokeBallCaptureState.CaptureTickOutcome.Release.class, selfOut);
        assertEquals(PokeBallCaptureState.ReleaseReason.PLAYER_BROKE_FREE, selfRel.reason());
    }

    @Test
    void failedShakeRollReleasesPlayerImmediately() {
        PokeBallCaptureState.CapturePhase.Shaking shaking = new PokeBallCaptureState.CapturePhase.Shaking(
                UUID.randomUUID(), UUID.randomUUID(), "poke_ball", ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")), new Vec3(0, 64, 0),
                PokeBallCaptureState.TICKS_PER_SHAKE - 1, 0, 3, 0.40
        );
        PokeBallCaptureState.CaptureTickOutcome fail = PokeBallCaptureState.stepShaking(shaking, true, true, true, 0.99);
        PokeBallCaptureState.CaptureTickOutcome.Release rel =
                assertInstanceOf(PokeBallCaptureState.CaptureTickOutcome.Release.class, fail);
        assertEquals(PokeBallCaptureState.ReleaseReason.BROKE_OUT_ROLL, rel.reason());
    }

    @Test
    void partyLinkedTracksEvolutionTradeSendOutAndRelease() {
        ResourceKey<Level> overworld = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
        UUID trainer1 = UUID.randomUUID();
        UUID trainer2 = UUID.randomUUID();
        UUID proxyId = UUID.randomUUID();
        Vec3 pos = new Vec3(12.0, 65.0, -3.0);

        PokeBallCaptureState.CapturePhase.PartyLinked linked = new PokeBallCaptureState.CapturePhase.PartyLinked(
                trainer1, proxyId, "cobblemon:ultra_ball", "charmander", overworld, pos, 0, 0, false
        );

        PokeBallCaptureState.PartyTickOutcome evoAndTrade = PokeBallCaptureState.stepPartyLinked(
                linked, true, true, trainer2, "cobblemon:charmeleon", overworld, pos, true, false
        );
        PokeBallCaptureState.PartyTickOutcome.Synced synced =
                assertInstanceOf(PokeBallCaptureState.PartyTickOutcome.Synced.class, evoAndTrade);
        assertTrue(synced.ownerChanged());
        assertTrue(synced.didEvolve());
        assertEquals("charmeleon", synced.evolvedToSpecies());
        assertTrue(synced.sentOutStateChanged());
        assertTrue(synced.next().sentOut());
        assertEquals(trainer2, synced.next().ownerId());

        PokeBallCaptureState.PartyTickOutcome released = PokeBallCaptureState.stepPartyLinked(
                synced.next(), true, false, trainer2, "charmeleon", overworld, pos, false, false
        );
        PokeBallCaptureState.PartyTickOutcome.Release rel =
                assertInstanceOf(PokeBallCaptureState.PartyTickOutcome.Release.class, released);
        assertEquals(PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED, rel.reason());

        assertEquals("charmander", PokeBallCaptureState.extractSpeciesToken("species=charmander shiny=true"));
        assertEquals("species=charmeleon shiny=true", PokeBallCaptureState.replaceSpeciesToken("species=charmander shiny=true", "cobblemon:charmeleon"));
        assertTrue(PokeBallCaptureState.isShinyVariant("species=charmander shiny=true"));
    }
}
