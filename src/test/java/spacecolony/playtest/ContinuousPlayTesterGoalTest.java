package spacecolony.playtest;

import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import spacecolony.sim.*;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** The play-tester chases the game's goals in each style's own order. */
class ContinuousPlayTesterGoalTest {

    @AfterEach
    void reset() { ContinuousPlayTester.style = null; }

    @Test
    void everyGoalInEveryStyleOrderExists() {
        for (ContinuousPlayTester.Style st : ContinuousPlayTester.Style.values()) {
            ContinuousPlayTester.style = st;
            for (String id : ContinuousPlayTester.goalOrder())
                assertNotNull(GoalCatalog.get(id), st + " chases unknown goal " + id);
        }
    }

    @Test
    void balancedStartsWithMarsThenMovesOn() {
        ContinuousPlayTester.style = ContinuousPlayTester.Style.BALANCED;
        World w = WorldGenerator.generate(1L);
        assertEquals("first-mars-colony", ContinuousPlayTester.currentGoal(w).id());
        w.goals.achieved.add("first-mars-colony");
        assertEquals("self-sufficient-mars", ContinuousPlayTester.currentGoal(w).id());
        GoalCatalog.all().forEach(g -> w.goals.achieved.add(g.id()));
        assertNull(ContinuousPlayTester.currentGoal(w));
    }

    @Test
    void industrialistNeverChasesExpansion() {
        ContinuousPlayTester.style = ContinuousPlayTester.Style.INDUSTRIALIST;
        for (String id : ContinuousPlayTester.goalOrder())
            assertNotEquals(GoalCategory.EXPANSION, GoalCatalog.get(id).category(), id);
    }

    @Test
    void expansionGoalsNameTheirBodies() {
        World w = WorldGenerator.generate(1L);
        Goal jovian = GoalCatalog.get("jovian-presence"), belt = GoalCatalog.get("belt-presence");
        assertTrue(ContinuousPlayTester.goalWants(jovian, w.findBody("europa")));
        assertFalse(ContinuousPlayTester.goalWants(jovian, w.findBody("mars")));
        assertTrue(ContinuousPlayTester.goalWants(belt, w.findBody("belt-b")));
        assertFalse(ContinuousPlayTester.goalWants(GoalCatalog.get("pop-1000"), w.findBody("mars")));
    }

    @Test
    void colonizerHeadsForMarsWhenMarsIsTheGoal() {
        ContinuousPlayTester.style = ContinuousPlayTester.Style.BALANCED;
        ContinuousPlayTester.rng = new Random(1);
        World w = WorldGenerator.generate(1L);
        Site hub = w.findSite("site-earth-hub");
        hub.stockpile.put(Resource.HYDROGEN, 900.0);
        Ship c = new Ship("c1", "Ark", ShipClass.COLONIZER, hub.id);
        w.ships.add(c);

        ContinuousPlayTester.Plan p = ContinuousPlayTester.colonizer(w, c, hub);

        assertNotNull(p);
        assertTrue(p.desc().contains("to mars for goal first-mars-colony"), p.desc());
    }

    @Test
    void populationGoalAddsAHabitatWhenTheHubIsNearlyFull() {
        ContinuousPlayTester.style = ContinuousPlayTester.Style.INDUSTRIALIST;
        ContinuousPlayTester.rng = new Random(1);
        World w = WorldGenerator.generate(1L);
        Site hub = w.findSite("site-earth-hub");
        hub.population = hub.populationCap;
        for (Resource r : Resource.values()) if (r.isStockpileable()) hub.stockpile.put(r, 500.0);

        ContinuousPlayTester.Plan p = ContinuousPlayTester.pursueGoal(w, hub, ContinuousPlayTester.allSites(w));

        assertNotNull(p);
        assertTrue(p.desc().startsWith("build HABITAT") && p.desc().contains("goal pop-1000"), p.desc());
    }

    @Test
    void fleetGoalWaitsWhileMarsStillNeedsAColonizer() {
        ContinuousPlayTester.style = ContinuousPlayTester.Style.BALANCED;
        ContinuousPlayTester.rng = new Random(1);
        World w = WorldGenerator.generate(1L);
        Site hub = w.findSite("site-earth-hub");
        hub.buildings.add(new Building(BuildingType.SHIPYARD, 1));
        for (Resource r : Resource.values()) if (r.isStockpileable()) hub.stockpile.put(r, 500.0);
        new Simulator().advance(w);
        var sites = ContinuousPlayTester.allSites(w);

        assertNull(ContinuousPlayTester.pursue(w, hub, sites, GoalCatalog.get("fleet-10")));
        ContinuousPlayTester.Plan p = ContinuousPlayTester.pursueGoal(w, hub, sites);
        assertNotNull(p);
        assertTrue(p.desc().startsWith("build COLONIZER") && p.desc().contains("goal first-mars-colony"), p.desc());
    }
}
