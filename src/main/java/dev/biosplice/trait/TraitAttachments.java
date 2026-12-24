package dev.biosplice.trait;

import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.TraitEcologyRules;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class TraitAttachments {
    public static final int PACK_INVENTORY_SLOTS = 15;
    public static final int MAX_PACK_INVENTORY_SLOTS = 27;

    public static final AttachmentType<PlayerTraitProfile> PLAYER_TRAIT_PROFILE = AttachmentRegistry.create(
            BioSpliceRegistries.id("player_trait_profile"),
            builder -> builder
                    .persistent(PlayerTraitProfile.CODEC)
                    .copyOnDeath()
                    .syncWith(PlayerTraitProfile.STREAM_CODEC, AttachmentSyncPredicate.all())
    );

    public static final AttachmentType<List<ItemStack>> PACK_INVENTORY = AttachmentRegistry.create(
            BioSpliceRegistries.id("pack_inventory"),
            builder -> builder
                    .persistent(ItemStack.OPTIONAL_CODEC.listOf())
                    .copyOnDeath()
    );

    public static final AttachmentType<Identifier> LAST_APPLIED_POST_EFFECT = AttachmentRegistry.create(
            BioSpliceRegistries.id("last_applied_post_effect"),
            builder -> builder.persistent(Identifier.CODEC)
    );

    private TraitAttachments() {}

    public static void init() {}

    public static PlayerTraitProfile get(LivingEntity entity) {
        return entity.getAttached(PLAYER_TRAIT_PROFILE) instanceof PlayerTraitProfile profile
                ? profile
                : PlayerTraitProfile.EMPTY;
    }

    public static void set(LivingEntity entity, PlayerTraitProfile profile) {
        PlayerTraitProfile previous = get(entity);
        if (profile.equals(PlayerTraitProfile.EMPTY)) {
            entity.removeAttached(PLAYER_TRAIT_PROFILE);
        } else {
            entity.setAttached(PLAYER_TRAIT_PROFILE, profile);
        }
        int prevSlots = packSlotsFor(previous);
        int nextSlots = packSlotsFor(profile);
        if (nextSlots < prevSlots && entity instanceof ServerPlayer serverPlayer) {
            if (nextSlots == 0) {
                ejectPackInventory(serverPlayer);
            } else {
                ejectPackInventoryOverflow(serverPlayer, nextSlots);
            }
        }
    }

    public static int packSlotsFor(PlayerTraitProfile profile) {
        if (!profile.hasTrait(BuiltInTraits.PACK_INVENTORY)) {
            return 0;
        }
        return TraitEcologyRules.packSlotsForLevel(profile.levelOrOne(BuiltInTraits.PACK_INVENTORY));
    }

    public static List<ItemStack> getPackInventory(LivingEntity entity) {
        List<ItemStack> stored = entity.getAttached(PACK_INVENTORY);
        List<ItemStack> result = new ArrayList<>(MAX_PACK_INVENTORY_SLOTS);
        for (int i = 0; i < MAX_PACK_INVENTORY_SLOTS; i++) {
            ItemStack stack = (stored != null && i < stored.size()) ? stored.get(i) : ItemStack.EMPTY;
            result.add(stack == null ? ItemStack.EMPTY : stack.copy());
        }
        return result;
    }

    public static void setPackInventory(LivingEntity entity, List<ItemStack> items) {
        List<ItemStack> normalized = new ArrayList<>(MAX_PACK_INVENTORY_SLOTS);
        boolean anyNonEmpty = false;
        for (int i = 0; i < MAX_PACK_INVENTORY_SLOTS; i++) {
            ItemStack stack = i < items.size() && items.get(i) != null ? items.get(i).copy() : ItemStack.EMPTY;
            if (!stack.isEmpty()) {
                anyNonEmpty = true;
            }
            normalized.add(stack);
        }
        if (!anyNonEmpty) {
            entity.removeAttached(PACK_INVENTORY);
        } else {
            entity.setAttached(PACK_INVENTORY, normalized);
        }
    }

    public static void ejectPackInventoryOverflow(ServerPlayer player, int keepSlots) {
        List<ItemStack> items = getPackInventory(player);
        boolean ejected = false;
        for (int i = Math.max(0, keepSlots); i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (!stack.isEmpty()) {
                if (!player.getInventory().add(stack)) {
                    if (player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                        player.spawnAtLocation(sl, stack);
                    }
                }
                items.set(i, ItemStack.EMPTY);
                ejected = true;
            }
        }
        setPackInventory(player, items);
        if (ejected) {
            player.inventoryMenu.broadcastChanges();
        }
    }

    public static void ejectPackInventory(ServerPlayer player) {
        List<ItemStack> items = getPackInventory(player);
        boolean ejected = false;
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) {
                if (!player.getInventory().add(stack)) {
                    if (player.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                        player.spawnAtLocation(sl, stack);
                    }
                }
                ejected = true;
            }
        }
        player.removeAttached(PACK_INVENTORY);
        if (ejected) {
            player.inventoryMenu.broadcastChanges();
        }
    }

    public static Optional<Identifier> getLastAppliedPostEffect(LivingEntity entity) {
        return Optional.ofNullable(entity.getAttached(LAST_APPLIED_POST_EFFECT));
    }

    public static void setLastAppliedPostEffect(LivingEntity entity, Optional<Identifier> effectId) {
        if (effectId.isEmpty()) {
            entity.removeAttached(LAST_APPLIED_POST_EFFECT);
        } else {
            entity.setAttached(LAST_APPLIED_POST_EFFECT, effectId.get());
        }
    }
}
