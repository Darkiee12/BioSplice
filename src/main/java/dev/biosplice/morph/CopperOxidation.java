package dev.biosplice.morph;

import net.minecraft.world.level.block.WeatheringCopper;

import java.util.Objects;
import java.util.Optional;

public sealed interface CopperOxidation
        permits CopperOxidation.Waxed,
                CopperOxidation.Unscheduled,
                CopperOxidation.Scheduled,
                CopperOxidation.Oxidized {
    long LEGACY_IGNORE_TICK = -2L;
    long LEGACY_UNSET_TICK = -1L;
    long LEGACY_OXIDIZED_TICK = 0L;

    WeatheringCopper.WeatherState weatherState();

    long toLegacyNextTick();

    default boolean isWaxed() {
        return this instanceof Waxed;
    }

    default boolean isStatueLocked() {
        return this instanceof Oxidized o && o.statueLocked();
    }

    default Waxed wax() {
        return new Waxed(weatherState());
    }

    default CopperOxidation unlockStatue() {
        return this instanceof Oxidized ? new Oxidized(false) : this;
    }

    default Optional<CopperOxidation> scrapePrevious() {
        if (this instanceof Waxed w) {
            return Optional.of(w.unwax());
        }
        WeatheringCopper.WeatherState current = weatherState();
        if (current == WeatheringCopper.WeatherState.UNAFFECTED) {
            return Optional.empty();
        }
        return Optional.of(new Unscheduled(current.previous()));
    }

    static CopperOxidation initial(WeatheringCopper.WeatherState state, boolean waxed) {
        WeatheringCopper.WeatherState safe = state == null ? WeatheringCopper.WeatherState.UNAFFECTED : state;
        if (waxed) {
            return new Waxed(safe);
        }
        if (safe == WeatheringCopper.WeatherState.OXIDIZED) {
            return new Oxidized(false);
        }
        return new Unscheduled(safe);
    }

    static CopperOxidation fromLegacy(WeatheringCopper.WeatherState state, boolean waxed, long nextTick) {
        WeatheringCopper.WeatherState safe = state == null ? WeatheringCopper.WeatherState.UNAFFECTED : state;
        if (waxed || nextTick == LEGACY_IGNORE_TICK) {
            return new Waxed(safe);
        }
        if (safe == WeatheringCopper.WeatherState.OXIDIZED) {
            return new Oxidized(false);
        }
        if (nextTick >= 0L) {
            return new Scheduled(safe, nextTick);
        }
        return new Unscheduled(safe);
    }

    record Waxed(WeatheringCopper.WeatherState weatherState) implements CopperOxidation {
        public Waxed {
            Objects.requireNonNull(weatherState, "weatherState");
        }

        @Override
        public long toLegacyNextTick() {
            return LEGACY_IGNORE_TICK;
        }

        public CopperOxidation unwax() {
            return weatherState == WeatheringCopper.WeatherState.OXIDIZED
                    ? new Oxidized(false)
                    : new Unscheduled(weatherState);
        }
    }

    record Unscheduled(WeatheringCopper.WeatherState weatherState) implements CopperOxidation {
        public Unscheduled {
            Objects.requireNonNull(weatherState, "weatherState");
            if (weatherState == WeatheringCopper.WeatherState.OXIDIZED) {
                throw new IllegalArgumentException("OXIDIZED state cannot be Unscheduled");
            }
        }

        @Override
        public long toLegacyNextTick() {
            return LEGACY_UNSET_TICK;
        }

        public Scheduled schedule(long nextWeatheringTick) {
            return new Scheduled(weatherState, nextWeatheringTick);
        }
    }

    record Scheduled(WeatheringCopper.WeatherState weatherState, long nextWeatheringTick) implements CopperOxidation {
        public Scheduled {
            Objects.requireNonNull(weatherState, "weatherState");
            if (weatherState == WeatheringCopper.WeatherState.OXIDIZED) {
                throw new IllegalArgumentException("OXIDIZED state cannot be Scheduled");
            }
            if (nextWeatheringTick < 0L) {
                throw new IllegalArgumentException("nextWeatheringTick must be non-negative: " + nextWeatheringTick);
            }
        }

        @Override
        public long toLegacyNextTick() {
            return nextWeatheringTick;
        }

        public CopperOxidation advance(long nextDelayTicks) {
            if (nextDelayTicks < 0L) {
                throw new IllegalArgumentException("nextDelayTicks must be non-negative: " + nextDelayTicks);
            }
            WeatheringCopper.WeatherState next = weatherState.next();
            if (next == WeatheringCopper.WeatherState.OXIDIZED) {
                return new Oxidized(false);
            }
            return new Scheduled(next, nextWeatheringTick + nextDelayTicks);
        }
    }

    record Oxidized(boolean statueLocked) implements CopperOxidation {
        @Override
        public WeatheringCopper.WeatherState weatherState() {
            return WeatheringCopper.WeatherState.OXIDIZED;
        }

        @Override
        public long toLegacyNextTick() {
            return LEGACY_OXIDIZED_TICK;
        }

        public Oxidized locked() {
            return new Oxidized(true);
        }
    }
}
