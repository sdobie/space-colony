package spacecolony.sim;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 14 §2 and §5: noticing colonies that can't build, repair or make materials. */
class DeadEndTest {
    private final World w = Worlds.established(1L);
    private final Site s = new Site("site-x", "Outpost", "mars", 0, 0, 100);
    private final Simulator sim = new Simulator();

    DeadEndTest() {
        w.randomEventsEnabled = false;
        w.findBody("mars").sites.add(s);
        s.population = 50;
        s.stockpile.put(Resource.FOOD, 900.0);
        s.stockpile.put(Resource.WATER, 900.0);
    }

    private void days(int n) { for (int i = 0; i < n; i++) sim.advance(w); }

    private List<Event> stuckEvents() {
        return w.recentEvents.stream().filter(e -> e.kind() == EventKind.COLONY_STUCK).toList();
    }

    private Building add(BuildingType t) { return s.addBuilding(new Building(t, 1)); }

    @Test void saysSoOnTheFifthDay_onceOnly_andSendsAnOutpostNoAid() {
        days(4);
        assertTrue(stuckEvents().isEmpty());
        days(1);
        assertEquals(1, stuckEvents().size());
        Event e = stuckEvents().get(0);
        assertEquals("Outpost can't build, repair or make materials. Ship it METAL and COMPONENTS.", e.message());
        assertEquals(EventSeverity.WARNING, e.severity());
        assertEquals("mars", e.bodyId());
        assertEquals("site-x", e.siteId());
        days(20);
        assertEquals(1, stuckEvents().size());
        assertFalse(w.aidUsed);
        assertEquals(World.NO_AID, w.aidArrivesTick);
    }

    @Test void materialsResetTheCount_andItCanWarnAgain() {
        days(5);
        s.stockpile.put(Resource.METAL, 30.0); // a factory
        days(1);
        assertEquals(0, s.stuckDays);
        s.stockpile.put(Resource.METAL, 29.0);
        days(5);
        assertEquals(2, stuckEvents().size());
    }

    @Test void affordableFurnaceMeansNotStuck_whileThereIsOreToSmelt() {
        for (int i = 0; i < 10; i++) add(BuildingType.HABITAT);
        s.stockpile.put(Resource.COMPONENTS, 5.0);
        days(1);
        assertTrue(DeadEnd.isStuck(w, s), "a furnace with nothing to smelt is no way out");
        s.stockpile.put(Resource.ORE, 20.0);
        assertFalse(DeadEnd.isStuck(w, s));
        s.stockpile.put(Resource.COMPONENTS, 4.0);
        assertTrue(DeadEnd.isStuck(w, s));
    }

    @Test void nobodyThereMeansNotStuck() {
        days(1);
        assertTrue(DeadEnd.isStuck(w, s));
        s.population = 0;
        assertFalse(DeadEnd.isStuck(w, s));
    }

    @Test void buildUnderWayMeansNotStuck() {
        Building b = s.addBuilding(new Building(BuildingType.MINE, 0));
        b.daysLeft = 3;
        days(1);
        assertFalse(DeadEnd.isStuck(w, s));
    }

    @Test void affordableRepairMeansNotStuck() {
        Building mine = add(BuildingType.MINE); // repair: 5 METAL, 1.25 COMPONENTS
        mine.damage(EventKind.METEOR_STRIKE, 0);
        days(1);
        assertTrue(DeadEnd.isStuck(w, s));
        s.stockpile.put(Resource.METAL, 10.0);
        s.stockpile.put(Resource.COMPONENTS, 4.0);
        assertFalse(DeadEnd.isStuck(w, s));
    }

    @Test void plantBackAfterAFlareMeansNotStuck() {
        Building plant = add(BuildingType.POWER_PLANT);
        plant.offlineDays = 4;
        days(1);
        assertFalse(DeadEnd.isStuck(w, s));
        days(3);
        assertTrue(DeadEnd.isStuck(w, s));
    }

    @Test void makingMetalMeansNotStuck_evenIfAFactoryUsesItAll() {
        add(BuildingType.POWER_PLANT);
        add(BuildingType.POWER_PLANT);
        add(BuildingType.FURNACE);
        s.stockpile.put(Resource.ORE, 50.0);
        days(1);
        assertTrue(s.lastDay.productionNet(Resource.METAL) > 0);
        assertFalse(DeadEnd.isStuck(w, s));
        s.stockpile.put(Resource.ORE, 0.0);
        s.stockpile.put(Resource.METAL, 0.0);
        days(1);
        assertTrue(DeadEnd.isStuck(w, s));
    }

    @Test void newGameHubIsNeverCloseToStuck() {
        days(30);
        assertEquals(0, w.findSite("site-earth-hub").stuckDays);
    }
}
