package dev.biosplice.chimera;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

public enum ChimeraArchetype {
    QUADRUPED(0, "quadruped"),
    BIPED(1, "biped"),
    FLYING(2, "flying"),
    AQUATIC(3, "aquatic"),
    ARTHROPOD(4, "arthropod");

    public static final Codec<ChimeraArchetype> CODEC = Codec.STRING.xmap(
            ChimeraArchetype::fromSerializedName,
            ChimeraArchetype::serializedName
    );

    public static final StreamCodec<ByteBuf, ChimeraArchetype> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            ChimeraArchetype::fromWireId,
            ChimeraArchetype::wireId
    );

    private final int wireId;
    private final String serializedName;

    ChimeraArchetype(int wireId, String serializedName) {
        this.wireId = wireId;
        this.serializedName = serializedName;
    }

    public int wireId() {
        return wireId;
    }

    public String serializedName() {
        return serializedName;
    }

    public static ChimeraArchetype fromWireId(int id) {
        for (ChimeraArchetype value : values()) {
            if (value.wireId == id) {
                return value;
            }
        }
        return QUADRUPED;
    }

    public static ChimeraArchetype fromSerializedName(String raw) {
        if (raw == null || raw.isEmpty()) {
            return QUADRUPED;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (ChimeraArchetype value : values()) {
            if (value.serializedName.equals(norm)) {
                return value;
            }
        }
        return QUADRUPED;
    }

    public static ChimeraArchetype fromEntity(LivingEntity entity) {
        if (entity == null) {
            return QUADRUPED;
        }
        if (entity instanceof Player) {
            return BIPED;
        }
        return fromMobId(EntityType.getKey(entity.getType()));
    }

    public static ChimeraArchetype fromMobId(Identifier mobId) {
        if (mobId == null) {
            return QUADRUPED;
        }
        String path = mobId.getPath().toLowerCase(Locale.ROOT);
        return switch (path) {
            case "spider", "cave_spider", "silverfish", "endermite" -> ARTHROPOD;
            case "parrot", "bat", "bee", "phantom", "vex", "allay", "ghast",
                 "chicken", "ender_dragon", "wither", "happy_ghast" -> FLYING;
            case "dolphin", "axolotl", "squid", "glow_squid", "guardian",
                 "elder_guardian", "turtle", "frog", "cod", "salmon",
                 "pufferfish", "tropical_fish", "tadpole", "drowned", "nautilus" -> AQUATIC;
            case "human", "player", "villager", "wandering_trader", "pillager",
                 "vindicator", "evoker", "illusioner", "witch", "zombie",
                 "zombie_villager", "husk", "skeleton", "stray", "wither_skeleton",
                 "bogged", "creeper", "enderman", "piglin", "piglin_brute",
                 "zombified_piglin", "blaze", "breeze", "warden", "iron_golem",
                 "snow_golem", "copper_golem", "creaking", "shulker", "slime",
                 "magma_cube", "sulfur_cube" -> BIPED;
            default -> {
                if (path.contains("spider") || path.contains("mite") || path.contains("bug") || path.contains("mantis")) {
                    yield ARTHROPOD;
                }
                if (path.contains("bird") || path.contains("wing") || path.contains("bat") || path.contains("dragon") || path.contains("owl")) {
                    yield FLYING;
                }
                if (path.contains("fish") || path.contains("squid") || path.contains("shark") || path.contains("whale") || path.contains("crab")) {
                    yield AQUATIC;
                }
                yield QUADRUPED;
            }
        };
    }
}
