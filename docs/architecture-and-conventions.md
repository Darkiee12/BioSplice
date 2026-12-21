# BioSplice Architecture & Java Engineering Guide

## Mod Overview
- **Target**: Minecraft Java Edition `26.3`, Java `25`, Fabric Loom `1.20.2`, Fabric API `0.169.4+26.3` (unobfuscated Mojang mappings).
- **Build & Test**:
  ```powershell
  $env:JAVA_HOME='<path-to-jdk-25>'
  $env:GRADLE_USER_HOME='<path-to-gradle-home>'
  .\gradlew.bat test build --no-daemon --console=plain
  ```
- **Modpack Output**: `build/distributions/BioSplice-0.1.0+26.3.mrpack` (Modrinth `.mrpack` for Prism Launcher).

## Core Systems & Assemblies
1. **DNA Extraction & Sample Pipeline**:
   - `BioIntakePortBlockEntity` (Grinder) -> `DnaAnalyzerBlockEntity` (DNA Extractor) -> `DnaVialComponent` (`mobId`, `variant`, `isBaby`, `purity`).
   - **Purity Cap Invariant**: `DnaAnalyzerBlockEntity.isAtMaxPurity()` checks both committed `purity >= 100` and projected purity (`sampleUnits + pendingUnits`), refusing further grinder samples once 100% is reached (while still allowing Golden Dandelion for permanent `BABY` lock).
2. **Transformation Pod (`TransformationPodBlockEntity`)**:
   - Sealed chamber (`LabCasingBlock`, `ContainmentGlassBlock`/`Cube`, `AirlockDoorBlock`, `RestraintArmBlock`, `StasisHelmetRigBlock`, `LabMonitorBlock`, `LabCameraBlock`, `BioPipeBlock`, `BioFluidPumpBlock`).
   - Progressive morphing across `TransformStage` (`SCALE`, `LIMBS`, `TORSO`, `HEAD`, `BODY_FEATURES`, etc.), documented in full in `docs/morph-invariants-and-bugfixes.md`:
     - `TorsoEnvelopePlan`: `EnvelopeScaleTarget.matchMobTorso` (`[0.25f, 14.0f]`) and stateful `InfusionPhase` (`Intact | GrowingOutward | CrossfadingMatched | Replaced`) driving `PlayerModelMixin` + `ClientMobModelMorpher` so player torso expands uniformly to 100% of wide/flat target shells before crossfading (`mobTorsoAlpha == 0` during `GrowingOutward`).
     - `ExtraLimbGrowthPlan`: `LimbSlotRole` (`PrimaryLimb | SupernumeraryLimb`), `GrowthStage` (`Hidden | GrowingBfs | Complete`), `PrimaryLimbReveal` (`NormalSwap | OutwardClip`) for 6–8 legged mobs (Spider, Cave Spider, Bee) growing supernumerary legs outward via 3D BFS in `BODY_FEATURES`.
     - `VisionRemapSequence`: `VisionPhase` (`Inactive | ClosingEyes | NoVision | ReopeningTargetVision | TargetVisionActive`), `VisionShaderSource` (`HUMAN | TARGET_MOB`), and `TargetTint` driving first-person blink-closing, pitch-black shader swap, and target-tinted blink-reopening in `GameRendererMixin` + `BioSpliceHudOverlay`.
     - `RestraintAnchorMapper` & `MorphProportionMath`: `splitFrontAndHindPairs` + `CuffOrientation.HORIZONTAL_X` for quadrupeds/lateral flippers, `headSocketAlignProgress` for horizontal-spine head-to-neck welding, and `wingChainRootPath` / `wingSegmentGrowth` for sequential multi-segment wing chains.
3. **Bio-Replicator (`CloneVatControllerBlockEntity`)**:
   - 5x6x5 multiblock: 5x5 Base + Core (`CloneVatControllerBlock`) + Ports (`CloneVatIntakeBlock`), 3-tall Glass Wall (`CloneVatGlassProxyBlock` when locked), 5x5 Suspension Roof (`StasisHelmetRigBlock` center + 4 `RestraintArmBlock` inner corners + 20 `LabCasingBlock`), and Layer 6 Roof Uplink Array (`BioLinkRouterBlock` + sky-lit `UplinkDishBlock`).
   - **Assembly Lock Invariant**: Every block required by the blueprint or validator (including `BioLinkRouterBlock` and `UplinkDishBlock` resolved by `CloneVatStructureValidator` and `GlobalBioLinkValidator`) must be validated on hammer-lock and added to `AssemblyLockManager.tryLock(...)` so players cannot break required components while the assembly is locked.
4. **Lab Console Monitor (`LabMonitorBlockEntity`) & Lab Cameras (`LabCameraBlock`)**:
   - Typed via `LabMonitorBlockEntity.LinkMode` (`NONE`, `ARM`, `HELMET`, `POD`, `BIOLINK`, `ANALYZER`).
   - **Camera Scoping Invariant**: Only assembly modes (`ARM`, `HELMET`, `POD`, `BIOLINK`) support cameras, and `LabCameraMath.discoverConnectedCameras(...)` traverses only physically connected assembly blocks—never a blind radius scan that leaks cameras from nearby unrelated assemblies onto a DNA Extractor monitor.
5. **Identity & Morph Naming (`MorphDisplayNameResolver`)**:
   - Unified server + client resolution (`sealed interface ResolvedName permits None, Override`) applied across `PlayerNameMixin` (`Player.getDisplayName`), `ServerPlayerNameMixin` (`ServerPlayer.getTabListDisplayName`), `PlayerInfoMixin`, and `EntityRendererMixin`, with tab-list broadcast refreshes on morph/disguise transitions.
6. **Additional Multiblocks**:
   - `BioFusionControllerBlockEntity` (dual-bay fusion chamber), `BioConveyorControllerBlockEntity` (conveyor dissolution/processing), `DnaReconfiguratorBlockEntity` (global bio-link reconfigurator), `PerfusionReservoirBlockEntity`, `TissueAutoclaveBlockEntity`, `WaterDeionizerBlockEntity`, `SampleExtractorBlockEntity`, `BloodExtractorBlockEntity`.

## Java 25 & UX Standards
1. **Zero Code Comments**: Never write `//`, `/* */`, or Javadoc comments in Java source files. Express intent through clear types, records, enums, and method names.
2. **Strict Type-Driven State**:
   - Model mutually exclusive lifecycles with `sealed interface` + `record` variants (e.g., `CloneVatState`, `MorphDisplayNameResolver.ResolvedName`, `LysisTransferResult`) and exhaustive `switch` expressions.
   - Use `enum` for finite modes/statuses (e.g., `LabMonitorBlockEntity.LinkMode`, `BioLinkStatus`, `TransformStage`) instead of raw strings or boolean flags.
   - Make illegal states unrepresentable: resource counters exist only on input-accepting state variants, and capabilities like `supportsAssemblyCameras()` live on the mode enum.
3. **Minimal, Consistent UI & Overlay Labels** (see `docs/ui-guidelines.md`):
   - Never leak internal implementation details into player-facing messages (e.g., use `Bio-Replicator assembly locked` / `Bio-Replicator assembly unlocked`, never `glass blocks restored` or `sealed and ready!`).
   - Match terminology across all multiblocks (`<Machine> assembly locked`, `<Machine> assembly unlocked`, `Cannot form <Machine>: <reason>`).
   - Keep tooltips and footers strictly scoped to the current machine (never show recipe math in resource bar tooltips or camera hints on non-camera machines like DNA Extractors).
4. **Assembly & Verification Discipline**:
   - Any block shown as required in a blueprint hologram or validated before operation must be registered in `AssemblyLockManager` when locked.
   - Keep pure logic/math/validators (`LabCameraMath`, `CloneVatStructureValidator`, `MorphProportionMath`) decoupled from `Level` via lookup lambdas so JUnit tests run fast without booting Minecraft.
