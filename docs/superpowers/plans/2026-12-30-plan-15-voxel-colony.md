# Space Colony: Plan 15, The Colony View

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make a 3D voxel view of the colony the centre of the game, with buildings placed on its land and seen going up. Economy numbers don't change in this plan.

**Architecture:** A small software voxel renderer with no Swing or simulation imports; a pure land generator; placement rules in `sim`, enforced by `CommandPhase` and asked by the UI; a Swing panel that turns a `Site` into meshes. Save schema v10.

**Tech Stack:** Java 25, Gradle 9 via wrapper, JUnit 5, Swing. No new dependencies.

**Spec reference:** `docs/superpowers/specs/2026-12-30-plan-15-voxel-colony-design.md` (§3, §4, §5, §8, §9).

**Out of scope:** pumps, workers, tech gating, the spaceport and its chapters (Plan 16); walkers with jobs, stock piles, event effects, day and night (Plan 17); landscapes for other body types beyond a plain recoloured one (Plan 18).

---

## Context

- The prototype in `src/test/java/spacecolony/prototype` has a working renderer, land, models, placement ghost and camera. Move what works, test it, delete the rest in Task 9.
- `Construction.SLOTS` is used by `whyNotBuild`, the detail panel, `BuildBuildingDialog`, the play-tester and tests.
- `ProductionParityTest` places buildings directly: buildings with no position must still produce.
- `MainViewPanel` swaps cards on `EngineEvent.ViewChanged`; the tutorial targets `BodyViewPanel.TARGET_SPHERE` and `detail.buildBuilding`.
- `Engine` runs on the EDT. The renderer thread must read an immutable snapshot taken on the EDT, never the `World`.
- GUI tests need `xvfb-run -a -s "-screen 0 1400x900x24" ./gradlew test`.

## Files

**Create:** `voxel/{Mesh,VoxelModel,VoxelRenderer,Camera}`, `world/ColonyMap`, `sim/{Placement,Footprint}`, `ui/colony/{ColonyViewPanel,ColonyScene,BuildBar,BuildingModels,ColonySnapshot}`; tests for each; `playtest/ColonyViewDriver`.

**Modify:** `sim/{Building,Construction}`, `sim/commands/BuildBuildingCommand`, `sim/phases/CommandPhase`, `world/WorldGenerator`, `save/SaveFile`, `engine/EngineEvent` (`COLONY_VIEW`), `ui/{MainViewPanel,DetailPanel,SpaceColonyFrame}`, `options/Options`, `tutorial/TutorialScript`, `ContinuousPlayTester`, `build.gradle.kts`.

---

## Tasks

Every task starts with its failing tests and ends green with a commit.

### Task 0: Branch

- [ ] Restart the thread branch from the latest `main` after this design has merged.
- [ ] Read the frame time from Steve's Mac if he has run the prototype. If moving the camera takes over 40 ms, make *Fast* the default detail and say so in the PR.

### Task 1: Renderer

- [ ] Tests: nearer face hides farther; back faces skipped; a box shades the ground on the side away from the sun; `pick` returns the point under a pixel; resizing works.
- [ ] `voxel/` from the prototype's `Mesh`, `Vox`, `Raster`, with `Camera` split out.
- [ ] Commit `feat(voxel): software renderer for voxel scenes`.

### Task 2: Land

- [ ] Tests: repeatable for a seed; 200 seeds have a clearing that fits one of each building; Earth has a river and reachable ore; other rocky bodies have no water or trees.
- [ ] `world/ColonyMap`.
- [ ] Commit `feat(world): a tile map for every colony`.

### Task 3: Placement rules

- [ ] Tests: overlap, slope, water, edge and ore rules with their words; turning swaps width and depth; `bestSpot` always finds a legal spot while there is one.
- [ ] `Footprint` per type, `Placement`, `Building.x/z/turn`, the wider `BuildBuildingCommand`, enforcement in `CommandPhase`. Remove `SLOTS`. A command with no position uses `bestSpot`.
- [ ] `WorldGenerator` and founding place their starting buildings.
- [ ] Commit `feat(sim): buildings stand on the land`.

### Task 4: Save schema v10

- [ ] Tests: round trip of positions; a v9 save loads with every building placed and none overlapping; loading twice gives the same places; determinism.
- [ ] Commit `feat(save): schema v10 for building positions`.

### Task 5: Models

- [ ] Tests: every `BuildingType` has a model that fills its footprint and no more; levels 1 to 5 differ.
- [ ] `BuildingModels`: the prototype's seven existing types and its storage yard (as the depot), plus new furnace, fuel plant, electrolysis plant and shipyard models. Scaffolding, crane, damaged look.
- [ ] Commit `feat(ui): voxel models for every building`.

### Task 6: The colony view

- [ ] Tests: the scene follows a `Site` (new, half-built, damaged, demolished); clicking a building selects it; hidden means no drawing; a snapshot shares nothing mutable with the `World`.
- [ ] `ColonySnapshot`, `ColonyScene`, `ColonyViewPanel` with camera controls, a render thread capped at 30 frames a second, self-laying paths, strolling people, working wheels and smoke.
- [ ] Colony / Planet / Solar system tabs in `MainViewPanel`. New games open on the Colony tab; selecting a colony switches to it.
- [ ] *Colony detail* in Options.
- [ ] Commit `feat(ui): the colony in 3D`.

### Task 7: Build bar

- [ ] Tests: bar shows cost and why a building can't be afforded; the ghost's reason equals `Placement`'s; click, turn, cancel, shift-click.
- [ ] `BuildBar` with the forecast from `BuildBuildingDialog` on hover; the detail panel shows the selected building with its actions; remove the dialog and the slot count.
- [ ] Commit `feat(ui): place buildings in the colony`.

### Task 8: Tutorial

- [ ] Point the look-at-your-base and build-a-lab steps at the new view and bar; `TutorialTargetsTest`.
- [ ] Commit `feat(tutorial): build in the colony view`.

### Task 9: Play-tester, docs, PR

- [ ] The play-tester builds through `bestSpot`; new check that no buildings overlap and all are on legal land.
- [ ] Run one seed of each style for 720 days with no violations.
- [ ] Screenshots and a short film in `/mnt/project-files/voxel-colony/`; frame times in the PR.
- [ ] Delete the prototype and its Gradle task. Update the game-design spec's view and building sections, and this design's status line.
- [ ] Full suite, open the implementation PR, drive CI green.
