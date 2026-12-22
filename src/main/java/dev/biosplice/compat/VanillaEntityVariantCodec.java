package dev.biosplice.compat;

import org.jspecify.annotations.Nullable;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.biosplice.dna.MobDnaProfile;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.panda.Panda;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class VanillaEntityVariantCodec {
    public static final String KEY_ENTITY_COMPONENTS = "entity_components";
    public static final String KEY_PANDA_MAIN_GENE = "panda_main_gene";
    public static final String KEY_PANDA_HIDDEN_GENE = "panda_hidden_gene";

    private static final Set<String> EXCLUDED_PATHS = Set.of(
            "painting/variant",
            "custom_name",
            "custom_data",
            "dyed_color",
            "base_color",
            "dye",
            "cushion_color"
    );

    private static volatile @Nullable List<Map.Entry<Identifier, DataComponentType<?>>> cachedBiologicalComponents;

    private VanillaEntityVariantCodec() {}

    public static boolean isBiologicalComponent(Identifier id) {
        if (id == null) {
            return false;
        }
        String path = id.getPath();
        if (path.isEmpty() || EXCLUDED_PATHS.contains(path)) {
            return false;
        }
        if (path.endsWith("/collar") || path.endsWith("_collar")) {
            return false;
        }
        return path.endsWith("/variant")
                || path.endsWith("/sound_variant")
                || path.endsWith("/color")
                || path.endsWith("/size")
                || path.endsWith("/pattern")
                || path.endsWith("/base_color")
                || path.endsWith("/pattern_color");
    }

    public static int primaryLabelPriority(Identifier id) {
        if (id == null) {
            return 99;
        }
        String path = id.getPath();
        if (path.endsWith("/variant")) {
            return 0;
        }
        if (path.endsWith("/color")) {
            return 1;
        }
        if (path.endsWith("/size")) {
            return 2;
        }
        if (path.endsWith("/pattern")) {
            return 3;
        }
        return 99;
    }

    public static String normalizeVariantLabel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("minecraft:")) {
            return trimmed.substring("minecraft:".length());
        }
        return trimmed;
    }

    private static List<Map.Entry<Identifier, DataComponentType<?>>> biologicalComponents() {
        List<Map.Entry<Identifier, DataComponentType<?>>> local = cachedBiologicalComponents;
        if (local != null) {
            return local;
        }
        List<Map.Entry<Identifier, DataComponentType<?>>> found = new ArrayList<>();
        for (var entry : BuiltInRegistries.DATA_COMPONENT_TYPE.entrySet()) {
            Identifier id = entry.getKey().identifier();
            DataComponentType<?> type = entry.getValue();
            if (type != null && type.codec() != null && isBiologicalComponent(id)) {
                found.add(Map.entry(id, type));
            }
        }
        found.sort(Comparator.comparingInt((Map.Entry<Identifier, DataComponentType<?>> e) -> primaryLabelPriority(e.getKey()))
                .thenComparing(e -> e.getKey().toString()));
        cachedBiologicalComponents = List.copyOf(found);
        return cachedBiologicalComponents;
    }

    public static String extractVariant(LivingEntity entity) {
        if (entity == null) {
            return "";
        }
        if (entity instanceof CopperGolem golem) {
            return MobDnaProfile.formatCopperVariant(golem.getWeatherState(), false);
        }
        if (entity instanceof Panda panda) {
            return panda.getVariant().getSerializedName();
        }
        RegistryOps<Tag> ops = entity.level().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (var entry : biologicalComponents()) {
            if (primaryLabelPriority(entry.getKey()) >= 99) {
                continue;
            }
            Optional<Tag> encoded = encodeEntityComponent(entity, entry.getValue(), ops);
            if (encoded.isPresent()) {
                String label = encoded.get().asString().orElse("");
                if (!label.isEmpty()) {
                    return normalizeVariantLabel(label);
                }
            }
        }
        return "";
    }

    public static CompoundTag extractExtraData(LivingEntity entity) {
        CompoundTag out = new CompoundTag();
        if (entity == null) {
            return out;
        }
        if (entity instanceof Panda panda) {
            out.putString(KEY_PANDA_MAIN_GENE, panda.getMainGene().getSerializedName());
            out.putString(KEY_PANDA_HIDDEN_GENE, panda.getHiddenGene().getSerializedName());
        }
        RegistryOps<Tag> ops = entity.level().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        CompoundTag components = new CompoundTag();
        for (var entry : biologicalComponents()) {
            Optional<Tag> encoded = encodeEntityComponent(entity, entry.getValue(), ops);
            if (encoded.isPresent()) {
                components.put(entry.getKey().toString(), encoded.get());
            }
        }
        if (!components.isEmpty()) {
            out.put(KEY_ENTITY_COMPONENTS, components);
        }
        return out;
    }

    public static void applyToEntity(Level level, LivingEntity entity, String variant, CompoundTag extraData) {
        if (level == null || entity == null) {
            return;
        }
        String safeVariant = variant == null ? "" : variant;
        CompoundTag safeExtra = extraData == null ? new CompoundTag() : extraData;

        if (entity instanceof CopperGolem golem && !safeVariant.isEmpty()) {
            golem.setWeatherState(MobDnaProfile.parseCopperWeatherState(safeVariant));
        }
        if (entity instanceof Panda panda) {
            String mainGene = safeExtra.getStringOr(KEY_PANDA_MAIN_GENE, safeVariant);
            String hiddenGene = safeExtra.getStringOr(KEY_PANDA_HIDDEN_GENE, mainGene);
            Panda.Gene parsedMain = parsePandaGene(mainGene);
            if (parsedMain != null) {
                panda.setMainGene(parsedMain);
            }
            Panda.Gene parsedHidden = parsePandaGene(hiddenGene);
            if (parsedHidden != null) {
                panda.setHiddenGene(parsedHidden);
            }
        }

        RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        boolean appliedFromComponents = false;
        Tag rawComponents = safeExtra.get(KEY_ENTITY_COMPONENTS);
        if (rawComponents instanceof CompoundTag components && !components.isEmpty()) {
            for (String keyStr : components.keySet()) {
                Identifier compId = Identifier.tryParse(keyStr);
                if (compId == null || !isBiologicalComponent(compId)) {
                    continue;
                }
                Optional<DataComponentType<?>> typeOpt = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(compId);
                if (typeOpt.isEmpty()) {
                    continue;
                }
                Tag valueTag = components.get(keyStr);
                if (valueTag != null && decodeAndSetComponent(entity, typeOpt.get(), valueTag, ops)) {
                    appliedFromComponents = true;
                }
            }
        }

        if (!appliedFromComponents && !safeVariant.isEmpty()) {
            for (var entry : biologicalComponents()) {
                if (primaryLabelPriority(entry.getKey()) >= 99) {
                    continue;
                }
                DataComponentType<?> type = entry.getValue();
                if (entity.get(type) == null) {
                    continue;
                }
                if (decodeAndSetComponent(entity, type, StringTag.valueOf(safeVariant), ops)) {
                    break;
                }
                if (!safeVariant.contains(":")
                        && decodeAndSetComponent(entity, type, StringTag.valueOf("minecraft:" + safeVariant), ops)) {
                    break;
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<Tag> encodeEntityComponent(
            LivingEntity entity,
            DataComponentType<T> type,
            RegistryOps<Tag> ops
    ) {
        T value = entity.get(type);
        if (value == null) {
            return Optional.empty();
        }
        Codec<T> codec = type.codec();
        if (codec == null) {
            return Optional.empty();
        }
        DataResult<Tag> result = codec.encodeStart(ops, value);
        return result.result();
    }

    private static <T> boolean decodeAndSetComponent(
            LivingEntity entity,
            DataComponentType<T> type,
            Tag valueTag,
            RegistryOps<Tag> ops
    ) {
        Codec<T> codec = type.codec();
        if (codec == null) {
            return false;
        }
        Optional<T> decoded = codec.parse(ops, valueTag).result();
        if (decoded.isEmpty()) {
            return false;
        }
        entity.setComponent(type, decoded.get());
        return true;
    }

    private static Panda.@Nullable Gene parsePandaGene(String name) {
        if (name.isEmpty()) {
            return null;
        }
        for (Panda.Gene gene : Panda.Gene.values()) {
            if (gene.getSerializedName().equals(name)) {
                return gene;
            }
        }
        return null;
    }
}
