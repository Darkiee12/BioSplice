package dev.biosplice.dna;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.target.MorphTarget;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

public final class AvatarTargetCodec {
    private static final int MAX_CANONICAL_KEY_LEN = 128;
    private static final int MAX_DISPLAY_LABEL_LEN = 64;

    public static final Codec<AvatarSourceKind> SOURCE_KIND_CODEC = Codec.STRING.comapFlatMap(
            raw -> {
                if (raw == null || raw.isBlank()) {
                    return DataResult.error(() -> "Blank AvatarSourceKind");
                }
                try {
                    return DataResult.success(AvatarSourceKind.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    return DataResult.error(() -> "Unknown AvatarSourceKind: " + raw);
                }
            },
            Enum::name
    );

    public static final Codec<MorphTarget.AvatarPresentationPolicy> PRESENTATION_POLICY_CODEC = Codec.STRING.comapFlatMap(
            raw -> {
                if (raw == null || raw.isBlank()) {
                    return DataResult.error(() -> "Blank AvatarPresentationPolicy");
                }
                try {
                    return DataResult.success(MorphTarget.AvatarPresentationPolicy.valueOf(raw.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    return DataResult.error(() -> "Unknown AvatarPresentationPolicy: " + raw);
                }
            },
            Enum::name
    );

    public static final Codec<AvatarContentHash> CONTENT_HASH_CODEC = Codec.STRING.comapFlatMap(
            hex -> {
                try {
                    return DataResult.success(AvatarContentHash.parseHex(hex));
                } catch (IllegalArgumentException e) {
                    return DataResult.error(() -> "Invalid AvatarContentHash: " + e.getMessage());
                }
            },
            AvatarContentHash::toHex
    );

    public static final Codec<ScaleRatio> SCALE_RATIO_CODEC = Codec.FLOAT.comapFlatMap(
            value -> {
                try {
                    return DataResult.success(new ScaleRatio(value));
                } catch (IllegalArgumentException e) {
                    return DataResult.error(() -> "Invalid ScaleRatio: " + e.getMessage());
                }
            },
            ScaleRatio::value
    );

    public static final Codec<AvatarRef> AVATAR_REF_CODEC = RecordCodecBuilder.<RawAvatarRef>create(instance -> instance.group(
            Codec.STRING.fieldOf("canonical_key").forGetter(RawAvatarRef::canonicalKey),
            SOURCE_KIND_CODEC.fieldOf("source_kind").forGetter(RawAvatarRef::sourceKind),
            CONTENT_HASH_CODEC.fieldOf("content_hash").forGetter(RawAvatarRef::contentHash),
            Codec.STRING.fieldOf("display_label").forGetter(RawAvatarRef::displayLabel)
    ).apply(instance, RawAvatarRef::new)).comapFlatMap(
            raw -> {
                try {
                    return DataResult.success(new AvatarRef(
                            raw.canonicalKey(),
                            raw.sourceKind(),
                            raw.contentHash(),
                            raw.displayLabel()
                    ));
                } catch (IllegalArgumentException | NullPointerException e) {
                    return DataResult.error(() -> "Invalid AvatarRef: " + e.getMessage());
                }
            },
            ref -> new RawAvatarRef(ref.canonicalKey(), ref.sourceKind(), ref.contentHash(), ref.displayLabel())
    );

    public static final Codec<AvatarTarget> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            AVATAR_REF_CODEC.fieldOf("ref").forGetter(AvatarTarget::ref),
            SCALE_RATIO_CODEC.optionalFieldOf("requested_scale", ScaleRatio.IDENTITY).forGetter(AvatarTarget::requestedScale),
            PRESENTATION_POLICY_CODEC.optionalFieldOf(
                    "presentation_policy",
                    MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
            ).forGetter(AvatarTarget::presentationPolicy)
    ).apply(instance, AvatarTarget::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, AvatarTarget> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeUtf(val.ref().canonicalKey(), MAX_CANONICAL_KEY_LEN);
                buf.writeVarInt(val.ref().sourceKind().ordinal());
                buf.writeBytes(val.ref().contentHash().bytes());
                buf.writeUtf(val.ref().displayLabel(), MAX_DISPLAY_LABEL_LEN);
                buf.writeFloat(val.requestedScale().value());
                buf.writeVarInt(val.presentationPolicy().ordinal());
            },
            buf -> {
                String key = buf.readUtf(MAX_CANONICAL_KEY_LEN);
                int kindOrd = buf.readVarInt();
                AvatarSourceKind[] kinds = AvatarSourceKind.values();
                if (kindOrd < 0 || kindOrd >= kinds.length) {
                    throw new IllegalArgumentException("Invalid AvatarSourceKind wireId: " + kindOrd);
                }
                byte[] hashBytes = new byte[AvatarContentHash.SHA256_BYTES];
                buf.readBytes(hashBytes);
                String label = buf.readUtf(MAX_DISPLAY_LABEL_LEN);
                float scaleVal = buf.readFloat();
                int policyOrd = buf.readVarInt();
                MorphTarget.AvatarPresentationPolicy[] policies = MorphTarget.AvatarPresentationPolicy.values();
                if (policyOrd < 0 || policyOrd >= policies.length) {
                    throw new IllegalArgumentException("Invalid AvatarPresentationPolicy wireId: " + policyOrd);
                }
                return new AvatarTarget(
                        new AvatarRef(key, kinds[kindOrd], new AvatarContentHash(hashBytes), label),
                        new ScaleRatio(scaleVal),
                        policies[policyOrd]
                );
            }
    );

    private record RawAvatarRef(
            String canonicalKey,
            AvatarSourceKind sourceKind,
            AvatarContentHash contentHash,
            String displayLabel
    ) {}

    private AvatarTargetCodec() {}
}
