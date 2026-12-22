---
name: biosplice-multiblock-and-manual
description: Build, merge, rename, or update BioSplice multiblock machines, hopper I/O, GUIs, and the Lab Manual / 3D Blueprint Hologram without leaving stale names or broken blueprints.
---

# BioSplice Multiblocks, GUIs & Lab Manual Sync

## Mandatory Sync Checklist (Machine / Block Renames & Merges)

Whenever a machine or block is added, renamed, merged, or has its structure changed, update **all** of these in the same pass:

1. **Lang**: `src/main/resources/assets/biosplice/lang/en_us.json` (`block.biosplice.*` and `item.biosplice.*`).
2. **Lab Manual**: `src/client/java/dev/biosplice/client/screen/LabManualScreen.java`
   - `TABS` array and `initLegend()` (remove obsolete symbols; verify every remaining tooltip mentions only current machine names).
   - `initBlueprints()` layer titles, grids, and notes — keep each note line `<= 46` characters so `fit(..., cw - 24)` does not truncate with `...`, and keep `<= 5` distinct legend codes per layer so `Layer Materials` shows all of them.
3. **3D Hologram**: `src/client/java/dev/biosplice/client/BlueprintHologramRenderer.java`
   - `matches(BlockState, char)`, `colorForCode(char)`, and `labelForCode(char)` must agree with `LabManualScreen` legend codes and actual multiblock validators.
4. **In-world UI & Feedback**:
   - BlockEntity `getDisplayName()` and `sendOverlayMessage(...)` sealing/error strings.
   - Cross-file hints (e.g., `PlayerDisguiseManager.java` hotkey message).
5. **Tests**: Update or add pure validator/layout JUnit 5 tests (e.g., `CloneVatTest.java`, `BioFusionLayoutTest.java`, `BioConveyorLayoutTest.java`, `BlueprintHologramMathTest.java`).

## Bio-Replicator (`3×5×3`) Canonical Contract

The **Bio-Replicator** is the merged replacement for the legacy Global Bio-Link (`DNA Reconfigurator`) and Clone Vat:

- **Blocks**: `Bio-Replicator Core` (`CLONE_VAT_CONTROLLER_BLOCK`, code `v`), `Bio-Replicator Port` (`CLONE_VAT_INTAKE_BLOCK`, code `k`), `Replicator Vat Glass` (`CloneVatGlassProxyBlock`), `Bio-Link Router` (`Z`), `Phased-Array Uplink Dish` (`Y`).
- **Structure**:
  - `Y+0`: `3×3` base with Core (`v`) front-center + `Bio-Lab Casing` (`C`) / Ports (`k`) / `Bio-Fluid Pipe` (`P`), plus nearby/piped Router (`Z`).
  - `Y+1..Y+3`: 24 wall blocks (`StainedGlassBlock` or `ContainmentGlassCubeBlock`, code `s`) around a `1×3×1` open air (`_`) center. Tapping Core (`v`) with `Assembly Hammer` seals into a curved cylinder (`radius = 1.50f`, `32` segments).
  - `Y+4`: Exact `ACA / CHC / ACA` checkerboard roof (`4× RestraintArmBlock` on corners, `1× StasisHelmetRigBlock` center, `4× LabCasingBlock` on edges).
  - Sky: `Phased-Array Uplink Dish` (`Y`) with clear sky (`<= 12` horizontal, `+32Y` from Router `Z`) enables `Player` & `Link` tabs; `File` tab works offline.
- **Feedstock & Output**:
  - `206` Bones (`Bone = 1`, `Bone Block = 3`, `Skeleton Skull = 16`), `100` Raw Meat units, `4` Blood Samples, `4` Water Buckets (or piped `Bio-Fluid Pump`), `16` Empty Bio-Vials (+ optional `Golden Dandelion` in Baby Mode for permanent baby) → `16× 100% Purity DNA Vials`.
- **Hopper I/O (`WorldlyContainer`)**:
  - Both `CloneVatControllerBlockEntity` and `CloneVatIntakeBlockEntity` support non-clogging hoppers: top/side insert feedstock, vials, and Golden Dandelion (4 items per 4-tick cycle); bottom extracts finished `DNA_VIAL`s and empty buckets.
- **Visual Choreography (`CloneVatControllerRenderer.java`)**:
  - Bones assemble piece-by-piece into a 20-piece LEGO skeleton (`1 -> 206`).
  - Synthesis plays 4 phases: Grapple/Clamp → Meat Growth → Crimson Blood Transmission → Cyan/Violet DNA Skin Transmission → Retract.
- **NoFigura Avatar Tab & Vat Preview (`CloneVatScreen.java`, `CloneVatControllerRenderer.java`)**:
  - The `Avatar` tab browses local Figura avatars and synthesizes `AvatarRef` DNA vials.
  - Reset/fallback the vat pipe fluid color cleanly when switching subjects or when a Figura avatar texture cannot supply a standard skin palette (never leak the previous subject's cached skin color into pipes).
  - Suspended completed Figura subjects inside the vat must render the actual Figura avatar model via the avatar preview renderer rather than falling back to Steve.

## GUI Design Conventions (MC 26.3)

- Use `GuiGraphicsExtractor` (`g.item(...)`, `g.text(...)`, `g.fill(...)`, `g.outline(...)`, `g.setComponentTooltipForNextFrame(...)`).
- Render 16×16 Minecraft item icons on resource bars and ghost item icons inside empty slots with hover tooltips instead of verbose text labels (see `CloneVatScreen.java`, `348×258`).
