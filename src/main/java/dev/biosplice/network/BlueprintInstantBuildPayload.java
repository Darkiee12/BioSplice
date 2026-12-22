package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record BlueprintInstantBuildPayload(
        String blueprintId,
        int variantIndex,
        BlockPos origin,
        Direction facing
) implements CustomPacketPayload {
    public static final Type<BlueprintInstantBuildPayload> TYPE = new Type<>(BioSpliceRegistries.id("blueprint_instant_build"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BlueprintInstantBuildPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeUtf(val.blueprintId, 64);
                buf.writeVarInt(val.variantIndex);
                buf.writeBlockPos(val.origin);
                buf.writeVarInt(val.facing.get2DDataValue());
            },
            buf -> new BlueprintInstantBuildPayload(
                    buf.readUtf(64),
                    buf.readVarInt(),
                    buf.readBlockPos(),
                    Direction.from2DDataValue(buf.readVarInt())
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
