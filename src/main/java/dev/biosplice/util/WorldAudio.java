package dev.biosplice.util;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class WorldAudio {
    private WorldAudio() {}

    public static void play(Level level, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {
        level.playSound(null, pos, sound, source, volume, pitch);
    }

    public static void play(Level level, double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch) {
        level.playSound(null, x, y, z, sound, source, volume, pitch);
    }

    public static void play(Level level, Entity target, SoundEvent sound, SoundSource source, float volume, float pitch) {
        level.playSound(null, target, sound, source, volume, pitch);
    }
}
