package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record TraitSplicerActionPayload(BlockPos pos, int action, int arg) implements CustomPacketPayload {
    public static final int ACTION_ENGAGE_TRAIN = 0;
    public static final int ACTION_ENGAGE_SPINE_TOGGLE = 1;
    public static final int ACTION_ENGAGE_PURGE = 2;
    public static final int ACTION_TOGGLE_SADDLE = 3;
    public static final int ACTION_TOGGLE_LEASH = 4;

    public static final Type<TraitSplicerActionPayload> TYPE = new Type<>(BioSpliceRegistries.id("trait_splicer_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TraitSplicerActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                buf.writeVarInt(val.action);
                buf.writeVarInt(val.arg);
            },
            buf -> new TraitSplicerActionPayload(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
