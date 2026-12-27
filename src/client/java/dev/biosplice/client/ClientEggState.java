package dev.biosplice.client;

import dev.biosplice.morph.EggStageVisualMath;
import dev.biosplice.network.EggStageSyncPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class ClientEggState {
    public sealed interface EggView permits EggView.Inactive, EggView.Active {
        enum Inactive implements EggView { INSTANCE }

        record Active(
                EggStageVisualMath.EggVisualPhase phase,
                String speciesId,
                BlockPos eggPos,
                int phaseTicks,
                int phaseDuration,
                int crackPercent,
                int crackStage,
                int strainPercent,
                boolean overheated,
                int exertionPulse
        ) implements EggView {
            public float phaseProgress(float partialTicks) {
                if (phaseDuration <= 0) {
                    return 0.0f;
                }
                return EggStageVisualMath.clamp01((phaseTicks + partialTicks) / (float) phaseDuration);
            }
        }
    }

    private static EggView current = EggView.Inactive.INSTANCE;
    private static float exertionImpulse = 0.0f;
    private static float prevExertionImpulse = 0.0f;
    private static float overheatFlash = 0.0f;
    private static int animTicks = 0;

    private ClientEggState() {
    }

    public static void update(EggStageSyncPayload payload) {
        if (!payload.active()) {
            reset();
            return;
        }
        int prevPulse = current instanceof EggView.Active active ? active.exertionPulse() : -1;
        boolean wasOverheated = current instanceof EggView.Active active && active.overheated();
        EggStageVisualMath.EggVisualPhase phase = EggStageVisualMath.EggVisualPhase.fromOrdinal(payload.phaseOrdinal());
        current = new EggView.Active(
                phase,
                payload.speciesId(),
                payload.eggPos(),
                payload.phaseTicks(),
                Math.max(1, payload.phaseDuration()),
                Math.max(0, Math.min(100, payload.crackPercent())),
                Math.max(0, Math.min(2, payload.crackStage())),
                Math.max(0, Math.min(100, payload.strainPercent())),
                payload.overheated(),
                payload.exertionPulse()
        );
        if (prevPulse >= 0 && payload.exertionPulse() > prevPulse) {
            exertionImpulse = Math.max(exertionImpulse, 0.92f);
        }
        if (payload.overheated() && !wasOverheated) {
            overheatFlash = 1.0f;
        }
    }

    public static void triggerLocalExertion(boolean isHit) {
        if (!(current instanceof EggView.Active active) || active.phase() != EggStageVisualMath.EggVisualPhase.INCUBATING) {
            return;
        }
        if (active.overheated()) {
            overheatFlash = Math.max(overheatFlash, 0.75f);
            exertionImpulse = Math.max(exertionImpulse, 0.25f);
            return;
        }
        exertionImpulse = Math.max(exertionImpulse, isHit ? 1.0f : 0.72f);
    }

    public static void clientTick(Minecraft mc) {
        if (!(current instanceof EggView.Active active)) {
            return;
        }
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        animTicks++;
        prevExertionImpulse = exertionImpulse;
        exertionImpulse = Math.max(0.0f, exertionImpulse * 0.76f - 0.02f);
        if (active.overheated()) {
            overheatFlash = Math.max(overheatFlash * 0.90f, 0.35f);
        } else {
            overheatFlash = Math.max(0.0f, overheatFlash * 0.84f - 0.02f);
        }
        if (active.phase().isTransforming() || active.phase() == EggStageVisualMath.EggVisualPhase.HATCHING) {
            int nextTicks = Math.min(active.phaseDuration(), active.phaseTicks() + 1);
            current = new EggView.Active(
                    active.phase(),
                    active.speciesId(),
                    active.eggPos(),
                    nextTicks,
                    active.phaseDuration(),
                    active.crackPercent(),
                    active.crackStage(),
                    active.strainPercent(),
                    active.overheated(),
                    active.exertionPulse()
            );
        }
    }

    public static void reset() {
        current = EggView.Inactive.INSTANCE;
        exertionImpulse = 0.0f;
        prevExertionImpulse = 0.0f;
        overheatFlash = 0.0f;
        animTicks = 0;
    }

    public static EggView view() {
        return current;
    }

    public static boolean isActive() {
        return current instanceof EggView.Active;
    }

    public static boolean isIncubating() {
        return current instanceof EggView.Active active
                && active.phase() == EggStageVisualMath.EggVisualPhase.INCUBATING;
    }

    public static float exertionImpulse(float partialTicks) {
        return EggStageVisualMath.lerp(prevExertionImpulse, exertionImpulse, partialTicks);
    }

    public static float overheatFlash() {
        return overheatFlash;
    }

    public static float timeTicks(float partialTicks) {
        return animTicks + partialTicks;
    }
}
