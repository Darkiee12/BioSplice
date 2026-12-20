package dev.biosplice.vat;

import dev.biosplice.dna.AvatarTarget;

import java.util.Objects;
import java.util.Optional;

public sealed interface CloneVatState permits
        CloneVatState.AcceptingInput,
        CloneVatState.Synthesizing,
        CloneVatState.Suspended,
        CloneVatState.Lysing {

    sealed interface SubjectAppearance permits SubjectAppearance.HumanSkin, SubjectAppearance.CustomAvatar {
        SubjectAppearance EMPTY = new HumanSkin("", false);

        record HumanSkin(String skinSource, boolean slim) implements SubjectAppearance {
            public HumanSkin {
                skinSource = skinSource != null ? skinSource : "";
            }
        }

        record CustomAvatar(AvatarTarget target) implements SubjectAppearance {
            public CustomAvatar {
                Objects.requireNonNull(target, "target");
            }
        }
    }

    record SubjectProfile(
            String subjectName,
            SubjectAppearance appearance,
            boolean overrideName,
            boolean babyMode,
            boolean babyLocked
    ) {
        public static final SubjectProfile EMPTY = new SubjectProfile("", SubjectAppearance.EMPTY, false, false, false);

        public SubjectProfile(
                String subjectName,
                String skinSource,
                boolean slim,
                boolean overrideName,
                boolean babyMode,
                boolean babyLocked
        ) {
            this(subjectName, new SubjectAppearance.HumanSkin(skinSource, slim), overrideName, babyMode, babyLocked);
        }

        public SubjectProfile {
            subjectName = subjectName != null ? subjectName : "";
            appearance = appearance != null ? appearance : SubjectAppearance.EMPTY;
        }

        public String skinSource() {
            return switch (appearance) {
                case SubjectAppearance.HumanSkin human -> human.skinSource();
                case SubjectAppearance.CustomAvatar ignored -> "";
            };
        }

        public boolean slim() {
            return switch (appearance) {
                case SubjectAppearance.HumanSkin human -> human.slim();
                case SubjectAppearance.CustomAvatar ignored -> false;
            };
        }

        public Optional<AvatarTarget> avatarTarget() {
            return switch (appearance) {
                case SubjectAppearance.HumanSkin ignored -> Optional.empty();
                case SubjectAppearance.CustomAvatar custom -> Optional.of(custom.target());
            };
        }
    }

    default CloneVatStage stage() {
        return switch (this) {
            case AcceptingInput ignored -> CloneVatStage.IDLE;
            case Synthesizing s -> s.phase();
            case Suspended ignored -> CloneVatStage.COMPLETE;
            case Lysing ignored -> CloneVatStage.LYSING;
        };
    }

    default SubjectProfile activeSubject() {
        return switch (this) {
            case AcceptingInput ignored -> SubjectProfile.EMPTY;
            case Synthesizing s -> s.subject();
            case Suspended s -> s.subject();
            case Lysing l -> l.subject();
        };
    }

    default int progressTicks() {
        return switch (this) {
            case AcceptingInput ignored -> 0;
            case Synthesizing s -> s.progressTicks();
            case Suspended s -> s.totalTicks();
            case Lysing l -> l.totalTicks();
        };
    }

    default int totalTicks() {
        return switch (this) {
            case AcceptingInput ignored -> CloneVatResources.DEFAULT_DURATION_TICKS;
            case Synthesizing s -> s.totalTicks();
            case Suspended s -> s.totalTicks();
            case Lysing l -> l.totalTicks();
        };
    }

    default int lysisTicks() {
        return switch (this) {
            case Lysing l -> l.lysisTicks();
            case AcceptingInput ignored -> 0;
            case Synthesizing ignored -> 0;
            case Suspended ignored -> 0;
        };
    }

    default int remainingLysateVials() {
        return switch (this) {
            case Suspended s -> s.remainingLysateVials();
            case Lysing l -> l.remainingLysateVials();
            case AcceptingInput ignored -> 0;
            case Synthesizing ignored -> 0;
        };
    }

    record AcceptingInput(int bones, int meatUnits, int bloodSamples, int waterBuckets) implements CloneVatState {
        public static final AcceptingInput EMPTY = new AcceptingInput(0, 0, 0, 0);

        public AcceptingInput {
            bones = Math.max(0, Math.min(CloneVatResources.REQUIRED_BONES, bones));
            meatUnits = Math.max(0, Math.min(CloneVatResources.REQUIRED_MEAT_UNITS, meatUnits));
            bloodSamples = Math.max(0, Math.min(CloneVatResources.REQUIRED_BLOOD_SAMPLES, bloodSamples));
            waterBuckets = Math.max(0, Math.min(CloneVatResources.REQUIRED_WATER_BUCKETS, waterBuckets));
        }

        public boolean hasAllResources() {
            return bones >= CloneVatResources.REQUIRED_BONES
                    && meatUnits >= CloneVatResources.REQUIRED_MEAT_UNITS
                    && bloodSamples >= CloneVatResources.REQUIRED_BLOOD_SAMPLES
                    && waterBuckets >= CloneVatResources.REQUIRED_WATER_BUCKETS;
        }

        public AcceptingInput withBones(int next) {
            return new AcceptingInput(next, meatUnits, bloodSamples, waterBuckets);
        }

        public AcceptingInput withMeatUnits(int next) {
            return new AcceptingInput(bones, next, bloodSamples, waterBuckets);
        }

        public AcceptingInput withBloodSamples(int next) {
            return new AcceptingInput(bones, meatUnits, next, waterBuckets);
        }

        public AcceptingInput withWaterBuckets(int next) {
            return new AcceptingInput(bones, meatUnits, bloodSamples, next);
        }

        public Synthesizing startSynthesis(SubjectProfile subject, int totalTicks) {
            return new Synthesizing(subject, 1, Math.max(20, totalTicks), CloneVatStage.SKELETON);
        }
    }

    record Synthesizing(SubjectProfile subject, int progressTicks, int totalTicks, CloneVatStage phase) implements CloneVatState {
        public Synthesizing {
            totalTicks = Math.max(20, totalTicks);
            progressTicks = Math.max(1, Math.min(totalTicks, progressTicks));
            phase = phase.isRunning() ? phase : CloneVatStage.SKELETON;
        }

        public Synthesizing advance(int nextTicks, CloneVatStage nextPhase) {
            return new Synthesizing(subject, nextTicks, totalTicks, nextPhase);
        }

        public Suspended complete() {
            return new Suspended(subject, totalTicks, CloneVatResources.OUTPUT_VIAL_COUNT);
        }
    }

    record Suspended(SubjectProfile subject, int totalTicks, int remainingLysateVials) implements CloneVatState {
        public Suspended {
            totalTicks = Math.max(20, totalTicks);
            remainingLysateVials = Math.max(1, Math.min(CloneVatResources.OUTPUT_VIAL_COUNT, remainingLysateVials));
        }

        public Lysing beginLysis() {
            return new Lysing(subject, totalTicks, 0, remainingLysateVials);
        }
    }

    record Lysing(SubjectProfile subject, int totalTicks, int lysisTicks, int remainingLysateVials) implements CloneVatState {
        public Lysing {
            totalTicks = Math.max(20, totalTicks);
            lysisTicks = Math.max(0, lysisTicks);
            remainingLysateVials = Math.max(1, Math.min(CloneVatResources.OUTPUT_VIAL_COUNT, remainingLysateVials));
        }

        public Lysing advance() {
            return new Lysing(subject, totalTicks, lysisTicks + 1, remainingLysateVials);
        }

        public Suspended revertWithRemaining(int remaining) {
            return new Suspended(subject, totalTicks, remaining);
        }

        public AcceptingInput finish() {
            return AcceptingInput.EMPTY;
        }
    }

    static CloneVatState restore(
            CloneVatStage stage,
            int bones,
            int meatUnits,
            int bloodSamples,
            int waterBuckets,
            int progressTicks,
            int totalTicks,
            int lysisTicks,
            int remainingLysateVials,
            SubjectProfile subject
    ) {
        return switch (stage) {
            case IDLE -> new AcceptingInput(bones, meatUnits, bloodSamples, waterBuckets);
            case SKELETON, FLESH_GROWTH, SKIN_SPREAD -> new Synthesizing(subject, Math.max(1, progressTicks), totalTicks, stage);
            case COMPLETE -> new Suspended(subject, totalTicks, remainingLysateVials > 0 ? remainingLysateVials : CloneVatResources.OUTPUT_VIAL_COUNT);
            case LYSING -> new Lysing(subject, totalTicks, lysisTicks, remainingLysateVials > 0 ? remainingLysateVials : CloneVatResources.OUTPUT_VIAL_COUNT);
        };
    }
}
