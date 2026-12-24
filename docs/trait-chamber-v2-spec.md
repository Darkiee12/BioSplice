# BioSplice Trait Chamber v2 — Technical Specification & Definition of Done

**Target Platform**: Minecraft Java Edition `26.3`, Fabric Loom `1.20.2`, Java `25`, Mojang mappings, JSpecify `@NullMarked` + NullAway, zero comments in Java source files.

## 1. Goals & Problem Statement

Trait Chamber v1 had two UX and architecture limitations:
1. The Trait Controller displayed all traits at once even when no vial was inserted (leaving most buttons unclickable) and did not cleanly display which traits the subject already owned.
2. Traits were hardcoded in a closed `enum MobTraitId`, preventing addon modders or datapacks from adding custom traits, custom mob-to-trait mappings, GUI shapes/icons, conflicts, or training time multipliers.

Trait Chamber v2 replaces this with:
- A **two-stage physical workflow** (**Stage 1: Analyze** -> **Stage 2: Train**) with full chamber animation choreography.
- An **open, data-driven Trait Registry** with Minecraft enchantment-style conflict/additive enforcement.
- A **full Minecraft mob trait catalog** spanning Physical, Survival/Defense/Debuffs, Mobility & Traversal, Combat & Active Abilities, and Senses/Utility/Social Reactions.
- A **redesigned Trait Controller GUI** with a **Terminal `Log` tab** and dual-view support (self-player closes GUI to watch the animation; external operators stay in GUI to monitor progress and logs).

## 2. Openable Trait Registry & Conflict Engine

### 2.1 Hybrid Extensible Registry
- **Static Code Registry (`biosplice:trait_behavior_type`)**: Registers `MapCodec<? extends TraitBehavior>` for executable Java behaviors:
  - `AttributeBehavior` (attribute modifier with deterministic `Identifier`)
  - `MobEffectBehavior` (passive status effect / milk-proof rules)
  - `DamageModifierBehavior` (resistances, immunities, vulnerabilities, thorns, sunburn, water/heat sensitivity, undead healing inversion)
  - `PassiveTickBehavior` (passive regeneration, snow trail, land dehydration, glow aura, item magnet, wall climb, cobweb/berry immunity, lava/powder-snow walk)
  - `OnHitBehavior` (poison/frostbite/hunger/wither strike, stinger backlash, infectious bite)
  - `ActiveAbilityBehavior` (llama spit, volatile core, vex summon, wololo, blink, wind burst, fireball spit, levitation shot, sonic boom, ram charge, ink cloud, mining fatigue pulse)
  - `SocialReactionBehavior` (wolf pack, bee swarm, piglin kin, villager discount/fear, creeper repellent, gold pacification, undead neutrality, iron golem hostility, armadillo spook, cat/wolf fear, strict diet)
  - `SpinePostureBehavior` (`UPRIGHT` | `HORIZONTAL`)
  - `VisionPostEffectBehavior` (Minecraft 26.3 post-effect shader + HUD overlay fallback)
  - `BodyScaleBehavior` (`Attributes.SCALE` modifier for baby-vial small stature or giant frame)
  - Addon mods register additional `TraitBehavior` codecs here without modifying BioSplice core.
- **Dynamic Synced Data Registry (`biosplice:trait`)**: Loads `TraitDefinition` records from `data/<ns>/biosplice/trait/<id>.json` via `DynamicRegistries.registerSynced(...)` (supports `/reload` and server-to-client sync).
- **Dynamic Synced Mob Mapping (`biosplice:mob_trait_profile`)**: Loads `MobTraitProfile` records from `data/<ns>/biosplice/mob_trait_profile/<id>.json` mapping `HolderSet<EntityType<?>>` (individual mob IDs or tags like `#biosplice:spine_horizontal`) to `adultTraits`, `babyTraits`, and optional `fluidColorRgb`.

### 2.2 Core Java 25 Data Shapes
- `TraitDefinition(Component displayName, Component description, TraitCategory category, TraitPolarity polarity, TraitIcon icon, float trainingTimeMultiplier, HolderSet<TraitDefinition> exclusiveSet, List<Identifier> conflictsWith, Optional<Identifier> slot, List<TraitBehavior> behaviors, boolean selectableFromVial, boolean removable)`
  - `removable = false` marks essential structural traits (such as `horizontal_spine` and `upright_spine`) that cannot be deleted into a null/absent state — they can only be swapped by training a conflicting trait in the same exclusive slot.
  - Removing a removable trait does **not** grant any conflicting trait.
- `TraitCategory`: `PHYSICAL`, `SURVIVAL`, `MOBILITY`, `COMBAT`, `SENSES_SOCIAL`
- `TraitPolarity`: `BUFF`, `NEUTRAL`, `NERF`
- `TraitIcon` (sealed interface):
  - `ItemStackIcon(Identifier itemId)`
  - `Sprite(Identifier textureId, int colorTint)`
  - `MobHeadIcon(Identifier entityTypeId)`
  - `GlyphShape(Shape shape, int colorArgb)` (`CIRCLE`, `DIAMOND`, `HEX`, `TRIANGLE`, `EYE`, `SPINE`, `SCALE`)

### 2.3 Enchantment-Style Conflict Engine (`TraitConflictEngine`)
Mirrors Minecraft 26.3 `Enchantment.areCompatible(Holder<Enchantment> a, Holder<Enchantment> b)`:
1. **Additive by default**: Traits coexist freely unless blocked by Layer 2 or Layer 3.
2. **Tag-Based Exclusive Sets (`exclusiveSet`)**: `HolderSet<TraitDefinition>` pointing at tags under `data/<ns>/tags/biosplice/trait/exclusive_set/`:
   - `#biosplice:exclusive_set/spine_posture` (`horizontal_spine` vs. `upright_spine`)
   - `#biosplice:exclusive_set/eye_vision` (`creeper_vision`, `spider_vision`, `ender_vision`, `warden_vision`)
   - `#biosplice:exclusive_set/body_scale` (`baby_small`, `giant_frame`)
   - `#biosplice:exclusive_set/thermal_affinity` (`nether_thermal_immunity` vs. `heat_melt` / `freeze_immunity`)
   - `#biosplice:exclusive_set/locomotion_gait` (`perm_speed` vs. `perm_slowness`, `wall_climb`, etc.)
   - `#biosplice:exclusive_set/diet` (`herbivore_diet` vs. `carnivore_diet`)
3. **Explicit Pairwise Conflicts (`conflictsWith`)**: `List<Identifier>` always enforced symmetrically (`!a.conflictsWith().contains(bId) && !b.conflictsWith().contains(aId)`). Unknown IDs from uninstalled addons log a startup warning and never crash.
4. **Replacement Semantics**: Selecting a conflicting trait warns the user inline (*"Acquiring [X] will replace: [Y]"*). Upon training completion, conflicting trait(s) are removed and the new trait is applied atomically.

### 2.4 Physical Traits, Pack Inventory & Baby Vial
- **Spine Direction (Non-Removable Essential Slot)**: `biosplice:horizontal_spine` and `biosplice:upright_spine` in `#biosplice:exclusive_set/spine_posture` (`slot = biosplice:spine_posture`, `removable = false`). Players always possess a spine trait; changing posture requires training the opposite spine trait from a matching mob vial rather than deleting it.
- **Pack Inventory (`biosplice:pack_inventory`)**: Physical trait from Donkey, Mule, Llama, and Trader Llama granting extra pack inventory slots on the player (matching mob pack capacity, e.g. 15 slots, persisted on player attachment and safely ejected/dropped if the trait is removed).
- **Eye Vision**: Uses Minecraft 26.3 `ServerPlayer.addPostEffect(Identifier)` / `removePostEffect(Identifier)` (`minecraft:creeper` green, `minecraft:spider` 6-eye, `minecraft:invert` Enderman purple/inverted, custom addon `assets/<ns>/post_effect/*.json`). Tracks `lastAppliedBioSplicePostEffect` on the player attachment to prevent orphaned shaders. Client config `visionShaderMode` (`FULL_SHADER` | `HUD_OVERLAY_ONLY` | `OFF`) provides accessibility safety.
- **Baby-Vial Small Size**: Applies `Attributes.SCALE` modifier (`ADD_MULTIPLIED_BASE`, `-0.45` -> `0.55x`) with deterministic modifier ID. Combined with `horizontal_spine`, `PlayerHorizontalSpineMixin` scales horizontal base dimensions by `getScale()` and clamps eye height to `>= 0.25f`, calling `player.refreshDimensions()` on every change.

### 2.5 Per-Trait Training Time Multiplier & Config
Computed server-side and synced as authoritative `totalTicks`:
- `finalTicks = clamp(round(baseTrainingTicks * trait.trainingTimeMultiplier * config.categoryMultiplier(trait.category) / max(0.10, config.traitSpliceSpeed)), minTrainingTicks, maxTrainingTicks)`
- Defaults: `baseTrainingTicks = 200` (10s), `minTrainingTicks = 20` (1s), `maxTrainingTicks = 72000`, `trainingTimeMultiplier` validated in `[0.05, 10.0]`.

### 2.6 Clean Serialization (Breaking Change)
- Use `Identifier.CODEC` for persistence and `Identifier.STREAM_CODEC` over the network (zero enum ordinals).
- No backwards-compatibility shims, legacy enum maps, or `suspendedTraits` quarantine — breaking save format is acceptable during testing.

## 3. Complete Built-in Trait Catalog

All 5 categories are populated via 79 built-in `TraitDefinition` entries in `BuiltInTraits.java` mapped across 73 mobs in `MobTraitMapping.java`, with runtime behavior handlers:
- **Physical**: `horizontal_spine` (non-removable), `upright_spine` (non-removable), `creeper_vision`, `spider_vision`, `ender_vision`, `warden_vision`, `baby_small`, `pack_inventory` (Donkey/Mule/Llama extra storage slots).
- **Survival, Regeneration & Defense**: `aquatic_adaptation`, `nether_thermal_immunity`, `wither_immunity`, `passive_regen` (Allay/Axolotl), `natural_armor` (Armadillo/Shulker/Turtle), `knockback_resistance` (Iron Golem/Ravager/Warden), `poison_immunity`, `freeze_immunity`, `magic_resistance` (Witch), `thorns_spines` (Guardian/Pufferfish), plus **Nerfs**: `undead_healing_inversion`, `sunburn`, `water_sensitivity`, `heat_melt`, `land_dehydration`, `heavy_sink`, `daylight_crumble`, `snowball_vulnerability`.
- **Mobility & Traversal**: `dolphins_grace_aura`, `perm_speed`, `perm_slowness` (Nerf), `immobile` (Armor Stand Nerf: `-1.0` `add_multiplied_total` on `movement_speed` and `jump_strength`, conflicts with `SET_LOCOMOTION_GAIT` + 15 mobility traits), `horse_gallop`, `horse_jump`, `saddleable_back`, `leashable`, `slow_fall` (Chicken/Parrot/Breeze), `no_fall_damage` (Cat/Fox/Iron Golem), `wall_climb` (Spider), `cobweb_immunity`, `lava_walker` (Strider), `powder_snow_step`, `sweet_berry_immunity` (Fox), `snow_trail` (Snow Golem), `short_blink` (Enderman/Shulker), `wind_burst_leap` (Breeze), `projectile_deflection` (Breeze).
- **Combat & Active Abilities**: `llama_spit`, `creeper_detonate`, `wither_strike`, `evoker_vex_summon`, `evoker_wololo`, `villager_infection`, `poison_strike`, `frostbite_strike` (Stray), `hunger_strike` (Husk), `levitation_shot` (Shulker), `fireball_spit` (Blaze/Ghast), `sonic_boom` (Warden), `ram_charge` (Goat/Hoglin/Ravager), `ink_cloud` (Squid), `mining_fatigue_pulse` (Elder Guardian), plus **Nerf**: `stinger_backlash` (Bee).
- **Senses, Utility & Social Reactions**: `perm_night_vision`, `perm_blindness` (Nerf), `pack_aggro_wolf`, `pack_aggro_bee`, `pack_aggro_piglin`, `vibration_sense` (Warden), `glow_aura` (Glow Squid/Allay), `item_magnet` (Allay), `villager_discount`, `creeper_repellent` (Cat/Ocelot), `gold_pacification` (Piglin), `undead_neutrality`, plus **Nerfs**: `iron_golem_hostility`, `villager_fear`, `armadillo_spook`, `cat_wolf_fear`, `herbivore_diet`, `carnivore_diet`.

### 3.1 Runtime Dispatch & Mixin Invariants
- **`Undead Metabolism` (`undead_healing_inversion`)**: `LivingEntityUndeadTraitMixin` uses `@Mixin(value = LivingEntity.class, priority = 1100)` injecting into `isInvertedHealAndHarm()` at `@At("HEAD")`. In SpongePowered Mixin, higher priority is applied later and prepends at `@At("HEAD")`, so priority `1100` executes before Woodwalkers' default-priority (`1000`) `LivingEntityMixin#shape_isInvertedHealAndHarm`, ensuring Instant Health harms and Instant Harming heals even when morphed (`preserveWhenMorphed = true`).
- **`Snowball Weakness` (`snowball_vulnerability`)**: Handled in `TraitRuntimeHandler` inside `ServerLivingEntityEvents.AFTER_DAMAGE` *before* the `damageTaken <= 0.0f` early return, because vanilla snowballs deal `0.0f` base damage to players.
- **`Leashable` (`leashable`)**: Wired for unmorphed players in `MorphInteractionManager#handleUnmorphedTraitLeash` via `TraitAttachments.get(target).isLeashPermitted()` (`hasTrait(BuiltInTraits.LEASHABLE) && allowLeashing`).
- **Creative & Spectator safety**: Periodic damage/hostility/sink checks (`sunburn`, `water_sensitivity`, `heat_melt`, `land_dehydration`, `heavy_sink`, `iron_golem_hostility`) guard `!player.isCreative() && !player.isSpectator()`.

## 4. Stateful Chamber State Machine & Animation Choreography

### 4.1 Sealed State Machine (`TraitChamberState`)
Server-authoritative `sealed interface` with a dedicated `HookedSession` sub-interface:
- `TraitChamberState` permits `Idle`, `HookedSession`, `Aborting`.
- `HookedSession` permits `Analyzing`, `AnalyzedReady`, `Training`, `Purging` (each carries non-null `subjectUuid()` and `subjectName()`).
- **Single-source-of-truth `Phase` predicates** (`TraitChamberState.Phase`):
  - `isHooked()`: `ANALYZING`, `ANALYZED_READY`, `TRAINING`, `PURGING`.
  - `isDoorSealed()` / `isRigDeployed()`: all phases except `IDLE`.
  - `isRigFullyClamped()`: `ANALYZED_READY`, `TRAINING`, `PURGING`.
  - `allowsVialSlot()`: `ANALYZED_READY` only (`locksVialSlot() == !allowsVialSlot()`).
  - `isActiveRun()`: `ANALYZING`, `TRAINING`, `PURGING`, `ABORTING`.
- **Stateful session lifecycle (Start with `Analyze`, exit ONLY with `Eject`)**:
  - **`AnalyzedReady` has no idle timeout** (`remainingTicks() == 0`). It persists indefinitely until the operator clicks `Eject` (`Aborting`, `ABORTING_DURATION_TICKS = 32`), or a safety abort fires (`ticksOutsideChamber > SUBJECT_GRACE_TICKS` (10t), subject death/disconnect, or multiblock break).
  - **Continuous hook across `Train` → `Purging` (`PURGING_DURATION_TICKS = 20`) → `AnalyzedReady`**: Pressing `Train` does **not** end the session or unlock the chamber. After `Purging` finishes, the chamber returns to `ANALYZED_READY` with the subject still hooked, invulnerable, airlocks sealed, and rig clamped at `1.0f`.
  - **Vial & Slot Locking**: Vial insertion is allowed **only** in `ANALYZED_READY` (`allowsVialSlot()`). On `StartTrainC2S`, the vial slot locks and 1 vial is consumed atomically in both Survival and Creative, snapshotting `(mobId, babyVial, primaryFluidRgb, secondaryFluidRgb)` on `Training`.
  - **Chunk Reload Persistence**: `GeneSculptorBlockEntity#saveAdditional` / `loadAdditional` persist `ANALYZED_READY` (restoring the hooked session and sealed airlocks across reloads). On server reload when `activeSubjectId != null`, interrupted `ANALYZING` / `TRAINING` recover to `AnalyzedReady`, `PURGING` resumes `Purging`, and `ABORTING` restores with `AbortReason.OPERATOR_ABORT`.
  - **Live Vial Sync & Slot Activity**: Completing `Purging` or `Aborting` clears `syncedMobId` / `syncedBabyVial` / `syncedTraitId` / `syncedFluidColorRgb`, and `buildSyncPayload()` reads `mobOpt` / `baby` directly from `slots.get(0)` during `ANALYZED_READY`. `TraitSplicerMenu.vialSlotVisible` defaults to `true` so server-side `Slot#isActive()` permits direct clicks whenever `phase().allowsVialSlot()` is true.

### 4.2 Stage 1 — Analyze Choreography (`TraitChamberTimelineMath`, `base = 120t / speed`, clamped `30..1200t`)
- Airlock doors seal (`isDoorSealed() == true`) immediately on `ANALYZING`.
- `helmetDropProgress01`: ramps `0.0 -> 1.0` over `u ∈ [0.03..0.25]`.
- `armClampProgress01`: ramps `0.0 -> 1.0` over `u ∈ [0.05..0.25]`.
- `fluidFillLevel`: blood-extraction pulse active across `u ∈ [0.38..0.80]`. No decorative scan sheet (`renderScanSheet` removed).
- At `u = 1.0`, chamber enters `ANALYZED_READY` keeping helmet, 4 arms, and airlocks **locked at `1.0f`**.

### 4.3 Stage 2 — Train Choreography (`base = 200t * mult / speed`, clamped `40..2400t`)
- Because the subject is already clamped from `ANALYZED_READY`, `armClampProgress01` and `helmetDropProgress01` remain constant at **`1.0f`** (zero re-capture animation).
- `u ∈ [0.00..0.26]`: Physical mob DNA vial seats in the intake dock (`physicalVialFluidLevel01 = 1.0`).
- `u ∈ [0.26..0.42]`: Mob-colored fluid pumps upward through riser pipe into helmet manifold and 4 arm hoses (`physicalVialFluidLevel01: 1.0 -> 0.75`, `fluidFillLevel: 0.0 -> 1.0`).
- `u ∈ [0.42..0.84]`: Active injection & transmission (`physicalVialFluidLevel01: 0.75 -> 0.00`, `fluidFillLevel = 1.0`). **Bell-curve head shake** active across `injectionShakeProgress01 = (u - 0.42) / 0.42`.
- `u >= 0.84`: Trait commits atomically (`Training#shouldCommitNow()`), fluid drains (`u ∈ [0.84..1.00]`), then chamber enters `Purging` (`20t`) and returns to **`ANALYZED_READY`** (rig remains at `1.0f`, doors remain sealed).
- **Eject (`Aborting`, `32t`)**: `helmetDropProgress01` retracts over `u ∈ [0.00..0.833]` (`1.0 - u * 1.2`) and `armClampProgress01` retracts over `u ∈ [0.30..0.925]` (`1.0 - (u - 0.30) * 1.6`). Airlocks unlock when transitioning to `IDLE`.

### 4.4 Fluid Color, Subject Anchors & Bell-Curve Head Shake
- **Mob-colored fluid palette**: `TraitChamberRigRenderer` derives a 3-tone palette directly from `bay.fluidColorRgb() & 0xFFFFFF` (resolved from `MobTraitProfile` / `ChamberColorPalette`, MC 26.3-safe without `SpawnEggItem#getColor`).
- **Anchor alignment (`SubjectAnchorMath`)**:
  - Horizontal spine uses `HORIZONTAL_TILT_DEG = -84.0f` and `HEAD_COUNTER_TILT_DEG = 80.0f` (net `-4°` head orientation matching `PlayerModelMixin`).
  - First-person visor rendering uses `resolveFirstPersonHeadAnchor(float eyeHeight)` (`MODEL_ORIGIN_Y - Math.max(0.25f, eyeHeight) / MODEL_SCALE`) so the camera sits inside the helmet.
  - Quadruped cuff targets in `resolveLimbAnchors(float spineTilt)` interpolate upright `(uX=0.88, uY=0.18, uZ=-0.10, lX=0.26, lY=1.32, lZ=0.08)` to horizontal `(uX=0.34, uY=0.19, uZ=-0.52, lX=0.14, lY=0.81, lZ=-0.52)`.
- **Bell-curve head shake (`HeadShakeController`)**:
  - Envelope `E(s) = sin²(π * s)` multiplied by multi-frequency yaw/pitch/roll sine jitter and client config `headShakeIntensity` (`0.0..1.0`, default `0.75`).
  - Client-only (never mutates server `yRot`/`xRot`): third-person `PlayerModelMixin` head (`±18°` yaw, `±11°` pitch, `±14°` roll) + reduced first-person camera shake (`±4.5°` yaw, `±3.0°` pitch, `±5.5°` roll). `headShakeIntensity == 0.0` disables shake while keeping glow/fluid cues.

### 4.5 Renderer Decomposition (Completed)
`BlueprintHologramRenderer.java` stays `< 1,000L` (`959L`) by delegating chamber choreography to:
- `SubjectAnchorMath` (`94L`, pure JUnit-testable domain math) + `SubjectAnchorResolver`
- `TraitChamberRenderState`
- `TraitChamberRigRenderer` (`280L`)
- `VialPumpRenderer`
- `HeadShakeController`

## 5. Redesigned Trait Controller UI & Terminal `Log` Tab

### 5.1 Screen Flow (`TraitSplicerScreen` <= 250L, decomposed into focused panels)
- **Header**: Status badge (`NO SUBJECT` | `ANALYZING` | `READY` | `TRAINING` | `PURGING` | `EJECTING`) + **`[Chamber]`** and **`[Log]`** tabs (with unread amber/red indicator). Covers **all phases** for both the subject and any external operator.
- **3D Subject & Holographic `CORTEX` Viewport (`SubjectViewportWidget`)**: Left column renders the 3D subject inside the chamber (reflecting horizontal spine posture) plus a holographic `CORTEX` brain monitor (`renderNeuralCortex`, blitting `textures/gui/cortex_brain.png`) linked by an animated neural implant conduit (`PostAnalyzePanel#drawNeuralLinkConduit`) from the selected mob trait.
- **Pre-Analyze (`IDLE`)**: Zero unclickable trait clutter and vial slot hidden/disabled (`allowsVialSlot() == false`). Displays the 3D subject preview, detection status, and **`Analyze`**.
- **Post-Analyze (`READY`) — Spacious Multi-Column Layout**:
  - **Existing Traits Column**: Dedicated scrollable column listing every trait the subject currently owns — **icon first**, trait name, and a 9×9 padlock icon (`textures/gui/trait_lock.png`) on non-removable traits (`removable == false`). **No `BUF` / `NRF` / `NEU` polarity badges** (player chooses freely without bloated labels). Hover tooltips word-wrap cleanly at `190px`.
  - **No-Vial Trait Removal**: Without inserting a vial, selecting any `removable == true` owned trait enables **`Remove Trait`** (inline confirmation). Removing a trait does **not** grant a conflicting trait.
  - **Vial & Mob Traits Section**:
    - When **no vial** is inserted (`state.activeMobId().isEmpty()`): do **not** render an empty preview box — display `"Insert Vial"` directly centered in the `Vial & Mob Traits` container.
    - When a **vial is inserted**: `SubjectViewportWidget.renderMobPreview` renders the 3D mob with its localized display name (`entity.getType().getDescription().getString()` with Title Case fallback, never raw snake_case IDs like `iron_golem`), followed by the vial's grantable traits sorted with **unowned traits first and already-owned traits at the end** (`orderedVialTraits`), showing icon first + name + a 9×9 emerald check icon (`textures/gui/trait_owned.png`) on owned traits, and the **`Train`** button.
  - **Layout Hygiene**: All action buttons (`Eject`, `Remove Trait`, `Train`, `Confirm & Train`, `Cancel`) maintain clean inner padding from container borders.
  - **Conflict Warning**: Selecting a conflicting trait displays a concise inline amber warning (*"Replaces: [Y]"*) and switches `[ Train ]` to `[ Confirm & Train ]` + `[ Cancel ]`. Changing vial or selection clears confirmation.
- **Subject vs. External Operator View**:
  - **Subject inside chamber**: Clicking `Analyze` or `Train` immediately closes the GUI (`ForceCloseChamberGuiS2C`) so they watch the animation.
  - **External operator outside chamber**: GUI stays open across **all phases**, switching to `TelemetryPanel` (reused in `LabMonitorScreen`) showing the 3D subject, stage name, progress bar, ETA, active fluid/trait, live log tail, and authorized `Abort`.

### 5.2 Terminal `Log` Tab (`LogTerminalPanel` + `ChamberLogBuffer`)
- Dark slate terminal (`#0F1419`), fixed columns (`D<day> HH:MM:SS | LVL | Message`), severity tags + colors (`INFO` cyan, `OK` emerald, `WARN` amber, `ERR` red), filter pills (`ALL` / `INFO` / `WARN` / `ERR`), and `[Follow]` auto-scroll toggle.
- 14 event types: `SUBJECT_ENTERED`, `SUBJECT_LEFT`, `ANALYSIS_STARTED`, `ANALYSIS_COMPLETED`, `VIAL_INSERTED`, `CONFLICT_WARNING`, `CONFLICT_OVERRIDE`, `TRAINING_STARTED`, `TRAINING_COMPLETED`, `TRAIT_ACQUIRED`, `TRAIT_REPLACED`, `TRAIT_PURGED`, `PROCESS_ABORTED`, `ERROR`.
- Bounded `64`-entry ring buffer persisted in BlockEntity NBT (`version: 1`, clamped on corrupt/oversized load), synced via snapshot on open (`ChamberLogSnapshotS2C`) and single-entry deltas while open (`ChamberLogAppendS2C`) using a monotonic `seq` counter.

## 6. Phased Vertical-Slice Roadmap

1. **Slice 1 — Renderer Extraction**: Extract `SubjectAnchorResolver`, `TraitChamberRenderState`, and `TraitChamberRigRenderer` from `BlueprintHologramRenderer` (pure refactor, zero behavior change).
2. **Slice 2 — Open Registry & Conflict Engine**: Add `TraitDefinition`, `MobTraitProfile`, `TraitBehavior`, `TraitConflictEngine`, replace legacy `MobTraitId` with `Identifier`-keyed traits, and register the initial 21 traits + Physical suite (Spine, Eye Vision, Baby-Vial scale).
3. **Slice 3 — Core State Machine, Log Buffer & Validation**: Implement `TraitChamberState` sealed ADT, `ChamberLogBuffer`, `ChamberValidator`, slot/door locking, and `ForceCloseChamberGuiS2C` + delta log packets.
4. **Slice 4 — Stage 1 Analyze & Stage 2 Train Choreography**: Wire `VialPumpRenderer` (blood draw, draining physical vial dock, mob-colored riser/arm pipes), neural scan rings, `ChamberColorPalette`, and `HeadShakeController`.
5. **Slice 5 — Redesigned Trait Controller UI & Shared Panels**: Implement `PreAnalyzePanel`, `PostAnalyzePanel`, `TelemetryPanel`, and `LogTerminalPanel` (reused in `LabMonitorScreen`), removing the legacy static grid.
6. **Slice 6 — Full Trait Catalog Expansion (Batches A & B) + Polish**: Populate Survival/Defense/Debuffs + Mobility & Traversal (Batch A) and Combat/Actives + Senses/Social (Batch B), config options (`visionShaderMode`, `headShakeIntensity`, `baseTrainingTicks`, category multipliers), warm tooltips, and dead-code cleanup.

## 7. Definition of Done (DoD) — Dual-Signoff Checklist

> **Signoff Protocol**:
> - **Implementer**: Checks `[x]` once implemented and verified with passing build/tests.
> - **Blind Auditor**: Independent reviewer using `code-review-and-quality` verifies each criterion directly against the codebase and spec. If a criterion cannot be ticked `[x]`, the auditor leaves it `[ ]` and records the exact defect or gap in **Auditor's Note**.

| # | Category | Acceptance Criterion | Implementer | Blind Auditor | Auditor's Note |
| :---: | :--- | :--- | :---: | :---: | :--- |
| 1 | Architecture | `BlueprintHologramRenderer` is decomposed below 1,000 lines by extracting `SubjectAnchorResolver`, `TraitChamberRenderState`, `TraitChamberRigRenderer`, `VialPumpRenderer`, and `HeadShakeController`. | [x] | [x] | Pass 2 verified: `BlueprintHologramRenderer` 959L; all 5 extracted classes wired (`TraitChamberRigRenderer` delegates to `SubjectAnchorResolver` & `VialPumpRenderer`; `HeadShakeController` wired in `PlayerModelMixin`/`CameraMixin`). |
| 2 | Registry | Open hybrid registry (`biosplice:trait`, `biosplice:mob_trait_profile`, `biosplice:trait_behavior_type`) allows external mods/datapacks to register custom traits, GUI icons/shapes, training multipliers, conflicts, and mob vial pools without editing BioSplice core or GUI classes. | [x] | [x] | Pass 2 verified: JSON reload, Java API, S2C sync, dynamic GUI reads, and `MobTraitProfile.entityTags` resolved in `TraitRegistry.matchesProfile`. |
| 3 | Conflicts | `TraitConflictEngine` enforces additive coexistence, tag-based `exclusiveSet` groups, and symmetric pairwise `conflictsWith` rules (mirroring Minecraft `Enchantment.areCompatible`), with unknown addon IDs handled safely. | [x] | [x] | Pass 1 & 2 verified: additive default, slot/tag exclusivity, symmetric pairwise checks, safe unknown ID log-once handling. |
| 4 | Physical Traits | Spine direction (`horizontal_spine` / `upright_spine`, `removable=false`), Pack Inventory (`pack_inventory` from Donkey/Mule/Llama adding extra player inventory slots safely), Eye Vision (`creeper`, `spider`, `ender`, `warden` with tracked post-effect cleanup + `visionShaderMode` config), and Baby-Vial `baby_small` (`Attributes.SCALE` + horizontal eye-height clamp `>= 0.25f`) work cleanly and conflict properly. | [x] | [x] | Pass 2 verified: unscaled spine dimensions + clamped eye height, 15-slot pack inventory with safe ejection, real `ServerPlayer.addPostEffect`/`removePostEffect` in `FULL_SHADER` + HUD fallback in `HUD_OVERLAY_ONLY`, and `BODY_SCALE_MODIFIER_ID` delta replacement. |
| 5 | Trait Catalog | All 5 trait categories (Physical, Survival/Defense/Debuffs, Mobility & Traversal, Combat & Actives, Senses/Utility/Social) are registered with real gameplay behavior, icons, and warm human-friendly descriptions (zero no-op stubs, no bloated `BUF`/`NRF` badges in UI). | [x] | [x] | Verified: 79 traits (including `immobile` for `armor_stand`) across 73 mob mappings; `snowball_vulnerability`, `leashable` (unmorphed), `sunburn` (eye-level `canSeeSky` + `EquipmentSlot.HEAD`), and `undead_healing_inversion` (priority 1100 vs Walkers) all runtime-verified. |
| 6 | Timing & Config | Per-trait `trainingTimeMultiplier` combines with `BioSpliceConfig.traitSpliceSpeed` and category multipliers server-side with safe min/max clamps and authoritative `totalTicks` sync. | [x] | [x] | Pass 1 & 2 verified: `TraitDurationMath` clamps and authoritative server `totalTicks` sync wired in `GeneSculptorBlockEntity`. |
| 7 | Persistence | `PlayerTraitProfile` persists and syncs via `Identifier.CODEC` / `Identifier.STREAM_CODEC` with zero ordinal networking and zero legacy enum shims. | [x] | [x] | Pass 1 & 2 verified: `Identifier.CODEC`/`STREAM_CODEC`; zero `MobTraitId` or `suspendedTraits` hits across repo. |
| 8 | State Machine | `TraitChamberState` sealed ADT (`Idle`, `HookedSession` (`Analyzing`, `AnalyzedReady`, `Training`, `Purging`), `Aborting`) enforces stateful sessions (start with `Analyze`, exit only via `Eject`/`Aborting` `32t`), persists `AnalyzedReady` across chunk reloads, and keeps doors sealed + subject hooked across `Train -> Purging (20t) -> AnalyzedReady`. | [x] | [x] | Verified: `HookedSession` sub-interface, single-source `Phase` predicates, zero `AnalyzedReady` idle timeout, chunk-reload persistence. |
| 9 | Stage 1 Animation | Clicking `Analyze` closes the subject's GUI (keeping external operators open on telemetry) and plays Door Lock -> Helmet Drop -> 4-Arm Clamp -> Blood Extraction Pipe Pulse (no decorative scan sheet), remaining clamped in `ANALYZED_READY`. | [x] | [x] | Verified: `ForceCloseChamberGuiS2CPayload`, `TraitChamberTimelineMath` keeps rig at `1.0f` after Analyze, `renderScanSheet` removed. |
| 10 | Stage 2 Animation | Clicking `Train` closes the subject's GUI while keeping the rig clamped at `1.0f` (no re-capture), seats a physical draining mob DNA vial in the dock, pumps mob-colored fluid (`bay.fluidColorRgb()`) up to helmet and 4 arms, and plays smooth `sin²(πs)` bell-curve head shake (3rd-person + 1st-person + `headShakeIntensity` config), returning to `ANALYZED_READY` after `Purging` (`20t`). | [x] | [x] | Verified: constant `1.0f` clamp on `TRAINING`/`PURGING`, mob-colored fluid palette from `bay.fluidColorRgb()`, `SubjectAnchorMath` first-person & quadruped alignment. |
| 11 | Controller UI | Large widescreen GUI covers all phases (for subject and external operators), renders 3D player (reflecting horizontal spine) + brain indicator + 3D mob preview when a vial is inserted; Pre-Analyze shows zero trait clutter; Post-Analyze shows a dedicated Existing Traits column (icon first + hover description + no-vial `Remove` respecting `removable=false` without granting conflicts) and a Vial Traits section (icon first + hover description + `Train`). | [x] | [x] | Verified: `TraitSplicerScreen` 169L, clean `PreAnalyzePanel`, full `PostAnalyzePanel` with 3D subject, `cortex_brain.png` monitor, `trait_lock.png`/`trait_owned.png` badges, owned-last mob trait ordering, hover tooltips, and safe removal. |
| 12 | Conflict UX & Vial | Single-trait selection per vial; conflicting trait shows inline `"Replaces: [Y]"` warning + `Confirm & Train`; vial is slot-locked during runs, consumed atomically in both Survival and Creative, and clears cleanly on return to `ANALYZED_READY`. | [x] | [x] | Verified: inline conflict confirmation, `locksVialSlot()` slot lock, atomic `vial.shrink(1)` before `Training`, live `slots.get(0)` sync on `ANALYZED_READY`. |
| 13 | Terminal Log | Dedicated `Log` tab renders timestamped (`D<day> HH:MM:SS`), severity-tagged (`INFO`/`OK`/`WARN`/`ERR`), filterable entries from a 64-cap NBT-persisted `ChamberLogBuffer` using snapshot + delta sync; `TelemetryPanel` & `LogTerminalPanel` are shared with `LabMonitorScreen`. | [x] | [x] | Pass 1 & 2 verified: 64-cap NBT ring buffer, 180-char cap, 4 severities, 14 event types, shared `TelemetryPanel`/`LogTerminalPanel` in `LabMonitorScreen`. |
| 14 | Security | Server re-validates reach, `ChamberPhase`, `subjectUuid`, vial item, `traitId ∈ vialTraits`, exact `confirmedReplaceIds`, and abort/purge permissions on every packet; log args and NBT lengths are strictly bounded; no vial dupe on double-click or concurrent operators. | [x] | [x] | Pass 2 verified: `ChamberValidator` full checks + real server op check via `Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)` in `handleAbort`. |
| 15 | Code Quality & Tests | Zero code comments in Java files, `@NullMarked` + NullAway clean, `TraitSplicerScreen` kept <= 250 lines, JUnit 5 suite covers conflict symmetry, log ring-buffer/NBT clamping, validator security, duration clamping, and anchor math, and `gradlew test build` passes cleanly. | [x] | [x] | Verified: 0 comments, `@NullMarked` across main/client/test trait packages, size caps met (`TraitSplicerScreen` 169L / `GeneSculptorBlockEntity` < 1,000L / `BlueprintHologramRenderer` 959L), `gradlew test build` green. |
