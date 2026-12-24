package dev.biosplice.morph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.domain.containment.IncubationSpecies;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.UUID;

public record IncubatingEggComponent(
        UUID playerId,
        String playerName,
        String speciesName,
        int progressTicks,
        int requiredTicks,
        boolean capsuleFallback
) {
    public IncubatingEggComponent {
        if (playerName.isBlank()) {
            playerName = "Player";
        }
        if (speciesName.isBlank()) {
            speciesName = IncubationSpecies.TURTLE_EGG.name();
        }
        progressTicks = Math.max(0, progressTicks);
        requiredTicks = Math.max(1, requiredTicks);
    }

    public static final Codec<IncubatingEggComponent> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            UUIDUtil.CODEC.fieldOf("player_id").forGetter(IncubatingEggComponent::playerId),
            Codec.STRING.fieldOf("player_name").forGetter(IncubatingEggComponent::playerName),
            Codec.STRING.fieldOf("species_name").forGetter(IncubatingEggComponent::speciesName),
            Codec.INT.fieldOf("progress_ticks").forGetter(IncubatingEggComponent::progressTicks),
            Codec.INT.fieldOf("required_ticks").forGetter(IncubatingEggComponent::requiredTicks),
            Codec.BOOL.fieldOf("capsule_fallback").forGetter(IncubatingEggComponent::capsuleFallback)
    ).apply(inst, IncubatingEggComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, IncubatingEggComponent> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, IncubatingEggComponent::playerId,
            ByteBufCodecs.STRING_UTF8, IncubatingEggComponent::playerName,
            ByteBufCodecs.STRING_UTF8, IncubatingEggComponent::speciesName,
            ByteBufCodecs.VAR_INT, IncubatingEggComponent::progressTicks,
            ByteBufCodecs.VAR_INT, IncubatingEggComponent::requiredTicks,
            ByteBufCodecs.BOOL, IncubatingEggComponent::capsuleFallback,
            IncubatingEggComponent::new
    );

    public IncubationSpecies species() {
        try {
            return IncubationSpecies.valueOf(speciesName);
        } catch (IllegalArgumentException ignored) {
            return IncubationSpecies.TURTLE_EGG;
        }
    }

    public int progressPercent() {
        return (int) Math.min(100L, Math.max(0L, ((long) progressTicks * 100L) / requiredTicks));
    }

    public static ItemStack attachToItem(
            ItemStack baseStack,
            UUID playerId,
            String playerName,
            IncubationSpecies species,
            int progressTicks,
            int requiredTicks,
            boolean capsuleFallback
    ) {
        ItemStack result = baseStack.copy();
        IncubatingEggComponent comp = new IncubatingEggComponent(
                playerId,
                playerName,
                species.name(),
                progressTicks,
                requiredTicks,
                capsuleFallback
        );
        result.set(BioSpliceRegistries.INCUBATING_EGG_COMPONENT, comp);
        String label = species.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        result.set(
                DataComponents.CUSTOM_NAME,
                Component.literal("Contained " + playerName + " (" + label + " " + comp.progressPercent() + "%)")
                        .withStyle(ChatFormatting.AQUA)
        );
        return result;
    }
}
