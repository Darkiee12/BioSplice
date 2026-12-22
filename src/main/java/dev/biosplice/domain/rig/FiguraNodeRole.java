package dev.biosplice.domain.rig;

import dev.biosplice.domain.avatar.BodyRegion;
import org.jspecify.annotations.NullMarked;

import java.util.Locale;

@NullMarked
public sealed interface FiguraNodeRole permits
        FiguraNodeRole.CoreRegion,
        FiguraNodeRole.BodyFeature,
        FiguraNodeRole.HeadFeature,
        FiguraNodeRole.Container,
        FiguraNodeRole.CosmeticExcluded {

    record CoreRegion(BodyRegion region) implements FiguraNodeRole {}

    enum BodyFeature implements FiguraNodeRole { INSTANCE }

    enum HeadFeature implements FiguraNodeRole { INSTANCE }

    enum Container implements FiguraNodeRole { INSTANCE }

    enum CosmeticExcluded implements FiguraNodeRole { INSTANCE }

    static FiguraNodeRole classify(
            String parentTypeName,
            String partName,
            String fullPath,
            boolean initiallyVisible,
            FiguraNodeRole inheritedRole
    ) {
        if (!initiallyVisible || isCosmeticOrAuxiliaryName(partName)) {
            return CosmeticExcluded.INSTANCE;
        }
        return switch (parentTypeName) {
            case "Head" -> new CoreRegion(BodyRegion.HEAD);
            case "Body" -> new CoreRegion(BodyRegion.TORSO);
            case "LeftArm" -> new CoreRegion(BodyRegion.LEFT_ARM);
            case "RightArm" -> new CoreRegion(BodyRegion.RIGHT_ARM);
            case "LeftLeg" -> new CoreRegion(BodyRegion.LEFT_LEG);
            case "RightLeg" -> new CoreRegion(BodyRegion.RIGHT_LEG);
            case "Cape" -> new CoreRegion(BodyRegion.CAPE);
            case "LeftElytra", "RightElytra" -> new CoreRegion(BodyRegion.ELYTRA);
            case "World", "Hud", "Camera", "Skull", "Portrait", "Arrow", "Trident", "Item" ->
                    CosmeticExcluded.INSTANCE;
            default -> classifyByName(partName, fullPath, inheritedRole);
        };
    }

    private static FiguraNodeRole classifyByName(String partName, String fullPath, FiguraNodeRole inheritedRole) {
        String low = normalizeToken(partName);
        if (low.isEmpty()) {
            return inheritedRole;
        }
        if (isHeadFeatureToken(low)) {
            return HeadFeature.INSTANCE;
        }
        if (isBodyFeatureToken(low)) {
            return BodyFeature.INSTANCE;
        }
        if (isHeadToken(low)) {
            return new CoreRegion(BodyRegion.HEAD);
        }
        if (isLeftArmToken(low)) {
            return new CoreRegion(BodyRegion.LEFT_ARM);
        }
        if (isRightArmToken(low)) {
            return new CoreRegion(BodyRegion.RIGHT_ARM);
        }
        if (isLeftLegToken(low)) {
            return new CoreRegion(BodyRegion.LEFT_LEG);
        }
        if (isRightLegToken(low)) {
            return new CoreRegion(BodyRegion.RIGHT_LEG);
        }
        if (isTorsoToken(low)) {
            return new CoreRegion(BodyRegion.TORSO);
        }
        if (inheritedRole instanceof HeadFeature || inheritedRole instanceof BodyFeature) {
            return inheritedRole;
        }
        if (inheritedRole instanceof CoreRegion) {
            return inheritedRole;
        }
        String pathLow = normalizeToken(fullPath);
        if (pathLow.contains("head")) {
            return new CoreRegion(BodyRegion.HEAD);
        }
        return Container.INSTANCE;
    }

    private static boolean isCosmeticOrAuxiliaryName(String partName) {
        String low = normalizeToken(partName);
        return low.contains("armor")
                || low.equals("helmet")
                || low.equals("plate")
                || low.contains("pauldron")
                || low.contains("spinball")
                || low.contains("glider")
                || low.contains("pivot")
                || low.contains("camera")
                || low.contains("hud")
                || low.equals("skull")
                || low.equals("portrait");
    }

    private static boolean isHeadFeatureToken(String low) {
        return low.startsWith("ear")
                || low.endsWith("_ear")
                || low.contains("shnoz")
                || low.contains("snout")
                || low.contains("muzzle")
                || low.contains("beak")
                || low.contains("horn")
                || low.contains("antler")
                || low.contains("crest")
                || low.contains("antenna")
                || low.contains("whisker")
                || low.contains("topspine")
                || low.contains("midspine")
                || low.contains("midbase")
                || low.contains("bottomleftspine")
                || low.contains("bottomrightspine")
                || low.contains("topleftspine")
                || low.contains("toprightspine")
                || low.contains("quill")
                || low.contains("hair")
                || low.contains("ponytail")
                || low.contains("ahoge");
    }

    private static boolean isBodyFeatureToken(String low) {
        return low.contains("tail")
                || low.contains("wing")
                || low.contains("backspine")
                || low.contains("fin")
                || low.contains("cape")
                || low.contains("elytra")
                || low.contains("shell")
                || low.contains("spike");
    }

    private static boolean isHeadToken(String low) {
        return low.equals("head")
                || low.startsWith("head_")
                || low.endsWith("_head")
                || low.equals("face")
                || low.equals("neck")
                || low.equals("eyes")
                || low.contains("iris")
                || low.contains("eyelid")
                || low.equals("jaw")
                || low.equals("mouth");
    }

    private static boolean isLeftArmToken(String low) {
        if (low.contains("leg") || low.contains("foot") || low.contains("shin") || low.contains("boot") || low.contains("shoe")) {
            return false;
        }
        return low.equals("leftarm")
                || low.equals("left_arm")
                || low.equals("arm_l")
                || low.equals("arml")
                || low.equals("l_arm")
                || low.equals("larm")
                || low.equals("lowerarml")
                || low.equals("handl")
                || low.equals("left_hand")
                || low.equals("lefthand")
                || ((low.contains("left") || low.endsWith("_l") || low.startsWith("l_"))
                && (low.contains("arm") || low.contains("hand") || low.contains("glove") || low.contains("wrist") || low.contains("cuff") || low.contains("sleeve")));
    }

    private static boolean isRightArmToken(String low) {
        if (low.contains("leg") || low.contains("foot") || low.contains("shin") || low.contains("boot") || low.contains("shoe")) {
            return false;
        }
        return low.equals("rightarm")
                || low.equals("right_arm")
                || low.equals("arm_r")
                || low.equals("armr")
                || low.equals("r_arm")
                || low.equals("rarm")
                || low.equals("lowerarmr")
                || low.equals("handr")
                || low.equals("right_hand")
                || low.equals("righthand")
                || ((low.contains("right") || low.endsWith("_r") || low.startsWith("r_"))
                && (low.contains("arm") || low.contains("hand") || low.contains("glove") || low.contains("wrist") || low.contains("cuff") || low.contains("sleeve")));
    }

    private static boolean isLeftLegToken(String low) {
        return low.equals("leftleg")
                || low.equals("left_leg")
                || low.equals("leg_l")
                || low.equals("legl")
                || low.equals("l_leg")
                || low.equals("lleg")
                || low.equals("lshin")
                || low.equals("lfoot")
                || low.equals("leftfoot")
                || low.equals("left_foot")
                || low.equals("leftthigh")
                || low.equals("left_thigh")
                || low.equals("lshoe")
                || low.equals("leftshoe")
                || low.equals("left_shoe")
                || low.equals("shoel")
                || low.equals("lboot")
                || low.equals("leftboot")
                || low.equals("left_boot")
                || low.equals("bootl")
                || ((low.contains("left") || low.endsWith("_l") || low.startsWith("l_"))
                && (low.contains("leg") || low.contains("foot") || low.contains("shoe") || low.contains("boot") || low.contains("sock") || low.contains("shin") || low.contains("calf") || low.contains("thigh") || low.contains("knee")));
    }

    private static boolean isRightLegToken(String low) {
        return low.equals("rightleg")
                || low.equals("right_leg")
                || low.equals("leg_r")
                || low.equals("legr")
                || low.equals("r_leg")
                || low.equals("rleg")
                || low.equals("rshin")
                || low.equals("rfoot")
                || low.equals("rightfoot")
                || low.equals("right_foot")
                || low.equals("rightthigh")
                || low.equals("right_thigh")
                || low.equals("rshoe")
                || low.equals("rightshoe")
                || low.equals("right_shoe")
                || low.equals("shoer")
                || low.equals("rboot")
                || low.equals("rightboot")
                || low.equals("right_boot")
                || low.equals("bootr")
                || ((low.contains("right") || low.endsWith("_r") || low.startsWith("r_"))
                && (low.contains("leg") || low.contains("foot") || low.contains("shoe") || low.contains("boot") || low.contains("sock") || low.contains("shin") || low.contains("calf") || low.contains("thigh") || low.contains("knee")));
    }

    private static boolean isTorsoToken(String low) {
        return low.equals("body")
                || low.equals("torso")
                || low.equals("chest")
                || low.equals("waist")
                || low.equals("hips")
                || low.equals("pelvis")
                || low.equals("abdomen")
                || low.equals("belly");
    }

    private static String normalizeToken(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
