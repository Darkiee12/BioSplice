package dev.biosplice.item;

import dev.biosplice.util.WorldAudio;
import com.mojang.serialization.Codec;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaEligibility;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.Locale;
import java.util.function.Consumer;

public class CreativeBioSwabItem extends Item {
    public enum SwabMode implements StringRepresentable {
        ADULT(0, "adult", "Adult", DnaLifeStage.ADULT, ChatFormatting.GREEN),
        BABY(1, "baby", "Baby", DnaLifeStage.BABY, ChatFormatting.AQUA),
        BABY_PERMANENT(2, "baby_permanent", "Permanent Baby", DnaLifeStage.BABY_LOCKED, ChatFormatting.LIGHT_PURPLE);

        public static final Codec<SwabMode> CODEC = StringRepresentable.fromEnum(SwabMode::values);
        public static final StreamCodec<ByteBuf, SwabMode> STREAM_CODEC =
                ByteBufCodecs.VAR_INT.map(SwabMode::fromWireId, SwabMode::wireId);

        private final int wireId;
        private final String serializedName;
        private final String displayName;
        private final DnaLifeStage targetStage;
        private final ChatFormatting color;

        SwabMode(int wireId, String serializedName, String displayName, DnaLifeStage targetStage, ChatFormatting color) {
            this.wireId = wireId;
            this.serializedName = serializedName;
            this.displayName = displayName;
            this.targetStage = targetStage;
            this.color = color;
        }

        public int wireId() {
            return wireId;
        }

        public String displayName() {
            return displayName;
        }

        public DnaLifeStage targetStage() {
            return targetStage;
        }

        public ChatFormatting color() {
            return color;
        }

        public SwabMode next() {
            return switch (this) {
                case ADULT -> BABY;
                case BABY -> BABY_PERMANENT;
                case BABY_PERMANENT -> ADULT;
            };
        }

        public DnaLifeStage resolveStageFor(boolean supportsBaby) {
            if (this == ADULT || !supportsBaby) {
                return DnaLifeStage.ADULT;
            }
            return targetStage;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }

        public static SwabMode fromWireId(int id) {
            return switch (id) {
                case 1 -> BABY;
                case 2 -> BABY_PERMANENT;
                default -> ADULT;
            };
        }

        public static SwabMode parseOrAdult(String raw) {
            if (raw.isBlank()) {
                return ADULT;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "baby" -> BABY;
                case "baby_permanent", "baby_locked", "permanent_baby" -> BABY_PERMANENT;
                default -> ADULT;
            };
        }
    }

    public CreativeBioSwabItem(Properties properties) {
        super(properties);
    }

    public static SwabMode getMode(ItemStack stack) {
        if (stack.isEmpty()) {
            return SwabMode.ADULT;
        }
        SwabMode mode = stack.get(BioSpliceRegistries.CREATIVE_SWAB_MODE_COMPONENT);
        return mode != null ? mode : SwabMode.ADULT;
    }

    public static void setMode(ItemStack stack, SwabMode mode) {
        if (stack instanceof ItemStack && !stack.isEmpty()) {
            stack.set(BioSpliceRegistries.CREATIVE_SWAB_MODE_COMPONENT, mode != null ? mode : SwabMode.ADULT);
        }
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        SwabMode nextMode = getMode(stack).next();
        if (!level.isClientSide()) {
            setMode(stack, nextMode);
            player.sendOverlayMessage(
                    Component.literal("Creative Bio-Swab Mode: ").withStyle(ChatFormatting.GOLD)
                            .append(Component.literal(nextMode.displayName()).withStyle(nextMode.color()))
            );
            WorldAudio.play(level, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55f, 1.35f);
        }
        return InteractionResult.SUCCESS;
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

        SwabMode mode = getMode(stack);
        double target90 = MobCompatRegistry.resolveTarget90(mobId);
        double pureUnits = Math.max(1.0, target90 * 2.0);
        String variant = MobCompatRegistry.extractVariant(entity);
        CompoundTag extraData = MobCompatRegistry.extractExtraData(entity);
        String label = MobCompatRegistry.resolveDisplayName(mobId, variant, extraData);
        boolean supportsBaby = MobCompatRegistry.resolveSupportsBaby(mobId, entity);
        DnaLifeStage resolvedStage = mode.resolveStageFor(supportsBaby);

        DnaVialComponent pureSample = new DnaVialComponent(
                mobId,
                pureUnits,
                100,
                variant,
                resolvedStage,
                0L,
                "",
                extraData
        );

        ItemStack filled = new ItemStack(BioSpliceRegistries.DNA_VIAL);
        filled.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, pureSample);
        if (!player.getInventory().add(filled)) {
            if (player.level() instanceof ServerLevel serverLevel) {
                player.spawnAtLocation(serverLevel, filled);
            }
        }

        String stageText = switch (resolvedStage) {
            case BABY -> "Baby";
            case BABY_LOCKED -> "Permanent Baby";
            default -> "Adult";
        };
        if (mode != SwabMode.ADULT && !supportsBaby) {
            player.sendOverlayMessage(Component.literal(
                    label + " is Adult Only — collected 100% Adult DNA"
            ).withStyle(ChatFormatting.GOLD));
        } else {
            player.sendOverlayMessage(Component.literal(
                    "Collected 100% " + stageText + " " + label + " DNA"
            ).withStyle(mode.color()));
        }

        WorldAudio.play(player.level(), entity.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.7f, 1.8f);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        SwabMode mode = getMode(stack);
        tooltipAdder.accept(Component.literal("Mode: ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(mode.displayName()).withStyle(mode.color())));
        tooltipAdder.accept(Component.literal("Always collects 100% purity DNA without consuming vials")
                .withStyle(ChatFormatting.GOLD));
        tooltipAdder.accept(Component.literal("Right-click air to cycle Adult / Baby / Permanent Baby")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
