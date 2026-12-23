package dev.biosplice.morph;

import org.jspecify.annotations.Nullable;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MorphPersistenceData extends SavedData {
    public record SavedMorph(
            DnaVialComponent targetDna,
            int purity,
            boolean isCurrentlyBaby,
            int morphedTicks,
            String copperWeatherState,
            boolean copperWaxed,
            long nextWeatheringTick,
            SubjectName subjectName
    ) {
        public SavedMorph {
            if (!(subjectName instanceof SubjectName)) {
                subjectName = SubjectName.DEFAULT;
            }
        }

        public SavedMorph(
                DnaVialComponent targetDna,
                int purity,
                boolean isCurrentlyBaby,
                int morphedTicks,
                String copperWeatherState,
                boolean copperWaxed,
                long nextWeatheringTick
        ) {
            this(targetDna, purity, isCurrentlyBaby, morphedTicks, copperWeatherState, copperWaxed, nextWeatheringTick, SubjectName.DEFAULT);
        }

        public static final Codec<SavedMorph> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                DnaVialComponent.CODEC.fieldOf("target_dna").forGetter(SavedMorph::targetDna),
                Codec.INT.optionalFieldOf("purity", 100).forGetter(SavedMorph::purity),
                Codec.BOOL.optionalFieldOf("is_currently_baby", false).forGetter(SavedMorph::isCurrentlyBaby),
                Codec.INT.optionalFieldOf("morphed_ticks", 0).forGetter(SavedMorph::morphedTicks),
                Codec.STRING.optionalFieldOf("copper_weather_state", "unaffected").forGetter(SavedMorph::copperWeatherState),
                Codec.BOOL.optionalFieldOf("copper_waxed", false).forGetter(SavedMorph::copperWaxed),
                Codec.LONG.optionalFieldOf("next_weathering_tick", -1L).forGetter(SavedMorph::nextWeatheringTick),
                SubjectName.CODEC.optionalFieldOf("subject_name", SubjectName.DEFAULT).forGetter(SavedMorph::subjectName)
        ).apply(instance, SavedMorph::new));
    }

    public static final Codec<MorphPersistenceData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(Codec.STRING, SavedMorph.CODEC)
                    .optionalFieldOf("players", Map.of())
                    .forGetter(d -> d.players)
    ).apply(instance, MorphPersistenceData::new));

    @SuppressWarnings("NullAway")
    public static final SavedDataType<MorphPersistenceData> TYPE = new SavedDataType<>(
            BioSpliceRegistries.id("morph_state"),
            MorphPersistenceData::new,
            CODEC,
            null
    );

    private final Map<String, SavedMorph> players;

    public MorphPersistenceData() {
        this.players = new HashMap<>();
    }

    private MorphPersistenceData(Map<String, SavedMorph> loaded) {
        this.players = new HashMap<>(loaded);
    }

    public static MorphPersistenceData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public sealed interface SavedMorphLookup permits SavedMorphLookup.Absent, SavedMorphLookup.Present {
        enum Absent implements SavedMorphLookup { INSTANCE }

        record Present(SavedMorph morph) implements SavedMorphLookup {}
    }

    public SavedMorphLookup getMorph(UUID playerId) {
        return players.get(playerId.toString()) instanceof SavedMorph saved
                ? new SavedMorphLookup.Present(saved)
                : SavedMorphLookup.Absent.INSTANCE;
    }

    public void setMorph(UUID playerId, SavedMorph morph) {
        players.put(playerId.toString(), morph);
        setDirty();
    }

    public void clearMorph(UUID playerId) {
        if (players.remove(playerId.toString()) instanceof SavedMorph) {
            setDirty();
        }
    }
}
