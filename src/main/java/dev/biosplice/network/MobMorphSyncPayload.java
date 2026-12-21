package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.morph.MorphPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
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
        double helmetY,
        List<BlockPos> restraintArms
) implements CustomPacketPayload {
    public static final int MAX_ID_LENGTH = 128;
    public static final int MAX_VARIANT_LENGTH = 128;
    public static final int MAX_RESTRAINT_ARMS = 32;

    public MobMorphSyncPayload {
        podPos = Objects.requireNonNull(podPos, "podPos").immutable();
        phase = phase == null ? MorphPhase.IDLE : phase;
        targetMobId = truncate(targetMobId, MAX_ID_LENGTH);
        targetVariant = truncate(targetVariant, MAX_VARIANT_LENGTH);
        elapsedTicks = Math.max(0, elapsedTicks);
        totalTicks = Math.max(1, totalTicks);
        helmetY = Double.isFinite(helmetY) ? helmetY : 0.0;
        if (restraintArms == null || restraintArms.isEmpty()) {
            restraintArms = List.of();
        } else {
            List<BlockPos> copy = new ArrayList<>(Math.min(MAX_RESTRAINT_ARMS, restraintArms.size()));
            for (BlockPos p : restraintArms) {
                if (p != null && copy.size() < MAX_RESTRAINT_ARMS) {
                    copy.add(p.immutable());
                }
            }
            restraintArms = List.copyOf(copy);
        }
    }

    public MobMorphSyncPayload(
            int entityId,
            BlockPos podPos,
            MorphPhase phase,
            String targetMobId,
            String targetVariant,
            boolean targetBaby,
            int elapsedTicks,
            int totalTicks,
            double helmetY
    ) {
        this(entityId, podPos, phase, targetMobId, targetVariant, targetBaby, elapsedTicks, totalTicks, helmetY, List.of());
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
                buf.writeVarInt(val.restraintArms.size());
                for (BlockPos armPos : val.restraintArms) {
                    buf.writeBlockPos(armPos);
                }
            },
            buf -> {
                int entityId = buf.readVarInt();
                BlockPos podPos = buf.readBlockPos();
                MorphPhase phase = MorphPhase.STREAM_CODEC.decode(buf);
                String targetMobId = buf.readUtf(MAX_ID_LENGTH);
                String targetVariant = buf.readUtf(MAX_VARIANT_LENGTH);
                boolean targetBaby = buf.readBoolean();
                int elapsedTicks = buf.readVarInt();
                int totalTicks = buf.readVarInt();
                double helmetY = buf.readDouble();
                int armCount = Math.max(0, Math.min(MAX_RESTRAINT_ARMS, buf.readVarInt()));
                List<BlockPos> arms = new ArrayList<>(armCount);
                for (int i = 0; i < armCount; i++) {
                    arms.add(buf.readBlockPos());
                }
                return new MobMorphSyncPayload(
                        entityId, podPos, phase, targetMobId, targetVariant,
                        targetBaby, elapsedTicks, totalTicks, helmetY, arms
                );
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
