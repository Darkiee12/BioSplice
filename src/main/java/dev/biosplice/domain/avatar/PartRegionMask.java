package dev.biosplice.domain.avatar;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

public record PartRegionMask(int bits) {
    public static final int ALL_CORE_BITS =
            BodyRegion.HEAD.bit()
                    | BodyRegion.TORSO.bit()
                    | BodyRegion.LEFT_ARM.bit()
                    | BodyRegion.RIGHT_ARM.bit()
                    | BodyRegion.LEFT_LEG.bit()
                    | BodyRegion.RIGHT_LEG.bit();
    public static final int ALL_VALID_BITS =
            ALL_CORE_BITS | BodyRegion.CAPE.bit() | BodyRegion.ELYTRA.bit();

    public static final PartRegionMask EMPTY = new PartRegionMask(0);
    public static final PartRegionMask ALL_CORE = new PartRegionMask(ALL_CORE_BITS);

    public PartRegionMask {
        if ((bits & ~ALL_VALID_BITS) != 0) {
            throw new IllegalArgumentException("Unknown region bits: " + bits);
        }
    }

    public static PartRegionMask of(BodyRegion... regions) {
        int mask = 0;
        for (BodyRegion region : regions) {
            mask |= Objects.requireNonNull(region, "region").bit();
        }
        return new PartRegionMask(mask);
    }

    public static PartRegionMask of(Set<BodyRegion> regions) {
        int mask = 0;
        for (BodyRegion region : Objects.requireNonNull(regions, "regions")) {
            mask |= region.bit();
        }
        return new PartRegionMask(mask);
    }

    public boolean contains(BodyRegion region) {
        return (bits & region.bit()) != 0;
    }

    public boolean containsAll(PartRegionMask required) {
        return (bits & required.bits) == required.bits;
    }

    public PartRegionMask with(BodyRegion region) {
        return new PartRegionMask(bits | Objects.requireNonNull(region, "region").bit());
    }

    public PartRegionMask union(PartRegionMask other) {
        return new PartRegionMask(bits | other.bits);
    }

    public PartRegionMask subtract(PartRegionMask other) {
        return new PartRegionMask(bits & ~other.bits);
    }

    public boolean isEmpty() {
        return bits == 0;
    }

    public boolean isFullCore() {
        return containsAll(ALL_CORE);
    }

    public Set<BodyRegion> toSet() {
        EnumSet<BodyRegion> result = EnumSet.noneOf(BodyRegion.class);
        for (BodyRegion region : BodyRegion.values()) {
            if (contains(region)) {
                result.add(region);
            }
        }
        return Set.copyOf(result);
    }
}
