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
import java.util.UUID;

public record AvatarMorphSyncPayload(
        int entityId,
        SyncState state
) implements CustomPacketPayload {
    public sealed interface SyncState permits SyncState.Idle, SyncState.Active {
        record Idle() implements SyncState {
            public static final Idle INSTANCE = new Idle();
        }

        record Active(
                UUID transactionId,
                AvatarRef avatarRef,
                MorphPhase phase,
                RigExecutionPolicy.RenderHandoffMode handoffMode,
                RigExecutionPolicy.AvatarStageKind stageKind,
                UnitInterval stageProgress,
                PartRegionMask hiddenVanillaMask,
                ScaleRatio targetScale
        ) implements SyncState {
            public Active {
                Objects.requireNonNull(transactionId, "transactionId");
                Objects.requireNonNull(avatarRef, "avatarRef");
                Objects.requireNonNull(phase, "phase");
                Objects.requireNonNull(handoffMode, "handoffMode");
                Objects.requireNonNull(stageKind, "stageKind");
                Objects.requireNonNull(stageProgress, "stageProgress");
                Objects.requireNonNull(hiddenVanillaMask, "hiddenVanillaMask");
                Objects.requireNonNull(targetScale, "targetScale");
            }
        }
    }

    public AvatarMorphSyncPayload {
        Objects.requireNonNull(state, "state");
    }

    public static AvatarMorphSyncPayload idle(int entityId) {
        return new AvatarMorphSyncPayload(entityId, SyncState.Idle.INSTANCE);
    }

    public static AvatarMorphSyncPayload active(
            int entityId,
            UUID transactionId,
            AvatarRef avatarRef,
            MorphPhase phase,
            RigExecutionPolicy.RenderHandoffMode handoffMode,
            RigExecutionPolicy.AvatarStageKind stageKind,
            UnitInterval stageProgress,
            PartRegionMask hiddenVanillaMask,
            ScaleRatio targetScale
    ) {
        return new AvatarMorphSyncPayload(
                entityId,
                new SyncState.Active(
                        transactionId,
                        avatarRef,
                        phase,
                        handoffMode,
                        stageKind,
                        stageProgress,
                        hiddenVanillaMask,
                        targetScale
                )
        );
    }

    public static final Type<AvatarMorphSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "avatar_morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AvatarMorphSyncPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeVarInt(val.entityId);
                        switch (val.state) {
                            case SyncState.Idle ignored -> buf.writeBoolean(false);
                            case SyncState.Active active -> {
                                buf.writeBoolean(true);
                                buf.writeUUID(active.transactionId());
                                AvatarWireCodecs.AVATAR_REF.encode(buf, active.avatarRef());
                                MorphPhase.STREAM_CODEC.encode(buf, active.phase());
                                AvatarWireCodecs.HANDOFF_MODE.encode(buf, active.handoffMode());
                                AvatarWireCodecs.AVATAR_STAGE_KIND.encode(buf, active.stageKind());
                                UnitInterval.STREAM_CODEC.encode(buf, active.stageProgress());
                                AvatarWireCodecs.PART_REGION_MASK.encode(buf, active.hiddenVanillaMask());
                                AvatarWireCodecs.SCALE_RATIO.encode(buf, active.targetScale());
                            }
                        }
                    },
                    buf -> {
                        int entityId = buf.readVarInt();
                        if (!buf.readBoolean()) {
                            return idle(entityId);
                        }
                        return active(
                                entityId,
                                buf.readUUID(),
                                AvatarWireCodecs.AVATAR_REF.decode(buf),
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
