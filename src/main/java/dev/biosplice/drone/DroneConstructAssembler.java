package dev.biosplice.drone;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.block.DroneStationCoreBlockEntity;
import dev.biosplice.block.LabCasingBlock;
import dev.biosplice.block.RestraintArmBlock;
import dev.biosplice.block.StasisHelmetRigBlock;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Block;
public final class DroneConstructAssembler {
    public sealed interface AssemblyInitiator {
        enum Automated implements AssemblyInitiator { INSTANCE }

        record ByPlayer(ServerPlayer player) implements AssemblyInitiator {}
    }

    private DroneConstructAssembler() {
    }

    public static boolean tryAssemble(ServerLevel level, BlockPos headPos, AssemblyInitiator initiator) {
        DroneConstructValidator.MatchResult match = DroneConstructValidator.matchFromHead(headPos, pos -> {
            Block b = level.getBlockState(pos).getBlock();
            if (b instanceof StasisHelmetRigBlock) {
                return DroneConstructValidator.BlockKind.STASIS_HELMET_RIG;
            }
            if (b instanceof LabCasingBlock) {
                return DroneConstructValidator.BlockKind.LAB_CASING;
            }
            if (b instanceof RestraintArmBlock) {
                return DroneConstructValidator.BlockKind.RESTRAINT_ARM;
            }
            return DroneConstructValidator.BlockKind.OTHER;
        });
        if (!(match instanceof DroneConstructValidator.MatchResult.Matched matched)) {
            return false;
        }
        for (BlockPos p : matched.allBlocks()) {
            if (AssemblyLockManager.isProtected(level, p)) {
                return false;
            }
        }
        if (!(BioSpliceRegistries.LAB_ASSIST_DRONE_ENTITY.create(level, EntitySpawnReason.TRIGGERED) instanceof LabAssistDroneEntity drone)) {
            return false;
        }
        for (BlockPos p : matched.allBlocks()) {
            level.removeBlock(p, false);
        }
        BlockPos bodyPos = matched.bodyPos();
        drone.setPos(bodyPos.getX() + 0.5, bodyPos.getY() + 0.35, bodyPos.getZ() + 0.5);
        if (initiator instanceof AssemblyInitiator.ByPlayer(ServerPlayer builder)) {
            drone.setOwnerUuid(builder.getUUID());
        }
        level.addFreshEntity(drone);

        boolean bound = findNearestAvailableStation(level, bodyPos) instanceof StationLookup.Found(DroneStationCoreBlockEntity station)
                && station.bindConstructedDrone(level, drone);

        WorldAudio.play(level, bodyPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.85f, 1.35f);
        WorldAudio.play(level, bodyPos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.55f, 1.45f);
        level.sendParticles(
                ParticleTypes.ELECTRIC_SPARK,
                bodyPos.getX() + 0.5,
                bodyPos.getY() + 0.75,
                bodyPos.getZ() + 0.5,
                28,
                0.65,
                0.65,
                0.65,
                0.08
        );
        if (initiator instanceof AssemblyInitiator.ByPlayer(ServerPlayer builder)) {
            builder.sendOverlayMessage(Component.literal(
                    bound
                            ? "Lab Assist Drone assembled and bound to Station"
                            : "Lab Assist Drone assembled — lock a nearby Drone Station to bind"
            ).withStyle(bound ? ChatFormatting.AQUA : ChatFormatting.YELLOW));
        }
        return true;
    }

    private sealed interface StationLookup {
        enum None implements StationLookup { INSTANCE }
        record Found(DroneStationCoreBlockEntity station) implements StationLookup {}
    }

    private static StationLookup findNearestAvailableStation(ServerLevel level, BlockPos bodyPos) {
        BlockPos below = bodyPos.below();
        if (AssemblyLockManager.isAssemblyLocked(level, below)
                && level.getBlockEntity(below) instanceof DroneStationCoreBlockEntity directCore
                && !directCore.hasLiveBoundDrone(level)) {
            return new StationLookup.Found(directCore);
        }
        StationLookup best = StationLookup.None.INSTANCE;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -12; dx <= 12; dx++) {
            for (int dy = -6; dy <= 6; dy++) {
                for (int dz = -12; dz <= 12; dz++) {
                    BlockPos p = bodyPos.offset(dx, dy, dz);
                    if (!AssemblyLockManager.isAssemblyLocked(level, p)) {
                        continue;
                    }
                    if (level.getBlockEntity(p) instanceof DroneStationCoreBlockEntity core && !core.hasLiveBoundDrone(level)) {
                        double d = p.distSqr(bodyPos);
                        if (d < bestDistSq) {
                            bestDistSq = d;
                            best = new StationLookup.Found(core);
                        }
                    }
                }
            }
        }
        return best;
    }
}
