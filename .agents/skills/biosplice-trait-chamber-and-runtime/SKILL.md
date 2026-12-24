---
name: biosplice-trait-chamber-and-runtime
description: Authoritative invariants for BioSplice's stateful Trait Chamber (TraitChamberState, HookedSession, TraitChamberTimelineMath, SubjectAnchorMath, TraitChamberRigRenderer, PostAnalyzePanel) and runtime trait/mixin contracts (79 BuiltInTraits, TraitRuntimeHandler, Walkers mixin priority). Load before editing any trait, chamber state machine, rig animation, or trait controller UI.
---

# BioSplice Trait Chamber & Runtime Skill

Load this skill before modifying `TraitChamberState`, `GeneSculptorBlockEntity`, `TraitChamberTimelineMath`, `SubjectAnchorMath`, `TraitChamberRigRenderer`, `TraitSplicerScreen`/`PostAnalyzePanel`/`SubjectViewportWidget`, `BuiltInTraits`, `TraitRuntimeHandler`, or trait mixins.

For full architecture, catalog, and acceptance criteria, read `docs/trait-chamber-v2-spec.md` (1-hop reference).

## 1. Stateful Chamber Lifecycle (`TraitChamberState`)

- **Sealed hierarchy** (`src/main/java/dev/biosplice/domain/trait/TraitChamberState.java`):
  - `TraitChamberState` permits `Idle`, `HookedSession`, `Aborting`.
  - `HookedSession` permits `Analyzing`, `AnalyzedReady`, `Training`, `Purging` (all carry non-null `subjectUuid()` and `subjectName()`).
- **Single-source-of-truth `Phase` predicates** — always query these instead of ad-hoc phase checks:
  - `isHooked()`: `ANALYZING`, `ANALYZED_READY`, `TRAINING`, `PURGING`.
  - `isDoorSealed()` / `isRigDeployed()`: everything except `IDLE`.
  - `isRigFullyClamped()`: `ANALYZED_READY`, `TRAINING`, `PURGING`.
  - `allowsVialSlot()`: `ANALYZED_READY` only (`locksVialSlot() == !allowsVialSlot()`).
  - `isActiveRun()`: `ANALYZING`, `TRAINING`, `PURGING`, `ABORTING`.
- **Session invariant (Start with `Analyze`, exit ONLY with `Eject`)**:
  - `AnalyzedReady` has **no idle timeout** (`remainingTicks() == 0`); it only auto-aborts on safety failures (`ticksOutsideChamber > SUBJECT_GRACE_TICKS` (`10`), disconnect/death, or multiblock break).
  - `Training` → `Purging` (`PURGING_DURATION_TICKS = 20`) returns to **`ANALYZED_READY`**, keeping the subject hooked, invulnerable, airlocks sealed, and rig clamped at `1.0f`.
  - Completing `Purging` or `Aborting` MUST call `clearSyncedVialState()`, and `buildSyncPayload()` MUST read `slots.get(0)` live during `ANALYZED_READY` so the consumed vial never stays stale. `TraitSplicerMenu.vialSlotVisible` MUST default to `true` so server-side `Slot#isActive()` permits direct clicks when `allowsVialSlot()` is true.
  - Only `Eject` (`Aborting`, `ABORTING_DURATION_TICKS = 32`) retracts the rig and unlocks airlocks on transition to `IDLE`.
  - `GeneSculptorBlockEntity` (`< 1,000L`) persists `ANALYZED_READY` across chunk reloads in `saveAdditional` / `loadAdditional`.
  - **Milk Bucket trait purging**: `ChamberValidator#validateRemoveTrait` requires `Items.MILK_BUCKET` in Slot 0 (while protecting non-removable traits like spine traits). On purge start inside `handleRemoveTrait`, Slot 0 immediately converts to empty `Items.BUCKET`; after the `40t` (`#F2EFE6`) purge completes, the chamber returns to `ANALYZED_READY`.
  - **Reagent Dock, Suction Pipe & Assembly Hammer locking**: `ReagentDockState` (`Empty | DnaVial | MilkBucket | EmptyBucket`) and `TraitChamberPipeGraph` (bounded BFS `<= 64` blocks from all non-`DOWN` faces of `controllerPos` along `BioPipeBlock`/`PerfusionTubingBlock` to `StasisHelmetRigBlock`, `RestraintArmBlock`, `BioIntakePortBlock`, or `BioFluidPumpBlock`) are synced via `GeneSculptorReagentCodec`. `GeneSculptorBlockEntity#validateForLock` merges `scan.shellBlocks()` and `scan.feedPipeBlocks()` so the Assembly Hammer locks the reagent feed pipes with the chamber.

## 2. Rig Choreography, Fluid Color & Anchor Math

- **Zero re-capture on `Train`** (`TraitChamberTimelineMath.java`):
  - `armClampProgress01` and `helmetDropProgress01` ramp `0 -> 1` during `ANALYZING`, stay pinned at **`1.0f`** across `ANALYZED_READY`, `TRAINING`, and `PURGING`, and retract only during `ABORTING`.
  - No decorative scan sheet (`renderScanSheet` was intentionally removed).
- **Mob-colored fluid** (`TraitChamberRigRenderer.java`):
  - `GeneSculptorBlockEntityRenderer` renders the physical reagent dock collar, draining 3D vial/milk bucket (`physicalVialFluidLevel01` / `milkPurgeFluidLevel01`), vertical suction nozzle into `controllerPos.above()`, and traveling fluid pulses along `be.feedPipes()` (`state.feedPipes`).
  - Derive the 3-tone fluid palette from `bay.fluidColorRgb()` (do not hardcode cyan/green when a mob fluid color is present).
- **Helmet & 4-cuff alignment** (`SubjectAnchorMath.java`, JUnit-tested in `SubjectAnchorMathTest.java`):
  - Horizontal spine uses `HORIZONTAL_TILT_DEG = -84.0f` and `HEAD_COUNTER_TILT_DEG = 80.0f` (net `-4°` head orientation).
  - First-person visor uses `resolveFirstPersonHeadAnchor(float eyeHeight)` (`MODEL_ORIGIN_Y - Math.max(0.25f, eyeHeight) / MODEL_SCALE`).
  - Quadruped cuff targets (`resolveLimbAnchors(float spineTilt)`) interpolate upright `(0.88, 0.18, -0.10 / 0.26, 1.32, 0.08)` to horizontal `(0.36, 0.19, -0.52 / 0.24, 0.81, -0.52)` and set `upperHorizontal = (spineTilt < 0.5f)` so quadruped front injector pins aim into the limb center rather than sideways across the center gap.

## 3. Trait Controller UI Invariants (`TraitSplicerScreen` <= 250L)

- **Stacked Mob -> Player transfer layout (`TraitChamberUiLayout`)**: Single source of truth for all panel/slot/button rects (JUnit-tested in `TraitChamberUiLayoutTest`). Left column stacks `LEFT_SUBJECT_BOX` above `TRANSFER_CONDUIT` (`TransferConduitWidget`) above `LEFT_MOB_REAGENT_BOX` (`SLOT0_FRAME` at menu `(13, 175)` + `MOB_PREVIEW_BOX`) and `EJECT_BUTTON`. Right panels hold `EXISTING_TRAITS_PANEL` and `MOB_TRAITS_PANEL` (both height `128`).
- **No `BUF` / `NRF` / `NEU` polarity badges** in `PostAnalyzePanel.java` — use 9×9 pixel icons: `textures/gui/trait_lock.png` (non-removable spine) and `textures/gui/trait_owned.png` (already-owned vial trait).
- **Owned mob traits sorted last**: `PostAnalyzePanel#orderedVialTraits` sorts unowned traits first and owned traits to the end (used in both `render` and `mouseClicked`).
- **Empty & Milk states**: when `state.activeMobId().isEmpty()`, skip `SubjectViewportWidget.renderMobPreview(...)` and show `"Milk Purge"` (when `Items.MILK_BUCKET` is docked) or `"Insert Vial"` inside `MOB_PREVIEW_BOX`.
- **Localized mob names**: display `entity.getType().getDescription().getString()` (Title Case fallback), never raw snake_case IDs (`iron_golem`).
- **Holographic `CORTEX` monitor + vertical transfer conduit**: `SubjectViewportWidget.renderNeuralCortex` (blitting `textures/gui/cortex_brain.png`) + `TransferConduitWidget.render` (driven by `TraitChamberTimelineMath.conduitFlowSpeed`).
- **Tooltips, conflict warning & padding**: wrap hover tooltips to `190px` (`addWrapped`), keep conflict warning concise (`"Replaces: " + repNames`), and inset all panel buttons from container borders.

## 4. Runtime Trait & Mixin Gotchas (79 Built-in Traits, 73 Mob Mappings)

- **Walkers mixin priority**: `LivingEntityUndeadTraitMixin` MUST stay at `@Mixin(value = LivingEntity.class, priority = 1100)` injecting at `@At("HEAD")` into `isInvertedHealAndHarm()`. In SpongePowered Mixin, higher priority is applied later and prepends at `@At("HEAD")`, so `1100` executes before Woodwalkers' `LivingEntityMixin#shape_isInvertedHealAndHarm` (priority `1000`) even when morphed.
- **Registry sync MUST preserve `behaviors`**: In singleplayer, client and integrated server share the `TraitRegistry.instance()` JVM singleton. `TraitDefinition.STREAM_CODEC` MUST encode/decode `behaviors` (via `TraitBehavior.CODEC`), and `TraitRegistry#applySyncedSnapshot` falls back to existing/code behaviors if a synced entry is empty — otherwise joining a singleplayer world wipes every trait's behaviors to `List.of()` and turns all traits decorative-only.
- **Zero-damage projectiles**: `snowball_vulnerability` MUST run in `ServerLivingEntityEvents.AFTER_DAMAGE` *before* `if (damageTaken <= 0.0f) return;` because vanilla snowballs deal `0.0f` damage to players.
- **Unmorphed `Leashable`**: `MorphInteractionManager#handleUnmorphedTraitLeash` wires `TraitAttachments.get(target).isLeashPermitted()` (`hasTrait(BuiltInTraits.LEASHABLE) && allowLeashing`) for unmorphed players.
- **Armor Stand `IMMOBILE`**: `BuiltInTraits.IMMOBILE` (`biosplice:immobile`, mapped to `armor_stand`) applies `-1.0` `add_multiplied_total` to `movement_speed` and `jump_strength` and conflicts with `SET_LOCOMOTION_GAIT` + 15 mobility traits.
- **Creative & Spectator guards**: periodic harm/sink/hostility traits (`sunburn`, `water_sensitivity`, `heat_melt`, `land_dehydration`, `heavy_sink`, `iron_golem_hostility`) must guard `!player.isCreative() && !player.isSpectator()`.
- **Active Trait Radial Wheel (`V` keybind)**: Tap `V` (`< 180 ms`) or Shift + Right-Click with empty hands to cast the equipped castable active trait (`TriggerTraitActiveC2SPayload` → `TraitActiveAbilityHandler#triggerTraitActive` → `TraitAbilityCooldownS2CPayload`). Hold `V` (`>= 180 ms`) to open non-pausing `TraitAbilityWheelScreen` (using raw `InputConstants.isKeyDown` because `setScreenAndShow` triggers `KeyMapping.releaseAll()`). `RadialWheelMath` defines the 11 castable active kinds (`evoker_wololo` and on-hit melee traits are excluded).

## 5. Key Files (1-Hop Map)

- Spec: `docs/trait-chamber-v2-spec.md`
- State & Math: `src/main/java/dev/biosplice/domain/trait/{TraitChamberState,ChamberValidator,ReagentDockState,TraitChamberPipeGraph,TraitChamberUiLayout,TraitChamberTimelineMath,SubjectAnchorMath,RadialWheelMath,BuiltInTraits,MobTraitMapping,PlayerTraitProfile}.java`
- Controller & Runtime: `src/main/java/dev/biosplice/block/{GeneSculptorBlockEntity,GeneSculptorReagentCodec,TraitChamberStructureScanner}.java`, `src/main/java/dev/biosplice/trait/{TraitRuntimeHandler,TraitActiveAbilityHandler}.java`, `src/main/java/dev/biosplice/network/{TriggerTraitActiveC2SPayload,TraitAbilityCooldownS2CPayload}.java`, `src/main/java/dev/biosplice/morph/MorphInteractionManager.java`, `src/main/java/dev/biosplice/mixin/LivingEntityUndeadTraitMixin.java`
- Client Rig & UI: `src/client/java/dev/biosplice/client/trait/{TraitChamberRigRenderer,GeneSculptorBlockEntityRenderer,ClientTraitAbilityWheel}.java`, `src/client/java/dev/biosplice/client/screen/TraitSplicerScreen.java`, `src/client/java/dev/biosplice/client/screen/trait/{PostAnalyzePanel,TelemetryPanel,TransferConduitWidget,SubjectViewportWidget,TraitAbilityWheelScreen}.java`, `src/main/java/dev/biosplice/menu/TraitSplicerMenu.java`
