package dev.biosplice.item;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaEligibility;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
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

import java.util.function.Consumer;

public class BioSwabItem extends Item {
    public BioSwabItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity entity, InteractionHand hand) {
        if (entity instanceof Player) {
            return InteractionResult.PASS;
        }
        if (DnaEligibility.evaluate(entity) instanceof DnaEligibility.Verdict.Rejected(DnaEligibility.RejectionReason reason)) {
            if (!player.level().isClientSide()) {
                player.sendOverlayMessage(Component.literal(reason.feedbackMessage()).withStyle(ChatFormatting.RED));
                WorldAudio.play(player.level(), entity.blockPosition(), SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 0.6f, 0.55f);
            }
            return InteractionResult.FAIL;
        }
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (!(mobId instanceof Identifier) || mobId.getPath().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (player.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player.getCooldowns().isOnCooldown(stack)) {
            return InteractionResult.FAIL;
        }

        double target90 = MobCompatRegistry.resolveTarget90(mobId);
        double units = PurityMath.bioSwabUnits(target90);
        String variant = MobCompatRegistry.extractVariant(entity);
        CompoundTag extraData = MobCompatRegistry.extractExtraData(entity);
        String label = MobCompatRegistry.resolveDisplayName(mobId, variant, extraData);

        ItemStack existingVial = findMatchingVial(player, mobId, variant, extraData);
        if (!existingVial.isEmpty()) {
            DnaVialComponent current = existingVial.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
            if (current instanceof DnaVialComponent) {
                DnaVialComponent updated = current.addEntitySamples(entity, units, variant, extraData);
                existingVial.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, updated);
            }
            player.sendOverlayMessage(Component.literal(
                    "Specimen Swab collected " + label + " DNA"
            ).withStyle(ChatFormatting.AQUA));
        } else {
            ItemStack emptyVial = findEmptyVial(player);
            if (emptyVial.isEmpty()) {
                player.sendOverlayMessage(Component.literal(
                        "Carry an Empty Bio-Vial to store swabbed DNA!"
                ).withStyle(ChatFormatting.RED));
                return InteractionResult.FAIL;
            }
            emptyVial.shrink(1);
            ItemStack filled = new ItemStack(BioSpliceRegistries.DNA_VIAL);
            DnaVialComponent created = DnaVialComponent.fromEntity(entity, units, variant, extraData);
            filled.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, created);
            if (!player.getInventory().add(filled)) {
                if (player.level() instanceof ServerLevel serverLevel) { player.spawnAtLocation(serverLevel, filled); }
            }
            player.sendOverlayMessage(Component.literal(
                    "Sequenced fresh " + label + " sample"
            ).withStyle(ChatFormatting.AQUA));
        }

        player.getCooldowns().addCooldown(stack, 40);
        WorldAudio.play(player.level(), entity.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.7f, 1.6f);
        return InteractionResult.SUCCESS;
    }

    private static ItemStack findMatchingVial(Player player, Identifier mobId, String variant, CompoundTag extraData) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack candidate = player.getInventory().getItem(i);
            if (candidate.is(BioSpliceRegistries.DNA_VIAL)) {
                DnaVialComponent data = candidate.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                if (data instanceof DnaVialComponent && data.mobId().equals(mobId) && data.purity() < 100
                        && (variant.isEmpty() || data.variant().isEmpty() || data.variant().equals(variant))
                        && (extraData.isEmpty() || data.extraData().isEmpty() || data.extraData().equals(extraData))) {
                    return candidate;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack findEmptyVial(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack candidate = player.getInventory().getItem(i);
            if (candidate.is(BioSpliceRegistries.EMPTY_VIAL)) {
                return candidate;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        tooltipAdder.accept(Component.literal("Right-click a living creature to collect a fresh DNA sample")
                .withStyle(ChatFormatting.GRAY));
    }
}
