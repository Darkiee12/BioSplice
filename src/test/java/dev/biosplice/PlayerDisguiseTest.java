package dev.biosplice;

import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.PlayerDisguiseState;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerDisguiseTest {
    @Test
    void validatesMinecraftUsernames() {
        assertTrue(MojangProfileResolver.isValidUsername("Notch"));
        assertTrue(MojangProfileResolver.isValidUsername("Dark_Not_123"));
        assertTrue(MojangProfileResolver.isValidUsername("abc"));
        assertFalse(MojangProfileResolver.isValidUsername("ab"));
        assertFalse(MojangProfileResolver.isValidUsername("ThisUsernameIsWayTooLong"));
        assertFalse(MojangProfileResolver.isValidUsername("bad-name"));
        assertFalse(MojangProfileResolver.isValidUsername("space name"));
        assertFalse(MojangProfileResolver.isValidUsername(""));
        assertFalse(MojangProfileResolver.isValidUsername(null));
    }

    @Test
    void validatesSkinUrlsAndBlocksLocalTargets() {
        assertEquals(
                "https://textures.minecraft.net/texture/abcdef123456",
                MojangProfileResolver.validateSkinUrl("  https://textures.minecraft.net/texture/abcdef123456  ")
        );
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl(""));
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl("file:///etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl("http://localhost/skin.png"));
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl("http://127.0.0.1/skin.png"));
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl("http://192.168.1.5/skin.png"));
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl("http://10.0.0.1/skin.png"));
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl("http://172.16.0.2/skin.png"));
        assertThrows(IllegalArgumentException.class, () -> MojangProfileResolver.validateSkinUrl("https://user:pass@example.com/skin.png"));
    }

    @Test
    void parsesMojangProfileAndTexturesJson() {
        String lookupJson = "{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}";
        MojangProfileResolver.ProfileLookup lookup = MojangProfileResolver.parseProfileLookup(lookupJson);
        assertEquals("069a79f444e94726a5befca90e38aaf5", lookup.compactUuid());
        assertEquals("Notch", lookup.canonicalName());

        String classicPayload = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/classic123\"}}}";
        String classicB64 = Base64.getEncoder().encodeToString(classicPayload.getBytes(StandardCharsets.UTF_8));
        String classicSession = "{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"properties\":[{\"name\":\"textures\",\"value\":\"" + classicB64 + "\"}]}";
        MojangProfileResolver.TextureData classic = MojangProfileResolver.parseTexturesFromSessionJson(classicSession);
        assertEquals("https://textures.minecraft.net/texture/classic123", classic.skinUrl());
        assertFalse(classic.slim());

        String slimPayload = "{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/slim456\",\"metadata\":{\"model\":\"slim\"}}}}";
        String slimB64 = Base64.getEncoder().encodeToString(slimPayload.getBytes(StandardCharsets.UTF_8));
        String slimSession = "{\"id\":\"11111111111111111111111111111111\",\"properties\":[{\"name\":\"textures\",\"value\":\"" + slimB64 + "\"}]}";
        MojangProfileResolver.TextureData slim = MojangProfileResolver.parseTexturesFromSessionJson(slimSession);
        assertEquals("https://textures.minecraft.net/texture/slim456", slim.skinUrl());
        assertTrue(slim.slim());
    }

    @Test
    void respectsNameOverrideVsKeepNameModes() {
        UUID id = UUID.randomUUID();
        PlayerDisguiseState nameMode = new PlayerDisguiseState(id, "Notch", "https://textures.minecraft.net/texture/a", false, true);
        PlayerDisguiseState urlMode = new PlayerDisguiseState(id, "", "https://example.com/custom.png", true, false);
        assertTrue(nameMode.hasOverrideName());
        assertFalse(urlMode.hasOverrideName());
    }
}
