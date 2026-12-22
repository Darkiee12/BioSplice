package dev.biosplice.chimera;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.NullMarked;

@NullMarked
public enum ChimeraSlot {
    HEAD_CREST(0, "head_crest"),
    BACK_WINGS(1, "back_wings"),
    TAIL_APPENDAGE(2, "tail_appendage"),
    LIMB_ACCENT(3, "limb_accent"),
    AURA_TRAIL(4, "aura_trail");

    public static final Codec<ChimeraSlot> CODEC = Codec.STRING.xmap(
            ChimeraSlot::fromSerializedName,
            ChimeraSlot::serializedName
    );

    public static final StreamCodec<ByteBuf, ChimeraSlot> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            ChimeraSlot::fromWireId,
            ChimeraSlot::wireId
    );

    private final int wireId;
    private final String serializedName;

    ChimeraSlot(int wireId, String serializedName) {
        this.wireId = wireId;
        this.serializedName = serializedName;
    }

    public int wireId() {
        return wireId;
    }

    public String serializedName() {
        return serializedName;
    }

    public static ChimeraSlot fromWireId(int id) {
        for (ChimeraSlot slot : values()) {
            if (slot.wireId == id) {
                return slot;
            }
        }
        return HEAD_CREST;
    }

    public static ChimeraSlot fromSerializedName(String raw) {
        if (raw.isEmpty()) {
            return HEAD_CREST;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (ChimeraSlot slot : values()) {
            if (slot.serializedName.equals(norm)) {
                return slot;
            }
        }
        return HEAD_CREST;
    }

    public static List<ChimeraSlot> slotsForArchetype(ChimeraArchetype archetype) {
        if (archetype == null) {
            return List.of(HEAD_CREST, TAIL_APPENDAGE, LIMB_ACCENT);
        }
        return switch (archetype) {
            case QUADRUPED -> List.of(HEAD_CREST, TAIL_APPENDAGE, LIMB_ACCENT);
            case BIPED -> List.of(HEAD_CREST, LIMB_ACCENT, AURA_TRAIL);
            case FLYING -> List.of(HEAD_CREST, BACK_WINGS, TAIL_APPENDAGE, AURA_TRAIL);
            case AQUATIC -> List.of(HEAD_CREST, BACK_WINGS, TAIL_APPENDAGE, LIMB_ACCENT);
            case ARTHROPOD -> List.of(HEAD_CREST, BACK_WINGS, TAIL_APPENDAGE, LIMB_ACCENT);
        };
    }
}
