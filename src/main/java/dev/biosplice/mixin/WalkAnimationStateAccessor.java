package dev.biosplice.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
    @Accessor("speedOld")
    void biosplice$setSpeedOld(float speedOld);

    @Accessor("speed")
    void biosplice$setSpeed(float speed);

    @Accessor("position")
    void biosplice$setPosition(float position);

    @Accessor("positionScale")
    void biosplice$setPositionScale(float positionScale);
}
