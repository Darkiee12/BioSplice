---
name: biosplice-morph-and-compat
description: Work on BioSplice Transformation Pod animations, partial morph rendering, quadruped spine tilt, Cobblemon compatibility, and morphed-player gear recovery.
---

# BioSplice Morphing, Rendering & Mod Compat

## Transformation Pod Visual Smoothness

- Files: `src/client/java/dev/biosplice/client/ClientMobModelMorpher.java`, `src/client/java/dev/biosplice/client/BioSpliceMorphLayer.java`, `src/client/java/dev/biosplice/client/MobMorphRigLayer.java`, `src/main/java/dev/biosplice/morph/MorphTopology.java`, `src/main/java/dev/biosplice/morph/TopologyMorphPolicy.java`, `src/main/java/dev/biosplice/morph/BodySwapPlan.java`, `src/main/java/dev/biosplice/morph/CubeMorphGeometry.java`, `src/main/java/dev/biosplice/morph/RestraintRigKinematics.java`, `src/main/java/dev/biosplice/morph/RestraintAnchorMapper.java`.
- **Single policy source of truth (`MorphTopology` + `TopologyMorphPolicy`)**:
  - Derive `MorphTopology` (`LimbLayout`, `BodyAxis`, `HeadCoupling`, sealed `CoreRenderMode`: `ModelParts | ProceduralCube(CubeMobKind)`) from core-filtered model bounds (`MorphProportionMath.isCoreAnatomyPart` strips `WINGS`, `TAIL`, `HEAD_APPENDAGE`, and orbiting rods `part0..N`/`rod*` *before* axis/scale derivation). `FUSED_INTO_TORSO` requires explicit confirmation (`forceFusedBody` or `validProps && !hasHeadParts && hasTorsoParts`), defaulting to `SEPARATE_HEAD` on opaque modded rigs.
  - Route both `BioSpliceMorphLayer` and `MobMorphRigLayer` through `ClientMorphState.targetMorphPolicy()` for `isProceduralCube()`, `resolveHelmetExtend(...)`, and `resolveTorsoCuffAxis(...)` so `STABILIZING` never drifts out of sync.
- **Never hard-snap** the mob torso or limbs at the end of a pixel-infusion stage; blend torso emergence with alpha (`0.52 -> 0.92`) + center-pivoted scale (`0.78 -> 1.0`). Present limbs resize during `LIMBS` (`limbGeometryProgress`: `0.15f..0.95f`), and `TargetModelTrackingMapper` pins cuffs to player wrists until `limbAnchorTrackProgress` (`0.72f..0.96f`, aligned with `SWAP_START = 0.84f`).
- **Fused-body / headless dissolve & Bee rigs**:
  - Gate `torsoSmoothEligible` on `BodySwapPlan.allowsPreHeadTorsoBlend()` (not `torso() instanceof MergingIntoCore/Merged`, which live on `head()`), preventing ghost bodies overlapping during `TORSO`.
  - Headless (`FUSED_INTO_TORSO`) mobs spread skin **crown-down** (`DirectionalSkinMath`, keyed in `DirectionalMorphSkinCache`), clip the player head crown-to-neck (`24%..58%` via `submitWipedPlayerHead`), retract non-cube helmets on the final ~25% slice via `resolveHelmetExtend(...)` in both `BioSpliceMorphLayer` and `MobMorphRigLayer`, and swap in the mob torso (`58%..98%`). In MC 26.3, draw outer-layer sleeves/pants/hat as children of their parent `ModelPart` so they clip with it.
  - Split centered flat leg-bars (e.g., `AdultBeeModel`) into symmetric left/right anchors in `RestraintAnchorMapper` and `MobMorphRigLayer` (via `RestraintRigKinematics.classifyRigLimbSlot`, restricting cuffs to `ARMS_WINGS`/`LEGS`, excluding `wing`/`fin`/`flipper`, and keeping non-core appendages out of `bodyBounds`), capping flat-plane cuff thickness (`<= 0.26f`).
  - Rotate horizontal-torso capture collars `90°` around X (`RestraintRigKinematics.CuffAxis.HORIZONTAL_Z`) whenever `hasSpineTilt && spineP > 0.45f`, non-cube `torsoZ > torsoY * 1.15f`, or `finalQuadruped` in `MobMorphRigLayer`.
- **Upper-body-only & tilted-arm models (Vex, Allay)**:
  - Normalize legless armed models (`hasTorsoParts && hasArmOrWingParts && !hasLegParts`) to `PLAYER_UPPER_BODY_HEIGHT` (`1.25f`) anchored at `PLAYER_WAIST_Y` (`0.75f`) via `MorphProportionMath.resolveNormalization(...)` (`ModelNormalization`); keep standing bipeds/quadrupeds/limbless on `2.0f` / `1.50f`.
  - Clamp tilted-arm cross-section (`sizeZ > 0.03f ? Math.min(sizeX, sizeZ) : sizeX`) and place wrist cuffs at wrist tips (`toRawAnchor`) so diagonal AABBs do not inflate `armX` or cuffs.
- **Cube, limbless & baby scaling**:
  - Gate cube geometry on `CubeMorphGeometry.evaluate(torsoP, headP, ticks)` (`Hidden` while `torsoP <= 0.02f`), hide player torso at `torsoP >= 0.72f`, keep `faceAlpha = 0` until `HEAD` (`0.25f..0.80f`), and wrap the helmet via `CubeMorphGeometry.resolveHelmetBox(...)` with baby-safe clamps (`halfW`/`halfH >= 0.09f`, `rim >= 0.022f`, `corner >= 0.014f`).
  - Scale limbless/cube torso cuffs proportionally with `babyScale` via `RestraintRigKinematics.computeLimblessTorsoCuffDimensions` and `computeCubeCoreCuffDimensions`.

## Quadruped Spine Tilt, Walkers & Cobblemon Compat

- Files: `src/main/java/dev/biosplice/compat/cobblemon/CobblemonCompatAdapter.java`, `src/main/java/dev/biosplice/compat/WalkAnimationSync.java`, `src/main/java/dev/biosplice/compat/MobCompatRegistry.java`, `src/client/java/dev/biosplice/client/mixin/EntityRendererMixin.java`, `src/main/java/dev/biosplice/morph/MorphProportionMath.java`.
- Cobblemon is integrated via soft reflection (no hard compile dependency); log reflection failures once at `WARN` (`warnOnce`), never swallow silently.
- Keep **both** quadruped safeguards intact: explicit `QUADRUPED_POKEMON` set in `CobblemonCompatAdapter` and hitbox width/height fallback threshold at `1.05f` (do not raise back to `1.35f`).
- **WalkAnimationState parity**: Copy raw `speedOld`/`speed`/`position`/`positionScale` via `WalkAnimationSync` (`CopyRaw | AdvanceFallback | KeepCurrent`) so MC interpolates `position(pt)` once—never write pre-interpolated `position(pt)` into `shape.walkAnimation.position`. Gate stalled-speed fallback to once per tick (`newTick`) and scale baby `positionScale` to `3.0f`.
- **Walkers 8.4.0 lazy `createRenderState`**: Walkers' `PlayerEntityRendererMixin` calls `createRenderState(shape, 1.0f)` lazily inside `AvatarRenderer.submit(...)`. `EntityRendererMixin` must restore real `partialTicks` and run `ClientMorphState.ensureClientShapeSynced(mc, owner, effectivePt)` right before `createRenderState`; keep tick-boundary sync calls at `0.0f`.
- **Cobblemon delegate hygiene**: Initialize `PokemonClientDelegate` if `getCurrentEntity() == null`; set `partialTicks = 0.0f` before advancing once per `sourcePlayer.tickCount`; prefer `PosableState.incrementAge(entity)` over `delegate.tick` (avoids `playWildShinySounds`/`sendRidingChanges`); clear stuck/expired `PrimaryAnimation` entries; then apply clamped `pt`. Do not call `onSyncedDataUpdated` redundantly after `SynchedEntityData.set`.
- Verify proportion/pose/animation changes against `MorphProportionMathTest`, `MorphTopologyTest`, `CubeAndLimblessMorphTest`, `FusedHeadDissolveTest`, `TransformProgressEngineTest`, and `CobblemonMorphAndMotionTest`.

## Attached Mob Gear & Emergency Recovery

- Files: `src/main/java/dev/biosplice/command/BioSpliceCommands.java`, `src/main/java/dev/biosplice/morph/MorphInteractionManager.java`.
- Players transformed into mobs with player-attached gear (wolf armor, horse armor, saddles, saddlebags) should **not** get a casual self-remove keybind (it reduces gameplay fun).
- Emergency recovery is handled via `/biosplice stripgear [targets]`. Preserve this command when changing morph gear attachment logic.

## Type-Driven & Zero-Comment Standard

- Zero `//` or `/* */` comments anywhere in Java source files.
- Model morph stages, gear slots, and compat results with Java 25 `enum`, `record`, and `sealed interface` types plus exhaustive `switch` expressions.
- Keep pure math and state-machine logic decoupled from Minecraft runtime singletons so `src/test/java/dev/biosplice/` runs fast in JUnit 5.
