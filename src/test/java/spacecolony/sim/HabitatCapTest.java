package spacecolony.sim;

import org.junit.jupiter.api.Test;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

class HabitatCapTest {

    @Test
    void earthHub_baseline_capIs350WithOneL1Habitat() {
        World w = WorldGenerator.generate(1L);
        new Simulator().advance(w);
        Site s = w.findSite("site-earth-hub");
        // siteBase=200, one L1 HABITAT (+100) -> 300
        assertEquals(350, s.populationCap);
    }

    @Test
    void colonizerSite_baseline_capIs250WithOneL1Habitat() {
        World w = WorldGenerator.generate(1L);
        Site planted = new Site("site-mars-new", "Mars New", "mars", 0.0, 0.0, 100);
        planted.buildings.add(new Building(BuildingType.HABITAT, 1));
        w.findBody("mars").sites.add(planted);
        new Simulator().advance(w);
        assertEquals(250, planted.populationCap);
    }

    @Test
    void addingHabitat_raisesCapBy150PerLevel() {
        World w = WorldGenerator.generate(1L);
        Site s = w.findSite("site-earth-hub");
        s.buildings.add(new Building(BuildingType.HABITAT, 2));
        new Simulator().advance(w);
        // base 200 + L1 HABITAT (150) + new L2 HABITAT (300) = 650
        assertEquals(650, s.populationCap);
    }

    @Test
    void disabledHabitat_doesNotContribute() {
        World w = WorldGenerator.generate(1L);
        Site s = w.findSite("site-earth-hub");
        for (Building b : s.buildings) if (b.type == BuildingType.HABITAT) b.enabled = false;
        new Simulator().advance(w);
        assertEquals(200, s.populationCap);
    }

    @Test
    void colonyMgmtI_appliesMultiplier() {
        World w = WorldGenerator.generate(1L);
        w.tech.researched.add("colony-mgmt-i");
        new Simulator().advance(w);
        Site s = w.findSite("site-earth-hub");
        // (200 + 100) * 1.20 = 360
        assertEquals(420, s.populationCap);
    }

    @Test
    void bothMgmtTechs_stackMultiplicatively() {
        World w = WorldGenerator.generate(1L);
        w.tech.researched.add("colony-mgmt-i");
        w.tech.researched.add("colony-mgmt-ii");
        new Simulator().advance(w);
        Site s = w.findSite("site-earth-hub");
        // (200 + 100) * 1.20 * 1.30 = 468
        assertEquals(546, s.populationCap);
    }

    @Test
    void growth_stopsAtCap_evenWhenStepIsLargerThanGap() {
        World w = WorldGenerator.generate(1L);
        Site s = w.findSite("site-earth-hub");
        s.buildings.add(new Building(BuildingType.HABITAT, 3));   // 200 + 150 + 450 = 800
        s.population = 799;                                        // growth step is 799/200 = 3
        s.morale = 1.0;
        s.stockpile.put(Resource.FOOD, 1000.0);
        s.stockpile.put(Resource.WATER, 1000.0);
        new Simulator().advance(w);
        assertEquals(800, s.populationCap);
        assertEquals(800, s.population, "growth must not overshoot the cap");
    }

    @Test
    void earthHub_l5Habitat_capIs950_and1140WithColonyMgmtI() {
        Site s = new Site("site-y", "Y", "earth", 0, 0, 200);
        s.addBuilding(new Building(BuildingType.HABITAT, 5));
        assertEquals(950, PopCapBreakdown.of(s, new TechState()).cap());
        TechState t = new TechState();
        t.researched.add("colony-mgmt-i");
        assertEquals(1140, PopCapBreakdown.of(s, t).cap());
    }
}
