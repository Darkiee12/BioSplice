package dev.biosplice.domain.eggchamber;

import java.util.Objects;
import java.util.UUID;

public sealed interface ChamberEffect permits
        ChamberEffect.SealAirlocks,
        ChamberEffect.ReleaseAirlocks,
        ChamberEffect.LockPlayerAtCenter,
        ChamberEffect.SetCameraBlend,
        ChamberEffect.RestoreCamera,
        ChamberEffect.HidePlayerEntity,
        ChamberEffect.UnhidePlayerEntity,
        ChamberEffect.SyncHiddenPlayerToEgg,
        ChamberEffect.PlaceEggShellBlock,
        ChamberEffect.RemoveEggShellBlock,
        ChamberEffect.PlaySound,
        ChamberEffect.SpawnParticleBurst,
        ChamberEffect.ResetPodController,
        ChamberEffect.RevealTransformedBabyPlayer,
        ChamberEffect.BroadcastState,
        ChamberEffect.NotifyAbort {

    record SealAirlocks(ChamberAnchor anchor) implements ChamberEffect {
        public SealAirlocks {
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    record ReleaseAirlocks(ChamberAnchor anchor) implements ChamberEffect {
        public ReleaseAirlocks {
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    record LockPlayerAtCenter(UUID playerId, ChamberAnchor anchor) implements ChamberEffect {
        public LockPlayerAtCenter {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    record SetCameraBlend(UUID playerId, CameraBlend blend) implements ChamberEffect {
        public SetCameraBlend {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(blend, "blend");
        }
    }

    record RestoreCamera(UUID playerId) implements ChamberEffect {
        public RestoreCamera {
            Objects.requireNonNull(playerId, "playerId");
        }
    }

    record HidePlayerEntity(UUID playerId) implements ChamberEffect {
        public HidePlayerEntity {
            Objects.requireNonNull(playerId, "playerId");
        }
    }

    record UnhidePlayerEntity(UUID playerId) implements ChamberEffect {
        public UnhidePlayerEntity {
            Objects.requireNonNull(playerId, "playerId");
        }
    }

    record SyncHiddenPlayerToEgg(UUID playerId, ChamberAnchor anchor) implements ChamberEffect {
        public SyncHiddenPlayerToEgg {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    record PlaceEggShellBlock(ChamberAnchor anchor, TargetMobId targetMob) implements ChamberEffect {
        public PlaceEggShellBlock {
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(targetMob, "targetMob");
        }
    }

    record RemoveEggShellBlock(ChamberAnchor anchor) implements ChamberEffect {
        public RemoveEggShellBlock {
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    record PlaySound(BlockCoord position, ChamberSoundId sound, float volume, float pitch) implements ChamberEffect {
        public PlaySound {
            Objects.requireNonNull(position, "position");
            Objects.requireNonNull(sound, "sound");
            if (!Float.isFinite(volume) || volume < 0.0f) {
                throw new IllegalArgumentException("Invalid volume: " + volume);
            }
            if (!Float.isFinite(pitch) || pitch <= 0.0f) {
                throw new IllegalArgumentException("Invalid pitch: " + pitch);
            }
        }
    }

    record SpawnParticleBurst(BlockCoord position, ChamberParticleKind kind, int count) implements ChamberEffect {
        public SpawnParticleBurst {
            Objects.requireNonNull(position, "position");
            Objects.requireNonNull(kind, "kind");
            if (count <= 0) {
                throw new IllegalArgumentException("count must be > 0: " + count);
            }
        }
    }

    record ResetPodController(ChamberAnchor anchor) implements ChamberEffect {
        public ResetPodController {
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    record RevealTransformedBabyPlayer(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor
    ) implements ChamberEffect {
        public RevealTransformedBabyPlayer {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    record BroadcastState(UUID playerId, TransformationState state) implements ChamberEffect {
        public BroadcastState {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(state, "state");
        }
    }

    record NotifyAbort(UUID playerId, AbortReason reason) implements ChamberEffect {
        public NotifyAbort {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(reason, "reason");
        }
    }
}
