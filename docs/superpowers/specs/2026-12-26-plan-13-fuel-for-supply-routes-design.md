# Plan 13 — Fuel for Supply Routes

**Date:** 2026-12-26
**Status:** Implemented (Plan 13) with the §7.3 defaults (save schema v8). The §5 comparison repeated on the real code gave the same figures. Deviations: the building panel says "leaving BIOMASS for the farms" without the amount; a ship waiting at a colony also hands over goods it couldn't unload earlier, since their weight could keep it there for good; *Edit route* now works while the ship is loading or waiting at home, and an edit the hub can't fuel is refused without losing the old route; the route form's fuel line follows the loads as they are typed.
**Predecessor:** Plans 1–12 merged to `main` (last: PR #52, 52b8394). Save schema is v7.
**Source spec:** `2026-05-03-space-colony-game-design.md` §3.5–3.7; Plan 10 (fuels) and Plan 12 (routes) designs.

## 1. Vision

Plan 12 added supply routes, but in play-testing they fly about one round trip and stop for fuel. After this plan, a developed Earth Hub with a fuel plant can keep about one Mars route flying, and a route that runs short waits and then carries on by itself. Fuel stays a limit the player has to build for.

### 1.1 Why routes stall

Measured on 52b8394 with the play-tester's own strategy run headless: 60 seeds each of the balanced and expander styles, 1,080 days.

- **Nothing replaces the fuel.** Earth Hub starts with 400 HYDROGEN. On average a balanced game spends 139 on colonizers, 143 on explorers and 44 on routes; no game made any fuel. The first route halt comes at about day 520, and routed ships then spend 90% of their days halted.
- **A Mars route is expensive.** A hauler carrying 100 out and nothing back burns 167 fuel per round trip on average (56 to 242 as the planets move), every 68 days or so: **2.5 fuel a day**.
- **Ice can't fix this.** The Plan 12 note blamed refineries for taking the ice before the electrolysis plant. They do, but the hub digs only about 0.7 ICE a day. Turning all of it into hydrogen gives under 0.4 a day, and the hub needs that ice: its WATER stock sits near zero at the end of these games.
- **The outer planets can't fix it either.** Hauling 300 HYDROGEN from Jovian to Earth in a tanker burns about 1,000. The Plan 12 idea of a tanker bringing hydrogen in from Europa loses fuel unless every drive tech is researched, and then gains only about 20.
- **The hub does have spare BIOMASS.** With grown farms it gains 1 to 2 a day, and in several games it reached the 1,000 storage cap unused. A fuel plant can already burn it, but one BIOMASS becomes only half a fuel, and the play-tester never had a free slot when it wanted one.

### 1.2 Three smaller faults found on the way

1. **Ships strand themselves.** A route ship leaves home if it can afford the way *out*, even when the hub can't supply the fuel for the way *back*. It then halts at the far colony, which usually has none.
2. **A halt needs a click to undo.** The ship stays halted after fuel arrives, until the player notices and presses *Resume*.
3. **A fuel plant can kill the farms.** It burns BIOMASS down to zero. If the only farm is damaged for a few weeks, no planting stock is left when it is repaired, so it grows nothing, ever. Confirmed: 40 days of damage with a level-3 fuel plant leaves FOOD output at 0 for good.

### 1.3 What Plan 13 does

1. Freight ships burn half the fuel (§2.1).
2. A fuel plant makes twice the synfuel (§2.2) and leaves the farms their planting stock (§2.3).
3. Route ships wait for fuel and leave by themselves, and never leave home without enough for the return (§3).
4. The route form says whether the colony makes enough fuel for the route (§4).

**Out of scope:** the hub's water shortage (§7.2), the electrolysis plant, buying fuel with credits, more building slots, routes with more than two stops.

## 2. Balance

### 2.1 Freight ships burn half

`ShipClass` gains `fuelFactor`: **0.5** for HAULER and TANKER, 1.0 for COLONIZER and EXPLORER. Trip cost becomes

`0.5 × fuelFactor × (dry mass + cargo) × distance × tech multiplier`

It applies to one-way dispatches as well as routes, so the same trip never has two prices. Colonizers and explorers cost what they do today, so the pace of expansion doesn't change.

| Hauler, 100 out, empty back | Round trip | Days | Fuel a day, today | Fuel a day, new |
|---|---|---|---|---|
| Mercury | 104 → 52 | 49 | 2.1 | 1.1 |
| Venus | 109 → 54 | 50 | 2.2 | 1.1 |
| Mars | 167 → 84 | 68 | 2.5 | 1.2 |
| Belt-A | 249 → 124 | 93 | 2.7 | 1.3 |

A tanker bringing 300 HYDROGEN from Jovian burns 498 with no drive techs, 279 with Ion and Fusion Drives, and 140 with Antimatter too. Gas-giant fuel therefore becomes a late-game reward for research.

### 2.2 Fuel plants make twice the synfuel

`FUEL_PLANT_SYNFUEL` goes from 1.0 to **2.0** per level per day, still from 1 BIOMASS. Synfuel keeps its half value, so one BIOMASS becomes one fuel's worth. Cost, power draw and running after the farms are unchanged.

Earth Hub's spare BIOMASS is `farm levels × (2.5 × soil − 0.2)` a day. What that means for one non-stop Mars route:

| Hub soil | Spare per farm level | Farm levels needed today | Farm levels needed after |
|---|---|---|---|
| Poor (lowest tenth of seeds) | 0.09 | 57 | 14 |
| Typical | 0.29 | 17 | 4–5 |
| Rich (top tenth) | 0.51 | 10 | 2–3 |

A hub of 700 people already needs four or five farm levels to eat, so on typical ground it can support about one route. Poor-soil hubs run a route part of the time. Two routes, or a longer one, need more farms or Ion Drives.

### 2.3 Farms keep their planting stock

A fuel plant only uses BIOMASS above a reserve of **10 days' planting**: `10 × 0.5 × total farm levels`, counting damaged farms. A level-5 farm reserves 25. A colony with no farms reserves nothing.

When the reserve is what holds the plant back, the building panel says so with a new `Limit.RESERVED`: "Leaving 25 BIOMASS for the farms".

## 3. Routes that wait

### 3.1 Waiting for fuel

A route ship with its load aboard that can't cover its fuel need stays in `LOADING` and tries again every day:

- **At home** it needs the trip out *plus* the return estimate with the existing 1.25 margin. It no longer leaves on the outbound fuel alone.
- **At the far colony** it needs the trip home. It normally carries this already.

Each day it moves what fuel the colony has into its tank, up to its need, so a waiting ship fills as fuel is made. When several ships wait, the first in the fleet list fills first, so one always gets away. The need is worked out again each day, and since distances change, waiting can also make the trip cheaper.

Cargo stays aboard. *Stop route* works as it does for any loading ship: the cargo goes back into storage as far as it fits.

### 3.2 What the player sees

- **Ship card:** "↻ waiting for fuel 48 / 84", amber.
- **Ship panel:** "Waiting for fuel at Earth Hub: 48 of ≈84. It leaves by itself when the tank is ready."
- **Event:** after **5 days** of waiting, once per wait: "Hauler-2 has waited 5 days for fuel at Earth Hub (needs ≈84, has 48)". It keeps the `ROUTE_HALTED` kind, so it still triggers the *disaster strikes* auto-pause. Shorter waits are normal and stay quiet.

*Resume* stays only as the way out of the "not at its colony" guard, which shouldn't occur in play.

### 3.3 State and save

`Ship.fuelWaitDays` (0 when not waiting) is saved. The save schema becomes **v8**. In a v7 save, a route halted for fuel starts loading again on load, so its ship picks up where it left off without a click.

## 4. Fuel in the route form

When *Repeat as a supply route* is ticked, the fuel line in the dispatch dialog becomes:

> Round trip ≈84 fuel every ≈68 days, about 1.2 a day. Earth Hub made 0.9 yesterday.

It turns amber when the colony makes less than the route burns, with the tooltip "The ship will wait for fuel between trips. A fuel plant turns spare BIOMASS into fuel." "Made" is the fuel value of yesterday's HYDROGEN and SYNFUEL production. The figure covers this route only; the player adds up several. Starting a route still requires enough fuel for its first round trip, as today.

## 5. What the simulation says

Same 60 seeds and 1,080 days for each row. From row 2 on, the play-tester gives a hub slot to a fuel plant when fuel runs low. "Waiting" is the share of routed ship-days spent short of fuel; trips are the average per game, counting games that never start a route.

| Version | Trips (balanced / expander) | Waiting (balanced / expander) |
|---|---|---|
| Today | 0.5 / 0.4 | 90% / 89% |
| Today's rules, tester builds a fuel plant | 2.6 / 2.2 | 72% / 72% |
| + waiting and planting reserve (§3, §2.3) | 3.6 / 2.5 | 58% / 62% |
| + freight at half fuel (§2.1) | 6.1 / 4.4 | 31% / 40% |
| or + double synfuel (§2.2) instead | 5.9 / 4.3 | 31% / 40% |
| **All of it** | **7.6 / 6.6** | **15% / 20%** |

- Ships stranded at the far colony drop from 159 / 106 ship-days per game (row 2) to none.
- Earth Hub does no worse: average population goes from 788 to 820 (balanced) and 813 to 780 (expander), and the number of games where it collapses doesn't rise (balanced 7 to 5 of 60, expander 3 to 3).
- These numbers come from a throwaway copy of the code with the rules switched on. The implementation PR repeats the comparison with the real code.

## 6. Testing

- `FreightFuelTest`: a hauler and tanker cost half of today's formula; colonizer and explorer are unchanged; estimates and actual burn agree.
- `FuelPlantTest`: 1 BIOMASS makes 2 SYNFUEL; the plant stops at the reserve; damaged farms count; no farms means no reserve; a farm repaired after 40 days grows food again.
- `RouteTest`: with too little fuel for the round trip the ship stays home; it leaves by itself once fuel is added; a partly filled tank is kept from day to day; two waiting ships don't deadlock; the event fires once, on day 5; stopping a waiting route returns the cargo.
- Save: `fuelWaitDays` round trip; a v7 save with a halted route resumes on load; determinism with a waiting ship.
- UI: ship card and panel text; the route form's fuel line in both colours.
- Play-tester: builds a fuel plant when fuel is low and biomass is spare, making room by merging mines if the slots are full; no longer sends *Resume*.

About 20 new tests.

**Manual check:** start a Mars route with a level-2 fuel plant at the hub and watch three round trips. Then use debug edit to empty the hub's fuel: the ship waits, the event appears on day 5, and it leaves by itself after fuel is put back.

## 7. Risks and choices

### 7.1 Risks

- **Fuel may become too easy.** Both balance changes together make home fuel go four times as far for freight. If hubs pile up fuel, bring synfuel back to 1.5 first.
- **A waiting route takes all the fuel made**, so a colonizer can be left without any. The player can stop the route; a "keep this much fuel" setting could follow if it is a nuisance.
- **Slots.** The hub has ten, and a fuel plant takes one. That is a fair choice for the player, but a full hub must demolish something first.

### 7.2 Not solved here

Earth Hub runs out of WATER in most long games. Bigger habitats (Plan 12) raised its population to about 950, and refineries can't make enough water from Earth's thin ice. That is a good candidate for the next balance pass.

### 7.3 Choices for Steve (merging accepts the defaults)

1. **How much cheaper?** Half-fuel freight and double synfuel together (default), or just one of them, which leaves routes waiting about a third of the time?
2. **Waiting routes** leave by themselves when fuel arrives (default), or stay halted until you press *Resume*?
