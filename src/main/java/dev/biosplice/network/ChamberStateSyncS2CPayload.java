package dev.biosplice.network;

import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.domain.trait.TraitLevel;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public record ChamberStateSyncS2CPayload(
        BlockPos pos,
        TraitChamberState.Phase phase,
        int elapsedTicks,
        int totalTicks,
        Optional<UUID> subjectUuid,
        String subjectName,
        boolean chamberValid,
        boolean slotLocked,
        Optional<Identifier> activeTraitId,
        Optional<String> activeMobId,
        boolean activeMobBaby,
        int fluidColorRgb,
        List<Identifier> subjectTraits,
        Map<Identifier, TraitLevel> subjectTraitLevels,
        boolean subjectSpineHorizontal,
        boolean allowSaddle,
        boolean allowLeash,
        int analyzedRemainingTicks
) implements CustomPacketPayload {
    public ChamberStateSyncS2CPayload(
            BlockPos pos,
            TraitChamberState.Phase phase,
            int elapsedTicks,
            int totalTicks,
            Optional<UUID> subjectUuid,
            String subjectName,
            boolean chamberValid,
            boolean slotLocked,
            Optional<Identifier> activeTraitId,
            Optional<String> activeMobId,
            boolean activeMobBaby,
            int fluidColorRgb,
            List<Identifier> subjectTraits,
            boolean subjectSpineHorizontal,
            boolean allowSaddle,
            boolean allowLeash,
            int analyzedRemainingTicks
    ) {
        this(
                pos, phase, elapsedTicks, totalTicks, subjectUuid, subjectName,
                chamberValid, slotLocked, activeTraitId, activeMobId, activeMobBaby,
                fluidColorRgb, subjectTraits, defaultLevels(subjectTraits),
                subjectSpineHorizontal, allowSaddle, allowLeash, analyzedRemainingTicks
        );
    }

    private static Map<Identifier, TraitLevel> defaultLevels(List<Identifier> traits) {
        Map<Identifier, TraitLevel> out = new LinkedHashMap<>(traits.size());
        for (Identifier tid : traits) {
            out.put(tid, TraitLevel.ONE);
        }
        return Map.copyOf(out);
    }

    public TraitLevel levelOrOne(Identifier traitId) {
        return subjectTraitLevels.getOrDefault(traitId, TraitLevel.ONE);
    }

    public static final Type<ChamberStateSyncS2CPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("chamber_state_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChamberStateSyncS2CPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeBlockPos(val.pos);
                        TraitChamberState.Phase.STREAM_CODEC.encode(buf, val.phase);
                        buf.writeVarInt(val.elapsedTicks);
                        buf.writeVarInt(val.totalTicks);
                        buf.writeBoolean(val.subjectUuid.isPresent());
                        val.subjectUuid.ifPresent(buf::writeUUID);
                        ByteBufCodecs.STRING_UTF8.encode(buf, val.subjectName);
                        buf.writeBoolean(val.chamberValid);
                        buf.writeBoolean(val.slotLocked);
                        buf.writeBoolean(val.activeTraitId.isPresent());
                        val.activeTraitId.ifPresent(id -> Identifier.STREAM_CODEC.encode(buf, id));
                        buf.writeBoolean(val.activeMobId.isPresent());
                        val.activeMobId.ifPresent(s -> ByteBufCodecs.STRING_UTF8.encode(buf, s));
                        buf.writeBoolean(val.activeMobBaby);
                        buf.writeInt(val.fluidColorRgb);
                        Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, val.subjectTraits);
                        ByteBufCodecs.map(LinkedHashMap::new, Identifier.STREAM_CODEC, TraitLevel.STREAM_CODEC)
                                .encode(buf, new LinkedHashMap<>(val.subjectTraitLevels));
                        buf.writeBoolean(val.subjectSpineHorizontal);
                        buf.writeBoolean(val.allowSaddle);
                        buf.writeBoolean(val.allowLeash);
                        buf.writeVarInt(val.analyzedRemainingTicks);
                    },
                    buf -> new ChamberStateSyncS2CPayload(
                            buf.readBlockPos(),
                            TraitChamberState.Phase.STREAM_CODEC.decode(buf),
                            buf.readVarInt(),
                            buf.readVarInt(),
                            buf.readBoolean() ? Optional.of(buf.readUUID()) : Optional.empty(),
                            ByteBufCodecs.STRING_UTF8.decode(buf),
                            buf.readBoolean(),
                            buf.readBoolean(),
                            buf.readBoolean() ? Optional.of(Identifier.STREAM_CODEC.decode(buf)) : Optional.empty(),
                            buf.readBoolean() ? Optional.of(ByteBufCodecs.STRING_UTF8.decode(buf)) : Optional.empty(),
                            buf.readBoolean(),
                            buf.readInt(),
                            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf),
                            ByteBufCodecs.map(LinkedHashMap::new, Identifier.STREAM_CODEC, TraitLevel.STREAM_CODEC).decode(buf),
                            buf.readBoolean(),
                            buf.readBoolean(),
                            buf.readBoolean(),
                            buf.readVarInt()
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
