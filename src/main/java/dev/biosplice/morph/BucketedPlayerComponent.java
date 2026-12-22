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

import java.util.UUID;

public record BucketedPlayerComponent(
        UUID playerId,
        String playerName,
        String mobPath,
        long bucketedAtGameTime,
        UUID instanceId
) {
    public static final UUID LEGACY_INSTANCE_ID = new UUID(0L, 0L);

    public BucketedPlayerComponent {
        if (playerName.isBlank()) {
            playerName = "Player";
        }
        if (mobPath.isBlank()) {
            mobPath = "fish";
        }
        bucketedAtGameTime = Math.max(0L, bucketedAtGameTime);
    }

    public static final Codec<BucketedPlayerComponent> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            UUIDUtil.CODEC.fieldOf("player_id").forGetter(BucketedPlayerComponent::playerId),
            Codec.STRING.fieldOf("player_name").forGetter(BucketedPlayerComponent::playerName),
            Codec.STRING.fieldOf("mob_path").forGetter(BucketedPlayerComponent::mobPath),
            Codec.LONG.fieldOf("bucketed_at").forGetter(BucketedPlayerComponent::bucketedAtGameTime),
            UUIDUtil.CODEC.optionalFieldOf("instance_id", LEGACY_INSTANCE_ID).forGetter(BucketedPlayerComponent::instanceId)
    ).apply(inst, BucketedPlayerComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, BucketedPlayerComponent> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, BucketedPlayerComponent::playerId,
            ByteBufCodecs.STRING_UTF8, BucketedPlayerComponent::playerName,
            ByteBufCodecs.STRING_UTF8, BucketedPlayerComponent::mobPath,
            ByteBufCodecs.VAR_LONG, BucketedPlayerComponent::bucketedAtGameTime,
            UUIDUtil.STREAM_CODEC, BucketedPlayerComponent::instanceId,
            BucketedPlayerComponent::new
    );

    public static ItemStack attachToBucket(
            ItemStack baseBucketStack,
            ServerPlayer subject,
            String mobPath,
            long gameTime,
            UUID instanceId
    ) {
        String name = subject.getName().getString();
        String label = BucketedPlayerRules.displayLabelFor(mobPath);
        baseBucketStack.set(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT, new BucketedPlayerComponent(
                subject.getUUID(),
                name,
                mobPath,
                gameTime,
                instanceId
        ));
        baseBucketStack.set(DataComponents.CUSTOM_NAME, Component.literal(name + " (" + label + " Bucket)")
                .withStyle(style -> style.withColor(ChatFormatting.AQUA).withItalic(false)));
        baseBucketStack.set(DataComponents.MAX_STACK_SIZE, 1);
        return baseBucketStack;
    }
}
