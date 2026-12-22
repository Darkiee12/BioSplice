package dev.biosplice.item;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

public class BloodSyringeItem extends Item {
    public BloodSyringeItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (player.getCooldowns().isOnCooldown(stack)) {
            return InteractionResult.FAIL;
        }
        drawBloodFrom(serverPlayer, serverPlayer, stack);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (player.level().isClientSide() || !(player instanceof ServerPlayer collector) || !(target instanceof ServerPlayer subject)) {
            return InteractionResult.PASS;
        }
        if (player.getCooldowns().isOnCooldown(stack)) {
            return InteractionResult.FAIL;
        }
        drawBloodFrom(collector, subject, stack);
        return InteractionResult.SUCCESS;
    }

    private static void drawBloodFrom(ServerPlayer collector, ServerPlayer subject, ItemStack syringe) {
        ServerLevel serverLevel = (ServerLevel) collector.level();
        subject.hurtServer(serverLevel, serverLevel.damageSources().generic(), 1.0f);
        ItemStack sample = new ItemStack(BioSpliceRegistries.BLOOD_SAMPLE);
        sample.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, DnaVialComponent.playerBlood(
                subject.getUUID().toString(),
                subject.getName().getString(),
                1.0,
                serverLevel.getGameTime()
        ));
        if (!collector.getInventory().add(sample)) {
            collector.spawnAtLocation(serverLevel, sample);
        }
        collector.getCooldowns().addCooldown(syringe, 25);
        WorldAudio.play(serverLevel, subject.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.65f, 1.5f);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        tooltipAdder.accept(Component.literal("Draw a Blood Sample (-0.5 heart) from yourself or another player")
                .withStyle(ChatFormatting.GRAY));
        tooltipAdder.accept(Component.literal("Feed multiple samples into a DNA Extractor to build purity")
                .withStyle(ChatFormatting.AQUA));
    }
}
