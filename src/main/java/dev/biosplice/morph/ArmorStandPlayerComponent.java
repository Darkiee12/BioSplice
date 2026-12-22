package dev.biosplice.morph;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;
public record ArmorStandPlayerComponent(
        UUID playerId,
        String playerName,
        long itemizedAtGameTime,
        UUID instanceId
) {
    public static final UUID LEGACY_INSTANCE_ID = new UUID(0L, 0L);

    public ArmorStandPlayerComponent {
        if (playerName.isBlank()) {
            playerName = "Player";
        }
        itemizedAtGameTime = Math.max(0L, itemizedAtGameTime);
    }

    public static final Codec<ArmorStandPlayerComponent> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            UUIDUtil.CODEC.fieldOf("player_id").forGetter(ArmorStandPlayerComponent::playerId),
            Codec.STRING.fieldOf("player_name").forGetter(ArmorStandPlayerComponent::playerName),
            Codec.LONG.fieldOf("itemized_at").forGetter(ArmorStandPlayerComponent::itemizedAtGameTime),
            UUIDUtil.CODEC.optionalFieldOf("instance_id", LEGACY_INSTANCE_ID).forGetter(ArmorStandPlayerComponent::instanceId)
    ).apply(inst, ArmorStandPlayerComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ArmorStandPlayerComponent> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ArmorStandPlayerComponent::playerId,
            ByteBufCodecs.STRING_UTF8, ArmorStandPlayerComponent::playerName,
            ByteBufCodecs.VAR_LONG, ArmorStandPlayerComponent::itemizedAtGameTime,
            UUIDUtil.STREAM_CODEC, ArmorStandPlayerComponent::instanceId,
            ArmorStandPlayerComponent::new
    );

    public static ItemStack createStack(ServerPlayer player, long gameTime, UUID instanceId) {
        String name = player.getName().getString();
        ItemStack stack = new ItemStack(Items.ARMOR_STAND);
        stack.set(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT, new ArmorStandPlayerComponent(
                player.getUUID(),
                name,
                gameTime,
                instanceId
        ));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name + " (Armor Stand)")
                .withStyle(style -> style.withColor(ChatFormatting.GOLD).withItalic(false)));
        stack.set(DataComponents.MAX_STACK_SIZE, 1);
        return stack;
    }
}
