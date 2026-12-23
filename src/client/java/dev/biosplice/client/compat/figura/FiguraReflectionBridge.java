package dev.biosplice.client.compat.figura;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.BodyRegion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

    sealed interface LoadErrorLookup permits LoadErrorLookup.None, LoadErrorLookup.Error {
        enum None implements LoadErrorLookup { INSTANCE }
        record Error(String message) implements LoadErrorLookup {}
    }

    sealed interface AlphaValue permits AlphaValue.Inherited, AlphaValue.Custom {
        enum Inherited implements AlphaValue { INSTANCE }
        record Custom(float value) implements AlphaValue {}
    }

    sealed interface NativeImageLookup permits NativeImageLookup.Absent, NativeImageLookup.Present {
        enum Absent implements NativeImageLookup { INSTANCE }
        record Present(NativeImage image) implements NativeImageLookup {}
    }

    record Vec3d(double x, double y, double z) {
        static final Vec3d ONE = new Vec3d(1.0, 1.0, 1.0);
        static final Vec3d ZERO = new Vec3d(0.0, 0.0, 0.0);
    }

    record RawVertex(float x, float y, float z, float u, float v) {}

    private final Method getLoadedAvatarMethod;
    private final RefMethod loadLocalAvatarMethod;
    private final RefField loadedUsersField;
    private final RefField fetchedUsersField;
    private final RefMethod clearAvatarsMethod;
    private final RefMethod localLoaderLoadMethod;
    private final RefMethod localLoaderGetErrorMethod;
    private final RefField panicField;
    private final RefMethod getLocalAvatarDirMethod;
    private final RefField avatarNbtField;
    private final RefField avatarLoadedField;
    private final RefField avatarScriptErrorField;
    private final RefField avatarRendererField;
    private final RefField avatarLuaRuntimeField;
    private final RefMethod avatarFirstPersonRenderMethod;
    private final RefField rendererRootField;
    private final RefField rendererTextureSetsField;
    private final RefField rendererTexturesField;
    private final RefField partNameField;
    private final RefField partChildrenField;
    private final RefField partParentTypeField;
    private final RefField partCustomizationField;
    private final RefField partVerticesField;
    private final RefField partPreRenderField;
    private final RefField partMidRenderField;
    private final RefMethod partSetVisibleMethod;
    private final RefField customizationVisibleField;
    private final RefField customizationAlphaField;
    private final RefMethod customizationGetPosMethod;
    private final RefMethod customizationGetOffsetPosMethod;
    private final RefMethod customizationGetAnimPosMethod;
    private final RefMethod customizationGetScaleMethod;
    private final RefMethod customizationGetOffsetScaleMethod;
    private final RefMethod customizationGetAnimScaleMethod;
    private final RefMethod customizationOffsetScaleMethod;
    private final RefMethod customizationGetPivotMethod;
    private final RefMethod customizationGetOffsetPivotMethod;
    private final RefMethod customizationRecalculateMethod;
    private final RefMethod customizationGetPositionMatrixMethod;
    private final RefField customizationPositionMatrixField;
    private final RefField mat4V11Field;
    private final RefField mat4V12Field;
    private final RefField mat4V13Field;
    private final RefField mat4V14Field;
    private final RefField mat4V21Field;
    private final RefField mat4V22Field;
    private final RefField mat4V23Field;
    private final RefField mat4V24Field;
    private final RefField mat4V31Field;
    private final RefField mat4V32Field;
    private final RefField mat4V33Field;
    private final RefField mat4V34Field;
    private final RefField vec3XField;
    private final RefField vec3YField;
    private final RefField vec3ZField;
    private final RefField vertexXField;
    private final RefField vertexYField;
    private final RefField vertexZField;
    private final RefField vertexUField;
    private final RefField vertexVField;
    private final RefField textureSetTexturesField;
    private final RefMethod figuraTextureCopyMethod;
    private final RefMethod figuraTextureUpdateMethod;
    private final RefField figuraTextureNativeImageField;
    private final RefField figuraTextureClosedField;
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
        this.loadedUsersField = findDeclaredField(avatarManagerCls, "LOADED_USERS");
        this.fetchedUsersField = findDeclaredField(avatarManagerCls, "FETCHED_USERS");
        this.clearAvatarsMethod = findMethod(avatarManagerCls, "clearAvatars", UUID.class);
        RefClass localLoaderCls = findClass("org.figuramc.figura.avatar.local.LocalAvatarLoader");
        RefClass userDataCls = findClass("org.figuramc.figura.avatar.UserData");
        if (localLoaderCls instanceof RefClass.Bound(Class<?> loaderType)) {
            this.localLoaderGetErrorMethod = findMethod(loaderType, "getLoadError");
            this.localLoaderLoadMethod = userDataCls instanceof RefClass.Bound(Class<?> udType)
                    ? findMethod(loaderType, "loadAvatar", Path.class, udType)
                    : RefMethod.Missing.INSTANCE;
        } else {
            this.localLoaderGetErrorMethod = RefMethod.Missing.INSTANCE;
            this.localLoaderLoadMethod = RefMethod.Missing.INSTANCE;
        }
        this.panicField = findField(avatarManagerCls, "panic");
        this.getLocalAvatarDirMethod = findMethod(localFetcherCls, "getLocalAvatarDirectory");
        this.avatarNbtField = findField(avatarCls, "nbt");
        this.avatarLoadedField = findField(avatarCls, "loaded");
        this.avatarScriptErrorField = findField(avatarCls, "scriptError");
        this.avatarRendererField = findField(avatarCls, "renderer");
        this.avatarLuaRuntimeField = findField(avatarCls, "luaRuntime");
        this.avatarFirstPersonRenderMethod = findMethod(
                avatarCls,
                "firstPersonRender",
                PoseStack.class,
                SubmitNodeCollector.class,
                Player.class,
                PlayerModel.class,
                ModelPart.class,
                int.class,
                float.class
        );
        this.rendererRootField = findField(rendererCls, "root");
        this.rendererTextureSetsField = findDeclaredField(rendererCls, "textureSets");
        this.rendererTexturesField = findField(rendererCls, "textures");
        this.partNameField = findField(modelPartCls, "name");
        this.partChildrenField = findField(modelPartCls, "children");
        this.partParentTypeField = findField(modelPartCls, "parentType");
        this.partCustomizationField = findField(modelPartCls, "customization");
        this.partVerticesField = findField(modelPartCls, "vertices");
        this.partPreRenderField = findField(modelPartCls, "preRender");
        this.partMidRenderField = findField(modelPartCls, "midRender");
        this.partSetVisibleMethod = findMethod(modelPartCls, "setVisible", boolean.class);
        this.customizationVisibleField = findField(customizationCls, "visible");
        this.customizationAlphaField = findField(customizationCls, "alpha");
        this.customizationGetPosMethod = findMethod(customizationCls, "getPos");
        this.customizationGetOffsetPosMethod = findMethod(customizationCls, "getOffsetPos");
        this.customizationGetAnimPosMethod = findMethod(customizationCls, "getAnimPos");
        this.customizationGetScaleMethod = findMethod(customizationCls, "getScale");
        this.customizationGetOffsetScaleMethod = findMethod(customizationCls, "getOffsetScale");
        this.customizationGetAnimScaleMethod = findMethod(customizationCls, "getAnimScale");
        this.customizationOffsetScaleMethod = findMethod(customizationCls, "offsetScale", double.class, double.class, double.class);
        this.customizationGetPivotMethod = findMethod(customizationCls, "getPivot");
        this.customizationGetOffsetPivotMethod = findMethod(customizationCls, "getOffsetPivot");
        this.customizationRecalculateMethod = findMethod(customizationCls, "recalculate");
        this.customizationGetPositionMatrixMethod = findMethod(customizationCls, "getPositionMatrix");
        this.customizationPositionMatrixField = findField(customizationCls, "positionMatrix");
        RefClass mat4Cls = findClass("org.figuramc.figura.math.matrix.FiguraMat4");
        if (mat4Cls instanceof RefClass.Bound(Class<?> matType)) {
            this.mat4V11Field = findField(matType, "v11");
            this.mat4V12Field = findField(matType, "v12");
            this.mat4V13Field = findField(matType, "v13");
            this.mat4V14Field = findField(matType, "v14");
            this.mat4V21Field = findField(matType, "v21");
            this.mat4V22Field = findField(matType, "v22");
            this.mat4V23Field = findField(matType, "v23");
            this.mat4V24Field = findField(matType, "v24");
            this.mat4V31Field = findField(matType, "v31");
            this.mat4V32Field = findField(matType, "v32");
            this.mat4V33Field = findField(matType, "v33");
            this.mat4V34Field = findField(matType, "v34");
        } else {
            this.mat4V11Field = RefField.Missing.INSTANCE;
            this.mat4V12Field = RefField.Missing.INSTANCE;
            this.mat4V13Field = RefField.Missing.INSTANCE;
            this.mat4V14Field = RefField.Missing.INSTANCE;
            this.mat4V21Field = RefField.Missing.INSTANCE;
            this.mat4V22Field = RefField.Missing.INSTANCE;
            this.mat4V23Field = RefField.Missing.INSTANCE;
            this.mat4V24Field = RefField.Missing.INSTANCE;
            this.mat4V31Field = RefField.Missing.INSTANCE;
            this.mat4V32Field = RefField.Missing.INSTANCE;
            this.mat4V33Field = RefField.Missing.INSTANCE;
            this.mat4V34Field = RefField.Missing.INSTANCE;
        }
        RefClass vec3Cls = findClass("org.figuramc.figura.math.vector.FiguraVec3");
        if (vec3Cls instanceof RefClass.Bound(Class<?> vecType)) {
            this.vec3XField = findField(vecType, "x");
            this.vec3YField = findField(vecType, "y");
            this.vec3ZField = findField(vecType, "z");
        } else {
            this.vec3XField = RefField.Missing.INSTANCE;
            this.vec3YField = RefField.Missing.INSTANCE;
            this.vec3ZField = RefField.Missing.INSTANCE;
        }
        RefClass vertexCls = findClass("org.figuramc.figura.model.rendering.Vertex");
        if (vertexCls instanceof RefClass.Bound(Class<?> vType)) {
            this.vertexXField = findField(vType, "x");
            this.vertexYField = findField(vType, "y");
            this.vertexZField = findField(vType, "z");
            this.vertexUField = findField(vType, "u");
            this.vertexVField = findField(vType, "v");
        } else {
            this.vertexXField = RefField.Missing.INSTANCE;
            this.vertexYField = RefField.Missing.INSTANCE;
            this.vertexZField = RefField.Missing.INSTANCE;
            this.vertexUField = RefField.Missing.INSTANCE;
            this.vertexVField = RefField.Missing.INSTANCE;
        }
        RefClass texSetCls = findClass("org.figuramc.figura.model.rendering.texture.FiguraTextureSet");
        this.textureSetTexturesField = texSetCls instanceof RefClass.Bound(Class<?> tsType)
                ? findField(tsType, "textures")
                : RefField.Missing.INSTANCE;
        RefClass figTexCls = findClass("org.figuramc.figura.model.rendering.texture.FiguraTexture");
        if (figTexCls instanceof RefClass.Bound(Class<?> ftType)) {
            this.figuraTextureCopyMethod = findMethod(ftType, "copy");
            this.figuraTextureUpdateMethod = findMethod(ftType, "update");
            this.figuraTextureNativeImageField = findDeclaredField(ftType, "nativeImageTexture");
            this.figuraTextureClosedField = findDeclaredField(ftType, "isClosed");
        } else {
            this.figuraTextureCopyMethod = RefMethod.Missing.INSTANCE;
            this.figuraTextureUpdateMethod = RefMethod.Missing.INSTANCE;
            this.figuraTextureNativeImageField = RefField.Missing.INSTANCE;
            this.figuraTextureClosedField = RefField.Missing.INSTANCE;
        }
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

    private static ObjectLookup readStaticField(Field field) throws IllegalAccessException {
        return field.get(null) instanceof Object val ? new ObjectLookup.Present(val) : ObjectLookup.Absent.INSTANCE;
    }

    private static boolean readStaticBoolean(Field field) throws IllegalAccessException {
        return field.getBoolean(null);
    }

    private static ObjectLookup invokeStatic(Method method, Object... args) throws ReflectiveOperationException {
        return method.invoke(null, args) instanceof Object val ? new ObjectLookup.Present(val) : ObjectLookup.Absent.INSTANCE;
    }

    private static ObjectLookup readField(Field field, Object target) throws IllegalAccessException {
        return field.get(target) instanceof Object val ? new ObjectLookup.Present(val) : ObjectLookup.Absent.INSTANCE;
    }

    private static ObjectLookup invokeMethod(Method method, Object target, Object... args) throws ReflectiveOperationException {
        return method.invoke(target, args) instanceof Object val ? new ObjectLookup.Present(val) : ObjectLookup.Absent.INSTANCE;
    }

    private static void clearField(Field field, Object target) throws IllegalAccessException {
        field.set(target, null);
    }

    private static ObjectLookup resolveEnumConstant(Class<?> enumCls, String constantName) {
        if (!enumCls.isEnum() || !(enumCls.getEnumConstants() instanceof Object[] constants)) {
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

    boolean loadPreviewAvatar(UUID previewUuid, Path sourcePath) {
        return loadAvatarIntoSlot(previewUuid, sourcePath, true);
    }

    boolean loadRemoteAvatar(UUID ownerUuid, Path sourcePath) {
        return loadAvatarIntoSlot(ownerUuid, sourcePath, false);
    }

    void clearPreviewAvatar(UUID previewUuid) {
        clearAvatarFromSlot(previewUuid, true);
    }

    void clearRemoteAvatar(UUID ownerUuid) {
        clearAvatarFromSlot(ownerUuid, false);
    }

    @SuppressWarnings("unchecked")
    private boolean loadAvatarIntoSlot(UUID ownerUuid, Path sourcePath, boolean elevatePermissions) {
        if (!(previewBinding instanceof PreviewBinding.Ready ready)) {
            return false;
        }
        try {
            if (elevatePermissions) {
                grantPreviewPermissions(ownerUuid);
            }
            invokeStatic(ready.clearAvatarsMethod(), ownerUuid);
            if (readStaticField(ready.fetchedUsersField()) instanceof ObjectLookup.Present(Set<?> fetched)) {
                ((Set<UUID>) fetched).add(ownerUuid);
            }
            if (!(readStaticField(ready.loadedUsersField()) instanceof ObjectLookup.Present(Map<?, ?> rawMap))) {
                return false;
            }
            Map<UUID, Object> loadedMap = (Map<UUID, Object>) rawMap;
            Object userData = ready.userDataCtor().newInstance(ownerUuid);
            loadedMap.put(ownerUuid, userData);
            invokeStatic(ready.localLoaderLoadMethod(), sourcePath, userData);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private void clearAvatarFromSlot(UUID ownerUuid, boolean revokePermissions) {
        if (!(previewBinding instanceof PreviewBinding.Ready ready)) {
            return;
        }
        try {
            invokeStatic(ready.clearAvatarsMethod(), ownerUuid);
            if (readStaticField(ready.loadedUsersField()) instanceof ObjectLookup.Present(Map<?, ?> rawMap)) {
                ((Map<UUID, Object>) rawMap).remove(ownerUuid);
            }
            if (readStaticField(ready.fetchedUsersField()) instanceof ObjectLookup.Present(Set<?> rawSet)) {
                ((Set<UUID>) rawSet).remove(ownerUuid);
            }
            if (revokePermissions) {
                revokePreviewPermissions(ownerUuid);
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private void grantPreviewPermissions(UUID previewUuid) {
        if (permissionSetDefaultMethod instanceof RefMethod.Bound(Method setDef)
                && maxPermissionCategory instanceof ObjectLookup.Present(Object maxCat)) {
            try {
                if (permissionBackendCheckedField instanceof RefField.Bound(Field checkedF)
                        && readStaticField(checkedF) instanceof ObjectLookup.Present(Set<?> rawChecked)) {
                    ((Set<UUID>) rawChecked).remove(previewUuid);
                }
                if (permissionPlayersField instanceof RefField.Bound(Field playersF)
                        && readStaticField(playersF) instanceof ObjectLookup.Present(Map<?, ?> rawPlayers)) {
                    ((Map<UUID, ?>) rawPlayers).remove(previewUuid);
                }
                invokeStatic(setDef, previewUuid, maxCat);
            } catch (Throwable ignored) {
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void revokePreviewPermissions(UUID previewUuid) {
        try {
            if (permissionPlayersField instanceof RefField.Bound(Field playersF)
                    && readStaticField(playersF) instanceof ObjectLookup.Present(Map<?, ?> rawPlayers)) {
                ((Map<UUID, ?>) rawPlayers).remove(previewUuid);
            }
            if (permissionBackendCheckedField instanceof RefField.Bound(Field checkedF)
                    && readStaticField(checkedF) instanceof ObjectLookup.Present(Set<?> rawChecked)) {
                ((Set<UUID>) rawChecked).remove(previewUuid);
            }
        } catch (Throwable ignored) {
        }
    }

    void ensurePreviewEntityBound(LivingEntity entity) {
        if (!(getLoadedAvatar(entity.getUUID()) instanceof AvatarLookup.Loaded(Object avatar))) {
            return;
        }
        if (!(avatarLuaRuntimeField instanceof RefField.Bound(Field luaField))
                || !(luaRuntimeGetUserMethod instanceof RefMethod.Bound(Method getUser))
                || !(luaRuntimeSetUserMethod instanceof RefMethod.Bound(Method setUser))) {
            return;
        }
        try {
            if (!(readField(luaField, avatar) instanceof ObjectLookup.Present(Object luaRuntime))) {
                return;
            }
            if (invokeMethod(getUser, luaRuntime) instanceof ObjectLookup.Absent) {
                setUser.invoke(luaRuntime, entity);
                if (avatarInitField instanceof RefField.Bound(Field initField)
                        && instructionsPostMethod instanceof RefMethod.Bound(Method postM)
                        && avatarRunMethod instanceof RefMethod.Bound(Method runM)
                        && readField(initField, avatar) instanceof ObjectLookup.Present(Object initInstr)) {
                    Object posted = postM.invoke(initInstr);
                    runM.invoke(avatar, "ENTITY_INIT", posted, new Object[0]);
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
            invokeStatic(
                    ready.uiDrawEntityMethod(),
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
            return readStaticBoolean(field);
        } catch (Throwable ignored) {
            return false;
        }
    }

    DirLookup getLocalAvatarDirectory() {
        if (!(getLocalAvatarDirMethod instanceof RefMethod.Bound(Method method))) {
            return DirLookup.Missing.INSTANCE;
        }
        try {
            return invokeStatic(method) instanceof ObjectLookup.Present(Path p)
                    ? new DirLookup.Found(p)
                    : DirLookup.Missing.INSTANCE;
        } catch (Throwable ignored) {
            return DirLookup.Missing.INSTANCE;
        }
    }

    AvatarLookup getLoadedAvatar(UUID owner) {
        try {
            return invokeStatic(getLoadedAvatarMethod, owner) instanceof ObjectLookup.Present(Object res)
                    ? new AvatarLookup.Loaded(res)
                    : AvatarLookup.Absent.INSTANCE;
        } catch (Throwable ignored) {
            return AvatarLookup.Absent.INSTANCE;
        }
    }

    boolean loadLocalAvatar(Path path) {
        if (!(loadLocalAvatarMethod instanceof RefMethod.Bound(Method method))) {
            return false;
        }
        try {
            invokeStatic(method, path);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    void clearLocalAvatar(UUID ownerUuid) {
        try {
            if (clearAvatarsMethod instanceof RefMethod.Bound(Method clearM)) {
                invokeStatic(clearM, ownerUuid);
            }
            if (loadedUsersField instanceof RefField.Bound(Field loadedF)
                    && readStaticField(loadedF) instanceof ObjectLookup.Present(Map<?, ?> rawMap)) {
                ((Map<UUID, ?>) rawMap).remove(ownerUuid);
            }
            if (fetchedUsersField instanceof RefField.Bound(Field fetchedF)
                    && readStaticField(fetchedF) instanceof ObjectLookup.Present(Set<?> rawSet)) {
                ((Set<UUID>) rawSet).add(ownerUuid);
            }
            if (localLoaderLoadMethod instanceof RefMethod.Bound(Method loadM)) {
                invokeStatic(loadM, new Object[] { null, null });
            }
        } catch (Throwable ignored) {
        }
    }

    LoadErrorLookup getLocalLoadError() {
        if (!(localLoaderGetErrorMethod instanceof RefMethod.Bound(Method method))) {
            return LoadErrorLookup.None.INSTANCE;
        }
        try {
            return invokeStatic(method) instanceof ObjectLookup.Present(String msg) && !msg.isBlank()
                    ? new LoadErrorLookup.Error(msg)
                    : LoadErrorLookup.None.INSTANCE;
        } catch (Throwable ignored) {
            return LoadErrorLookup.None.INSTANCE;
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

    boolean renderFirstPersonHand(
            UUID ownerUuid,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Player player,
            PlayerModel playerModel,
            ModelPart arm,
            int packedLight,
            float partialTick
    ) {
        if (!(avatarFirstPersonRenderMethod instanceof RefMethod.Bound(Method fpMethod))) {
            return false;
        }
        if (!(getLoadedAvatar(ownerUuid) instanceof AvatarLookup.Loaded(Object avatar))
                || !isAvatarLoaded(avatar)
                || hasScriptError(avatar)) {
            return false;
        }
        try {
            PoseStack copy = new PoseStack();
            copy.pushPose();
            copy.last().set(poseStack.last());
            fpMethod.invoke(avatar, copy, collector, player, playerModel, arm, packedLight, partialTick);
            copy.popPose();
            return true;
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
            if (avatarLuaRuntimeField instanceof RefField.Bound(Field luaField)
                    && readField(luaField, avatar) instanceof ObjectLookup.Present) {
                return true;
            }
            if (avatarNbtField instanceof RefField.Bound(Field nbtField)
                    && readField(nbtField, avatar) instanceof ObjectLookup.Present(CompoundTag tag)) {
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
            return readField(field, avatar) instanceof ObjectLookup.Present;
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
            if (!(readField(rendererF, avatar) instanceof ObjectLookup.Present(Object renderer))) {
                return ObjectLookup.Absent.INSTANCE;
            }
            return readField(rootF, renderer);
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
            return readField(field, part) instanceof ObjectLookup.Present(List<?> raw) ? (List<Object>) raw : List.of();
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    FiguraPartRole getPartRole(Object part) {
        if (!(partParentTypeField instanceof RefField.Bound(Field field))) {
            return FiguraPartRole.Unmapped.INSTANCE;
        }
        try {
            String name = readField(field, part) instanceof ObjectLookup.Present(Enum<?> e) ? e.name() : "None";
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
            return readField(ptF, part) instanceof ObjectLookup.Present(Object pt) && pivotF.getBoolean(pt);
        } catch (Throwable ignored) {
            return false;
        }
    }

    boolean hasPartRenderCallback(Object part) {
        try {
            if (partPreRenderField instanceof RefField.Bound(Field preF)
                    && readField(preF, part) instanceof ObjectLookup.Present) {
                return true;
            }
            if (partMidRenderField instanceof RefField.Bound(Field midF)
                    && readField(midF, part) instanceof ObjectLookup.Present) {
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
            return switch (readField(custF, part)) {
                case ObjectLookup.Absent _ -> true;
                case ObjectLookup.Present(Object cust) -> visF.getBoolean(cust);
            };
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
                    && customizationVisibleField instanceof RefField.Bound(Field visF)
                    && readField(custF, part) instanceof ObjectLookup.Present(Object cust)) {
                visF.setBoolean(cust, visible);
            }
        } catch (Throwable ignored) {
        }
    }

    String getPartName(Object part) {
        if (!(partNameField instanceof RefField.Bound(Field field))) {
            return "";
        }
        try {
            return readField(field, part) instanceof ObjectLookup.Present(String name) ? name : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    String getPartParentTypeName(Object part) {
        if (!(partParentTypeField instanceof RefField.Bound(Field field))) {
            return "None";
        }
        try {
            return readField(field, part) instanceof ObjectLookup.Present(Enum<?> e) ? e.name() : "None";
        } catch (Throwable ignored) {
            return "None";
        }
    }

    Map<Integer, List<RawVertex>> getPartVertices(Object part) {
        if (!(partVerticesField instanceof RefField.Bound(Field vertsF))
                || !(vertexXField instanceof RefField.Bound(Field xF))
                || !(vertexYField instanceof RefField.Bound(Field yF))
                || !(vertexZField instanceof RefField.Bound(Field zF))
                || !(vertexUField instanceof RefField.Bound(Field uF))
                || !(vertexVField instanceof RefField.Bound(Field vF))) {
            return Map.of();
        }
        try {
            if (!(readField(vertsF, part) instanceof ObjectLookup.Present(Map<?, ?> rawMap)) || rawMap.isEmpty()) {
                return Map.of();
            }
            Map<Integer, List<RawVertex>> result = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                if (!(entry.getKey() instanceof Integer texIdx) || !(entry.getValue() instanceof List<?> rawList)) {
                    continue;
                }
                List<RawVertex> list = new ArrayList<>(rawList.size());
                for (Object v : rawList) {
                    if (!(v instanceof Object vertex)) {
                        continue;
                    }
                    list.add(new RawVertex(
                            xF.getFloat(vertex),
                            yF.getFloat(vertex),
                            zF.getFloat(vertex),
                            uF.getFloat(vertex),
                            vF.getFloat(vertex)
                    ));
                }
                if (!list.isEmpty()) {
                    result.put(texIdx, list);
                }
            }
            return result;
        } catch (Throwable ignored) {
            return Map.of();
        }
    }

    AlphaValue getPartAlpha(Object part) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))
                || !(customizationAlphaField instanceof RefField.Bound(Field alphaF))) {
            return AlphaValue.Inherited.INSTANCE;
        }
        try {
            if (!(readField(custF, part) instanceof ObjectLookup.Present(Object cust))) {
                return AlphaValue.Inherited.INSTANCE;
            }
            return readField(alphaF, cust) instanceof ObjectLookup.Present(Float f)
                    ? new AlphaValue.Custom(f)
                    : AlphaValue.Inherited.INSTANCE;
        } catch (Throwable ignored) {
            return AlphaValue.Inherited.INSTANCE;
        }
    }

    void setPartAlpha(Object part, AlphaValue alpha) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))
                || !(customizationAlphaField instanceof RefField.Bound(Field alphaF))) {
            return;
        }
        try {
            if (!(readField(custF, part) instanceof ObjectLookup.Present(Object cust))) {
                return;
            }
            switch (alpha) {
                case AlphaValue.Inherited _ -> clearField(alphaF, cust);
                case AlphaValue.Custom(float val) -> alphaF.set(cust, val);
            }
        } catch (Throwable ignored) {
        }
    }

    Vec3d getPartOffsetScale(Object part) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))
                || !(customizationGetOffsetScaleMethod instanceof RefMethod.Bound(Method getM))) {
            return Vec3d.ONE;
        }
        try {
            if (!(readField(custF, part) instanceof ObjectLookup.Present(Object cust))) {
                return Vec3d.ONE;
            }
            return readVec3d(invokeMethod(getM, cust), Vec3d.ONE);
        } catch (Throwable ignored) {
            return Vec3d.ONE;
        }
    }

    void setPartOffsetScale(Object part, double x, double y, double z) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))
                || !(customizationOffsetScaleMethod instanceof RefMethod.Bound(Method setM))) {
            return;
        }
        try {
            if (readField(custF, part) instanceof ObjectLookup.Present(Object cust)) {
                setM.invoke(cust, x, y, z);
            }
        } catch (Throwable ignored) {
        }
    }

    record Mat4d(
            double v11, double v12, double v13, double v14,
            double v21, double v22, double v23, double v24,
            double v31, double v32, double v33, double v34
    ) {
        static final Mat4d IDENTITY = new Mat4d(
                1.0, 0.0, 0.0, 0.0,
                0.0, 1.0, 0.0, 0.0,
                0.0, 0.0, 1.0, 0.0
        );

        boolean isIdentity() {
            return Math.abs(v11 - 1.0) < 1e-6 && Math.abs(v12) < 1e-6 && Math.abs(v13) < 1e-6 && Math.abs(v14) < 1e-6
                    && Math.abs(v21) < 1e-6 && Math.abs(v22 - 1.0) < 1e-6 && Math.abs(v23) < 1e-6 && Math.abs(v24) < 1e-6
                    && Math.abs(v31) < 1e-6 && Math.abs(v32) < 1e-6 && Math.abs(v33 - 1.0) < 1e-6 && Math.abs(v34) < 1e-6;
        }

        Mat4d multiply(Mat4d b) {
            if (this.isIdentity()) {
                return b;
            }
            if (b.isIdentity()) {
                return this;
            }
            return new Mat4d(
                    v11 * b.v11 + v12 * b.v21 + v13 * b.v31,
                    v11 * b.v12 + v12 * b.v22 + v13 * b.v32,
                    v11 * b.v13 + v12 * b.v23 + v13 * b.v33,
                    v11 * b.v14 + v12 * b.v24 + v13 * b.v34 + v14,
                    v21 * b.v11 + v22 * b.v21 + v23 * b.v31,
                    v21 * b.v12 + v22 * b.v22 + v23 * b.v32,
                    v21 * b.v13 + v22 * b.v23 + v23 * b.v33,
                    v21 * b.v14 + v22 * b.v24 + v23 * b.v34 + v24,
                    v31 * b.v11 + v32 * b.v21 + v33 * b.v31,
                    v31 * b.v12 + v32 * b.v22 + v33 * b.v32,
                    v31 * b.v13 + v32 * b.v23 + v33 * b.v33,
                    v31 * b.v14 + v32 * b.v24 + v33 * b.v34 + v34
            );
        }

        RawVertex transform(RawVertex v) {
            if (isIdentity()) {
                return v;
            }
            float x = v.x();
            float y = v.y();
            float z = v.z();
            float tx = (float) (v11 * x + v12 * y + v13 * z + v14);
            float ty = (float) (v21 * x + v22 * y + v23 * z + v24);
            float tz = (float) (v31 * x + v32 * y + v33 * z + v34);
            if (!Float.isFinite(tx) || !Float.isFinite(ty) || !Float.isFinite(tz)) {
                return v;
            }
            return new RawVertex(tx, ty, tz, v.u(), v.v());
        }
    }

    Mat4d getPartLocalMatrix(Object part) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))
                || !(mat4V11Field instanceof RefField.Bound(Field f11))
                || !(mat4V12Field instanceof RefField.Bound(Field f12))
                || !(mat4V13Field instanceof RefField.Bound(Field f13))
                || !(mat4V14Field instanceof RefField.Bound(Field f14))
                || !(mat4V21Field instanceof RefField.Bound(Field f21))
                || !(mat4V22Field instanceof RefField.Bound(Field f22))
                || !(mat4V23Field instanceof RefField.Bound(Field f23))
                || !(mat4V24Field instanceof RefField.Bound(Field f24))
                || !(mat4V31Field instanceof RefField.Bound(Field f31))
                || !(mat4V32Field instanceof RefField.Bound(Field f32))
                || !(mat4V33Field instanceof RefField.Bound(Field f33))
                || !(mat4V34Field instanceof RefField.Bound(Field f34))) {
            return Mat4d.IDENTITY;
        }
        try {
            if (!(readField(custF, part) instanceof ObjectLookup.Present(Object cust))) {
                return Mat4d.IDENTITY;
            }
            if (customizationRecalculateMethod instanceof RefMethod.Bound(Method recalcM)) {
                recalcM.invoke(cust);
            }
            ObjectLookup matLookup = customizationGetPositionMatrixMethod instanceof RefMethod.Bound(Method getMatM)
                    ? invokeMethod(getMatM, cust)
                    : (customizationPositionMatrixField instanceof RefField.Bound(Field matF)
                            ? readField(matF, cust)
                            : ObjectLookup.Absent.INSTANCE);
            if (!(matLookup instanceof ObjectLookup.Present(Object mat))) {
                return Mat4d.IDENTITY;
            }
            double m11 = f11.getDouble(mat);
            double m12 = f12.getDouble(mat);
            double m13 = f13.getDouble(mat);
            double m14 = f14.getDouble(mat);
            double m21 = f21.getDouble(mat);
            double m22 = f22.getDouble(mat);
            double m23 = f23.getDouble(mat);
            double m24 = f24.getDouble(mat);
            double m31 = f31.getDouble(mat);
            double m32 = f32.getDouble(mat);
            double m33 = f33.getDouble(mat);
            double m34 = f34.getDouble(mat);
            if (!Double.isFinite(m11) || !Double.isFinite(m12) || !Double.isFinite(m13) || !Double.isFinite(m14)
                    || !Double.isFinite(m21) || !Double.isFinite(m22) || !Double.isFinite(m23) || !Double.isFinite(m24)
                    || !Double.isFinite(m31) || !Double.isFinite(m32) || !Double.isFinite(m33) || !Double.isFinite(m34)) {
                return Mat4d.IDENTITY;
            }
            return new Mat4d(m11, m12, m13, m14, m21, m22, m23, m24, m31, m32, m33, m34);
        } catch (Throwable ignored) {
            return Mat4d.IDENTITY;
        }
    }

    sealed interface PartSpatialTransform permits PartSpatialTransform.Collapsed, PartSpatialTransform.Affine {
        enum Collapsed implements PartSpatialTransform { INSTANCE }

        record Affine(double sx, double sy, double sz, double tx, double ty, double tz) implements PartSpatialTransform {
            static final Affine IDENTITY = new Affine(1.0, 1.0, 1.0, 0.0, 0.0, 0.0);

            boolean isIdentity() {
                return Math.abs(sx - 1.0) < 1e-6 && Math.abs(sy - 1.0) < 1e-6 && Math.abs(sz - 1.0) < 1e-6
                        && Math.abs(tx) < 1e-6 && Math.abs(ty) < 1e-6 && Math.abs(tz) < 1e-6;
            }

            RawVertex transform(RawVertex v) {
                if (isIdentity()) {
                    return v;
                }
                float nx = (float) (sx * v.x() + tx);
                float ny = (float) (sy * v.y() + ty);
                float nz = (float) (sz * v.z() + tz);
                if (!Float.isFinite(nx) || !Float.isFinite(ny) || !Float.isFinite(nz)) {
                    return v;
                }
                return new RawVertex(nx, ny, nz, v.u(), v.v());
            }
        }

        default PartSpatialTransform compose(PartSpatialTransform child) {
            if (this instanceof Collapsed || child instanceof Collapsed) {
                return Collapsed.INSTANCE;
            }
            Affine p = (Affine) this;
            Affine c = (Affine) child;
            if (p.isIdentity()) {
                return c;
            }
            if (c.isIdentity()) {
                return p;
            }
            return new Affine(
                    p.sx * c.sx,
                    p.sy * c.sy,
                    p.sz * c.sz,
                    p.sx * c.tx + p.tx,
                    p.sy * c.ty + p.ty,
                    p.sz * c.tz + p.tz
            );
        }
    }

    PartSpatialTransform getPartSpatialTransform(Object part) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))) {
            return PartSpatialTransform.Affine.IDENTITY;
        }
        try {
            if (!(readField(custF, part) instanceof ObjectLookup.Present(Object cust))) {
                return PartSpatialTransform.Affine.IDENTITY;
            }
            Vec3d pos = invokeVec3d(customizationGetPosMethod, cust, Vec3d.ZERO);
            Vec3d offsetPos = invokeVec3d(customizationGetOffsetPosMethod, cust, Vec3d.ZERO);
            Vec3d animPos = invokeVec3d(customizationGetAnimPosMethod, cust, Vec3d.ZERO);
            Vec3d scale = invokeVec3d(customizationGetScaleMethod, cust, Vec3d.ONE);
            Vec3d offsetScale = invokeVec3d(customizationGetOffsetScaleMethod, cust, Vec3d.ONE);
            Vec3d animScale = invokeVec3d(customizationGetAnimScaleMethod, cust, Vec3d.ONE);
            Vec3d pivot = invokeVec3d(customizationGetPivotMethod, cust, Vec3d.ZERO);
            Vec3d offsetPivot = invokeVec3d(customizationGetOffsetPivotMethod, cust, Vec3d.ZERO);

            double sx = scale.x * offsetScale.x * animScale.x;
            double sy = scale.y * offsetScale.y * animScale.y;
            double sz = scale.z * offsetScale.z * animScale.z;
            if (!Double.isFinite(sx) || !Double.isFinite(sy) || !Double.isFinite(sz)) {
                return PartSpatialTransform.Affine.IDENTITY;
            }
            if (Math.abs(sx) < 0.01 || Math.abs(sy) < 0.01 || Math.abs(sz) < 0.01) {
                return PartSpatialTransform.Collapsed.INSTANCE;
            }
            if (Math.abs(sx) > 8.0 || Math.abs(sy) > 8.0 || Math.abs(sz) > 8.0) {
                return PartSpatialTransform.Affine.IDENTITY;
            }
            double totalShiftX = offsetPos.x + pos.x + animPos.x;
            double totalShiftY = offsetPos.y + pos.y + animPos.y;
            double totalShiftZ = offsetPos.z + pos.z + animPos.z;
            if (Math.abs(totalShiftX) > 64.0 || Math.abs(totalShiftY) > 64.0 || Math.abs(totalShiftZ) > 64.0) {
                return PartSpatialTransform.Collapsed.INSTANCE;
            }
            double px = pivot.x + offsetPivot.x;
            double py = pivot.y + offsetPivot.y;
            double pz = pivot.z + offsetPivot.z;
            double tx = (offsetPos.x - px) * sx + px + pos.x + animPos.x;
            double ty = (offsetPos.y - py) * sy + py + pos.y + animPos.y;
            double tz = (offsetPos.z - pz) * sz + pz + pos.z + animPos.z;
            if (!Double.isFinite(tx) || !Double.isFinite(ty) || !Double.isFinite(tz)) {
                return PartSpatialTransform.Affine.IDENTITY;
            }
            return new PartSpatialTransform.Affine(sx, sy, sz, tx, ty, tz);
        } catch (Throwable ignored) {
            return PartSpatialTransform.Affine.IDENTITY;
        }
    }

    private Vec3d invokeVec3d(RefMethod method, Object target, Vec3d fallback) throws ReflectiveOperationException {
        if (!(method instanceof RefMethod.Bound(Method bound))) {
            return fallback;
        }
        return readVec3d(invokeMethod(bound, target), fallback);
    }

    Vec3d getPartPivot(Object part) {
        if (!(partCustomizationField instanceof RefField.Bound(Field custF))
                || !(customizationGetPivotMethod instanceof RefMethod.Bound(Method getM))) {
            return Vec3d.ZERO;
        }
        try {
            if (!(readField(custF, part) instanceof ObjectLookup.Present(Object cust))) {
                return Vec3d.ZERO;
            }
            return readVec3d(invokeMethod(getM, cust), Vec3d.ZERO);
        } catch (Throwable ignored) {
            return Vec3d.ZERO;
        }
    }

    private Vec3d readVec3d(ObjectLookup lookup, Vec3d fallback) {
        if (!(lookup instanceof ObjectLookup.Present(Object raw))
                || !(vec3XField instanceof RefField.Bound(Field xF))
                || !(vec3YField instanceof RefField.Bound(Field yF))
                || !(vec3ZField instanceof RefField.Bound(Field zF))) {
            return fallback;
        }
        try {
            double x = xF.getDouble(raw);
            double y = yF.getDouble(raw);
            double z = zF.getDouble(raw);
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                return fallback;
            }
            return new Vec3d(x, y, z);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    List<ObjectLookup> getRendererPrimaryTextures(Object avatar) {
        if (!(avatarRendererField instanceof RefField.Bound(Field rendererF))) {
            return List.of();
        }
        try {
            if (!(readField(rendererF, avatar) instanceof ObjectLookup.Present(Object renderer))) {
                return List.of();
            }
            List<ObjectLookup> result = new ArrayList<>();
            if (rendererTextureSetsField instanceof RefField.Bound(Field setsF)
                    && textureSetTexturesField instanceof RefField.Bound(Field arrF)
                    && readField(setsF, renderer) instanceof ObjectLookup.Present(List<?> sets)) {
                for (Object texSet : sets) {
                    if (texSet instanceof Object validSet
                            && readField(arrF, validSet) instanceof ObjectLookup.Present(Object[] texArr)
                            && texArr.length > 0
                            && texArr[0] instanceof Object primaryTex) {
                        result.add(new ObjectLookup.Present(primaryTex));
                    } else {
                        result.add(ObjectLookup.Absent.INSTANCE);
                    }
                }
            }
            if (!result.isEmpty()) {
                return result;
            }
            if (rendererTexturesField instanceof RefField.Bound(Field mapF)
                    && readField(mapF, renderer) instanceof ObjectLookup.Present(Map<?, ?> texMap)) {
                for (Object val : texMap.values()) {
                    if (val instanceof Object presentVal) {
                        result.add(new ObjectLookup.Present(presentVal));
                    }
                }
            }
            return result;
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    NativeImageLookup copyTextureImage(Object figuraTexture) {
        if (!(figuraTextureCopyMethod instanceof RefMethod.Bound(Method copyM))) {
            return NativeImageLookup.Absent.INSTANCE;
        }
        try {
            if (figuraTextureClosedField instanceof RefField.Bound(Field closedF) && closedF.getBoolean(figuraTexture)) {
                return NativeImageLookup.Absent.INSTANCE;
            }
            return invokeMethod(copyM, figuraTexture) instanceof ObjectLookup.Present(NativeImage img)
                    ? new NativeImageLookup.Present(img)
                    : NativeImageLookup.Absent.INSTANCE;
        } catch (Throwable ignored) {
            return NativeImageLookup.Absent.INSTANCE;
        }
    }

    NativeImageLookup getLiveTextureImage(Object figuraTexture) {
        if (!(figuraTextureNativeImageField instanceof RefField.Bound(Field imgF))) {
            return NativeImageLookup.Absent.INSTANCE;
        }
        try {
            if (figuraTextureClosedField instanceof RefField.Bound(Field closedF) && closedF.getBoolean(figuraTexture)) {
                return NativeImageLookup.Absent.INSTANCE;
            }
            return readField(imgF, figuraTexture) instanceof ObjectLookup.Present(NativeImage img)
                    ? new NativeImageLookup.Present(img)
                    : NativeImageLookup.Absent.INSTANCE;
        } catch (Throwable ignored) {
            return NativeImageLookup.Absent.INSTANCE;
        }
    }

    void markTextureDirty(Object figuraTexture) {
        if (!(figuraTextureUpdateMethod instanceof RefMethod.Bound(Method updateM))) {
            return;
        }
        try {
            if (figuraTextureClosedField instanceof RefField.Bound(Field closedF) && closedF.getBoolean(figuraTexture)) {
                return;
            }
            updateM.invoke(figuraTexture);
        } catch (Throwable ignored) {
        }
    }
}
