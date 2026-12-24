package dev.biosplice.client.trait;

import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.client.ClientCctvController;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.screen.trait.TraitAbilityWheelScreen;
import dev.biosplice.client.screen.trait.TraitIconRenderer;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.RadialWheelMath;
import dev.biosplice.domain.trait.TraitBehavior;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.network.TraitAbilityCooldownS2CPayload;
import dev.biosplice.network.TriggerTraitActiveC2SPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.trait.TraitAttachments;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ClientTraitAbilityWheel {
    private static final long HOLD_THRESHOLD_MS = 180L;
    private static final long TOAST_DURATION_MS = 1600L;

    private static @Nullable KeyMapping abilityKey = null;
    private static @Nullable Identifier selectedTraitId = null;
    private static long pressStartMs = 0L;
    private static boolean wheelOpenedThisPress = false;
    private static long selectToastUntilMs = 0L;

    private static final Map<Identifier, Long> COOLDOWN_END_MS = new HashMap<>();
    private static final Map<Identifier, Long> COOLDOWN_DURATION_MS = new HashMap<>();

    private ClientTraitAbilityWheel() {}

    public static void init() {
        KeyMapping.Category category = KeyMapping.Category.register(BioSpliceRegistries.id("biosplice"));
        abilityKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.biosplice.trait_ability",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_V,
                category
        ));
    }

    public static void reset() {
        selectedTraitId = null;
        pressStartMs = 0L;
        wheelOpenedThisPress = false;
        selectToastUntilMs = 0L;
        COOLDOWN_END_MS.clear();
        COOLDOWN_DURATION_MS.clear();
    }

    public static boolean isKeyDown() {
        if (abilityKey == null) {
            return false;
        }
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(abilityKey);
        if (bound.getType() == InputConstants.Type.KEYBOARD
                && bound.getValue() != InputConstants.UNKNOWN.getValue()) {
            return InputConstants.isKeyDown(bound.getValue());
        }
        return abilityKey.isDown();
    }

    public static String boundKeyLabel() {
        if (abilityKey == null) {
            return "V";
        }
        String s = abilityKey.getTranslatedKeyMessage().getString();
        return s.isEmpty() ? "V" : s;
    }

    public static void onCooldownSync(TraitAbilityCooldownS2CPayload payload) {
        long durMs = Math.max(500L, payload.cooldownTicks() * 50L);
        COOLDOWN_DURATION_MS.put(payload.traitId(), durMs);
        COOLDOWN_END_MS.put(payload.traitId(), System.currentTimeMillis() + durMs);
    }

    public static float cooldownRemaining01(Identifier traitId) {
        long end = COOLDOWN_END_MS.getOrDefault(traitId, 0L);
        long now = System.currentTimeMillis();
        if (now >= end) {
            return 0.0f;
        }
        long dur = Math.max(1L, COOLDOWN_DURATION_MS.getOrDefault(traitId, 1000L));
        return Math.min(1.0f, (float) (end - now) / (float) dur);
    }

    public static long cooldownRemainingMs(Identifier traitId) {
        long end = COOLDOWN_END_MS.getOrDefault(traitId, 0L);
        return Math.max(0L, end - System.currentTimeMillis());
    }

    public static @Nullable Identifier selectedTraitId() {
        return selectedTraitId;
    }

    public static void selectTrait(Identifier traitId) {
        selectedTraitId = traitId;
        selectToastUntilMs = System.currentTimeMillis() + TOAST_DURATION_MS;
    }

    public static List<TraitDefinition> ownedCastableActives(LocalPlayer player) {
        PlayerTraitProfile profile = TraitAttachments.get(player);
        boolean morphed = PlayerShape.getCurrentShape(player) instanceof LivingEntity;
        Set<Identifier> active = profile.activeTraitsDuringMorph(morphed);
        TraitRegistry registry = TraitRegistry.instance();
        List<TraitDefinition> result = new ArrayList<>();
        for (Identifier tid : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(tid);
            if (defOpt.isEmpty()) continue;
            TraitDefinition def = defOpt.get();
            for (TraitBehavior behavior : def.behaviors()) {
                if (behavior instanceof TraitBehavior.ActiveAbilityBehavior act
                        && RadialWheelMath.isCastableActiveKind(act.kind())) {
                    result.add(def);
                    break;
                }
            }
        }
        return result;
    }

    public static @Nullable TraitDefinition resolveSelected(LocalPlayer player) {
        List<TraitDefinition> actives = ownedCastableActives(player);
        if (actives.isEmpty()) {
            selectedTraitId = null;
            return null;
        }
        if (selectedTraitId != null) {
            for (TraitDefinition def : actives) {
                if (def.id().equals(selectedTraitId)) {
                    return def;
                }
            }
        }
        TraitDefinition first = actives.getFirst();
        selectedTraitId = first.id();
        return first;
    }

    public static boolean tryCastSelected(Minecraft client) {
        if (!(client.player instanceof LocalPlayer player) || player.isSpectator()) {
            return false;
        }
        if (ClientMorphState.isInsideChamber() || ClientCctvController.isActive()) {
            return false;
        }
        TraitDefinition selected = resolveSelected(player);
        if (selected == null || cooldownRemainingMs(selected.id()) > 0L) {
            return false;
        }
        ClientPlayNetworking.send(new TriggerTraitActiveC2SPayload(selected.id()));
        return true;
    }

    public static void clientTick(Minecraft client) {
        if (abilityKey == null || !(client.player instanceof LocalPlayer player)) {
            pressStartMs = 0L;
            wheelOpenedThisPress = false;
            return;
        }
        if (player.isSpectator() || ClientMorphState.isInsideChamber() || ClientCctvController.isActive()) {
            pressStartMs = 0L;
            wheelOpenedThisPress = false;
            return;
        }
        boolean down = isKeyDown();
        long now = System.currentTimeMillis();
        if (down) {
            if (client.gui.screen() != null) {
                return;
            }
            if (pressStartMs == 0L) {
                pressStartMs = now;
                wheelOpenedThisPress = false;
            } else if (!wheelOpenedThisPress && (now - pressStartMs) >= HOLD_THRESHOLD_MS) {
                List<TraitDefinition> actives = ownedCastableActives(player);
                if (!actives.isEmpty()) {
                    wheelOpenedThisPress = true;
                    client.setScreenAndShow(new TraitAbilityWheelScreen(actives));
                }
            }
        } else if (pressStartMs != 0L) {
            boolean opened = wheelOpenedThisPress;
            pressStartMs = 0L;
            wheelOpenedThisPress = false;
            if (!opened && client.gui.screen() == null) {
                tryCastSelected(client);
            }
        }
    }

    public static void renderHud(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof LocalPlayer player)
                || mc.gui.screen() != null
                || ClientCctvController.isActive()
                || ClientMorphState.isInsideChamber()) {
            return;
        }
        List<TraitDefinition> actives = ownedCastableActives(player);
        if (actives.isEmpty()) {
            return;
        }
        TraitDefinition selected = resolveSelected(player);
        if (selected == null) {
            return;
        }

        int w = g.guiWidth();
        int h = g.guiHeight();
        int size = 22;
        int x = w / 2 + 100;
        int y = h - size - 1;

        float cd = cooldownRemaining01(selected.id());
        g.fill(x, y, x + size, y + size, 0xCC0A111D);
        g.outline(x, y, size, size, cd > 0.0f ? 0xFF334155 : 0xFF22D3EE);
        TraitIconRenderer.render(g, selected.icon(), x + 3, y + 3, 16);

        if (cd > 0.0f) {
            int coverH = Math.max(1, Math.round((size - 2) * cd));
            g.fill(x + 1, y + size - 1 - coverH, x + size - 1, y + size - 1, 0x99040A12);
            long sec = (cooldownRemainingMs(selected.id()) + 999L) / 1000L;
            String secText = sec + "s";
            Font font = mc.font;
            g.text(font, secText, x + (size - font.width(secText)) / 2, y + 7, 0xFFFBBF24);
        }

        Font font = mc.font;
        String keyTag = boundKeyLabel();
        int tagW = font.width(keyTag) + 4;
        g.fill(x + size - tagW, y - 9, x + size, y, 0xCC0A111D);
        g.text(font, keyTag, x + size - tagW + 2, y - 8, 0xFF67E8F9);

        if (System.currentTimeMillis() < selectToastUntilMs) {
            String label = selected.displayNameText();
            int lw = font.width(label) + 8;
            int lx = Math.min(w - lw - 4, Math.max(4, x + size / 2 - lw / 2));
            int ly = y - 21;
            g.fill(lx, ly, lx + lw, ly + 11, 0xCC070E1A);
            g.outline(lx, ly, lw, 11, 0xFF22D3EE);
            g.text(font, label, lx + 4, ly + 2, 0xFFE2E8F0);
        }
    }
}
