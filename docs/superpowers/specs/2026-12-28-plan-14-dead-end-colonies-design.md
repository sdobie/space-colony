# Plan 14 — Dead-End Colonies

**Date:** 2026-12-28
**Status:** Approved with the defaults (PR #55, 2026-12-28); implemented in the PR that follows it.
**Predecessor:** Plan 13 (PR #54, save schema v8).
**Origin:** three suggestions from the play-tester's analysis of chaotic seed 2698520087, which Steve asked to have sent on.

## 1. Vision

A colony can reach a point where the player can build nothing, repair nothing and make no materials. Today the game says nothing, and the colony takes months to die. After this plan:

1. Earth Hub gets **one emergency shipment** from Earth when it hits that point (§3).
2. **Demolishing** a building the colony can't do without says so first (§4).
3. The game **says when a colony is stuck**, and when it can't recover (§5).

### 1.1 What happens today

Measured headless with the play-tester's strategy on the Plan 13 code: 100 seeds per play style, up to 1,080 days, using the rule in §2.

| Style | Earth Hub got stuck | Another colony got stuck |
|---|---|---|
| Chaotic | **99** (median day 127) | 0 |
| Balanced | 1 | **82** |
| Expander | 2 | **73** |
| Industrialist, Scientist | 0 | 0 |
| Neglectful | 0 | 1 |

- **Careful play rarely gets the hub stuck**, but reckless demolishing almost always does. Few stuck hubs had lost every building (17 of 98 in an earlier run with a slightly stricter rule), so the rule can't be "has no buildings".
- **It doesn't fix itself.** In that earlier run, none of 101 stuck hubs had 100 people after another 360 days of sensible (balanced) play.
- **Outposts get stuck in most games that settle other worlds.** The hub can ship them materials, but nothing tells the player to.
- **This plan doesn't cover every collapse.** Hubs that run out of water usually die without being stuck: 59 of 100 scientist games and 43 of 100 neglectful ones.

**Out of scope:** Earth Hub's water shortage, demolish refunds, aid for other colonies, spending credits, a game-over screen.

## 2. What "stuck" means

`sim/DeadEnd.isStuck(Site)` is true when all of these hold:

- the colony has people;
- nothing there is under construction, and nothing is waiting out a solar flare (those buildings come back by themselves);
- it can afford no new building, ignoring slots, and no repair that it needs;
- its buildings made no METAL and no COMPONENTS that day.

`Site.stuckDays` counts days in a row and resets as soon as one of them stops holding. A colony is declared stuck on **day 5**, so a single bad day doesn't count.

A colony that is stuck but could get a little back by demolishing still counts: scrapping what is left isn't a way forward.

## 3. Emergency aid from Earth

- **Who:** Earth Hub only, **once per game**. If other colonies got it, founding one would pay for itself: the shipment is worth more than a colonizer costs (60 METAL, 20 COMPONENTS).
- **When:** ordered automatically when the hub is declared stuck, and lands **5 days later**.
- **What:** 100 METAL, 50 COMPONENTS, 400 FOOD, 400 WATER, 100 BIOMASS, up to each storage cap.

The materials match what a new game starts with. They pay for a power plant, a mine and a refinery with something to spare. Food and water keep people alive while those get going, and they turn out to matter most.

Tested with this exact rule and timing: each kit went to the 99 stuck hubs from the 100 chaotic games, followed by 360 days of balanced play.

| METAL / COMPONENTS | FOOD / WATER | 50+ people after 360 days | Stuck again |
|---|---|---|---|
| 40 / 20 (one power plant, mine and furnace) | 200 / 200 | 64 | 23 |
| 100 / 50 | 200 / 200 | 77 | 3 |
| **100 / 50** | **400 / 400** | **98** | **4** |
| 200 / 100 | 400 / 400 | 99 | 0 |

Every kit also had 100 BIOMASS.

So enough for a furnace and a mine, as first suggested, would leave about a quarter of these hubs stuck again, even with food and water added.

**Can it be exploited?** Hardly. The hub has to run its METAL and COMPONENTS down to almost nothing and stop making them, and the shipment comes once.

## 4. Demolish warnings

The confirm dialog gains a line for each thing the colony would lose. Only working buildings count as a replacement; a damaged or unfinished one doesn't. A building that is itself damaged gives no warning.

| Demolishing the last working… | Warning |
|---|---|
| Mine | "This is your only working mine. All this colony's ore and ice come from it." |
| Refinery or furnace (whichever is the last of the two) | "This is your only source of METAL." |
| Refinery | "This is your only source of WATER." |
| Factory | "This is your only source of COMPONENTS." |
| Farm | "This is your only working farm." |
| Power plant | "This is your only working power plant. Mines, farms and refineries stop without it." |

If the colony then couldn't pay for another one, refund included, a last line says so: "You couldn't afford to build another: it needs 20 METAL, and you'd have 12."

*OK* still demolishes. Demolishing a damaged building, or one of several, looks the same as today.

## 5. Telling the player

| When | Event (`COLONY_STUCK`, warning) |
|---|---|
| Hub declared stuck, aid unused | "Earth Hub has run out of building materials. Earth is sending emergency supplies, due in 5 days." |
| Aid lands (`AID_ARRIVED`, info) | "Emergency supplies reached Earth Hub: 100 METAL, 50 COMPONENTS, …. There won't be another shipment." |
| Hub stuck again | "Earth Hub is stuck again, and Earth can't send more. Demolishing buildings for their refunds could pay for a new one." When refunds wouldn't be enough: "… Only a shipment from another colony can save it." With no other colony either: "… It can't recover." |
| Another colony stuck | "Mars Base can't build, repair or make materials. Ship it METAL and COMPONENTS." |

- Each is sent once per time stuck. `COLONY_STUCK` joins the *disaster strikes* auto-pause group.
- While a colony is stuck, its card shows "stuck: needs materials" in amber, and its panel repeats the message.

## 6. State and save

Save schema **v9**: `Site.stuckDays`, `World.aidArrivesTick` (none by default), `World.aidUsed`. Older saves load with no aid used, so a game already stuck gets its shipment.

All of it is deterministic, with no random rolls. The tutorial's hub starts with plenty of materials, so it isn't affected.

## 7. Testing

- `DeadEndTest`: each condition on its own; the count resets; an affordable repair or a build in progress means not stuck; other colonies get the message and no aid.
- `EarthAidTest`: ordered on day 5, lands 5 days later, respects caps, comes once; the second message with and without another colony; save round trip while it is on the way; a v8 save loads.
- `DemolishWarningTest`: every row in §4; damaged and unfinished spares; the can't-afford line; no warning with a working spare.
- UI: the card and panel text.
- Play-tester: conservation checks allow for aid; the chaotic style must see aid in most games.

About 20 new tests.

**Manual check:** use debug edit to empty the hub's METAL and COMPONENTS and demolish everything. The game pauses on day 5 and supplies land on day 10. Do it again and read the second message.

## 8. Risks and choices

- **It softens losing.** Once per game and hub-only keeps it a rescue, not a cushion.
- **Outpost messages could nag**, since most expanding games have one. Each is sent once per time stuck, and the card carries the rest.
- **The kit was tested with the play-tester's choices**, not a person's. The implementation PR repeats the 100-game check on the real code.

### 8.1 Choices for Steve (approving accepts the defaults)

1. **Who gets aid?** Earth Hub only, once per game (default), or every colony once?
2. **How generous?** 100 METAL, 50 COMPONENTS and 400 each of FOOD and WATER (default), or half the food and water, which saved 77 of 99 hubs instead of 98?
