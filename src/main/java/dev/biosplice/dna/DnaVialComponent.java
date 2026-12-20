package dev.biosplice.dna;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.type.Purity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;

public record DnaVialComponent(
        Identifier mobId,
        double sampleUnits,
        int purity,
        String variant,
        DnaLifeStage stage,
        long extractedAtTick,
        String ownerName,
        CompoundTag extraData,
        Optional<AvatarTarget> avatarTarget
) {
    public static final Identifier HUMAN_DNA_ID = Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "human");
    public static final Identifier AVATAR_DNA_ID = Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "avatar");
    public static final double PLAYER_TARGET_90 = 10.0;
    public static final String KEY_SKIN_URL = "skin_url";
    public static final String KEY_SKIN_SLIM = "skin_slim";
    public static final String KEY_OVERRIDE_NAME = "override_name";

    public DnaVialComponent {
        sampleUnits = (!Double.isFinite(sampleUnits) || sampleUnits < 0.0) ? 0.0 : sampleUnits;
        purity = Math.clamp(purity, 0, 100);
        variant = variant == null ? "" : variant;
        stage = stage == null ? DnaLifeStage.ADULT : stage;
        extractedAtTick = Math.max(0L, extractedAtTick);
        ownerName = ownerName == null ? "" : ownerName;
        extraData = extraData == null ? new CompoundTag() : extraData.copy();
        avatarTarget = avatarTarget == null ? Optional.empty() : avatarTarget;
        if (AVATAR_DNA_ID.equals(mobId) != avatarTarget.isPresent()) {
            throw new IllegalArgumentException("Avatar DNA requires AVATAR_DNA_ID and a present avatarTarget");
        }
    }

    public DnaVialComponent(
            Identifier mobId,
            double sampleUnits,
            int purity,
            String variant,
            DnaLifeStage stage,
            long extractedAtTick
    ) {
        this(mobId, sampleUnits, purity, variant, stage, extractedAtTick, "", new CompoundTag(), Optional.empty());
    }

    public DnaVialComponent(
            Identifier mobId,
            double sampleUnits,
            int purity,
            String variant,
            DnaLifeStage stage,
            long extractedAtTick,
            String ownerName
    ) {
        this(mobId, sampleUnits, purity, variant, stage, extractedAtTick, ownerName, new CompoundTag(), Optional.empty());
    }

    public DnaVialComponent(
            Identifier mobId,
            double sampleUnits,
            int purity,
            String variant,
            DnaLifeStage stage,
            long extractedAtTick,
            String ownerName,
            CompoundTag extraData
    ) {
        this(mobId, sampleUnits, purity, variant, stage, extractedAtTick, ownerName, extraData, Optional.empty());
    }

    public static final Codec<DnaVialComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("mob_id").forGetter(DnaVialComponent::mobId),
            Codec.DOUBLE.fieldOf("sample_units").forGetter(DnaVialComponent::sampleUnits),
            Codec.INT.fieldOf("purity").forGetter(DnaVialComponent::purity),
            Codec.STRING.optionalFieldOf("variant", "").forGetter(DnaVialComponent::variant),
            DnaLifeStage.CODEC.optionalFieldOf("stage", DnaLifeStage.ADULT).forGetter(DnaVialComponent::stage),
            Codec.LONG.optionalFieldOf("extracted_at_tick", 0L).forGetter(DnaVialComponent::extractedAtTick),
            Codec.STRING.optionalFieldOf("owner_name", "").forGetter(DnaVialComponent::ownerName),
            CompoundTag.CODEC.optionalFieldOf("extra_data", new CompoundTag()).forGetter(DnaVialComponent::extraData),
            AvatarTargetCodec.CODEC.optionalFieldOf("avatar_target").forGetter(DnaVialComponent::avatarTarget)
    ).apply(instance, DnaVialComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, DnaVialComponent> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> {
                Identifier.STREAM_CODEC.encode(buf, v.mobId);
                buf.writeDouble(v.sampleUnits);
                buf.writeVarInt(v.purity);
                buf.writeUtf(v.variant);
                DnaLifeStage.STREAM_CODEC.encode(buf, v.stage);
                buf.writeVarLong(v.extractedAtTick);
                buf.writeUtf(v.ownerName);
                ByteBufCodecs.COMPOUND_TAG.encode(buf, v.extraData);
                buf.writeBoolean(v.avatarTarget.isPresent());
                v.avatarTarget.ifPresent(target -> AvatarTargetCodec.STREAM_CODEC.encode(buf, target));
            },
            buf -> {
                Identifier mobId = Identifier.STREAM_CODEC.decode(buf);
                double units = buf.readDouble();
                int purity = buf.readVarInt();
                String variant = buf.readUtf();
                DnaLifeStage stage = DnaLifeStage.STREAM_CODEC.decode(buf);
                long extractedAtTick = buf.readVarLong();
                String ownerName = buf.readUtf();
                CompoundTag extraData = ByteBufCodecs.COMPOUND_TAG.decode(buf);
                Optional<AvatarTarget> avatar = buf.readBoolean()
                        ? Optional.of(AvatarTargetCodec.STREAM_CODEC.decode(buf))
                        : Optional.empty();
                return new DnaVialComponent(
                        mobId,
                        units,
                        purity,
                        variant,
                        stage,
                        extractedAtTick,
                        ownerName,
                        extraData,
                        avatar
                );
            }
    );

    public static DnaVialComponent playerBlood(String ownerUuid, String ownerName, double units, long gameTime) {
        int p = PurityMath.purityPercent(units, PLAYER_TARGET_90);
        DnaLifeStage st = computeHumanStage(units, DnaLifeStage.BABY);
        return new DnaVialComponent(HUMAN_DNA_ID, units, p, ownerUuid, st, gameTime, ownerName == null ? "" : ownerName);
    }

    public static DnaVialComponent humanBlood(String ownerUuid, long gameTime) {
        return playerBlood(ownerUuid, "Subject", 1.0, gameTime);
    }

    public static DnaVialComponent externalPlayer(String displayName, String skinUrl, boolean slim, boolean overrideName) {
        return externalPlayer(displayName, skinUrl, slim, overrideName, DnaLifeStage.HUMAN);
    }

    public static DnaVialComponent externalPlayer(String displayName, String skinUrl, boolean slim, boolean overrideName, DnaLifeStage lifeStage) {
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY_SKIN_URL, skinUrl == null ? "" : skinUrl);
        tag.putBoolean(KEY_SKIN_SLIM, slim);
        tag.putBoolean(KEY_OVERRIDE_NAME, overrideName);
        String label = (displayName != null && !displayName.isBlank()) ? displayName : "Custom Skin";
        DnaLifeStage resolvedStage = lifeStage == null ? DnaLifeStage.HUMAN : lifeStage;
        return new DnaVialComponent(HUMAN_DNA_ID, PLAYER_TARGET_90 * 2.0, 100, skinUrl == null ? "" : skinUrl, resolvedStage, 0L, label, tag);
    }

    public static DnaVialComponent customAvatar(AvatarTarget target, String overrideDisplayName, DnaLifeStage lifeStage) {
        if (target == null) {
            throw new IllegalArgumentException("target must not be null");
        }
        String label = (overrideDisplayName != null && !overrideDisplayName.isBlank())
                ? overrideDisplayName
                : target.ref().displayLabel();
        DnaLifeStage resolvedStage = lifeStage == null ? DnaLifeStage.HUMAN : lifeStage;
        return new DnaVialComponent(
                AVATAR_DNA_ID,
                PLAYER_TARGET_90 * 2.0,
                100,
                target.ref().canonicalKey(),
                resolvedStage,
                0L,
                label,
                new CompoundTag(),
                Optional.of(target)
        );
    }

    public boolean hasCustomSkinUrl() {
        return isHuman() && !customSkinUrl().isEmpty();
    }

    public String customSkinUrl() {
        if (extraData == null || !extraData.contains(KEY_SKIN_URL)) {
            return "";
        }
        return extraData.getStringOr(KEY_SKIN_URL, "");
    }

    public boolean isCustomSkinSlim() {
        return extraData != null && extraData.getBooleanOr(KEY_SKIN_SLIM, false);
    }

    public boolean overridesPlayerName() {
        return extraData != null && extraData.getBooleanOr(KEY_OVERRIDE_NAME, false);
    }

    public static DnaVialComponent fromProfile(MobDnaProfile profile, double units, String variant) {
        int p = PurityMath.purityPercent(units, profile.target90());
        DnaLifeStage st = computeStage(profile, units, DnaLifeStage.ADULT);
        return new DnaVialComponent(profile.mobId(), units, p, variant == null ? "" : variant, st, 0L, "", new CompoundTag());
    }

    public static DnaVialComponent fromEntity(LivingEntity entity, double units, String variant, CompoundTag extraData) {
        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        double target90 = MobCompatRegistry.resolveTarget90(id);
        int p = PurityMath.purityPercent(units, target90);
        boolean babySupported = MobCompatRegistry.resolveSupportsBaby(id, entity);
        DnaLifeStage st = babySupported ? (units >= target90 * 1.5 ? DnaLifeStage.ADULT : DnaLifeStage.BABY) : DnaLifeStage.ADULT;
        return new DnaVialComponent(id, units, p, variant == null ? "" : variant, st, 0L, "", extraData == null ? new CompoundTag() : extraData);
    }

    public boolean isHuman() {
        return HUMAN_DNA_ID.equals(mobId);
    }

    public boolean isCustomAvatar() {
        return AVATAR_DNA_ID.equals(mobId) && avatarTarget.isPresent();
    }

    public MorphTarget toMorphTarget() {
        if (isCustomAvatar()) {
            return avatarTarget.orElseThrow().toMorphTarget();
        }
        return new MorphTarget.MobSpecies(
                new MorphTarget.MobTypeId(mobId.getNamespace(), mobId.getPath()),
                dev.biosplice.domain.avatar.ScaleRatio.IDENTITY
        );
    }

    public boolean isBaby() {
        return stage.isBaby();
    }

    public boolean isBabyLocked() {
        return stage.isBabyLocked();
    }

    public boolean isValid() {
        if (mobId == null || mobId.getPath().isEmpty() || purity <= 0 || sampleUnits <= 0.0) {
            return false;
        }
        if (AVATAR_DNA_ID.equals(mobId)) {
            return avatarTarget.isPresent();
        }
        if (!DnaEligibility.isBiologicalId(mobId)) {
            return false;
        }
        return isHuman() || MobDnaProfile.byId(mobId).isPresent() || BuiltInRegistries.ENTITY_TYPE.containsKey(mobId);
    }

    public boolean isSameTargetAs(DnaVialComponent other) {
        if (!this.mobId.equals(other.mobId)) {
            return false;
        }
        if (this.isCustomAvatar() || other.isCustomAvatar()) {
            return this.avatarTarget.equals(other.avatarTarget)
                    && this.stage == other.stage;
        }
        if (this.isHuman()) {
            return this.variant.equals(other.variant)
                    && this.ownerName.equals(other.ownerName)
                    && this.isBaby() == other.isBaby()
                    && this.isBabyLocked() == other.isBabyLocked()
                    && this.extraData.equals(other.extraData);
        }
        return this.stage == other.stage
                && this.variant.equals(other.variant)
                && this.extraData.equals(other.extraData);
    }

    public boolean canRefineWith(DnaVialComponent other, long currentGameTime) {
        if (!this.isValid() || !other.isValid() || !this.isSameTargetAs(other)) {
            return false;
        }
        int pA = this.effectivePurity(currentGameTime);
        int pB = other.effectivePurity(currentGameTime);
        return Math.max(pA, pB) < 100;
    }

    public DnaVialComponent refineWith(DnaVialComponent other, long currentGameTime) {
        int pA = this.effectivePurity(currentGameTime);
        int pB = other.effectivePurity(currentGameTime);
        int refinedPurity = PurityMath.refinePurity(pA, pB);
        DnaVialComponent primary = pA >= pB ? this : other;
        double target90 = (isHuman() || isCustomAvatar()) ? PLAYER_TARGET_90 : MobCompatRegistry.resolveTarget90(primary.mobId);
        double nextUnits = Math.max(Math.max(this.sampleUnits, other.sampleUnits), PurityMath.unitsForPurity(refinedPurity, target90));
        long nextTick = isHuman() ? Math.max(this.extractedAtTick, other.extractedAtTick) : 0L;
        return new DnaVialComponent(
                primary.mobId,
                nextUnits,
                refinedPurity,
                primary.variant,
                primary.stage,
                nextTick,
                primary.ownerName,
                primary.extraData,
                primary.avatarTarget
        );
    }

    public String displayLabel() {
        if (isCustomAvatar()) {
            if (ownerName != null && !ownerName.isBlank()) {
                return ownerName;
            }
            return avatarTarget.map(t -> t.ref().displayLabel()).orElse("Avatar");
        }
        if (isHuman()) {
            return (ownerName != null && !ownerName.isEmpty()) ? ownerName : "Player";
        }
        return MobCompatRegistry.resolveDisplayName(mobId, variant, extraData);
    }

    public int effectivePurity(long currentGameTime) {
        if (!isHuman()) {
            return purity;
        }
        return SampleDecay.apply(Purity.clamped(purity), extractedAtTick, currentGameTime).value();
    }

    public DnaVialComponent refreshed(long currentGameTime) {
        if (!isHuman()) {
            return this;
        }
        return new DnaVialComponent(mobId, sampleUnits, purity, variant, stage, currentGameTime, ownerName, extraData, avatarTarget);
    }

    public DnaVialComponent addPlayerBlood(double addedUnits, long currentGameTime) {
        double nextUnits = SampleDecay.addUnits(this.sampleUnits, addedUnits);
        int nextPurity = PurityMath.purityPercent(nextUnits, PLAYER_TARGET_90);
        DnaLifeStage nextStage = computeHumanStage(nextUnits, this.stage);
        return new DnaVialComponent(HUMAN_DNA_ID, nextUnits, nextPurity, variant, nextStage, currentGameTime, ownerName, this.extraData, Optional.empty());
    }

    public DnaVialComponent addSamples(MobDnaProfile profile, double addedUnits, String newVariant) {
        double nextUnits = SampleDecay.addUnits(this.sampleUnits, addedUnits);
        int nextPurity = PurityMath.purityPercent(nextUnits, profile.target90());
        String resolvedVariant = (newVariant != null && !newVariant.isEmpty()) ? newVariant : this.variant;
        DnaLifeStage nextStage = this.stage.isBabyLocked()
                ? DnaLifeStage.BABY_LOCKED
                : computeStage(profile, nextUnits, this.stage);
        return new DnaVialComponent(profile.mobId(), nextUnits, nextPurity, resolvedVariant, nextStage, 0L, "", this.extraData, Optional.empty());
    }

    public DnaVialComponent addEntitySamples(LivingEntity entity, double addedUnits, String newVariant, CompoundTag newExtraData) {
        double nextUnits = SampleDecay.addUnits(this.sampleUnits, addedUnits);
        double target90 = MobCompatRegistry.resolveTarget90(this.mobId);
        int nextPurity = PurityMath.purityPercent(nextUnits, target90);
        String resolvedVariant = (newVariant != null && !newVariant.isEmpty()) ? newVariant : this.variant;
        CompoundTag resolvedExtra = (newExtraData != null && !newExtraData.isEmpty()) ? newExtraData : this.extraData;
        DnaLifeStage nextStage = this.stage.isBabyLocked()
                ? DnaLifeStage.BABY_LOCKED
                : (MobCompatRegistry.resolveSupportsBaby(this.mobId, entity)
                        ? (nextUnits >= target90 * 1.5 ? DnaLifeStage.ADULT : DnaLifeStage.BABY)
                        : DnaLifeStage.ADULT);
        return new DnaVialComponent(this.mobId, nextUnits, nextPurity, resolvedVariant, nextStage, 0L, "", resolvedExtra, Optional.empty());
    }

    public DnaVialComponent lockBaby() {
        if (!isBaby()) {
            return this;
        }
        return new DnaVialComponent(mobId, sampleUnits, purity, variant, DnaLifeStage.BABY_LOCKED, extractedAtTick, ownerName, extraData, avatarTarget);
    }

    public static DnaLifeStage computeHumanStage(double units, DnaLifeStage currentStage) {
        if (currentStage == DnaLifeStage.BABY_LOCKED) {
            return DnaLifeStage.BABY_LOCKED;
        }
        return units >= PLAYER_TARGET_90 * 1.5 ? DnaLifeStage.HUMAN : DnaLifeStage.BABY;
    }

    public static DnaLifeStage computeStage(MobDnaProfile profile, double units, DnaLifeStage currentStage) {
        if (!supportsBabyForm(profile.mobId())) {
            return DnaLifeStage.ADULT;
        }
        if (currentStage == DnaLifeStage.BABY_LOCKED) {
            return DnaLifeStage.BABY_LOCKED;
        }
        return units >= profile.target90() * 1.5 ? DnaLifeStage.ADULT : DnaLifeStage.BABY;
    }

    public static boolean supportsBabyForm(Identifier mobId) {
        return switch (mobId.getPath()) {
            case "human", "chicken", "dolphin", "horse", "cat", "wolf", "donkey", "camel", "frog", "slime", "magma_cube", "sulfur_cube", "cow",
                    "squid", "polar_bear", "panda", "rabbit", "llama", "armadillo", "axolotl" -> true;
            default -> false;
        };
    }
}
