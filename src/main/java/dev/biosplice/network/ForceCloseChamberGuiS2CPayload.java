package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ForceCloseChamberGuiS2CPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<ForceCloseChamberGuiS2CPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("force_close_chamber_gui"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ForceCloseChamberGuiS2CPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> buf.writeBlockPos(val.pos),
                    buf -> new ForceCloseChamberGuiS2CPayload(buf.readBlockPos())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
