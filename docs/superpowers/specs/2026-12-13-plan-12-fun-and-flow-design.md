# Plan 12 — Fun and Flow: Balance Fixes, Supply Warnings, Supply Routes, Early Goals

**Date:** 2026-12-13
**Status:** Implemented (Plan 12) with the §9.3 defaults (save schema v7). Deviations: a route ship takes 1.25 × the estimated return-trip fuel at home, because the estimate ran slightly short; two new event kinds, CARGO_LOST (a retired ship's goods that don't fit) and STORAGE_FULL (a route ship that can't unload, which does not pause the game); supply warnings are checked before the day's population change, so an empty outpost that gains its first colonist doesn't warn; auto-pause lives in the engine (`engine.AutoPause`) rather than a listener, and the tutorial turns it off; ship messages and the ship panel now name colonies rather than show their ids. Play-tester finding: routes start and earn Supply Line, but the hub's HYDROGEN runs low by day ~450 and most routes then halt for fuel; the electrolysis plant rarely helps because the hub refines all its ICE into WATER.
**Project root:** `/Users/steve/projects/space-colony/`
**Predecessor:** Plans 1–11 merged to `main` (last: PR #50, 34b3486). Save schema is v6.
**Source spec:** `2026-05-03-space-colony-game-design.md` §2 (loops), §3.6 (resources), §3.7 (ships), §3.9 (goals).

## 1. Vision

Steve's ask: *a round of changes to increase the fun and playability of the game.* He picked the four items recommended in the suggestions doc (2026-12-13).

### 1.1 What play feels like today

- **Progress is slow and the first hour has few rewards.** Nine play-tester seeds on 34b3486 each ran 720 game days; the furthest goal any reached was *Settle Mars*. There are 8 goals and the cheapest takes a colonizer, a shipyard's 40 work-days and a weeks-long flight.
- **Every haul is a manual trip.** A ship flies one way and then idles at the destination. Keeping a colony fed means opening the dispatch dialog for every leg, forever.
- **Trouble arrives without warning.** The colony card turns amber 10 days before FOOD or WATER runs out, but nothing says how long is left, nothing pauses the clock, and at 16× ten days is under two seconds.
- **Four balance snags make play feel broken rather than hard:**
  1. *Population 1,000* is out of reach from Earth Hub without both Colony Management techs: base 200 plus one level-5 habitat (5 × 100) is 700.
  2. Fuel comes only from gas giants (with Atmospheric Mining) and from biomass (synfuel, half value). Ice, which icy moons and the belt are full of, can't become fuel, so there is no reason to settle or haul from them.
  3. A farm in a brownout is penalized twice: `SiteEconomy` asks for `level × 0.5 × powerFactor` biomass, then scales FOOD by `powerFactor` *and* by biomass consumed over the unscaled ask (`powerFactor` again), so FOOD falls with `powerFactor²`. At 50% power a farm makes 25% of its food.
  4. Cargo returned to a colony on an aborted departure (not enough fuel) or when a docked ship is retired goes into the stockpile with no cap check; anything over the cap is clipped away next day without a word.

### 1.2 What Plan 12 does

1. **Balance fixes** (§3): bigger habitats; a new *Electrolysis plant* turns ice into hydrogen; the brownout double penalty goes; returned cargo respects storage and any loss is reported.
2. **Supply warnings and auto-pause** (§4): colony cards show days left for FOOD and WATER; a colony crossing 10 days left raises a *supply warning* event; an optional auto-pause stops the clock on supply warnings and harmful events.
3. **Supply routes** (§5): a hauler or tanker can repeat a round trip between two colonies, with a manifest each way, until told to stop.
4. **Early goals** (§6): twelve quick goals that walk a new player through the game, and a *Next goal* readout in the top bar.

**Out of scope** (suggestions doc items 5–11): spending credits, colonists as workers, per-body bonuses, good events, new techs, morale changes, charters. Routes with more than two stops, and routes for colonizers or explorers.

## 2. Architecture overview

### 2.1 New and changed files

```
spacecolony/
├── sim/
│   ├── BuildingType.java            (CHANGED: + ELECTROLYZER)
│   ├── BuildingCatalog.java         (CHANGED: HABITAT_CAP 150; Electrolysis plant spec)
│   ├── Ship.java                    (CHANGED: + route, routeLeg, routeHalt, tripsCompleted)
│   ├── Route.java                   (NEW: home, away, manifest each way, leave rule)
│   ├── Site.java                    (CHANGED: + supplyWarned set)
│   ├── EventKind.java               (CHANGED: + SUPPLY_WARNING, ROUTE_HALTED)
│   ├── GoalCategory.java            (CHANGED: + GETTING_STARTED, listed first)
│   ├── GoalCatalog.java             (CHANGED: twelve new goals; nextGoals())
│   ├── GoalState.java               (CHANGED: + tallies)
│   ├── commands/SetRouteCommand.java, StopRouteCommand.java, ResumeRouteCommand.java (NEW)
│   ├── economy/SiteEconomy.java     (CHANGED: farm brownout fix; electrolyzer; per-spec power draw)
│   └── phases/
│       ├── TransitPhase.java        (CHANGED: route legs; abort keeps what doesn't fit aboard)
│       ├── CommandPhase.java        (CHANGED: route commands; retire reports lost cargo)
│       └── ProductionPhase.java     (CHANGED: supply warnings)
├── save/SaveFile.java               (CHANGED: schema v7)
├── engine/AutoPause.java            (NEW: pauses the engine on chosen event kinds)
├── options/Options.java             (CHANGED: + autoPause)
└── ui/
    ├── ColonyListPanel.java         (CHANGED: days-left on colony cards; route on ship cards)
    ├── TopBar.java                  (CHANGED: Next goal readout; "Paused: …" reason)
    ├── GoalsModal.java              (CHANGED: Getting started group)
    ├── DetailPanel.java             (CHANGED: ship route section)
    ├── SystemMapPanel.java          (CHANGED: dashed route lines)
    └── dialogs/DispatchShipDialog.java, OptionsDialog.java (CHANGED)
```

### 2.2 Layering

Unchanged. Routes, warnings and tallies live in the sim and are deterministic and saved. Auto-pause is engine/UI only: it reads the events a tick emitted and sets the speed to paused, so it never affects the sim or replays.

## 3. Balance fixes

### 3.1 Bigger habitats

`HABITAT_CAP` goes from 100 to **150** per level. Earth Hub with one level-5 habitat holds 200 + 750 = 950; Colony Management I (+20%) takes it to 1,140, so *Population 1,000* is reachable from Earth Hub with one habitat and one cheap tech, or from two colonies without any. New colonies (base 100) gain the same 50 per level. Growth (0.5% a day at high morale) is unchanged, so 100 → 1,000 still takes over a year of game time; *Population 10,000* still needs several colonies.

Food follows: 1,000 people eat 10 FOOD a day, about seven farm levels. That is the intended trade-off between habitats and farms in ten slots.

### 3.2 Electrolysis plant: ice into hydrogen

A new building, `ELECTROLYZER`, shown as **Electrolysis plant**:

| | |
|---|---|
| Input | 2 ICE per level per day |
| Output | 1 HYDROGEN per level per day |
| Power | 4 per level (twice a normal building) |
| Cost | 25 METAL, 10 COMPONENTS, 5 days |
| Available | from day one, any body |
| Runs | after refineries, so ice goes to drinking water first |

Summary text: *"Splits ice into hydrogen fuel. Power-hungry. Runs after refineries, so your colony drinks before it fuels ships."*

What this changes: an icy moon or belt colony (ICE yield 1.4 on Europa, 0.4–0.6 on moons and asteroids) can make its own fuel and become a refuelling stop; a tanker route (§5) can carry hydrogen from Europa inward; Earth's thin ice still feeds a small plant. Gas-giant hydrogen stays twice as productive per building and needs no ice.

`SiteEconomy` today charges every non-power building `POWER_DRAW × level`; it will use each spec's own draw (already stored in `BuildingSpec`), which is the same 2.0 for every existing building, so nothing else changes.

### 3.3 Farm brownout counted once

FOOD becomes `level × FARM_FOOD × powerFactor × (biomassConsumed / biomassAsked) × foodMult × dust`, where `biomassAsked` already includes `powerFactor`. At 50% power a farm with plenty of biomass makes 50% of its food, not 25%. With full power nothing changes, so `ProductionParityTest`'s fixture changes only where its scenario has a brownout (regenerate it and say so in the PR).

### 3.4 Returned cargo respects storage

- **Aborted departure** (not enough fuel at departure): cargo goes back into the stockpile only up to each resource's free room. Whatever doesn't fit **stays aboard**, and the ship goes IDLE at the colony with it. The abort message adds "; 40 ICE stays aboard (storage full)".
- **Retiring a docked ship:** cargo and tank fuel go into the stockpile up to its room; the rest is lost, and the retire emits an event saying so: "Retired Hauler-2 at Earth Hub; 40 ICE lost (storage full)". No event when nothing is lost.

## 4. Supply warnings and auto-pause

### 4.1 Days left on colony cards

Each colony card's FOOD and WATER gauges get a days-left label when that stock is falling and will run out within 99 days, using the ledger's existing `Outlook` (yesterday's net): "38d". Colour: normal above 30 days, amber at 30 or fewer, red at 10 or fewer. The card's status dot keeps its current rules. Tooltip: "FOOD 180 / 1000, empty in 38 days".

Fuel isn't shown on the card: colonies don't burn it day to day, only ships do, and a route that runs short says so itself (§5.4).

### 4.2 Supply warning event

New `EventKind.SUPPLY_WARNING`, WARNING severity. During production, after the day's stocks settle, a colony whose FOOD or WATER outlook is *empty within 10 days* (or already empty) and that hasn't been warned about that resource emits "Mars Base runs out of WATER in 7 days" (or "Mars Base is out of WATER"), with the site id so clicking selects it. The resource goes into `Site.supplyWarned`; it leaves the set when the outlook rises above 20 days, so a colony hovering at the line warns once, not every day. Tutorial and scripted scenarios are unaffected (warnings are not random events).

### 4.3 Auto-pause

A new option, **Pause when…**, in the Options dialog, with three checkboxes:

| Checkbox | Event kinds | Default |
|---|---|---|
| a colony is about to run short | SUPPLY_WARNING | on |
| disaster strikes | METEOR_STRIKE, SOLAR_FLARE, EQUIPMENT_FAILURE, DISEASE_OUTBREAK, ROUTE_HALTED, SHIP_OUT_OF_FUEL | on |
| something finishes | SHIP_ARRIVED, BUILDING_COMPLETED, SHIP_COMPLETED, RESEARCH_COMPLETED, GOAL_ACHIEVED | off |

`engine.AutoPause` is an `EngineListener`: after each tick it looks at the events that tick emitted and, if any kind is checked, sets speed to PAUSED and tells the top bar why ("Paused: Mars Base runs out of WATER in 7 days"). The reason clears when the player picks a speed. *Run N ticks* in debug mode and the play-tester's headless runs don't auto-pause. The tutorial turns auto-pause off until it ends, like random events.

Options are a record persisted by `OptionsStore`; the new field `autoPause` is an `EnumSet` of the three groups, stored as a comma list, and an options file without it gets the defaults.

## 5. Supply routes

### 5.1 What a route is

```java
/** A ship's standing round trip (Plan 12). */
public record Route(String homeSiteId, String awaySiteId,
                    Map<Resource, Double> outbound,   // loaded at home, delivered away
                    Map<Resource, Double> inbound,    // loaded away, delivered home (may be empty)
                    LeaveRule leave) {}
enum LeaveRule { WHEN_FULL, AFTER_5_DAYS }
```

Only HAULER and TANKER ships run routes. A ship on a route has `route`, `routeLeg` (OUTBOUND or INBOUND), `routeHalt` (null, or why it stopped) and `tripsCompleted` (round trips finished).

### 5.2 How it runs

The route reuses today's states and transit math; it only issues the next leg itself.

1. **Loading** (at home for OUTBOUND, away for INBOUND) loads that leg's manifest exactly as a dispatch does. With `WHEN_FULL` it waits until the manifest is aboard, as today. With `AFTER_5_DAYS` it leaves once the manifest is aboard or after 5 days of loading with whatever it has (an empty hold is fine for INBOUND).
2. **Departure** runs today's transit and fuel math, with one difference: at **home** the ship also takes fuel for the way back (estimated as today, for the inbound manifest's mass, arrival positions included), so a route to a colony with no fuel still works. At away it burns from its tank first and draws any shortfall from away's stock.
3. **Unloading** at the other end as today, stopping at storage caps. On a route, if nothing could be unloaded for a day because storage is full, the ship stops unloading and keeps the rest aboard; it is delivered next visit. The event says "Hauler-2 couldn't unload 40 ICE at Mars Base (storage full)".
4. When unloading ends the ship flips `routeLeg` and starts loading the next leg the same day. Arriving home increments `tripsCompleted`.

Cargo already aboard counts toward the next manifest, so leftovers aren't loaded twice.

### 5.3 Commands

- `SetRouteCommand(shipId, awaySiteId, outbound, inbound, leave)`: the ship must be docked and idle at a colony, which becomes home; both colonies must exist; each manifest must fit the hold (`cargoOverflow`); the round trip must pass today's fuel estimate from home (`fuelShortfall`, for both legs). Starts loading the first outbound leg.
- `StopRouteCommand(shipId)`: clears the route. A ship loading goes idle with its cargo handed back (with §3.4's rule); one in transit or unloading finishes the leg it is on and then idles.
- `ResumeRouteCommand(shipId)`: clears `routeHalt` and carries on from where the ship is (loading at home or away, matching `routeLeg`).

Dispatching or retiring a ship on a route first stops the route (the dialog asks).

### 5.4 When a route stops itself

The ship stays docked, keeps the route, sets `routeHalt` and emits `ROUTE_HALTED` (WARNING): "Route halted: Hauler-2 at Mars Base, not enough fuel for the trip home (need ≈42, have 10)". The only cause today is not enough fuel at departure; the cargo stays aboard (a one-way dispatch's abort returns it, §3.4). Colonies can't be abandoned in the game, so a route's two ends always exist.

Halted is visible on the ship card and detail panel, with a *Resume* button.

### 5.5 UI

- **Dispatch dialog** gains *Repeat as a supply route*. When ticked: destination must be a colony; a second manifest column, *Bring back*, appears; a *Leave* choice (when full / after 5 days with what's there); the fuel line shows the round trip estimate. Confirm sends `SetRouteCommand`.
- **Ship card:** status line "↻ Earth Hub ⇄ Mars Base · → Mars 12d"; amber "↻ halted: fuel" when halted.
- **Ship detail:** a *Route* section: both colonies, each manifest, leave rule, trips completed, current leg, halt reason; buttons *Stop route*, *Resume*, *Edit* (re-opens the dialog prefilled; confirming sends StopRoute then SetRoute once the ship is idle at home, or is refused with "Edit when the ship is home" otherwise — default keeps it simple).
- **System map:** a faint dashed line between the two colonies' bodies (current positions) for each route, in the ship's class colour; hovering it names the ship.

## 6. Early goals

### 6.1 The chain

A new category `GETTING_STARTED`, shown first in the Goals window. In order:

| # | Id | Name | Achieved when | Reward |
|---|---|---|---|---|
| 1 | first-building | Break Ground | a new building finishes construction | 500 cr, 20 research |
| 2 | first-research | First Light | a tech is researched | 500 cr, 20 |
| 3 | first-ship | Launch Day | a ship finishes building | 500 cr, 30 |
| 4 | first-upgrade | Moving Up | a building upgrade finishes | 500 cr, 30 |
| 5 | first-survey | Eyes Out | a body other than Earth is surveyed | 750 cr, 40 |
| 6 | water-positive | Water Works | a colony ends a day with WATER net ≥ 0 while it has people and a refinery | 750 cr, 40 |
| 7 | pop-250 | Growing | total population ≥ 250 | 750 cr, 40 |
| 8 | first-delivery | Special Delivery | a ship unloads cargo at a colony other than the one it loaded at | 750 cr, 50 |
| 9 | first-fuel | Fuel Up | any colony makes HYDROGEN or SYNFUEL in a day | 1000 cr, 50 |
| 10 | second-colony | Second Home | two colonies exist | 1000 cr, 60 |
| 11 | first-route | Supply Line | a route completes a round trip | 1000 cr, 60 |
| 12 | pop-500 | Settled In | total population ≥ 500 | 1000 cr, 60 |

Research rewards add up to 500 points, about a third of a mid-tier tech, so the chain speeds research noticeably without skipping it. (Credits still buy nothing; they will matter if a later plan adds the Earth supply market.)

Goals that check events in the past (1, 3, 4, 8, 11) use counters in `GoalState.tallies` (`buildings`, `upgrades`, `shipsBuilt`, `deliveries`, `routeTrips`), incremented by the phases where those things happen and saved. Goals check state where they can (2, 5, 6, 7, 9, 10, 12).

### 6.2 Next goal readout

The top bar gets a compact *Next goal* readout left of the Goals button: the first unachieved goal in catalog order (the chain first, then today's goals), with a small progress bar: "Next: Launch Day ▰▰▱▱". Clicking opens the Goals window. `GoalCatalog.nextGoals(w, n)` returns the next *n* unachieved goals; the Goals window shows the next three under a *Next up* heading.

## 7. Save, tutorial, play-tester

- **Save schema v7.** Ship `route` (with both manifests and leave rule), `routeLeg`, `routeHalt`, `tripsCompleted`; site `supplyWarned`; goal `tallies`. All optional on load: a v6 save loads with no routes, empty sets and zero tallies. Existing v6 worlds don't get retroactive credit for tally goals (they can still earn them going forward); state-based early goals fire on the first tick after load and pay out.
- **Tutorial:** unchanged steps. Its world turns auto-pause off. The new goals may fire during it; their events appear in the strip as usual.
- **ContinuousPlayTester:** styles that haul set up routes instead of one-way dispatches once a second colony exists (balanced, expander, industrialist); neglectful and chaotic don't. New invariants: a routed ship is always docked at, flying between, or loading/unloading at its two colonies; cargo is conserved across legs (aboard + delivered + returned + reported lost); stocks never exceed caps after a return. GOAL lines include the new goals.

## 8. Testing strategy

### 8.1 Sim (JUnit, headless)

- `HabitatCapTest`: Earth Hub with an L5 habitat caps at 950, 1,140 with Colony Mgmt I.
- `ElectrolyzerTest`: 2 ICE → 1 HYDROGEN per level; draws 4 power per level; gets only ice the refineries left; no ice → `Limit` names ICE; brownout scales it.
- `FarmBrownoutTest`: at power factor 0.5 with ample biomass a farm makes 50% FOOD; full power unchanged.
- `ReturnedCargoTest`: abort with a full stockpile keeps the excess aboard and says so; retire reports lost cargo; nothing is clipped silently.
- `SupplyWarningTest`: warns once on crossing 10 days; no repeat until the outlook passes 20 days; warns "out of" when empty; carries the site id.
- `RouteTest`: a hauler loops Earth Hub ⇄ Mars Base for several trips with both manifests; tripsCompleted counts; fuel for the return is drawn at home; a destination with no fuel still works; `AFTER_5_DAYS` leaves with a partial hold; unloading blocked by a full store leaves cargo aboard and delivers it next visit; a fuel shortfall halts with the message and Resume continues; StopRoute in transit finishes the leg; SetRoute refusals (not docked, colonizer, overflow, fuel).
- `EarlyGoalsTest`: each of the twelve goals fires on its trigger and not before; tallies increment once per occurrence; `nextGoals` order.
- Save round trip for every new field; a v6 save loads with defaults; `DeterminismTest` with a route running.
- `ProductionParityTest` fixture regenerated if its scenario browns out (§3.3), with the diff explained.

### 8.2 Engine and UI

- `AutoPauseTest`: each group pauses on its kinds and not others; the reason text; picking a speed clears it; *Run N ticks* never pauses.
- `OptionsStoreTest`: `autoPause` round trip and defaults for an old file.
- `ColonyListPanel`: days-left label text and colour at 45, 30, 10 and 0 days; ship card route line and halted text.
- `DispatchShipDialog`: route checkbox shows *Bring back* and *Leave*; refuses a body destination for a route; sends `SetRouteCommand`.
- `TopBar`: Next goal readout text and click; pause reason.
- Panel paint smoke tests with a route on the map and in the detail panel.

### 8.3 Test count estimate

About 45 new tests.

### 8.4 Manual play-test checklist

1. New game at 4×. The top bar says *Next: Break Ground*. Build a refinery: the goal fires and the readout moves on.
2. Let Earth Hub's water fall: the card shows "28d" in amber, then red; at 10 days the game pauses with "Paused: Earth Hub runs out of WATER in 10 days".
3. Build an Electrolysis plant; with spare ice, HYDROGEN rises.
4. Found Mars Base. Dispatch a hauler with *Repeat as a supply route*: 100 WATER out, nothing back. The map shows the dashed line; the ship card shows the route; after the first round trip *Supply Line* fires.
5. Drain Earth Hub's hydrogen with debug edit: the route halts at Earth Hub with the reason; restore hydrogen and press *Resume*.
6. Trigger a meteor strike: the game pauses.

## 9. Risks, decisions and open choices

### 9.1 Decisions made here (defaults)

- Habitat 150 per level.
- Electrolysis plant: 2 ICE → 1 HYDROGEN per level, 4 power per level, 25 METAL 10 COMPONENTS 5 days, available from day one, runs after refineries.
- Supply warning at 10 days left, re-armed above 20 days; days-left label amber at 30, red at 10.
- Auto-pause on by default for supply warnings and disasters, off for "something finishes".
- Routes: two colonies, haulers and tankers only, manifests both ways, *leave when full* by default (or after 5 days), fuel for the way back taken at home, halt (not cancel) on a fuel shortfall, leftovers stay aboard.
- Twelve early goals with the rewards in §6.1 and a Next goal readout.

### 9.2 Risks

- **Routes make the game easier.** They remove clicks, not decisions, but a hauler feeding a colony forever may make colonies too safe. Events still damage buildings and routes can halt on fuel; the play-tester's survival rate will show whether more pressure is needed.
- **Auto-pause could nag** in a late game with many colonies. The re-arm gap (10 → 20 days) and per-group checkboxes are the guard; a per-colony mute could follow.
- **Electrolysis could make fuel too easy.** Gas-giant hydrogen loses its uniqueness, but ice is far from Earth and the plant is power-hungry; at Europa (5.2 AU) solar power is about 1/27 of Earth's, so an electrolyzer there needs several power plants. If it still floods the game, raise the ice per hydrogen.
- **Parity fixture.** The brownout fix changes farm output under brownout only; if `ProductionParityTest`'s scenario browns out, the fixture is regenerated in the same commit.
- **Size.** Routes are the biggest piece (dispatch dialog, transit, save, map). The plan puts them last so Parts A–C can merge on their own if Steve wants them sooner.

### 9.3 Open choices for Steve

1. Habitat 150 per level (default), or keep 100 and make *Population 1,000* need a second colony?
2. Electrolysis plant from day one (default), or behind a new cheap tech?
3. Auto-pause on by default for supply warnings and disasters (default), or off until the player turns it on?
4. Routes leave when full by default (default), or after 5 days with whatever's loaded?
5. One implementation PR (default), or two: balance + warnings + goals first, routes second?

## 10. What's next

Plan 13 candidates from the suggestions doc: an Earth supply market that spends credits, colonists as workers, and per-body character bonuses; later, good and choice events, techs that unlock buildings and ships, and optional charters.
