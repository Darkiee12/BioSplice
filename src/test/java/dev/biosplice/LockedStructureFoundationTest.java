package dev.biosplice;

import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.block.LockedStructureController;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import dev.biosplice.type.Purity;
import dev.biosplice.type.SubjectName;
import dev.biosplice.type.UnitInterval;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LockedStructureFoundationTest {
    @Test
    void lockedStructureFoundationEnforcesSingleLevelFinalControllers() {
        Class<LockedStructureController> root = LockedStructureController.class;
        assertTrue(root.isSealed());
        Class<?>[] permitted = root.getPermittedSubclasses();
        assertNotNull(permitted);
        assertEquals(6, permitted.length);
        for (Class<?> sub : permitted) {
            assertTrue(Modifier.isFinal(sub.getModifiers()), sub.getSimpleName() + " must be final");
            assertTrue(root.isAssignableFrom(sub));
        }
    }

    @Test
    void lockedStructureManifestStrictlyScopesMembershipAndOwnership() {
        BlockPos controller = new BlockPos(10, 64, 20);
        BlockPos arm = new BlockPos(12, 68, 20);
        BlockPos monitor = new BlockPos(10, 66, 24);
        BlockPos shell = new BlockPos(11, 64, 20);
        BlockPos outside = new BlockPos(40, 64, 40);

        AssemblyLockManager.LockedAssembly assembly = new AssemblyLockManager.LockedAssembly(
                "pod-1",
                LockedStructureController.AssemblyKind.TRANSFORMATION_POD.serializedId(),
                controller.asLong(),
                List.of(controller.asLong(), arm.asLong(), monitor.asLong()),
                List.of(shell.asLong())
        );

        LockedStructureController.LockedStructureManifest manifest = AssemblyLockManager.toManifest(assembly);
        assertEquals(LockedStructureController.AssemblyKind.TRANSFORMATION_POD, manifest.kind());
        assertEquals(controller, manifest.controllerPos());
        assertTrue(manifest.contains(arm));
        assertTrue(manifest.contains(monitor));
        assertTrue(manifest.contains(shell));
        assertTrue(manifest.ownsExclusively(arm));
        assertTrue(manifest.ownsExclusively(monitor));
        assertFalse(manifest.ownsExclusively(shell));
        assertFalse(manifest.contains(outside));

        List<BlockPos> blastTargets = List.of(controller, arm, shell, outside);
        List<BlockPos> unprotected = AssemblyLockManager.filterUnprotectedPositions(blastTargets, manifest::contains);
        assertEquals(List.of(outside), unprotected);
    }

    @Test
    void morphPayloadsRoundTripScopedRestraintArms() {
        List<BlockPos> arms = List.of(
                new BlockPos(10, 70, 20),
                new BlockPos(14, 70, 20),
                new BlockPos(10, 70, 24),
                new BlockPos(14, 70, 24)
        );
        MorphSyncPayload morph = new MorphSyncPayload(
                42,
                MorphPhase.INJECTING,
                "minecraft:player",
                "Player",
                "minecraft:silverfish",
                "Silverfish",
                "",
                "",
                false,
                Purity.clamped(95),
                120,
                300,
                UnitInterval.ofClamped(0.9f),
                false,
                12.5,
                65.0,
                22.5,
                70.2,
                TransformStage.TORSO,
                StageProgresses.ZERO,
                SubjectName.DEFAULT,
                arms
        );

        RegistryFriendlyByteBuf buf1 = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        MorphSyncPayload.STREAM_CODEC.encode(buf1, morph);
        MorphSyncPayload decodedMorph = MorphSyncPayload.STREAM_CODEC.decode(buf1);
        assertEquals(arms, decodedMorph.restraintArms());

        MobMorphSyncPayload mobMorph = new MobMorphSyncPayload(
                99,
                new BlockPos(10, 64, 20),
                MorphPhase.LOCKING,
                "minecraft:wolf",
                "pale",
                false,
                40,
                260,
                70.2,
                arms
        );
        RegistryFriendlyByteBuf buf2 = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        MobMorphSyncPayload.STREAM_CODEC.encode(buf2, mobMorph);
        MobMorphSyncPayload decodedMob = MobMorphSyncPayload.STREAM_CODEC.decode(buf2);
        assertEquals(arms, decodedMob.restraintArms());
    }
}
