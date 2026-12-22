package dev.biosplice.client;

import net.minecraft.client.player.LocalPlayer;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.StageCommentary;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

public final class ClientPodCommentaryTracker {
    private static String activeSessionKey = "";
    private static final Set<String> EMITTED_KEYS = new HashSet<>();

    private ClientPodCommentaryTracker() {}

    public static void reset() {
        activeSessionKey = "";
        EMITTED_KEYS.clear();
    }

    public static void tick(Minecraft mc) {
        if (!(mc.player instanceof LocalPlayer) || !(mc.gui instanceof net.minecraft.client.gui.Gui)) {
            return;
        }
        if (!BioSpliceConfig.get().enablePodCommentary) {
            return;
        }
        Optional<ClientMorphState.CommentaryObservation> observedOpt = ClientMorphState.resolveObservedCommentary(mc);
        if (observedOpt.isEmpty()) {
            if (!activeSessionKey.isEmpty()) {
                reset();
            }
            return;
        }
        ClientMorphState.CommentaryObservation obs = observedOpt.get();
        if (!obs.sessionKey().equals(activeSessionKey)) {
            activeSessionKey = obs.sessionKey();
            EMITTED_KEYS.clear();
        }
        StageCommentary resolved = StageCommentary.resolve(obs.snapshot());
        if (resolved instanceof StageCommentary.Line(String key, String text)) {
            if (EMITTED_KEYS.add(key)) {
                mc.player.sendSystemMessage(formatChatLine(text));
            }
        }
    }

    private static Component formatChatLine(String fullText) {
        if (fullText.startsWith(StageCommentary.CHAT_PREFIX)) {
            String body = fullText.substring(StageCommentary.CHAT_PREFIX.length());
            MutableComponent prefix = Component.literal(StageCommentary.CHAT_PREFIX).withStyle(ChatFormatting.AQUA);
            return prefix.append(Component.literal(body).withStyle(ChatFormatting.GRAY));
        }
        return Component.literal(fullText).withStyle(ChatFormatting.GRAY);
    }
}
