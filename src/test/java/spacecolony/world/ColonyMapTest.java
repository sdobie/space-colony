package spacecolony.world;

import org.junit.jupiter.api.Test;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Placement;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import static org.junit.jupiter.api.Assertions.*;

class ColonyMapTest {
    private static final String HUB = "site-earth-hub";

    @Test void sameSeedSiteAndBody_sameLand_andOthersDiffer() {
        ColonyMap a = ColonyMap.of(5, HUB, "earth");
        // Push the first out of the cache so the second is generated afresh.
        for (int i = 0; i < 40; i++) ColonyMap.of(1000 + i, HUB, "earth");
        ColonyMap b = ColonyMap.of(5, HUB, "earth");
        assertNotSame(a, b);
        assertEquals(0, differences(a, b));
        assertTrue(differences(a, ColonyMap.of(6, HUB, "earth")) > 50);
        assertTrue(differences(a, ColonyMap.of(5, "other", "earth")) > 50);
    }

    private static int differences(ColonyMap a, ColonyMap b) {
        int n = 0;
        for (int x = 0; x < ColonyMap.SIZE; x++) for (int z = 0; z < ColonyMap.SIZE; z++)
            if (a.height(x, z) != b.height(x, z) || a.water(x, z) != b.water(x, z) || a.ore(x, z) != b.ore(x, z)) n++;
        return n;
    }

    @Test void everyMapHasRoomForOneOfEachBuilding_andForManyMines() {
        for (long seed = 0; seed < 200; seed++) {
            String body = seed % 2 == 0 ? "earth" : "mars";
            World w = new World(seed);
            Site s = new Site("s" + seed, "S", body, 0, 0, 100);
            for (BuildingType t : BuildingType.values()) if (t != BuildingType.WATER_PUMP || s.bodyId.equals("earth")) assertNotNull(Placement.place(w, s, t), t + " at seed " + seed);
            for (int i = 0; i < 4; i++) assertNotNull(Placement.place(w, s, BuildingType.MINE), "mine " + i + " at seed " + seed);
        }
    }

    @Test void earthHasARiver_andOtherWorldsHaveNoWater() {
        for (long seed = 0; seed < 20; seed++) {
            assertTrue(ColonyMap.of(seed, HUB, "earth").living());
            assertTrue(wet(ColonyMap.of(seed, HUB, "earth")) > 150);
            for (String body : new String[] {"mars", "belt-a", "europa", "jovian"}) {
                assertFalse(ColonyMap.of(seed, "c", body).living());
                assertEquals(0, wet(ColonyMap.of(seed, "c", body)));
            }
        }
    }

    private static int wet(ColonyMap m) {
        int n = 0;
        for (int x = 0; x < ColonyMap.SIZE; x++) for (int z = 0; z < ColonyMap.SIZE; z++) if (m.water(x, z)) n++;
        return n;
    }
}
