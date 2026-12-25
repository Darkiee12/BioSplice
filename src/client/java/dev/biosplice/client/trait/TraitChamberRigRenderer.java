package dev.biosplice.client.trait;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.block.RestraintArmBlock;
import dev.biosplice.client.BioSpliceMorphLayer;
import dev.biosplice.client.ClientRenderMath;
import dev.biosplice.client.RestraintBoxRenderer;
import dev.biosplice.domain.trait.SubjectAnchorMath;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@NullMarked
public final class TraitChamberRigRenderer {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");
    private static final int[] DEFAULT_PALETTE = new int[]{0xFF22D3EE, 0xFF34D399, 0xFF38BDF8};
    private static final Map<BlockPos, CachedTraitArms> ARM_CACHE = new HashMap<>();

    private record CachedTraitArms(AABB bounds, long refreshedTick, List<BlockPos> arms) {}

    private TraitChamberRigRenderer() {}

    public static void clearCache() {
        ARM_CACHE.clear();
    }

    public static void renderActiveChambers(
            Minecraft mc,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        if (!(mc.level instanceof ClientLevel level)) {
            return;
        }
        var bayPositions = GeneSculptorBlockEntity.activeTraitBays();
        if (bayPositions.isEmpty()) {
            return;
        }
        for (BlockPos pos : bayPositions) {
            if (cam.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 2304.0) {
                continue;
            }
            if (!(level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity bay) || !bay.activePhase().isActive()) {
                continue;
            }
            TraitChamberRenderState state = extractState(level, pos, bay);
            if (state == null) {
                continue;
            }
            renderHelmet(state, cam, poseStack, collector);
            renderArms(mc, state, cam, poseStack, collector);
            VialPumpRenderer.render(bay, state, cam, poseStack, collector);
        }
    }

    private static @Nullable TraitChamberRenderState extractState(
            ClientLevel level,
            BlockPos pos,
            GeneSculptorBlockEntity bay
    ) {
        AABB bounds = bay.activeInteriorBounds();
        UUID subjectId = bay.activeSubjectId();
        if (bounds == null || subjectId == null) {
            return null;
        }
        Player subject = level.getPlayerByUUID(subjectId);
        if (subject == null) {
            return null;
        }
        dev.biosplice.domain.trait.TraitChamberState.Phase chamberPhase = bay.chamberPhase();
        float t = bay.progressTicks();
        boolean retracting = false;
        boolean injecting = false;
        float armP = 0.0f;
        float helmetP = 0.0f;
        float apertureOpen = 0.0f;
        float boxExtend = 0.0f;
        float boxLatch = 0.0f;
        float tubeSlide = 0.0f;
        float pinDepth = 0.0f;
        switch (chamberPhase) {
            case IDLE -> {
                return null;
            }
            case ANALYZED_READY, TRAINING, PURGING -> {
                retracting = false;
                injecting = chamberPhase == dev.biosplice.domain.trait.TraitChamberState.Phase.TRAINING;
                apertureOpen = 1.0f;
                boxExtend = 1.0f;
                boxLatch = 1.0f;
                tubeSlide = 1.0f;
                pinDepth = 1.0f;
                armP = 1.0f;
                helmetP = 1.0f;
            }
            case ABORTING -> {
                retracting = true;
                injecting = false;
                float s = SubjectAnchorMath.clamp01(bay.normalizedProgress01());
                pinDepth = SubjectAnchorMath.clamp01(1.0f - s * 3.5f);
                tubeSlide = SubjectAnchorMath.clamp01(1.0f - Math.max(0.0f, s - 0.12f) * 3.2f);
                boxLatch = SubjectAnchorMath.clamp01(1.0f - Math.max(0.0f, s - 0.22f) * 3.0f);
                boxExtend = SubjectAnchorMath.clamp01(1.0f - Math.max(0.0f, s - 0.30f) * 1.6f);
                apertureOpen = SubjectAnchorMath.clamp01(1.0f - Math.max(0.0f, s - 0.72f) * 3.6f);
                armP = boxExtend;
                helmetP = SubjectAnchorMath.clamp01(1.0f - s * 1.2f);
            }
            case ANALYZING -> {
                retracting = false;
                injecting = t >= 36.0f;
                apertureOpen = SubjectAnchorMath.clamp01(t / 10.0f);
                boxExtend = SubjectAnchorMath.clamp01((t - 4.0f) / 24.0f);
                boxLatch = SubjectAnchorMath.clamp01((t - 20.0f) / 10.0f);
                tubeSlide = SubjectAnchorMath.clamp01((t - 24.0f) / 10.0f);
                pinDepth = SubjectAnchorMath.clamp01((t - 28.0f) / 10.0f);
                armP = boxExtend;
                helmetP = SubjectAnchorMath.clamp01((t - 6.0f) / 28.0f);
            }
        }
        if (armP <= 0.01f && helmetP <= 0.01f) {
            return null;
        }
        RestraintRigKinematics.ArmRigState rigState = new RestraintRigKinematics.ArmRigState(
                0.0f, 0.0f, false, boxExtend, boxLatch, tubeSlide, pinDepth, retracting, apertureOpen, 0.0f
        );
        float pulsePos = (t % 20.0f) / 20.0f;
        int pulseCycle = (int) (t / 20.0f);
        double helmetWorldY = bay.activeHelmetY() > 0.0 ? bay.activeHelmetY() : bounds.maxY;
        float ceilingY = SubjectAnchorMath.resolveCeilingModelY(helmetWorldY, subject.getY());
        float bayTilt = bay.activeSpineTransition() != 0 ? bay.spineTiltProgress() : -1.0f;
        float spineTilt = SubjectAnchorResolver.resolveQuadProgress(subject, bayTilt);
        SubjectAnchorMath.HeadAnchor headAnchor = Minecraft.getInstance().options.getCameraType().isFirstPerson()
                && subject == Minecraft.getInstance().player
                ? SubjectAnchorMath.resolveFirstPersonHeadAnchor(subject.getEyeHeight())
                : SubjectAnchorResolver.resolveHeadAnchor(subject, spineTilt);
        SubjectAnchorMath.LimbAnchors limbAnchors = SubjectAnchorResolver.resolveLimbAnchors(subject, spineTilt, armP);
        List<BlockPos> arms = collectChamberArmPositions(level, pos, bounds);
        int primaryRgb = bay.fluidColorRgb() & 0xFFFFFF;
        int secondaryRgb = dev.biosplice.domain.trait.ChamberColorPalette.brightenRgb(primaryRgb, 1.35f) & 0xFFFFFF;
        int darkRgb = dev.biosplice.domain.trait.ChamberColorPalette.brightenRgb(primaryRgb, 0.65f) & 0xFFFFFF;
        int[] fluidPalette = new int[]{0xFF000000 | primaryRgb, 0xFF000000 | secondaryRgb, 0xFF000000 | darkRgb};
        return new TraitChamberRenderState(
                subject,
                bounds,
                t,
                retracting,
                injecting,
                armP,
                helmetP,
                pinDepth,
                pulsePos,
                pulseCycle,
                ceilingY,
                subject.yBodyRot,
                spineTilt,
                headAnchor,
                limbAnchors,
                rigState,
                arms,
                fluidPalette
        );
    }

    private static void renderHelmet(
            TraitChamberRenderState state,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        if (state.helmetProgress() <= 0.01f) {
            return;
        }
        Player subject = state.subject();
        float entityScale = Math.max(0.25f, Math.min(4.0f, subject.getScale()));
        float halfW = 0.30f * entityScale;
        float halfH = 0.28f * entityScale;
        float halfD = 0.30f * entityScale;
        SubjectAnchorMath.HeadAnchor head = state.headAnchor();
        poseStack.pushPose();
        poseStack.translate(subject.getX() - cam.x, subject.getY() - cam.y, subject.getZ() - cam.z);
        poseStack.mulPose(new Matrix4f().rotate(Axis.YP.rotationDegrees(180.0f - state.bodyRot())));
        poseStack.scale(-0.9375f, -0.9375f, 0.9375f);
        poseStack.translate(0.0f, -1.501f, 0.0f);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            float dropSpan = Math.max(0.75f, (head.y() - halfH) - state.ceilingY());
            float dropOffset = (1.0f - state.helmetProgress()) * dropSpan;
            float top = head.y() - halfH - dropOffset;
            float bot = head.y() + halfH - dropOffset;
            RestraintBoxRenderer.renderStasisHelmetAssembly(
                    pose, vc, state.ceilingY(), head.x(), top, bot, head.z(),
                    halfW, halfD, state.helmetProgress(), state.injecting(), true, state.pulsePos(),
                    state.fluidPalette(), state.pulseCycle(), state.pinDepth(), state.retracting()
            );
        });
        poseStack.popPose();
    }

    private static void renderArms(
            Minecraft mc,
            TraitChamberRenderState state,
            Vec3 cam,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        if (state.armProgress() <= 0.02f || state.chamberArmPositions().isEmpty()) {
            return;
        }
        Player subject = state.subject();
        float entityScale = Math.max(0.25f, Math.min(4.0f, subject.getScale()));
        float modelScale = 0.9375f * entityScale;
        poseStack.pushPose();
        poseStack.translate(subject.getX() - cam.x, subject.getY() - cam.y, subject.getZ() - cam.z);
        poseStack.mulPose(new Matrix4f().rotate(Axis.YP.rotationDegrees(180.0f - state.bodyRot())));
        if (state.spineTilt() > 0.005f) {
            poseStack.translate(0.0, 0.72 * entityScale * state.spineTilt(), 0.0);
            ClientRenderMath.rotateXDeg(poseStack, -84.0f * state.spineTilt());
            poseStack.translate(0.0, -1.056 * entityScale * state.spineTilt(), 0.0);
        }
        poseStack.scale(-modelScale, -modelScale, modelScale);
        poseStack.translate(0.0f, -1.501f, 0.0f);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            SubjectAnchorMath.LimbAnchors anchors = state.limbAnchors();
            float p = state.armProgress();
            List<BioSpliceMorphLayer.LimbRigTarget> targets = List.of(
                    new BioSpliceMorphLayer.LimbRigTarget(-anchors.upperX(), anchors.upperY(), anchors.upperZ(), p, 0.0f, anchors.rightUpperOrientation()),
                    new BioSpliceMorphLayer.LimbRigTarget(anchors.upperX(), anchors.upperY(), anchors.upperZ(), p, 0.0f, anchors.leftUpperOrientation()),
                    new BioSpliceMorphLayer.LimbRigTarget(-anchors.lowerX(), anchors.lowerY(), anchors.lowerZ(), p, 0.0f, anchors.rightLowerOrientation()),
                    new BioSpliceMorphLayer.LimbRigTarget(anchors.lowerX(), anchors.lowerY(), anchors.lowerZ(), p, 0.0f, anchors.leftLowerOrientation())
            );
            BioSpliceMorphLayer.renderConnectedArmTargets(
                    mc, subject, state.bodyRot(), targets, p, state.injecting(), state.pulsePos(),
                    modelScale, state.fluidPalette(), state.pulseCycle(), state.rigState(), state.chamberArmPositions(), pose, vc
            );
        });
        poseStack.popPose();
    }

    private static List<BlockPos> collectChamberArmPositions(
            ClientLevel level,
            BlockPos bayPos,
            AABB bounds
    ) {
        long now = level.getGameTime();
        CachedTraitArms cached = ARM_CACHE.get(bayPos);
        if (cached != null && cached.bounds().equals(bounds) && (now - cached.refreshedTick()) < 40L && now >= cached.refreshedTick()) {
            return cached.arms();
        }
        int minX = (int) Math.floor(bounds.minX) - 1;
        int maxX = (int) Math.ceil(bounds.maxX);
        int minY = (int) Math.floor(bounds.minY) - 1;
        int maxY = (int) Math.ceil(bounds.maxY);
        int minZ = (int) Math.floor(bounds.minZ) - 1;
        int maxZ = (int) Math.ceil(bounds.maxZ);
        List<BlockPos> found = new ArrayList<>(4);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    cursor.set(x, y, z);
                    if (level.isLoaded(cursor) && level.getBlockState(cursor).getBlock() instanceof RestraintArmBlock) {
                        found.add(cursor.immutable());
                    }
                }
            }
        }
        List<BlockPos> immutable = List.copyOf(found);
        ARM_CACHE.put(bayPos.immutable(), new CachedTraitArms(bounds, now, immutable));
        return immutable;
    }
}
