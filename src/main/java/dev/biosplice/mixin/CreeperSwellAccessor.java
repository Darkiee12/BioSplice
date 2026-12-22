package dev.biosplice.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Creeper.class)
public interface CreeperSwellAccessor {
    @Accessor("swell")
    int biosplice$getSwell();

    @Accessor("swell")
    void biosplice$setSwell(int swell);

    @Accessor("oldSwell")
    void biosplice$setOldSwell(int oldSwell);

    @Accessor("DATA_IS_IGNITED")
    static EntityDataAccessor<Boolean> biosplice$getDataIsIgnited() {
        throw new AssertionError();
    }
}
