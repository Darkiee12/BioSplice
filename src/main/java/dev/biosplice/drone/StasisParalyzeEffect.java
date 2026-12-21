package dev.biosplice.drone;

import dev.biosplice.BioSpliceMod;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;

public final class StasisParalyzeEffect extends MobEffect {
    private static final Identifier MOVE_LOCK_ID = Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "stasis_paralyze_move");
    private static final Identifier JUMP_LOCK_ID = Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "stasis_paralyze_jump");

    public StasisParalyzeEffect() {
        super(MobEffectCategory.HARMFUL, 0x38BDF8);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, MOVE_LOCK_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        addAttributeModifier(Attributes.JUMP_STRENGTH, JUMP_LOCK_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }

    @Override
    public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
        if (!entity.isNoGravity()) {
            Vec3 vel = entity.getDeltaMovement();
            entity.setDeltaMovement(0.0, Math.min(0.0, vel.y), 0.0);
        }
        entity.setJumping(false);
        entity.setSprinting(false);
        if (entity instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.setTarget(null);
        }
        if (entity instanceof Creeper creeper) {
            creeper.setSwellDir(-1);
        }
        return true;
    }
}
