package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.chicken.ChickenSoundVariants;
import net.minecraft.world.entity.animal.cow.CowSoundVariants;
import net.minecraft.world.entity.animal.feline.CatSoundVariants;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class MorphVisualEffects {
    private MorphVisualEffects() {}

    static void emitConduitFluidParticles(
            ServerLevel level,
            TransformationPodBlockEntity.ChamberLayout chamber,
            Vec3 c,
            double lift,
            int ticks,
            boolean intense
    ) {
        double phase = (ticks % 20) / 20.0;
        double baseY = c.y + lift;

        BlockPos helmetPos = chamber.helmetRigPos();
        double headTopX = helmetPos != null ? helmetPos.getX() + 0.5 : c.x;
        double headTopY = helmetPos != null ? helmetPos.getY() + 0.2 : baseY + 2.55;
        double headTopZ = helmetPos != null ? helmetPos.getZ() + 0.5 : c.z;
        double curHeadX = headTopX + (c.x - headTopX) * phase;
        double curHeadY = headTopY + ((baseY + 1.80) - headTopY) * phase;
        double curHeadZ = headTopZ + (c.z - headTopZ) * phase;
        BioSpliceParticles.send(level, ParticleTypes.END_ROD, curHeadX, curHeadY, curHeadZ, 1, 0.02, 0.02, 0.02, 0.0);
        if (intense) {
            BioSpliceParticles.send(level, ParticleTypes.DRIPPING_WATER, curHeadX, curHeadY - 0.1, curHeadZ, 1, 0.04, 0.04, 0.04, 0.0);
        }

        var arms = chamber.restraintArms();
        for (int i = 0; i < Math.min(4, arms.size()); i++) {
            BlockPos ap = arms.get(i);
            double ox = ap.getX() + 0.5;
            double oy = ap.getY() + 0.5;
            double oz = ap.getZ() + 0.5;
            double ty = oy > baseY + 1.0 ? baseY + 1.38 : baseY + 0.32;
            double px = ox + (c.x - ox) * phase;
            double py = oy + (ty - oy) * phase;
            double pz = oz + (c.z - oz) * phase;
            BioSpliceParticles.send(level, intense ? ParticleTypes.BUBBLE_POP : ParticleTypes.GLOW, px, py, pz, 1, 0.02, 0.02, 0.02, 0.0);
        }
    }

    static int speciesParticleColor(DnaVialComponent targetDna) {
        if (targetDna.isHuman()) {
            return 0xEF4444;
        }
        String mob = targetDna.mobId().getPath();
        String var = targetDna.variant();
        if ("frog".equals(mob)) {
            if ("cold".equals(var)) return 0x4D8B31;
            if ("warm".equals(var)) return 0xE7DFD3;
            return 0xD97706;
        }
        if ("parrot".equals(mob)) {
            return switch (var) {
                case "blue" -> 0x2563EB;
                case "green" -> 0x22C55E;
                case "yellow_blue" -> 0xFACC15;
                case "gray" -> 0x94A3B8;
                default -> 0xEF4444;
            };
        }
        if ("copper_golem".equals(mob)) {
            return switch (MobDnaProfile.parseCopperWeatherState(var)) {
                case EXPOSED -> 0xA87963;
                case WEATHERED -> 0x67A88C;
                case OXIDIZED -> 0x4EA38B;
                default -> 0xD97757;
            };
        }
        return MobCompatRegistry.resolveAccentColor(targetDna.mobId(), targetDna.variant(), targetDna.extraData()) & 0xFFFFFF;
    }

    static void emitChamberMist(ServerLevel level, DnaVialComponent targetDna, Vec3 c, double lift) {
        int rgb = speciesParticleColor(targetDna);
        DustParticleOptions dust = new DustParticleOptions(rgb, 1.15f);
        BioSpliceParticles.send(level, dust, c.x, c.y + lift + 0.65, c.z, 3, 0.62, 0.72, 0.62, 0.01);
    }

    static void emitSpeciesSwirlParticles(ServerLevel level, DnaVialComponent targetDna, Vec3 c, double lift, int t, int injEnd) {
        double angle = t * 0.32;
        double rx = Math.cos(angle) * 0.58;
        double rz = Math.sin(angle) * 0.58;
        double ry = ((t - injEnd) % 44) / 22.0;
        int rgb = speciesParticleColor(targetDna);
        DustParticleOptions dust = new DustParticleOptions(rgb, 1.35f);
        BioSpliceParticles.send(level, dust, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.06, 0.06, 0.06, 0.01);
        BioSpliceParticles.send(level, dust, c.x - rx, c.y + lift + (2.0 - ry), c.z - rz, 2, 0.06, 0.06, 0.06, 0.01);

        String mob = targetDna.mobId().getPath();
        switch (mob) {
            case "enderman", "endermite" -> BioSpliceParticles.send(level, ParticleTypes.PORTAL, c.x + rx, c.y + lift + ry, c.z + rz, 3, 0.12, 0.18, 0.12, 0.04);
            case "slime" -> BioSpliceParticles.send(level, ParticleTypes.ITEM_SLIME, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "magma_cube" -> BioSpliceParticles.send(level, ParticleTypes.FLAME, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "sulfur_cube" -> BioSpliceParticles.send(level, ParticleTypes.SULFUR_BUBBLES, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "breeze" -> BioSpliceParticles.send(level, ParticleTypes.SMALL_GUST, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "dolphin", "frog", "squid", "salmon", "pufferfish", "guardian", "elder_guardian", "axolotl" -> BioSpliceParticles.send(level, ParticleTypes.SPLASH, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.1, 0.1, 0.1, 0.02);
            case "blaze" -> BioSpliceParticles.send(level, ParticleTypes.FLAME, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "snow_golem", "polar_bear" -> BioSpliceParticles.send(level, ParticleTypes.SNOWFLAKE, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.01);
            case "copper_golem" -> BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "chicken", "parrot", "allay", "vex" -> BioSpliceParticles.send(level, ParticleTypes.END_ROD, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.06, 0.06, 0.06, 0.01);
            default -> BioSpliceParticles.send(level, ParticleTypes.WHITE_ASH, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.01);
        }
    }

    static SoundEvent speciesAmbientSound(String mob) {
        return switch (mob) {
            case "horse" -> SoundEvents.HORSE_AMBIENT;
            case "donkey" -> SoundEvents.DONKEY_AMBIENT;
            case "camel" -> SoundEvents.CAMEL_AMBIENT;
            case "cow" -> SoundEvents.COW_SOUNDS.get(CowSoundVariants.SoundSet.CLASSIC).ambientSound().value();
            case "wolf" -> SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().value();
            case "cat" -> SoundEvents.CAT_SOUNDS.get(CatSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().value();
            case "frog" -> SoundEvents.FROG_AMBIENT;
            case "fox" -> SoundEvents.FOX_AMBIENT;
            case "chicken" -> SoundEvents.CHICKEN_SOUNDS.get(ChickenSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().value();
            case "parrot" -> SoundEvents.PARROT_AMBIENT;
            case "dolphin" -> SoundEvents.DOLPHIN_AMBIENT;
            case "enderman" -> SoundEvents.ENDERMAN_AMBIENT;
            case "spider" -> SoundEvents.SPIDER_AMBIENT;
            case "bat" -> SoundEvents.BAT_AMBIENT;
            case "allay" -> SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM;
            case "slime" -> SoundEvents.SLIME_SQUISH;
            case "magma_cube" -> SoundEvents.MAGMA_CUBE_SQUISH;
            case "sulfur_cube" -> SoundEvents.SULFUR_CUBE_SQUISH;
            case "shulker" -> SoundEvents.SHULKER_AMBIENT;
            case "breeze" -> SoundEvents.BREEZE_IDLE_GROUND;
            case "bee" -> SoundEvents.BEE_LOOP;
            case "creaking" -> SoundEvents.CREAKING_AMBIENT;
            case "squid" -> SoundEvents.SQUID_AMBIENT;
            case "salmon" -> SoundEvents.SALMON_AMBIENT;
            case "pufferfish" -> SoundEvents.PUFFER_FISH_BLOW_UP;
            case "polar_bear" -> SoundEvents.POLAR_BEAR_AMBIENT;
            case "panda" -> SoundEvents.PANDA_AMBIENT;
            case "rabbit" -> SoundEvents.RABBIT_AMBIENT;
            case "llama" -> SoundEvents.LLAMA_AMBIENT;
            case "copper_golem" -> SoundEvents.COPPER_GOLEM_SPIN;
            case "snow_golem" -> SoundEvents.SNOW_GOLEM_AMBIENT;
            case "blaze" -> SoundEvents.BLAZE_AMBIENT;
            case "guardian" -> SoundEvents.GUARDIAN_AMBIENT;
            case "elder_guardian" -> SoundEvents.ELDER_GUARDIAN_AMBIENT;
            case "vex" -> SoundEvents.VEX_AMBIENT;
            case "endermite" -> SoundEvents.ENDERMITE_AMBIENT;
            case "silverfish" -> SoundEvents.SILVERFISH_AMBIENT;
            case "armadillo" -> SoundEvents.ARMADILLO_AMBIENT;
            case "axolotl" -> SoundEvents.AXOLOTL_IDLE_AIR;
            default -> null;
        };
    }

    static void tickAmbientShedding(ServerLevel level) {
        if (level.getGameTime() % 600 != 0) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            AABB box = player.getBoundingBox().inflate(32.0);
            for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class, box)) {
                if (mob instanceof Player) continue;
                Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
                Item drop = switch (key.getPath()) {
                    case "parrot" -> BioSpliceRegistries.PARROT_FEATHER;
                    case "dolphin" -> BioSpliceRegistries.DOLPHIN_SCALE;
                    case "horse" -> Items.LEATHER;
                    case "donkey" -> BioSpliceRegistries.DONKEY_HAIR;
                    case "camel" -> BioSpliceRegistries.CAMEL_TUFT;
                    case "cat" -> BioSpliceRegistries.CAT_WHISKER;
                    case "wolf" -> BioSpliceRegistries.WOLF_FUR;
                    case "bat" -> BioSpliceRegistries.BAT_WING;
                    case "allay" -> BioSpliceRegistries.ALLAY_DUST;
                    case "frog" -> BioSpliceRegistries.FROG_MUCUS;
                    case "polar_bear" -> BioSpliceRegistries.POLAR_BEAR_FUR;
                    case "panda" -> BioSpliceRegistries.PANDA_FUR;
                    case "llama", "trader_llama" -> BioSpliceRegistries.LLAMA_FUR;
                    case "guardian" -> BioSpliceRegistries.GUARDIAN_SPINE;
                    case "elder_guardian" -> BioSpliceRegistries.ELDER_GUARDIAN_EYE;
                    case "vex" -> BioSpliceRegistries.VEX_ESSENCE;
                    case "endermite" -> BioSpliceRegistries.ENDERMITE_SHELL;
                    case "axolotl" -> BioSpliceRegistries.AXOLOTL_GILL;
                    default -> null;
                };
                if (drop != null && level.getRandom().nextFloat() < 0.12f) {
                    mob.spawnAtLocation(level, new ItemStack(drop));
                }
            }
        }
    }
}
