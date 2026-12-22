package dev.biosplice.client.compat.figura;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.BodyRegion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

final class FiguraReflectionBridge {
    sealed interface FiguraPartRole permits
            FiguraPartRole.VanillaMimic,
            FiguraPartRole.HudOrWorld,
            FiguraPartRole.NonStandardRoot,
            FiguraPartRole.Unmapped {
        record VanillaMimic(BodyRegion region) implements FiguraPartRole {}
        enum HudOrWorld implements FiguraPartRole { INSTANCE }
        enum NonStandardRoot implements FiguraPartRole { INSTANCE }
        enum Unmapped implements FiguraPartRole { INSTANCE }
    }

    sealed interface RefField permits RefField.Missing, RefField.Bound {
        enum Missing implements RefField { INSTANCE }
        record Bound(Field field) implements RefField {}
    }

    sealed interface RefMethod permits RefMethod.Missing, RefMethod.Bound {
        enum Missing implements RefMethod { INSTANCE }
        record Bound(Method method) implements RefMethod {}
    }

    sealed interface RefClass permits RefClass.Missing, RefClass.Bound {
        enum Missing implements RefClass { INSTANCE }
        record Bound(Class<?> type) implements RefClass {}
    }

    sealed interface PreviewBinding permits PreviewBinding.Unavailable, PreviewBinding.Ready {
        enum Unavailable implements PreviewBinding { INSTANCE }
        record Ready(
                Field loadedUsersField,
                Field fetchedUsersField,
                Method clearAvatarsMethod,
                Constructor<?> userDataCtor,
                Method localLoaderLoadMethod,
                Method uiDrawEntityMethod,
                Object guiRenderMode
        ) implements PreviewBinding {}
    }

    sealed interface AvatarLookup permits AvatarLookup.Absent, AvatarLookup.Loaded {
        enum Absent implements AvatarLookup { INSTANCE }
        record Loaded(Object avatar) implements AvatarLookup {}
    }

    sealed interface ObjectLookup permits ObjectLookup.Absent, ObjectLookup.Present {
        enum Absent implements ObjectLookup { INSTANCE }
        record Present(Object value) implements ObjectLookup {}
    }

    sealed interface DirLookup permits DirLookup.Missing, DirLookup.Found {
        enum Missing implements DirLookup { INSTANCE }
        record Found(Path path) implements DirLookup {}
    }

    private final Method getLoadedAvatarMethod;
    private final RefMethod loadLocalAvatarMethod;
    private final RefField panicField;
    private final RefMethod getLocalAvatarDirMethod;
    private final RefField avatarNbtField;
    private final RefField avatarLoadedField;
    private final RefField avatarScriptErrorField;
    private final RefField avatarRendererField;
    private final RefField avatarLuaRuntimeField;
    private final RefField rendererRootField;
    private final RefField partChildrenField;
    private final RefField partParentTypeField;
    private final RefField partCustomizationField;
    private final RefField partPreRenderField;
    private final RefField partMidRenderField;
    private final RefMethod partSetVisibleMethod;
    private final RefField customizationVisibleField;
    private final RefField parentTypeIsPivotField;
    private final RefField avatarInitField;
    private final RefMethod avatarRunMethod;
    private final RefMethod instructionsPostMethod;
    private final RefMethod luaRuntimeGetUserMethod;
    private final RefMethod luaRuntimeSetUserMethod;
    private final RefMethod permissionSetDefaultMethod;
    private final RefField permissionPlayersField;
    private final RefField permissionBackendCheckedField;
    private final ObjectLookup maxPermissionCategory;
    private final PreviewBinding previewBinding;

    private FiguraReflectionBridge() throws ReflectiveOperationException {
        Class<?> avatarManagerCls = Class.forName("org.figuramc.figura.avatar.AvatarManager");
        Class<?> localFetcherCls = Class.forName("org.figuramc.figura.avatar.local.LocalAvatarFetcher");
        Class<?> avatarCls = Class.forName("org.figuramc.figura.avatar.Avatar");
        Class<?> rendererCls = Class.forName("org.figuramc.figura.model.rendering.FiguraRenderer");
        Class<?> modelPartCls = Class.forName("org.figuramc.figura.model.FiguraModelPart");
        Class<?> customizationCls = Class.forName("org.figuramc.figura.model.PartCustomization");
        Class<?> parentTypeCls = Class.forName("org.figuramc.figura.model.ParentType");

        this.getLoadedAvatarMethod = avatarManagerCls.getMethod("getLoadedAvatar", UUID.class);
        this.loadLocalAvatarMethod = findMethod(avatarManagerCls, "loadLocalAvatar", Path.class);
        this.panicField = findField(avatarManagerCls, "panic");
        this.getLocalAvatarDirMethod = findMethod(localFetcherCls, "getLocalAvatarDirectory");
        this.avatarNbtField = findField(avatarCls, "nbt");
        this.avatarLoadedField = findField(avatarCls, "loaded");
        this.avatarScriptErrorField = findField(avatarCls, "scriptError");
        this.avatarRendererField = findField(avatarCls, "renderer");
        this.avatarLuaRuntimeField = findField(avatarCls, "luaRuntime");
        this.rendererRootField = findField(rendererCls, "root");
        this.partChildrenField = findField(modelPartCls, "children");
        this.partParentTypeField = findField(modelPartCls, "parentType");
        this.partCustomizationField = findField(modelPartCls, "customization");
        this.partPreRenderField = findField(modelPartCls, "preRender");
        this.partMidRenderField = findField(modelPartCls, "midRender");
        this.partSetVisibleMethod = findMethod(modelPartCls, "setVisible", boolean.class);
        this.customizationVisibleField = findField(customizationCls, "visible");
        this.parentTypeIsPivotField = findField(parentTypeCls, "isPivot");
        this.avatarInitField = findField(avatarCls, "init");
        RefClass instructionsCls = findClass("org.figuramc.figura.avatar.Avatar$Instructions");
        if (instructionsCls instanceof RefClass.Bound(Class<?> instrType)) {
            this.avatarRunMethod = findMethod(avatarCls, "run", Object.class, instrType, Object[].class);
            this.instructionsPostMethod = findMethod(instrType, "post");
        } else {
            this.avatarRunMethod = RefMethod.Missing.INSTANCE;
            this.instructionsPostMethod = RefMethod.Missing.INSTANCE;
        }
        RefClass luaRuntimeCls = findClass("org.figuramc.figura.lua.FiguraLuaRuntime");
        if (luaRuntimeCls instanceof RefClass.Bound(Class<?> luaType)) {
            this.luaRuntimeGetUserMethod = findMethod(luaType, "getUser");
            this.luaRuntimeSetUserMethod = findMethod(luaType, "setUser", Entity.class);
        } else {
            this.luaRuntimeGetUserMethod = RefMethod.Missing.INSTANCE;
            this.luaRuntimeSetUserMethod = RefMethod.Missing.INSTANCE;
        }
        RefClass permManagerCls = findClass("org.figuramc.figura.permissions.PermissionManager");
        RefClass permCategoryCls = findClass("org.figuramc.figura.permissions.Permissions$Category");
        if (permManagerCls instanceof RefClass.Bound(Class<?> pmType)
                && permCategoryCls instanceof RefClass.Bound(Class<?> catType)) {
            this.permissionSetDefaultMethod = findMethod(pmType, "setDefaultFor", UUID.class, catType);
            this.permissionPlayersField = findDeclaredField(pmType, "PLAYERS");
            this.permissionBackendCheckedField = findDeclaredField(pmType, "BACKEND_CHECKED");
            this.maxPermissionCategory = resolveEnumConstant(catType, "MAX");
        } else {
            this.permissionSetDefaultMethod = RefMethod.Missing.INSTANCE;
            this.permissionPlayersField = RefField.Missing.INSTANCE;
            this.permissionBackendCheckedField = RefField.Missing.INSTANCE;
            this.maxPermissionCategory = ObjectLookup.Absent.INSTANCE;
        }
        this.previewBinding = resolvePreviewBinding(avatarManagerCls);
    }

    private static PreviewBinding resolvePreviewBinding(Class<?> avatarManagerCls) {
        RefField loadedUsers = findDeclaredField(avatarManagerCls, "LOADED_USERS");
        RefField fetchedUsers = findDeclaredField(avatarManagerCls, "FETCHED_USERS");
        RefMethod clearAvatars = findMethod(avatarManagerCls, "clearAvatars", UUID.class);
        RefClass userDataCls = findClass("org.figuramc.figura.avatar.UserData");
        RefClass localLoaderCls = findClass("org.figuramc.figura.avatar.local.LocalAvatarLoader");
        RefClass uiHelperCls = findClass("org.figuramc.figura.utils.ui.UIHelper");
        RefClass renderModeCls = findClass("org.figuramc.figura.model.rendering.EntityRenderMode");

        if (!(loadedUsers instanceof RefField.Bound(Field loadedF))
                || !(fetchedUsers instanceof RefField.Bound(Field fetchedF))
                || !(clearAvatars instanceof RefMethod.Bound(Method clearM))
                || !(userDataCls instanceof RefClass.Bound(Class<?> udType))
                || !(localLoaderCls instanceof RefClass.Bound(Class<?> loaderType))
                || !(uiHelperCls instanceof RefClass.Bound(Class<?> uiType))
                || !(renderModeCls instanceof RefClass.Bound(Class<?> modeType))) {
            return PreviewBinding.Unavailable.INSTANCE;
        }
        if (!(findMethod(loaderType, "loadAvatar", Path.class, udType) instanceof RefMethod.Bound(Method loadM))
                || !(findMethod(
                        uiType,
                        "drawEntity",
                        float.class,
                        float.class,
                        float.class,
                        float.class,
                        float.class,
                        LivingEntity.class,
                        GuiGraphicsExtractor.class,
                        Vector3f.class,
                        modeType,
                        int.class,
                        int.class,
                        int.class,
                        int.class
                ) instanceof RefMethod.Bound(Method drawM))
                || !(resolveEnumConstant(modeType, "FIGURA_GUI") instanceof ObjectLookup.Present(Object modeVal))) {
            return PreviewBinding.Unavailable.INSTANCE;
        }
        try {
            Constructor<?> udCtor = udType.getConstructor(UUID.class);
            return new PreviewBinding.Ready(loadedF, fetchedF, clearM, udCtor, loadM, drawM, modeVal);
        } catch (ReflectiveOperationException ignored) {
            return PreviewBinding.Unavailable.INSTANCE;
        }
    }

    static Optional<FiguraReflectionBridge> tryCreate() {
        try {
            return Optional.of(new FiguraReflectionBridge());
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.warn("Figura/NoFigura reflection bridge unavailable, falling back to NoOp: {}", t.toString());
            return Optional.empty();
        }
    }

    private static RefMethod findMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return new RefMethod.Bound(cls.getMethod(name, params));
        } catch (ReflectiveOperationException ignored) {
            return RefMethod.Missing.INSTANCE;
        }
    }

    private static RefField findField(Class<?> cls, String name) {
        try {
            return new RefField.Bound(cls.getField(name));
        } catch (ReflectiveOperationException ignored) {
            return RefField.Missing.INSTANCE;
        }
    }

    private static RefField findDeclaredField(Class<?> cls, String name) {
        try {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return new RefField.Bound(f);
        } catch (ReflectiveOperationException ignored) {
            return RefField.Missing.INSTANCE;
        }
    }

    private static RefClass findClass(String name) {
        try {
            return new RefClass.Bound(Class.forName(name));
        } catch (Throwable ignored) {
            return RefClass.Missing.INSTANCE;
        }
    }

    private static ObjectLookup resolveEnumConstant(Class<?> enumCls, String constantName) {
        if (!enumCls.isEnum()) {
            return ObjectLookup.Absent.INSTANCE;
        }
        Object[] constants = enumCls.getEnumConstants();
        if (constants == null) {
            return ObjectLookup.Absent.INSTANCE;
        }
        for (Object c : constants) {
            if (c instanceof Enum<?> e && e.name().equals(constantName)) {
                return new ObjectLookup.Present(c);
            }
        }
        return ObjectLookup.Absent.INSTANCE;
    }

    boolean supportsGuiPreview() {
        return previewBinding instanceof PreviewBinding.Ready;
    }

    @SuppressWarnings("unchecked")
    boolean loadPreviewAvatar(UUID previewUuid, Path sourcePath) {
        if (!(previewBinding instanceof PreviewBinding.Ready ready)) {
            return false;
        }
        try {
            grantPreviewPermissions(previewUuid);
            ready.clearAvatarsMethod().invoke(null, previewUuid);
            if (ready.fetchedUsersField().get(null) instanceof Set<?> fetched) {
                ((Set<UUID>) fetched).add(previewUuid);
            }
            if (!(ready.loadedUsersField().get(null) instanceof Map<?, ?> rawMap)) {
                return false;
            }
            Map<UUID, Object> loadedMap = (Map<UUID, Object>) rawMap;
            Object userData = ready.userDataCtor().newInstance(previewUuid);
            loadedMap.put(previewUuid, userData);
            ready.localLoaderLoadMethod().invoke(null, sourcePath, userData);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    void clearPreviewAvatar(UUID previewUuid) {
        if (!(previewBinding instanceof PreviewBinding.Ready ready)) {
            return;
        }
        try {
            ready.clearAvatarsMethod().invoke(null, previewUuid);
            if (ready.loadedUsersField().get(null) instanceof Map<?, ?> rawMap) {
                ((Map<UUID, Object>) rawMap).remove(previewUuid);
            }
            if (ready.fetchedUsersField().get(null) instanceof Set<?> rawSet) {
                ((Set<UUID>) rawSet).remove(previewUuid);
            }
            revokePreviewPermissions(previewUuid);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private void grantPreviewPermissions(UUID previewUuid) {
        if (permissionSetDefaultMethod instanceof RefMethod.Bound(Method setDef)
                && maxPermissionCategory instanceof ObjectLookup.Present(Object maxCat)) {
            try {
                if (permissionBackendCheckedField instanceof RefField.Bound(Field checkedF)
                        && checkedF.get(null) instanceof Set<?> rawChecked) {
                    ((Set<UUID>) rawChecked).remove(previewUuid);
                }
                if (permissionPlayersField instanceof RefField.Bound(Field playersF)
                        && playersF.get(null) instanceof Map<?, ?> rawPlayers) {
                    ((Map<UUID, ?>) rawPlayers).remove(previewUuid);
                }
                setDef.invoke(null, previewUuid, maxCat);
            } catch (Throwable ignored) {
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void revokePreviewPermissions(UUID previewUuid) {
        try {
            if (permissionPlayersField instanceof RefField.Bound(Field playersF)
                    && playersF.get(null) instanceof Map<?, ?> rawPlayers) {
                ((Map<UUID, ?>) rawPlayers).remove(previewUuid);
            }
            if (permissionBackendCheckedField instanceof RefField.Bound(Field checkedF)
                    && checkedF.get(null) instanceof Set<?> rawChecked) {
                ((Set<UUID>) rawChecked).remove(previewUuid);
            }
        } catch (Throwable ignored) {
        }
    }

    private void ensurePreviewEntityBound(LivingEntity entity) {
        if (!(getLoadedAvatar(entity.getUUID()) instanceof AvatarLookup.Loaded(Object avatar))) {
            return;
        }
        if (!(avatarLuaRuntimeField instanceof RefField.Bound(Field luaField))
                || !(luaRuntimeGetUserMethod instanceof RefMethod.Bound(Method getUser))
                || !(luaRuntimeSetUserMethod instanceof RefMethod.Bound(Method setUser))) {
            return;
        }
        try {
            Object luaRuntime = luaField.get(avatar);
            if (luaRuntime == null) {
                return;
            }
            if (getUser.invoke(luaRuntime) == null) {
                setUser.invoke(luaRuntime, entity);
                if (avatarInitField instanceof RefField.Bound(Field initField)
                        && instructionsPostMethod instanceof RefMethod.Bound(Method postM)
                        && avatarRunMethod instanceof RefMethod.Bound(Method runM)) {
                    Object initInstr = initField.get(avatar);
                    if (initInstr != null) {
                        Object posted = postM.invoke(initInstr);
                        runM.invoke(avatar, "ENTITY_INIT", posted, new Object[0]);
                    }
                }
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
        if (!(previewBinding instanceof PreviewBinding.Ready ready)) {
            return false;
        }
        ensurePreviewEntityBound(entity);
        try {
            ready.uiDrawEntityMethod().invoke(
                    null,
                    centerX,
                    centerY,
                    scale,
                    pitch,
                    yaw,
                    entity,
                    g,
                    new Vector3f(),
                    ready.guiRenderMode(),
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
        if (!(panicField instanceof RefField.Bound(Field field))) {
            return false;
        }
        try {
            return field.getBoolean(null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    DirLookup getLocalAvatarDirectory() {
        if (!(getLocalAvatarDirMethod instanceof RefMethod.Bound(Method method))) {
            return DirLookup.Missing.INSTANCE;
        }
        try {
            return method.invoke(null) instanceof Path p ? new DirLookup.Found(p) : DirLookup.Missing.INSTANCE;
        } catch (Throwable ignored) {
            return DirLookup.Missing.INSTANCE;
        }
    }

    AvatarLookup getLoadedAvatar(UUID owner) {
        try {
            Object res = getLoadedAvatarMethod.invoke(null, owner);
            return res != null ? new AvatarLookup.Loaded(res) : AvatarLookup.Absent.INSTANCE;
        } catch (Throwable ignored) {
            return AvatarLookup.Absent.INSTANCE;
        }
    }

    boolean loadLocalAvatar(Path path) {
        if (!(loadLocalAvatarMethod instanceof RefMethod.Bound(Method method))) {
            return false;
        }
        try {
            method.invoke(null, path);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean isAvatarLoaded(Object avatar) {
        if (!(avatarLoadedField instanceof RefField.Bound(Field field))) {
            return true;
        }
        try {
            return field.getBoolean(avatar);
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean hasScriptError(Object avatar) {
        if (!(avatarScriptErrorField instanceof RefField.Bound(Field field))) {
            return false;
        }
        try {
            return field.getBoolean(avatar);
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean hasLuaScripts(Object avatar) {
        try {
            if (avatarLuaRuntimeField instanceof RefField.Bound(Field luaField) && luaField.get(avatar) != null) {
                return true;
            }
            if (avatarNbtField instanceof RefField.Bound(Field nbtField)
                    && nbtField.get(avatar) instanceof CompoundTag tag) {
                return tag.contains("scripts");
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    boolean hasNbt(Object avatar) {
        if (!(avatarNbtField instanceof RefField.Bound(Field field))) {
            return false;
        }
        try {
            return field.get(avatar) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    ObjectLookup getRendererRoot(Object avatar) {
        if (!(avatarRendererField instanceof RefField.Bound(Field rendererF))
                || !(rendererRootField instanceof RefField.Bound(Field rootF))) {
            return ObjectLookup.Absent.INSTANCE;
        }
        try {
            Object renderer = rendererF.get(avatar);
            if (renderer == null) {
                return ObjectLookup.Absent.INSTANCE;
            }
            Object root = rootF.get(renderer);
            return root != null ? new ObjectLookup.Present(root) : ObjectLookup.Absent.INSTANCE;
        } catch (Throwable ignored) {
            return ObjectLookup.Absent.INSTANCE;
        }
    }

    @SuppressWarnings("unchecked")
    List<Object> getPartChildren(Object part) {
        if (!(partChildrenField instanceof RefField.Bound(Field field))) {
            return List.of();
        }
        try {
            return field.get(part) instanceof List<?> raw ? (List<Object>) raw : List.of();
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    FiguraPartRole getPartRole(Object part) {
        if (!(partParentTypeField instanceof RefField.Bound(Field field))) {
            return FiguraPartRole.Unmapped.INSTANCE;
        }
        try {
            Object pt = field.get(part);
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
        if (!(partParentTypeField instanceof RefField.Bound(Field ptF))
                || !(parentTypeIsPivotField instanceof RefField.Bound(Field pivotF))) {
            return false;
        }
        try {
            Object pt = ptF.get(part);
            return pt != null && pivotF.getBoolean(pt);
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean hasPartRenderCallback(Object part) {
        try {
            if (partPreRenderField instanceof RefField.Bound(Field preF) && preF.get(part) != null) {
                return true;
            }
            if (partMidRenderField instanceof RefField.Bound(Field midF) && midF.get(part) != null) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    boolean getPartVisible(Object part) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))
                || !(customizationVisibleField instanceof RefField.Bound(Field visF))) {
            return true;
        }
        try {
            Object cust = custF.get(part);
            return cust == null || visF.getBoolean(cust);
        } catch (Throwable ignored) {
            return true;
        }
    }

    void setPartVisible(Object part, boolean visible) {
        try {
            if (partSetVisibleMethod instanceof RefMethod.Bound(Method method)) {
                method.invoke(part, visible);
                return;
            }
            if (partCustomizationField instanceof RefField.Bound(Field custF)
                    && customizationVisibleField instanceof RefField.Bound(Field visF)) {
                Object cust = custF.get(part);
                if (cust != null) {
                    visF.setBoolean(cust, visible);
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
