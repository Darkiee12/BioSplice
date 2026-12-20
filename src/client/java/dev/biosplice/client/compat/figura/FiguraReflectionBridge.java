package dev.biosplice.client.compat.figura;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.BodyRegion;
import net.minecraft.nbt.CompoundTag;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

final class FiguraReflectionBridge {
    sealed interface FiguraPartRole permits
            FiguraPartRole.VanillaMimic,
            FiguraPartRole.HudOrWorld,
            FiguraPartRole.NonStandardRoot,
            FiguraPartRole.Unmapped {
        record VanillaMimic(BodyRegion region) implements FiguraPartRole {}

        record HudOrWorld() implements FiguraPartRole {
            static final HudOrWorld INSTANCE = new HudOrWorld();
        }

        record NonStandardRoot() implements FiguraPartRole {
            static final NonStandardRoot INSTANCE = new NonStandardRoot();
        }

        record Unmapped() implements FiguraPartRole {
            static final Unmapped INSTANCE = new Unmapped();
        }
    }

    private final Method getLoadedAvatarMethod;
    private final Method loadLocalAvatarMethod;
    private final Field panicField;
    private final Method getLocalAvatarDirMethod;
    private final Field avatarNbtField;
    private final Field avatarLoadedField;
    private final Field avatarScriptErrorField;
    private final Field avatarRendererField;
    private final Field avatarLuaRuntimeField;
    private final Field rendererRootField;
    private final Field partChildrenField;
    private final Field partParentTypeField;
    private final Field partCustomizationField;
    private final Field partPreRenderField;
    private final Field partMidRenderField;
    private final Method partSetVisibleMethod;
    private final Field customizationVisibleField;
    private final Field parentTypeIsPivotField;

    private FiguraReflectionBridge() throws ReflectiveOperationException {
        Class<?> avatarManagerCls = Class.forName("org.figuramc.figura.avatar.AvatarManager");
        Class<?> localFetcherCls = Class.forName("org.figuramc.figura.avatar.local.LocalAvatarFetcher");
        Class<?> avatarCls = Class.forName("org.figuramc.figura.avatar.Avatar");
        Class<?> rendererCls = Class.forName("org.figuramc.figura.model.rendering.FiguraRenderer");
        Class<?> modelPartCls = Class.forName("org.figuramc.figura.model.FiguraModelPart");
        Class<?> customizationCls = Class.forName("org.figuramc.figura.model.PartCustomization");
        Class<?> parentTypeCls = Class.forName("org.figuramc.figura.model.ParentType");

        this.getLoadedAvatarMethod = avatarManagerCls.getMethod("getLoadedAvatar", UUID.class);
        this.loadLocalAvatarMethod = findOptionalMethod(avatarManagerCls, "loadLocalAvatar", Path.class);
        this.panicField = findOptionalField(avatarManagerCls, "panic");
        this.getLocalAvatarDirMethod = findOptionalMethod(localFetcherCls, "getLocalAvatarDirectory");
        this.avatarNbtField = findOptionalField(avatarCls, "nbt");
        this.avatarLoadedField = findOptionalField(avatarCls, "loaded");
        this.avatarScriptErrorField = findOptionalField(avatarCls, "scriptError");
        this.avatarRendererField = findOptionalField(avatarCls, "renderer");
        this.avatarLuaRuntimeField = findOptionalField(avatarCls, "luaRuntime");
        this.rendererRootField = findOptionalField(rendererCls, "root");
        this.partChildrenField = findOptionalField(modelPartCls, "children");
        this.partParentTypeField = findOptionalField(modelPartCls, "parentType");
        this.partCustomizationField = findOptionalField(modelPartCls, "customization");
        this.partPreRenderField = findOptionalField(modelPartCls, "preRender");
        this.partMidRenderField = findOptionalField(modelPartCls, "midRender");
        this.partSetVisibleMethod = findOptionalMethod(modelPartCls, "setVisible", boolean.class);
        this.customizationVisibleField = findOptionalField(customizationCls, "visible");
        this.parentTypeIsPivotField = findOptionalField(parentTypeCls, "isPivot");
    }

    static Optional<FiguraReflectionBridge> tryCreate() {
        try {
            return Optional.of(new FiguraReflectionBridge());
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.warn("Figura/NoFigura reflection bridge unavailable, falling back to NoOp: {}", t.toString());
            return Optional.empty();
        }
    }

    private static Method findOptionalMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return cls.getMethod(name, params);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Field findOptionalField(Class<?> cls, String name) {
        try {
            return cls.getField(name);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    boolean isPanicEnabled() {
        if (panicField == null) {
            return false;
        }
        try {
            return panicField.getBoolean(null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    Path getLocalAvatarDirectory() {
        if (getLocalAvatarDirMethod == null) {
            return null;
        }
        try {
            Object res = getLocalAvatarDirMethod.invoke(null);
            return res instanceof Path p ? p : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    Object getLoadedAvatar(UUID owner) {
        if (owner == null || getLoadedAvatarMethod == null) {
            return null;
        }
        try {
            return getLoadedAvatarMethod.invoke(null, owner);
        } catch (Throwable ignored) {
            return null;
        }
    }

    boolean loadLocalAvatar(Path path) {
        if (path == null || loadLocalAvatarMethod == null) {
            return false;
        }
        try {
            loadLocalAvatarMethod.invoke(null, path);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean isAvatarLoaded(Object avatar) {
        if (avatar == null) {
            return false;
        }
        if (avatarLoadedField == null) {
            return true;
        }
        try {
            return avatarLoadedField.getBoolean(avatar);
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean hasScriptError(Object avatar) {
        if (avatar == null || avatarScriptErrorField == null) {
            return false;
        }
        try {
            return avatarScriptErrorField.getBoolean(avatar);
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean hasLuaScripts(Object avatar) {
        if (avatar == null) {
            return false;
        }
        try {
            if (avatarLuaRuntimeField != null && avatarLuaRuntimeField.get(avatar) != null) {
                return true;
            }
            if (avatarNbtField != null && avatarNbtField.get(avatar) instanceof CompoundTag tag) {
                return tag.contains("scripts");
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    boolean hasNbt(Object avatar) {
        if (avatar == null || avatarNbtField == null) {
            return false;
        }
        try {
            return avatarNbtField.get(avatar) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    Object getRendererRoot(Object avatar) {
        if (avatar == null || avatarRendererField == null || rendererRootField == null) {
            return null;
        }
        try {
            Object renderer = avatarRendererField.get(avatar);
            if (renderer == null) {
                return null;
            }
            return rendererRootField.get(renderer);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    List<Object> getPartChildren(Object part) {
        if (part == null || partChildrenField == null) {
            return List.of();
        }
        try {
            Object list = partChildrenField.get(part);
            if (list instanceof List<?> raw) {
                return (List<Object>) raw;
            }
        } catch (Throwable ignored) {
        }
        return List.of();
    }

    FiguraPartRole getPartRole(Object part) {
        if (part == null || partParentTypeField == null) {
            return FiguraPartRole.Unmapped.INSTANCE;
        }
        try {
            Object pt = partParentTypeField.get(part);
            String name = pt instanceof Enum<?> e ? e.name() : "None";
            return classifyParentType(name);
        } catch (Throwable ignored) {
            return FiguraPartRole.Unmapped.INSTANCE;
        }
    }

    static FiguraPartRole classifyParentType(String parentType) {
        return switch (parentType) {
            case "Head" -> new FiguraPartRole.VanillaMimic(BodyRegion.HEAD);
            case "Body" -> new FiguraPartRole.VanillaMimic(BodyRegion.TORSO);
            case "LeftArm" -> new FiguraPartRole.VanillaMimic(BodyRegion.LEFT_ARM);
            case "RightArm" -> new FiguraPartRole.VanillaMimic(BodyRegion.RIGHT_ARM);
            case "LeftLeg" -> new FiguraPartRole.VanillaMimic(BodyRegion.LEFT_LEG);
            case "RightLeg" -> new FiguraPartRole.VanillaMimic(BodyRegion.RIGHT_LEG);
            case "Cape" -> new FiguraPartRole.VanillaMimic(BodyRegion.CAPE);
            case "LeftElytra", "RightElytra" -> new FiguraPartRole.VanillaMimic(BodyRegion.ELYTRA);
            case "World", "Hud", "Camera" -> FiguraPartRole.HudOrWorld.INSTANCE;
            case "Skull", "Portrait", "Arrow", "Trident", "Item" -> FiguraPartRole.NonStandardRoot.INSTANCE;
            default -> FiguraPartRole.Unmapped.INSTANCE;
        };
    }

    boolean isParentTypePivot(Object part) {
        if (part == null || partParentTypeField == null || parentTypeIsPivotField == null) {
            return false;
        }
        try {
            Object pt = partParentTypeField.get(part);
            return pt != null && parentTypeIsPivotField.getBoolean(pt);
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean hasPartRenderCallback(Object part) {
        if (part == null) {
            return false;
        }
        try {
            if (partPreRenderField != null && partPreRenderField.get(part) != null) {
                return true;
            }
            if (partMidRenderField != null && partMidRenderField.get(part) != null) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    boolean getPartVisible(Object part) {
        if (part == null || partCustomizationField == null || customizationVisibleField == null) {
            return true;
        }
        try {
            Object cust = partCustomizationField.get(part);
            return cust == null || customizationVisibleField.getBoolean(cust);
        } catch (Throwable ignored) {
            return true;
        }
    }

    void setPartVisible(Object part, boolean visible) {
        if (part == null) {
            return;
        }
        try {
            if (partSetVisibleMethod != null) {
                partSetVisibleMethod.invoke(part, visible);
                return;
            }
            if (partCustomizationField != null && customizationVisibleField != null) {
                Object cust = partCustomizationField.get(part);
                if (cust != null) {
                    customizationVisibleField.setBoolean(cust, visible);
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
