package dev.biosplice.domain.eggchamber;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class EggChamberCodec {
    private static final int MAX_STRING_BYTES = 256;

    public interface TagWriter {
        void putInt(String key, int value);
        void putFloat(String key, float value);
        void putBoolean(String key, boolean value);
        void putString(String key, String value);
    }

    public interface TagReader {
        Optional<Integer> getInt(String key);
        Optional<Float> getFloat(String key);
        Optional<Boolean> getBoolean(String key);
        Optional<String> getString(String key);
    }

    public static final class MapTagStore implements TagWriter, TagReader {
        private final Map<String, Object> entries = new LinkedHashMap<>();

        @Override
        public void putInt(String key, int value) {
            entries.put(key, value);
        }

        @Override
        public void putFloat(String key, float value) {
            entries.put(key, value);
        }

        @Override
        public void putBoolean(String key, boolean value) {
            entries.put(key, value);
        }

        @Override
        public void putString(String key, String value) {
            entries.put(key, value);
        }

        @Override
        public Optional<Integer> getInt(String key) {
            return entries.get(key) instanceof Integer v ? Optional.of(v) : Optional.empty();
        }

        @Override
        public Optional<Float> getFloat(String key) {
            return entries.get(key) instanceof Float v ? Optional.of(v) : Optional.empty();
        }

        @Override
        public Optional<Boolean> getBoolean(String key) {
            return entries.get(key) instanceof Boolean v ? Optional.of(v) : Optional.empty();
        }

        @Override
        public Optional<String> getString(String key) {
            return entries.get(key) instanceof String v ? Optional.of(v) : Optional.empty();
        }
    }

    private EggChamberCodec() {}

    public static TransformationState decodeOrIdle(Result<TransformationState, CodecError> result) {
        return switch (result) {
            case Result.Ok<TransformationState, CodecError>(var value) -> value;
            case Result.Err<TransformationState, CodecError> _ -> TransformationState.Idle.INSTANCE;
        };
    }

    public static void encodeTag(TransformationState state, TagWriter out) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(out, "out");
        out.putInt("state_id", state.stateId());
        switch (state) {
            case TransformationState.Idle _ -> {}
            case TransformationState.LockIn s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("camera_blend", s.cameraBlend().value());
            }
            case TransformationState.Encapsulate s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("rig_wrap", s.rigWrapProgress().value());
                out.putFloat("early_egg", s.earlyEggProgress().value());
            }
            case TransformationState.BuildEgg s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("egg_progress", s.eggProgress().value());
            }
            case TransformationState.SubmergeAndPartialMorph s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                writePourSubPhase(s.pourPhase(), out);
                out.putFloat("fluid_level", s.fluidLevel().value());
                out.putFloat("morph_factor", s.morphFactor().value());
                out.putFloat("wetness_factor", s.wetnessFactor().value());
            }
            case TransformationState.Dissolve s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("player_alpha", s.playerAlpha().value());
                out.putFloat("agitation", s.agitationLevel().value());
                out.putInt("dissolve_duration", s.duration().value());
            }
            case TransformationState.PipeTransfer s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("remaining_fluid", s.remainingPodFluid().value());
                out.putFloat("conduit_flow", s.conduitFlow().value());
                out.putInt("pipe_duration", s.duration().value());
            }
            case TransformationState.ArmInject s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("arm_dock", s.armDock().value());
                out.putFloat("egg_fill", s.eggFillLevel().value());
            }
            case TransformationState.IncubationDelay s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("rig_reset", s.rigResetProgress().value());
                out.putFloat("egg_pulse", s.eggPulsePhase().value());
                out.putBoolean("synced_to_egg", s.playerPositionSyncedToEgg());
            }
            case TransformationState.HatchComplete s -> {
                writeHeader(s.playerId(), s.targetMob(), s.anchor(), s.elapsed(), out);
                out.putFloat("hatch_break", s.hatchBreakProgress().value());
                out.putFloat("camera_return", s.cameraReturnBlend().value());
            }
        }
    }

    public static Result<TransformationState, CodecError> decodeTag(TagReader in) {
        Objects.requireNonNull(in, "in");
        Optional<Integer> stateIdOpt = in.getInt("state_id");
        if (stateIdOpt.isEmpty()) {
            return Result.err(new CodecError.MissingRequiredField("state_id"));
        }
        int stateId = stateIdOpt.orElseThrow();
        if (stateId == 0) {
            return Result.ok(TransformationState.Idle.INSTANCE);
        }
        if (stateId < 0 || stateId > 9) {
            return Result.err(new CodecError.UnknownStateId(stateId));
        }
        Result<DecodedHeader, CodecError> headerRes = readHeader(in);
        if (headerRes instanceof Result.Err<DecodedHeader, CodecError>(var err)) {
            return Result.err(err);
        }
        DecodedHeader h = ((Result.Ok<DecodedHeader, CodecError>) headerRes).value();
        try {
            return switch (stateId) {
                case 1 -> requireFloat(in, "camera_blend").flatMapOk(v ->
                        new TransformationState.LockIn(h.playerId(), h.targetMob(), h.anchor(), h.elapsed(), CameraBlend.of(v)));
                case 2 -> {
                    Optional<Float> wrap = in.getFloat("rig_wrap");
                    Optional<Float> egg = in.getFloat("early_egg");
                    if (wrap.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("rig_wrap"));
                    if (egg.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("early_egg"));
                    yield Result.ok(new TransformationState.Encapsulate(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            new NormalizedProgress(wrap.orElseThrow()), EggBuildProgress.of(egg.orElseThrow())));
                }
                case 3 -> requireFloat(in, "egg_progress").flatMapOk(v ->
                        new TransformationState.BuildEgg(h.playerId(), h.targetMob(), h.anchor(), h.elapsed(), EggBuildProgress.of(v)));
                case 4 -> {
                    Result<PourSubPhase, CodecError> subRes = readPourSubPhase(in);
                    if (subRes instanceof Result.Err<PourSubPhase, CodecError>(var err)) {
                        yield Result.err(err);
                    }
                    PourSubPhase sub = ((Result.Ok<PourSubPhase, CodecError>) subRes).value();
                    Optional<Float> fluid = in.getFloat("fluid_level");
                    Optional<Float> morph = in.getFloat("morph_factor");
                    Optional<Float> wet = in.getFloat("wetness_factor");
                    if (fluid.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("fluid_level"));
                    if (morph.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("morph_factor"));
                    if (wet.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("wetness_factor"));
                    yield Result.ok(new TransformationState.SubmergeAndPartialMorph(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            sub, FluidLevel.of(fluid.orElseThrow()), MorphFactor.of(morph.orElseThrow()),
                            new NormalizedProgress(wet.orElseThrow())));
                }
                case 5 -> {
                    Optional<Float> alpha = in.getFloat("player_alpha");
                    Optional<Float> agit = in.getFloat("agitation");
                    if (alpha.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("player_alpha"));
                    if (agit.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("agitation"));
                    DurationTicks dur = in.getInt("dissolve_duration")
                            .map(DurationTicks::new)
                            .orElse(TransformationState.DISSOLVE_DURATION);
                    yield Result.ok(new TransformationState.Dissolve(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            EntityAlpha.of(alpha.orElseThrow()), new NormalizedProgress(agit.orElseThrow()), dur));
                }
                case 6 -> {
                    Optional<Float> rem = in.getFloat("remaining_fluid");
                    Optional<Float> flow = in.getFloat("conduit_flow");
                    if (rem.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("remaining_fluid"));
                    if (flow.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("conduit_flow"));
                    DurationTicks pipeDur = in.getInt("pipe_duration")
                            .map(DurationTicks::new)
                            .orElse(TransformationState.PIPE_TRANSFER_DURATION);
                    yield Result.ok(new TransformationState.PipeTransfer(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            FluidLevel.of(rem.orElseThrow()), ConduitFlowProgress.of(flow.orElseThrow()), pipeDur));
                }
                case 7 -> {
                    Optional<Float> dock = in.getFloat("arm_dock");
                    Optional<Float> fill = in.getFloat("egg_fill");
                    if (dock.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("arm_dock"));
                    if (fill.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("egg_fill"));
                    yield Result.ok(new TransformationState.ArmInject(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            ArmDockProgress.of(dock.orElseThrow()), new NormalizedProgress(fill.orElseThrow())));
                }
                case 8 -> {
                    Optional<Float> reset = in.getFloat("rig_reset");
                    Optional<Float> pulse = in.getFloat("egg_pulse");
                    Optional<Boolean> synced = in.getBoolean("synced_to_egg");
                    if (reset.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("rig_reset"));
                    if (pulse.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("egg_pulse"));
                    if (synced.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("synced_to_egg"));
                    yield Result.ok(new TransformationState.IncubationDelay(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            new NormalizedProgress(reset.orElseThrow()), new NormalizedProgress(pulse.orElseThrow()),
                            synced.orElseThrow()));
                }
                case 9 -> {
                    Optional<Float> brk = in.getFloat("hatch_break");
                    Optional<Float> cam = in.getFloat("camera_return");
                    if (brk.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("hatch_break"));
                    if (cam.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("camera_return"));
                    yield Result.ok(new TransformationState.HatchComplete(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            new NormalizedProgress(brk.orElseThrow()), CameraBlend.of(cam.orElseThrow())));
                }
                default -> Result.err(new CodecError.UnknownStateId(stateId));
            };
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage() == null ? "invalid" : ex.getMessage();
            return Result.err(new CodecError.InvalidFieldRange("state_" + stateId, msg));
        }
    }

    public static byte[] encodeBytes(TransformationState state) {
        Objects.requireNonNull(state, "state");
        ByteBuffer buf = ByteBuffer.allocate(512);
        buf.putInt(state.stateId());
        switch (state) {
            case TransformationState.Idle _ -> {}
            case TransformationState.LockIn s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.cameraBlend().value());
            }
            case TransformationState.Encapsulate s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.rigWrapProgress().value());
                buf.putFloat(s.earlyEggProgress().value());
            }
            case TransformationState.BuildEgg s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.eggProgress().value());
            }
            case TransformationState.SubmergeAndPartialMorph s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                writeBufferSubPhase(buf, s.pourPhase());
                buf.putFloat(s.fluidLevel().value());
                buf.putFloat(s.morphFactor().value());
                buf.putFloat(s.wetnessFactor().value());
            }
            case TransformationState.Dissolve s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.playerAlpha().value());
                buf.putFloat(s.agitationLevel().value());
            }
            case TransformationState.PipeTransfer s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.remainingPodFluid().value());
                buf.putFloat(s.conduitFlow().value());
                buf.putInt(s.duration().value());
            }
            case TransformationState.ArmInject s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.armDock().value());
                buf.putFloat(s.eggFillLevel().value());
            }
            case TransformationState.IncubationDelay s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.rigResetProgress().value());
                buf.putFloat(s.eggPulsePhase().value());
                buf.put((byte) (s.playerPositionSyncedToEgg() ? 1 : 0));
            }
            case TransformationState.HatchComplete s -> {
                writeBufferHeader(buf, s.playerId(), s.targetMob(), s.anchor(), s.elapsed());
                buf.putFloat(s.hatchBreakProgress().value());
                buf.putFloat(s.cameraReturnBlend().value());
            }
        }
        byte[] out = new byte[buf.position()];
        buf.flip();
        buf.get(out);
        return out;
    }

    public static Result<TransformationState, CodecError> decodeBytes(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        if (buf.remaining() < 4) {
            return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        }
        int stateId = buf.getInt();
        if (stateId == 0) {
            return Result.ok(TransformationState.Idle.INSTANCE);
        }
        if (stateId < 0 || stateId > 9) {
            return Result.err(new CodecError.UnknownStateId(stateId));
        }
        Result<DecodedHeader, CodecError> headerRes = readBufferHeader(buf);
        if (headerRes instanceof Result.Err<DecodedHeader, CodecError>(var err)) {
            return Result.err(err);
        }
        DecodedHeader h = ((Result.Ok<DecodedHeader, CodecError>) headerRes).value();
        try {
            return switch (stateId) {
                case 1 -> {
                    if (buf.remaining() < 4) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.LockIn(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(), CameraBlend.of(buf.getFloat())));
                }
                case 2 -> {
                    if (buf.remaining() < 8) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.Encapsulate(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            new NormalizedProgress(buf.getFloat()), EggBuildProgress.of(buf.getFloat())));
                }
                case 3 -> {
                    if (buf.remaining() < 4) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.BuildEgg(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(), EggBuildProgress.of(buf.getFloat())));
                }
                case 4 -> {
                    Result<PourSubPhase, CodecError> subRes = readBufferSubPhase(buf);
                    if (subRes instanceof Result.Err<PourSubPhase, CodecError>(var err)) {
                        yield Result.err(err);
                    }
                    if (buf.remaining() < 12) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    PourSubPhase sub = ((Result.Ok<PourSubPhase, CodecError>) subRes).value();
                    yield Result.ok(new TransformationState.SubmergeAndPartialMorph(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(), sub,
                            FluidLevel.of(buf.getFloat()), MorphFactor.of(buf.getFloat()),
                            new NormalizedProgress(buf.getFloat())));
                }
                case 5 -> {
                    if (buf.remaining() < 8) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.Dissolve(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            EntityAlpha.of(buf.getFloat()), new NormalizedProgress(buf.getFloat())));
                }
                case 6 -> {
                    if (buf.remaining() < 12) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.PipeTransfer(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            FluidLevel.of(buf.getFloat()), ConduitFlowProgress.of(buf.getFloat()),
                            new DurationTicks(buf.getInt())));
                }
                case 7 -> {
                    if (buf.remaining() < 8) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.ArmInject(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            ArmDockProgress.of(buf.getFloat()), new NormalizedProgress(buf.getFloat())));
                }
                case 8 -> {
                    if (buf.remaining() < 9) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.IncubationDelay(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            new NormalizedProgress(buf.getFloat()), new NormalizedProgress(buf.getFloat()),
                            buf.get() != 0));
                }
                case 9 -> {
                    if (buf.remaining() < 8) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                    yield Result.ok(new TransformationState.HatchComplete(
                            h.playerId(), h.targetMob(), h.anchor(), h.elapsed(),
                            new NormalizedProgress(buf.getFloat()), CameraBlend.of(buf.getFloat())));
                }
                default -> Result.err(new CodecError.UnknownStateId(stateId));
            };
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage() == null ? "invalid" : ex.getMessage();
            return Result.err(new CodecError.InvalidFieldRange("state_" + stateId, msg));
        }
    }

    private record DecodedHeader(UUID playerId, TargetMobId targetMob, ChamberAnchor anchor, TickCount elapsed) {}

    private record FloatField(Optional<Float> value, String name) {
        Result<TransformationState, CodecError> flatMapOk(java.util.function.Function<Float, TransformationState> fn) {
            if (value.isEmpty()) {
                return Result.err(new CodecError.MissingRequiredField(name));
            }
            return Result.ok(fn.apply(value.orElseThrow()));
        }
    }

    private static FloatField requireFloat(TagReader in, String key) {
        return new FloatField(in.getFloat(key), key);
    }

    private static void writeHeader(UUID playerId, TargetMobId mob, ChamberAnchor anchor, TickCount elapsed, TagWriter out) {
        out.putString("player_id", playerId.toString());
        out.putString("target_mob", mob.value());
        out.putInt("elapsed", elapsed.value());
        out.putString("dim", anchor.dimensionId());
        writeCoord("center", anchor.centerPos(), out);
        writeCoord("egg", anchor.eggPedestalPos(), out);
        writeCoord("ctrl", anchor.controllerPos(), out);
        writeMount("helmet", anchor.helmetMount(), out);
        writeMount("arm", anchor.armMount(), out);
    }

    private static void writeCoord(String prefix, BlockCoord pos, TagWriter out) {
        out.putInt(prefix + "_x", pos.x());
        out.putInt(prefix + "_y", pos.y());
        out.putInt(prefix + "_z", pos.z());
    }

    private static void writeMount(String prefix, PodRigMount mount, TagWriter out) {
        switch (mount) {
            case PodRigMount.Absent _ -> out.putBoolean(prefix + "_present", false);
            case PodRigMount.Present(var pos) -> {
                out.putBoolean(prefix + "_present", true);
                writeCoord(prefix, pos, out);
            }
        }
    }

    private static void writePourSubPhase(PourSubPhase sub, TagWriter out) {
        out.putInt("pour_sub_id", sub.subPhaseId());
        out.putInt("pour_sub_tick", sub.phaseTick().value());
        switch (sub) {
            case PourSubPhase.ValveOpenAndPour v -> {
                out.putFloat("pour_tip", v.streamTipHeight().value());
                out.putBoolean("pour_impacted", v.floorImpacted());
            }
            case PourSubPhase.PoolRiseAndSplash p -> {
                out.putFloat("pour_pitch", p.pourAudioPitch());
                out.putFloat("pour_splash", p.splashIntensity().value());
            }
            case PourSubPhase.TopOffAndShutoff t -> {
                out.putFloat("pour_taper", t.streamTaper().value());
                out.putBoolean("pour_closed", t.valvesClosed());
            }
        }
    }

    private static Result<PourSubPhase, CodecError> readPourSubPhase(TagReader in) {
        Optional<Integer> subIdOpt = in.getInt("pour_sub_id");
        Optional<Integer> subTickOpt = in.getInt("pour_sub_tick");
        if (subIdOpt.isEmpty()) return Result.err(new CodecError.MissingRequiredField("pour_sub_id"));
        if (subTickOpt.isEmpty()) return Result.err(new CodecError.MissingRequiredField("pour_sub_tick"));
        int subId = subIdOpt.orElseThrow();
        TickCount tick = new TickCount(subTickOpt.orElseThrow());
        return switch (subId) {
            case 0 -> {
                Optional<Float> tip = in.getFloat("pour_tip");
                Optional<Boolean> imp = in.getBoolean("pour_impacted");
                if (tip.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("pour_tip"));
                if (imp.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("pour_impacted"));
                yield Result.ok(new PourSubPhase.ValveOpenAndPour(tick, StreamTipHeight.of(tip.orElseThrow()), imp.orElseThrow()));
            }
            case 1 -> {
                Optional<Float> pitch = in.getFloat("pour_pitch");
                Optional<Float> splash = in.getFloat("pour_splash");
                if (pitch.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("pour_pitch"));
                if (splash.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("pour_splash"));
                yield Result.ok(new PourSubPhase.PoolRiseAndSplash(tick, pitch.orElseThrow(), new NormalizedProgress(splash.orElseThrow())));
            }
            case 2 -> {
                Optional<Float> taper = in.getFloat("pour_taper");
                Optional<Boolean> closed = in.getBoolean("pour_closed");
                if (taper.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("pour_taper"));
                if (closed.isEmpty()) yield Result.err(new CodecError.MissingRequiredField("pour_closed"));
                yield Result.ok(new PourSubPhase.TopOffAndShutoff(tick, new NormalizedProgress(taper.orElseThrow()), closed.orElseThrow()));
            }
            default -> Result.err(new CodecError.UnknownSubPhaseId(subId));
        };
    }

    private static Result<DecodedHeader, CodecError> readHeader(TagReader in) {
        Optional<String> uuidStr = in.getString("player_id");
        Optional<String> mobStr = in.getString("target_mob");
        Optional<Integer> elapsedOpt = in.getInt("elapsed");
        Optional<String> dimOpt = in.getString("dim");
        if (uuidStr.isEmpty()) return Result.err(new CodecError.MissingRequiredField("player_id"));
        if (mobStr.isEmpty()) return Result.err(new CodecError.MissingRequiredField("target_mob"));
        if (elapsedOpt.isEmpty()) return Result.err(new CodecError.MissingRequiredField("elapsed"));
        if (dimOpt.isEmpty()) return Result.err(new CodecError.MissingRequiredField("dim"));
        UUID uuid;
        try {
            uuid = UUID.fromString(uuidStr.orElseThrow());
        } catch (IllegalArgumentException ex) {
            return Result.err(new CodecError.InvalidUuid(uuidStr.orElseThrow()));
        }
        Optional<TargetMobId> mobOpt = TargetMobId.parse(mobStr.orElseThrow());
        if (mobOpt.isEmpty()) {
            return Result.err(new CodecError.InvalidIdentifier("target_mob", mobStr.orElseThrow()));
        }
        Optional<BlockCoord> center = readCoord("center", in);
        Optional<BlockCoord> egg = readCoord("egg", in);
        Optional<BlockCoord> ctrl = readCoord("ctrl", in);
        if (center.isEmpty()) return Result.err(new CodecError.MissingRequiredField("center"));
        if (egg.isEmpty()) return Result.err(new CodecError.MissingRequiredField("egg"));
        if (ctrl.isEmpty()) return Result.err(new CodecError.MissingRequiredField("ctrl"));
        PodRigMount helmet = readMount("helmet", in);
        PodRigMount arm = readMount("arm", in);
        try {
            ChamberAnchor anchor = new ChamberAnchor(
                    dimOpt.orElseThrow(),
                    center.orElseThrow(),
                    egg.orElseThrow(),
                    ctrl.orElseThrow(),
                    helmet,
                    arm
            );
            return Result.ok(new DecodedHeader(uuid, mobOpt.orElseThrow(), anchor, new TickCount(elapsedOpt.orElseThrow())));
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage() == null ? "invalid" : ex.getMessage();
            return Result.err(new CodecError.InvalidFieldRange("header", msg));
        }
    }

    private static Optional<BlockCoord> readCoord(String prefix, TagReader in) {
        Optional<Integer> x = in.getInt(prefix + "_x");
        Optional<Integer> y = in.getInt(prefix + "_y");
        Optional<Integer> z = in.getInt(prefix + "_z");
        if (x.isEmpty() || y.isEmpty() || z.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new BlockCoord(x.orElseThrow(), y.orElseThrow(), z.orElseThrow()));
    }

    private static PodRigMount readMount(String prefix, TagReader in) {
        if (in.getBoolean(prefix + "_present").orElse(false)) {
            Optional<BlockCoord> pos = readCoord(prefix, in);
            if (pos.isPresent()) {
                return new PodRigMount.Present(pos.orElseThrow());
            }
        }
        return PodRigMount.Absent.INSTANCE;
    }

    private static void writeBufferHeader(ByteBuffer buf, UUID playerId, TargetMobId mob, ChamberAnchor anchor, TickCount elapsed) {
        buf.putLong(playerId.getMostSignificantBits());
        buf.putLong(playerId.getLeastSignificantBits());
        writeUtf(buf, mob.value());
        buf.putInt(elapsed.value());
        writeUtf(buf, anchor.dimensionId());
        writeBufferCoord(buf, anchor.centerPos());
        writeBufferCoord(buf, anchor.eggPedestalPos());
        writeBufferCoord(buf, anchor.controllerPos());
        writeBufferMount(buf, anchor.helmetMount());
        writeBufferMount(buf, anchor.armMount());
    }

    private static void writeBufferCoord(ByteBuffer buf, BlockCoord c) {
        buf.putInt(c.x());
        buf.putInt(c.y());
        buf.putInt(c.z());
    }

    private static void writeBufferMount(ByteBuffer buf, PodRigMount mount) {
        switch (mount) {
            case PodRigMount.Absent _ -> buf.put((byte) 0);
            case PodRigMount.Present(var pos) -> {
                buf.put((byte) 1);
                writeBufferCoord(buf, pos);
            }
        }
    }

    private static void writeBufferSubPhase(ByteBuffer buf, PourSubPhase sub) {
        buf.putInt(sub.subPhaseId());
        buf.putInt(sub.phaseTick().value());
        switch (sub) {
            case PourSubPhase.ValveOpenAndPour v -> {
                buf.putFloat(v.streamTipHeight().value());
                buf.put((byte) (v.floorImpacted() ? 1 : 0));
            }
            case PourSubPhase.PoolRiseAndSplash p -> {
                buf.putFloat(p.pourAudioPitch());
                buf.putFloat(p.splashIntensity().value());
            }
            case PourSubPhase.TopOffAndShutoff t -> {
                buf.putFloat(t.streamTaper().value());
                buf.put((byte) (t.valvesClosed() ? 1 : 0));
            }
        }
    }

    private static Result<DecodedHeader, CodecError> readBufferHeader(ByteBuffer buf) {
        if (buf.remaining() < 16) return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        UUID uuid = new UUID(buf.getLong(), buf.getLong());
        Result<String, CodecError> mobRes = readUtf(buf);
        if (mobRes instanceof Result.Err<String, CodecError>(var err)) return Result.err(err);
        String mobStr = ((Result.Ok<String, CodecError>) mobRes).value();
        Optional<TargetMobId> mobOpt = TargetMobId.parse(mobStr);
        if (mobOpt.isEmpty()) return Result.err(new CodecError.InvalidIdentifier("target_mob", mobStr));
        if (buf.remaining() < 4) return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        int elapsedRaw = buf.getInt();
        Result<String, CodecError> dimRes = readUtf(buf);
        if (dimRes instanceof Result.Err<String, CodecError>(var err)) return Result.err(err);
        String dim = ((Result.Ok<String, CodecError>) dimRes).value();
        if (buf.remaining() < 36) return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        BlockCoord center = new BlockCoord(buf.getInt(), buf.getInt(), buf.getInt());
        BlockCoord egg = new BlockCoord(buf.getInt(), buf.getInt(), buf.getInt());
        BlockCoord ctrl = new BlockCoord(buf.getInt(), buf.getInt(), buf.getInt());
        Result<PodRigMount, CodecError> helmetRes = readBufferMount(buf);
        if (helmetRes instanceof Result.Err<PodRigMount, CodecError>(var err)) return Result.err(err);
        Result<PodRigMount, CodecError> armRes = readBufferMount(buf);
        if (armRes instanceof Result.Err<PodRigMount, CodecError>(var err)) return Result.err(err);
        try {
            ChamberAnchor anchor = new ChamberAnchor(
                    dim,
                    center,
                    egg,
                    ctrl,
                    ((Result.Ok<PodRigMount, CodecError>) helmetRes).value(),
                    ((Result.Ok<PodRigMount, CodecError>) armRes).value()
            );
            return Result.ok(new DecodedHeader(uuid, mobOpt.orElseThrow(), anchor, new TickCount(elapsedRaw)));
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage() == null ? "invalid" : ex.getMessage();
            return Result.err(new CodecError.InvalidFieldRange("header", msg));
        }
    }

    private static Result<PodRigMount, CodecError> readBufferMount(ByteBuffer buf) {
        if (buf.remaining() < 1) return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        byte present = buf.get();
        if (present == 0) {
            return Result.ok(PodRigMount.Absent.INSTANCE);
        }
        if (buf.remaining() < 12) return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        return Result.ok(new PodRigMount.Present(new BlockCoord(buf.getInt(), buf.getInt(), buf.getInt())));
    }

    private static Result<PourSubPhase, CodecError> readBufferSubPhase(ByteBuffer buf) {
        if (buf.remaining() < 8) return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        int subId = buf.getInt();
        TickCount tick = new TickCount(buf.getInt());
        return switch (subId) {
            case 0 -> {
                if (buf.remaining() < 5) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                yield Result.ok(new PourSubPhase.ValveOpenAndPour(tick, StreamTipHeight.of(buf.getFloat()), buf.get() != 0));
            }
            case 1 -> {
                if (buf.remaining() < 8) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                yield Result.ok(new PourSubPhase.PoolRiseAndSplash(tick, buf.getFloat(), new NormalizedProgress(buf.getFloat())));
            }
            case 2 -> {
                if (buf.remaining() < 5) yield Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
                yield Result.ok(new PourSubPhase.TopOffAndShutoff(tick, new NormalizedProgress(buf.getFloat()), buf.get() != 0));
            }
            default -> Result.err(new CodecError.UnknownSubPhaseId(subId));
        };
    }

    private static void writeUtf(ByteBuffer buf, String s) {
        byte[] utf = s.getBytes(StandardCharsets.UTF_8);
        buf.putInt(utf.length);
        buf.put(utf);
    }

    private static Result<String, CodecError> readUtf(ByteBuffer buf) {
        if (buf.remaining() < 4) return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        int len = buf.getInt();
        if (len < 0 || len > MAX_STRING_BYTES || len > buf.remaining()) {
            return Result.err(new CodecError.TruncatedBuffer(buf.remaining()));
        }
        byte[] arr = new byte[len];
        buf.get(arr);
        return Result.ok(new String(arr, StandardCharsets.UTF_8));
    }
}
