package dev.biosplice.domain.eggchamber;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class EggChamberCodecTest {
    private static final UUID PLAYER = UUID.fromString("12345678-1234-5678-1234-567812345678");
    private static final TargetMobId SNIFFER = new TargetMobId("minecraft:sniffer");
    private static final ChamberAnchor ANCHOR_PRESENT = new ChamberAnchor(
            "minecraft:overworld",
            new BlockCoord(10, 65, -20),
            new BlockCoord(12, 65, -20),
            new BlockCoord(9, 65, -20),
            new PodRigMount.Present(new BlockCoord(10, 69, -20)),
            new PodRigMount.Present(new BlockCoord(12, 68, -20))
    );
    private static final ChamberAnchor ANCHOR_ABSENT = ChamberAnchor.of(
            "minecraft:the_nether",
            new BlockCoord(-5, 32, 8),
            new BlockCoord(-3, 32, 8)
    );

    private static List<TransformationState> allSampleStates() {
        return List.of(
                TransformationState.Idle.INSTANCE,
                new TransformationState.LockIn(PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(11), CameraBlend.of(0.55f)),
                new TransformationState.Encapsulate(PLAYER, SNIFFER, ANCHOR_ABSENT, new TickCount(35), new NormalizedProgress(0.7f), EggBuildProgress.of(0.12f)),
                new TransformationState.BuildEgg(PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(22), EggBuildProgress.of(0.71f)),
                new TransformationState.SubmergeAndPartialMorph(
                        PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(4),
                        new PourSubPhase.ValveOpenAndPour(new TickCount(4), StreamTipHeight.of(0.5f), false),
                        FluidLevel.EMPTY, MorphFactor.ZERO, NormalizedProgress.ZERO
                ),
                new TransformationState.SubmergeAndPartialMorph(
                        PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(65),
                        new PourSubPhase.PoolRiseAndSplash(new TickCount(50), 1.05f, new NormalizedProgress(0.95f)),
                        FluidLevel.of(0.475f), MorphFactor.of(0.45f), new NormalizedProgress(0.675f)
                ),
                new TransformationState.SubmergeAndPartialMorph(
                        PLAYER, SNIFFER, ANCHOR_ABSENT, new TickCount(125),
                        new PourSubPhase.TopOffAndShutoff(new TickCount(10), new NormalizedProgress(0.33f), false),
                        FluidLevel.of(0.98f), MorphFactor.of(0.96f), NormalizedProgress.ONE
                ),
                new TransformationState.Dissolve(PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(42), EntityAlpha.of(0.3f), new NormalizedProgress(0.7f)),
                new TransformationState.PipeTransfer(PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(28), FluidLevel.of(0.6f), ConduitFlowProgress.of(0.4f)),
                new TransformationState.ArmInject(PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(45), ArmDockProgress.DOCKED, new NormalizedProgress(0.625f)),
                new TransformationState.IncubationDelay(PLAYER, SNIFFER, ANCHOR_PRESENT, new TickCount(18), new NormalizedProgress(0.45f), new NormalizedProgress(0.9f), true),
                new TransformationState.HatchComplete(PLAYER, SNIFFER, ANCHOR_ABSENT, new TickCount(15), new NormalizedProgress(0.5f), CameraBlend.of(0.5f))
        );
    }

    @Test
    void tagRoundTripPreservesEveryStateVariant() {
        for (TransformationState expected : allSampleStates()) {
            EggChamberCodec.MapTagStore store = new EggChamberCodec.MapTagStore();
            EggChamberCodec.encodeTag(expected, store);
            Result<TransformationState, CodecError> decoded = EggChamberCodec.decodeTag(store);
            assertInstanceOf(Result.Ok.class, decoded);
            assertEquals(expected, ((Result.Ok<TransformationState, CodecError>) decoded).value());
        }
    }

    @Test
    void byteBufferRoundTripPreservesEveryStateVariant() {
        for (TransformationState expected : allSampleStates()) {
            byte[] encoded = EggChamberCodec.encodeBytes(expected);
            Result<TransformationState, CodecError> decoded = EggChamberCodec.decodeBytes(encoded);
            assertInstanceOf(Result.Ok.class, decoded);
            assertEquals(expected, ((Result.Ok<TransformationState, CodecError>) decoded).value());
        }
    }

    @Test
    void corruptedTagsAndBuffersReturnTypedErrorsAndFallbackToIdle() {
        EggChamberCodec.MapTagStore empty = new EggChamberCodec.MapTagStore();
        Result<TransformationState, CodecError> missingState = EggChamberCodec.decodeTag(empty);
        assertInstanceOf(Result.Err.class, missingState);
        assertInstanceOf(CodecError.MissingRequiredField.class, ((Result.Err<TransformationState, CodecError>) missingState).error());
        assertEquals(TransformationState.Idle.INSTANCE, EggChamberCodec.decodeOrIdle(missingState));

        EggChamberCodec.MapTagStore unknownState = new EggChamberCodec.MapTagStore();
        unknownState.putInt("state_id", 99);
        Result<TransformationState, CodecError> unknownRes = EggChamberCodec.decodeTag(unknownState);
        assertInstanceOf(CodecError.UnknownStateId.class, ((Result.Err<TransformationState, CodecError>) unknownRes).error());

        EggChamberCodec.MapTagStore badFloat = new EggChamberCodec.MapTagStore();
        EggChamberCodec.encodeTag(allSampleStates().get(1), badFloat);
        badFloat.putFloat("camera_blend", Float.NaN);
        Result<TransformationState, CodecError> nanRes = EggChamberCodec.decodeTag(badFloat);
        assertInstanceOf(CodecError.InvalidFieldRange.class, ((Result.Err<TransformationState, CodecError>) nanRes).error());

        EggChamberCodec.MapTagStore badUuid = new EggChamberCodec.MapTagStore();
        EggChamberCodec.encodeTag(allSampleStates().get(1), badUuid);
        badUuid.putString("player_id", "not-a-uuid");
        Result<TransformationState, CodecError> uuidRes = EggChamberCodec.decodeTag(badUuid);
        assertInstanceOf(CodecError.InvalidUuid.class, ((Result.Err<TransformationState, CodecError>) uuidRes).error());

        Result<TransformationState, CodecError> truncated = EggChamberCodec.decodeBytes(new byte[] {0, 0});
        assertInstanceOf(CodecError.TruncatedBuffer.class, ((Result.Err<TransformationState, CodecError>) truncated).error());
        assertEquals(TransformationState.Idle.INSTANCE, EggChamberCodec.decodeOrIdle(truncated));

        ByteBuffer badIdBuf = ByteBuffer.allocate(4).putInt(42);
        Result<TransformationState, CodecError> badIdRes = EggChamberCodec.decodeBytes(badIdBuf.array());
        assertInstanceOf(CodecError.UnknownStateId.class, ((Result.Err<TransformationState, CodecError>) badIdRes).error());
    }
}
