package dev.biosplice.client;

import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.tx.AvatarProbeStateMachine;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

public final class PlayerModelVisibilityPolicy {
    private PlayerModelVisibilityPolicy() {}

    public sealed interface VisibilityPrecedence permits
            VisibilityPrecedence.AuthoritativeOverride,
            VisibilityPrecedence.RestrictExisting {
        enum AuthoritativeOverride implements VisibilityPrecedence { INSTANCE }

        enum RestrictExisting implements VisibilityPrecedence { INSTANCE }
    }

    public sealed interface OuterLayerPolicy permits
            OuterLayerPolicy.RespectAvatarState,
            OuterLayerPolicy.StripAll,
            OuterLayerPolicy.HideOnlyWhenCoreHidden {
        record RespectAvatarState(AvatarRenderState state) implements OuterLayerPolicy {}

        enum StripAll implements OuterLayerPolicy { INSTANCE }

        enum HideOnlyWhenCoreHidden implements OuterLayerPolicy { INSTANCE }
    }

    public static void apply(
            PlayerModel model,
            AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask plan,
            VisibilityPrecedence precedence,
            OuterLayerPolicy outerPolicy
    ) {
        PartRegionMask hiddenCore = plan.hiddenCoreMask();
        PartRegionMask hiddenOuter = plan.hiddenOuterMask();

        applyRegion(model.head, model.hat, BodyRegion.HEAD, hiddenCore, hiddenOuter, precedence, outerPolicy);
        applyRegion(model.body, model.jacket, BodyRegion.TORSO, hiddenCore, hiddenOuter, precedence, outerPolicy);
        applyRegion(model.leftArm, model.leftSleeve, BodyRegion.LEFT_ARM, hiddenCore, hiddenOuter, precedence, outerPolicy);
        applyRegion(model.rightArm, model.rightSleeve, BodyRegion.RIGHT_ARM, hiddenCore, hiddenOuter, precedence, outerPolicy);
        applyRegion(model.leftLeg, model.leftPants, BodyRegion.LEFT_LEG, hiddenCore, hiddenOuter, precedence, outerPolicy);
        applyRegion(model.rightLeg, model.rightPants, BodyRegion.RIGHT_LEG, hiddenCore, hiddenOuter, precedence, outerPolicy);
    }

    public static void restore(PlayerModel model, AvatarRenderState state) {
        model.head.visible = true;
        model.body.visible = true;
        model.leftArm.visible = true;
        model.rightArm.visible = true;
        model.leftLeg.visible = true;
        model.rightLeg.visible = true;
        model.hat.visible = state.showHat;
        model.jacket.visible = state.showJacket;
        model.leftSleeve.visible = state.showLeftSleeve;
        model.rightSleeve.visible = state.showRightSleeve;
        model.leftPants.visible = state.showLeftPants;
        model.rightPants.visible = state.showRightPants;
    }

    private static void applyRegion(
            ModelPart inner,
            ModelPart outer,
            BodyRegion region,
            PartRegionMask hiddenCore,
            PartRegionMask hiddenOuter,
            VisibilityPrecedence precedence,
            OuterLayerPolicy outerPolicy
    ) {
        boolean coreVisible = !hiddenCore.contains(region);
        switch (precedence) {
            case VisibilityPrecedence.AuthoritativeOverride _ -> inner.visible = coreVisible;
            case VisibilityPrecedence.RestrictExisting _ -> {
                if (!coreVisible) {
                    inner.visible = false;
                }
            }
        }
        switch (outerPolicy) {
            case OuterLayerPolicy.HideOnlyWhenCoreHidden _ -> {
                if (!coreVisible) {
                    outer.visible = false;
                }
            }
            case OuterLayerPolicy.StripAll _ -> outer.visible = false;
            case OuterLayerPolicy.RespectAvatarState(AvatarRenderState state) -> {
                boolean outerVisible = coreVisible
                        && !hiddenOuter.contains(region)
                        && avatarOuterEnabled(state, region);
                switch (precedence) {
                    case VisibilityPrecedence.AuthoritativeOverride _ -> outer.visible = outerVisible;
                    case VisibilityPrecedence.RestrictExisting _ -> outer.visible &= outerVisible;
                }
            }
        }
    }

    private static boolean avatarOuterEnabled(AvatarRenderState state, BodyRegion region) {
        return switch (region) {
            case HEAD -> state.showHat;
            case TORSO -> state.showJacket;
            case LEFT_ARM -> state.showLeftSleeve;
            case RIGHT_ARM -> state.showRightSleeve;
            case LEFT_LEG -> state.showLeftPants;
            case RIGHT_LEG -> state.showRightPants;
            case CAPE, ELYTRA -> false;
        };
    }
}
