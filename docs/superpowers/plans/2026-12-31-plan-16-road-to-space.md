# Plan 16: The road to space

**Design:** `docs/superpowers/specs/2026-12-30-plan-15-voxel-colony-design.md`, §4 and §6, approved in PR #57.
**One PR.** It changes the start of the game, so the play-tester gets new baselines. Save schema v11.

## Decisions the design left open

| Question | Decision |
|---|---|
| Which buildings replace the shipyard | `SPACEPORT`. Levels 1 to 3 are its stages (pad, gantry, fuel and hangar); levels 4 and 5 build ships faster. `LANDING_PAD` comes free with a founded colony and can't be ordered |
| Who counts as a worker | Everyone. Each building wants a fixed number per level; habitats and landing pads want none |
| Who gets workers first | A building set to *First*, then *Normal*, then *Last*. Inside each, the order that keeps people alive: pumps, farms, power, mines, metal, factories, labs, fuel, spaceport |
| What short staffing does | Output, power made, power drawn and research all scale with the share of workers. A ship stops being built while its spaceport has under half its crew |
| Fuel at Earth Hub | Electrolysis splits river WATER too, once ICE is gone, and always leaves 20 days of drinking and watering |
| What finishing a chapter gives | A shipment of materials from Earth, so the next chapter can start |
| New colonies | Arrive with 20 people, a habitat and a landing pad, since a colony with nobody in it can now do nothing |
| "Steady" | The day's net isn't falling, or the store is at least nine tenths full |

## Tasks

- [ ] **1. The new types.** `WATER_PUMP`, `LANDING_PAD`, `SHIPYARD` becomes `SPACEPORT`. Specs, footprints, glyphs, stage costs. `Placement` rule for the pump: front row in water, the rest level and dry.
- [ ] **2. Ground that matters.** `Placement.groundFactor`: mines by ore tiles in reach, farms by water nearby. Used by `SiteEconomy`, said in words by the placing hint.
- [ ] **3. Workers.** `sim/Workforce`, `Building.priority`, `SetPriorityCommand`, `Limit.SHORT_STAFF`.
- [ ] **4. Research unlocks buildings.** Five techs, `sim/Unlocks`, `Construction.whyNotBuild` and `whyNotUpgrade` ask it. Dead-end check counts only what is unlocked.
- [ ] **5. The road.** `sim/Road` (chapters and their steps), `RoadPhase`, `LaunchCommand`. No ship before the first launch. The new start in `WorldGenerator`.
- [ ] **6. Save v11.** Chapter, steady days, launch, priorities. Older saves: opening done, shipyards become spaceports on ground that fits, the five techs known.
- [ ] **7. Screens.** Road to space card, locked buttons on the build bar, workers and priority on the building card, Launch button, unlocks in the tech window, the solar system closed before launch.
- [ ] **8. Models.** Pump, landing pad, spaceport in three stages and two extensions; the rocket and its launch.
- [ ] **9. Tutorial.** Rewritten around the first chapter.
- [ ] **10. Play-tester and balance.** It plays the opening. A headless runner plays 100 seeds for each style. Target: launch around day 250, and at least 95 of 100 balanced games launch.
- [ ] **11. Docs, full suite, PR.** Screenshots and a film of the first launch.
