package dev.biosplice.chimera;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

public record ChimeraData(
        String donorMobId,
        String donorDisplayName,
        ChimeraArchetype archetype,
        int primaryColor,
        int secondaryColor,
        List<ChimeraSlot> activeSlots,
        float graftProgress
) {
    public static final int MAX_SLOTS = ChimeraSlot.values().length;

    public ChimeraData {
        donorMobId = donorMobId == null ? "" : donorMobId;
        donorDisplayName = donorDisplayName == null ? "" : donorDisplayName;
        archetype = archetype == null ? ChimeraArchetype.QUADRUPED : archetype;
        primaryColor = primaryColor & 0xFFFFFF;
        secondaryColor = secondaryColor & 0xFFFFFF;
        EnumSet<ChimeraSlot> dedup = EnumSet.noneOf(ChimeraSlot.class);
        if (activeSlots != null) {
            for (ChimeraSlot s : activeSlots) {
                if (s != null) {
                    dedup.add(s);
                }
            }
        }
        if (dedup.isEmpty()) {
            dedup.addAll(ChimeraSlot.slotsForArchetype(archetype));
        }
        activeSlots = List.copyOf(dedup);
        graftProgress = Float.isNaN(graftProgress)
                ? 0.0f
                : Math.max(0.0f, Math.min(1.0f, graftProgress));
    }

    public static final Codec<ChimeraData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("donor_mob_id").forGetter(ChimeraData::donorMobId),
            Codec.STRING.fieldOf("donor_display_name").forGetter(ChimeraData::donorDisplayName),
            ChimeraArchetype.CODEC.fieldOf("archetype").forGetter(ChimeraData::archetype),
            Codec.INT.fieldOf("primary_color").forGetter(ChimeraData::primaryColor),
            Codec.INT.fieldOf("secondary_color").forGetter(ChimeraData::secondaryColor),
            ChimeraSlot.CODEC.listOf().fieldOf("active_slots").forGetter(ChimeraData::activeSlots),
            Codec.FLOAT.optionalFieldOf("graft_progress", 1.0f).forGetter(ChimeraData::graftProgress)
    ).apply(instance, ChimeraData::new));

    public static final StreamCodec<ByteBuf, ChimeraData> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ChimeraData decode(ByteBuf buf) {
            String mobId = ByteBufCodecs.STRING_UTF8.decode(buf);
            String displayName = ByteBufCodecs.STRING_UTF8.decode(buf);
            int archOrd = ByteBufCodecs.VAR_INT.decode(buf);
            ChimeraArchetype[] archValues = ChimeraArchetype.values();
            ChimeraArchetype arch = (archOrd >= 0 && archOrd < archValues.length)
                    ? archValues[archOrd]
                    : ChimeraArchetype.QUADRUPED;
            int primary = buf.readInt() & 0xFFFFFF;
            int secondary = buf.readInt() & 0xFFFFFF;
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            if (count < 0 || count > MAX_SLOTS) {
                throw new IllegalArgumentException("Invalid ChimeraSlot count: " + count);
            }
            ChimeraSlot[] slotValues = ChimeraSlot.values();
            List<ChimeraSlot> slots = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int slotOrd = ByteBufCodecs.VAR_INT.decode(buf);
                if (slotOrd >= 0 && slotOrd < slotValues.length) {
                    slots.add(slotValues[slotOrd]);
                }
            }
            float progress = buf.readFloat();
            return new ChimeraData(mobId, displayName, arch, primary, secondary, slots, progress);
        }

        @Override
        public void encode(ByteBuf buf, ChimeraData value) {
            ByteBufCodecs.STRING_UTF8.encode(buf, value.donorMobId());
            ByteBufCodecs.STRING_UTF8.encode(buf, value.donorDisplayName());
            ByteBufCodecs.VAR_INT.encode(buf, value.archetype().ordinal());
            buf.writeInt(value.primaryColor() & 0xFFFFFF);
            buf.writeInt(value.secondaryColor() & 0xFFFFFF);
            List<ChimeraSlot> slots = value.activeSlots();
            int count = Math.min(MAX_SLOTS, slots.size());
            ByteBufCodecs.VAR_INT.encode(buf, count);
            for (int i = 0; i < count; i++) {
                ByteBufCodecs.VAR_INT.encode(buf, slots.get(i).ordinal());
            }
            buf.writeFloat(value.graftProgress());
        }
    };

    public boolean hasSlot(ChimeraSlot slot) {
        return slot != null && activeSlots.contains(slot);
    }

    public ChimeraData withGraftProgress(float nextProgress) {
        return new ChimeraData(
                donorMobId,
                donorDisplayName,
                archetype,
                primaryColor,
                secondaryColor,
                activeSlots,
                nextProgress
        );
    }

    public static ChimeraData createFromDonor(
            String donorMobId,
            String donorDisplayName,
            ChimeraArchetype archetype,
            int primaryColor,
            int secondaryColor,
            float graftProgress
    ) {
        ChimeraArchetype resolved = archetype == null ? ChimeraArchetype.QUADRUPED : archetype;
        return new ChimeraData(
                donorMobId,
                donorDisplayName,
                resolved,
                primaryColor,
                secondaryColor,
                ChimeraSlot.slotsForArchetype(resolved),
                graftProgress
        );
    }
}
