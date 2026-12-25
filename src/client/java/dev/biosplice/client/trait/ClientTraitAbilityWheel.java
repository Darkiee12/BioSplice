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
import org.lwjgl.sdl.SDLMouse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ClientTraitAbilityWheel {
    private static final long TOAST_DURATION_MS = 1600L;

    private sealed interface KeyBindingSlot permits KeyBindingSlot.Unbound, KeyBindingSlot.Bound {
        enum Unbound implements KeyBindingSlot { INSTANCE }
        record Bound(KeyMapping mapping) implements KeyBindingSlot {}
    }

    public sealed interface SelectedTrait permits SelectedTrait.None, SelectedTrait.Selected {
        enum None implements SelectedTrait { INSTANCE }
        record Selected(Identifier id) implements SelectedTrait {}
    }

    public sealed interface ResolvedAbility permits ResolvedAbility.None, ResolvedAbility.Ready {
        enum None implements ResolvedAbility { INSTANCE }
        record Ready(TraitDefinition definition) implements ResolvedAbility {}
    }

    private static KeyBindingSlot openSkillsKey = KeyBindingSlot.Unbound.INSTANCE;
    private static KeyBindingSlot useSkillKey = KeyBindingSlot.Unbound.INSTANCE;
    private static SelectedTrait selectedTrait = SelectedTrait.None.INSTANCE;
    private static boolean openSkillsWasDown = false;
    private static boolean useSkillWasDown = false;
    private static long selectToastUntilMs = 0L;

    private static final Map<Identifier, Long> COOLDOWN_END_MS = new HashMap<>();
    private static final Map<Identifier, Long> COOLDOWN_DURATION_MS = new HashMap<>();

    private ClientTraitAbilityWheel() {}

    public static void init() {
        KeyMapping.Category category = KeyMapping.Category.register(BioSpliceRegistries.id("biosplice"));
        useSkillKey = new KeyBindingSlot.Bound(KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.biosplice.use_skill",
                InputConstants.Type.MOUSE,
                InputConstants.MOUSE_BUTTON_RIGHT,
                category
        )));
        openSkillsKey = new KeyBindingSlot.Bound(KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.biosplice.trait_ability",
                InputConstants.Type.MOUSE,
                InputConstants.MOUSE_BUTTON_MIDDLE,
                category
        )));
    }

    public static void reset() {
        selectedTrait = SelectedTrait.None.INSTANCE;
        openSkillsWasDown = false;
        useSkillWasDown = false;
        selectToastUntilMs = 0L;
        COOLDOWN_END_MS.clear();
        COOLDOWN_DURATION_MS.clear();
    }

    private static boolean isMappingPhysicallyDown(KeyBindingSlot slot) {
        if (!(slot instanceof KeyBindingSlot.Bound(KeyMapping mapping))) {
            return false;
        }
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
        if (bound.getValue() == InputConstants.UNKNOWN.getValue()) {
            return false;
        }
        if (bound.getType() == InputConstants.Type.KEYBOARD) {
            return InputConstants.isKeyDown(bound.getValue());
        }
        if (bound.getType() == InputConstants.Type.MOUSE) {
            int buttons = SDLMouse.SDL_GetMouseState(null, null);
            return switch (bound.getValue()) {
                case InputConstants.MOUSE_BUTTON_LEFT -> (buttons & SDLMouse.SDL_BUTTON_LMASK) != 0;
                case InputConstants.MOUSE_BUTTON_RIGHT -> (buttons & SDLMouse.SDL_BUTTON_RMASK) != 0;
                case InputConstants.MOUSE_BUTTON_MIDDLE -> (buttons & SDLMouse.SDL_BUTTON_MMASK) != 0;
                case SDLMouse.SDL_BUTTON_X1 -> (buttons & SDLMouse.SDL_BUTTON_X1MASK) != 0;
                case SDLMouse.SDL_BUTTON_X2 -> (buttons & SDLMouse.SDL_BUTTON_X2MASK) != 0;
                default -> mapping.isDown();
            };
        }
        return mapping.isDown();
    }

    private static String shortKeyLabel(KeyBindingSlot slot, String fallback) {
        if (!(slot instanceof KeyBindingSlot.Bound(KeyMapping mapping))) {
            return fallback;
        }
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
        if (bound.getType() == InputConstants.Type.MOUSE) {
            return switch (bound.getValue()) {
                case InputConstants.MOUSE_BUTTON_LEFT -> "LMB";
                case InputConstants.MOUSE_BUTTON_MIDDLE -> "MMB";
                case InputConstants.MOUSE_BUTTON_RIGHT -> "RMB";
                default -> {
                    String s = mapping.getTranslatedKeyMessage().getString();
                    yield s.isEmpty() ? fallback : s;
                }
            };
        }
        String s = mapping.getTranslatedKeyMessage().getString();
        return s.isEmpty() ? fallback : s;
    }

    public static boolean isKeyDown() {
        return isMappingPhysicallyDown(openSkillsKey);
    }

    public static boolean isUseSkillBoundToRightClick() {
        if (!(useSkillKey instanceof KeyBindingSlot.Bound(KeyMapping mapping))) {
            return true;
        }
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
        return bound.getType() == InputConstants.Type.MOUSE
                && bound.getValue() == InputConstants.MOUSE_BUTTON_RIGHT;
    }

    public static boolean isOpenSkillsBoundToMouseButton(int button) {
        if (!(openSkillsKey instanceof KeyBindingSlot.Bound(KeyMapping mapping))) {
            return false;
        }
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
        return bound.getType() == InputConstants.Type.MOUSE && bound.getValue() == button;
    }

    public static boolean isOpenSkillsBoundToKey(int keyCode) {
        if (!(openSkillsKey instanceof KeyBindingSlot.Bound(KeyMapping mapping))) {
            return false;
        }
        InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(mapping);
        return bound.getType() == InputConstants.Type.KEYBOARD && bound.getValue() == keyCode;
    }

    public static String boundKeyLabel() {
        return shortKeyLabel(openSkillsKey, "MMB");
    }

    public static String useSkillKeyLabel() {
        return shortKeyLabel(useSkillKey, "RMB");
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

    public static SelectedTrait selectedTrait() {
        return selectedTrait;
    }

    public static void selectTrait(Identifier traitId) {
        selectedTrait = new SelectedTrait.Selected(traitId);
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

    public static ResolvedAbility resolveSelected(LocalPlayer player) {
        return resolveSelected(ownedCastableActives(player));
    }

    private static ResolvedAbility resolveSelected(List<TraitDefinition> actives) {
        if (actives.isEmpty()) {
            selectedTrait = SelectedTrait.None.INSTANCE;
            return ResolvedAbility.None.INSTANCE;
        }
        if (selectedTrait instanceof SelectedTrait.Selected(Identifier currentId)) {
            for (TraitDefinition def : actives) {
                if (def.id().equals(currentId)) {
                    return new ResolvedAbility.Ready(def);
                }
            }
        }
        TraitDefinition first = actives.getFirst();
        selectedTrait = new SelectedTrait.Selected(first.id());
        return new ResolvedAbility.Ready(first);
    }

    public static boolean tryCastSelected(Minecraft client) {
        if (!(client.player instanceof LocalPlayer player) || player.isSpectator()) {
            return false;
        }
        if (ClientMorphState.isInsideChamber() || ClientCctvController.isActive()) {
            return false;
        }
        if (!(resolveSelected(player) instanceof ResolvedAbility.Ready(TraitDefinition selected))
                || cooldownRemainingMs(selected.id()) > 0L) {
            return false;
        }
        ClientPlayNetworking.send(new TriggerTraitActiveC2SPayload(selected.id()));
        return true;
    }

    public static void clientTick(Minecraft client) {
        if (!(client.player instanceof LocalPlayer player)) {
            openSkillsWasDown = false;
            useSkillWasDown = false;
            return;
        }
        if (player.isSpectator() || ClientMorphState.isInsideChamber() || ClientCctvController.isActive()) {
            openSkillsWasDown = false;
            useSkillWasDown = false;
            return;
        }
        boolean openDown = isMappingPhysicallyDown(openSkillsKey);
        if (openDown && !openSkillsWasDown && client.gui.screen() == null) {
            List<TraitDefinition> actives = ownedCastableActives(player);
            if (!actives.isEmpty()) {
                client.setScreenAndShow(new TraitAbilityWheelScreen(actives));
            }
        }
        openSkillsWasDown = openDown;

        if (!isUseSkillBoundToRightClick()) {
            boolean useDown = isMappingPhysicallyDown(useSkillKey);
            if (useDown && !useSkillWasDown && client.gui.screen() == null) {
                tryCastSelected(client);
            }
            useSkillWasDown = useDown;
        } else {
            useSkillWasDown = false;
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
        if (!(resolveSelected(actives) instanceof ResolvedAbility.Ready(TraitDefinition selected))) {
            return;
        }

        int w = g.guiWidth();
        int h = g.guiHeight();
        int size = 22;
        int x = w / 2 + 100;
        int y = h - size - 1;

        float cd = cooldownRemaining01(selected.id());
        g.fill(x, y, x + size, y + size, 0xCC0A111D);
        g.outline(x, y, size, size, cd > 0.0f ? 0xFF334155 : 0xFF475569);
        TraitIconRenderer.render(g, selected.icon(), x + 3, y + 3, 16);

        Font font = mc.font;
        if (cd > 0.0f) {
            int coverH = Math.max(1, Math.round((size - 2) * cd));
            g.fill(x + 1, y + size - 1 - coverH, x + size - 1, y + size - 1, 0x99040A12);
            long sec = (cooldownRemainingMs(selected.id()) + 999L) / 1000L;
            String secText = sec + "s";
            g.text(font, secText, x + (size - font.width(secText)) / 2, y + 7, 0xFFFBBF24);
        }

        if (System.currentTimeMillis() < selectToastUntilMs) {
            String label = selected.displayNameText();
            int lw = font.width(label) + 8;
            int lx = Math.min(w - lw - 4, Math.max(4, x + size / 2 - lw / 2));
            int ly = y - 14;
            g.fill(lx, ly, lx + lw, ly + 11, 0xCC070E1A);
            g.text(font, label, lx + 4, ly + 2, 0xFFE2E8F0);
        }
    }
}
