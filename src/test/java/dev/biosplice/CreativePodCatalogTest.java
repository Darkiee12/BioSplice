package dev.biosplice;

import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.CreativePodCatalog;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreativePodCatalogTest {

    @Test
    void filterPrioritizesExactThenPrefixThenSubstring() {
        UUID playerId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        List<CreativePodCatalog.Entry> entries = List.of(
                CreativePodCatalog.Entry.entity(Identifier.fromNamespaceAndPath("minecraft", "polar_bear"), "Polar Bear"),
                CreativePodCatalog.Entry.entity(Identifier.fromNamespaceAndPath("minecraft", "bat"), "Bat"),
                CreativePodCatalog.Entry.entity(Identifier.fromNamespaceAndPath("minecraft", "cat"), "Cat"),
                CreativePodCatalog.Entry.entity(Identifier.fromNamespaceAndPath("minecraft", "ocelot"), "Ocelot"),
                CreativePodCatalog.Entry.player(playerId, "CatPerson"),
                CreativePodCatalog.Entry.cobblemon(Identifier.fromNamespaceAndPath("cobblemon", "caterpie"), "caterpie", "Caterpie")
        );

        List<CreativePodCatalog.Entry> results = CreativePodCatalog.filter(entries, "cat");
        assertEquals(3, results.size());
        assertEquals("Cat", results.get(0).displayName());
        assertEquals("CatPerson", results.get(1).displayName());
        assertEquals("Caterpie", results.get(2).displayName());
    }

    @Test
    void playerEntryProducesPureHumanDnaComponent() {
        UUID uuid = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        CreativePodCatalog.Entry entry = CreativePodCatalog.Entry.player(uuid, "Darkness");
        DnaVialComponent dna = entry.toDnaComponent(1200L);

        assertTrue(dna.isHuman());
        assertEquals(100, dna.purity());
        assertEquals(DnaLifeStage.HUMAN, dna.stage());
        assertEquals(uuid.toString(), dna.variant());
        assertEquals("Darkness", dna.ownerName());
        assertEquals(1200L, dna.extractedAtTick());
    }

    @Test
    void cobblemonEntryCarriesSpeciesPropsAndDisplayName() {
        Identifier speciesId = Identifier.fromNamespaceAndPath("cobblemon", "magikarp");
        CreativePodCatalog.Entry entry = CreativePodCatalog.Entry.cobblemon(speciesId, "magikarp", "Magikarp");
        DnaVialComponent dna = entry.toDnaComponent(50L);

        assertEquals(CreativePodCatalog.COBBLEMON_POKEMON_ID, dna.mobId());
        assertEquals("magikarp", dna.variant());
        assertEquals(100, dna.purity());
        assertEquals("magikarp", dna.extraData().getStringOr("pokemon_props", ""));
        assertEquals("cobblemon:magikarp", dna.extraData().getStringOr("species_id", ""));
        assertEquals("Magikarp", dna.extraData().getStringOr("display_name", ""));
    }

    @Test
    void emptyQueryReturnsFullCatalog() {
        List<CreativePodCatalog.Entry> entries = List.of(
                CreativePodCatalog.Entry.entity(Identifier.fromNamespaceAndPath("minecraft", "wolf"), "Wolf"),
                CreativePodCatalog.Entry.entity(Identifier.fromNamespaceAndPath("minecraft", "fox"), "Fox")
        );

        assertEquals(entries, CreativePodCatalog.filter(entries, "   "));
    }

    @Test
    void avatarEntryProducesValidCustomAvatarDnaComponent() {
        dev.biosplice.domain.avatar.AvatarRef ref = new dev.biosplice.domain.avatar.AvatarRef(
                "sonic",
                dev.biosplice.domain.avatar.AvatarSourceKind.HOST_LOCAL_FOLDER,
                dev.biosplice.domain.avatar.AvatarContentHash.parseHex("a".repeat(64)),
                "Sonic The Hedgehog"
        );
        CreativePodCatalog.Entry entry = CreativePodCatalog.Entry.avatar(ref);
        DnaVialComponent dna = entry.toDnaComponent(250L);

        assertEquals(CreativePodCatalog.Kind.AVATAR, entry.kind());
        assertTrue(dna.isCustomAvatar());
        assertTrue(dna.avatarTarget().isPresent());
        assertEquals(DnaVialComponent.AVATAR_DNA_ID, dna.mobId());
        assertEquals("sonic", dna.variant());
        assertEquals("Sonic The Hedgehog", dna.displayLabel());
    }

    @Test
    void entityEntryRespectsAdultBabyAndPermanentBabyStages() {
        CreativePodCatalog.Entry wolf = CreativePodCatalog.Entry.entity(
                Identifier.fromNamespaceAndPath("minecraft", "wolf"),
                "Wolf"
        );

        assertEquals(DnaLifeStage.ADULT, wolf.toDnaComponent(0L, DnaLifeStage.ADULT).stage());
        assertEquals(DnaLifeStage.BABY, wolf.toDnaComponent(0L, DnaLifeStage.BABY).stage());
        assertEquals(DnaLifeStage.BABY_LOCKED, wolf.toDnaComponent(0L, DnaLifeStage.BABY_LOCKED).stage());
    }
}
