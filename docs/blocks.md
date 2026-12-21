# BioSplice Block Catalog

Authoritative reference of all blocks registered in BioSplice (`en_us.json` display names, registry IDs, mechanics, piping/hopper I/O, and multiblock roles). Keep this file in sync with `en_us.json`, `LabManualScreen.java`, and `BlueprintHologramRenderer.java`.

## Core Lab & Structural Blocks

| Registry ID | Display Name | Role & Mechanics |
| --- | --- | --- |
| `biosplice:lab_casing` | **Bio-Lab Casing** | Structural shell block for the Transformation Pod, Dissolution Booth, Bio-Fusion Assembly, and Bio-Replicator base/roof. Interchangeable with Lab Glass on pod shells. |
| `biosplice:containment_glass_cube` | **Lab Glass** | Full-cube lab glass block. Valid for Transformation Pod shells, Dissolution Booth windows/skylights, Bio-Fusion bays, and Bio-Replicator curved cylinder walls (48 blocks, 3-tall). |
| `biosplice:containment_glass` | **Lab Glass Pane** | Thin glass pane variant for Transformation Pod walls and laboratory viewing windows. |
| `biosplice:airlock_door` | **Containment Airlock Door** | Sealed laboratory door for Transformation Pod and containment chamber entrances. |
| `biosplice:bio_pipe` | **Bio-Fluid Pipe** | Fluid and sample conduit connecting Bio-Fluid Pumps, Vial Purifiers, Blood Extractors, DNA Extractors, and the Bio-Replicator perfusion network. |
| `biosplice:fluid_pump` | **Bio-Fluid Pump** | Draws water from adjacent water sources (2×2 infinite source recommended) into connected Bio-Fluid Pipes or Perfusion Tubing. |
| `biosplice:lab_monitor` | **Lab Console Monitor** | Displays adjacent machine telemetry and status; Shift+Right-Click to view live Lab Security Camera CCTV feeds. |
| `biosplice:lab_camera` | **Lab Security Camera** | Ceiling/wall-mounted CCTV camera linked to Lab Console Monitors. |

## DNA Extraction, Processing & Storage

| Registry ID | Display Name | Role & Mechanics |
| --- | --- | --- |
| `biosplice:dna_analyzer` | **DNA Extractor** | Core of the 3×2 DNA Extractor Rig. Holds a Bio-Vial in the open air gap above it to catch titration drops from a Bio-Grinder Press. |
| `biosplice:bio_intake_port` | **Bio-Grinder Press** | Mounted 2 blocks above a DNA Extractor (`Y+2`). Crushes mob samples into droplets that titrate down into the vial. |
| `biosplice:dna_splicer` | **DNA Fusion Splicer** | Combines Origin + Target DNA vials into a Spliced Vial, or refines two matching low-purity vials into a higher-purity vial. |
| `biosplice:vial_purifier` | **Vial Purifier** | Recycles Dirty, Wasted, DNA, or Spliced Vials back into Empty Bio-Vials using water (bucket or piped from Bio-Fluid Pump). |
| `biosplice:blood_extractor` | **Blood Extractor Station** | Standalone station — insert an Empty Bio-Vial and press `[V]` to draw your Human DNA Vial directly, or pipe to a Perfusion Reservoir (with no vial loaded) to bank Blood for the Bio-Replicator. |
| `biosplice:cryo_freezer` | **Cryo-Freezer** | Freezes Human and Spliced DNA Vials to halt decay. Hopper I/O: Top = vials, Side = ice, Bottom = output. |
| `biosplice:dna_reconfigurator` | **DNA Reconfigurator** | Modifies DNA vial properties and serves as a crafting component for the Bio-Replicator Core. |

## Transformation Pod & Suspension Rig

| Registry ID | Display Name | Role & Mechanics |
| --- | --- | --- |
| `biosplice:transformation_pod` | **Pod Controller** | Controller for the Transformation Pod multiblock; injects DNA/Spliced Vials to trigger progressive *Animorphs*-style morphing. |
| `biosplice:restraint_arm` | **Robotic Restraint Arm** | 6-way directional articulated restraint arm (wall, ceiling/downward, or floor/upward). Required in the Transformation Pod and at the 4 inner corners of the Bio-Replicator 5×5 roof (`Y+4`). Scales dynamically to hold adult or baby subjects. |
| `biosplice:stasis_helmet_rig` | **Stasis Helmet Rig** | Center ceiling suspension rig (`Y+4` center in the Bio-Replicator) that stabilizes subjects during transformation or clone growth. |

## Bio-Conveyor & Dissolution Booth

| Registry ID | Display Name | Role & Mechanics |
| --- | --- | --- |
| `biosplice:bio_conveyor_controller` | **Bio-Conveyor Controller** | Side console (`Y+1`, facing front) for the 5×6×4 Dissolution Booth. Loads Empty Bio-Vials and outputs extracted DNA Vials (hopper-compatible). |
| `biosplice:dissolution_booth_core` | **Dissolution Booth Core** | Center floor pad inside the Dissolution Booth where hydraulic presses dissolve captured subjects. |
| `biosplice:bio_conveyor_belt` | **Bio-Conveyor Belt** | Placed 3× in line leading into the Dissolution Booth Core; carries captured mobs or players inward. |
| `biosplice:bio_intake_gate` | **Bio-Intake Gate** | Front entrance ramp of the conveyor line that pulls stepping mobs or players onto the belt. |
| `biosplice:bio_emitter_arm` | **Bio-Emitter Arm** | 2 required (left and right inside the booth at `Y+1`); fires dissolution lasers at the subject. |

## Bio-Fusion Assembly

| Registry ID | Display Name | Role & Mechanics |
| --- | --- | --- |
| `biosplice:bio_fusion_controller` | **Bio-Fusion Controller** | Flush front-center controller of the 9×5×6 Twin-Chamber Bio-Fusion Assembly (two isolated 3×3×3 chambers). |

## Bio-Replicator & Wet-Lab Perfusion Network

| Registry ID | Display Name | Role & Mechanics |
| --- | --- | --- |
| `biosplice:clone_vat_controller` | **Bio-Replicator Core** | Front-center controller of the **5×6×5 Bio-Replicator** multiblock (`5×5` base, 3-tall perimeter of 48 Lab Glass or Stained Glass blocks around a `3×3×3` open interior, `5×5` suspension roof with 1 Stasis Helmet + 4 Restraint Arms + 20 Casings, topped by Uplink Dish + Router flush on the roof). Tap with an **Assembly Hammer** to seal/unseal the curved glass cylinder. Consumes `206` Bones, `100` Sterile Tissue Culture, `4` Blood Sample Syringes, and `4000 mL` Saline (`4` units) to grow a clone, then **Lyse** pumps lysate to a connected Sample Extractor. |
| `biosplice:clone_vat_intake` | **Bio-Replicator Port** | Placed anywhere in the Bio-Replicator's `5×5` base (`Y+0`). Hopper-friendly intake for Bones, Sterile Tissue Culture, Blood Sample Syringes, Lab-Grade Saline Flasks / Water Buckets, Golden Dandelion (permanent baby lock), and Empty Bio-Vials; bottom output for filled DNA Vials. Bound strictly to its owning `5×5` vat base. |
| `biosplice:clone_vat_glass_proxy` | **Replicator Vat Glass** | Internal invisible collision proxy placed automatically when the 48 glass wall blocks are sealed into the curved cylinder; restored automatically on unseal or controller break. |
| `biosplice:bio_link_router` | **Bio-Link Router** | Mounted flush on the Bio-Replicator roof (`Y+5`, behind the Uplink Dish) or indoors within `12` horizontal / `+32Y` of a Phased-Array Uplink Dish; conducts skin uplink to the Bio-Replicator Core. |
| `biosplice:uplink_dish` | **Phased-Array Uplink Dish** | Mounted flush on the Bio-Replicator roof center (`Y+5`, atop the Stasis Helmet Rig) or rooftop with clear sky access; enables online **Player** and **Link** skin lookups (**File** tab works offline). |
| `biosplice:perfusion_tubing` | **Perfusion Tubing** | `4×4 px` glass-and-copper wet-lab tubing connecting the Bio-Replicator base/ports to Tissue Autoclaves, Water Deionizers, Perfusion Reservoirs, Blood Extractors, and Sample Extractors. Dynamically renders `empty`, `saline`, `blood`, and `lysate` fluid cores via bounded BFS. |
| `biosplice:tissue_autoclave` | **Tissue Autoclave** | Sterilizes raw meat (Beef, Porkchop, Mutton, Chicken, Rabbit, Rotten Flesh) into **Sterile Tissue Culture** (`biosplice:sterile_tissue`) and automatically feeds connected Bio-Replicators through Perfusion Tubing. |
| `biosplice:water_deionizer` | **Water Deionizer** | Converts water (from buckets or adjacent water/pumps) into **Lab-Grade Saline Flasks** (`biosplice:saline_flask`, `1000 mL` each) and feeds connected Perfusion Reservoirs or Bio-Replicators. |
| `biosplice:perfusion_reservoir` | **Perfusion Reservoir** | Typed single-fluid buffer tank (`EMPTY` / `SALINE` / `BLOOD`) holding up to `16` units. Accepts Saline Flasks, Water Buckets (returns empty bucket in Survival), or Blood Sample Syringes; locks to one fluid until emptied and updates adjacent Perfusion Tubing visuals live. |
| `biosplice:sample_extractor` | **Sample Extractor** | Downstream lysate collection unit connected to the Bio-Replicator via Perfusion Tubing. Load **Empty Bio-Vials** (up to 16); when the Bio-Replicator runs **Lyse**, fills them into Clone **DNA Vials** without losing lysate on partial or blocked runs. |

## Drone Station Assembly

| Registry ID | Display Name | Role & Mechanics |
| --- | --- | --- |
| `biosplice:drone_station_core` | **Drone Station Core** | Center controller of the `3×1×3` **Drone Station** pad (`Drone Station Core` at center, at least `1` `Drone Supply Bay`, remaining slots `Bio-Lab Casing`). Tap with an **Assembly Hammer** to lock/unlock the pad. Assemble a **Lab Assist Drone** in-world as a Golem-style T-frame (`1× Bio-Lab Casing` body, `2× Robotic Restraint Arms` left/right along X or Z, topped with `1× Stasis Helmet Rig` to auto-assemble or tap with Assembly Hammer) — it consumes the 4 blocks and auto-binds to the locked station. Right-click the Core with a **Spliced DNA Vial** to task the bound drone, empty-handed to open the drone's 8-slot Slowness Potion bay, or **Shift+Right-Click** (on the Core or Drone) to cancel an active mission and return the vial. |
| `biosplice:drone_supply_bay` | **Drone Supply Bay** | Hopper-compatible 27-slot modular storage bay built into the `3×1×3` Drone Station pad. Supplies Slowness potions (any level, preserved without artificial upgrading) to the bound Lab Assist Drone and receives recovered subject armor, gear, and empty glass bottles after injection. |
