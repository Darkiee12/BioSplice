package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.block.LabCameraMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record LabMonitorOpenPayload(
        BlockPos monitorPos,
        List<LabCameraMath.CameraEntry> cameras
) implements CustomPacketPayload {
    public static final Type<LabMonitorOpenPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "lab_monitor_open"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LabMonitorOpenPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.monitorPos);
                int count = Math.min(LabCameraMath.MAX_MONITOR_CAMERAS, val.cameras.size());
                buf.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    LabCameraMath.CameraEntry cam = val.cameras.get(i);
                    buf.writeBlockPos(cam.pos());
                    buf.writeByte(cam.facing().get3DDataValue());
                    buf.writeVarInt(cam.index());
                }
            },
            buf -> {
                BlockPos pos = buf.readBlockPos();
                int count = buf.readVarInt();
                if (count < 0 || count > LabCameraMath.MAX_MONITOR_CAMERAS) {
                    throw new IllegalArgumentException("Invalid camera count: " + count);
                }
                List<LabCameraMath.CameraEntry> cams = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    BlockPos camPos = buf.readBlockPos();
                    int rawDir = buf.readByte() & 0xFF;
                    if (rawDir >= 6) {
                        throw new IllegalArgumentException("Invalid camera direction: " + rawDir);
                    }
                    Direction dir = Direction.from3DDataValue(rawDir);
                    buf.readVarInt();
                    cams.add(new LabCameraMath.CameraEntry(camPos, dir, i + 1));
                }
                return new LabMonitorOpenPayload(pos, List.copyOf(cams));
            }
    );

    public LabMonitorOpenPayload {
        Objects.requireNonNull(monitorPos, "monitorPos");
        Objects.requireNonNull(cameras, "cameras");
        if (cameras.size() > LabCameraMath.MAX_MONITOR_CAMERAS) {
            throw new IllegalArgumentException("LabMonitorOpenPayload exceeds MAX_MONITOR_CAMERAS: " + cameras.size());
        }
        cameras = List.copyOf(cameras);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
