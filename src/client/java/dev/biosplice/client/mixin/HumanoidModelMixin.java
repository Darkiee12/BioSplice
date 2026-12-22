package dev.biosplice.client.mixin;

import dev.biosplice.client.ClientMobModelMorpher;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.TorsoEnvelopePlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void biosplice$applyMobHumanoidMorph(HumanoidRenderState state, CallbackInfo ci) {
        if (state instanceof AvatarRenderState) {
            return;
        }
        HumanoidModel<?> self = (HumanoidModel<?>) (Object) this;
        biosplice$resetHumanoidTransforms(self);
        Minecraft mc = Minecraft.getInstance();
        ClientMorphState.MobMorphMatch match = ClientMorphState.findMobMorphForRenderState(state, mc);
        if (match == null) {
            return;
        }
        ClientMorphState.MobMorphVisual vis = match.visual();
        if (!vis.isRestrained()) {
            return;
        }
        MorphPhase phase = vis.phase();
        boolean transforming = phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH || phase == MorphPhase.NEURAL_LOCK;
        BodySwapPlan swapPlan = ClientMorphState.mobBodySwapPlan(vis);
        MorphProportionMath.TargetProportions targetProps = transforming
                ? ClientMobModelMorpher.getProportions(vis.targetMobId(), vis.targetBaby(), vis.targetVariant())
                : MorphProportionMath.TargetProportions.IDENTITY;
        float limbsP = vis.limbsProgress();
        float torsoP = vis.torsoProgress();
        float spineP = vis.spineTiltProgress();
        boolean targetQuad = ClientMorphState.isQuadrupedMobId(vis.targetMobId(), vis.targetBaby(), vis.targetVariant());
        float quad = targetQuad ? spineP : 0.0f;
        float r = vis.restraintProgress();
        int ticks = vis.elapsedTicks();
        float shakeScale = BioSpliceConfig.get().bodyShakeIntensity / 100.0f;
        float shakeAmp = transforming && shakeScale > 0.001f ? Math.min(0.32f, 0.14f * shakeScale) : 0.0f;
        float tremor = shakeAmp > 0.0f
                ? (float) (Math.sin(ticks * 2.4f) * 0.65 + Math.sin(ticks * 5.1f) * 0.35) * shakeAmp
                : 0.0f;

        if (r > 0.01f) {
            float armPitch = (1.0f - quad) * (0.06f * r) + quad * (-1.32f);
            float armSpread = 0.20f * r * (1.0f - 0.55f * quad);
            self.rightArm.xRot = armPitch + tremor * 0.45f;
            self.rightArm.yRot = 0.0f;
            self.rightArm.zRot = armSpread;
            self.leftArm.xRot = armPitch - tremor * 0.45f;
            self.leftArm.yRot = 0.0f;
            self.leftArm.zRot = -armSpread;
            self.rightLeg.xRot = quad * (-1.28f) + tremor * 0.25f;
            self.rightLeg.yRot = 0.0f;
            self.rightLeg.zRot = 0.04f * r;
            self.leftLeg.xRot = quad * (-1.28f) - tremor * 0.25f;
            self.leftLeg.yRot = 0.0f;
            self.leftLeg.zRot = -0.04f * r;
            self.head.xRot = quad * 1.15f + tremor * 0.20f;
            self.head.yRot = tremor * 0.35f;
            self.head.zRot = tremor * 0.20f;
            self.hat.xRot = self.head.xRot;
            self.hat.yRot = self.head.yRot;
            self.hat.zRot = self.head.zRot;
        }

        if (targetProps.valid() && transforming) {
            float limbGeomP = MorphProportionMath.limbGeometryProgress(limbsP, torsoP, targetProps.hasSwappableTorso());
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
                } else if (targetProps.hasLegParts() && targetQuad) {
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
            TorsoEnvelopePlan.InfusionPhase torsoPhase = TorsoEnvelopePlan.evaluate(
                    torsoP,
                    targetProps.hasSwappableTorso(),
                    targetProps.hasCoreTorso(),
                    swapPlan.allowsPreHeadTorsoBlend()
            );
            float torsoGeomP = torsoPhase.playerScaleProgress();
            if (torsoGeomP > 0.005f) {
                self.body.xScale = MorphProportionMath.lerpScale(targetProps.torsoX(), torsoGeomP);
                self.body.yScale = MorphProportionMath.lerpScale(targetProps.torsoY(), torsoGeomP);
                self.body.zScale = MorphProportionMath.lerpScale(targetProps.torsoZ(), torsoGeomP);
            }
            float headScaleP = swapPlan.headScaleProgress().value();
            if (headScaleP > 0.01f && targetProps.hasHeadParts()) {
                float hx = MorphProportionMath.lerpScale(targetProps.headX(), headScaleP);
                float hy = MorphProportionMath.lerpScale(targetProps.headY(), headScaleP);
                float hz = MorphProportionMath.lerpScale(targetProps.headZ(), headScaleP);
                self.head.xScale = hx;
                self.head.yScale = hy;
                self.head.zScale = hz;
                self.hat.xScale = hx;
                self.hat.yScale = hy;
                self.hat.zScale = hz;
            }
        }

        if (swapPlan.hidePlayerArms()) {
            self.rightArm.visible = false;
            self.leftArm.visible = false;
        }
        if (swapPlan.hidePlayerLegs()) {
            self.rightLeg.visible = false;
            self.leftLeg.visible = false;
        }
        if (swapPlan.hidePlayerTorso()) {
            self.body.visible = false;
        }
        if (swapPlan.hidePlayerHead()) {
            self.head.visible = false;
            self.hat.visible = false;
        }
    }

    @Unique
    private static void biosplice$resetHumanoidTransforms(HumanoidModel<?> self) {
        self.rightArm.xScale = 1.0f;
        self.rightArm.yScale = 1.0f;
        self.rightArm.zScale = 1.0f;
        self.leftArm.xScale = 1.0f;
        self.leftArm.yScale = 1.0f;
        self.leftArm.zScale = 1.0f;
        self.rightLeg.xScale = 1.0f;
        self.rightLeg.yScale = 1.0f;
        self.rightLeg.zScale = 1.0f;
        self.leftLeg.xScale = 1.0f;
        self.leftLeg.yScale = 1.0f;
        self.leftLeg.zScale = 1.0f;
        self.body.xScale = 1.0f;
        self.body.yScale = 1.0f;
        self.body.zScale = 1.0f;
        self.head.xScale = 1.0f;
        self.head.yScale = 1.0f;
        self.head.zScale = 1.0f;
        self.hat.xScale = 1.0f;
        self.hat.yScale = 1.0f;
        self.hat.zScale = 1.0f;
        self.head.visible = true;
        self.hat.visible = true;
        self.body.visible = true;
        self.rightArm.visible = true;
        self.leftArm.visible = true;
        self.rightLeg.visible = true;
        self.leftLeg.visible = true;
    }
}
