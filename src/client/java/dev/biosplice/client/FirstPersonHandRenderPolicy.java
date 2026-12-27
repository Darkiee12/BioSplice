package dev.biosplice.client;

import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.FirstPersonHandPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

public final class FirstPersonHandRenderPolicy {
    private FirstPersonHandRenderPolicy() {}

    public enum SleevePolicy {
        KEEP_VANILLA,
        STRIP
    }

    public sealed interface FirstPersonHandDecision permits
            FirstPersonHandDecision.Hidden,
            FirstPersonHandDecision.CustomAvatarHand,
            FirstPersonHandDecision.MorphedSolidHand,
            FirstPersonHandDecision.DissolveWipeHand,
            FirstPersonHandDecision.TransformingSolidHand,
            FirstPersonHandDecision.TransformingSpreadHand,
            FirstPersonHandDecision.VanillaPassthrough {
        enum Hidden implements FirstPersonHandDecision { INSTANCE }

        record CustomAvatarHand(LocalPlayer player, PlayerModel model, BodyRegion armRegion) implements FirstPersonHandDecision {}

        record MorphedSolidHand(Identifier texture, float scale) implements FirstPersonHandDecision {}

        record DissolveWipeHand(
                FirstPersonHandPlan.HandPreviewState plan,
                DirectionalMorphSkinCache.OverlayLookup overlay
        ) implements FirstPersonHandDecision {}

        record TransformingSolidHand(
                FirstPersonHandPlan.HandPreviewState plan,
                Identifier texture,
                float jitter
        ) implements FirstPersonHandDecision {}

        record TransformingSpreadHand(
                FirstPersonHandPlan.HandPreviewState plan,
                float jitter,
                SleevePolicy sleevePolicy
        ) implements FirstPersonHandDecision {}

        enum VanillaPassthrough implements FirstPersonHandDecision { INSTANCE }

        default SleevePolicy sleevePolicy() {
            return switch (this) {
                case VanillaPassthrough _ -> SleevePolicy.KEEP_VANILLA;
                case TransformingSpreadHand spread -> spread.sleevePolicy();
                case Hidden _, CustomAvatarHand _, MorphedSolidHand _, DissolveWipeHand _, TransformingSolidHand _ ->
                        SleevePolicy.STRIP;
            };
        }
    }

    public static FirstPersonHandDecision resolve(Minecraft mc, PlayerModel playerModel, ModelPart arm) {
        if (ClientMorphState.isBloodExtractorLocked() || ClientEggState.isActive()) {
            return FirstPersonHandDecision.Hidden.INSTANCE;
        }
        if (mc.player instanceof LocalPlayer lp) {
            if (ClientAvatarMorphController.isPendingProbeFor(lp.getId())) {
                return FirstPersonHandDecision.VanillaPassthrough.INSTANCE;
            }
            if (ClientAvatarMorphController.isCustomAvatarActive(lp.getId())) {
                BodyRegion armRegion = arm == playerModel.leftArm
                        ? BodyRegion.LEFT_ARM
                        : BodyRegion.RIGHT_ARM;
                if (ClientAvatarMorphController.isVanillaRegionHidden(lp.getId(), lp.getUUID(), armRegion)) {
                    return new FirstPersonHandDecision.CustomAvatarHand(lp, playerModel, armRegion);
                }
                return FirstPersonHandDecision.VanillaPassthrough.INSTANCE;
            }
        }
        if (ClientMorphState.phase() == MorphPhase.MORPHED
                && mc.player instanceof LocalPlayer lp
                && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(lp) instanceof LivingEntity
                && !ClientMorphState.mobId().isEmpty()
                && !"human".equals(ClientMorphState.mobPath())
                && !ClientMorphState.hasTargetPlayerSkin()) {
            ClientMobTextureCache.TextureLookup liveTexLookup = ClientMobTextureCache.resolveFilledMobSkin(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant()
            );
            if (!(liveTexLookup instanceof ClientMobTextureCache.TextureLookup.Resolved)) {
                liveTexLookup = ClientMorphState.dissolveTexture();
            }
            if (liveTexLookup instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier resolvedTex)) {
                float targetScale = (Identifier.tryParse(ClientMorphState.mobId()) instanceof Identifier parsed
                        && ClientMobTextureCache.getPreviewEntity(parsed, ClientMorphState.targetBaby(), ClientMorphState.targetVariant()) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(var preview))
                        ? Math.max(0.55f, Math.min(1.35f, preview.getBbHeight() / 1.8f))
                        : 0.85f;
                return new FirstPersonHandDecision.MorphedSolidHand(resolvedTex, targetScale);
            }
        }
        if (!ClientMorphState.isTransforming()) {
            return FirstPersonHandDecision.VanillaPassthrough.INSTANCE;
        }
        MorphProportionMath.TargetProportions props = ClientMobModelMorpher.getProportions(
                ClientMorphState.mobId(),
                ClientMorphState.targetBaby(),
                ClientMorphState.targetVariant()
        );
        FirstPersonHandPlan.HandPreviewState handPlan = FirstPersonHandPlan.evaluate(
                ClientMorphState.phase(),
                ClientMorphState.limbsProgress(),
                ClientMorphState.dissolveProgress(),
                ClientMorphState.anatomyGrowthProgress(),
                props,
                ClientMorphState.targetAnatomy(),
                ClientMorphState.mobPath(),
                ClientMorphState.targetBaby(),
                ClientMorphState.elapsedTicks()
        );
        if (handPlan.isCompletelyHidden()) {
            return FirstPersonHandDecision.Hidden.INSTANCE;
        }
        if (handPlan.style() instanceof FirstPersonHandPlan.HandMorphStyle.DissolveLimbless && handPlan.visibleFraction() < 0.98f) {
            DirectionalMorphSkinCache.OverlayLookup overlayLookup = resolveOverlay(mc, handPlan.spreadProgress(), DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE);
            return new FirstPersonHandDecision.DissolveWipeHand(handPlan, overlayLookup);
        }
        int ticks = ClientMorphState.elapsedTicks();
        float t = Math.max(ClientMorphState.dissolveProgress(), ClientMorphState.anatomyGrowthProgress());
        float jitter = (float) Math.sin(ticks * 1.9) * 0.018f * t;
        if (handPlan.spreadProgress() >= 0.99f) {
            ClientMobTextureCache.TextureLookup fullArmLookup = ClientMobTextureCache.TextureLookup.Unavailable.INSTANCE;
            if (resolveOverlay(mc, 1.0f, DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS)
                    instanceof DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier overlayTex)) {
                fullArmLookup = new ClientMobTextureCache.TextureLookup.Resolved(overlayTex);
            }
            if (!(fullArmLookup instanceof ClientMobTextureCache.TextureLookup.Resolved)) {
                fullArmLookup = ClientMorphState.resolveTargetSkinTexture();
            }
            if (fullArmLookup instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier fullArmTex)) {
                return new FirstPersonHandDecision.TransformingSolidHand(handPlan, fullArmTex, jitter);
            }
        }
        SleevePolicy sleevePolicy = (ClientMorphState.shouldStripClothes() || handPlan.spreadProgress() > 0.01f)
                ? SleevePolicy.STRIP
                : SleevePolicy.KEEP_VANILLA;
        return new FirstPersonHandDecision.TransformingSpreadHand(handPlan, jitter, sleevePolicy);
    }

    public static DirectionalMorphSkinCache.OverlayLookup resolveOverlay(
            Minecraft mc,
            float spreadProgress,
            DirectionalSkinMath.TorsoSpreadOrigin torsoOrigin
    ) {
        if (!(mc.player instanceof LocalPlayer lp) || spreadProgress <= 0.01f) {
            return DirectionalMorphSkinCache.OverlayLookup.Unavailable.INSTANCE;
        }
        if (!(ClientMobTextureCache.resolveFilledMobPixels(
                ClientMorphState.mobId(),
                ClientMorphState.targetBaby(),
                ClientMorphState.targetVariant(),
                ClientMorphState.targetSkinUuid()
        ) instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels))) {
            return DirectionalMorphSkinCache.OverlayLookup.Unavailable.INSTANCE;
        }
        String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
        return DirectionalMorphSkinCache.getOverlayTexture(
                lp.getUUID(), targetKey, targetPixels, 0xFF22D3EE,
                spreadProgress, 0.0f, 0.0f,
                torsoOrigin,
                DirectionalSkinMath.HeadSpreadOrigin.NECK_UP
        );
    }
}
