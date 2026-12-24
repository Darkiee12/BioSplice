package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record CreativeTraitActionPayload(
        BlockPos pos,
        Action action,
        Identifier targetId
) implements CustomPacketPayload {
    public enum Action {
        TOGGLE_TRAIT,
        CLEAR_ALL,
        APPLY_MOB_PRESET,
        DECREMENT_TRAIT;

        public static Action fromOrdinal(int ordinal) {
            Action[] values = values();
            return (ordinal >= 0 && ordinal < values.length) ? values[ordinal] : TOGGLE_TRAIT;
        }
    }

    public static final Identifier EMPTY_TARGET = BioSpliceRegistries.id("none");
    public static final Type<CreativeTraitActionPayload> TYPE = new Type<>(BioSpliceRegistries.id("creative_trait_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CreativeTraitActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                buf.writeVarInt(val.action.ordinal());
                Identifier.STREAM_CODEC.encode(buf, val.targetId);
            },
            buf -> new CreativeTraitActionPayload(
                    buf.readBlockPos(),
                    Action.fromOrdinal(buf.readVarInt()),
                    Identifier.STREAM_CODEC.decode(buf)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
