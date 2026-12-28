# Space Colony — Plan 14: Dead-End Colonies

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Detect colonies that can't build, repair or make materials; rescue Earth Hub once; warn before demolishing something vital; say when a colony is stuck and when it can't recover.

**Architecture:** One pure rule class (`DeadEnd`) and one new daily phase, run after random events so that the day's shipments and damage count. Demolish warnings are text from `Construction`, shown by `BuildingMenu`. Save schema v9.

**Tech Stack:** Java 25, Gradle 9 via wrapper, JUnit 5, Swing. No new dependencies.

**Spec reference:** `docs/superpowers/specs/2026-12-28-plan-14-dead-end-colonies-design.md`.

**Out of scope:** the hub's water shortage, refunds, aid to other colonies, credits, a game-over screen.

---

## Context

- `Construction.whyNotBuild` also checks slots, so `DeadEnd` compares `buildCost` with the stock itself. `whyNotRepair` can be used as it is for damaged buildings.
- `Site.lastDay.productionNet(r)` is output less what was used. Sum the positive `FlowSource.Building` lines instead, so a refinery feeding a factory still counts as making METAL.
- `Site.accept` adds goods up to the cap.
- `BuildingMenu` builds the confirm text and has a replaceable `confirm` for tests.
- GUI tests need `xvfb-run -a -s "-screen 0 1400x900x24" ./gradlew test`.

## Files

**Create:** `sim/DeadEnd.java`, `sim/phases/RescuePhase.java`; tests `DeadEndTest`, `EarthAidTest`, `DemolishWarningTest`.

**Modify:** `sim/World`, `sim/Site`, `sim/EventKind`, `sim/SimPhase`, `sim/Simulator` (both paths), `sim/Construction`, `engine/AutoPauseGroup`, `save/SaveFile`, `ui/BuildingMenu`, `ui/ColonyListPanel`, `ui/DetailPanel`, `ContinuousPlayTester`.

---

## Tasks

Every task starts with its failing tests and ends green with a commit. The full suite runs in Task 6.

### Task 0: Branch

- [x] Restart the thread branch from the latest `main` after this design and PR #54 have merged.

### Task 1: Detecting a stuck colony

- [x] `DeadEndTest` (design §2, §7).
- [x] `DeadEnd.isStuck`; `Site.stuckDays`; `SimPhase.RESCUE`, after EVENTS in both `Simulator` paths; `RescuePhase` updates the count each day and emits `COLONY_STUCK` when it reaches 5. Add the kind to `AutoPauseGroup.DISASTER`.
- [x] Commit `feat(sim): notice colonies that can't build or make materials`.

### Task 2: Emergency aid

- [x] `EarthAidTest`.
- [x] `World.aidArrivesTick`, `aidUsed`; order and deliver in `RescuePhase` with `Site.accept`; `AID_ARRIVED`; the second-time messages.
- [x] Commit `feat(sim): one emergency shipment for Earth Hub`.

### Task 3: Save schema v9

- [x] Round trip of every new field, aid on its way included; a v8 save loads with defaults; determinism.
- [x] Commit `feat(save): schema v9 for stuck colonies and aid`.

### Task 4: Demolish warnings

- [x] `DemolishWarningTest`.
- [x] `Construction.demolishWarnings(Site, Building)` returns the lines of design §4; `BuildingMenu` adds them to the confirm text.
- [x] Commit `feat(ui): warn before demolishing the last of something vital`.

### Task 5: Card and panel

- [x] Card and panel text while stuck; the right column fits 330 px or wraps.
- [x] Commit `feat(ui): say when a colony is stuck`.

### Task 6: Play-tester, docs, PR

- [x] Allow for aid in the conservation checks. New invariant: aid lands at most once. Log `STUCK` and `AID` lines.
- [x] Repeat the design §3 check on the real code: 100 chaotic seeds, then 360 days of balanced play. **Target:** at least 90% of rescued hubs keep 50 people. Report a miss in the PR.
- [x] Run one chaotic and one expander seed through the full play-tester for 720 days with no violations.
- [x] Screenshots in `/mnt/project-files/plan-14-dead-ends/`: a stuck hub with aid coming, a demolish warning, a stuck outpost.
- [x] Update the design's status line and the game-design spec (§3.5 demolition, §3.10 events).
- [x] Full suite, open the implementation PR, drive CI green.
