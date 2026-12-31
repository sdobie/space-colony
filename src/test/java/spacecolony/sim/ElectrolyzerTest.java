package spacecolony.sim;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import spacecolony.sim.economy.BuildingOutcome;
import spacecolony.sim.economy.DayReport;
import spacecolony.sim.economy.Limit;
import spacecolony.sim.economy.SiteEconomy;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §3.2: the electrolysis plant splits ICE into HYDROGEN, after the refineries. */
class ElectrolyzerTest {
    private static Site site(World w, List<Building> buildings, double ice) {
        Site s = new Site("site-x", "X", "mars", 0, 0, 100);
        s.population = 100; // enough hands for anything here
        for (Building b : buildings) s.addBuilding(b);
        s.stockpile.put(Resource.ICE, ice);
        s.stockpile.put(Resource.FOOD, 100.0);
        s.stockpile.put(Resource.WATER, 100.0);
        w.findBody("mars").sites.add(s);
        return s;
    }

    private static DayReport run(World w, Site s, Map<Resource, Double> stock) {
        return SiteEconomy.run(w, w.findBody("mars"), s, s.buildings, stock);
    }

    @Test void twoIceIn_oneHydrogenOut_perLevel() {
        World w = Worlds.established(1L);
        Site s = site(w, List.of(new Building(BuildingType.POWER_PLANT, 3), new Building(BuildingType.ELECTROLYZER, 2)), 50);
        Map<Resource, Double> stock = new EnumMap<>(s.stockpile);
        DayReport d = run(w, s, stock);
        assertEquals(1.0, d.powerFactor, 1e-9);
        assertEquals(46.0, stock.get(Resource.ICE), 1e-9);
        assertEquals(2.0, stock.get(Resource.HYDROGEN), 1e-9);
        assertNull(d.outcome(1).limit());
    }

    @Test void drawsTwiceTheUsualPower() {
        World w = Worlds.established(1L);
        Site s = site(w, List.of(new Building(BuildingType.POWER_PLANT, 3), new Building(BuildingType.ELECTROLYZER, 2)), 50);
        DayReport d = run(w, s, new EnumMap<>(s.stockpile));
        assertEquals(2 * 2 * BuildingCatalog.POWER_DRAW, d.powerUsed, 1e-9);
    }

    @Test void refineriesTakeTheirIceFirst() {
        World w = Worlds.established(1L);
        // Listed first, but it still waits for the refinery (1 ICE a level).
        Site s = site(w, List.of(new Building(BuildingType.POWER_PLANT, 3), new Building(BuildingType.ELECTROLYZER, 1),
                                 new Building(BuildingType.REFINERY, 1)), 2.0);
        Map<Resource, Double> stock = new EnumMap<>(s.stockpile);
        DayReport d = run(w, s, stock);
        BuildingOutcome refinery = d.outcome(2);
        assertNotEquals(Resource.ICE, refinery.limitResource(), "the refinery got all its ice");
        assertEquals(0.9 - 0.5, stock.get(Resource.WATER) - 100.0, 1e-9, "100 people drink half a unit");
        assertEquals(Limit.SHORT_INPUT, d.outcome(1).limit());
        assertEquals(Resource.ICE, d.outcome(1).limitResource());
        assertEquals(0.5, stock.get(Resource.HYDROGEN), 1e-9);
    }

    @Test void noIce_isIdle() {
        World w = Worlds.established(1L);
        Site s = site(w, List.of(new Building(BuildingType.POWER_PLANT, 3), new Building(BuildingType.ELECTROLYZER, 1)), 0);
        DayReport d = run(w, s, new EnumMap<>(s.stockpile));
        assertEquals(Limit.NO_INPUT, d.outcome(1).limit());
        assertEquals(Resource.ICE, d.outcome(1).limitResource());
    }

    @Test void brownout_slowsIt() {
        World w = Worlds.established(1L);
        Site s = site(w, List.of(new Building(BuildingType.POWER_PLANT, 1), new Building(BuildingType.ELECTROLYZER, 3)), 50);
        Map<Resource, Double> stock = new EnumMap<>(s.stockpile);
        DayReport d = run(w, s, stock);
        assertTrue(d.powerFactor < 1.0);
        assertEquals(3 * d.powerFactor, stock.get(Resource.HYDROGEN), 1e-9);
        assertEquals(Limit.BROWNOUT, d.outcome(1).limit());
    }

    @Test void catalog() {
        BuildingSpec spec = BuildingCatalog.get(BuildingType.ELECTROLYZER);
        assertEquals("Electrolysis plant", spec.displayName());
        assertEquals(BuildCost.of(25, 10, 5), spec.cost());
        assertEquals(4.0, spec.powerDrawPerLevel(), 1e-9);
    }
}
