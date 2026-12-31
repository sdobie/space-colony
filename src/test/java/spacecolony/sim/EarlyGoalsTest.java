package spacecolony.sim;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.DispatchShipCommand;
import spacecolony.sim.phases.GoalPhase;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §6: the getting-started chain. */
class EarlyGoalsTest {
    private static World world() {
        World w = Worlds.established(1L);
        w.randomEventsEnabled = false;
        return w;
    }

    private static boolean done(World w, String id) {
        GoalPhase.run(w);
        return w.goals.achieved.contains(id);
    }

    @Test void chainComesFirst_inOrder() {
        List<String> ids = GoalCatalog.nextGoals(world(), 12).stream().map(Goal::id).toList();
        assertEquals(List.of("first-building", "first-research", "first-upgrade", "water-positive",
            "pop-250", "first-fuel", "first-ship", "first-survey", "second-colony", "first-delivery", "first-route", "pop-500"), ids);
        for (String id : ids) assertEquals(GoalCategory.GETTING_STARTED, GoalCatalog.get(id).category(), id);
        assertEquals(21, GoalCatalog.all().size());
    }

    @Test void freshWorld_hasNoneOfThem() {
        World w = world();
        GoalPhase.run(w);
        assertEquals(java.util.Set.of("first-launch"), w.goals.achieved, "the established hub has launched"+w.goals.achieved.toString());
    }

    @Test void nextGoals_skipsAchieved() {
        World w = world();
        w.goals.achieved.add("first-building");
        assertEquals("first-research", GoalCatalog.nextGoals(w, 1).get(0).id());
    }

    @Test void breakGround_andMovingUp_countFinishedConstruction() {
        World w = world();
        Site hub = w.findSite("site-earth-hub");
        Building b = hub.addBuilding(new Building(BuildingType.FURNACE, 0));
        b.daysLeft = 1;
        Building up = hub.buildings.get(0);
        up.daysLeft = 1;   // an upgrade under way on the L1 habitat
        new Simulator().advance(w);
        assertEquals(1, w.goals.tally(GoalState.BUILDINGS));
        assertEquals(1, w.goals.tally(GoalState.UPGRADES));
        assertTrue(w.goals.achieved.contains("first-building"));
        assertTrue(w.goals.achieved.contains("first-upgrade"));
        long paid = GoalCatalog.get("first-building").creditReward() + GoalCatalog.get("first-upgrade").creditReward();
        assertEquals(10_000 + paid, w.credits);
    }

    @Test void firstLight() {
        World w = world();
        assertFalse(done(w, "first-research"));
        w.goals.bump(GoalState.TECHS);
        assertTrue(done(w, "first-research"));
    }

    @Test void launchDay_countsAFinishedShip() {
        World w = world();
        Ship s = new Ship("s1", "Mule", ShipClass.EXPLORER, "site-earth-hub");
        s.state = ShipState.BUILDING;
        s.buildDaysLeft = 1;
        s.yardBuildingId = w.findSite("site-earth-hub").buildings.stream()
            .filter(b -> b.type == BuildingType.SPACEPORT).findFirst().orElseThrow().id;
        w.ships.add(s);
        new Simulator().advance(w);
        assertEquals(ShipState.IDLE, s.state);
        assertTrue(w.goals.achieved.contains("first-ship"));
    }

    @Test void eyesOut_needsABodyBeyondEarth() {
        World w = world();
        assertFalse(done(w, "first-survey"));
        w.survey("mars", "Scout");
        assertTrue(done(w, "first-survey"));
    }

    @Test void waterWorks_needsPeopleARefineryAndSteadyWater() {
        World w = world();
        Site hub = w.findSite("site-earth-hub");
        hub.addBuilding(new Building(BuildingType.REFINERY, 1));
        hub.stockpile.put(Resource.ICE, 100.0);
        hub.stockpile.put(Resource.WATER, 100.0);
        new Simulator().advance(w);
        // One refinery makes 0.9 WATER; 100 people drink 0.5 and a farm uses 0.3.
        assertTrue(hub.lastDay.net(Resource.WATER) >= 0, "net " + hub.lastDay.net(Resource.WATER));
        assertTrue(w.goals.achieved.contains("water-positive"));
    }

    @Test void waterWorks_notWithoutARefinery() {
        World w = world();
        new Simulator().advance(w);
        assertFalse(w.goals.achieved.contains("water-positive"));
    }

    @Test void populationSteps() {
        World w = world();
        Site hub = w.findSite("site-earth-hub");
        hub.population = 249;
        assertFalse(done(w, "pop-250"));
        hub.population = 250;
        assertTrue(done(w, "pop-250"));
        assertFalse(done(w, "pop-500"));
        hub.population = 500;
        assertTrue(done(w, "pop-500"));
    }

    @Test void specialDelivery_countsCargoArrivingElsewhere() {
        World w = world();
        Site hub = w.findSite("site-earth-hub");
        Site mars = new Site("site-mars-test", "Mars Test", "mars", 0, 0, 100);
        w.findBody("mars").sites.add(mars);
        Ship s = new Ship("h", "H1", ShipClass.HAULER, hub.id);
        s.setTank(Resource.HYDROGEN, 1_000_000.0);
        w.ships.add(s);
        Simulator sim = new Simulator();
        sim.enqueue(new DispatchShipCommand("h", mars.id, Map.of(Resource.METAL, 10.0)));
        for (int i = 0; i < 2000 && !(s.state == ShipState.IDLE && mars.id.equals(s.currentSiteId)); i++) sim.advance(w);
        assertEquals(1, w.goals.tally(GoalState.DELIVERIES));
        assertTrue(w.goals.achieved.contains("first-delivery"));
        assertTrue(w.goals.achieved.contains("second-colony"));
    }

    @Test void fuelUp_withAnElectrolyzer() {
        World w = world();
        Site hub = w.findSite("site-earth-hub");
        hub.addBuilding(new Building(BuildingType.ELECTROLYZER, 1));
        hub.addBuilding(new Building(BuildingType.POWER_PLANT, 1));
        hub.stockpile.put(Resource.ICE, 100.0);
        new Simulator().advance(w);
        assertTrue(w.goals.achieved.contains("first-fuel"));
    }

    @Test void supplyLine_countsARouteTrip() {
        World w = world();
        assertFalse(done(w, "first-route"));
        w.goals.bump(GoalState.ROUTE_TRIPS);
        assertTrue(done(w, "first-route"));
    }

    @Test void buildBuildingCommand_aloneDoesntCount() {
        World w = world();
        Simulator sim = new Simulator();
        sim.enqueue(new BuildBuildingCommand("site-earth-hub", BuildingType.HABITAT));
        sim.advance(w);
        assertFalse(w.goals.achieved.contains("first-building"), "not until it's finished");
    }

    @Test void talliesAreSaved() throws Exception {
        World w = world();
        w.goals.bump(GoalState.DELIVERIES);
        w.goals.bump(GoalState.DELIVERIES);
        World back = spacecolony.save.SaveFile.fromJson(spacecolony.save.SaveFile.toJson(w));
        assertEquals(2, back.goals.tally(GoalState.DELIVERIES));
        assertEquals(0, back.goals.tally(GoalState.UPGRADES));
    }
}
