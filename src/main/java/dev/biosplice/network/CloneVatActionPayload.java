package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record CloneVatActionPayload(
        BlockPos pos,
        Action action
) implements CustomPacketPayload {
    public enum Action {
        ROTATE_CW(0),
        ROTATE_CCW(1),
        TOGGLE_AUTO_SPIN(2),
        TOGGLE_BABY_MODE(3),
        LYSE(4);

        private final int id;

        Action(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        public static Action fromId(int id) {
            return switch (id) {
                case 0 -> ROTATE_CW;
                case 1 -> ROTATE_CCW;
                case 2 -> TOGGLE_AUTO_SPIN;
                case 3 -> TOGGLE_BABY_MODE;
                case 4 -> LYSE;
                default -> throw new IllegalArgumentException("Unknown CloneVatActionPayload.Action id: " + id);
            };
        }
    }

    public static final Type<CloneVatActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "clone_vat_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CloneVatActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                buf.writeVarInt(val.action.id());
            },
            buf -> new CloneVatActionPayload(
                    buf.readBlockPos(),
                    Action.fromId(buf.readVarInt())
            )
    );

    public CloneVatActionPayload {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(action, "action");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
