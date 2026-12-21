package dev.biosplice.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
    @Accessor("speedOld")
    float biosplice$getSpeedOld();

    @Accessor("speedOld")
    void biosplice$setSpeedOld(float speedOld);

    @Accessor("speed")
    float biosplice$getSpeed();

    @Accessor("speed")
    void biosplice$setSpeed(float speed);

    @Accessor("position")
    float biosplice$getPosition();

    @Accessor("position")
    void biosplice$setPosition(float position);

    @Accessor("positionScale")
    float biosplice$getPositionScale();

    @Accessor("positionScale")
    void biosplice$setPositionScale(float positionScale);
}
