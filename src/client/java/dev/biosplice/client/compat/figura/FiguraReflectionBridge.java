package dev.biosplice.client.compat.figura;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.BodyRegion;
import net.minecraft.nbt.CompoundTag;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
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
    private final Field loadedUsersField;
    private final Field fetchedUsersField;
    private final Method clearAvatarsMethod;
    private final Constructor<?> userDataCtor;
    private final Method localLoaderLoadMethod;
    private final Method uiDrawEntityMethod;
    private final Object figuraGuiRenderMode;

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
        this.loadedUsersField = findOptionalDeclaredField(avatarManagerCls, "LOADED_USERS");
        this.fetchedUsersField = findOptionalDeclaredField(avatarManagerCls, "FETCHED_USERS");
        this.clearAvatarsMethod = findOptionalMethod(avatarManagerCls, "clearAvatars", UUID.class);
        Class<?> userDataCls = findOptionalClass("org.figuramc.figura.avatar.UserData");
        this.userDataCtor = userDataCls != null ? findOptionalCtor(userDataCls, UUID.class) : null;
        Class<?> localLoaderCls = findOptionalClass("org.figuramc.figura.avatar.local.LocalAvatarLoader");
        this.localLoaderLoadMethod = (localLoaderCls != null && userDataCls != null)
                ? findOptionalMethod(localLoaderCls, "loadAvatar", Path.class, userDataCls)
                : null;
        Class<?> uiHelperCls = findOptionalClass("org.figuramc.figura.utils.ui.UIHelper");
        Class<?> renderModeCls = findOptionalClass("org.figuramc.figura.model.rendering.EntityRenderMode");
        this.uiDrawEntityMethod = (uiHelperCls != null && renderModeCls != null)
                ? findOptionalMethod(
                        uiHelperCls,
                        "drawEntity",
                        float.class,
                        float.class,
                        float.class,
                        float.class,
                        float.class,
                        LivingEntity.class,
                        GuiGraphicsExtractor.class,
                        Vector3f.class,
                        renderModeCls,
                        int.class,
                        int.class,
                        int.class,
                        int.class
                )
                : null;
        this.figuraGuiRenderMode = resolveEnumConstant(renderModeCls, "FIGURA_GUI");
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

    private static Field findOptionalDeclaredField(Class<?> cls, String name) {
        try {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Class<?> findOptionalClass(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Constructor<?> findOptionalCtor(Class<?> cls, Class<?>... params) {
        try {
            return cls.getConstructor(params);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Object resolveEnumConstant(Class<?> enumCls, String constantName) {
        if (enumCls == null || !enumCls.isEnum()) {
            return null;
        }
        Object[] constants = enumCls.getEnumConstants();
        if (constants == null) {
            return null;
        }
        for (Object c : constants) {
            if (c instanceof Enum<?> e && e.name().equals(constantName)) {
                return c;
            }
        }
        return null;
    }

    boolean supportsGuiPreview() {
        return loadedUsersField != null
                && fetchedUsersField != null
                && clearAvatarsMethod != null
                && userDataCtor != null
                && localLoaderLoadMethod != null
                && uiDrawEntityMethod != null
                && figuraGuiRenderMode != null;
    }

    @SuppressWarnings("unchecked")
    boolean loadPreviewAvatar(UUID previewUuid, Path sourcePath) {
        if (!supportsGuiPreview() || previewUuid == null || sourcePath == null) {
            return false;
        }
        try {
            clearAvatarsMethod.invoke(null, previewUuid);
            Object fetchedObj = fetchedUsersField.get(null);
            if (fetchedObj instanceof Set<?> fetched) {
                ((Set<UUID>) fetched).add(previewUuid);
            }
            Object loadedObj = loadedUsersField.get(null);
            if (!(loadedObj instanceof Map<?, ?> rawMap)) {
                return false;
            }
            Map<UUID, Object> loadedMap = (Map<UUID, Object>) rawMap;
            Object userData = userDataCtor.newInstance(previewUuid);
            loadedMap.put(previewUuid, userData);
            localLoaderLoadMethod.invoke(null, sourcePath, userData);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    void clearPreviewAvatar(UUID previewUuid) {
        if (previewUuid == null) {
            return;
        }
        try {
            if (clearAvatarsMethod != null) {
                clearAvatarsMethod.invoke(null, previewUuid);
            }
            if (loadedUsersField != null && loadedUsersField.get(null) instanceof Map<?, ?> rawMap) {
                ((Map<UUID, Object>) rawMap).remove(previewUuid);
            }
            if (fetchedUsersField != null && fetchedUsersField.get(null) instanceof Set<?> rawSet) {
                ((Set<UUID>) rawSet).remove(previewUuid);
            }
        } catch (Throwable ignored) {
        }
    }

    boolean drawPreviewEntity(
            GuiGraphicsExtractor g,
            LivingEntity entity,
            float centerX,
            float centerY,
            float scale,
            float pitch,
            float yaw,
            int x0,
            int y0,
            int x1,
            int y1
    ) {
        if (uiDrawEntityMethod == null || figuraGuiRenderMode == null || entity == null || g == null) {
            return false;
        }
        try {
            uiDrawEntityMethod.invoke(
                    null,
                    centerX,
                    centerY,
                    scale,
                    pitch,
                    yaw,
                    entity,
                    g,
                    new Vector3f(),
                    figuraGuiRenderMode,
                    x0,
                    y0,
                    x1,
                    y1
            );
            return true;
        } catch (Throwable ignored) {
            return false;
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
