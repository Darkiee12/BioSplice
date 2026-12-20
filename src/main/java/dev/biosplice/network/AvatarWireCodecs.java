package dev.biosplice.network;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public final class AvatarWireCodecs {
    public static final int MAX_CANONICAL_KEY_LEN = 128;
    public static final int MAX_DISPLAY_LABEL_LEN = 64;
    public static final int MAX_DIAGNOSTIC_CODE_LEN = 128;
    public static final int MAX_SPECIAL_PART_COUNT = 256;
    public static final int MAX_NON_STANDARD_ROOT_COUNT = 256;

    public static final StreamCodec<ByteBuf, AvatarSourceKind> SOURCE_KIND = ByteBufCodecs.VAR_INT.map(
            ord -> enumByOrdinal(AvatarSourceKind.values(), ord, "AvatarSourceKind"),
            Enum::ordinal
    );

    public static final StreamCodec<ByteBuf, AvatarRigTopology.AvatarFailureReason> FAILURE_REASON = ByteBufCodecs.VAR_INT.map(
            ord -> enumByOrdinal(AvatarRigTopology.AvatarFailureReason.values(), ord, "AvatarFailureReason"),
            Enum::ordinal
    );

    public static final StreamCodec<ByteBuf, RigExecutionPolicy.RenderHandoffMode> HANDOFF_MODE = ByteBufCodecs.VAR_INT.map(
            ord -> enumByOrdinal(RigExecutionPolicy.RenderHandoffMode.values(), ord, "RenderHandoffMode"),
            Enum::ordinal
    );

    public static final StreamCodec<ByteBuf, RigExecutionPolicy.AvatarStageKind> AVATAR_STAGE_KIND = ByteBufCodecs.VAR_INT.map(
            ord -> enumByOrdinal(RigExecutionPolicy.AvatarStageKind.values(), ord, "AvatarStageKind"),
            Enum::ordinal
    );

    public static final StreamCodec<ByteBuf, AvatarContentHash> CONTENT_HASH = StreamCodec.of(
            (buf, val) -> buf.writeBytes(val.bytes()),
            buf -> {
                byte[] raw = new byte[AvatarContentHash.SHA256_BYTES];
                buf.readBytes(raw);
                return new AvatarContentHash(raw);
            }
    );

    public static final StreamCodec<ByteBuf, PartRegionMask> PART_REGION_MASK = ByteBufCodecs.VAR_INT.map(
            PartRegionMask::new,
            PartRegionMask::bits
    );

    public static final StreamCodec<ByteBuf, ScaleRatio> SCALE_RATIO = StreamCodec.of(
            (buf, val) -> buf.writeFloat(val.value()),
            buf -> new ScaleRatio(buf.readFloat())
    );

    public static final StreamCodec<FriendlyByteBuf, AvatarRef> AVATAR_REF = StreamCodec.of(
            (buf, val) -> {
                buf.writeUtf(val.canonicalKey(), MAX_CANONICAL_KEY_LEN);
                SOURCE_KIND.encode(buf, val.sourceKind());
                CONTENT_HASH.encode(buf, val.contentHash());
                buf.writeUtf(val.displayLabel(), MAX_DISPLAY_LABEL_LEN);
            },
            buf -> new AvatarRef(
                    buf.readUtf(MAX_CANONICAL_KEY_LEN),
                    SOURCE_KIND.decode(buf),
                    CONTENT_HASH.decode(buf),
                    buf.readUtf(MAX_DISPLAY_LABEL_LEN)
            )
    );

    private enum TopologyWireTag {
        VANILLA_MIMIC,
        PARTIAL_MIMIC,
        CUSTOM_LUA_ROOT,
        UNAVAILABLE
    }

    public static final StreamCodec<FriendlyByteBuf, AvatarRigTopology> RIG_TOPOLOGY = StreamCodec.of(
            (buf, val) -> {
                switch (val) {
                    case AvatarRigTopology.VanillaMimicRig r -> {
                        buf.writeVarInt(TopologyWireTag.VANILLA_MIMIC.ordinal());
                        CONTENT_HASH.encode(buf, r.digest());
                        PART_REGION_MASK.encode(buf, r.mimicRegions());
                        buf.writeVarInt(r.extraSpecialPartCount());
                    }
                    case AvatarRigTopology.PartialMimicRig r -> {
                        buf.writeVarInt(TopologyWireTag.PARTIAL_MIMIC.ordinal());
                        CONTENT_HASH.encode(buf, r.digest());
                        PART_REGION_MASK.encode(buf, r.mappedRegions());
                        PART_REGION_MASK.encode(buf, r.unmappedCoreRegions());
                        buf.writeBoolean(r.hasLuaScripts());
                    }
                    case AvatarRigTopology.CustomLuaRootRig r -> {
                        buf.writeVarInt(TopologyWireTag.CUSTOM_LUA_ROOT.ordinal());
                        CONTENT_HASH.encode(buf, r.digest());
                        buf.writeVarInt(r.nonStandardRootCount());
                        buf.writeBoolean(r.hasLuaScripts());
                        buf.writeBoolean(r.declaresHudOrWorldParts());
                    }
                    case AvatarRigTopology.UnavailableAvatar u -> {
                        buf.writeVarInt(TopologyWireTag.UNAVAILABLE.ordinal());
                        FAILURE_REASON.encode(buf, u.reason());
                        buf.writeUtf(u.diagnosticCode(), MAX_DIAGNOSTIC_CODE_LEN);
                    }
                }
            },
            buf -> {
                TopologyWireTag tag = enumByOrdinal(TopologyWireTag.values(), buf.readVarInt(), "TopologyWireTag");
                return switch (tag) {
                    case VANILLA_MIMIC -> {
                        AvatarContentHash digest = CONTENT_HASH.decode(buf);
                        PartRegionMask mimic = PART_REGION_MASK.decode(buf);
                        int extra = buf.readVarInt();
                        if (extra < 0 || extra > MAX_SPECIAL_PART_COUNT) {
                            throw new IllegalArgumentException("extraSpecialPartCount out of range: " + extra);
                        }
                        yield new AvatarRigTopology.VanillaMimicRig(digest, mimic, extra);
                    }
                    case PARTIAL_MIMIC -> new AvatarRigTopology.PartialMimicRig(
                            CONTENT_HASH.decode(buf),
                            PART_REGION_MASK.decode(buf),
                            PART_REGION_MASK.decode(buf),
                            buf.readBoolean()
                    );
                    case CUSTOM_LUA_ROOT -> {
                        AvatarContentHash digest = CONTENT_HASH.decode(buf);
                        int roots = buf.readVarInt();
                        if (roots < 0 || roots > MAX_NON_STANDARD_ROOT_COUNT) {
                            throw new IllegalArgumentException("nonStandardRootCount out of range: " + roots);
                        }
                        yield new AvatarRigTopology.CustomLuaRootRig(
                                digest,
                                roots,
                                buf.readBoolean(),
                                buf.readBoolean()
                        );
                    }
                    case UNAVAILABLE -> new AvatarRigTopology.UnavailableAvatar(
                            FAILURE_REASON.decode(buf),
                            buf.readUtf(MAX_DIAGNOSTIC_CODE_LEN)
                    );
                };
            }
    );

    private static <E extends Enum<E>> E enumByOrdinal(E[] values, int ord, String name) {
        if (ord < 0 || ord >= values.length) {
            throw new IllegalArgumentException("Invalid " + name + " wireId: " + ord);
        }
        return values[ord];
    }

    private AvatarWireCodecs() {}
}
