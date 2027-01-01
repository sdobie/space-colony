# Plans 15 to 18: The Colony Comes to Life

**Date:** 2026-12-30
**Status:** Approved (PR #57, merged 2026-12-30). Plans 15 (PR #58), 16 (PR #59), 17 (PR #60) and 18 are implemented, which completes this design.
**Predecessor:** Plan 14 (PR #56, save schema v9).
**Origin:** Steve, 2026-12-30: the game isn't visually interesting enough, and what the player does isn't tied to much on screen. The game should open with building a sustainable colony at Earth Hub while researching towards a spaceport, before any colonization. The colony should fill the centre of the screen as a 3D voxel world like Timberborn's, with buildings placed in it as they are created.

![The prototype in the real game window](images/plan-15-window.jpg)

*The prototype, placed in the real window. The side panels are today's and don't match the colony shown yet.*

## 1. Vision

1. **The colony is the game's main view.** The centre of the window is a 3D voxel landscape you can pan, turn and zoom.
2. **Everything you do happens in it.** You choose where each building goes and watch it go up. Farms grow, chimneys smoke, people walk to work, meteors leave craters and ships lift off.
3. **The game opens on the ground.** You start with a depot and 40 people beside a river. Feeding them, powering the town and researching rocketry leads to a spaceport and a first launch. Only then does the solar system open up.
4. **The existing game becomes the second half.** Ships, routes, surveys and colonies stay, and every colony you found is a voxel place of its own.

## 2. Four plans

| Plan | What the player gets | Save |
|---|---|---|
| **15. The colony view** | The 3D view, placing buildings on land, construction you can watch, a model for every building | v10 |
| **16. The road to space** | The new opening: water pumps, workers, unlocking buildings by research, the spaceport and first launch, a new tutorial | v11 |
| **17. A living town** | People with jobs, goods piling up and being carried, events and launches seen on the ground, day and night | none |
| **18. Other worlds** | Mars, ice, asteroid, moon and gas-giant landscapes with their own building looks | none |

Each is one implementation PR that leaves the game playable. Plan 15 has its task list now. The others get theirs as the first commit of their own PR, following this design, so there isn't another approval round unless something has to change.

## 3. How it is drawn

The game is Java Swing with no runtime libraries. There were three ways to get here:

| | Looks | Cost and risk |
|---|---|---|
| **A. Our own voxel renderer in plain Java (chosen)** | What the prototype shows | No new dependencies. Tests and screenshots work everywhere. Uses the processor, so there is a ceiling on scene size. |
| B. OpenGL through a library (LWJGL) | Higher ceiling: soft lighting, bigger maps | Native files per platform, Apple has deprecated OpenGL, and it mixes poorly with Swing panels. |
| C. Move to a game engine (Godot, Unity, jMonkeyEngine) | Highest | A rewrite of all the panels, and of the simulation too outside Java. |

A works because this kind of world is only flat, axis-aligned coloured squares. The prototype draws 142,000 of them with sun shadows, shaded corners, water and haze.

**Measured** at 1460 × 1200 (the centre panel on a Retina screen) on a 4-core cloud machine: 22 ms a frame with the camera still, 29 ms while it moves, so 34 to 45 frames a second. **On Steve's Mac it takes 5 to 10 ms a frame** (100 to 200 a second), so there is plenty of room for the walkers, effects and day and night of Plan 17.

Rules that keep it fast:

- Still things (land, trees, buildings) are drawn once and kept. A frame with a still camera only draws what moves.
- Drawing happens off the UI thread, capped at 30 frames a second, and stops when the view is hidden.
- An Options setting, *Colony detail*, offers Sharp (default) or Fast, which draws a quarter of the pixels.

If it proves too slow on real hardware, B can replace the drawing class alone: models, terrain and placement don't know how they are drawn.

### 3.1 Style: modern architecture

Steve asked for the buildings to feel like modern architecture (2026-12-30). Every model follows these rules:

- **Shape:** flat roofs with thin overhanging edges, stacked and offset boxes, storeys that cantilever over the one below. Round forms for public buildings such as the lab and the control tower. No gables, brick chimneys or timber framing.
- **Walls:** white render, pale concrete and charcoal panels, with full-height glass between thin dark mullions. Warm timber slats as the accent.
- **Roofs do something:** planting, terraces, solar panels or north-facing skylights.
- **Industry** is clean too: slim white stacks, polished vessels, a raked steel headframe. Orange marks machinery and safety edges.
- **Ground:** pale paving, pools and clipped planting. Forest and cliffs stay natural, so the town stands out.
- **Upgrades** add storeys, wings and roof gardens in the same language.

![The modern style](images/plan-15-colony.jpg)

## 4. The land

- Each colony has a **56 × 56 tile map**, generated from the game seed and the colony's id, so it never needs saving. Land rises in half-tile steps, with broad terraces and cliffs.
- **Earth Hub** has a river, a flat clearing, forest and ore-streaked cliffs.
- **The other worlds** (Plan 18) have the same clearing and hills, and land of their own:

| World | Land | Sky and weather |
|---|---|---|
| Mars | red mesas round a dry canyon | dusty pink, a dust devil |
| Venus | basalt with a river of lava | thick yellow haze, sparks |
| Mercury | grey craters | black, stars by day |
| The belts | the top of an asteroid, with an edge | black, rocks drifting past |
| Io | sulphur plains, lava lakes, a volcano | Jovian overhead, the volcano's plume |
| Europa | cracked ice, ravines, ice spires | Jovian overhead, geysers |
| Jovian | a platform above the clouds, gas vents for ore | clouds below, gas bags |

- **The ground matters.** In Plan 15 a building's output still comes from the colony's surveyed yields. From Plan 16 it depends on where it stands:

| Building | Must stand | Does better |
|---|---|---|
| Water pump (new) | with its front in water | |
| Mine | within 3 tiles of ore | with more ore tiles in reach |
| Farm | on level soil | near water |
| Spaceport | on a clear 8 × 8 area | |
| Everything else | on level, dry land | |

  A map's total ore, ice and soil follow the body's survey at that spot, so surveying still tells you where to settle.
- **Land replaces the 10 building slots.** A full hub with no room for a factory is one of the ways games die today.

## 5. Placing buildings

- A **build bar** along the bottom of the view shows each building with its icon and cost. It replaces the *Build building…* dialog. Hovering a building shows the same preview of what it would change.
- Pick one and a see-through copy follows the mouse, green where it fits and red where it doesn't, with the reason in words ("A mine needs ore within 3 tiles").
- **Click** places it, **R** turns it, **Esc** cancels, **Shift-click** keeps placing.
- The cost is paid at once, as today. Scaffolding and a crane appear, and the building rises layer by layer over its build days. Upgrades put the scaffolding back up and add a visible piece for each level.
- Paths to the door lay themselves.
- Click a building to select it: the right panel shows its details, with upgrade, repair, cancel and demolish. Demolishing clears the land.
- **Camera:** drag to pan, right-drag to turn, wheel to zoom, or WASD and Q/E.

The centre gets three tabs: **Colony**, **Planet** and **Solar system**. Selecting a colony opens its Colony tab.

## 6. The road to space (Plan 16)

### 6.1 The start

Earth Hub starts with a depot, 40 people and housing for 50. Its stock is 100 METAL, 50 COMPONENTS, 100 BIOMASS and about 60 days of FOOD and WATER. It has no shipyard and no fuel. Everything else is the player's to place.

### 6.2 Three chapters

A **Road to space** card at the top of the left column shows the current chapter's steps.

1. **Foothold.** Place a water pump, a farm, a solar array and a habitat. *Done when FOOD and WATER hold steady with 60 people.*
2. **Standing on its own.** Mine, smelt, make components and start research. *Done when the colony goes 30 days in a row with FOOD, WATER and power steady, at 200 people.*
3. **Reaching up.** Research Orbital Launch and build the spaceport. *Done with the first launch.*

### 6.3 Research unlocks buildings

Today every building is available on day one and nearly every tech is a percentage. From the start you can build habitats, farms, pumps, solar arrays, mines, furnaces and labs. The rest are unlocked:

| New tech | Needs | Unlocks |
|---|---|---|
| Metalworking | | Refinery |
| Manufacturing | Metalworking | Factory |
| Fuel chemistry | Metalworking | Fuel plant, electrolysis plant |
| Rocketry | Manufacturing, Fuel chemistry | Launch pad, the spaceport's first stage |
| Orbital launch | Rocketry | The rest of the spaceport |

The existing techs stay.

### 6.4 The spaceport

- It is the biggest thing in town: 8 × 8 tiles, built in **three stages** that each have a cost and change the skyline: pad, then gantry and tower, then fuel and hangar.
- It also needs chapter 2 done, so space can't be rushed by a colony that can't feed itself.
- When it is finished and fuelled, **Launch** sends up the first rocket, a satellite, in full view. That opens colonization: ship building, the Solar system tab's controls and Mars.
- **The spaceport replaces the shipyard** everywhere. Colonies you found arrive with a simple landing pad and can build a full spaceport later.

Before that, the Solar system tab can be looked at but nothing in it can be used.

### 6.5 Workers

Each building needs people to run it, and people without homes don't come. A building short of workers slows down, the way a power shortage slows it today. This gives population a purpose: today people only eat, so growing is a cost with no return. The player can set which buildings get workers first.

### 6.6 Water

Earth Hub runs dry in most long games today, because its only water is a trace of ice in the ground. A pump on the river solves that properly. Its output will be set so that one pump serves about 150 people and two farms.

### 6.7 Pace

Target: a sensible player launches **around day 250**, which is about 12 minutes of clock at 1× plus time spent paused and planning. All new costs and rates will be tuned to that with headless runs, 100 seeds per play style, before the PR is opened. **At least 95% of balanced runs must reach the launch**, and the results go in the PR.

## 7. What you do and what you see (Plans 15 and 17)

| In the game | On screen |
|---|---|
| Order a building or upgrade | Scaffolding, a crane, the building rising day by day |
| Farm working, or short of water | Crops grow and are cut; a dry field turns brown |
| Mine, refinery or factory working | Wheel turning, smoke; both stop when it is idle |
| Stock going up or down | Crates, barrels and ore heaps at the depot grow and shrink |
| People arriving, working, starving | Walkers on the paths between home and job; fewer, slower ones when morale is low |
| Power shortage | Windows go dark across town |
| Meteor strike | It falls, leaves a crater and knocks out what it hit |
| Equipment failure | Dark smoke from the damaged building until it is repaired |
| Solar flare, impact dust | A flickering sky and sparking panels; a dim brown haze |
| Ship built, sent or arriving | It stands on the pad, lifts off, or comes in to land |
| Time passing | Day and night, with lit windows |

Every one of these reads the simulation and none of them changes it, so a game still replays exactly.

## 8. How it fits the code

- **`voxel/`** (new, no Swing or simulation imports): `Mesh`, `VoxelModel`, `VoxelRenderer`, `Camera`.
- **`world/ColonyMap`**: the land from `(seed, site id, body)`. Pure and repeatable.
- **`sim/Placement`**: what fits where, in words, and `bestSpot(...)` for loading old saves and for the play-tester. `CommandPhase` enforces it and the view asks it, the same way `Construction` works today.
- **`sim/Building`** gains `x`, `z`, `turn`. `BuildBuildingCommand` carries them.
- **`ui/colony/`**: `ColonyViewPanel`, `BuildBar`, `ColonyScene` (turns a `Site` into still and moving meshes), `BuildingModels`.

**Old saves** load. Their buildings are put on good spots, and Plan 16 treats their opening as done, turning shipyards into spaceports.

The prototype was a sketch, since deleted: Plan 15 moved its good parts into these classes with tests.

## 9. Testing

- Renderer: known small scenes checked by pixel (nearer hides farther, shadow falls the right way, picking a pixel returns the right tile).
- Land: the same seed gives the same map; 200 seeds each have room for a full opening, spaceport included.
- Placement: every rule and its words; a rejected command matches the red preview.
- Saves: round trip, and a v9 save loads with every building placed and none overlapping.
- The play-tester places buildings through the same command, with a new check that none overlap.
- A frame-time report at the panel's Retina size, printed but not enforced, because CI machines vary.

## 10. Choices for Steve (merging accepts the defaults)

1. **Drawing:** our own renderer in plain Java (default), or a graphics library or game engine. See §3.
2. **Workers:** buildings need people to run (default), or population stays as it is.
3. **Before the spaceport:** the solar system can be looked at but not used (default), or is hidden completely.
4. **Order:** colony view first, then the new opening (default). Doing the opening first would put the new rules on the old screens.

## 11. Risks

- **Speed.** Fine on Steve's Mac (§3). Slower machines have the *Fast* setting.
- **Rebalancing.** Plan 16 changes the opening, water and population at once. The play-tester's current results stop being comparable, so it gets new baselines.
- **Looks take iterations.** Buildings are small Java functions, so changing one is quick. Expect rounds of feedback on them. The first one gave us §3.1.
