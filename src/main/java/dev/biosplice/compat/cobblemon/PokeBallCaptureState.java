package dev.biosplice.compat.cobblemon;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.UUID;

public final class PokeBallCaptureState {
    public static final int SHAKES_TO_CAPTURE = 3;
    public static final int TICKS_PER_SHAKE = 20;
    public static final int BREAKOUT_SNEAK_TICKS = 40;
    public static final int BREAKOUT_COOLDOWN_TICKS = 60;

    private PokeBallCaptureState() {}

    public enum DeniedReason {
        NOT_POKEMON_MORPH,
        ALREADY_IN_BALL,
        SELF_THROW,
        SPECTATOR_OR_DEAD,
        COOLDOWN
    }

    public sealed interface CaptureEligibility permits CaptureEligibility.Allowed, CaptureEligibility.Denied {
        enum Allowed implements CaptureEligibility {
            INSTANCE
        }

        record Denied(DeniedReason reason) implements CaptureEligibility {}
    }

    public enum StorageKind {
        PARTY,
        PC_BOX
    }

    public sealed interface CapturePhase permits
            CapturePhase.NativeCapturing,
            CapturePhase.Shaking,
            CapturePhase.Captured,
            CapturePhase.PartyLinked {
        UUID throwerId();
        UUID ballEntityId();
        String pokeBallId();
        ResourceKey<Level> dimension();
        Vec3 ballPos();

        record NativeCapturing(
                UUID throwerId,
                UUID ballEntityId,
                UUID proxyEntityId,
                UUID proxyPokemonUuid,
                String pokeBallId,
                String syncedSpecies,
                ResourceKey<Level> dimension,
                Vec3 ballPos,
                int elapsedTicks,
                int settledGraceTicks
        ) implements CapturePhase {
            public NativeCapturing {
                pokeBallId = pokeBallId.isEmpty() ? "poke_ball" : pokeBallId;
                syncedSpecies = normalizeSpeciesPath(syncedSpecies);
                elapsedTicks = Math.max(0, elapsedTicks);
                settledGraceTicks = Math.max(0, settledGraceTicks);
            }
        }

        record Shaking(
                UUID throwerId,
                UUID ballEntityId,
                String pokeBallId,
                ResourceKey<Level> dimension,
                Vec3 ballPos,
                int elapsedTicks,
                int shakesCompleted,
                int requiredShakes,
                double catchChance
        ) implements CapturePhase {
            public Shaking {
                pokeBallId = pokeBallId.isEmpty() ? "poke_ball" : pokeBallId;
                elapsedTicks = Math.max(0, elapsedTicks);
                shakesCompleted = Math.max(0, shakesCompleted);
                requiredShakes = Math.max(1, requiredShakes);
                catchChance = Math.max(0.0, Math.min(1.0, catchChance));
            }
        }

        record Captured(
                UUID throwerId,
                UUID ballEntityId,
                String pokeBallId,
                ResourceKey<Level> dimension,
                Vec3 ballPos,
                int ticksInside,
                int sneakHoldTicks
        ) implements CapturePhase {
            public Captured {
                pokeBallId = pokeBallId.isEmpty() ? "poke_ball" : pokeBallId;
                ticksInside = Math.max(0, ticksInside);
                sneakHoldTicks = Math.max(0, sneakHoldTicks);
            }
        }

        record PartyLinked(
                UUID ownerId,
                UUID proxyPokemonUuid,
                String pokeBallId,
                String syncedSpecies,
                StorageKind storageKind,
                ResourceKey<Level> dimension,
                Vec3 ballPos,
                int ticksLinked,
                int sneakHoldTicks,
                boolean sentOut
        ) implements CapturePhase {
            public PartyLinked {
                pokeBallId = pokeBallId.isEmpty() ? "poke_ball" : pokeBallId;
                syncedSpecies = normalizeSpeciesPath(syncedSpecies);
                ticksLinked = Math.max(0, ticksLinked);
                sneakHoldTicks = Math.max(0, sneakHoldTicks);
            }

            @Override
            public UUID throwerId() {
                return ownerId;
            }

            @Override
            public UUID ballEntityId() {
                return proxyPokemonUuid;
            }
        }
    }

    public enum ReleaseReason {
        BROKE_OUT_ROLL,
        PLAYER_BROKE_FREE,
        TRAINER_RELEASED,
        UNMORPHED,
        DIMENSION_CHANGED,
        BALL_DESTROYED
    }

    public sealed interface CaptureTickOutcome permits
            CaptureTickOutcome.ContinueShaking,
            CaptureTickOutcome.ClickCaptured,
            CaptureTickOutcome.StayCaptured,
            CaptureTickOutcome.Release {
        record ContinueShaking(CapturePhase.Shaking next, boolean shakeJustTriggered) implements CaptureTickOutcome {}

        record ClickCaptured(CapturePhase.Captured captured) implements CaptureTickOutcome {}

        record StayCaptured(CapturePhase.Captured next, boolean strugglePulse) implements CaptureTickOutcome {}

        record Release(ReleaseReason reason, Vec3 exitPos) implements CaptureTickOutcome {}
    }

    public sealed interface PartyTickOutcome permits PartyTickOutcome.Synced, PartyTickOutcome.Release {
        record Synced(
                CapturePhase.PartyLinked next,
                boolean ownerChanged,
                String evolvedToSpecies,
                boolean sentOutStateChanged,
                boolean storageKindChanged,
                boolean strugglePulse
        ) implements PartyTickOutcome {
            public boolean didEvolve() {
                return !evolvedToSpecies.isEmpty();
            }
        }

        record Release(ReleaseReason reason, Vec3 exitPos) implements PartyTickOutcome {}
    }

    public static double ballCatchMultiplier(String pokeBallId) {
        String key = pokeBallId.toLowerCase(Locale.ROOT);
        int colon = key.indexOf(':');
        if (colon >= 0) {
            key = key.substring(colon + 1);
        }
        if (key.contains("master")) {
            return 255.0;
        }
        if (key.contains("ultra") || key.contains("dusk") || key.contains("quick") || key.contains("timer") || key.contains("repeat")) {
            return 2.0;
        }
        if (key.contains("great") || key.contains("net") || key.contains("dive") || key.contains("safari")) {
            return 1.5;
        }
        return 1.0;
    }

    public static double computeCatchChance(String pokeBallId, float healthRatio) {
        double mult = ballCatchMultiplier(pokeBallId);
        if (mult >= 255.0) {
            return 1.0;
        }
        float clampedHp = Math.max(0.05f, Math.min(1.0f, healthRatio));
        double base = 0.42 + (1.0 - clampedHp) * 0.48;
        return Math.max(0.15, Math.min(0.96, base * Math.pow(mult, 0.55)));
    }

    public static double perShakeSuccessProbability(double overallCatchChance, int requiredShakes) {
        if (overallCatchChance >= 1.0) {
            return 1.0;
        }
        double clamped = Math.max(0.05, Math.min(0.999, overallCatchChance));
        return Math.pow(clamped, 1.0 / Math.max(1, requiredShakes));
    }

    public static CaptureEligibility evaluateHit(
            boolean isPokemonMorph,
            boolean alreadyInBall,
            boolean selfThrow,
            boolean aliveAndNotSpectator,
            boolean onCooldown
    ) {
        if (!aliveAndNotSpectator) {
            return new CaptureEligibility.Denied(DeniedReason.SPECTATOR_OR_DEAD);
        }
        if (!isPokemonMorph) {
            return new CaptureEligibility.Denied(DeniedReason.NOT_POKEMON_MORPH);
        }
        if (alreadyInBall) {
            return new CaptureEligibility.Denied(DeniedReason.ALREADY_IN_BALL);
        }
        if (selfThrow) {
            return new CaptureEligibility.Denied(DeniedReason.SELF_THROW);
        }
        if (onCooldown) {
            return new CaptureEligibility.Denied(DeniedReason.COOLDOWN);
        }
        return CaptureEligibility.Allowed.INSTANCE;
    }

    public enum NativeFutureStatus {
        PENDING,
        CAUGHT,
        BROKEN_FREE
    }

    public sealed interface NativeCaptureOutcome permits
            NativeCaptureOutcome.ContinueCapturing,
            NativeCaptureOutcome.CaughtIntoParty,
            NativeCaptureOutcome.BrokeFree,
            NativeCaptureOutcome.Abort {
        record ContinueCapturing(CapturePhase.NativeCapturing next) implements NativeCaptureOutcome {}

        record CaughtIntoParty(CapturePhase.PartyLinked linked) implements NativeCaptureOutcome {}

        record BrokeFree(Vec3 exitPos) implements NativeCaptureOutcome {}

        record Abort(ReleaseReason reason, Vec3 exitPos) implements NativeCaptureOutcome {}
    }

    public static NativeCaptureOutcome stepNativeCapturing(
            CapturePhase.NativeCapturing state,
            boolean stillPokemonMorph,
            boolean sameDimension,
            boolean ballPresent,
            NativeFutureStatus futureStatus,
            boolean proxyInStorage,
            StorageKind resolvedStorageKind,
            UUID resolvedOwnerId,
            String resolvedSpecies,
            Vec3 currentBallPos,
            Vec3 proxyExitPos
    ) {
        if (!sameDimension) {
            return new NativeCaptureOutcome.Abort(ReleaseReason.DIMENSION_CHANGED, proxyExitPos);
        }
        if (!stillPokemonMorph) {
            return new NativeCaptureOutcome.Abort(ReleaseReason.UNMORPHED, proxyExitPos);
        }
        if (proxyInStorage) {
            String species = normalizeSpeciesPath(resolvedSpecies);
            return new NativeCaptureOutcome.CaughtIntoParty(new CapturePhase.PartyLinked(
                    resolvedOwnerId,
                    state.proxyPokemonUuid(),
                    state.pokeBallId(),
                    species.isEmpty() ? state.syncedSpecies() : species,
                    resolvedStorageKind,
                    state.dimension(),
                    currentBallPos,
                    0,
                    0,
                    false
            ));
        }
        if (futureStatus == NativeFutureStatus.BROKEN_FREE) {
            return new NativeCaptureOutcome.BrokeFree(proxyExitPos);
        }
        int nextElapsed = state.elapsedTicks() + 1;
        if (futureStatus == NativeFutureStatus.CAUGHT || !ballPresent) {
            int nextGrace = state.settledGraceTicks() + 1;
            if (nextGrace >= 4) {
                return futureStatus == NativeFutureStatus.CAUGHT
                        ? new NativeCaptureOutcome.Abort(ReleaseReason.BALL_DESTROYED, proxyExitPos)
                        : new NativeCaptureOutcome.BrokeFree(proxyExitPos);
            }
            return new NativeCaptureOutcome.ContinueCapturing(new CapturePhase.NativeCapturing(
                    state.throwerId(),
                    state.ballEntityId(),
                    state.proxyEntityId(),
                    state.proxyPokemonUuid(),
                    state.pokeBallId(),
                    state.syncedSpecies(),
                    state.dimension(),
                    currentBallPos,
                    nextElapsed,
                    nextGrace
            ));
        }
        if (nextElapsed >= 300) {
            return new NativeCaptureOutcome.Abort(ReleaseReason.BALL_DESTROYED, proxyExitPos);
        }
        return new NativeCaptureOutcome.ContinueCapturing(new CapturePhase.NativeCapturing(
                state.throwerId(),
                state.ballEntityId(),
                state.proxyEntityId(),
                state.proxyPokemonUuid(),
                state.pokeBallId(),
                state.syncedSpecies(),
                state.dimension(),
                currentBallPos,
                nextElapsed,
                0
        ));
    }

    public static CaptureTickOutcome stepShaking(
            CapturePhase.Shaking state,
            boolean stillPokemonMorph,
            boolean sameDimension,
            boolean ballPresent,
            double shakeRoll
    ) {
        if (!sameDimension) {
            return new CaptureTickOutcome.Release(ReleaseReason.DIMENSION_CHANGED, state.ballPos());
        }
        if (!ballPresent) {
            return new CaptureTickOutcome.Release(ReleaseReason.BALL_DESTROYED, state.ballPos());
        }
        if (!stillPokemonMorph) {
            return new CaptureTickOutcome.Release(ReleaseReason.UNMORPHED, state.ballPos());
        }
        int nextElapsed = state.elapsedTicks() + 1;
        if (nextElapsed % TICKS_PER_SHAKE != 0) {
            return new CaptureTickOutcome.ContinueShaking(
                    new CapturePhase.Shaking(
                            state.throwerId(),
                            state.ballEntityId(),
                            state.pokeBallId(),
                            state.dimension(),
                            state.ballPos(),
                            nextElapsed,
                            state.shakesCompleted(),
                            state.requiredShakes(),
                            state.catchChance()
                    ),
                    false
            );
        }
        double perShake = perShakeSuccessProbability(state.catchChance(), state.requiredShakes());
        if (shakeRoll > perShake) {
            return new CaptureTickOutcome.Release(ReleaseReason.BROKE_OUT_ROLL, state.ballPos());
        }
        int nextShakes = state.shakesCompleted() + 1;
        if (nextShakes >= state.requiredShakes()) {
            return new CaptureTickOutcome.ClickCaptured(new CapturePhase.Captured(
                    state.throwerId(),
                    state.ballEntityId(),
                    state.pokeBallId(),
                    state.dimension(),
                    state.ballPos(),
                    0,
                    0
            ));
        }
        return new CaptureTickOutcome.ContinueShaking(
                new CapturePhase.Shaking(
                        state.throwerId(),
                        state.ballEntityId(),
                        state.pokeBallId(),
                        state.dimension(),
                        state.ballPos(),
                        nextElapsed,
                        nextShakes,
                        state.requiredShakes(),
                        state.catchChance()
                ),
                true
        );
    }

    public static CaptureTickOutcome stepCaptured(
            CapturePhase.Captured state,
            boolean stillPokemonMorph,
            boolean sameDimension,
            boolean ballPresent,
            boolean playerSneaking,
            boolean trainerRequestedRelease
    ) {
        if (!sameDimension) {
            return new CaptureTickOutcome.Release(ReleaseReason.DIMENSION_CHANGED, state.ballPos());
        }
        if (!ballPresent) {
            return new CaptureTickOutcome.Release(ReleaseReason.BALL_DESTROYED, state.ballPos());
        }
        if (!stillPokemonMorph) {
            return new CaptureTickOutcome.Release(ReleaseReason.UNMORPHED, state.ballPos());
        }
        if (trainerRequestedRelease) {
            return new CaptureTickOutcome.Release(ReleaseReason.TRAINER_RELEASED, state.ballPos());
        }
        return new CaptureTickOutcome.StayCaptured(
                new CapturePhase.Captured(
                        state.throwerId(),
                        state.ballEntityId(),
                        state.pokeBallId(),
                        state.dimension(),
                        state.ballPos(),
                        state.ticksInside() + 1,
                        0
                ),
                false
        );
    }

    public static PartyTickOutcome stepPartyLinked(
            CapturePhase.PartyLinked state,
            boolean stillPokemonMorph,
            boolean proxyInStorage,
            StorageKind currentStorageKind,
            UUID currentOwnerId,
            String currentSpecies,
            ResourceKey<Level> anchorDimension,
            Vec3 anchorPos,
            boolean sentOutNow,
            boolean playerSneaking
    ) {
        if (!stillPokemonMorph) {
            return new PartyTickOutcome.Release(ReleaseReason.UNMORPHED, anchorPos);
        }
        if (!proxyInStorage) {
            return new PartyTickOutcome.Release(ReleaseReason.TRAINER_RELEASED, anchorPos);
        }
        String normalizedSpecies = normalizeSpeciesPath(currentSpecies);
        boolean evolved = !normalizedSpecies.isEmpty()
                && !state.syncedSpecies().isEmpty()
                && !normalizedSpecies.equals(state.syncedSpecies());
        boolean ownerChanged = !currentOwnerId.equals(state.ownerId());
        boolean sentOutChanged = sentOutNow != state.sentOut();
        boolean storageKindChanged = currentStorageKind != state.storageKind();
        CapturePhase.PartyLinked next = new CapturePhase.PartyLinked(
                currentOwnerId,
                state.proxyPokemonUuid(),
                state.pokeBallId(),
                normalizedSpecies.isEmpty() ? state.syncedSpecies() : normalizedSpecies,
                currentStorageKind,
                anchorDimension,
                anchorPos,
                state.ticksLinked() + 1,
                0,
                sentOutNow
        );
        return new PartyTickOutcome.Synced(
                next,
                ownerChanged,
                evolved ? normalizedSpecies : "",
                sentOutChanged,
                storageKindChanged,
                false
        );
    }

    public static String normalizeSpeciesPath(String raw) {
        if (raw.isBlank()) {
            return "";
        }
        String clean = raw.trim().toLowerCase(Locale.ROOT);
        int colon = clean.indexOf(':');
        return colon >= 0 ? clean.substring(colon + 1) : clean;
    }

    public static String extractSpeciesToken(String variant) {
        if (variant.isBlank()) {
            return "";
        }
        for (String part : variant.trim().split("\s+")) {
            if (part.isEmpty()) {
                continue;
            }
            if (part.startsWith("species=")) {
                return normalizeSpeciesPath(part.substring("species=".length()));
            }
            if (!part.contains("=")) {
                return normalizeSpeciesPath(part);
            }
        }
        return "";
    }

    public static String replaceSpeciesToken(String variant, String newSpeciesPath) {
        String normalized = normalizeSpeciesPath(newSpeciesPath);
        if (normalized.isEmpty()) {
            return variant;
        }
        if (variant.isBlank()) {
            return "species=" + normalized;
        }
        String[] parts = variant.trim().split("\s+");
        StringBuilder sb = new StringBuilder();
        boolean replaced = false;
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            if (!replaced && part.startsWith("species=")) {
                sb.append("species=").append(normalized);
                replaced = true;
            } else if (!replaced && !part.contains("=")) {
                sb.append("species=").append(normalized);
                replaced = true;
            } else {
                sb.append(part);
            }
        }
        if (!replaced) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append("species=").append(normalized);
        }
        return sb.toString();
    }

    public static boolean isShinyVariant(String variant) {
        if (variant.isBlank()) {
            return false;
        }
        for (String part : variant.trim().split("\s+")) {
            if ("shiny".equalsIgnoreCase(part) || "shiny=true".equalsIgnoreCase(part) || "shiny=yes".equalsIgnoreCase(part)) {
                return true;
            }
        }
        return false;
    }

    public static String formatBallName(String pokeBallId) {
        String raw = pokeBallId;
        int colon = raw.indexOf(':');
        if (colon >= 0) {
            raw = raw.substring(colon + 1);
        }
        if (raw.isEmpty()) {
            return "Poké Ball";
        }
        String[] parts = raw.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.isEmpty() ? "Poké Ball" : sb.toString();
    }
}
