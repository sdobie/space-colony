# Plan 17: The living town

**Design:** `docs/superpowers/specs/2026-12-30-plan-15-voxel-colony-design.md`, §7, approved in PR #57.
**One PR.** Drawing only: no rule, rate or save changes, so games replay exactly as before.

## Decisions the design left open

| Question | Decision |
|---|---|
| How long is a day on screen | A game day lasts 3 seconds at 1× and a fifth of a second at 16×, so real days would strobe. Day and night follow the animation clock instead: about 100 seconds round at 1×, a third of that at 16×. Night is short and moonlit, bright enough to build in |
| Where goods stand | A row of eight bays in front of the depot, which people walk round; COMPONENTS fill the containers under its roof |
| What a pile's height means | It grows fast at first and slower later, so 10 of something shows and 1,000 still fits |
| What a meteor does while the game auto-pauses | It falls anyway, in real time. The wreck shows when it hits, not before |
| Who walks where | From home to a building that has workers, sometimes on to the depot with what it made, and home again. Most stay in at night |
| Where ships stand | On a finished spaceport, else on a landing pad, one to a pad. Each class has its own ship |

## Tasks

- [ ] **1. Light.** `voxel/Light`: sun, sky, haze and window light per frame. Two window materials: rooms lit whenever there is power, and rooms lit in the evening. A brownout darkens that share of the rooms.
- [ ] **2. What the view is told.** `ColonySnapshot` gains goods, morale, power, dust, flare, strikes, arrivals, and which ship is on which pad.
- [ ] **3. Goods at the depot.**
- [ ] **4. People with somewhere to go.**
- [ ] **5. Day and night, dust and flares.**
- [ ] **6. Meteors and their craters.**
- [ ] **7. Ships by class, landing as well as leaving.**
- [ ] **8. Fields** that sprout, ripen, are cut, and go brown when dry.
- [ ] **9. Tests, frame times, film, docs, PR.**
