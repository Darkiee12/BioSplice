package dev.biosplice.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import dev.biosplice.client.ClientMobModelMorpher;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.tx.AvatarProbeStateMachine;
import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.CubeMobKind;
import dev.biosplice.morph.CubeMorphGeometry;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.TransformStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;
import java.util.UUID;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
    @Unique
    private static final Matrix4f BIOSPLICE$SCRATCH_INV = new Matrix4f();
    @Unique
    private static final Vector4f BIOSPLICE$SCRATCH_DESIRED = new Vector4f();
    @Unique
    private static final Vector3f BIOSPLICE$SCRATCH_LOCAL = new Vector3f();
    @Unique
    private static final Quaternionf BIOSPLICE$SCRATCH_QUAT = new Quaternionf();

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void biosplice$applyRestraintPoses(AvatarRenderState state, CallbackInfo ci) {
        PlayerModel self = (PlayerModel) (Object) this;
        biosplice$resetModelPartTransforms(self, state);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof LocalPlayer && state.id >= 0) {
            if (ClientMorphState.pushRenderSubject(state.id)) {
                try {
                    biosplice$applyRestraintPosesScoped(self, state, ClientAvatarMorphController.isCustomAvatarActive(state.id));
                } finally {
                    ClientMorphState.popRenderSubject();
                }
            } else if (!biosplice$applyEggChamberPartialMorph(mc, self, state)) {
                biosplice$applyHorizontalSpineTraitPose(self, state);
            }
        }
        if (ClientAvatarMorphController.isInLayerAndAvatarSetup()
                && state.id >= 0
                && (ClientAvatarMorphController.isCustomAvatarActive(state.id)
                || ClientAvatarMorphController.isPendingProbeFor(state.id))) {
            self.head.visible = true;
            self.body.visible = true;
            self.leftArm.visible = true;
            self.rightArm.visible = true;
            self.leftLeg.visible = true;
            self.rightLeg.visible = true;
        }
        if (!ClientAvatarMorphController.isInLayerAndAvatarSetup() && state.id >= 0) {
            biosplice$applyDeferredAvatarVanillaMask(mc, self, state);
        }
    }

    @Unique
    private static void biosplice$applyDeferredAvatarVanillaMask(Minecraft mc, PlayerModel self, AvatarRenderState state) {
        UUID uuid;
        if (mc.level instanceof ClientLevel && mc.level.getEntity(state.id) instanceof Entity entity) {
            uuid = entity.getUUID();
        } else if (mc.player instanceof LocalPlayer && mc.player.getId() == state.id) {
            uuid = mc.player.getUUID();
        } else {
            return;
        }
        boolean stripOuter = false;
        if (ClientMorphState.pushRenderSubject(state.id)) {
            try {
                stripOuter = ClientMorphState.shouldStripClothes();
            } finally {
                ClientMorphState.popRenderSubject();
            }
        }
        AvatarProbeStateMachine.VanillaVisibilityPlan plan =
                ClientAvatarMorphController.resolveVanillaVisibilityPlan(state.id, uuid, stripOuter);
        if (plan instanceof AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask enforceMask) {
            dev.biosplice.client.PlayerModelVisibilityPolicy.apply(
                    self,
                    enforceMask,
                    dev.biosplice.client.PlayerModelVisibilityPolicy.VisibilityPrecedence.RestrictExisting.INSTANCE,
                    new dev.biosplice.client.PlayerModelVisibilityPolicy.OuterLayerPolicy.RespectAvatarState(state)
            );
        }
    }

    @Unique
    private static void biosplice$resetModelPartTransforms(PlayerModel self, AvatarRenderState state) {
        self.rightArm.xScale = 1.0f;
        self.rightArm.yScale = 1.0f;
        self.rightArm.zScale = 1.0f;
        self.leftArm.xScale = 1.0f;
        self.leftArm.yScale = 1.0f;
        self.leftArm.zScale = 1.0f;
        self.rightSleeve.xScale = 1.0f;
        self.rightSleeve.yScale = 1.0f;
        self.rightSleeve.zScale = 1.0f;
        self.leftSleeve.xScale = 1.0f;
        self.leftSleeve.yScale = 1.0f;
        self.leftSleeve.zScale = 1.0f;
        self.rightLeg.xScale = 1.0f;
        self.rightLeg.yScale = 1.0f;
        self.rightLeg.zScale = 1.0f;
        self.leftLeg.xScale = 1.0f;
        self.leftLeg.yScale = 1.0f;
        self.leftLeg.zScale = 1.0f;
        self.rightPants.xScale = 1.0f;
        self.rightPants.yScale = 1.0f;
        self.rightPants.zScale = 1.0f;
        self.leftPants.xScale = 1.0f;
        self.leftPants.yScale = 1.0f;
        self.leftPants.zScale = 1.0f;
        self.body.xScale = 1.0f;
        self.body.yScale = 1.0f;
        self.body.zScale = 1.0f;
        self.jacket.xScale = 1.0f;
        self.jacket.yScale = 1.0f;
        self.jacket.zScale = 1.0f;
        self.head.xScale = 1.0f;
        self.head.yScale = 1.0f;
        self.head.zScale = 1.0f;
        self.hat.xScale = 1.0f;
        self.hat.yScale = 1.0f;
        self.hat.zScale = 1.0f;
        self.head.visible = true;
        self.body.visible = true;
        self.rightArm.visible = true;
        self.leftArm.visible = true;
        self.rightLeg.visible = true;
        self.leftLeg.visible = true;
        self.hat.visible = state.showHat;
        self.jacket.visible = state.showJacket;
        self.leftSleeve.visible = state.showLeftSleeve;
        self.rightSleeve.visible = state.showRightSleeve;
        self.leftPants.visible = state.showLeftPants;
        self.rightPants.visible = state.showRightPants;
    }

    @Unique
    private static void biosplice$applyHorizontalSpineTraitPose(PlayerModel self, AvatarRenderState state) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel level)
                || !(level.getEntity(state.id) instanceof net.minecraft.world.entity.player.Player player)) {
            return;
        }
        float traitArmP = dev.biosplice.block.GeneSculptorBlockEntity.clientRestraintProgress(level, player.getUUID());
        if (traitArmP > 0.01f) {
            float traitSpineTilt = dev.biosplice.block.GeneSculptorBlockEntity.clientSpineTilt(level, player.getUUID());
            float quad = traitSpineTilt >= 0.0f
                    ? traitSpineTilt
                    : (dev.biosplice.trait.TraitAttachments.get(player).sculpt().posture().isHorizontalLike() ? 1.0f : 0.0f);
            dev.biosplice.client.trait.HeadShakeController.ShakeOffsets shake =
                    dev.biosplice.client.trait.HeadShakeController.sampleThirdPersonRadians(level, player.getUUID(), 0.0f);
            self.head.xRot = -(float) Math.toRadians(80.0) * quad + shake.pitch();
            self.head.yRot += shake.yaw();
            self.head.zRot += shake.roll();
            self.hat.xRot = self.head.xRot;
            self.hat.yRot = self.head.yRot;
            self.hat.zRot = self.head.zRot;
            dev.biosplice.domain.trait.SubjectAnchorMath.LimbPoseAngles limbAngles =
                    dev.biosplice.domain.trait.SubjectAnchorMath.resolveLimbPoseAngles(quad, traitArmP);
            self.rightArm.zRot = limbAngles.rightArmZ();
            self.leftArm.zRot = limbAngles.leftArmZ();
            self.rightArm.xRot = limbAngles.rightArmX();
            self.leftArm.xRot = limbAngles.leftArmX();
            self.rightArm.yRot = 0.0f;
            self.leftArm.yRot = 0.0f;
            self.rightLeg.zRot = limbAngles.rightLegZ();
            self.leftLeg.zRot = limbAngles.leftLegZ();
            self.rightLeg.xRot = limbAngles.rightLegX();
            self.leftLeg.xRot = limbAngles.leftLegX();
            self.rightSleeve.xRot = self.rightArm.xRot;
            self.rightSleeve.yRot = self.rightArm.yRot;
            self.rightSleeve.zRot = self.rightArm.zRot;
            self.leftSleeve.xRot = self.leftArm.xRot;
            self.leftSleeve.yRot = self.leftArm.yRot;
            self.leftSleeve.zRot = self.leftArm.zRot;
            self.rightPants.xRot = self.rightLeg.xRot;
            self.rightPants.zRot = self.rightLeg.zRot;
            self.leftPants.xRot = self.leftLeg.xRot;
            self.leftPants.zRot = self.leftLeg.zRot;
            return;
        }
        if (player.isVisuallySwimming() || player.isPassenger() || player.isFallFlying() || player.isSleeping()) {
            return;
        }
        if (!dev.biosplice.trait.TraitAttachments.get(player).sculpt().posture().isHorizontalLike()) {
            return;
        }
        self.head.xRot -= (float) Math.toRadians(80.0);
        self.hat.xRot = self.head.xRot;
        self.rightArm.xRot -= 1.45f;
        self.leftArm.xRot -= 1.45f;
        self.rightLeg.xRot -= 1.45f;
        self.leftLeg.xRot -= 1.45f;
        self.rightSleeve.xRot = self.rightArm.xRot;
        self.leftSleeve.xRot = self.leftArm.xRot;
        self.rightPants.xRot = self.rightLeg.xRot;
        self.leftPants.xRot = self.leftLeg.xRot;
    }

    @Unique
    private void biosplice$applyRestraintPosesScoped(PlayerModel self, AvatarRenderState state, boolean isCustomAvatar) {
        if (ClientMorphState.isBloodExtractorLocked()) {
            self.rightArm.xRot = -1.14f;
            self.rightArm.yRot = 0.0f;
            self.rightArm.zRot = 0.0f;
            self.rightSleeve.xRot = self.rightArm.xRot;
            self.rightSleeve.yRot = self.rightArm.yRot;
            self.rightSleeve.zRot = self.rightArm.zRot;
            return;
        }

        if (!ClientMorphState.isRestrained()) {
            biosplice$applyHorizontalSpineTraitPose(self, state);
            return;
        }

        float r = ClientMorphState.restraintProgress();
        float g = ClientMorphState.anatomyGrowthProgress();
        float spineP = ClientMorphState.spineTiltProgress();
        float quad = ClientMorphState.hasHorizontalSpineTarget() ? spineP : 0.0f;
        int ticks = ClientMorphState.elapsedTicks();
        float shakeScale = BioSpliceConfig.get().bodyShakeIntensity / 100.0f;
        float stageShakeMul = switch (ClientMorphState.stage()) {
            case SCALE -> 0.65f;
            case LIMBS -> 0.95f;
            case TORSO -> 1.25f;
            case HEAD -> 1.45f;
            default -> 0.0f;
        };
        float shakeAmp = ClientMorphState.isTransforming() && shakeScale > 0.001f
                ? Math.min(0.42f, 0.16f * stageShakeMul * shakeScale)
                : 0.0f;
        float tremor = shakeAmp > 0.0f
                ? (float) (Math.sin(ticks * 2.4f) * 0.65 + Math.sin(ticks * 5.1f) * 0.35) * shakeAmp
                : 0.0f;
        float torsoJitterZ = shakeAmp > 0.0f
                ? (float) Math.sin(ticks * 3.7f) * Math.min(0.24f, shakeAmp * 0.55f)
                : 0.0f;
        float headJitterY = shakeAmp > 0.0f
                ? (float) Math.cos(ticks * 4.3f) * Math.min(0.32f, shakeAmp * 0.80f)
                : 0.0f;
        float headJitterZ = shakeAmp > 0.0f
                ? (float) Math.sin(ticks * 5.9f) * Math.min(0.26f, shakeAmp * 0.65f)
                : 0.0f;

        String mob = ClientMorphState.mobPath();
        BodySwapPlan swapPlan = ClientMorphState.bodySwapPlan();
        MorphProportionMath.TargetProportions targetProps = ClientMorphState.isTransforming()
                ? (isCustomAvatar
                        ? ClientAvatarMorphController.activeTargetProportions()
                        : ClientMobModelMorpher.getProportions(ClientMorphState.mobId(), ClientMorphState.targetBaby(), ClientMorphState.targetVariant()))
                : MorphProportionMath.TargetProportions.IDENTITY;
        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarAlignmentOffset avatarAlignOffset =
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarAlignmentOffset.ZERO;
        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarLeftLegFit =
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarRightLegFit =
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarTorsoFit =
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
        dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit avatarHeadFit =
                dev.biosplice.domain.rig.FiguraStagedAnimationPlan.PartEnvelopeFit.IDENTITY;
        float avatarTorsoAlignP = 0.0f;
        float avatarHeadAlignP = 0.0f;
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.AvatarCarveVolumes avatarCarveVolumes =
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY;
        if (targetProps.valid() && isCustomAvatar) {
            dev.biosplice.morph.StageProgresses stageProgresses = ClientMorphState.stageProgresses();
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.AvatarVisualGeometry avatarGeom =
                    ClientAvatarMorphController.activeVisualGeometry();
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionHierarchyGates avatarGates =
                    ClientAvatarMorphController.activeRegionHierarchyGates();
            avatarCarveVolumes = ClientAvatarMorphController.activeCarveVolumes();
            avatarAlignOffset = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeAvatarAlignmentOffset(
                    stageProgresses,
                    avatarGeom,
                    targetProps,
                    swapPlan.allowsPreHeadTorsoBlend()
            );
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase leftLegPhase =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                            BodyRegion.LEFT_LEG,
                            stageProgresses,
                            avatarGeom,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            avatarGates
                    );
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase rightLegPhase =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                            BodyRegion.RIGHT_LEG,
                            stageProgresses,
                            avatarGeom,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            avatarGates
                    );
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase torsoSubPhase =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                            BodyRegion.TORSO,
                            stageProgresses,
                            avatarGeom,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            avatarGates
                    );
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase headSubPhase =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                            BodyRegion.HEAD,
                            stageProgresses,
                            avatarGeom,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            avatarGates
                    );
            avatarTorsoAlignP = torsoSubPhase.junctionAlignProgress();
            avatarHeadAlignP = headSubPhase.junctionAlignProgress();
            avatarLeftLegFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                    BodyRegion.LEFT_LEG,
                    leftLegPhase,
                    avatarCarveVolumes.leftLeg(),
                    self.leftLeg.x / 16.0f,
                    self.leftLeg.y / 16.0f,
                    self.leftLeg.z / 16.0f,
                    targetProps.legX(),
                    targetProps.legY(),
                    targetProps.legZ()
            );
            avatarRightLegFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                    BodyRegion.RIGHT_LEG,
                    rightLegPhase,
                    avatarCarveVolumes.rightLeg(),
                    self.rightLeg.x / 16.0f,
                    self.rightLeg.y / 16.0f,
                    self.rightLeg.z / 16.0f,
                    targetProps.legX(),
                    targetProps.legY(),
                    targetProps.legZ()
            );
            avatarTorsoFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                    BodyRegion.TORSO,
                    torsoSubPhase,
                    avatarCarveVolumes.torso(),
                    self.body.x / 16.0f,
                    self.body.y / 16.0f + avatarAlignOffset.bodyDyBlocks(),
                    self.body.z / 16.0f,
                    targetProps.torsoX(),
                    targetProps.torsoY(),
                    targetProps.torsoZ()
            );
            avatarHeadFit = dev.biosplice.domain.rig.FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                    BodyRegion.HEAD,
                    headSubPhase,
                    avatarCarveVolumes.head(),
                    self.head.x / 16.0f,
                    self.head.y / 16.0f + avatarAlignOffset.headDyBlocks(),
                    self.head.z / 16.0f,
                    targetProps.headX(),
                    targetProps.headY(),
                    targetProps.headZ()
            );
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase leftArmPhase =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                            BodyRegion.LEFT_ARM,
                            stageProgresses,
                            avatarGeom,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            avatarGates
                    );
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionMorphSubPhase rightArmPhase =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                            BodyRegion.RIGHT_ARM,
                            stageProgresses,
                            avatarGeom,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            avatarGates
                    );
            float armScaleP = leftArmPhase.envelopeScaleProgress();
            if (armScaleP > 0.005f && targetProps.hasArmOrWingParts()) {
                float ax = MorphProportionMath.lerpScale(targetProps.armX(), armScaleP);
                float ay = MorphProportionMath.lerpScale(targetProps.armY(), armScaleP);
                float az = MorphProportionMath.lerpScale(targetProps.armZ(), armScaleP);
                self.rightArm.xScale = ax;
                self.rightArm.yScale = ay;
                self.rightArm.zScale = az;
                self.leftArm.xScale = ax;
                self.leftArm.yScale = ay;
                self.leftArm.zScale = az;
            } else if (armScaleP > 0.005f) {
                float shrink = Math.max(0.08f, 1.0f - 0.92f * armScaleP);
                self.rightArm.xScale = shrink;
                self.rightArm.yScale = shrink;
                self.rightArm.zScale = shrink;
                self.leftArm.xScale = shrink;
                self.leftArm.yScale = shrink;
                self.leftArm.zScale = shrink;
            }
            dev.biosplice.domain.avatar.PartRegionMask avatarMapped =
                    ClientAvatarMorphController.activeMappedCoreRegions();
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.CoreRegionOwners coreOwners =
                    dev.biosplice.domain.rig.FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                            avatarMapped,
                            stageProgresses,
                            avatarGeom,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            avatarGates,
                            avatarCarveVolumes
                    );
            applyRegionOwnerVisibility(self.leftArm, self.leftSleeve, coreOwners.leftArm());
            applyRegionOwnerVisibility(self.rightArm, self.rightSleeve, coreOwners.rightArm());
            if (targetProps.hasLegParts()) {
                self.leftLeg.xScale = avatarLeftLegFit.xScale();
                self.leftLeg.yScale = avatarLeftLegFit.yScale();
                self.leftLeg.zScale = avatarLeftLegFit.zScale();
                self.rightLeg.xScale = avatarRightLegFit.xScale();
                self.rightLeg.yScale = avatarRightLegFit.yScale();
                self.rightLeg.zScale = avatarRightLegFit.zScale();
            }
            applyRegionOwnerVisibility(self.leftLeg, self.leftPants, coreOwners.leftLeg());
            applyRegionOwnerVisibility(self.rightLeg, self.rightPants, coreOwners.rightLeg());
            if (torsoSubPhase.envelopeScaleProgress() > 0.005f) {
                self.body.xScale = avatarTorsoFit.xScale();
                self.body.yScale = avatarTorsoFit.yScale();
                self.body.zScale = avatarTorsoFit.zScale();
            }
            applyRegionOwnerVisibility(self.body, self.jacket, coreOwners.torso());
            if (headSubPhase.envelopeScaleProgress() > 0.005f && targetProps.hasHeadParts()) {
                self.head.xScale = avatarHeadFit.xScale();
                self.head.yScale = avatarHeadFit.yScale();
                self.head.zScale = avatarHeadFit.zScale();
            }
            applyRegionOwnerVisibility(self.head, self.hat, coreOwners.head());
        } else if (targetProps.valid()) {
            float limbsP = ClientMorphState.limbsProgress();
            float torsoP = ClientMorphState.torsoProgress();
            float limbGeomP = MorphProportionMath.limbGeometryProgress(limbsP, torsoP, targetProps.hasSwappableTorso());
            boolean isQuadTarget = swapPlan.anatomy().isQuadruped();
            if (limbGeomP > 0.01f) {
                if (targetProps.hasArmOrWingParts()) {
                    float ax = MorphProportionMath.lerpScale(targetProps.armX(), limbGeomP);
                    float ay = MorphProportionMath.lerpScale(targetProps.armY(), limbGeomP);
                    float az = MorphProportionMath.lerpScale(targetProps.armZ(), limbGeomP);
                    self.rightArm.xScale = ax;
                    self.rightArm.yScale = ay;
                    self.rightArm.zScale = az;
                    self.leftArm.xScale = ax;
                    self.leftArm.yScale = ay;
                    self.leftArm.zScale = az;
                } else if (targetProps.hasLegParts() && isQuadTarget) {
                    float ax = MorphProportionMath.lerpScale(targetProps.legX(), limbGeomP);
                    float ay = MorphProportionMath.lerpScale(targetProps.legY(), limbGeomP);
                    float az = MorphProportionMath.lerpScale(targetProps.legZ(), limbGeomP);
                    self.rightArm.xScale = ax;
                    self.rightArm.yScale = ay;
                    self.rightArm.zScale = az;
                    self.leftArm.xScale = ax;
                    self.leftArm.yScale = ay;
                    self.leftArm.zScale = az;
                } else if (targetProps.hasLegParts()) {
                    float shrink = Math.max(0.18f, 1.0f - 0.82f * limbGeomP);
                    self.rightArm.xScale = shrink;
                    self.rightArm.yScale = shrink;
                    self.rightArm.zScale = shrink;
                    self.leftArm.xScale = shrink;
                    self.leftArm.yScale = shrink;
                    self.leftArm.zScale = shrink;
                }
                if (targetProps.hasLegParts()) {
                    float lx = MorphProportionMath.lerpScale(targetProps.legX(), limbGeomP);
                    float ly = MorphProportionMath.lerpScale(targetProps.legY(), limbGeomP);
                    float lz = MorphProportionMath.lerpScale(targetProps.legZ(), limbGeomP);
                    self.rightLeg.xScale = lx;
                    self.rightLeg.yScale = ly;
                    self.rightLeg.zScale = lz;
                    self.leftLeg.xScale = lx;
                    self.leftLeg.yScale = ly;
                    self.leftLeg.zScale = lz;
                }
            }
            dev.biosplice.morph.TorsoEnvelopePlan.InfusionPhase torsoPhase =
                    dev.biosplice.morph.TorsoEnvelopePlan.evaluate(
                            torsoP,
                            targetProps.hasSwappableTorso(),
                            targetProps.hasCoreTorso(),
                            swapPlan.allowsPreHeadTorsoBlend()
                    );
            float torsoGeomP = torsoPhase.playerScaleProgress();
            if (torsoGeomP > 0.005f) {
                float envShrink = torsoPhase.playerEnvelopeShrink();
                self.body.xScale = MorphProportionMath.lerpScale(targetProps.torsoX(), torsoGeomP) * envShrink;
                self.body.yScale = MorphProportionMath.lerpScale(targetProps.torsoY(), torsoGeomP) * envShrink;
                self.body.zScale = MorphProportionMath.lerpScale(targetProps.torsoZ(), torsoGeomP) * envShrink;
            }
            float headScaleP = swapPlan.headScaleProgress().value();
            if (headScaleP > 0.01f && targetProps.hasHeadParts()) {
                float headEnvShrink = MorphProportionMath.headEnvelopeShrink(MorphProportionMath.swapFactor(ClientMorphState.headProgress()));
                self.head.xScale = MorphProportionMath.lerpScale(targetProps.headX(), headScaleP) * headEnvShrink;
                self.head.yScale = MorphProportionMath.lerpScale(targetProps.headY(), headScaleP) * headEnvShrink;
                self.head.zScale = MorphProportionMath.lerpScale(targetProps.headZ(), headScaleP) * headEnvShrink;
            }
        }
        if (swapPlan.hidePlayerArms()) {
            self.rightArm.visible = false;
            self.leftArm.visible = false;
            self.rightSleeve.visible = false;
            self.leftSleeve.visible = false;
        }
        if (swapPlan.hidePlayerLegs()) {
            self.rightLeg.visible = false;
            self.leftLeg.visible = false;
            self.rightPants.visible = false;
            self.leftPants.visible = false;
        }
        if (swapPlan.hidePlayerTorso()) {
            self.body.visible = false;
            self.jacket.visible = false;
        }
        if (swapPlan.hidePlayerHead()) {
            self.head.visible = false;
            self.hat.visible = false;
        }
        if (!targetProps.valid()) {
            if ("enderman".equals(mob) && g > 0.02f) {
            float thin = 1.0f - 0.38f * g;
            float tall = 1.0f + 0.72f * g;
            self.rightArm.xScale = thin;
            self.rightArm.yScale = tall;
            self.rightArm.zScale = thin;
            self.leftArm.xScale = thin;
            self.leftArm.yScale = tall;
            self.leftArm.zScale = thin;
            self.rightLeg.xScale = thin;
            self.rightLeg.yScale = tall;
            self.rightLeg.zScale = thin;
            self.leftLeg.xScale = thin;
            self.leftLeg.yScale = tall;
            self.leftLeg.zScale = thin;
            self.body.xScale = 1.0f - 0.18f * g;
            self.body.yScale = 1.0f + 0.35f * g;
            self.body.zScale = 1.0f - 0.18f * g;
            self.head.xScale = 1.0f - 0.10f * g;
            self.head.yScale = 1.0f - 0.05f * g;
            self.head.zScale = 1.0f - 0.10f * g;
        } else if ("frog".equals(mob) && g > 0.02f) {
            self.body.xScale = 1.0f + 0.42f * g;
            self.body.yScale = 1.0f - 0.42f * g;
            self.body.zScale = 1.0f + 0.40f * g;
            self.head.xScale = 1.0f + 0.25f * g;
            self.head.yScale = 1.0f - 0.22f * g;
            self.head.zScale = 1.0f + 0.15f * g;
            float squatLeg = 1.0f - 0.30f * g;
            self.rightLeg.yScale = squatLeg;
            self.leftLeg.yScale = squatLeg;
            self.rightArm.yScale = 1.0f - 0.22f * g;
            self.leftArm.yScale = 1.0f - 0.22f * g;
        } else if (("spider".equals(mob) || "cave_spider".equals(mob)) && g > 0.02f) {
            self.body.xScale = 1.0f + 0.36f * g;
            self.body.yScale = 1.0f - 0.35f * g;
            self.body.zScale = 1.0f + 0.55f * g;
            self.head.xScale = 1.0f + 0.12f * g;
            self.head.yScale = 1.0f - 0.18f * g;
            float limbShrink = 1.0f - 0.35f * g;
            self.rightArm.xScale = limbShrink;
            self.rightArm.yScale = limbShrink;
            self.rightArm.zScale = limbShrink;
            self.leftArm.xScale = limbShrink;
            self.leftArm.yScale = limbShrink;
            self.leftArm.zScale = limbShrink;
            self.rightLeg.yScale = 1.0f - 0.28f * g;
            self.leftLeg.yScale = 1.0f - 0.28f * g;
        } else if (("horse".equals(mob) || "donkey".equals(mob) || "camel".equals(mob) || "cow".equals(mob)) && g > 0.02f) {
            boolean baby = ClientMorphState.targetBaby();
            float legTall = baby ? (1.0f - 0.18f * g) : (1.0f + 0.42f * g);
            float legThick = baby ? (1.0f - 0.05f * g) : (1.0f + 0.12f * g);
            self.body.xScale = 1.0f + (baby ? 0.10f : 0.22f) * g;
            self.body.yScale = 1.0f + (baby ? -0.10f : 0.20f) * g;
            self.body.zScale = 1.0f + (baby ? 0.18f : 0.38f) * g;
            if (baby) {
                self.head.xScale = 1.0f + 0.24f * g;
                self.head.yScale = 1.0f + 0.24f * g;
                self.head.zScale = 1.0f + 0.30f * g;
            } else {
                self.head.zScale = 1.0f + 0.32f * g;
            }
            self.rightArm.xScale = legThick;
            self.rightArm.yScale = legTall;
            self.rightArm.zScale = legThick;
            self.leftArm.xScale = legThick;
            self.leftArm.yScale = legTall;
            self.leftArm.zScale = legThick;
            self.rightLeg.xScale = legThick;
            self.rightLeg.yScale = legTall;
            self.rightLeg.zScale = legThick;
            self.leftLeg.xScale = legThick;
            self.leftLeg.yScale = legTall;
            self.leftLeg.zScale = legThick;
        } else if (("wolf".equals(mob) || "fox".equals(mob) || "cat".equals(mob)) && g > 0.02f) {
            self.body.xScale = 1.0f - 0.08f * g;
            self.body.yScale = 1.0f - 0.12f * g;
            self.body.zScale = 1.0f + 0.28f * g;
            self.head.xScale = 1.0f - 0.12f * g;
            self.head.yScale = 1.0f - 0.12f * g;
            self.head.zScale = 1.0f + 0.14f * g;
            float sleek = 1.0f - 0.18f * g;
            self.rightArm.yScale = sleek;
            self.leftArm.yScale = sleek;
            self.rightLeg.yScale = sleek;
            self.leftLeg.yScale = sleek;
        } else if ("dolphin".equals(mob) && g > 0.02f) {
            self.body.xScale = 1.0f - 0.10f * g;
            self.body.yScale = 1.0f + 0.26f * g;
            self.body.zScale = 1.0f + 0.24f * g;
            self.head.zScale = 1.0f + 0.28f * g;
            self.rightArm.xScale = 1.0f - 0.45f * g;
            self.rightArm.yScale = 1.0f - 0.25f * g;
            self.leftArm.xScale = 1.0f - 0.45f * g;
            self.leftArm.yScale = 1.0f - 0.25f * g;
            self.rightLeg.xScale = 1.0f - 0.20f * g;
            self.leftLeg.xScale = 1.0f - 0.20f * g;
        } else if ("salmon".equals(mob) && g > 0.02f) {
            self.body.xScale = 1.0f - 0.44f * g;
            self.body.yScale = 1.0f + 0.28f * g;
            self.body.zScale = 1.0f + 0.16f * g;
            self.head.xScale = 1.0f - 0.36f * g;
            self.head.yScale = 1.0f - 0.16f * g;
            self.head.zScale = 1.0f + 0.30f * g;
            self.rightArm.xScale = 1.0f - 0.56f * g;
            self.rightArm.yScale = 1.0f - 0.42f * g;
            self.rightArm.zScale = 1.0f - 0.36f * g;
            self.leftArm.xScale = 1.0f - 0.56f * g;
            self.leftArm.yScale = 1.0f - 0.42f * g;
            self.leftArm.zScale = 1.0f - 0.36f * g;
            self.rightLeg.xScale = 1.0f - 0.38f * g;
            self.rightLeg.zScale = 1.0f - 0.25f * g;
            self.leftLeg.xScale = 1.0f - 0.38f * g;
            self.leftLeg.zScale = 1.0f - 0.25f * g;
        } else if (CubeMobKind.isCubeMob(mob)) {
            CubeMorphGeometry.PlayerCubeBodyPose cubeBody = CubeMorphGeometry.evaluatePlayerBody(
                    ClientMorphState.torsoProgress(),
                    ClientMorphState.headProgress(),
                    ticks
            );
            if (cubeBody.active()) {
                self.body.xScale = cubeBody.bodyXScale();
                self.body.yScale = cubeBody.bodyYScale();
                self.body.zScale = cubeBody.bodyZScale();
                self.body.y += cubeBody.bodyDropPx();
                self.jacket.y = self.body.y;
                self.head.y += cubeBody.headDropPx();
                self.hat.y = self.head.y;
                if (cubeBody.hideBody()) {
                    self.body.visible = false;
                    self.jacket.visible = false;
                }
            }
        }
        }

        if (!targetProps.valid() && ClientMorphState.isWingedTarget() && g > 0.02f) {
            float armRemain = Math.max(0.05f, 1.0f - g * 0.95f);
            self.rightArm.xScale = armRemain;
            self.rightArm.yScale = armRemain;
            self.rightArm.zScale = armRemain;
            self.leftArm.xScale = armRemain;
            self.leftArm.yScale = armRemain;
            self.leftArm.zScale = armRemain;
            self.body.xScale = 1.0f - 0.25f * g;
            self.body.yScale = 1.0f - 0.38f * g;
            self.body.zScale = 1.0f - 0.18f * g;
            float legShort = 1.0f - 0.42f * g;
            self.rightLeg.yScale = legShort;
            self.leftLeg.yScale = legShort;
        }

        self.rightSleeve.xScale = self.rightArm.xScale;
        self.rightSleeve.yScale = self.rightArm.yScale;
        self.rightSleeve.zScale = self.rightArm.zScale;
        self.leftSleeve.xScale = self.leftArm.xScale;
        self.leftSleeve.yScale = self.leftArm.yScale;
        self.leftSleeve.zScale = self.leftArm.zScale;
        self.rightPants.xScale = self.rightLeg.xScale;
        self.rightPants.yScale = self.rightLeg.yScale;
        self.rightPants.zScale = self.rightLeg.zScale;
        self.leftPants.xScale = self.leftLeg.xScale;
        self.leftPants.yScale = self.leftLeg.yScale;
        self.leftPants.zScale = self.leftLeg.zScale;
        self.jacket.xScale = self.body.xScale;
        self.jacket.yScale = self.body.yScale;
        self.jacket.zScale = self.body.zScale;
        self.hat.xScale = self.head.xScale;
        self.hat.yScale = self.head.yScale;
        self.hat.zScale = self.head.zScale;

        float targetHeadPitch = (!isCustomAvatar && targetProps.valid())
                ? ClientMobModelMorpher.getHeadProfile(
                        ClientMorphState.mobId(),
                        ClientMorphState.targetBaby(),
                        ClientMorphState.targetVariant()
                ).blendedPitchRad(ClientMorphState.headProgress())
                : 0.0f;

        if ("dolphin".equals(mob) && spineP > 0.02f) {
            float swimWave = (float) Math.sin(ticks * 0.32f) * 0.24f * spineP;
            self.body.xRot = 0.22f * spineP;
            self.jacket.xRot = self.body.xRot;
            self.head.xRot = -(float) Math.toRadians(76.0) * spineP;
            self.head.yRot = 0.0f;
            self.hat.xRot = self.head.xRot;
            self.hat.yRot = 0.0f;
            self.rightArm.zRot = 0.65f * spineP + 1.48f * r * (1.0f - spineP);
            self.leftArm.zRot = -0.65f * spineP - 1.48f * r * (1.0f - spineP);
            self.rightArm.xRot = 0.35f * spineP;
            self.leftArm.xRot = 0.35f * spineP;
            self.rightLeg.zRot = -0.06f * spineP;
            self.leftLeg.zRot = 0.06f * spineP;
            self.rightLeg.xRot = 0.14f * spineP + swimWave;
            self.leftLeg.xRot = 0.14f * spineP + swimWave;
        } else if ("salmon".equals(mob) && spineP > 0.02f) {
            float sideWave = (float) Math.sin(ticks * 0.42f) * 0.24f * spineP;
            self.body.xRot = 0.22f * spineP;
            self.body.zRot = sideWave * 0.18f;
            self.jacket.xRot = self.body.xRot;
            self.jacket.zRot = self.body.zRot;
            self.head.xRot = -(float) Math.toRadians(76.0) * spineP;
            self.head.yRot = -sideWave * 0.25f;
            self.hat.xRot = self.head.xRot;
            self.hat.yRot = self.head.yRot;
            self.rightArm.zRot = 0.55f * spineP + 1.48f * r * (1.0f - spineP);
            self.leftArm.zRot = -0.55f * spineP - 1.48f * r * (1.0f - spineP);
            self.rightArm.xRot = 0.35f * spineP;
            self.leftArm.xRot = 0.35f * spineP;
            self.rightLeg.zRot = -0.08f * spineP + sideWave;
            self.leftLeg.zRot = 0.08f * spineP + sideWave;
            self.rightLeg.xRot = 0.12f * spineP;
            self.leftLeg.xRot = 0.12f * spineP;
        } else if (quad > 0.02f) {
            float gait = (float) Math.sin(ticks * 0.35f) * 0.38f * quad;
            float spinePitch = ("spider".equals(mob) || "cave_spider".equals(mob)) ? 0.35f * quad : 0.22f * quad;
            self.body.xRot = spinePitch;
            self.jacket.xRot = spinePitch;
            self.head.xRot = -(float) Math.toRadians(76.0) * quad + targetHeadPitch;
            self.head.yRot = 0.0f;
            self.hat.xRot = self.head.xRot;
            self.hat.yRot = 0.0f;

            float tArmZ = 1.48f * r * (1.0f - quad);
            float frogSplay = "frog".equals(mob) ? 0.48f * quad : 0.14f * quad;
            self.rightArm.zRot = tArmZ + frogSplay;
            self.leftArm.zRot = -tArmZ - frogSplay;
            self.rightArm.xRot = (-0.22f * r * (1.0f - quad)) + (-1.45f * quad + gait);
            self.leftArm.xRot = (-0.22f * r * (1.0f - quad)) + (-1.45f * quad - gait);
            self.rightArm.yRot = 0.0f;
            self.leftArm.yRot = 0.0f;

            float legSplay = "frog".equals(mob) ? 0.58f * quad : 0.10f * quad;
            self.rightLeg.zRot = 0.18f * r * (1.0f - quad) + legSplay;
            self.leftLeg.zRot = -0.18f * r * (1.0f - quad) - legSplay;
            self.rightLeg.xRot = (0.12f * r * (1.0f - quad)) + (-1.25f * quad - gait);
            self.leftLeg.xRot = (0.12f * r * (1.0f - quad)) + (-1.25f * quad + gait);
        } else {
            float horizontalHeadPitch = (ClientMorphState.hasHorizontalSpineTarget() && spineP > 0.02f)
                    ? -(float) Math.toRadians(76.0) * spineP
                    : 0.0f;
            self.head.xRot = horizontalHeadPitch + targetHeadPitch;
            self.head.yRot = 0.0f;
            self.hat.xRot = self.head.xRot;
            self.hat.yRot = 0.0f;

            float baseRightZ = 1.48f * r * (1.0f - (ClientMorphState.isWingedTarget() ? g * 0.85f : 0.0f));
            float baseLeftZ = -baseRightZ;
            float baseX = -0.22f * r;
            float armBlend = (targetProps.valid() && targetProps.hasArmOrWingParts() && !swapPlan.anatomy().isArmless())
                    ? (isCustomAvatar
                            ? dev.biosplice.domain.rig.FiguraStagedAnimationPlan.evaluateAvatarArmPoseBlend(
                                    ClientMorphState.stageProgresses(),
                                    ClientAvatarMorphController.activeRegionHierarchyGates()
                            )
                            : MorphProportionMath.armPoseTransitionProgress(ClientMorphState.limbsProgress(), ClientMorphState.torsoProgress()))
                    : 0.0f;
            if (armBlend > 0.001f) {
                dev.biosplice.morph.ArmPoseArchetype.ArmEulerPose goal = targetProps.armPoseArchetype().targetArmPose();
                self.rightArm.xRot = baseX + (goal.rightXRot() - baseX) * armBlend;
                self.rightArm.yRot = goal.rightYRot() * armBlend;
                self.rightArm.zRot = baseRightZ + (goal.rightZRot() - baseRightZ) * armBlend + tremor;
                self.leftArm.xRot = baseX + (goal.leftXRot() - baseX) * armBlend;
                self.leftArm.yRot = goal.leftYRot() * armBlend;
                self.leftArm.zRot = baseLeftZ + (goal.leftZRot() - baseLeftZ) * armBlend - tremor;
            } else {
                self.rightArm.zRot = baseRightZ + tremor;
                self.leftArm.zRot = baseLeftZ - tremor;
                self.rightArm.xRot = baseX;
                self.leftArm.xRot = baseX;
                self.rightArm.yRot = 0.0f;
                self.leftArm.yRot = 0.0f;
            }

            float rightLegKeep = 1.0f - avatarRightLegFit.rotStraighten();
            float leftLegKeep = 1.0f - avatarLeftLegFit.rotStraighten();
            self.rightLeg.zRot = 0.18f * r * rightLegKeep;
            self.leftLeg.zRot = -0.18f * r * leftLegKeep;
            self.rightLeg.xRot = (0.12f * r - tremor * 0.5f) * rightLegKeep;
            self.leftLeg.xRot = (0.12f * r + tremor * 0.5f) * leftLegKeep;
        }

        if (shakeAmp > 0.0f) {
            self.body.zRot += torsoJitterZ;
            self.jacket.zRot = self.body.zRot;
            self.head.yRot += headJitterY;
            self.head.zRot += headJitterZ;
            self.hat.yRot = self.head.yRot;
            self.hat.zRot = self.head.zRot;
            if (quad > 0.02f || "dolphin".equals(mob) || "salmon".equals(mob)) {
                self.rightArm.zRot += tremor * 0.7f;
                self.leftArm.zRot -= tremor * 0.7f;
                self.rightLeg.xRot -= tremor * 0.6f;
                self.leftLeg.xRot += tremor * 0.6f;
            }
        }

        self.rightSleeve.zRot = self.rightArm.zRot;
        self.leftSleeve.zRot = self.leftArm.zRot;
        self.rightSleeve.xRot = self.rightArm.xRot;
        self.leftSleeve.xRot = self.leftArm.xRot;
        self.rightSleeve.yRot = self.rightArm.yRot;
        self.leftSleeve.yRot = self.leftArm.yRot;
        self.rightPants.zRot = self.rightLeg.zRot;
        self.leftPants.zRot = self.leftLeg.zRot;
        self.rightPants.xRot = self.rightLeg.xRot;
        self.leftPants.xRot = self.leftLeg.xRot;

        boolean deferAvatarPass1 = isCustomAvatar && ClientAvatarMorphController.isInLayerAndAvatarSetup();
        if (!deferAvatarPass1 && isCustomAvatar && targetProps.valid()) {
            float bodyDyPx = avatarAlignOffset.bodyDyBlocks() * 16.0f;
            float headDyPx = avatarAlignOffset.headDyBlocks() * 16.0f;
            float bodyShiftX = avatarTorsoFit.dxBlocks() * 16.0f;
            float bodyShiftY = bodyDyPx + avatarTorsoFit.dyBlocks() * 16.0f;
            float bodyShiftZ = avatarTorsoFit.dzBlocks() * 16.0f;
            if (Math.abs(bodyShiftX) > 0.01f || Math.abs(bodyShiftY) > 0.01f || Math.abs(bodyShiftZ) > 0.01f) {
                self.body.x += bodyShiftX;
                self.body.y += bodyShiftY;
                self.body.z += bodyShiftZ;
                self.jacket.x = self.body.x;
                self.jacket.y = self.body.y;
                self.jacket.z = self.body.z;
            }
            if (Math.abs(bodyDyPx) > 0.01f) {
                self.rightArm.y += bodyDyPx;
                self.leftArm.y += bodyDyPx;
                self.rightSleeve.y = self.rightArm.y;
                self.leftSleeve.y = self.leftArm.y;
            }
            boolean hasLeftLegGrid = avatarCarveVolumes.leftLeg() instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid;
            boolean hasRightLegGrid = avatarCarveVolumes.rightLeg() instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid;
            if (hasLeftLegGrid) {
                self.leftLeg.x += avatarLeftLegFit.dxBlocks() * 16.0f;
                self.leftLeg.y += avatarLeftLegFit.dyBlocks() * 16.0f;
                self.leftLeg.z += avatarLeftLegFit.dzBlocks() * 16.0f;
            } else if (Math.abs(bodyDyPx) > 0.01f) {
                self.leftLeg.y += bodyDyPx;
            }
            self.leftPants.x = self.leftLeg.x;
            self.leftPants.y = self.leftLeg.y;
            self.leftPants.z = self.leftLeg.z;
            if (hasRightLegGrid) {
                self.rightLeg.x += avatarRightLegFit.dxBlocks() * 16.0f;
                self.rightLeg.y += avatarRightLegFit.dyBlocks() * 16.0f;
                self.rightLeg.z += avatarRightLegFit.dzBlocks() * 16.0f;
            } else if (Math.abs(bodyDyPx) > 0.01f) {
                self.rightLeg.y += bodyDyPx;
            }
            self.rightPants.x = self.rightLeg.x;
            self.rightPants.y = self.rightLeg.y;
            self.rightPants.z = self.rightLeg.z;
            float torsoHeadX = bodyShiftX;
            float torsoHeadY = bodyShiftY;
            float torsoHeadZ = bodyShiftZ;
            if (avatarTorsoAlignP > 0.005f
                    && avatarCarveVolumes.head() instanceof dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid headGrid) {
                float neckTargetX = ((headGrid.minX() + headGrid.maxX()) * 0.5f) * 16.0f - self.head.x;
                float neckTargetY = headGrid.maxY() * 16.0f - self.head.y;
                float neckTargetZ = ((headGrid.minZ() + headGrid.maxZ()) * 0.5f) * 16.0f - self.head.z;
                torsoHeadX += (neckTargetX - torsoHeadX) * avatarTorsoAlignP;
                torsoHeadY += (neckTargetY - torsoHeadY) * avatarTorsoAlignP;
                torsoHeadZ += (neckTargetZ - torsoHeadZ) * avatarTorsoAlignP;
            }
            float headBaseX = torsoHeadX * (1.0f - avatarHeadAlignP);
            float headBaseY = torsoHeadY * (1.0f - avatarHeadAlignP) + headDyPx * avatarHeadAlignP;
            float headBaseZ = torsoHeadZ * (1.0f - avatarHeadAlignP);
            float headShiftX = headBaseX + avatarHeadFit.dxBlocks() * 16.0f;
            float headShiftY = headBaseY + avatarHeadFit.dyBlocks() * 16.0f;
            float headShiftZ = headBaseZ + avatarHeadFit.dzBlocks() * 16.0f;
            if (Math.abs(headShiftX) > 0.01f || Math.abs(headShiftY) > 0.01f || Math.abs(headShiftZ) > 0.01f) {
                self.head.x += headShiftX;
                self.head.y += headShiftY;
                self.head.z += headShiftZ;
                self.hat.x = self.head.x;
                self.hat.y = self.head.y;
                self.hat.z = self.head.z;
            }
        }
        if (!deferAvatarPass1 && !isCustomAvatar && targetProps.hasSwappableTorso() && targetProps.hasCoreTorso()) {
            dev.biosplice.morph.TorsoEnvelopePlan.InfusionPhase alignPhase =
                    dev.biosplice.morph.TorsoEnvelopePlan.evaluate(
                            ClientMorphState.torsoProgress(),
                            true,
                            true,
                            swapPlan.allowsPreHeadTorsoBlend()
                    );
            float torsoAlign = alignPhase.playerAlignProgress();
            if (torsoAlign > 0.005f) {
                boolean hasSpineTilt = ClientMorphState.hasHorizontalSpineTarget() && spineP > 0.02f;
                boolean hasBabyScale = ClientMorphState.targetBaby() && ClientMorphState.babyScaleProgress() > 0.02f;
                float babyP = ClientMorphState.babyScaleProgress();
                float visualFit = ClientMorphState.visualHitboxFitScale();
                float combinedAvatarScale = (hasBabyScale ? (1.0f - 0.50f * babyP) : 1.0f) * visualFit;
                Matrix4f modelToUpright = ClientMobModelMorpher.buildModelToUprightMatrix(hasSpineTilt, spineP, combinedAvatarScale);
                float[] targetTorso = ClientMobModelMorpher.targetTorsoCenterUpright(targetProps, ClientMorphState.targetBaby(), babyP, visualFit);
                Vector4f desiredModel = BIOSPLICE$SCRATCH_DESIRED.set(targetTorso[0], targetTorso[1], targetTorso[2], 1.0f);
                modelToUpright.invert(BIOSPLICE$SCRATCH_INV).transform(desiredModel);
                Vector3f localOffset = BIOSPLICE$SCRATCH_LOCAL.set(0.0f, 0.375f * self.body.yScale, 0.0f);
                localOffset.rotate(BIOSPLICE$SCRATCH_QUAT.rotationZYX(self.body.zRot, self.body.yRot, self.body.xRot));
                float dx = ((desiredModel.x - localOffset.x) * 16.0f - self.body.x) * torsoAlign;
                float dy = ((desiredModel.y - localOffset.y) * 16.0f - self.body.y) * torsoAlign;
                float dz = ((desiredModel.z - localOffset.z) * 16.0f - self.body.z) * torsoAlign;
                self.body.x += dx;
                self.body.y += dy;
                self.body.z += dz;
                self.jacket.x = self.body.x;
                self.jacket.y = self.body.y;
                self.jacket.z = self.body.z;
                self.head.x += dx;
                self.head.y += dy;
                self.head.z += dz;
                self.hat.x = self.head.x;
                self.hat.y = self.head.y;
                self.hat.z = self.head.z;

                MorphProportionMath.LimbAttachmentOffsets limbOffsets =
                        MorphProportionMath.computeLimbAttachmentOffsets(self.body.xScale, self.body.yScale);
                Vector3f hipLocal = BIOSPLICE$SCRATCH_LOCAL.set(0.0f, limbOffsets.hipStretchY(), 0.0f);
                hipLocal.rotate(BIOSPLICE$SCRATCH_QUAT.rotationZYX(self.body.zRot, self.body.yRot, self.body.xRot));

                self.rightArm.x += dx - limbOffsets.armSpreadX();
                self.rightArm.y += dy;
                self.rightArm.z += dz;
                self.leftArm.x += dx + limbOffsets.armSpreadX();
                self.leftArm.y += dy;
                self.leftArm.z += dz;
                self.rightSleeve.x = self.rightArm.x;
                self.rightSleeve.y = self.rightArm.y;
                self.rightSleeve.z = self.rightArm.z;
                self.leftSleeve.x = self.leftArm.x;
                self.leftSleeve.y = self.leftArm.y;
                self.leftSleeve.z = self.leftArm.z;

                self.rightLeg.x += dx - limbOffsets.legSpreadX() + hipLocal.x;
                self.rightLeg.y += dy + hipLocal.y;
                self.rightLeg.z += dz + hipLocal.z;
                self.leftLeg.x += dx + limbOffsets.legSpreadX() + hipLocal.x;
                self.leftLeg.y += dy + hipLocal.y;
                self.leftLeg.z += dz + hipLocal.z;
                self.rightPants.x = self.rightLeg.x;
                self.rightPants.y = self.rightLeg.y;
                self.rightPants.z = self.rightLeg.z;
                self.leftPants.x = self.leftLeg.x;
                self.leftPants.y = self.leftLeg.y;
                self.leftPants.z = self.leftLeg.z;
            }
        }

        if (!deferAvatarPass1 && !isCustomAvatar && targetProps.hasSwappableHead()) {
            boolean hasSpineTilt = ClientMorphState.hasHorizontalSpineTarget() && spineP > 0.02f;
            float align = MorphProportionMath.headSocketAlignProgress(
                    ClientMorphState.torsoProgress(),
                    ClientMorphState.headProgress(),
                    targetProps.hasSwappableTorso()
            );
            if (align > 0.005f) {
                boolean hasBabyScale = ClientMorphState.targetBaby() && ClientMorphState.babyScaleProgress() > 0.02f;
                float babyP = ClientMorphState.babyScaleProgress();
                float visualFit = ClientMorphState.visualHitboxFitScale();
                float combinedAvatarScale = (hasBabyScale ? (1.0f - 0.50f * babyP) : 1.0f) * visualFit;
                Matrix4f modelToUpright = ClientMobModelMorpher.buildModelToUprightMatrix(hasSpineTilt, spineP, combinedAvatarScale);
                float[] targetHead = ClientMobModelMorpher.targetHeadCenterUpright(targetProps, ClientMorphState.targetBaby(), babyP, visualFit);
                if (hasSpineTilt && targetProps.hasSwappableTorso() && targetProps.hasCoreTorso()) {
                    float headFill = Math.max(0.0f, Math.min(1.0f, ClientMorphState.headProgress() / Math.max(0.05f, MorphProportionMath.SWAP_START)));
                    float deficit = (1.0f - headFill) * Math.max(0.0f, targetProps.headY() - self.head.yScale) * 0.25f * combinedAvatarScale;
                    if (deficit > 0.001f) {
                        float[] targetTorso = ClientMobModelMorpher.targetTorsoCenterUpright(targetProps, ClientMorphState.targetBaby(), babyP, visualFit);
                        float vx = targetTorso[0] - targetHead[0];
                        float vy = targetTorso[1] - targetHead[1];
                        float vz = targetTorso[2] - targetHead[2];
                        float vLen = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
                        if (vLen > 0.05f) {
                            float pull = Math.min(deficit, vLen * 0.35f);
                            targetHead = new float[]{
                                    targetHead[0] + (vx / vLen) * pull,
                                    targetHead[1] + (vy / vLen) * pull,
                                    targetHead[2] + (vz / vLen) * pull
                            };
                        }
                    }
                }
                Vector4f desiredModel = BIOSPLICE$SCRATCH_DESIRED.set(targetHead[0], targetHead[1], targetHead[2], 1.0f);
                modelToUpright.invert(BIOSPLICE$SCRATCH_INV).transform(desiredModel);
                Vector3f localOffset = BIOSPLICE$SCRATCH_LOCAL.set(0.0f, -0.25f * self.head.yScale, 0.0f);
                localOffset.rotate(BIOSPLICE$SCRATCH_QUAT.rotationZYX(self.head.zRot, self.head.yRot, self.head.xRot));
                float targetPx = (desiredModel.x - localOffset.x) * 16.0f;
                float targetPy = (desiredModel.y - localOffset.y) * 16.0f;
                float targetPz = (desiredModel.z - localOffset.z) * 16.0f;
                self.head.x += (targetPx - self.head.x) * align;
                self.head.y += (targetPy - self.head.y) * align;
                self.head.z += (targetPz - self.head.z) * align;
                self.hat.x = self.head.x;
                self.hat.y = self.head.y;
                self.hat.z = self.head.z;
            }
        }

        dev.biosplice.morph.PodTransformationFxPlan.ReflexTwitchSample twitch =
                dev.biosplice.morph.PodTransformationFxPlan.evaluateReflexTwitch(
                        ClientMorphState.phase(),
                        ClientMorphState.limbsProgress(),
                        ClientMorphState.torsoProgress(),
                        ClientMorphState.headProgress(),
                        ClientMorphState.elapsedTicks()
                );
        if (twitch.active()) {
            self.rightArm.xRot += twitch.handFlexRad();
            self.leftArm.xRot -= twitch.handFlexRad() * 0.85f;
            self.rightArm.zRot += twitch.appendageSpasmRad() * 0.35f;
            self.leftArm.zRot -= twitch.appendageSpasmRad() * 0.35f;
            self.head.zRot += twitch.headTiltRad();
            self.head.yRot += twitch.headTiltRad() * 0.45f;
            self.rightSleeve.xRot = self.rightArm.xRot;
            self.rightSleeve.zRot = self.rightArm.zRot;
            self.leftSleeve.xRot = self.leftArm.xRot;
            self.leftSleeve.zRot = self.leftArm.zRot;
            self.hat.zRot = self.head.zRot;
            self.hat.yRot = self.head.yRot;
        }

        float strip = ClientMorphState.isTransforming()
                ? 1.0f
                : Math.max(0.0f, Math.min(1.0f, (r - 0.70f) / 0.30f));
        if (strip >= 0.85f) {
            self.hat.visible = false;
            self.jacket.visible = false;
            self.leftSleeve.visible = false;
            self.rightSleeve.visible = false;
            self.leftPants.visible = false;
            self.rightPants.visible = false;
        } else if (strip > 0.02f) {
            float keep = 1.0f - strip;
            self.hat.xScale *= keep;
            self.hat.yScale *= keep;
            self.hat.zScale *= keep;
            self.jacket.xScale *= keep;
            self.jacket.yScale *= keep;
            self.jacket.zScale *= keep;
            self.leftSleeve.xScale *= keep;
            self.leftSleeve.yScale *= keep;
            self.leftSleeve.zScale *= keep;
            self.rightSleeve.xScale *= keep;
            self.rightSleeve.yScale *= keep;
            self.rightSleeve.zScale *= keep;
            self.leftPants.xScale *= keep;
            self.leftPants.yScale *= keep;
            self.leftPants.zScale *= keep;
            self.rightPants.xScale *= keep;
            self.rightPants.yScale *= keep;
            self.rightPants.zScale *= keep;
        }
    }

    private static void applyRegionOwnerVisibility(
            net.minecraft.client.model.geom.ModelPart inner,
            net.minecraft.client.model.geom.ModelPart outer,
            dev.biosplice.domain.rig.FiguraStagedAnimationPlan.RegionRenderOwner owner
    ) {
        if (!owner.showsVanillaInner()) {
            inner.visible = false;
        }
        if (!owner.showsVanillaOuterLayer()) {
            outer.visible = false;
        }
    }

    @Unique
    private static boolean biosplice$applyEggChamberPartialMorph(Minecraft mc, PlayerModel self, AvatarRenderState state) {
        UUID uuid;
        if (mc.level instanceof ClientLevel level && level.getEntity(state.id) instanceof Entity entity) {
            uuid = entity.getUUID();
        } else if (mc.player instanceof LocalPlayer lp && lp.getId() == state.id) {
            uuid = lp.getUUID();
        } else {
            return false;
        }
        float m = dev.biosplice.client.ClientEggState.activeMorphFactor(uuid);
        if (m <= 0.005f) {
            return false;
        }
        var profileOpt = dev.biosplice.client.ClientEggState.activeMorphProfile(uuid);
        if (profileOpt.isEmpty()) {
            return false;
        }
        dev.biosplice.domain.eggchamber.SpineAndLimbPose pose = profileOpt.orElseThrow().pose();
        biosplice$blendPart(self.head, self.hat, pose.head(), m);
        biosplice$blendPart(self.body, self.jacket, pose.body(), m);
        biosplice$blendPart(self.leftArm, self.leftSleeve, pose.leftArm(), m);
        biosplice$blendPart(self.rightArm, self.rightSleeve, pose.rightArm(), m);
        biosplice$blendPart(self.leftLeg, self.leftPants, pose.leftLeg(), m);
        biosplice$blendPart(self.rightLeg, self.rightPants, pose.rightLeg(), m);
        return true;
    }

    @Unique
    private static void biosplice$blendPart(
            net.minecraft.client.model.geom.ModelPart inner,
            net.minecraft.client.model.geom.ModelPart outer,
            dev.biosplice.domain.eggchamber.PartTransform t,
            float m
    ) {
        inner.xRot += t.pitchRad() * m;
        inner.zRot += t.rollRad() * m;
        inner.xScale = 1.0f + (t.scaleX() - 1.0f) * m;
        inner.yScale = 1.0f + (t.scaleY() - 1.0f) * m;
        inner.zScale = 1.0f + (t.scaleZ() - 1.0f) * m;
        outer.xRot = inner.xRot;
        outer.zRot = inner.zRot;
        outer.xScale = inner.xScale;
        outer.yScale = inner.yScale;
        outer.zScale = inner.zScale;
    }
}
