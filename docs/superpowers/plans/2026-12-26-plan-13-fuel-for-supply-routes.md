# Space Colony — Plan 13: Fuel for Supply Routes

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Supply routes keep running: freight ships burn half the fuel, fuel plants make twice the synfuel without starving the farms, and route ships wait for fuel instead of halting.

**Architecture:** Two constants and a reserve in the economy, a per-class factor in the one trip-cost formula, and a waiting branch in `TransitPhase` that replaces the route fuel halt. One new saved field (schema v8). UI text changes on the ship card, ship panel and dispatch dialog.

**Tech Stack:** Java 25, Gradle 9 via wrapper, JUnit 5, Swing. No new dependencies.

**Spec reference:** `docs/superpowers/specs/2026-12-26-plan-13-fuel-for-supply-routes-design.md`.

**Out of scope:** the hub's water shortage, electrolysis changes, credits, slots, multi-stop routes.

---

## Context

- `TransitPhase.fuelCostBetweenBodies` is the only trip-cost formula; departures, estimates, the dispatch dialog and the debug overlay all go through it.
- `TransitPhase.loadingAndUnloading` computes `cost` and `want = cost + returnFuel(...)`, draws fuel, then halts a routed ship only when the tank is below `cost`. That is why ships leave home without return fuel.
- `SiteEconomy.run` handles fuel plants after every farm. `BuildForecast` runs the same code on a copy, so build previews follow.
- `drawFuel` moves whatever the colony has, up to the amount asked, into the tank, so calling it daily fills a waiting ship.
- GUI tests need `xvfb-run -a -s "-screen 0 1400x900x24" ./gradlew test`. CI does the same on JDK 25.

## Files

**Modify:** `sim/ShipClass`, `sim/Ship`, `sim/BuildingCatalog`, `sim/economy/SiteEconomy`, `sim/economy/Limit` (and wherever limits are turned into text), `sim/phases/TransitPhase`, `sim/phases/CommandPhase`, `save/SaveFile`, `ui/ColonyListPanel`, `ui/DetailPanel`, `ui/SystemMapPanel`, `ui/dialogs/DispatchShipDialog`; tests `FuelPlantTest`, `RouteTest`, `RouteUiTest`, `RefuelTest`, `TransitFuelCostTest`, `FuelsTest`, `SaveFileSchemaTest`, `ContinuousPlayTester`.

**Create:** `src/test/java/spacecolony/sim/FreightFuelTest.java`.

---

## Tasks

Every task ends with its tests green and a commit. The full suite runs in Task 7.

### Task 0: Branch

- [ ] Restart the thread branch from the latest `main` after the design PR merges.

### Task 1: Freight ships burn half

- [ ] **Failing test** `FreightFuelTest` (design §6).
- [ ] **Implement:** `ShipClass.fuelFactor()` (HAULER and TANKER 0.5, others 1.0), multiplied into `fuelCostBetweenBodies`. Update tests that hard-code hauler or tanker costs; colonizer and explorer expectations must not change.
- [ ] Commit `feat(sim): haulers and tankers burn half the fuel`.

### Task 2: Fuel plant output and planting reserve

- [ ] **Failing tests** in `FuelPlantTest`: 2 SYNFUEL per BIOMASS; stops at `10 × FARM_BIOMASS × Σ farm levels`; damaged farms count; no farms, no reserve; the 40-day damaged farm recovers.
- [ ] **Implement:** `FUEL_PLANT_SYNFUEL = 2.0`, new `FARM_RESERVE_DAYS = 10`. In the fuel-plant loop cap the amount taken at `max(0, stock − reserve)`. `Limit.RESERVED` when the reserve is the binding limit, with its text. Update the fuel plant's summary: "Brews synfuel from biomass the farms don't need, and always leaves them ten days of planting."
- [ ] Commit `feat(sim): fuel plants make more and leave the farms their seed`.

### Task 3: Route ships wait for fuel

- [ ] **Failing tests** in `RouteTest` (design §6); replace the current halt-and-resume test.
- [ ] **Implement:** add `Ship.fuelWaitDays`. In the LOADING branch, for a routed ship whose tank is below `want` after `drawFuel` (`want` is `cost` alone on the inbound leg), increment `fuelWaitDays`, emit the event when it reaches 5, and stay LOADING. Reset it on departure, `startLoading` and stop. Don't let `loadingDays` or the manifest check undo a load already aboard. Add `TransitPhase.routeFuelNeed(World, Ship)` returning today's `want` for the UI.
- [ ] One-way dispatches keep today's abort.
- [ ] Commit `feat(sim): route ships wait for fuel and leave by themselves`.

### Task 4: Save schema v8

- [ ] **Failing tests** in `SaveFileSchemaTest`: `fuelWaitDays` round trip; a v7 save with a fuel-halted route loads as LOADING with `routeHalt` null and its cargo intact; determinism with a waiting ship.
- [ ] **Implement:** optional field, `SCHEMA_VERSION = 8`. After loading a version below 8, a routed IDLE ship with `routeHalt` set and docked at `route.loadAt(routeLeg)` clears the halt and calls `TransitPhase.startLoading`.
- [ ] Commit `feat(save): schema v8 for waiting routes`.

### Task 5: What the player sees

- [ ] **Failing tests** in `RouteUiTest`: ship card, ship panel and map tooltip text while waiting; the dispatch dialog's fuel line, amber when the colony makes less than the route burns.
- [ ] **Implement** design §3.2 and §4. The round trip's days are the two `estimateArrival` legs plus loading and unloading at 25 a day. *Resume* shows only when `routeHalt` is set. Text in the right column must fit 330 px or wrap.
- [ ] Commit `feat(ui): show routes waiting for fuel and what a route burns`.

### Task 6: Play-tester

- [ ] When hub fuel value is under 300 after day 60, build a fuel plant before adding farms. With no free slot, BIOMASS over 150 and three or more mines, deepen one mine and demolish the smallest. Upgrade the plant to at most level 3 while BIOMASS is over 200.
- [ ] Drop the *Resume* move. New invariants: a routed ship never leaves home with less than the return estimate in its tank after the outbound burn; a fuel plant never takes BIOMASS below the reserve.
- [ ] Commit `test(playtest): play-tester makes fuel for its routes`.

### Task 7: Check, docs, PR

- [ ] Repeat the design §5 comparison headless on the real code: 60 seeds each of balanced and expander, 1,080 days. **Target:** routed ships wait under 30% of their days, none is stranded away, and hub collapses don't rise. If it misses, report it in the PR rather than tuning silently.
- [ ] Run one balanced and one expander seed through the full `ContinuousPlayTester` for 720 days with no violations.
- [ ] Screenshots in `/mnt/project-files/plan-13-fuel/`: a ship waiting for fuel, and the route form with the fuel line in both colours.
- [ ] Update this design's status line and the game-design spec (§3.5 fuel plant, §3.6 synfuel, §3.7 ships and routes).
- [ ] Full `xvfb-run … ./gradlew test`, open the implementation PR, drive CI green.
