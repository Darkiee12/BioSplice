package dev.biosplice;

import dev.biosplice.chimera.ChimeraArchetype;
import dev.biosplice.chimera.ChimeraData;
import dev.biosplice.chimera.ChimeraSlot;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChimeraDataTest {
    @Test
    void mapsAllFiveArchetypesFromMobIds() {
        assertEquals(ChimeraArchetype.QUADRUPED, ChimeraArchetype.fromMobId(Identifier.parse("minecraft:wolf")));
        assertEquals(ChimeraArchetype.BIPED, ChimeraArchetype.fromMobId(Identifier.parse("minecraft:enderman")));
        assertEquals(ChimeraArchetype.FLYING, ChimeraArchetype.fromMobId(Identifier.parse("minecraft:parrot")));
        assertEquals(ChimeraArchetype.AQUATIC, ChimeraArchetype.fromMobId(Identifier.parse("minecraft:axolotl")));
        assertEquals(ChimeraArchetype.ARTHROPOD, ChimeraArchetype.fromMobId(Identifier.parse("minecraft:spider")));
    }

    @Test
    void resolvesCanonicalSlotsForEveryArchetype() {
        for (ChimeraArchetype arch : ChimeraArchetype.values()) {
            List<ChimeraSlot> slots = ChimeraSlot.slotsForArchetype(arch);
            assertFalse(slots.isEmpty(), "Archetype " + arch);
            assertTrue(slots.size() <= ChimeraData.MAX_SLOTS);
        }
        assertTrue(ChimeraSlot.slotsForArchetype(ChimeraArchetype.FLYING).contains(ChimeraSlot.BACK_WINGS));
        assertTrue(ChimeraSlot.slotsForArchetype(ChimeraArchetype.QUADRUPED).contains(ChimeraSlot.TAIL_APPENDAGE));
        assertTrue(ChimeraSlot.slotsForArchetype(ChimeraArchetype.BIPED).contains(ChimeraSlot.AURA_TRAIL));
    }

    @Test
    void roundTripsChimeraDataThroughStreamCodec() {
        ChimeraData original = ChimeraData.createFromDonor(
                "minecraft:parrot",
                "Parrot",
                ChimeraArchetype.FLYING,
                0x22DDAA,
                0xEE4477,
                0.75f
        );
        ByteBuf buf = Unpooled.buffer();
        ChimeraData.STREAM_CODEC.encode(buf, original);
        ChimeraData decoded = ChimeraData.STREAM_CODEC.decode(buf);

        assertEquals(original.donorMobId(), decoded.donorMobId());
        assertEquals(original.donorDisplayName(), decoded.donorDisplayName());
        assertEquals(original.archetype(), decoded.archetype());
        assertEquals(original.primaryColor(), decoded.primaryColor());
        assertEquals(original.secondaryColor(), decoded.secondaryColor());
        assertEquals(original.activeSlots(), decoded.activeSlots());
        assertEquals(0.75f, decoded.graftProgress().value(), 0.0001f);

        ChimeraData clamped = original.withGraftProgress(Float.NaN);
        assertEquals(0.0f, clamped.graftProgress().value(), 0.0001f);
        assertEquals(1.0f, original.withGraftProgress(2.5f).graftProgress().value(), 0.0001f);
    }

    @Test
    void rejectsCorruptSlotCountInStreamCodec() {
        ByteBuf buf = Unpooled.buffer();
        ByteBufCodecs.STRING_UTF8.encode(buf, "minecraft:wolf");
        ByteBufCodecs.STRING_UTF8.encode(buf, "Wolf");
        ByteBufCodecs.VAR_INT.encode(buf, 0);
        buf.writeInt(0x112233);
        buf.writeInt(0x445566);
        ByteBufCodecs.VAR_INT.encode(buf, 99);
        assertThrows(IllegalArgumentException.class, () -> ChimeraData.STREAM_CODEC.decode(buf));
    }
}
