package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.type.UnitInterval;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record AvatarMorphSyncPayload(
        int entityId,
        boolean active,
        Optional<UUID> transactionId,
        Optional<AvatarRef> avatarRef,
        MorphPhase phase,
        RigExecutionPolicy.RenderHandoffMode handoffMode,
        RigExecutionPolicy.AvatarStageKind stageKind,
        UnitInterval stageProgress,
        PartRegionMask hiddenVanillaMask,
        ScaleRatio targetScale
) implements CustomPacketPayload {
    public AvatarMorphSyncPayload {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(avatarRef, "avatarRef");
        phase = phase == null ? MorphPhase.IDLE : phase;
        handoffMode = handoffMode == null ? RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK : handoffMode;
        stageKind = stageKind == null ? RigExecutionPolicy.AvatarStageKind.ROLLBACK_IMMEDIATE : stageKind;
        stageProgress = stageProgress == null ? UnitInterval.ZERO : stageProgress;
        hiddenVanillaMask = hiddenVanillaMask == null ? PartRegionMask.EMPTY : hiddenVanillaMask;
        targetScale = targetScale == null ? ScaleRatio.IDENTITY : targetScale;
        if (active && (transactionId.isEmpty() || avatarRef.isEmpty())) {
            throw new IllegalArgumentException("Active AvatarMorphSyncPayload requires transactionId and avatarRef");
        }
    }

    public static AvatarMorphSyncPayload idle(int entityId) {
        return new AvatarMorphSyncPayload(
                entityId,
                false,
                Optional.empty(),
                Optional.empty(),
                MorphPhase.IDLE,
                RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK,
                RigExecutionPolicy.AvatarStageKind.ROLLBACK_IMMEDIATE,
                UnitInterval.ZERO,
                PartRegionMask.EMPTY,
                ScaleRatio.IDENTITY
        );
    }

    public static final Type<AvatarMorphSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "avatar_morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AvatarMorphSyncPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeVarInt(val.entityId);
                        buf.writeBoolean(val.active);
                        buf.writeBoolean(val.transactionId.isPresent());
                        val.transactionId.ifPresent(buf::writeUUID);
                        buf.writeBoolean(val.avatarRef.isPresent());
                        val.avatarRef.ifPresent(ref -> AvatarWireCodecs.AVATAR_REF.encode(buf, ref));
                        MorphPhase.STREAM_CODEC.encode(buf, val.phase);
                        AvatarWireCodecs.HANDOFF_MODE.encode(buf, val.handoffMode);
                        AvatarWireCodecs.AVATAR_STAGE_KIND.encode(buf, val.stageKind);
                        UnitInterval.STREAM_CODEC.encode(buf, val.stageProgress);
                        AvatarWireCodecs.PART_REGION_MASK.encode(buf, val.hiddenVanillaMask);
                        AvatarWireCodecs.SCALE_RATIO.encode(buf, val.targetScale);
                    },
                    buf -> {
                        int entityId = buf.readVarInt();
                        boolean active = buf.readBoolean();
                        Optional<UUID> txId = buf.readBoolean() ? Optional.of(buf.readUUID()) : Optional.empty();
                        Optional<AvatarRef> ref = buf.readBoolean() ? Optional.of(AvatarWireCodecs.AVATAR_REF.decode(buf)) : Optional.empty();
                        return new AvatarMorphSyncPayload(
                                entityId,
                                active,
                                txId,
                                ref,
                                MorphPhase.STREAM_CODEC.decode(buf),
                                AvatarWireCodecs.HANDOFF_MODE.decode(buf),
                                AvatarWireCodecs.AVATAR_STAGE_KIND.decode(buf),
                                UnitInterval.STREAM_CODEC.decode(buf),
                                AvatarWireCodecs.PART_REGION_MASK.decode(buf),
                                AvatarWireCodecs.SCALE_RATIO.decode(buf)
                        );
                    }
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
