package dev.biosplice.client.trait;

import dev.biosplice.domain.trait.SubjectAnchorMath;
import dev.biosplice.morph.RestraintRigKinematics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.NullMarked;

import java.util.List;

@NullMarked
public record TraitChamberRenderState(
        Player subject,
        AABB bounds,
        float progressTicks,
        boolean retracting,
        boolean injecting,
        float armProgress,
        float helmetProgress,
        float pinDepth,
        float pulsePos,
        int pulseCycle,
        float ceilingY,
        float bodyRot,
        float spineTilt,
        SubjectAnchorMath.HeadAnchor headAnchor,
        SubjectAnchorMath.LimbAnchors limbAnchors,
        RestraintRigKinematics.ArmRigState rigState,
        List<BlockPos> chamberArmPositions,
        int[] fluidPalette
) {}
