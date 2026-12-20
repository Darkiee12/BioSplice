package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.morph.MorphPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record MobMorphSyncPayload(
        int entityId,
        BlockPos podPos,
        MorphPhase phase,
        String targetMobId,
        String targetVariant,
        boolean targetBaby,
        int elapsedTicks,
        int totalTicks,
        double helmetY
) implements CustomPacketPayload {
    public static final int MAX_ID_LENGTH = 128;
    public static final int MAX_VARIANT_LENGTH = 128;

    public MobMorphSyncPayload {
        podPos = Objects.requireNonNull(podPos, "podPos").immutable();
        phase = phase == null ? MorphPhase.IDLE : phase;
        targetMobId = truncate(targetMobId, MAX_ID_LENGTH);
        targetVariant = truncate(targetVariant, MAX_VARIANT_LENGTH);
        elapsedTicks = Math.max(0, elapsedTicks);
        totalTicks = Math.max(1, totalTicks);
        helmetY = Double.isFinite(helmetY) ? helmetY : 0.0;
    }

    private static String truncate(String raw, int maxLen) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return raw.length() <= maxLen ? raw : raw.substring(0, maxLen);
    }

    public static final Type<MobMorphSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "mob_morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MobMorphSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeVarInt(val.entityId);
                buf.writeBlockPos(val.podPos);
                MorphPhase.STREAM_CODEC.encode(buf, val.phase);
                buf.writeUtf(val.targetMobId, MAX_ID_LENGTH);
                buf.writeUtf(val.targetVariant, MAX_VARIANT_LENGTH);
                buf.writeBoolean(val.targetBaby);
                buf.writeVarInt(val.elapsedTicks);
                buf.writeVarInt(val.totalTicks);
                buf.writeDouble(val.helmetY);
            },
            buf -> new MobMorphSyncPayload(
                    buf.readVarInt(),
                    buf.readBlockPos(),
                    MorphPhase.STREAM_CODEC.decode(buf),
                    buf.readUtf(MAX_ID_LENGTH),
                    buf.readUtf(MAX_VARIANT_LENGTH),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readDouble()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
