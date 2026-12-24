# AGENTS.md

BioSplice is a Fabric mod for **Minecraft 26.3** (Java 25, unobfuscated Mojang mappings) implementing DNA extraction/splicing, *Animorphs*-style progressive morphing, and the **Bio-Replicator** cloning system.

## Commands (Windows PowerShell)

WSL has JRE-only Java (no `javac`); always run Gradle on Windows with JDK 25:

```powershell
$env:JAVA_HOME='<path-to-jdk-25>'
$env:GRADLE_USER_HOME='<path-to-gradle-home>'
.\gradlew.bat test build --no-daemon --console=plain
```

- Build output: `build/libs/biosplice-0.1.0+26.3.jar`
- **Never** touch or overwrite `<your-minecraft-mods-dir>/` — the user installs jars manually.

## Non-Negotiable Rules

- **Zero code comments**: Never write `//`, `/* */`, or Javadoc comments in Java files. Express intent through domain types, named constants, and cohesive methods.
- **Strict type-driven Java 25 & boundary-only nulls**: Use `enum`, `record`, `sealed interface`, and exhaustive `switch` expressions; keep pure math/validation testable in JUnit 5 (`src/test/java/dev/biosplice/`). Restrict `null` checks strictly to external boundaries (Minecraft/Fabric/Walkers/Cobblemon APIs, NBT/Codecs, reflection). Convert nullable external values once at the boundary into domain-named `sealed interface` ADTs (preferred over generic `Optional<T>` so type names carry domain context), and enforce non-null invariants in internal constructors.
- **Player-friendly UI copy**: Keep screen labels, tooltips, and chat messages free of technical/dev jargon; prefer 16×16 item icons + tooltips over cramped text.
- **Keep docs/UI in sync on every machine or block change**: Update `en_us.json`, `docs/blocks.md`, `LabManualScreen.java`, `BlueprintHologramRenderer.java`, block entity display names, and feedback messages together.

## Stack & Layout

- **Minecraft / Loader / Loom**: `26.3` (unobfuscated) · Fabric Loader `0.20.1` · Fabric Loom `1.20.2` (non-remapping, `splitEnvironmentSourceSets()`) · Fabric API `0.169.4+26.3`
- **Dependencies**: Woodwalkers, CraftedCore, AzureLib, Pehkui Rebuilt; `compileOnly` Jade & ModMenu; soft-reflection Cobblemon compat.
- **Source sets**:
  - `src/main/java/dev/biosplice/` — `assembly/`, `block/`, `chimera/`, `command/`, `compat/cobblemon/`, `config/`, `dna/`, `identity/`, `item/`, `menu/`, `mixin/`, `morph/`, `network/`, `registry/`, `type/`, `vat/`
  - `src/client/java/dev/biosplice/client/` — renderers, `BlueprintHologramRenderer`, `screen/` (`LabManualScreen`, `CloneVatScreen`, etc.), `identity/`, `compat/`, `mixin/`
  - `src/test/java/dev/biosplice/` — JUnit 5 unit tests (no Minecraft bootstrap needed)

## Repo Skills (`.agents/skills/`)

Load the matching skill before non-trivial work in that area:

- `.agents/skills/biosplice-multiblock-and-manual/SKILL.md` — Multiblock contracts (especially merged **Bio-Replicator**), hopper I/O, GUI icon patterns, and the Lab Manual / Hologram / Lang sync checklist.
- `.agents/skills/biosplice-morph-and-compat/SKILL.md` — Smooth Transformation Pod transitions, `TorsoEnvelopePlan`, `ExtraLimbGrowthPlan`, `VisionRemapSequence`, `RestraintAnchorMapper`, quadruped/horizontal spine & head welding, Cobblemon compat, and `/biosplice stripgear` gear handling.
- `.agents/skills/biosplice-trait-chamber-and-runtime/SKILL.md` — Stateful Trait Chamber (`TraitChamberState.HookedSession`, `TraitChamberTimelineMath`, `SubjectAnchorMath`, `TraitChamberRigRenderer`, `PostAnalyzePanel`) and runtime trait/mixin invariants (`LivingEntityUndeadTraitMixin` priority vs Walkers, `snowball_vulnerability`, unmorphed `leashable`, `IMMOBILE`).
- `.agents/skills/biosplice-mc26-build-and-verify/SKILL.md` — Windows JDK 25 Gradle workflow, MC 26.3 unobfuscated API gotchas, and verification boundaries.

## Key Reference Docs (`docs/`)

- `docs/trait-chamber-v2-spec.md` — Authoritative Trait Chamber v2 specification, 79-trait catalog, stateful session lifecycle, anchor/rig choreography, UI contracts, and runtime mixin invariants.
- `docs/morph-invariants-and-bugfixes.md` — Type-driven morph state machines (`TorsoEnvelopePlan`, `ExtraLimbGrowthPlan`, `VisionRemapSequence`, `RestraintAnchorMapper`, `headSocketAlignProgress`) and regression invariants.
- `docs/architecture-and-conventions.md` — System map, assemblies, and Java 25 type-driven standards.
- `docs/blocks.md` & `docs/ui-guidelines.md` — Multiblock contracts and player-facing UI copy rules.
