package dev.biosplice.dna;

import org.jspecify.annotations.NullMarked;

import java.util.UUID;

@NullMarked
public final class HumanSubjectIdentityMatcher {
    private HumanSubjectIdentityMatcher() {}

    public sealed interface ActiveHumanForm permits
            ActiveHumanForm.NaturalSelf,
            ActiveHumanForm.DisguisedSkin,
            ActiveHumanForm.MorphedIntoPlayer {
        record NaturalSelf(UUID playerUuid, String username) implements ActiveHumanForm {}

        record DisguisedSkin(String skinUrl, String displayName, boolean overrideName) implements ActiveHumanForm {}

        record MorphedIntoPlayer(UUID targetUuid, String targetName) implements ActiveHumanForm {}
    }

    public sealed interface ExpectedHumanSource permits
            ExpectedHumanSource.AnyHuman,
            ExpectedHumanSource.PlayerUuid,
            ExpectedHumanSource.ExternalPlayer,
            ExpectedHumanSource.CustomSkinOnly,
            ExpectedHumanSource.NamedPlayer {
        enum AnyHuman implements ExpectedHumanSource { INSTANCE }

        record PlayerUuid(UUID uuid, String ownerName) implements ExpectedHumanSource {}

        record ExternalPlayer(String skinUrl, String ownerName) implements ExpectedHumanSource {}

        record CustomSkinOnly(String skinUrl) implements ExpectedHumanSource {}

        record NamedPlayer(String ownerName) implements ExpectedHumanSource {}
    }

    private sealed interface UuidParse permits UuidParse.Invalid, UuidParse.Valid {
        enum Invalid implements UuidParse { INSTANCE }

        record Valid(UUID uuid) implements UuidParse {}
    }

    public static ExpectedHumanSource classifyExpected(DnaVialComponent expectedSource) {
        String cleanOwner = expectedSource.ownerName().trim();
        boolean specificOwner = isSpecificOwnerName(cleanOwner);
        if (expectedSource.hasCustomSkinUrl()) {
            String cleanUrl = expectedSource.customSkinUrl().trim();
            if (specificOwner) {
                return new ExpectedHumanSource.ExternalPlayer(cleanUrl, cleanOwner);
            }
            return new ExpectedHumanSource.CustomSkinOnly(cleanUrl);
        }
        String cleanVariant = expectedSource.variant().trim();
        if (parseUuid(cleanVariant) instanceof UuidParse.Valid(UUID parsed)) {
            return new ExpectedHumanSource.PlayerUuid(parsed, specificOwner ? cleanOwner : "");
        }
        if (cleanVariant.startsWith("https://")
                || cleanVariant.startsWith("http://")
                || cleanVariant.startsWith("local:")) {
            if (specificOwner) {
                return new ExpectedHumanSource.ExternalPlayer(cleanVariant, cleanOwner);
            }
            return new ExpectedHumanSource.CustomSkinOnly(cleanVariant);
        }
        if (specificOwner) {
            return new ExpectedHumanSource.NamedPlayer(cleanOwner);
        }
        return ExpectedHumanSource.AnyHuman.INSTANCE;
    }

    public static boolean matches(ActiveHumanForm current, DnaVialComponent expectedSource) {
        if (!expectedSource.isHuman()) {
            return false;
        }
        return matches(current, classifyExpected(expectedSource));
    }

    public static boolean matches(ActiveHumanForm current, ExpectedHumanSource expected) {
        return switch (expected) {
            case ExpectedHumanSource.AnyHuman _ -> true;
            case ExpectedHumanSource.PlayerUuid(UUID expectedUuid, String expectedOwner) -> switch (current) {
                case ActiveHumanForm.NaturalSelf(UUID playerUuid, _) -> playerUuid.equals(expectedUuid);
                case ActiveHumanForm.MorphedIntoPlayer(UUID targetUuid, _) -> targetUuid.equals(expectedUuid);
                case ActiveHumanForm.DisguisedSkin(_, String displayName, boolean overrideName) ->
                        overrideName && !expectedOwner.isEmpty() && displayName.equalsIgnoreCase(expectedOwner);
            };
            case ExpectedHumanSource.ExternalPlayer(String expectedUrl, String expectedOwner) -> switch (current) {
                case ActiveHumanForm.NaturalSelf(_, String username) -> username.equalsIgnoreCase(expectedOwner);
                case ActiveHumanForm.DisguisedSkin(String skinUrl, String displayName, boolean overrideName) ->
                        skinUrl.equalsIgnoreCase(expectedUrl)
                                || (overrideName && displayName.equalsIgnoreCase(expectedOwner));
                case ActiveHumanForm.MorphedIntoPlayer(_, String targetName) ->
                        !targetName.isEmpty() && targetName.equalsIgnoreCase(expectedOwner);
            };
            case ExpectedHumanSource.CustomSkinOnly(String expectedUrl) -> switch (current) {
                case ActiveHumanForm.DisguisedSkin(String skinUrl, _, _) -> skinUrl.equalsIgnoreCase(expectedUrl);
                case ActiveHumanForm.NaturalSelf _, ActiveHumanForm.MorphedIntoPlayer _ -> false;
            };
            case ExpectedHumanSource.NamedPlayer(String expectedOwner) -> switch (current) {
                case ActiveHumanForm.NaturalSelf(_, String username) -> username.equalsIgnoreCase(expectedOwner);
                case ActiveHumanForm.DisguisedSkin(_, String displayName, boolean overrideName) ->
                        overrideName && displayName.equalsIgnoreCase(expectedOwner);
                case ActiveHumanForm.MorphedIntoPlayer(_, String targetName) ->
                        !targetName.isEmpty() && targetName.equalsIgnoreCase(expectedOwner);
            };
        };
    }

    private static boolean isSpecificOwnerName(String trimmed) {
        return !trimmed.isEmpty()
                && !trimmed.equalsIgnoreCase("Player")
                && !trimmed.equalsIgnoreCase("Subject")
                && !trimmed.equalsIgnoreCase("Custom Skin");
    }

    private static UuidParse parseUuid(String raw) {
        if (raw.isEmpty()) {
            return UuidParse.Invalid.INSTANCE;
        }
        try {
            return new UuidParse.Valid(UUID.fromString(raw));
        } catch (IllegalArgumentException ignored) {
            return UuidParse.Invalid.INSTANCE;
        }
    }
}
