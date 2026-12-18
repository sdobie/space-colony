package spacecolony.sim;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import spacecolony.sim.economy.DayReport;
import spacecolony.sim.economy.SiteEconomy;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §3.3: a brownout cuts a farm's FOOD once, not twice. */
class FarmBrownoutTest {
    private static double foodMade(int powerLevel, int farmLevel, double biomass) {
        World w = WorldGenerator.generate(1L);
        Site s = new Site("site-x", "X", "mars", 0, 0, 100);
        if (powerLevel > 0) s.addBuilding(new Building(BuildingType.POWER_PLANT, powerLevel));
        s.addBuilding(new Building(BuildingType.FARM, farmLevel));
        s.stockpile.put(Resource.BIOMASS, biomass);
        s.stockpile.put(Resource.WATER, 100.0);
        w.findBody("mars").sites.add(s);
        Map<Resource, Double> stock = new EnumMap<>(s.stockpile);
        DayReport d = SiteEconomy.run(w, w.findBody("mars"), s, s.buildings, stock);
        lastPowerFactor = d.powerFactor;
        return stock.getOrDefault(Resource.FOOD, 0.0);
    }

    private static double lastPowerFactor;

    @Test void halfPower_halfFood() {
        double food = foodMade(1, 5, 100.0);
        assertTrue(lastPowerFactor > 0.2 && lastPowerFactor < 0.8, "brownout expected, got " + lastPowerFactor);
        assertEquals(5 * BuildingCatalog.FARM_FOOD * lastPowerFactor, food, 1e-9);
    }

    @Test void fullPower_unchanged() {
        double food = foodMade(5, 1, 100.0);
        assertEquals(1.0, lastPowerFactor, 1e-12);
        assertEquals(BuildingCatalog.FARM_FOOD, food, 1e-9);
    }

    @Test void shortBiomass_atFullPower_unchanged() {
        double food = foodMade(5, 1, 0.25);   // half the 0.5 it plants
        assertEquals(BuildingCatalog.FARM_FOOD * 0.5, food, 1e-9);
    }
}
