package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public interface TraitBehavior {
    Identifier typeId();

    Codec<TraitBehavior> CODEC = Identifier.CODEC.dispatch(
            "type",
            TraitBehavior::typeId,
            TraitBehaviorRegistry::codecFor
    );

    record AttributeBehavior(
            Identifier attributeId,
            Identifier modifierId,
            double amount,
            String operation
    ) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "attribute");
        public static final MapCodec<AttributeBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("attribute").forGetter(AttributeBehavior::attributeId),
                Identifier.CODEC.fieldOf("modifier_id").forGetter(AttributeBehavior::modifierId),
                Codec.DOUBLE.fieldOf("amount").forGetter(AttributeBehavior::amount),
                Codec.STRING.optionalFieldOf("operation", "add_value").forGetter(AttributeBehavior::operation)
        ).apply(i, AttributeBehavior::new));

        public AttributeBehavior {
            Objects.requireNonNull(attributeId, "attributeId");
            Objects.requireNonNull(modifierId, "modifierId");
            Objects.requireNonNull(operation, "operation");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record MobEffectBehavior(
            Identifier effectId,
            int amplifier,
            boolean milkProof,
            boolean preserveWhenMorphed
    ) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "mob_effect");
        public static final MapCodec<MobEffectBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("effect").forGetter(MobEffectBehavior::effectId),
                Codec.INT.optionalFieldOf("amplifier", 0).forGetter(MobEffectBehavior::amplifier),
                Codec.BOOL.optionalFieldOf("milk_proof", true).forGetter(MobEffectBehavior::milkProof),
                Codec.BOOL.optionalFieldOf("preserve_when_morphed", true).forGetter(MobEffectBehavior::preserveWhenMorphed)
        ).apply(i, MobEffectBehavior::new));

        public MobEffectBehavior {
            Objects.requireNonNull(effectId, "effectId");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record DamageModifierBehavior(
            String kind,
            float multiplier,
            float flatBonus
    ) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "damage_modifier");
        public static final MapCodec<DamageModifierBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("kind").forGetter(DamageModifierBehavior::kind),
                Codec.FLOAT.optionalFieldOf("multiplier", 1.0f).forGetter(DamageModifierBehavior::multiplier),
                Codec.FLOAT.optionalFieldOf("flat_bonus", 0.0f).forGetter(DamageModifierBehavior::flatBonus)
        ).apply(i, DamageModifierBehavior::new));

        public DamageModifierBehavior {
            Objects.requireNonNull(kind, "kind");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record PassiveTickBehavior(String kind) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "passive_tick");
        public static final MapCodec<PassiveTickBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("kind").forGetter(PassiveTickBehavior::kind)
        ).apply(i, PassiveTickBehavior::new));

        public PassiveTickBehavior {
            Objects.requireNonNull(kind, "kind");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record OnHitBehavior(
            String kind,
            int durationTicks,
            int amplifier,
            int cooldownTicks
    ) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "on_hit");
        public static final MapCodec<OnHitBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("kind").forGetter(OnHitBehavior::kind),
                Codec.INT.optionalFieldOf("duration_ticks", 100).forGetter(OnHitBehavior::durationTicks),
                Codec.INT.optionalFieldOf("amplifier", 0).forGetter(OnHitBehavior::amplifier),
                Codec.INT.optionalFieldOf("cooldown_ticks", 100).forGetter(OnHitBehavior::cooldownTicks)
        ).apply(i, OnHitBehavior::new));

        public OnHitBehavior {
            Objects.requireNonNull(kind, "kind");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record ActiveAbilityBehavior(String kind, int cooldownTicks) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "active_ability");
        public static final MapCodec<ActiveAbilityBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("kind").forGetter(ActiveAbilityBehavior::kind),
                Codec.INT.optionalFieldOf("cooldown_ticks", 60).forGetter(ActiveAbilityBehavior::cooldownTicks)
        ).apply(i, ActiveAbilityBehavior::new));

        public ActiveAbilityBehavior {
            Objects.requireNonNull(kind, "kind");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record SocialReactionBehavior(String kind) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "social_reaction");
        public static final MapCodec<SocialReactionBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("kind").forGetter(SocialReactionBehavior::kind)
        ).apply(i, SocialReactionBehavior::new));

        public SocialReactionBehavior {
            Objects.requireNonNull(kind, "kind");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record SpinePostureBehavior(SpinePosture posture) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "spine_posture");
        public static final MapCodec<SpinePostureBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                SpinePosture.CODEC.fieldOf("posture").forGetter(SpinePostureBehavior::posture)
        ).apply(i, SpinePostureBehavior::new));

        public SpinePostureBehavior {
            Objects.requireNonNull(posture, "posture");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record VisionPostEffectBehavior(Identifier postEffectId, int hudTintArgb) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "vision_post_effect");
        public static final MapCodec<VisionPostEffectBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("post_effect").forGetter(VisionPostEffectBehavior::postEffectId),
                Codec.INT.optionalFieldOf("hud_tint", 0x3300FF66).forGetter(VisionPostEffectBehavior::hudTintArgb)
        ).apply(i, VisionPostEffectBehavior::new));

        public VisionPostEffectBehavior {
            Objects.requireNonNull(postEffectId, "postEffectId");
        }

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }

    record BodyScaleBehavior(double scaleDelta) implements TraitBehavior {
        public static final Identifier TYPE_ID = Identifier.fromNamespaceAndPath("biosplice", "body_scale");
        public static final MapCodec<BodyScaleBehavior> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.DOUBLE.fieldOf("scale_delta").forGetter(BodyScaleBehavior::scaleDelta)
        ).apply(i, BodyScaleBehavior::new));

        @Override
        public Identifier typeId() {
            return TYPE_ID;
        }
    }
}
