package dev.biosplice.config;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class BioSpliceParticles {
    private BioSpliceParticles() {}

    public static <T extends ParticleOptions> void send(
            ServerLevel level,
            T particle,
            double x,
            double y,
            double z,
            int baseCount,
            double dx,
            double dy,
            double dz,
            double speed
    ) {
        if (baseCount <= 0) {
            return;
        }
        int scaled = BioSpliceConfig.get().scaleParticleCount(baseCount, level.getRandom().nextDouble());
        if (scaled <= 0) {
            return;
        }
        level.sendParticles(particle, x, y, z, scaled, dx, dy, dz, speed);
    }
}
