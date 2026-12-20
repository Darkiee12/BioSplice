package dev.biosplice.chimera;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.type.RgbColor;
import dev.biosplice.type.UnitInterval;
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
        RgbColor primaryColor,
        RgbColor secondaryColor,
        List<ChimeraSlot> activeSlots,
        UnitInterval graftProgress
) {
    public static final int MAX_SLOTS = ChimeraSlot.values().length;

    public ChimeraData {
        donorMobId = donorMobId == null ? "" : donorMobId;
        donorDisplayName = donorDisplayName == null ? "" : donorDisplayName;
        archetype = archetype == null ? ChimeraArchetype.QUADRUPED : archetype;
        primaryColor = primaryColor == null ? RgbColor.WHITE : primaryColor;
        secondaryColor = secondaryColor == null ? RgbColor.BLACK : secondaryColor;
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
        graftProgress = graftProgress == null ? UnitInterval.ZERO : graftProgress;
    }

    public static final Codec<ChimeraData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("donor_mob_id").forGetter(ChimeraData::donorMobId),
            Codec.STRING.fieldOf("donor_display_name").forGetter(ChimeraData::donorDisplayName),
            ChimeraArchetype.CODEC.fieldOf("archetype").forGetter(ChimeraData::archetype),
            RgbColor.CODEC.fieldOf("primary_color").forGetter(ChimeraData::primaryColor),
            RgbColor.CODEC.fieldOf("secondary_color").forGetter(ChimeraData::secondaryColor),
            ChimeraSlot.CODEC.listOf().fieldOf("active_slots").forGetter(ChimeraData::activeSlots),
            UnitInterval.CODEC.optionalFieldOf("graft_progress", UnitInterval.ONE).forGetter(ChimeraData::graftProgress)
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
            RgbColor primary = RgbColor.STREAM_CODEC.decode(buf);
            RgbColor secondary = RgbColor.STREAM_CODEC.decode(buf);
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
            UnitInterval progress = UnitInterval.STREAM_CODEC.decode(buf);
            return new ChimeraData(mobId, displayName, arch, primary, secondary, slots, progress);
        }

        @Override
        public void encode(ByteBuf buf, ChimeraData value) {
            ByteBufCodecs.STRING_UTF8.encode(buf, value.donorMobId());
            ByteBufCodecs.STRING_UTF8.encode(buf, value.donorDisplayName());
            ByteBufCodecs.VAR_INT.encode(buf, value.archetype().ordinal());
            RgbColor.STREAM_CODEC.encode(buf, value.primaryColor());
            RgbColor.STREAM_CODEC.encode(buf, value.secondaryColor());
            List<ChimeraSlot> slots = value.activeSlots();
            int count = Math.min(MAX_SLOTS, slots.size());
            ByteBufCodecs.VAR_INT.encode(buf, count);
            for (int i = 0; i < count; i++) {
                ByteBufCodecs.VAR_INT.encode(buf, slots.get(i).ordinal());
            }
            UnitInterval.STREAM_CODEC.encode(buf, value.graftProgress());
        }
    };

    public boolean hasSlot(ChimeraSlot slot) {
        return slot != null && activeSlots.contains(slot);
    }

    public ChimeraData withGraftProgress(UnitInterval nextProgress) {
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

    public ChimeraData withGraftProgress(float nextProgress) {
        return withGraftProgress(UnitInterval.ofClamped(nextProgress));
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
                new RgbColor(primaryColor),
                new RgbColor(secondaryColor),
                ChimeraSlot.slotsForArchetype(resolved),
                UnitInterval.ofClamped(graftProgress)
        );
    }
}
