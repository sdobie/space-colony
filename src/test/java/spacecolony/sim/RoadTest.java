package spacecolony.sim;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.BuildShipCommand;
import spacecolony.sim.commands.Command;
import spacecolony.sim.commands.LaunchCommand;
import spacecolony.sim.commands.SetPriorityCommand;
import spacecolony.sim.commands.UpgradeBuildingCommand;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 16: the three chapters, what each unlocks, who works where, and the first launch. */
class RoadTest {
    private World w = WorldGenerator.generate(7);
    private Site hub = w.findSite(Road.HUB);

    private void day(Command... commands) {
        Simulator sim = new Simulator();
        for (Command c : commands) sim.enqueue(c);
        sim.advance(w);
    }

    private long said(EventKind kind) { return w.recentEvents.stream().filter(e -> e.kind() == kind).count(); }

    /** Earth Hub at the start of the last chapter, with a finished spaceport and fuel. */
    private void reaching() {
        w = Worlds.established(7);
        hub = w.findSite(Road.HUB);
        w.randomEventsEnabled = false;
        w.chapter = Road.Chapter.REACHING;
        w.goals.achieved.remove("first-launch");
    }

    @Test void aGameStartsWithADepotAndPeople() {
        assertEquals(Road.Chapter.FOOTHOLD, w.chapter);
        assertTrue(hub.buildings.isEmpty());
        assertEquals(WorldGenerator.START_PEOPLE, hub.population);
        assertFalse(Road.spaceOpen(w));
        assertTrue(Road.steps(w).stream().noneMatch(Road.Step::done) || !Road.steps(w).get(0).done());
    }

    @Test void theFirstBuildingsAndSixtyPeopleEndChapterOne() {
        day(new BuildBuildingCommand(Road.HUB, BuildingType.WATER_PUMP), new BuildBuildingCommand(Road.HUB, BuildingType.FARM));
        for (int i = 0; i < 4; i++) day();
        day(new BuildBuildingCommand(Road.HUB, BuildingType.POWER_PLANT), new BuildBuildingCommand(Road.HUB, BuildingType.HABITAT));
        double metal = 0;
        for (int i = 0; i < 60 && w.chapter == Road.Chapter.FOOTHOLD; i++) {
            metal = hub.stockpile.get(Resource.METAL);
            day();
            hub.stockpile.merge(Resource.FOOD, 5.0, Double::sum);
        }
        assertEquals(Road.Chapter.STANDING, w.chapter);
        assertTrue(hub.population >= Road.FOOTHOLD_PEOPLE);
        assertEquals(1, said(EventKind.CHAPTER_COMPLETED));
        assertEquals(metal + Road.reward(Road.Chapter.FOOTHOLD).get(Resource.METAL), hub.stockpile.get(Resource.METAL), 1);
    }

    @Test void steadyDaysStartAgainAfterABadOne() {
        w.chapter = Road.Chapter.STANDING;
        w.steadyDays = 12;
        day(); // forty people and no farm: not standing
        assertEquals(0, w.steadyDays);
    }

    @Test void noDisastersInChapterOne() {
        for (int i = 0; i < 400; i++) { hub.stockpile.put(Resource.FOOD, 50.0); hub.stockpile.put(Resource.WATER, 50.0); day(); }
        assertEquals(Road.Chapter.FOOTHOLD, w.chapter);
        assertTrue(w.randomEventsEnabled);
        for (EventKind k : EventKind.values())
            if (k.name().contains("METEOR") || k.name().contains("FLARE") || k.name().contains("FAILURE")) assertEquals(0, said(k), k.name());
    }

    @Test void buildingsWaitForTheirResearch() {
        assertEquals("Research Metalworking first", Unlocks.whyNot(w, BuildingType.REFINERY, 1));
        assertNull(Unlocks.whyNot(w, BuildingType.WATER_PUMP, 1));
        assertEquals("Landing pads come with new colonies", Unlocks.whyNot(w, BuildingType.LANDING_PAD, 1));
        assertEquals(List.of("Refinery"), Unlocks.openedBy("metalworking"));
        day(new BuildBuildingCommand(Road.HUB, BuildingType.REFINERY));
        assertTrue(hub.buildings.isEmpty());
        assertEquals(1, said(EventKind.COMMAND_REJECTED));
        w.tech.researched.add("rocketry");
        assertEquals("Finish chapter 2, Standing on its own, first", Unlocks.whyNot(w, BuildingType.SPACEPORT, 1));
        w.chapter = Road.Chapter.REACHING;
        assertNull(Unlocks.whyNot(w, BuildingType.SPACEPORT, 1));
        assertEquals("Research Orbital Launch first", Unlocks.whyNot(w, BuildingType.SPACEPORT, 2));
    }

    @Test void aSpaceportStageWaitsForItsResearch() {
        reaching();
        w.tech.researched.remove("orbital-launch");
        Building port = hub.buildings.get(4);
        port.level = 1;
        hub.stockpile.put(Resource.METAL, 900.0);
        hub.stockpile.put(Resource.COMPONENTS, 900.0);
        day(new UpgradeBuildingCommand(Road.HUB, port.id));
        assertEquals(0, port.daysLeft);
        w.tech.researched.add("orbital-launch");
        day(new UpgradeBuildingCommand(Road.HUB, port.id));
        assertTrue(port.daysLeft > 0);
    }

    @Test void noShipsBeforeTheFirstLaunch() {
        reaching();
        int ships = w.ships.size();
        day(new BuildShipCommand("s1", "Early", ShipClass.EXPLORER, Road.HUB));
        assertEquals(ships, w.ships.size());
        day(new LaunchCommand());
        day(new BuildShipCommand("s1", "Early", ShipClass.EXPLORER, Road.HUB));
        assertEquals(ships + 1, w.ships.size());
    }

    @Test void theFirstLaunchBurnsFuelAndOpensSpace() {
        reaching();
        double fuel = Fuels.valueOf(hub.stockpile);
        assertNull(Road.whyNotLaunch(w));
        day(new LaunchCommand());
        assertTrue(Road.spaceOpen(w));
        assertEquals(1, w.goals.tally(GoalState.LAUNCHES));
        assertTrue(w.goals.achieved.contains("first-launch"));
        // Burnt at launch, before Earth's 200 HYDROGEN and the goal's reward are counted.
        assertTrue(Fuels.valueOf(hub.stockpile) >= fuel - Road.LAUNCH_FUEL);
        assertEquals("The first rocket has already flown", Road.whyNotLaunch(w));
        long before = said(EventKind.COMMAND_REJECTED);
        day(new LaunchCommand());
        assertEquals(before + 1, said(EventKind.COMMAND_REJECTED));
    }

    @Test void theLaunchWaitsForPortFuelAndRepairs() {
        reaching();
        Building port = hub.buildings.get(4);
        port.enabled = false;
        assertEquals("The spaceport is damaged: repair it first", Road.whyNotLaunch(w));
        port.enabled = true;
        port.level = 2;
        assertEquals("The spaceport needs all three stages", Road.whyNotLaunch(w));
        port.level = 3;
        hub.stockpile.put(Resource.HYDROGEN, 5.0);
        assertNotNull(Road.whyNotLaunch(w));
        day(new LaunchCommand());
        assertFalse(Road.spaceOpen(w));
    }

    // ---- who works where ----

    @Test void waterAndFoodGetTheirPeopleFirst_unlessThePlayerSaysOtherwise() {
        List<Building> all = List.of(new Building(BuildingType.FACTORY, 1), new Building(BuildingType.FARM, 1),
            new Building(BuildingType.WATER_PUMP, 1), new Building(BuildingType.HABITAT, 1));
        List<Workforce.Crew> crews = Workforce.assign(16, all);
        assertEquals(new Workforce.Crew(14, 2), crews.get(0));
        assertEquals(new Workforce.Crew(10, 10), crews.get(1));
        assertEquals(new Workforce.Crew(4, 4), crews.get(2));
        assertEquals(1.0, crews.get(3).share());
        all.get(0).priority = Workforce.Priority.FIRST;
        all.get(1).priority = Workforce.Priority.LAST;
        crews = Workforce.assign(16, all);
        assertEquals(14, crews.get(0).have());
        assertEquals(0, crews.get(1).have());
        assertEquals(2, crews.get(2).have());
    }

    @Test void damagedAndUnfinishedBuildingsWantNobody() {
        Building farm = new Building(BuildingType.FARM, 1), lab = new Building(BuildingType.RESEARCH_LAB, 1);
        farm.enabled = false;
        lab.daysLeft = 3;
        lab.level = 0;
        assertEquals(List.of(Workforce.Crew.NONE, Workforce.Crew.NONE), Workforce.assign(50, List.of(farm, lab)));
    }

    @Test void aHalfStaffedMineDigsHalf() {
        World a = Worlds.established(3);
        Site s = a.findSite(Road.HUB);
        a.randomEventsEnabled = false;
        s.buildings.removeIf(b -> b.type == BuildingType.FARM || b.type == BuildingType.SPACEPORT);
        new Simulator().advance(a);
        double full = s.lastDay.net(Resource.ORE);
        s.population = 2 + 6; // the power plant's two, and half a mine's twelve
        new Simulator().advance(a);
        assertEquals(full / 2, s.lastDay.net(Resource.ORE), 1e-9);
    }

    @Test void priorityIsAnOrder() {
        reaching();
        day(new SetPriorityCommand(Road.HUB, hub.buildings.get(1).id, Workforce.Priority.LAST));
        assertEquals(Workforce.Priority.LAST, hub.buildings.get(1).priority);
    }
}
