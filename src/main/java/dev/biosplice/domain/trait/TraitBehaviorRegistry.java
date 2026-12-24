package dev.biosplice.domain.trait;

import com.mojang.serialization.MapCodec;
import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public final class TraitBehaviorRegistry {
    public static final Identifier REGISTRY_ID = Identifier.fromNamespaceAndPath("biosplice", "trait_behavior_type");

    private static final Map<Identifier, MapCodec<? extends TraitBehavior>> CODECS = new ConcurrentHashMap<>();

    static {
        registerBuiltIns();
    }

    private TraitBehaviorRegistry() {}

    public static void registerBuiltIns() {
        register(TraitBehavior.AttributeBehavior.TYPE_ID, TraitBehavior.AttributeBehavior.MAP_CODEC);
        register(TraitBehavior.MobEffectBehavior.TYPE_ID, TraitBehavior.MobEffectBehavior.MAP_CODEC);
        register(TraitBehavior.DamageModifierBehavior.TYPE_ID, TraitBehavior.DamageModifierBehavior.MAP_CODEC);
        register(TraitBehavior.PassiveTickBehavior.TYPE_ID, TraitBehavior.PassiveTickBehavior.MAP_CODEC);
        register(TraitBehavior.OnHitBehavior.TYPE_ID, TraitBehavior.OnHitBehavior.MAP_CODEC);
        register(TraitBehavior.ActiveAbilityBehavior.TYPE_ID, TraitBehavior.ActiveAbilityBehavior.MAP_CODEC);
        register(TraitBehavior.SocialReactionBehavior.TYPE_ID, TraitBehavior.SocialReactionBehavior.MAP_CODEC);
        register(TraitBehavior.SpinePostureBehavior.TYPE_ID, TraitBehavior.SpinePostureBehavior.MAP_CODEC);
        register(TraitBehavior.VisionPostEffectBehavior.TYPE_ID, TraitBehavior.VisionPostEffectBehavior.MAP_CODEC);
        register(TraitBehavior.BodyScaleBehavior.TYPE_ID, TraitBehavior.BodyScaleBehavior.MAP_CODEC);
    }

    public static void register(Identifier id, MapCodec<? extends TraitBehavior> codec) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(codec, "codec");
        CODECS.put(id, codec);
    }

    public static MapCodec<? extends TraitBehavior> codecFor(Identifier id) {
        MapCodec<? extends TraitBehavior> found = CODECS.get(id);
        if (found == null) {
            throw new IllegalArgumentException("Unknown TraitBehavior type: " + id);
        }
        return found;
    }

    public static boolean isRegistered(Identifier id) {
        return CODECS.containsKey(id);
    }

    public static Map<Identifier, MapCodec<? extends TraitBehavior>> all() {
        return Collections.unmodifiableMap(CODECS);
    }
}
