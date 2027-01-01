# Plan 18: Other worlds

**Design:** `docs/superpowers/specs/2026-12-30-plan-15-voxel-colony-design.md`, §2 and §4, approved in PR #57.
**One PR.** New land and new looks for every world but Earth. No rule or save format changes.

## Decisions the design left open

| Question | Decision |
|---|---|
| Which worlds look alike | Mars, Venus, Mercury, Io, Europa and Jovian are each their own; the three belts share one kind of land, each with its own shape |
| What stays the same everywhere | A level clearing with the depot in it, and hills with ore behind, so every world is as easy to build on as now |
| What the land does to the rules | Lava, ravines and empty space can't be built on or walked over. Nothing else changes, and Earth's land is exactly as it was |
| Colonies in saved games | A building whose ground is no longer level is moved to a good spot when the game loads |
| How you colonize a gas giant | On a floating platform above the clouds. Gas vents take the place of ore |
| Building looks | The same modern shapes in each world's materials, and nothing living outdoors: crops grow under hoops, the garden under a dome, roofs are covered with local soil |

## Tasks

- [x] **1. Land.** `world/Terrain`; `ColonyMap` makes each kind, with lava and empty space. `Placement` refuses both. Buildings on ground that changed are moved on load.
- [x] **2. Looks.** `Look`: ground, cliffs, sky, air and sun of each world. Stars by day where there is no air, and Jovian in the sky of its moons.
- [x] **3. Things on the land.** Ice spires, basalt, sulphur mounds, boulders, platform fittings.
- [x] **4. Buildings.** `Style`: each world's walls, roofs and accents.
- [x] **5. Weather.** Blowing dust, a volcano's plume, geysers, drifting rocks, clouds below the platform.
- [x] **6. Tests, frame times, pictures, docs, PR.**

## How it came out

- Drawing a world takes 27 to 32 ms a frame at 1460 × 1200 on the cloud machine, no slower than Earth.
- Earth's land is unchanged, and a test holds it to that.
- `./gradlew colonyShot` also films the seven other worlds.
