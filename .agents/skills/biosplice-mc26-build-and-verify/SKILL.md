---
name: biosplice-mc26-build-and-verify
description: Build, test, and verify BioSplice on Minecraft 26.3 (Java 25, Fabric Loom 1.20.2) via Windows PowerShell without hitting WSL JRE failures or touching Lunar Client mods.
---

# BioSplice MC 26.3 Build & Verification

## Exact Build & Test Command

Run in Windows PowerShell with working directory `<repo-root>`:

```powershell
$env:JAVA_HOME='<path-to-jdk-25>'
$env:GRADLE_USER_HOME='<path-to-gradle-home>'
.\gradlew.bat test build --no-daemon --console=plain
```

- **Why Windows PowerShell**: WSL only has a Java 25 JRE (no `javac`), so Gradle compilation fails in WSL.
- **Long builds**: If `pc_run_command` promotes Gradle to a background job, wait on the `job_id` via `pc_bg_command(action='wait', ...)` until `exit_code == 0` and `BUILD SUCCESSFUL` appears in the tail.
- **Output Jar**: `build/libs/biosplice-0.1.0+26.3.jar`.

## Hard Safety Boundaries

- **NEVER** modify, copy into, or delete files in `<your-minecraft-mods-dir>/`.
- Always finish code edits with a passing `test build` before reporting completion.

## Minecraft 26.3 & Fabric Loom Notes

- **Unobfuscated Mojang mappings**: Fabric Loom `1.20.2` uses non-remapping mode (`net.fabricmc.fabric-loom`). Do not use Yarn or Intermediary names.
- **Split environment source sets**: `loom { splitEnvironmentSourceSets() }` separates `src/main` (common/server) from `src/client` (client-only renderers, screens, client mixins). Never import client classes from `src/main`.
- **26.3 Rendering / GUI APIs**:
  - `PoseStack.mulPose(...)` takes `Matrix4fc` (not raw `Quaternionf`): wrap rotations in `new Matrix4f().rotate(Axis.XP.rotationDegrees(...))` or `new Matrix4f().rotationZ(...)`.
  - Screens override `extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick)` and `mouseClicked(MouseButtonEvent event, boolean doubleClick)`.
  - World-level render hooks use `LevelRenderEvents.COLLECT_SUBMITS`.
  - Block entity / screen updates must compile against both `:compileJava` and `:compileClientJava`.
