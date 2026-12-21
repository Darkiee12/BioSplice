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
import net.minecraft.sounds.SoundSource;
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

    enum PressurePhase {
        PRESSURIZING,
        HOLDING,
        PURGING
    }

    static void emitChamberPressureEffects(
            ServerLevel level,
            TransformationPodBlockEntity.ChamberLayout chamber,
            Vec3 c,
            double lift,
            int ticks,
            PressurePhase pressurePhase,
            boolean initialPurgeBurst
    ) {
        if (chamber == null || pressurePhase == null) {
            return;
        }
        switch (pressurePhase) {
            case PRESSURIZING -> {
                if (ticks % 5 == 0) {
                    double angle = (ticks * 0.45) % (Math.PI * 2.0);
                    double ox = Math.cos(angle) * 0.68;
                    double oz = Math.sin(angle) * 0.68;
                    BioSpliceParticles.send(level, ParticleTypes.CLOUD, c.x + ox, c.y + 0.25, c.z + oz, 2, 0.08, 0.14, 0.08, 0.04);
                    BioSpliceParticles.send(level, ParticleTypes.POOF, c.x - ox, c.y + 0.25, c.z - oz, 1, 0.06, 0.12, 0.06, 0.03);
                }
            }
            case HOLDING -> {
                if (ticks % 10 == 0) {
                    BlockPos helmetPos = chamber.helmetRigPos();
                    double hx = helmetPos != null ? helmetPos.getX() + 0.5 : c.x;
                    double hy = helmetPos != null ? helmetPos.getY() + 0.05 : c.y + lift + 2.35;
                    double hz = helmetPos != null ? helmetPos.getZ() + 0.5 : c.z;
                    BioSpliceParticles.send(level, ParticleTypes.DRIPPING_WATER, hx, hy, hz, 2, 0.42, 0.04, 0.42, 0.0);
                }
            }
            case PURGING -> {
                var doors = chamber.doorBlocks();
                if (initialPurgeBurst) {
                    if (doors.isEmpty()) {
                        BioSpliceParticles.send(level, ParticleTypes.CLOUD, c.x, c.y + 0.8, c.z, 28, 0.65, 0.65, 0.65, 0.07);
                        BioSpliceParticles.send(level, ParticleTypes.SPLASH, c.x, c.y + 0.9, c.z, 18, 0.55, 0.55, 0.55, 0.05);
                        BioSpliceParticles.send(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, c.y + 0.3, c.z, 12, 0.55, 0.25, 0.55, 0.03);
                    } else {
                        for (BlockPos dp : doors) {
                            double dx = (dp.getX() + 0.5) - c.x;
                            double dz = (dp.getZ() + 0.5) - c.z;
                            double len = Math.max(0.01, Math.hypot(dx, dz));
                            double nx = dx / len;
                            double nz = dz / len;
                            double px = dp.getX() + 0.5 + nx * 0.35;
                            double py = dp.getY() + 0.5;
                            double pz = dp.getZ() + 0.5 + nz * 0.35;
                            BioSpliceParticles.send(level, ParticleTypes.CLOUD, px, py, pz, 8, Math.abs(nx) * 0.35 + 0.12, 0.22, Math.abs(nz) * 0.35 + 0.12, 0.08);
                            BioSpliceParticles.send(level, ParticleTypes.SPLASH, px, py, pz, 5, 0.20, 0.24, 0.20, 0.05);
                            BioSpliceParticles.send(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, px, py - 0.15, pz, 4, 0.18, 0.12, 0.18, 0.03);
                        }
                    }
                } else if (ticks % 14 == 0) {
                    if (doors.isEmpty()) {
                        BioSpliceParticles.send(level, ParticleTypes.CLOUD, c.x, c.y + 0.85, c.z, 6, 0.45, 0.45, 0.45, 0.03);
                    } else {
                        BlockPos dp = doors.get((ticks / 14) % doors.size());
                        double dx = (dp.getX() + 0.5) - c.x;
                        double dz = (dp.getZ() + 0.5) - c.z;
                        double len = Math.max(0.01, Math.hypot(dx, dz));
                        double nx = dx / len;
                        double nz = dz / len;
                        BioSpliceParticles.send(level, ParticleTypes.CLOUD, dp.getX() + 0.5 + nx * 0.3, dp.getY() + 0.5, dp.getZ() + 0.5 + nz * 0.3, 4, 0.15, 0.18, 0.15, 0.05);
                    }
                }
            }
        }
    }

    static void playWorldAcousticCue(
            ServerLevel level,
            BlockPos podPos,
            AcousticPlan.WorldCue cue,
            SoundEvent speciesVoice,
            SoundSource voiceSource
    ) {
        if (cue == null) {
            return;
        }
        switch (cue.sound()) {
            case PISTON_CONTRACT -> level.playSound(null, podPos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case IRON_TRAPDOOR_CLOSE -> level.playSound(null, podPos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case BEACON_ACTIVATE -> level.playSound(null, podPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case BREWING_STAND_BREW -> level.playSound(null, podPos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case BUBBLE_COLUMN -> level.playSound(null, podPos, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case BEACON_AMBIENT -> level.playSound(null, podPos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case SLIME_SQUISH -> level.playSound(null, podPos, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case BONE_MEAL -> level.playSound(null, podPos, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case BEACON_POWER_SELECT -> level.playSound(null, podPos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case FIRE_EXTINGUISH -> level.playSound(null, podPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case IRON_DOOR_OPEN -> level.playSound(null, podPos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, cue.volume(), cue.pitch());
            case SPECIES_VOICE_SOFT, SPECIES_VOICE_FULL -> {
                if (speciesVoice != null) {
                    level.playSound(null, podPos, speciesVoice, voiceSource, cue.volume(), cue.pitch());
                }
            }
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
        if ("armor_stand".equals(mob)) {
            return 0xC29D62;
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
            case "armor_stand" -> {
                var wood = new net.minecraft.core.particles.BlockParticleOption(
                        ParticleTypes.BLOCK,
                        net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()
                );
                BioSpliceParticles.send(level, wood, c.x + rx, c.y + lift + ry, c.z + rz, 4, 0.14, 0.14, 0.14, 0.06);
                if (t % 18 == 0) {
                    level.playSound(null, net.minecraft.core.BlockPos.containing(c), SoundEvents.ARMOR_STAND_HIT, SoundSource.BLOCKS, 0.7f, 0.85f + (t % 3) * 0.12f);
                }
            }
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
            case "armor_stand" -> SoundEvents.ARMOR_STAND_PLACE;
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

    static void emitPodAtmosphereFx(
            ServerLevel level,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent targetDna,
            MorphPhase phase,
            float limbsP,
            float torsoP,
            float headP,
            float prevHeadP,
            float anatomyP,
            Vec3 c,
            double lift,
            int ticks
    ) {
        if (chamber == null || targetDna == null) {
            return;
        }
        String mobPath = targetDna.mobId().getPath();
        PodTransformationFxPlan.ElementalReaction reaction =
                PodTransformationFxPlan.classifyElementalReaction(phase, mobPath, anatomyP);
        if (ticks % 5 == 0) {
            switch (reaction) {
                case PodTransformationFxPlan.ElementalReaction.None() -> {
                }
                case PodTransformationFxPlan.ElementalReaction.FrostCreep(float intensity, int _) ->
                        BioSpliceParticles.send(level, ParticleTypes.SNOWFLAKE, c.x, c.y + 0.9, c.z, Math.max(2, Math.round(intensity * 5.0f)), 0.72, 0.65, 0.72, 0.01);
                case PodTransformationFxPlan.ElementalReaction.HeatEmbers(float intensity, int _) ->
                        BioSpliceParticles.send(level, ParticleTypes.FLAME, c.x, c.y + 0.6, c.z, Math.max(2, Math.round(intensity * 4.0f)), 0.58, 0.55, 0.58, 0.02);
                case PodTransformationFxPlan.ElementalReaction.StaticArcs(float intensity, int _) ->
                        BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, c.x, c.y + lift + 0.85, c.z, Math.max(3, Math.round(intensity * 6.0f)), 0.52, 0.55, 0.52, 0.05);
                case PodTransformationFxPlan.ElementalReaction.EndPortalMotes(float intensity, int _) ->
                        BioSpliceParticles.send(level, ParticleTypes.PORTAL, c.x, c.y + 0.9, c.z, Math.max(4, Math.round(intensity * 8.0f)), 0.65, 0.65, 0.65, 0.08);
            }
        }

        PodTransformationFxPlan.MoltingMoteSample molt =
                PodTransformationFxPlan.evaluateMoltingMotes(phase, mobPath, limbsP, torsoP);
        if (molt.active() && ticks % 3 == 0) {
            var particle = switch (molt.kind()) {
                case FEATHER -> ParticleTypes.WHITE_ASH;
                case SCALE -> ParticleTypes.WAX_OFF;
                case FUR_TUFT -> ParticleTypes.ASH;
                case SKIN_FLAKE -> ParticleTypes.SPORE_BLOSSOM_AIR;
            };
            BioSpliceParticles.send(level, particle, c.x, c.y + lift + 0.65, c.z, 3, 0.35, 0.35, 0.35, -molt.ventPullSpeed());
        }

        PodTransformationFxPlan.AcousticCalibrationSample ring =
                PodTransformationFxPlan.evaluateAcousticRing(phase, headP, prevHeadP, ticks);
        if (ring.triggerVocalCry()) {
            SoundEvent cry = speciesAmbientSound(mobPath);
            if (cry != null) {
                level.playSound(null, c.x, c.y + lift + 1.5, c.z, cry, SoundSource.PLAYERS, 0.95f, 1.0f);
            }
        }
    }

    static void emitEmergencyAbortFx(ServerLevel level, Vec3 c, int ticksRemaining) {
        if (ticksRemaining % 3 == 0) {
            BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, c.x, c.y + 1.0, c.z, 10, 0.55, 0.70, 0.55, 0.09);
            BioSpliceParticles.send(level, ParticleTypes.POOF, c.x, c.y + 0.4, c.z, 6, 0.50, 0.35, 0.50, 0.05);
        }
        if (ticksRemaining == PodTransformationFxPlan.ABORT_DURATION_TICKS || ticksRemaining == 18 || ticksRemaining == 6) {
            level.playSound(null, c.x, c.y + 1.0, c.z, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 1.1f, 0.55f);
        }
    }
}
