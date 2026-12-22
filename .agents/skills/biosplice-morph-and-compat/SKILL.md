---
name: biosplice-morph-and-compat
description: Work on BioSplice Transformation Pod animations, partial morph rendering, quadruped spine tilt, Cobblemon compatibility, and morphed-player gear recovery.
---

# BioSplice Morphing, Rendering & Mod Compat

## Transformation Pod Visual Smoothness

- Files: `src/client/java/dev/biosplice/client/ClientMobModelMorpher.java`, `src/client/java/dev/biosplice/client/BioSpliceMorphLayer.java`, `src/client/java/dev/biosplice/client/MobMorphRigLayer.java`, `src/client/java/dev/biosplice/client/mixin/PlayerModelMixin.java`, `src/client/java/dev/biosplice/client/mixin/GameRendererMixin.java`, `src/client/java/dev/biosplice/client/mixin/CameraMixin.java`, `src/client/java/dev/biosplice/client/BioSpliceHudOverlay.java`, `src/main/java/dev/biosplice/morph/MorphTopology.java`, `src/main/java/dev/biosplice/morph/TopologyMorphPolicy.java`, `src/main/java/dev/biosplice/morph/BodySwapPlan.java`, `src/main/java/dev/biosplice/morph/ExtraLimbGrowthPlan.java`, `src/main/java/dev/biosplice/morph/VisionRemapSequence.java`, `src/main/java/dev/biosplice/morph/CubeMorphGeometry.java`, `src/main/java/dev/biosplice/morph/RestraintRigKinematics.java`, `src/main/java/dev/biosplice/morph/RestraintAnchorMapper.java`.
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
- **Torso envelope parity & stateful infusion (`TorsoEnvelopePlan`)**:
  - Never clamp `TargetProportions.torsoX/Y/Z` at an arbitrary `4.20f`/`2.50f` ceiling while `ClientMobModelMorpher` renders the mob torso at unclamped `norm`—wide/flat mobs (Turtle `19x20x6` at `norm=4.2` -> `9.98x` wide, Spider, Sniffer, Ravager) will stop growing halfway and leave a giant gap. Compute `torsoX/Y/Z` via `TorsoEnvelopePlan.EnvelopeScaleTarget.matchMobTorso(effectiveTorso, norm, horizontalOrientation)` (`[0.25f, 14.0f]`).
  - Drive both `PlayerModelMixin` (`playerScaleProgress()`, `playerAlignProgress()`) and `ClientMobModelMorpher` (`mobTorsoAlpha()`, `mobTorsoShellScale()`) from the same `TorsoEnvelopePlan.InfusionPhase` (`Intact | GrowingOutward | CrossfadingMatched | Replaced`): during `GrowingOutward` (`0.01..0.78`), `mobTorsoAlpha == 0` so no translucent shell pops in early while the player torso expands uniformly to 100% of the target hitbox; only after full expansion does `CrossfadingMatched` (`0.78..0.98`) crossfade the matched mob torso in.
- **Quadruped / lateral flipper handcuffs (`RestraintAnchorMapper`)**:
  - When `armParts` is empty and `legParts.size() >= 4`, `splitFrontAndHindPairs(legParts)` maps front legs/flippers to `rightUpper`/`leftUpper` and hind legs to `rightLower`/`leftLower` (skipping supernumerary middle legs) so upper handcuffs track front limbs instead of hanging at the player's old wrists.
  - Any limb whose dominant axis is horizontal lateral `X` (`sizeX > max(sizeY, sizeZ) * 1.35f`, e.g., Turtle flippers, Spider legs) anchors at `centerY` near the outer tip with `CuffOrientation.HORIZONTAL_X` and cross-section `halfSpan` from `max(sizeY, sizeZ)`.
- **Supernumerary / extra-limb 3D BFS growth (`ExtraLimbGrowthPlan`)**:
  - Model >4-legged arthropods (Spider, Cave Spider, Bee `middle_legs`, modded numbered extra legs) via `LimbSlotRole` (`PrimaryLimb | SupernumeraryLimb(pairIndex, totalExtraPairs)`), `GrowthStage` (`Hidden | GrowingBfs | Complete`), and `PrimaryLimbReveal` (`NormalSwap | OutwardClip`).
  - `TargetProportions.hasExtraLimbs()` (`legPartCount > 4`, promoting explicit middle-leg models like Bee to `>= 6`) feeds `hasBodyFeatures()`, and `hasBodyFeaturesForSpecies` must NOT exclude `spider`/`cave_spider`.
  - Supernumerary legs remain hidden during `LIMBS` and grow outward from the torso (`NEG_X` right / `POS_X` left) via `BfsFeatureTextureCache` (`|extra_limbs`) with `compileClippedCube` fallback across staggered `PairWindow` slices during `BODY_FEATURES`; horizontal primary arthropod legs clip outward during `LIMBS` so they never pop in at full width.
- **Horizontal-spine head-to-neck welding (`PlayerModelMixin` + `headSocketAlignProgress`)**:
  - During `TORSO` infusion on horizontal-spine mobs (Dolphin, Turtle, Phantom, Spider, Bee, quadrupeds), `self.head` and `self.hat` must ALWAYS inherit `self.body`'s `(dx, dy, dz)` translation while the player's torso is still visible, and only glide into `targetHead` via `MorphProportionMath.headSocketAlignProgress(torsoP, headP, hasSwappableTorso)` once `torsoP >= 0.80f` or `headP > 0`.
  - Drive horizontal-spine counter-pitch (`-76° * spineP`) from `ClientMorphState.hasHorizontalSpineTarget() && spineP > 0.02f` (not quadruped-only) so horizontal flyers like Phantom never detach their head.
- **Pivot-anchored tail BFS clip direction (`MorphProportionMath.pickTailClipDirection`)**:
  - Score each axis with `Math.min(|c|, span * 0.5f)` + `span * 0.1f` so pivot-anchored tail segments (e.g., Guardian `tail0..tail2` extending along `+Z` from `z = 0`) grow outward from the torso instead of clipping top-to-bottom along a wider centered `Y` span.
- **First-person sensory & vision remapping (`VisionRemapSequence` + `GameRendererMixin` + `BioSpliceHudOverlay`)**:
  - During first-person `TransformStage.HEAD` (when `enableVisionTransitions` and not Comfort preset), `VisionRemapSequence.VisionPhase` (`Inactive | ClosingEyes | NoVision | ReopeningTargetVision | TargetVisionActive`) drives 3 progressive dark/blurry feathered-eyelid blinks closing on `HUMAN` vision (`0.02..0.42`), pitch-black `NoVision` (`0.42..0.58`) that silently flips `shaderSource()` to `TARGET_MOB` at `0.50`, and 3 mirror blinks reopening through blurry target-tinted vision (`CREEPER_GREEN`, `SPIDER_COMPOUND`, `ENDERMAN_VOID`, etc.) to clear target vision (`0.58..0.98`).
  - `GameRendererMixin` returns `PlayerShape.getCurrentShape(player)` when morphed or `ClientMobTextureCache.getPreviewEntity(...)` during `HEAD >= 0.50`..`STABILIZING`, so vanilla Creeper/Spider/Enderman shaders swap invisibly under blackout.
- **Squid 3D swim physics & short-mob chamber camera (`SquidSwimPhysics`, `PlayerSquidSwimMixin`, `CameraMixin`)**:
  - Override Walkers' `EntityUpdaters` for `squid`/`glow_squid` with a no-op via `BuiltInRegistries.ENTITY_TYPE.getOptional(...)` (no static `EntityType.SQUID` field in MC 26.3) and apply 3D look-vector propulsion via `SquidSwimPhysics`.
  - In `CameraMixin`, permit free third-person elevation (`viewPitch` up to `65°`) anchored to `visualHeight` so short/aquatic mobs (Squid, Turtle) stay observable from above.

## Quadruped Spine Tilt, Walkers & Cobblemon Compat

- Files: `src/main/java/dev/biosplice/compat/cobblemon/CobblemonCompatAdapter.java`, `src/main/java/dev/biosplice/compat/WalkAnimationSync.java`, `src/main/java/dev/biosplice/compat/MobCompatRegistry.java`, `src/client/java/dev/biosplice/client/mixin/EntityRendererMixin.java`, `src/main/java/dev/biosplice/morph/MorphProportionMath.java`.
- Cobblemon is integrated via soft reflection (no hard compile dependency); log reflection failures once at `WARN` (`warnOnce`), never swallow silently.
- Keep **both** quadruped safeguards intact: explicit `QUADRUPED_POKEMON` set in `CobblemonCompatAdapter` and hitbox width/height fallback threshold at `1.05f` (do not raise back to `1.35f`).
- **WalkAnimationState parity**: Copy raw `speedOld`/`speed`/`position`/`positionScale` via `WalkAnimationSync` (`CopyRaw | AdvanceFallback | KeepCurrent`) so MC interpolates `position(pt)` once—never write pre-interpolated `position(pt)` into `shape.walkAnimation.position`. Gate stalled-speed fallback to once per tick (`newTick`) and scale baby `positionScale` to `3.0f`.
- **Walkers 8.4.0 lazy `createRenderState`**: Walkers' `PlayerEntityRendererMixin` calls `createRenderState(shape, 1.0f)` lazily inside `AvatarRenderer.submit(...)`. `EntityRendererMixin` must restore real `partialTicks` and run `ClientMorphState.ensureClientShapeSynced(mc, owner, effectivePt)` right before `createRenderState`; keep tick-boundary sync calls at `0.0f`.
- **Cobblemon delegate hygiene**: Initialize `PokemonClientDelegate` if `getCurrentEntity() == null`; set `partialTicks = 0.0f` before advancing once per `sourcePlayer.tickCount`; prefer `PosableState.incrementAge(entity)` over `delegate.tick` (avoids `playWildShinySounds`/`sendRidingChanges`); clear stuck/expired `PrimaryAnimation` entries; then apply clamped `pt`. Do not call `onSyncedDataUpdated` redundantly after `SynchedEntityData.set`.
- Verify proportion/pose/animation changes against `MorphProportionMathTest`, `MorphTopologyTest`, `CubeAndLimblessMorphTest`, `FusedHeadDissolveTest`, `TransformProgressEngineTest`, `CobblemonMorphAndMotionTest`, `SquidSwimPhysicsTest`, and `ExtraLimbAndVisionRemapTest`.

## NoFigura Avatar Interop & Pod Staging

- Files: `src/main/java/dev/biosplice/domain/rig/FiguraNodeRole.java`, `src/main/java/dev/biosplice/domain/rig/FiguraStagedAnimationPlan.java`, `src/main/java/dev/biosplice/domain/tx/AvatarProbeStateMachine.java`, `src/client/java/dev/biosplice/client/compat/figura/FiguraRigProfileExtractor.java`, `src/client/java/dev/biosplice/client/compat/figura/FiguraAvatarRuntimePort.java`, `src/client/java/dev/biosplice/client/compat/figura/ClientAvatarMorphController.java`, `src/client/java/dev/biosplice/client/mixin/PlayerModelMixin.java`, `src/client/java/dev/biosplice/client/mixin/AvatarRendererMixin.java`.
- **Zero premature limb/shoe pop-in**: Classify shoe/boot/sock/calf/knee/glove/wrist/cuff/sleeve tokens into `CoreRegion` in `FiguraNodeRole`, and in `FiguraRigProfileExtractor` assign any mesh-bearing node still classified as `Container` via `inferRegionFromBounds` (so only empty grouping nodes stay `Container`).
- **Mutual-exclusion limb/head handoff**: In `FiguraStagedAnimationPlan.evaluateCrossfade`, keep Figura core parts `Hidden` until `swapFactor >= MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD` (`0.35f`, the exact threshold where `evaluateVanillaHiddenMask` hides vanilla limbs), then remap emergence (`0.88f -> 1.0f` scale) so vanilla limbs finish pixel-painting and scaling with zero dual-limb overlap.
- **No mob-socket head/torso drop**: Figura `Head`/`Body` mimic parts are pivot-local and inherit `PlayerModel` pivots directly. Keep `TargetProportions` head/torso centers at vanilla pivot defaults (`-0.25f` / `0.375f`) in `FiguraRigProfileExtractor` and skip mob-socket `body`/`head` translation offsets in `PlayerModelMixin` when `ClientAvatarMorphController.isCustomAvatarActive(...)`.
- **Outer skin layer suppression**: Force `showHat`, `showJacket`, `showLeftSleeve`, `showRightSleeve`, `showLeftPants`, `showRightPants`, `showCape`, and `showExtraEars` off in `AvatarRendererMixin` whenever a custom Figura avatar is active (including late `STABILIZING` and `MORPHED`), and enforce `effectiveStripOuter = stripOuterLayers || atomicRevealed || !effectiveHidden.isEmpty()` in `AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate`. Restore outer layers only when returning to a non-Figura player.
- Verify against `FiguraStagedAnimationTest` and `FiguraAvatarDomainTest`.

## Bee Morph Ecology & Shared Hive Capacity

- Files: `src/main/java/dev/biosplice/morph/HiveKind.java`, `src/main/java/dev/biosplice/morph/HiveOccupancy.java`, `src/main/java/dev/biosplice/morph/BeeStingState.java`, `src/main/java/dev/biosplice/mixin/BeehiveBlockEntityMixin.java`, `src/main/java/dev/biosplice/morph/MorphEcologyHandler.java`.
- Model hive type with `HiveKind` (`BeeNest | Beehive | Custom`) and shared occupancy with `HiveOccupancy`; hook `BeehiveBlockEntity.isFull()` and `addOccupant(Bee)` via `BeehiveBlockEntityMixin` so transformed players and vanilla bees share the 3-slot cap.
- Display hive-specific shelter messages (`Sheltered in a bee nest (x/3)` vs `Sheltered in a beehive (x/3)`) instead of a generic label, and apply difficulty-scaled melee poison + stinger count + `SoundEvents.BEE_STING` via `BeeStingState`.

## Attached Mob Gear & Emergency Recovery

- Files: `src/main/java/dev/biosplice/command/BioSpliceCommands.java`, `src/main/java/dev/biosplice/morph/MorphInteractionManager.java`.
- Players transformed into mobs with player-attached gear (wolf armor, horse armor, saddles, saddlebags) should **not** get a casual self-remove keybind (it reduces gameplay fun).
- Emergency recovery is handled via `/biosplice stripgear [targets]`. Preserve this command when changing morph gear attachment logic.

## Type-Driven & Zero-Comment Standard

- Zero `//` or `/* */` comments anywhere in Java source files.
- Model morph stages, gear slots, lookups (`ClientMorphState.PlayerShapeLookup`, `MobMorphLookup`, `GlobalBioLinkValidator.NodeSlot`), and compat results with Java 25 `enum`, `record`, and `sealed interface` types plus exhaustive `switch` expressions.
- Use `WorldAudio.play(...)` instead of `level.playSound(null, ...)`, use Java 25 `instanceof` pattern matching over `== null`/`!= null` for internal checks, and restrict explicit `null` handling strictly to external boundaries (Minecraft/Fabric/Walkers/Cobblemon/Figura reflection, NBT/Codecs, and packet serialization/deserialization).
- Keep pure math and state-machine logic decoupled from Minecraft runtime singletons so `src/test/java/dev/biosplice/` runs fast in JUnit 5.
