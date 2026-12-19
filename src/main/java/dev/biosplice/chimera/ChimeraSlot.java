package dev.biosplice.chimera;

import com.mojang.serialization.Codec;

import java.util.List;
import java.util.Locale;

public enum ChimeraSlot {
    HEAD_CREST("head_crest"),
    BACK_WINGS("back_wings"),
    TAIL_APPENDAGE("tail_appendage"),
    LIMB_ACCENT("limb_accent"),
    AURA_TRAIL("aura_trail");

    public static final Codec<ChimeraSlot> CODEC = Codec.STRING.xmap(
            ChimeraSlot::fromSerializedName,
            ChimeraSlot::serializedName
    );

    private final String serializedName;

    ChimeraSlot(String serializedName) {
        this.serializedName = serializedName;
    }

    public String serializedName() {
        return serializedName;
    }

    public static ChimeraSlot fromSerializedName(String raw) {
        if (raw == null || raw.isEmpty()) {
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
