# BioSplice Morph, Vision & Physics Invariants

Concise technical record of structural morph bugs discovered during in-game mob testing and the type-driven Java 25 ADTs and invariants introduced to eliminate them.

## 1. Supernumerary / Extra-Limb 3D BFS Growth (`ExtraLimbGrowthPlan`)
- **Symptom**: On 8-legged mobs (`spider`, `cave_spider`) and 6-legged mobs (`bee`), all legs popped in simultaneously at 100% length during `LIMBS` instead of growing outward from the torso during `BODY_FEATURES`.
- **Root Causes**:
  1. `MorphProportionMath.hasBodyFeaturesForSpecies` explicitly returned `false` for `"spider"` and `"cave_spider"`, skipping `BODY_FEATURES` altogether.
  2. `TargetProportions.hasBodyFeatures()` only checked `hasWingParts || hasTailParts`, ignoring `legPartCount > 4`.
  3. `ClientMobModelMorpher.emitSwappedMobPass` rendered every `PartRegion.LEGS` cube via `cube.compile(...)` gated only by `limbsAlpha`.
- **ADT & Fix** (`dev.biosplice.morph.ExtraLimbGrowthPlan`, `MorphProportionMath`, `FeatureGrowth`, `BodySwapPlan`, `StageCommentary`, `ClientMobModelMorpher`):
  - `LimbSlotRole` (`PrimaryLimb | SupernumeraryLimb(pairIndex, totalExtraPairs)`): classifies `middle_front`, `middle_hind`/`middle_back`, generic `middle`/`mid` legs (including Bee's `middle_legs`), and numbered extra legs (`leg_3+` sided / `leg_5+` unsided) as supernumerary.
  - `GrowthStage` (`Hidden | GrowingBfs(UnitInterval) | Complete`): keeps supernumerary legs hidden during `LIMBS`, then drives outward 3D BFS texture spread via `BfsFeatureTextureCache` (`|extra_limbs`) with `compileClippedCube` fallback across staggered `PairWindow` slices during `BODY_FEATURES`.
  - `PrimaryLimbReveal` (`NormalSwap | OutwardClip(UnitInterval, ClipDirection)`): clips horizontal primary arthropod legs outward along `NEG_X` (right) / `POS_X` (left) during `LIMBS` so even the 4 base legs grow smoothly from the torso.
  - `TargetProportions.hasExtraLimbs()` (`legPartCount > 4`, promoting explicit middle-leg models like Bee to `>= 6`) feeds `hasBodyFeatures()`, and `StageCommentary` emits `"Growing extra limbs on ..."` during `BODY_FEATURES`.

## 2. Horizontal-Spine Head-to-Neck Welding (`PlayerModelMixin` + `headSocketAlignProgress`)
- **Symptom**: On horizontal-spine mobs (`dolphin`, `turtle`, `phantom`, `spider`, quadrupeds), the player's head visibly detached ("head cut") from the torso during `TORSO` infusion.
- **Root Cause**:
  1. `PlayerModelMixin` shifted `self.body` by `(dx, dy, dz)` to align with `targetTorso`, but only propagated `(dx, dy, dz)` to `self.head` when `!targetProps.hasSwappableHead()`.
  2. For mobs with `hasSwappableHead() == true`, `headAlignProgress(hasSpineTilt=true, spineP=1.0, ...)` already returned `1.0f` before `TORSO` finished, pulling `self.head` to `targetHead` while `self.body` was still deforming at a different position.
  3. Non-quadruped horizontal flyers (`phantom`) missed horizontal-spine counter-pitch (`-76° * spineP`).
- **Fix** (`MorphProportionMath.headSocketAlignProgress`, `PlayerModelMixin`):
  - `self.head` and `self.hat` now **always** inherit `self.body`'s `(dx, dy, dz)` translation so the head stays welded to the player's neck throughout `TORSO` deformation.
  - `headSocketAlignProgress(torsoProgress, headProgress, hasSwappableTorso)` holds `0.0` until `torsoProgress >= 0.80f` (when the player torso swaps into the mob torso) or `headProgress > 0`, smoothly seating `self.head` into `targetHead` with zero mid-torso detachment.
  - Counter-pitch gates on `ClientMorphState.hasHorizontalSpineTarget() && spineP > 0.02f`.

## 3. Pivot-Anchored Tail BFS Clip Direction (`MorphProportionMath.pickTailClipDirection`)
- **Symptom**: Guardian `tail0..tail2` grew top-to-bottom (`POS_Y`/`NEG_Y`) instead of outward from the torso along `+Z`.
- **Root Cause**: The tail cubes had a slightly larger centered `Y` span than their `+Z` offset, causing naive span comparison to pick `Y`.
- **Fix**: Score each axis by `Math.min(|c|, span * 0.5f) + span * 0.1f` so pivot-anchored cubes extending asymmetrically from `0` always grow outward from their torso joint.

## 4. First-Person Vision Remapping (`VisionRemapSequence`)
- **Symptom**: Turning into mobs with custom optical shaders (Creeper green, Spider 6-eye compound vision, Enderman inverted) snapped abruptly from human vision to mob vision at `MORPHED`.
- **ADT & Fix** (`dev.biosplice.morph.VisionRemapSequence`, `ClientMorphState`, `GameRendererMixin`, `BioSpliceHudOverlay`):
  - `VisionPhase` (`Inactive | ClosingEyes | NoVision | ReopeningTargetVision | TargetVisionActive`) runs in first-person during `TransformStage.HEAD` (respecting `enableVisionTransitions` and Comfort preset; inactive in third-person):
    1. `ClosingEyes` (`0.02..0.42`): 3 realistic feathered-eyelid blinks growing progressively darker and blurrier while `shaderSource() == HUMAN`.
    2. `NoVision` (`0.42..0.58`): complete pitch-black blackout; at `0.50`, `shaderSource()` flips silently to `TARGET_MOB` so `GameRendererMixin` loads Minecraft's entity post-effect shader (`ClientMobTextureCache.getPreviewEntity(...)` pre-morph, `PlayerShape.getCurrentShape(...)` post-morph) invisibly under blackout.
    3. `ReopeningTargetVision` (`0.58..0.98`): 3 mirror blinks clearing from dark, blurry target-tinted vision (`CREEPER_GREEN`, `SPIDER_COMPOUND`, `ENDERMAN_VOID`, `AQUATIC_CYAN`, `THERMAL_AMBER`, `NOCTURNAL_VIOLET`) into crisp target mob vision.
    4. `TargetVisionActive` (`>= 0.98` through `HEAD_FEATURES`, `NEURAL_LOCK`, `STABILIZING`, `MORPHED`): maintains continuous target vision with zero flicker.

## 5. Squid 3D Swim Physics & Short-Mob Chamber Camera
- **Squid / Glow Squid Swim (`SquidSwimPhysics`, `PlayerSquidSwimMixin`, `BioSpliceClient`)**: Walkers' `SquidEntityUpdater` overrides player velocity. Register a no-op `EntityUpdaters` override via `BuiltInRegistries.ENTITY_TYPE.getOptional(...)` (no static `EntityType.SQUID` in MC 26.3) and apply 3D look-vector propulsion in `PlayerSquidSwimMixin`.
- **Chamber Camera (`CameraMixin`)**: Allow third-person free elevation (`viewPitch` up to `65°`) with look target anchored to `visualHeight` so short/aquatic mobs (`squid`, `turtle`) can be viewed clearly from above.

## 6. Torso Envelope Parity & Stateful Infusion (`TorsoEnvelopePlan`)
- **Symptom**: On wide/flat mobs (Turtle `19x20x6` shell at `norm = 4.2`, Spider, Sniffer, Ravager), a giant translucent mob shell popped in around `57%` of `TORSO` while the player's own torso stopped growing at less than half the shell's width.
- **Root Cause**: Two disconnected formulas existed for the same geometry:
  1. `MorphProportionMath.computeProportions` hard-clamped `tx/ty/tz` at `4.20f / 4.20f / 6.20f` (and `2.50f` vertical `ty`), whereas `ClientMobModelMorpher` rendered the mob's actual torso at unclamped `norm` (making Turtle `9.98x` wide and `7.00x` long).
  2. `preSwapTorsoBlend` started fading the mob torso in at `0.56f` before the player torso finished expanding.
- **ADT & Fix** (`dev.biosplice.morph.TorsoEnvelopePlan`, `MorphProportionMath`, `PlayerModelMixin`, `ClientMobModelMorpher`):
  - `EnvelopeScaleTarget.matchMobTorso(effectiveTorso, norm, horizontalOrientation)` computes exact parity ratios in `[0.25f, 14.0f]` so the player's torso reaches 100% of the rendered mob torso envelope for any aspect ratio (zero species hardcoding).
  - `InfusionPhase` (`Intact | GrowingOutward | CrossfadingMatched | Replaced`) is shared by both `PlayerModelMixin` and `ClientMobModelMorpher`: `mobTorsoAlpha == 0` throughout `GrowingOutward` (`0.01..0.78`), and `CrossfadingMatched` (`0.78..0.98`) only begins once `playerScaleProgress == 1.0` and `playerAlignProgress == 1.0`.

## 7. Quadruped & Lateral Flipper Handcuffs (`RestraintAnchorMapper`)
- **Symptom**: On 4-legged mobs with empty `armParts` and lateral flippers (`turtle`, `spider`), the upper handcuffs stayed at the player's old vertical wrist positions hanging underneath the flippers.
- **Root Cause**: `RestraintAnchorMapper.measureFromParts` left `rightUpper`/`leftUpper` as `null` when `armParts` was empty, and `toRawAnchor` hardcoded `CuffOrientation.VERTICAL_Y` at `maxY` for all `LEGS`.
- **Fix**: `splitFrontAndHindPairs(legParts)` maps front limbs to `rightUpper`/`leftUpper` and hind legs to `rightLower`/`leftLower` (ignoring supernumerary middle legs). Any limb whose dominant axis is horizontal lateral `X` (`sizeX > max(sizeY, sizeZ) * 1.35f`) anchors at `centerY` near the outer tip with `CuffOrientation.HORIZONTAL_X` and cross-section `halfSpan` from `max(sizeY, sizeZ)`.
