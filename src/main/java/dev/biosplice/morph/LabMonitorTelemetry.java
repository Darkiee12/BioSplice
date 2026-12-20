package dev.biosplice.morph;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class LabMonitorTelemetry {
    public enum TrafficLight {
        GREEN(0xFF22C55E),
        YELLOW(0xFFFACC15),
        RED(0xFFEF4444);

        private final int argb;

        TrafficLight(int argb) {
            this.argb = argb;
        }

        public int argb() {
            return argb;
        }

        public static TrafficLight parseOrGreen(String raw) {
            if (raw == null || raw.isEmpty()) {
                return GREEN;
            }
            try {
                return TrafficLight.valueOf(raw);
            } catch (IllegalArgumentException ignored) {
                return GREEN;
            }
        }
    }

    public enum ScaleDirection {
        SHRINKING,
        GROWING,
        MAINTAINING;

        public static ScaleDirection classify(float targetScaleRatio) {
            if (targetScaleRatio < 0.97f) {
                return SHRINKING;
            }
            if (targetScaleRatio > 1.03f) {
                return GROWING;
            }
            return MAINTAINING;
        }
    }

    public enum ArmRole {
        LEFT_ARM("left arm"),
        RIGHT_ARM("right arm"),
        LEFT_LEG("left leg"),
        RIGHT_LEG("right leg"),
        TORSO("torso"),
        STANDBY("standby");

        private final String displayName;

        ArmRole(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public record MonitorReadout(
            TrafficLight light,
            String headline,
            String detailLine,
            String subDetailLine,
            int progressPercent
    ) {}

    private LabMonitorTelemetry() {}

    public static String cleanSubjectName(String subjectName) {
        if (subjectName == null || subjectName.isBlank()) {
            return "Subject";
        }
        return subjectName.trim();
    }

    public static String cleanTargetName(String targetName) {
        if (targetName == null || targetName.isBlank() || "EMPTY".equalsIgnoreCase(targetName)) {
            return "Unknown";
        }
        String trimmed = targetName.trim();
        if (trimmed.equals(trimmed.toUpperCase()) && trimmed.length() > 1) {
            return Character.toUpperCase(trimmed.charAt(0)) + trimmed.substring(1).toLowerCase();
        }
        return trimmed;
    }

    public static String formatScaleStatus(String subjectName, float targetScaleRatio) {
        String name = cleanSubjectName(subjectName);
        return switch (ScaleDirection.classify(targetScaleRatio)) {
            case SHRINKING -> "Shrinking the body of " + name;
            case GROWING -> "Growing the body of " + name;
            case MAINTAINING -> "Adjusting the body of " + name;
        };
    }

    public static ArmRole classifyArmRole(
            BlockPos armPos,
            List<BlockPos> allArms,
            Vec3 chamberCenter,
            boolean limblessTarget,
            TransformStage stage,
            float limbsProgress
    ) {
        if (armPos == null || allArms == null || allArms.isEmpty() || chamberCenter == null) {
            return ArmRole.STANDBY;
        }
        List<BlockPos> sorted = new ArrayList<>(allArms);
        sorted.sort(Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingInt(p -> p.getX())
                .thenComparingInt(p -> p.getZ()));

        boolean torsoStageActive = limblessTarget
                && (limbsProgress >= 0.48f || stage.wireId() >= TransformStage.TORSO.wireId());
        if (torsoStageActive) {
            BlockPos torsoArm = pickTorsoArm(sorted, chamberCenter);
            if (armPos.equals(torsoArm)) {
                return ArmRole.TORSO;
            }
        }

        List<BlockPos> upper = new ArrayList<>();
        List<BlockPos> lower = new ArrayList<>();
        double midY = chamberCenter.y + 1.35;
        for (BlockPos p : sorted) {
            if (p.getY() + 0.5 >= midY) {
                upper.add(p);
            } else {
                lower.add(p);
            }
        }
        if (upper.isEmpty() && lower.size() > 2) {
            int split = lower.size() / 2;
            upper.addAll(lower.subList(split, lower.size()));
            lower = new ArrayList<>(lower.subList(0, split));
        } else if (lower.isEmpty() && upper.size() > 2) {
            int split = upper.size() / 2;
            lower.addAll(upper.subList(0, split));
            upper = new ArrayList<>(upper.subList(split, upper.size()));
        }

        int upperIdx = upper.indexOf(armPos);
        if (upperIdx >= 0) {
            if (upperIdx == 0) {
                return ArmRole.LEFT_ARM;
            }
            if (upperIdx == 1) {
                return ArmRole.RIGHT_ARM;
            }
            return limblessTarget ? ArmRole.TORSO : ArmRole.STANDBY;
        }

        int lowerIdx = lower.indexOf(armPos);
        if (lowerIdx >= 0) {
            if (lowerIdx == 0) {
                return ArmRole.LEFT_LEG;
            }
            if (lowerIdx == 1) {
                return ArmRole.RIGHT_LEG;
            }
            return limblessTarget ? ArmRole.TORSO : ArmRole.STANDBY;
        }
        return ArmRole.STANDBY;
    }

    private static BlockPos pickTorsoArm(List<BlockPos> sorted, Vec3 center) {
        if (sorted.size() > 4) {
            return sorted.get(4);
        }
        BlockPos best = sorted.get(0);
        double bestDist = Double.MAX_VALUE;
        double ty = center.y + 0.9;
        for (BlockPos p : sorted) {
            double dx = (p.getX() + 0.5) - center.x;
            double dy = ((p.getY() + 0.5) - ty) * 1.4;
            double dz = (p.getZ() + 0.5) - center.z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    public static MonitorReadout evaluateArmTelemetry(
            MorphPhase phase,
            TransformStage stage,
            float limbsProgress,
            float torsoProgress,
            float overallProgress,
            boolean limblessTarget,
            ArmRole role,
            String subjectName,
            String targetName
    ) {
        String subject = cleanSubjectName(subjectName);
        String target = cleanTargetName(targetName);
        int overallPct = clampPct(overallProgress);
        if (phase == null || phase == MorphPhase.IDLE || phase == MorphPhase.FAILED || phase == MorphPhase.MORPHED) {
            return new MonitorReadout(TrafficLight.GREEN, "AVAILABLE", "Not in use", "Standby", 0);
        }
        if (phase == MorphPhase.STABILIZING) {
            return new MonitorReadout(TrafficLight.GREEN, "AVAILABLE", "Arm retracted", "Standby", 100);
        }
        if (role == ArmRole.STANDBY) {
            return new MonitorReadout(TrafficLight.GREEN, "AVAILABLE", "Not in use", "Reserve arm", 0);
        }
        if (limblessTarget && role == ArmRole.TORSO) {
            if (phase == MorphPhase.LOCKING || stage == TransformStage.SCALE || (stage == TransformStage.LIMBS && limbsProgress < 0.48f)) {
                return new MonitorReadout(TrafficLight.GREEN, "AVAILABLE", "Core arm ready", "Awaiting limb absorb", 0);
            }
            if (stage == TransformStage.LIMBS && limbsProgress < 0.62f) {
                int grabPct = clampPct((limbsProgress - 0.48f) / 0.14f);
                return new MonitorReadout(TrafficLight.YELLOW, "GRABBING", "Grabbing torso of " + subject, "Core restraint", grabPct);
            }
            int pct = clampPct(Math.max(limbsProgress, torsoProgress));
            return new MonitorReadout(TrafficLight.RED, "IN USE", "Injecting DNA of " + target + " to " + subject, "Anchor: torso", pct);
        }
        if (limblessTarget && (stage.wireId() >= TransformStage.TORSO.wireId() || (stage == TransformStage.LIMBS && limbsProgress >= 0.95f))) {
            return new MonitorReadout(TrafficLight.GREEN, "AVAILABLE", "Limb arm retracted", "Standby", 100);
        }
        if (phase == MorphPhase.LOCKING) {
            return new MonitorReadout(TrafficLight.YELLOW, "GRABBING", "Grabbing " + role.displayName() + " of " + subject, "Engaging clamp", overallPct);
        }
        int pct = limblessTarget ? clampPct(limbsProgress) : overallPct;
        return new MonitorReadout(TrafficLight.RED, "IN USE", "Injecting DNA of " + target + " to " + subject, "Anchor: " + role.displayName(), pct);
    }

    public static MonitorReadout evaluateHelmetTelemetry(
            MorphPhase phase,
            TransformStage stage,
            float headProgress,
            float overallProgress,
            String subjectName,
            String targetName
    ) {
        String subject = cleanSubjectName(subjectName);
        String target = cleanTargetName(targetName);
        int overallPct = clampPct(overallProgress);
        if (phase == null || phase == MorphPhase.IDLE || phase == MorphPhase.FAILED || phase == MorphPhase.MORPHED) {
            return new MonitorReadout(TrafficLight.GREEN, "AVAILABLE", "Helmet standby", "Not in use", 0);
        }
        if (phase == MorphPhase.STABILIZING) {
            return new MonitorReadout(TrafficLight.GREEN, "AVAILABLE", "Helmet retracted", "Neural lock clear", 100);
        }
        if (phase == MorphPhase.LOCKING) {
            return new MonitorReadout(TrafficLight.YELLOW, "LOCKING", "Locking onto cranium of " + subject, "Lowering visor", overallPct);
        }
        if (stage == TransformStage.HEAD || stage == TransformStage.HEAD_FEATURES || phase == MorphPhase.NEURAL_LOCK) {
            int pct = clampPct(Math.max(headProgress, phase == MorphPhase.NEURAL_LOCK ? 0.95f : 0.0f));
            return new MonitorReadout(TrafficLight.RED, "REWRITING", "Rewriting neural matrix of " + subject, "DNA: " + target, pct);
        }
        return new MonitorReadout(TrafficLight.RED, "IN USE", "Syncing neural pathways of " + subject, "DNA: " + target, overallPct);
    }

    private static int clampPct(float frac) {
        return Math.max(0, Math.min(100, Math.round(frac * 100.0f)));
    }
}
