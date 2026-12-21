package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.type.Purity;
import dev.biosplice.type.SubjectName;
import dev.biosplice.type.UnitInterval;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public record MorphSyncPayload(
        int entityId,
        MorphPhase phase,
        String sourceMobId,
        String sourceName,
        String mobId,
        String targetName,
        String targetSkinUuid,
        String targetVariant,
        boolean targetBaby,
        Purity purity,
        int elapsedTicks,
        int totalTicks,
        UnitInterval stability,
        boolean imperfect,
        double chamberX,
        double chamberY,
        double chamberZ,
        double helmetY,
        TransformStage stage,
        StageProgresses progresses,
        SubjectName subjectName,
        List<BlockPos> restraintArms
) implements CustomPacketPayload {
    public static final int MAX_RESTRAINT_ARMS = 32;

    public MorphSyncPayload {
        phase = phase == null ? MorphPhase.IDLE : phase;
        sourceMobId = sourceMobId == null ? "" : sourceMobId;
        sourceName = sourceName == null ? "" : sourceName;
        mobId = mobId == null ? "" : mobId;
        targetName = targetName == null ? "" : targetName;
        targetSkinUuid = targetSkinUuid == null ? "" : targetSkinUuid;
        targetVariant = targetVariant == null ? "" : targetVariant;
        purity = purity == null ? Purity.ZERO : purity;
        elapsedTicks = Math.max(0, elapsedTicks);
        totalTicks = Math.max(1, totalTicks);
        stability = stability == null ? UnitInterval.ZERO : stability;
        chamberX = Double.isFinite(chamberX) ? chamberX : 0.0;
        chamberY = Double.isFinite(chamberY) ? chamberY : 0.0;
        chamberZ = Double.isFinite(chamberZ) ? chamberZ : 0.0;
        helmetY = Double.isFinite(helmetY) ? helmetY : 0.0;
        stage = stage == null ? TransformStage.IDLE : stage;
        progresses = progresses == null ? StageProgresses.ZERO : progresses;
        subjectName = subjectName == null ? SubjectName.DEFAULT : subjectName;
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

    public MorphSyncPayload(
            int entityId,
            MorphPhase phase,
            String sourceMobId,
            String sourceName,
            String mobId,
            String targetName,
            String targetSkinUuid,
            String targetVariant,
            boolean targetBaby,
            Purity purity,
            int elapsedTicks,
            int totalTicks,
            UnitInterval stability,
            boolean imperfect,
            double chamberX,
            double chamberY,
            double chamberZ,
            double helmetY,
            TransformStage stage,
            StageProgresses progresses
    ) {
        this(
                entityId, phase, sourceMobId, sourceName, mobId, targetName, targetSkinUuid, targetVariant,
                targetBaby, purity, elapsedTicks, totalTicks, stability, imperfect,
                chamberX, chamberY, chamberZ, helmetY, stage, progresses, SubjectName.DEFAULT, List.of()
        );
    }

    public MorphSyncPayload(
            int entityId,
            MorphPhase phase,
            String sourceMobId,
            String sourceName,
            String mobId,
            String targetName,
            String targetSkinUuid,
            String targetVariant,
            boolean targetBaby,
            Purity purity,
            int elapsedTicks,
            int totalTicks,
            UnitInterval stability,
            boolean imperfect,
            double chamberX,
            double chamberY,
            double chamberZ,
            double helmetY,
            TransformStage stage,
            StageProgresses progresses,
            SubjectName subjectName
    ) {
        this(
                entityId, phase, sourceMobId, sourceName, mobId, targetName, targetSkinUuid, targetVariant,
                targetBaby, purity, elapsedTicks, totalTicks, stability, imperfect,
                chamberX, chamberY, chamberZ, helmetY, stage, progresses, subjectName, List.of()
        );
    }

    public static final Type<MorphSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MorphSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeVarInt(val.entityId);
                MorphPhase.STREAM_CODEC.encode(buf, val.phase);
                buf.writeUtf(val.sourceMobId, 128);
                buf.writeUtf(val.sourceName, 128);
                buf.writeUtf(val.mobId, 128);
                buf.writeUtf(val.targetName, 128);
                buf.writeUtf(val.targetSkinUuid, 1024);
                buf.writeUtf(val.targetVariant, 256);
                buf.writeBoolean(val.targetBaby);
                Purity.STREAM_CODEC.encode(buf, val.purity);
                buf.writeVarInt(val.elapsedTicks);
                buf.writeVarInt(val.totalTicks);
                UnitInterval.STREAM_CODEC.encode(buf, val.stability);
                buf.writeBoolean(val.imperfect);
                buf.writeDouble(val.chamberX);
                buf.writeDouble(val.chamberY);
                buf.writeDouble(val.chamberZ);
                buf.writeDouble(val.helmetY);
                TransformStage.STREAM_CODEC.encode(buf, val.stage);
                StageProgresses.STREAM_CODEC.encode(buf, val.progresses);
                SubjectName.STREAM_CODEC.encode(buf, val.subjectName);
                buf.writeVarInt(val.restraintArms.size());
                for (BlockPos armPos : val.restraintArms) {
                    buf.writeBlockPos(armPos);
                }
            },
            buf -> {
                int entityId = buf.readVarInt();
                MorphPhase phase = MorphPhase.STREAM_CODEC.decode(buf);
                String sourceMobId = buf.readUtf(128);
                String sourceName = buf.readUtf(128);
                String mobId = buf.readUtf(128);
                String targetName = buf.readUtf(128);
                String targetSkinUuid = buf.readUtf(1024);
                String targetVariant = buf.readUtf(256);
                boolean targetBaby = buf.readBoolean();
                Purity purity = Purity.STREAM_CODEC.decode(buf);
                int elapsedTicks = buf.readVarInt();
                int totalTicks = buf.readVarInt();
                UnitInterval stability = UnitInterval.STREAM_CODEC.decode(buf);
                boolean imperfect = buf.readBoolean();
                double chamberX = buf.readDouble();
                double chamberY = buf.readDouble();
                double chamberZ = buf.readDouble();
                double helmetY = buf.readDouble();
                TransformStage stage = TransformStage.STREAM_CODEC.decode(buf);
                StageProgresses progresses = StageProgresses.STREAM_CODEC.decode(buf);
                SubjectName subjectName = SubjectName.STREAM_CODEC.decode(buf);
                int armCount = Math.max(0, Math.min(MAX_RESTRAINT_ARMS, buf.readVarInt()));
                List<BlockPos> arms = new ArrayList<>(armCount);
                for (int i = 0; i < armCount; i++) {
                    arms.add(buf.readBlockPos());
                }
                return new MorphSyncPayload(
                        entityId, phase, sourceMobId, sourceName, mobId, targetName, targetSkinUuid, targetVariant,
                        targetBaby, purity, elapsedTicks, totalTicks, stability, imperfect,
                        chamberX, chamberY, chamberZ, helmetY, stage, progresses, subjectName, arms
                );
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
