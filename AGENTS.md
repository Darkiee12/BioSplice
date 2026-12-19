# AGENTS.md

Fabric mod for Minecraft **26.3** (unobfuscated) implementing a sci-fi DNA analysis and *Animorphs*-style partial morphing system powered by Woodwalkers, AzureLib, and Pehkui Rebuilt.

## Commands

```bash
./gradlew build
./gradlew runClient
./gradlew runServer
./gradlew runDatagen
./gradlew genSources
```

## Canonical Docs

- Product & technical contract: `docs/SPEC.md`
- Phased implementation checklist: `docs/PLAN.md`

## Stack & Dependencies

- **Minecraft**: `26.3` (unobfuscated; do not use Yarn/Intermediary remapping)
- **Gradle Plugin**: `net.fabricmc.fabric-loom` (non-remapping)
- **Fabric API**: `0.169.4+26.3`
- **Woodwalkers**: `fabric-8.4.0` (with **CraftedCore** `fabric-8.3.2`)
- **AzureLib**: `4.1.13`
- **Pehkui Rebuilt**: `3.9.1+26.3`
- **Optional Interop**: Jade (`26.3.5+fabric`), JEI (soft plugin), Team Reborn Energy API (soft adapter)
