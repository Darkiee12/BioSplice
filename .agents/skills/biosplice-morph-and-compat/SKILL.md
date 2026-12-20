---
name: biosplice-morph-and-compat
description: Work on BioSplice Transformation Pod animations, partial morph rendering, quadruped spine tilt, Cobblemon compatibility, and morphed-player gear recovery.
---

# BioSplice Morphing, Rendering & Mod Compat

## Transformation Pod Visual Smoothness

- Files: `src/client/java/dev/biosplice/client/ClientMobModelMorpher.java`, `src/client/java/dev/biosplice/client/BioSpliceMorphLayer.java`.
- **Never hard-snap** the mob torso or limbs at the end of a pixel-infusion stage.
- Blend torso emergence smoothly using gradual alpha fade (`0.52 -> 0.92`) paired with center-pivoted scale emergence (`0.78 -> 1.0`) so pixelation spread transitions organically into the target mob model.

## Quadruped Spine Tilt & Cobblemon Compat

- Files: `src/main/java/dev/biosplice/compat/cobblemon/CobblemonCompatAdapter.java`, `src/main/java/dev/biosplice/morph/MorphProportionMath.java`.
- Cobblemon is integrated via soft reflection (no hard compile dependency).
- Many quadruped Pokémon (e.g., Flareon and Eeveelutions) have relatively square hitboxes where a high width/height threshold fails to classify them as quadrupeds, leaving the player standing upright during the spine-change phase.
- Keep **both** safeguards intact:
  1. Explicit `QUADRUPED_POKEMON` species set in `CobblemonCompatAdapter.java`.
  2. Hitbox width/height fallback threshold at `1.05f` (do not raise back to `1.35f`).
- When adjusting proportion/pose math, verify against `MorphProportionMathTest.java` and `TransformProgressEngineTest.java`.

## Attached Mob Gear & Emergency Recovery

- Files: `src/main/java/dev/biosplice/command/BioSpliceCommands.java`, `src/main/java/dev/biosplice/morph/MorphInteractionManager.java`.
- Players transformed into mobs with player-attached gear (wolf armor, horse armor, saddles, saddlebags) should **not** get a casual self-remove keybind (it reduces gameplay fun).
- Emergency recovery is handled via `/biosplice stripgear [targets]`. Preserve this command when changing morph gear attachment logic.

## Type-Driven & Zero-Comment Standard

- Zero `//` or `/* */` comments anywhere in Java source files.
- Model morph stages, gear slots, and compat results with Java 25 `enum`, `record`, and `sealed interface` types plus exhaustive `switch` expressions.
- Keep pure math and state-machine logic decoupled from Minecraft runtime singletons so `src/test/java/dev/biosplice/` runs fast in JUnit 5.
