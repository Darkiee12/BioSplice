package dev.biosplice.domain.trait;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public sealed interface TraitChamberState permits
        TraitChamberState.Idle,
        TraitChamberState.HookedSession,
        TraitChamberState.Aborting {

    int SUBJECT_GRACE_TICKS = 10;
    int PURGING_DURATION_TICKS = 20;
    int ABORTING_DURATION_TICKS = 32;

    sealed interface HookedSession extends TraitChamberState permits
            Analyzing,
            AnalyzedReady,
            Training,
            Purging {
        UUID subjectUuid();

        String subjectName();
    }

    enum Phase {
        IDLE("NO SUBJECT", "Standby"),
        ANALYZING("ANALYZING", "Analyzing Subject"),
        ANALYZED_READY("READY", "Ready for Splice"),
        TRAINING("TRAINING", "Training Trait"),
        PURGING("PURGING", "Purging Chamber"),
        ABORTING("EJECTING", "Ejecting Subject");

        public static final StreamCodec<ByteBuf, Phase> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(
                Phase::fromName,
                Enum::name
        );

        private final String badge;
        private final String label;

        Phase(String badge, String label) {
            this.badge = badge;
            this.label = label;
        }

        public String badge() {
            return badge;
        }

        public String label() {
            return label;
        }

        public boolean isHooked() {
            return this == ANALYZING || this == ANALYZED_READY || this == TRAINING || this == PURGING;
        }

        public boolean isDoorSealed() {
            return this != IDLE;
        }

        public boolean isRigDeployed() {
            return this != IDLE;
        }

        public boolean isRigFullyClamped() {
            return this == ANALYZED_READY || this == TRAINING || this == PURGING;
        }

        public boolean allowsVialSlot() {
            return this == ANALYZED_READY;
        }

        public boolean isActiveRun() {
            return this == ANALYZING || this == TRAINING || this == PURGING || this == ABORTING;
        }

        public boolean locksVialSlot() {
            return !allowsVialSlot();
        }

        public static Phase fromName(String raw) {
            if (raw == null) {
                return IDLE;
            }
            for (Phase p : values()) {
                if (p.name().equalsIgnoreCase(raw)) {
                    return p;
                }
            }
            return IDLE;
        }
    }

    enum AbortReason {
        OPERATOR_ABORT,
        SUBJECT_LEFT,
        SUBJECT_DIED,
        DISCONNECT,
        CHAMBER_BROKEN,
        CHUNK_RELOAD,
        INVALID_STATE
    }

    Phase phase();

    enum Idle implements TraitChamberState {
        INSTANCE;

        @Override
        public Phase phase() {
            return Phase.IDLE;
        }
    }

    record Analyzing(
            UUID subjectUuid,
            String subjectName,
            int elapsedTicks,
            int totalTicks
    ) implements HookedSession {
        public Analyzing {
            Objects.requireNonNull(subjectUuid, "subjectUuid");
            Objects.requireNonNull(subjectName, "subjectName");
            totalTicks = Math.max(TraitDurationMath.MIN_ANALYZE_TICKS, totalTicks);
            elapsedTicks = Math.max(0, Math.min(totalTicks, elapsedTicks));
        }

        public Analyzing advance() {
            return new Analyzing(subjectUuid, subjectName, Math.min(totalTicks, elapsedTicks + 1), totalTicks);
        }

        public float progress01() {
            return Math.min(1.0f, Math.max(0.0f, (float) elapsedTicks / (float) totalTicks));
        }

        @Override
        public Phase phase() {
            return Phase.ANALYZING;
        }
    }

    record AnalyzedReady(
            UUID subjectUuid,
            String subjectName,
            int ticksSinceAnalyzed,
            int ticksOutsideChamber
    ) implements HookedSession {
        public AnalyzedReady {
            Objects.requireNonNull(subjectUuid, "subjectUuid");
            Objects.requireNonNull(subjectName, "subjectName");
            ticksSinceAnalyzed = Math.max(0, ticksSinceAnalyzed);
            ticksOutsideChamber = Math.max(0, ticksOutsideChamber);
        }

        public AnalyzedReady tick(boolean subjectPresent) {
            return new AnalyzedReady(
                    subjectUuid,
                    subjectName,
                    ticksSinceAnalyzed + 1,
                    subjectPresent ? 0 : ticksOutsideChamber + 1
            );
        }

        public boolean isExpired() {
            return ticksOutsideChamber > SUBJECT_GRACE_TICKS;
        }

        public int remainingTicks() {
            return 0;
        }

        @Override
        public Phase phase() {
            return Phase.ANALYZED_READY;
        }
    }

    record Training(
            UUID subjectUuid,
            String subjectName,
            Identifier traitId,
            List<Identifier> replacedTraits,
            String mobId,
            boolean babyVial,
            int primaryFluidRgb,
            int secondaryFluidRgb,
            int elapsedTicks,
            int totalTicks,
            boolean committed
    ) implements HookedSession {
        public Training {
            Objects.requireNonNull(subjectUuid, "subjectUuid");
            Objects.requireNonNull(subjectName, "subjectName");
            Objects.requireNonNull(traitId, "traitId");
            replacedTraits = List.copyOf(Objects.requireNonNull(replacedTraits, "replacedTraits"));
            Objects.requireNonNull(mobId, "mobId");
            totalTicks = Math.max(TraitDurationMath.MIN_TRAINING_TICKS, totalTicks);
            elapsedTicks = Math.max(0, Math.min(totalTicks, elapsedTicks));
        }

        public Training advance(boolean nowCommitted) {
            return new Training(
                    subjectUuid, subjectName, traitId, replacedTraits,
                    mobId, babyVial, primaryFluidRgb, secondaryFluidRgb,
                    Math.min(totalTicks, elapsedTicks + 1), totalTicks,
                    committed || nowCommitted
            );
        }

        public float progress01() {
            return Math.min(1.0f, Math.max(0.0f, (float) elapsedTicks / (float) totalTicks));
        }

        public boolean shouldCommitNow() {
            return !committed && progress01() >= 0.84f;
        }

        @Override
        public Phase phase() {
            return Phase.TRAINING;
        }
    }

    record Purging(
            UUID subjectUuid,
            String subjectName,
            int primaryFluidRgb,
            int elapsedTicks,
            int totalTicks
    ) implements HookedSession {
        public Purging {
            Objects.requireNonNull(subjectUuid, "subjectUuid");
            Objects.requireNonNull(subjectName, "subjectName");
            totalTicks = Math.max(1, totalTicks);
            elapsedTicks = Math.max(0, Math.min(totalTicks, elapsedTicks));
        }

        public Purging advance() {
            return new Purging(subjectUuid, subjectName, primaryFluidRgb, Math.min(totalTicks, elapsedTicks + 1), totalTicks);
        }

        public float progress01() {
            return Math.min(1.0f, Math.max(0.0f, (float) elapsedTicks / (float) totalTicks));
        }

        @Override
        public Phase phase() {
            return Phase.PURGING;
        }
    }

    record Aborting(
            AbortReason reason,
            int elapsedTicks,
            int totalTicks
    ) implements TraitChamberState {
        public Aborting {
            Objects.requireNonNull(reason, "reason");
            totalTicks = Math.max(1, totalTicks);
            elapsedTicks = Math.max(0, Math.min(totalTicks, elapsedTicks));
        }

        public static Aborting create(AbortReason reason) {
            return new Aborting(reason, 0, ABORTING_DURATION_TICKS);
        }

        public Aborting advance() {
            return new Aborting(reason, Math.min(totalTicks, elapsedTicks + 1), totalTicks);
        }

        @Override
        public Phase phase() {
            return Phase.ABORTING;
        }
    }
}
