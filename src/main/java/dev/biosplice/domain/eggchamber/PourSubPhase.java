package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public sealed interface PourSubPhase permits
        PourSubPhase.ValveOpenAndPour,
        PourSubPhase.PoolRiseAndSplash,
        PourSubPhase.TopOffAndShutoff {

    int subPhaseId();

    TickCount phaseTick();

    record ValveOpenAndPour(
            TickCount phaseTick,
            StreamTipHeight streamTipHeight,
            boolean floorImpacted
    ) implements PourSubPhase {
        public ValveOpenAndPour {
            Objects.requireNonNull(phaseTick, "phaseTick");
            Objects.requireNonNull(streamTipHeight, "streamTipHeight");
        }

        @Override
        public int subPhaseId() {
            return 0;
        }
    }

    record PoolRiseAndSplash(
            TickCount phaseTick,
            float pourAudioPitch,
            NormalizedProgress splashIntensity
    ) implements PourSubPhase {
        public PoolRiseAndSplash {
            Objects.requireNonNull(phaseTick, "phaseTick");
            if (!Float.isFinite(pourAudioPitch) || pourAudioPitch < 0.5f || pourAudioPitch > 2.0f) {
                throw new IllegalArgumentException("pourAudioPitch out of range: " + pourAudioPitch);
            }
            Objects.requireNonNull(splashIntensity, "splashIntensity");
        }

        @Override
        public int subPhaseId() {
            return 1;
        }
    }

    record TopOffAndShutoff(
            TickCount phaseTick,
            NormalizedProgress streamTaper,
            boolean valvesClosed
    ) implements PourSubPhase {
        public TopOffAndShutoff {
            Objects.requireNonNull(phaseTick, "phaseTick");
            Objects.requireNonNull(streamTaper, "streamTaper");
        }

        @Override
        public int subPhaseId() {
            return 2;
        }
    }
}
