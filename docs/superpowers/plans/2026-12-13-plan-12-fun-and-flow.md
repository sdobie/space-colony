# Space Colony — Plan 12: Fun and Flow

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the first hours more fun and less fiddly: fix four balance snags (habitat size, ice into hydrogen, farm brownout, returned cargo), show days of FOOD and WATER left with a supply warning and optional auto-pause, let haulers and tankers run standing supply routes, and add twelve early goals with a Next goal readout.

**Architecture:** Balance and warnings are small changes in `BuildingCatalog`, `SiteEconomy`, `TransitPhase`, `CommandPhase` and `ProductionPhase`. Routes are a `Route` record on `Ship`, three commands, and a few branches in `TransitPhase` that issue each next leg with today's loading, fuel and transit code. Early goals are catalog entries plus `GoalState.tallies`. Auto-pause is an engine listener, outside the sim. One save schema bump (v7).

**Tech Stack:** Java 25, Gradle 9 via wrapper, JUnit 5, Swing. No new dependencies.

**Spec reference:** `docs/superpowers/specs/2026-12-13-plan-12-fun-and-flow-design.md` (sections 1–10).

**Out of scope:** credits market, workers, per-body bonuses, new event kinds beyond SUPPLY_WARNING and ROUTE_HALTED, multi-stop routes. See the design doc §1.2 and §10.

---

## Context

Plans 1–11 are on `main` (last: PR #50, 34b3486). GUI tests that build a frame need `xvfb-run -a -s "-screen 0 1400x900x24" ./gradlew test` and skip themselves when headless. CI runs the full suite under xvfb on JDK 25.

Key facts about the existing code:

- `Simulator.advance` runs Command, Transit (arrivals), Production, loading/unloading, Event, Research, Goal. `TransitPhase.loadingAndUnloading` loads a LOADING ship's manifest at 25 a day (`LOAD_RATE`), departs when it is aboard, draws the trip's fuel from the origin (`drawFuel`, hydrogen first), and aborts to IDLE returning cargo with no cap check when fuel falls short. UNLOADING stops at the destination's cap and goes IDLE when empty.
- `CommandPhase.applyDispatch` validates with `cargoOverflow` and `fuelShortfall` and parks the manifest in `Transit.cargoSnapshot` with `PENDING_ARRIVAL_TICK`. `applyRetireShip` merges docked cargo and tank fuel into the dock with no cap check.
- `ProductionPhase` clips stocks to `stockpileCap` with a `StorageFull` ledger line; `PopCapBreakdown` computes the cap from `siteBase` (Earth Hub 200, new colonies 100) plus `HABITAT_CAP × level`.
- `SiteEconomy` charges `BuildingCatalog.POWER_DRAW × level` for every non-power building; the farm asks `level × FARM_BIOMASS × powerFactor` and multiplies FOOD by `powerFactor` again via `biomassConsumed / (level × FARM_BIOMASS)`. Fuel plants run after farms.
- `Outlook.of(stock, cap, net)` gives days to empty; `ColonyListPanel.rowColor` already uses it at 10 days.
- `GoalPhase` pays `creditReward` and `researchReward`; `GoalsModal` groups by `GoalCategory`.
- `Options` is a record persisted by `OptionsStore`; `Engine.setSpeed` fires `SpeedChanged`.
- `ContinuousPlayTester` logs `GOAL` lines and counts `GoalCatalog.all().size()`.

---

## File Structure

### Create

```
src/main/java/spacecolony/sim/Route.java
src/main/java/spacecolony/sim/commands/SetRouteCommand.java
src/main/java/spacecolony/sim/commands/StopRouteCommand.java
src/main/java/spacecolony/sim/commands/ResumeRouteCommand.java
src/main/java/spacecolony/engine/AutoPause.java
src/test/java/spacecolony/sim/{HabitatCapTest, ElectrolyzerTest, FarmBrownoutTest, ReturnedCargoTest,
    SupplyWarningTest, RouteTest, EarlyGoalsTest}.java
src/test/java/spacecolony/engine/AutoPauseTest.java
```

### Modify

- `sim/BuildingType`, `BuildingCatalog`, `Ship`, `Site`, `EventKind`, `GoalCategory`, `GoalCatalog`, `GoalState`, `economy/SiteEconomy`, `economy/BuildForecast` (copy new fields), `phases/TransitPhase`, `CommandPhase`, `ProductionPhase`, `GoalPhase` (unchanged logic; tallies are bumped elsewhere)
- `save/SaveFile` (v7)
- `options/Options`, `OptionsStore`; `ui/dialogs/OptionsDialog`, `DispatchShipDialog`; `ui/ColonyListPanel`, `TopBar`, `GoalsModal`, `DetailPanel`, `SystemMapPanel`, `GameIcons`/`BuildingGlyphs` (electrolyzer glyph); `ui/tutorial/TutorialController` (auto-pause off)
- Tests: `ProductionParityTest` fixture if needed, `OptionsStoreTest`, `SaveRoundTripTest`, goal and panel tests that count goals or categories; `ContinuousPlayTester` (+ its tests)
- Docs: design doc status line; game-design spec §3.5 (electrolyzer, habitat), §3.7 (routes), §3.9 (goals)

---

## Tasks

Part A (1–4) balance. Part B (5–7) warnings and auto-pause. Part C (8–9) early goals. Part D (10–13) routes. Part E (14) drivers, docs, PR. Every task ends with `./gradlew test` green and a commit in the `feat(<pkg>): …` style. Parts A–C don't depend on D; if Steve picks two PRs (design §9.3.5), the first PR ends after Task 9 plus the Task 14 steps that apply.

### Task 0: Branch

- [ ] Work on the thread branch restarted from the latest `main` after the design PR merges.

## Part A — Balance

### Task 1: Bigger habitats

- [ ] **Step 1: Failing test** `HabitatCapTest`: Earth Hub (base 200) with one L5 habitat caps at 950; with `colony-mgmt-i` at 1,140; a new colony (base 100) with an L1 habitat at 250.
- [ ] **Step 2:** `HABITAT_CAP = 150`. Fix tests that hard-code 100-per-level caps (search `HABITAT_CAP` and literal caps such as 300/700 in tests). Regenerate the parity fixture only if it changes, and note why in the commit. Commit `feat(sim): habitats hold 150 per level`.

### Task 2: Electrolysis plant

- [ ] **Step 1: Failing tests** `ElectrolyzerTest` (design §8.1).
- [ ] **Step 2: Implement.** `BuildingType.ELECTROLYZER`; constants `ELECTROLYZER_ICE = 2.0`, `ELECTROLYZER_HYDROGEN = 1.0`, draw `2 × POWER_DRAW`; spec "Electrolysis plant", cost `BuildCost.of(25, 10, 5)`, summary per design §3.2. `SiteEconomy`: power demand uses `BuildingCatalog.get(type).powerDrawPerLevel()` instead of the constant; electrolyzers are collected like fuel plants and run after the main loop (after refineries), consuming ICE with `consume` and producing HYDROGEN with `produce`, scaled by `powerFactor`, with `inputLimit` naming ICE. `BuildForecast` and the build dialog pick it up from the catalog. Add a glyph (two droplets and a spark) to `BuildingGlyphs`. Commit `feat(sim): electrolysis plant turns ice into hydrogen`.

### Task 3: Farm brownout counted once

- [ ] **Step 1: Failing test** `FarmBrownoutTest`: power factor 0.5 with ample biomass and water → FOOD = 0.5 × full; power 1.0 unchanged; short biomass at full power unchanged.
- [ ] **Step 2:** In the FARM case use `biomassConsumed / Math.max(1e-6, biomassAsked)` for the share. Run `ProductionParityTest`; if it fails only on brownout days, regenerate the fixture and say so in the commit. Commit `fix(sim): a brownout cuts farm food once, not twice`.

### Task 4: Returned cargo respects storage

- [ ] **Step 1: Failing tests** `ReturnedCargoTest` (design §3.4): abort with a nearly full stock keeps the excess aboard, ship IDLE, message has "stays aboard (storage full)"; retire with a full stock emits "… lost (storage full)" and no event when nothing is lost; after either, no stock exceeds its cap.
- [ ] **Step 2: Implement** a shared helper `Site.accept(Resource r, double amount) → double accepted` (up to `cap − stock`), used by the abort path, `applyRetireShip` and `drainTank`. Commit `fix(sim): returned cargo never overfills storage`.

## Part B — Warnings and auto-pause

### Task 5: Supply warning event

- [ ] **Step 1: Failing tests** `SupplyWarningTest` (design §8.1).
- [ ] **Step 2: Implement.** `EventKind.SUPPLY_WARNING`; `Site.supplyWarned` (`EnumSet<Resource>`). In `ProductionPhase` after the day's report and cap clip, for FOOD and WATER: `Outlook o = Outlook.of(stock, cap, report.net(r))`; warn when `o` is `Empty` or `EmptyIn(d ≤ 10)` and `r ∉ supplyWarned`; remove `r` when `o` is `Steady`, `Full`, `FullIn`, or `EmptyIn(d > 20)`. Message per design §4.2, site id set. Commit `feat(sim): warn when a colony is about to run short`.

### Task 6: Days left on colony cards

- [ ] **Step 1: Failing tests** for a static `ColonyListPanel.daysLeft(Site, Resource)` → `Optional<Integer>` (falling and ≤ 99 days) and `daysLeftColor(int)` (FOREGROUND > 30, WARNING ≤ 30, ERROR ≤ 10); tooltip text.
- [ ] **Step 2: Implement.** Draw "38d" right-aligned in each gauge's slot, shortening the bar by the label width. Fits the 62-px card and the left column width. Commit `feat(ui): colony cards show days of food and water left`.

### Task 7: Auto-pause

- [ ] **Step 1: Failing tests** `AutoPauseTest` and `OptionsStoreTest` (design §8.2).
- [ ] **Step 2: Implement.** `enum AutoPauseGroup { SHORTAGE, DISASTER, FINISHED }` with its kinds (design §4.3) in `engine`. `Options` gains `EnumSet<AutoPauseGroup> autoPause` (defaults SHORTAGE, DISASTER; add a `with…` method; `restoredDefaults` resets it). `OptionsStore` writes `autoPause=SHORTAGE,DISASTER`. `AutoPause implements EngineListener`: on `WorldChanged(tick)` scan `world.recentEvents` for events with that tick; if one matches, `engine.setSpeed(PAUSED)` and store `reason` (the event message); clear `reason` on any `SpeedChanged` to a running speed. `Engine.advanceSilently` sets a flag so it is skipped. `TopBar` shows "Paused: …" in the date label's tooltip and a short form beside the speed buttons. `OptionsDialog` gets the three checkboxes. `TutorialController` turns it off until the tutorial ends. Commit `feat(engine): optional auto-pause on shortages and disasters`.

## Part C — Early goals

### Task 8: Tallies and the twelve goals

- [ ] **Step 1: Failing tests** `EarlyGoalsTest` (design §8.1), one per goal: before the trigger not achieved, after it achieved and paid.
- [ ] **Step 2: Implement.** `GoalState.tallies` (`TreeMap<String, Long>`, `bump(key)`, `get(key)`). Bump `buildings` and `upgrades` where `ProductionPhase` completes construction (level 1 is a new building, higher levels an upgrade, as in the BUILDING_COMPLETED message), `shipsBuilt` where a ship completes, `deliveries` when UNLOADING moves cargo at a site other than the transit's origin site (once per arrival, not per resource), `routeTrips` in Task 11. `GoalCategory.GETTING_STARTED` first in the enum. Add the goals in design §6.1 order *before* today's goals so catalog order is the chain. `water-positive` reads `lastDay.net(WATER) ≥ 0` for a site with population > 0 and an intact refinery; `first-fuel` reads `lastDay` produced HYDROGEN or SYNFUEL > 0; `first-survey` is `surveyedBodies` containing anything but `earth`. `GoalCatalog.nextGoals(w, n)`. Commit `feat(sim): twelve early goals`.

### Task 9: Next goal readout and Goals window

- [ ] **Step 1: Failing tests:** `TopBar` readout text for a fresh world ("Next: Break Ground") and after it is achieved; clicking opens the Goals window; `GoalsModal` lists *Getting started* first and a *Next up* list of three.
- [ ] **Step 2: Implement** with the existing `ProgressBar` component. Update `ContinuousPlayTester`'s style goal orders to start with the chain where it fits each style, and its tests. Commit `feat(ui): next goal readout`.

## Part D — Supply routes

### Task 10: Route data, commands and save

- [ ] **Step 1: Failing tests:** SetRoute validation (docked idle hauler OK; colonizer, explorer, in-transit, unknown colony, same colony both ends, overflow either way, round-trip fuel shortfall refused with the dispatch messages); StopRoute and ResumeRoute state changes; save round trip of a ship mid-route on each leg and a halted one; v6 save loads with no routes.
- [ ] **Step 2: Implement** `Route`, `LeaveRule`, `RouteLeg`; `Ship.route`, `routeLeg`, `routeHalt`, `tripsCompleted`, `loadingDays`. `CommandPhase.applySetRoute` sets the route and enters LOADING for OUTBOUND exactly as `applyDispatch` does (reuse a shared `startLoading(ship, dest, manifest)`); `fuelShortfall` gets an overload for a round trip (outbound mass there, inbound mass back, arrival positions). Dispatch and retire of a routed ship are refused with "Stop its route first" (the UI asks and sends StopRoute first). Save schema 7 with optional fields. Commit `feat(sim): supply route data and commands`.

### Task 11: Routes in transit

- [ ] **Step 1: Failing tests** `RouteTest` (design §8.1), driving `Simulator.advance` on a seeded world with Earth Hub and a Mars colony.
- [ ] **Step 2: Implement** in `TransitPhase.loadingAndUnloading`:
  - LOADING: count `loadingDays`; with `AFTER_5_DAYS` treat the manifest as filled at 5 days. On a routed ship at home, the fuel drawn is outbound cost plus the inbound estimate (`estimateFuelBodies` for the inbound mass, from the away body at arrival); at away, burn from the tank, draw the shortfall. On shortfall, a routed ship keeps its cargo aboard, sets `routeHalt`, emits ROUTE_HALTED and stays docked in IDLE with the route intact.
  - UNLOADING: if a routed ship moved nothing this day and still has cargo, stop unloading (emit the storage-full warning once per visit).
  - When unloading ends on a routed ship (empty, or stopped as above): if `routeHalt == null` and the route is still set, flip `routeLeg`, bump `tripsCompleted` and `tallies.routeTrips` on arriving home, and start loading the next leg via `startLoading` the same tick. Cargo already aboard counts toward the manifest (loading already compares `cargo` with the target).
  - StopRoute on a ship in transit or unloading: route cleared, the leg finishes, ship idles as today.
- [ ] **Step 3:** `DeterminismTest` with a route running. Commit `feat(sim): ships run supply routes`.

### Task 12: Route UI

- [ ] **Step 1: Failing tests** per design §8.2 for `DispatchShipDialog` (checkbox, *Bring back* column, *Leave* choice, colony-only destination, round-trip fuel line, sends `SetRouteCommand`), `ColonyListPanel.shipStatusText` ("↻ Earth Hub ⇄ Mars Base · → Mars 12d", "↻ halted: fuel"), `DetailPanel` route section text and buttons.
- [ ] **Step 2: Implement.** Right-column content fits 330 px or wraps (PR #28 rule). *Edit* reopens the dialog prefilled when the ship is home and idle or halted; otherwise it is greyed with the tooltip "Edit when the ship is home". Commit `feat(ui): set up and watch supply routes`.

### Task 13: Route lines on the map

- [ ] Draw each route as a dashed line between the two bodies' current positions in the ship's class colour at 40% alpha, under ships and labels; tooltip on hover names the ship and the colonies. Paint smoke test with two routes. Commit `feat(ui): supply routes on the system map`.

## Part E — Drivers, docs, PR

### Task 14

- [ ] `ContinuousPlayTester`: balanced, expander and industrialist set up a route (water or food out, ice or nothing back) once a second colony exists, and build an electrolysis plant when hydrogen is low and ice is spare; neglectful and chaotic don't. Add the invariants in design §7. Run one balanced and one expander seed for 720 days locally and report in the PR: goals reached (compare with the nine seeds on 34b3486, where none got past *Settle Mars*), route trips, halts, and whether any colony collapsed.
- [ ] Screenshots under `/mnt/project-files/plan-12-fun-and-flow/`: colony cards with days-left labels in all three colours, the top bar with Next goal and a pause reason, the Goals window, the dispatch dialog with a route, a ship card and detail panel on a route, the system map with route lines, the electrolysis plant in the build dialog. Add a `./gradlew funAndFlowShot` driver like the earlier plans.
- [ ] Update the design doc status line and the game-design spec (§3.5, §3.7, §3.9).
- [ ] Full `xvfb-run … ./gradlew test`, open the implementation PR, drive CI green.
