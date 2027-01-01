# Plan 17: The living town

**Design:** `docs/superpowers/specs/2026-12-30-plan-15-voxel-colony-design.md`, §7, approved in PR #57.
**One PR.** Drawing only: no rule, rate or save changes, so games replay exactly as before.

## Decisions the design left open

| Question | Decision |
|---|---|
| How long is a day on screen | A game day lasts 3 seconds at 1× and a fifth of a second at 16×, so real days would strobe. Day and night follow the animation clock instead: about 100 seconds round at 1×, a third of that at 16×. Night is short and moonlit, bright enough to build in |
| Where goods stand | A row of eight bays in front of the depot, which people walk past; COMPONENTS fill the containers under its roof |
| What a pile's height means | It grows fast at first and slower later, so 10 of something shows and 1,000 still fits |
| What a meteor does while the game auto-pauses | It falls anyway, in real time. The wreck shows when it hits, not before |
| Who walks where | From home to a building that has workers, sometimes on to the depot with what it made, and home again. Most stay in at night |
| Where ships stand | On a finished spaceport, else on a landing pad, one to a pad. Each class has its own ship |

## Tasks

- [x] **1. Light.** `voxel/Light`: sun, sky, haze and window light per frame. Two window materials: rooms lit whenever there is power, and rooms lit in the evening. A brownout darkens that share of the rooms.
- [x] **2. What the view is told.** `ColonySnapshot` gains goods, morale, power, dust, flare, strikes, arrivals, and which ship is on which pad.
- [x] **3. Goods at the depot.**
- [x] **4. People with somewhere to go.**
- [x] **5. Day and night, dust and flares.**
- [x] **6. Meteors and their craters.**
- [x] **7. Ships by class, landing as well as leaving.**
- [x] **8. Fields** that sprout, ripen, are cut, and go brown when dry.
- [x] **9. Tests, frame times, film, docs, PR.**

## How it came out

**Frame times** on 4 cloud cores at 1460 × 1200, the established hub with one more of every building, against main on the same machine: 19 ms against 19 at the opening camera, 31 against 29 with the horizon in view. Night costs the same as day, since only the last pass over the pixels knows about light. A town of 19 mostly level-5 buildings and 1,550 people takes 30 ms with the camera still and 37 ms while it moves.

**Purity.** A test plays 200 days twice, once with a scene watching, and compares the saves.

Differences from the design:

- A farm short of water loses no output in the rules, so its beds turn brown when the store is empty and it went short, whatever its efficiency.
- A crater lies beside the building that was hit, not under it, where it would be hidden.
- With more ships in port than pads, the rest are in the hangar and not drawn.
- An explorer coming home to orbit isn't drawn; only ships that dock land.

`./gradlew colonyShot --args="build/playtest/colony town"` films a grown town alone (`window` and `opening` are the other parts).
