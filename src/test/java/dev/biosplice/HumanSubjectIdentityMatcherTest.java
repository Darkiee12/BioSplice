package dev.biosplice;

import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.HumanSubjectIdentityMatcher;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NullMarked
class HumanSubjectIdentityMatcherTest {
    private static final UUID DARK_UUID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID MINI_UUID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String DARK_URL = "https://textures.minecraft.net/texture/darknotphoton";
    private static final String FRIED_URL = "https://textures.minecraft.net/texture/friedsaanto";

    @Test
    void mojangSequencedSourceRejectsDifferentPlayerAndAcceptsOwner() {
        DnaVialComponent darkExternal = DnaVialComponent.externalPlayer("DarkNotPhoton", DARK_URL, false, true);
        HumanSubjectIdentityMatcher.ActiveHumanForm mini =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(MINI_UUID, "MiniJCm");
        HumanSubjectIdentityMatcher.ActiveHumanForm dark =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(DARK_UUID, "DarkNotPhoton");

        assertFalse(HumanSubjectIdentityMatcher.matches(mini, darkExternal));
        assertTrue(HumanSubjectIdentityMatcher.matches(dark, darkExternal));
    }

    @Test
    void disguisedPlayerMatchesDisguisedSourceAndNotOtherPlayers() {
        DnaVialComponent friedExternal = DnaVialComponent.externalPlayer("Fried_Saanto", FRIED_URL, false, true);
        DnaVialComponent darkBlood = DnaVialComponent.playerBlood(DARK_UUID.toString(), "DarkNotPhoton", 20.0, 0L);

        HumanSubjectIdentityMatcher.ActiveHumanForm darkDisguisedAsFried =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.DisguisedSkin(FRIED_URL, "Fried_Saanto", true);
        HumanSubjectIdentityMatcher.ActiveHumanForm miniNatural =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(MINI_UUID, "MiniJCm");

        assertTrue(HumanSubjectIdentityMatcher.matches(darkDisguisedAsFried, friedExternal));
        assertFalse(HumanSubjectIdentityMatcher.matches(miniNatural, friedExternal));
        assertFalse(HumanSubjectIdentityMatcher.matches(darkDisguisedAsFried, darkBlood));
    }

    @Test
    void bloodVialUuidSourceOnlyMatchesExactUuidOrBloodMorphedPlayer() {
        DnaVialComponent darkBlood = DnaVialComponent.playerBlood(DARK_UUID.toString(), "DarkNotPhoton", 20.0, 0L);
        HumanSubjectIdentityMatcher.ActiveHumanForm mini =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(MINI_UUID, "MiniJCm");
        HumanSubjectIdentityMatcher.ActiveHumanForm dark =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(DARK_UUID, "DarkNotPhoton");
        HumanSubjectIdentityMatcher.ActiveHumanForm miniMorphedAsDark =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.MorphedIntoPlayer(DARK_UUID, "DarkNotPhoton");

        assertFalse(HumanSubjectIdentityMatcher.matches(mini, darkBlood));
        assertTrue(HumanSubjectIdentityMatcher.matches(dark, darkBlood));
        assertTrue(HumanSubjectIdentityMatcher.matches(miniMorphedAsDark, darkBlood));
    }

    @Test
    void customSkinOnlyVialRejectsNaturalPlayersAndMatchesActiveSkinUrl() {
        DnaVialComponent customUrl = DnaVialComponent.externalPlayer("", FRIED_URL, true, false);
        HumanSubjectIdentityMatcher.ActiveHumanForm mini =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(MINI_UUID, "MiniJCm");
        HumanSubjectIdentityMatcher.ActiveHumanForm wearingSkin =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.DisguisedSkin(FRIED_URL, "", false);

        assertFalse(HumanSubjectIdentityMatcher.matches(mini, customUrl));
        assertTrue(HumanSubjectIdentityMatcher.matches(wearingSkin, customUrl));
    }

    @Test
    void genericUnattributedHumanVialAcceptsAnyNaturalPlayer() {
        DnaVialComponent generic = new DnaVialComponent(
                DnaVialComponent.HUMAN_DNA_ID, 20.0, 100, "", DnaLifeStage.HUMAN, 0L, ""
        );
        HumanSubjectIdentityMatcher.ActiveHumanForm mini =
                new HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(MINI_UUID, "MiniJCm");

        assertTrue(HumanSubjectIdentityMatcher.matches(mini, generic));
    }
}
