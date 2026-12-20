# BioSplice Figura / NoFigura Avatar Integration Plan

## Goal
Allow players to morph into custom Figura / NoFigura avatars through the Transformation Pod and Bio-Replicator pipeline using the same staged, Animorphs-style partial-morph experience, strict type-driven state transitions, and safe multiplayer rollback semantics—while keeping Figura/NoFigura strictly optional at runtime.

## Target Runtime (Minecraft 26.3)
- **Soft Dependency**: `NoFigura` (`0.1.6.7+26.3`–`0.1.6.9+26.3`, Fabric 26.3, Figura 0.1.6-compatible) or official `Figura` when released for 26.3.
- **No hard classloading**: All Figura/NoFigura API calls live behind `MorphTransactionCoordinator.AvatarRuntimePort` and a soft-loaded client adapter guarded by `FabricLoader.getInstance().isModLoaded("figura") || FabricLoader.getInstance().isModLoaded("nofigura")`.

## Phased Plan

### Phase 1 — Pure Domain Layer (Completed)
- `dev.biosplice.domain.avatar`: `AvatarContentHash`, `AvatarRef`, `AvatarSourceKind`, `BodyRegion`, `PartRegionMask`, `ScaleRatio`.
- `dev.biosplice.domain.rig`: `AvatarRigTopology` (`VanillaMimicRig`, `PartialMimicRig`, `CustomLuaRootRig`, `UnavailableAvatar`) and `RigExecutionPolicy` (`PER_REGION_MIMIC_SWAP`, `HYBRID_MAPPED_THEN_ATOMIC_CORE`, `ATOMIC_WHOLE_BODY_DISSOLVE`, `VANILLA_ONLY_FALLBACK`).
- `dev.biosplice.domain.target`: `MorphTarget` (`MobSpecies`, `CustomAvatar`).
- `dev.biosplice.domain.tx`: `MorphTransactionCoordinator` with idempotent `rollback(...)`, strict SHA-256 digest verification, stale client rig-report rejection, and `NoOpAvatarRuntimePort`.
- Verified by `FiguraAvatarDomainTest` (10 JUnit tests).

### Phase 2 — Network Payloads & Server Transaction Wiring (Next)
1. **Payloads** (`dev.biosplice.network`):
   - `AvatarRigProbeRequestPayload` (S2C): server sends `transactionId` + `AvatarRef` to the morphing client when a `MorphTarget.CustomAvatar` sequence begins.
   - `AvatarRigReportPayload` (C2S): client replies with `ClientRigReport` (`transactionId`, `observedDigest`, `AvatarRigTopology`).
   - `AvatarMorphSyncPayload` (S2C): broadcasts active `AvatarRef`, `RigExecutionPolicy.RenderHandoffMode`, stage progress, and masked `PartRegionMask` to tracking clients.
2. **Server Lifecycle (`MorphManager` + `TransformationPodBlockEntity`)**:
   - Store per-player `MorphTransactionCoordinator` alongside active morph state.
   - On pod start with an Avatar DNA vial, snapshot prior phase/target/scale/walkers state, begin transaction, and await client rig report (with timeout rollback).
   - Wire pod abort, disconnect, death, and digest-mismatch paths to `coordinator.rollback(...)`.
   - Integrate avatar display names with `MorphDisplayNameResolver` (unified server + client overhead and tab-list naming).

### Phase 3 — Client Figura/NoFigura Adapter & Staged Render Bridge
1. **Soft Adapter (`dev.biosplice.client.compat.figura`)**:
   - Implement `FiguraAvatarRuntimePort` using reflection or isolated `compileOnly` bindings so BioSplice boots cleanly without Figura/NoFigura installed.
   - Inspect local/loaded avatar model parts to classify into `VanillaMimicRig`, `PartialMimicRig`, `CustomLuaRootRig`, or `UnavailableAvatar` and compute SHA-256 `AvatarContentHash`.
2. **Partial Morph Handoff**:
   - `PER_REGION_MIMIC_SWAP`: reveal avatar body regions progressively per `TransformStage` while hiding only the corresponding vanilla regions allowed by `policy.vanillaMaskAllowedToHideDuringMorph()`.
   - `HYBRID_MAPPED_THEN_ATOMIC_CORE`: progressively swap mapped regions, then merge unmapped core regions atomically at `UNMAPPED_CORE_MERGE`.
   - `ATOMIC_WHOLE_BODY_DISSOLVE`: keep vanilla model intact during early stages and execute a clean whole-body dissolve/swap at finalize.
   - `VANILLA_ONLY_FALLBACK`: never leave invisible/headless players; immediately roll back and notify.

### Phase 4 — Vial Storage, Machine UI & Modpack Verification
1. **DNA Vial Component**: Extend `DnaVialComponent` (or add a dedicated sealed DNA payload variant) to carry `AvatarRef` + `ScaleRatio` cleanly across Bio-Replicator / DNA Splicer / Transformation Pod.
2. **UI**: Add local avatar picker / preview in Bio-Replicator / Sequencer following `docs/ui-guidelines.md` (minimal labels, no noisy tooltips).
3. **Verification**: Run full `.\gradlew.bat test build` with and without NoFigura present, verify multiplayer sync + rollback, and update `BioSplice-0.1.0+26.3.mrpack`.
